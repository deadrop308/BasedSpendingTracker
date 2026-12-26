package com.vlad.basedspendingtracker.data.billing

import android.app.Activity
import android.content.Context
import android.util.Log
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClient.ProductType
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.security.MessageDigest
import kotlin.coroutines.resume

/**
 * Google Play Billing for CSpend Plus.
 *
 * This class only talks to Google Play on the phone: it loads the plans and
 * their local prices, opens Play's purchase sheet, and reports what happened.
 * It never decides that someone has paid. Purchase tokens go to the
 * verifyPurchase Cloud Function, which checks them with Google and records the
 * result in users/{uid} (see HouseholdRepository.verifyPurchase).
 */
class BillingManager(context: Context) : PurchasesUpdatedListener {

    companion object {
        private const val TAG = "BillingManager"

        /** Product ID of the subscription in Play Console. Must match functions/src/shared.ts. */
        const val SUBSCRIPTION_ID = "cspend_plus"

        /** Play's own subscription page for this app (cancel, change plan, payment method). */
        const val MANAGE_URL =
            "https://play.google.com/store/account/subscriptions?sku=$SUBSCRIPTION_ID&package=com.vlad.basedspendingtracker"

        /**
         * Tag attached to every purchase so the server can tell which CSpend
         * account bought it. Hashed: Play only needs to store an opaque value.
         * Must match sha256Hex(uid) in functions/src/shared.ts.
         */
        fun accountTag(uid: String): String =
            MessageDigest.getInstance("SHA-256")
                .digest(uid.toByteArray())
                .joinToString("") { "%02x".format(it) }
    }

    /** One way to pay: a base plan (monthly / yearly) and the offer to buy it with. */
    data class PlanOption(
        val basePlanId: String,
        val offerToken: String,
        /** Price of the paid period after any trial, already formatted for the user's country */
        val formattedPrice: String,
        val priceMicros: Long,
        /** ISO 8601 period of the paid phase: "P1M", "P1Y" */
        val billingPeriod: String,
        /** Free trial length in days, if this offer has one and the user is eligible */
        val freeTrialDays: Int?,
        internal val productDetails: ProductDetails
    ) {
        val isYearly: Boolean get() = billingPeriod.endsWith("Y")
    }

    sealed interface PurchaseEvent {
        data class Purchased(val purchaseToken: String) : PurchaseEvent
        /** Paying by a slow method (cash at a store, etc.): access starts once it clears */
        data object Pending : PurchaseEvent
        data object Cancelled : PurchaseEvent
        /** This Google account already has Plus (bought before a reinstall, or on another phone) */
        data object AlreadyOwned : PurchaseEvent
        data class Failed(val responseCode: Int) : PurchaseEvent
    }

    sealed interface PlansState {
        data object Loading : PlansState
        data class Ready(val plans: List<PlanOption>) : PlansState
        /** No Play Store, not signed in to Play, or the product isn't set up yet */
        data object Unavailable : PlansState
    }

    private val client: BillingClient = BillingClient.newBuilder(context.applicationContext)
        .setListener(this)
        // Required by the library even though CSpend only sells a subscription
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        // Reconnects on its own if Play's service drops while the app is open
        .enableAutoServiceReconnection()
        .build()

    private val _plans = MutableStateFlow<PlansState>(PlansState.Loading)
    val plans: StateFlow<PlansState> = _plans.asStateFlow()

    private val _events = MutableSharedFlow<PurchaseEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<PurchaseEvent> = _events.asSharedFlow()

    private suspend fun connect(): Boolean {
        if (client.isReady) return true
        return suspendCancellableCoroutine { cont ->
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) {
                    if (cont.isActive) cont.resume(result.responseCode == BillingResponseCode.OK)
                }

                override fun onBillingServiceDisconnected() {
                    // Auto-reconnection handles later calls; only the first connect waits here
                    if (cont.isActive) cont.resume(false)
                }
            })
        }
    }

    /** Loads the monthly and yearly plans with their prices and trials. */
    suspend fun loadPlans() {
        if (_plans.value is PlansState.Ready) return
        _plans.value = PlansState.Loading
        if (!connect()) {
            _plans.value = PlansState.Unavailable
            return
        }
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(
                listOf(
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(SUBSCRIPTION_ID)
                        .setProductType(ProductType.SUBS)
                        .build()
                )
            )
            .build()

        val details: List<ProductDetails> = suspendCancellableCoroutine { cont ->
            client.queryProductDetailsAsync(params) { result, queryResult ->
                val list = if (result.responseCode == BillingResponseCode.OK) {
                    queryResult.productDetailsList
                } else {
                    Log.w(TAG, "Product query failed: ${result.responseCode} ${result.debugMessage}")
                    emptyList()
                }
                if (cont.isActive) cont.resume(list)
            }
        }

        val options = details.flatMap { toPlanOptions(it) }
            .sortedBy { if (it.isYearly) 1 else 0 }
        _plans.value = if (options.isEmpty()) PlansState.Unavailable else PlansState.Ready(options)
    }

    /**
     * One option per base plan. Play only returns offers this user can get, so
     * if a free-trial offer is listed, they're eligible: prefer it over the plain
     * base plan.
     */
    private fun toPlanOptions(product: ProductDetails): List<PlanOption> {
        val offers = product.subscriptionOfferDetails ?: return emptyList()
        return offers.groupBy { it.basePlanId }.mapNotNull { (basePlanId, planOffers) ->
            fun trialDays(offer: ProductDetails.SubscriptionOfferDetails): Int? =
                offer.pricingPhases.pricingPhaseList
                    .firstOrNull { it.priceAmountMicros == 0L }
                    ?.let { periodToDays(it.billingPeriod) }

            val chosen = planOffers.firstOrNull { trialDays(it) != null }
                ?: planOffers.firstOrNull { it.offerId == null }
                ?: planOffers.first()
            // The last phase is the regular recurring price
            val paid = chosen.pricingPhases.pricingPhaseList.lastOrNull() ?: return@mapNotNull null
            PlanOption(
                basePlanId = basePlanId,
                offerToken = chosen.offerToken,
                formattedPrice = paid.formattedPrice,
                priceMicros = paid.priceAmountMicros,
                billingPeriod = paid.billingPeriod,
                freeTrialDays = trialDays(chosen),
                productDetails = product
            )
        }
    }

    /** "P30D" -> 30, "P1M" -> 30, "P4W" -> 28, "P1Y" -> 365. Good enough for a label. */
    private fun periodToDays(period: String): Int? {
        val match = Regex("""P(?:(\d+)Y)?(?:(\d+)M)?(?:(\d+)W)?(?:(\d+)D)?""").matchEntire(period) ?: return null
        val (y, m, w, d) = match.destructured
        val days = (y.toIntOrNull() ?: 0) * 365 + (m.toIntOrNull() ?: 0) * 30 +
            (w.toIntOrNull() ?: 0) * 7 + (d.toIntOrNull() ?: 0)
        return days.takeIf { it > 0 }
    }

    /** Opens Google Play's purchase sheet. The result arrives in [events]. */
    fun launchPurchase(activity: Activity, plan: PlanOption, uid: String): Boolean {
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(plan.productDetails)
                        .setOfferToken(plan.offerToken)
                        .build()
                )
            )
            .setObfuscatedAccountId(accountTag(uid))
            .build()
        val result = client.launchBillingFlow(activity, params)
        if (result.responseCode != BillingResponseCode.OK) {
            _events.tryEmit(PurchaseEvent.Failed(result.responseCode))
            return false
        }
        return true
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: List<Purchase>?) {
        when (result.responseCode) {
            BillingResponseCode.OK -> purchases.orEmpty().forEach { purchase ->
                when (purchase.purchaseState) {
                    Purchase.PurchaseState.PURCHASED ->
                        _events.tryEmit(PurchaseEvent.Purchased(purchase.purchaseToken))
                    Purchase.PurchaseState.PENDING -> _events.tryEmit(PurchaseEvent.Pending)
                    else -> Unit
                }
            }
            BillingResponseCode.USER_CANCELED -> _events.tryEmit(PurchaseEvent.Cancelled)
            // Already subscribed (maybe on another phone): treat like a restore
            BillingResponseCode.ITEM_ALREADY_OWNED -> _events.tryEmit(PurchaseEvent.AlreadyOwned)
            else -> _events.tryEmit(PurchaseEvent.Failed(result.responseCode))
        }
    }

    /**
     * Tokens of this Google account's active CSpend Plus purchases. Used to
     * restore Plus on a new phone or after reinstalling, and to finish any
     * purchase whose check didn't reach the server.
     */
    suspend fun activePurchaseTokens(): List<String> {
        if (!connect()) return emptyList()
        val params = QueryPurchasesParams.newBuilder().setProductType(ProductType.SUBS).build()
        return suspendCancellableCoroutine { cont ->
            client.queryPurchasesAsync(params) { result, purchases ->
                val tokens = if (result.responseCode == BillingResponseCode.OK) {
                    purchases
                        .filter { it.purchaseState == Purchase.PurchaseState.PURCHASED && SUBSCRIPTION_ID in it.products }
                        .map { it.purchaseToken }
                } else emptyList()
                if (cont.isActive) cont.resume(tokens)
            }
        }
    }
}
