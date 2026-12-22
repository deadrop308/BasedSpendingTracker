package com.vlad.basedspendingtracker.data.household

import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties

/*
 * Firestore layout:
 *
 *   households/{householdId}
 *     ├─ members/{userId}
 *     ├─ categories/{categoryId}
 *     ├─ expenses/{expenseId}
 *     ├─ recurring/{recurringId}
 *     └─ budgets/{yyyy_MM}
 *
 * Every class needs a no-arg constructor for Firestore deserialization —
 * that's why every field has a default value.
 *
 * Note: boolean fields are deliberately NOT prefixed with "is" (e.g. `custom`
 * instead of `isCustom`). Firestore's reflection-based mapper mishandles
 * Kotlin's `isX` getter naming.
 */

data class Household(
    @DocumentId val id: String = "",
    val name: String = "",
    val inviteCode: String = "",
    val memberIds: List<String> = emptyList(),
    val createdBy: String = "",
    val createdAt: Long = 0L,
    // What kind of group this is. Groups created before this field existed
    // read as household.
    val type: String = TYPE_HOUSEHOLD,
    // Trips have no monthly budget doc, so their currency lives here.
    // Households keep using the currency on each month's budget.
    val currencySymbol: String = "$",
    // Closed by the creator: read-only for everyone until reopened
    val archived: Boolean = false,
    val archivedAt: Long = 0L,
    // Set by the server when the creator has more open groups than their plan
    // allows (no CSpend Plus): read-only until they subscribe or close a group
    val locked: Boolean = false,
    // Households only: show who owes whom on the dashboard. Off by default, so a
    // couple or family just sees who spent what; Settle up still has the balances.
    // Trips always show them.
    val showBalances: Boolean = false
) {
    @get:Exclude val isTrip: Boolean get() = type == TYPE_TRIP

    /** Nobody can change anything: closed, or locked by the creator's plan. */
    @get:Exclude val isReadOnly: Boolean get() = archived || locked

    companion object {
        /** Monthly: budget, recurring payments, balances per month. */
        const val TYPE_HOUSEHOLD = "household"
        /** One timeline for a trip or event: balances over the whole group, then settle up. */
        const val TYPE_TRIP = "trip"
    }
}

data class Member(
    @DocumentId val id: String = "",   // Firebase Auth UID, or "g_..." for a guest
    val displayName: String = "",
    val joinedAt: Long = 0L,
    // Someone without the app (or who hasn't joined yet), added by name so they
    // can pay and share expenses. Not in Household.memberIds, so they have no
    // access; they only exist inside the group's numbers.
    val guest: Boolean = false
) {
    companion object {
        /** Guest member IDs start with this. Must match firestore.rules. */
        const val GUEST_PREFIX = "g_"
    }
}

data class HouseholdCategory(
    @DocumentId val id: String = "",
    val name: String = "",
    val iconName: String = "category",
    val monthlyBudget: Double? = null,
    val custom: Boolean = true
)

data class HouseholdExpense(
    @DocumentId val id: String = "",
    val amount: Double = 0.0,
    val categoryId: String = "",
    val date: Long = 0L,
    val notes: String = "",
    val paidBy: String = "",        // UID of the member who paid
    val paidByName: String = "",    // Snapshot of their display name at time of entry
    val recurringId: String? = null, // Set when auto-generated from a recurring payment
    // Settle-up payments: [paidBy] gave [amount] to this member. Not spending, so
    // left out of totals and categories; only moves balances.
    val transferTo: String? = null,
    val transferToName: String = "",
    // Who shares this expense (member and guest IDs), split equally. Saved with
    // every new expense so people who join later don't owe for earlier ones.
    // Null on older expenses: those split between the group's app members.
    val splitWith: List<String>? = null,
    // Paid in another currency: the original amount and currency code, and the
    // rate used then (group currency per 1 unit). [amount] is already converted,
    // and the rate never changes afterwards, so balances don't drift.
    val originalAmount: Double? = null,
    val originalCurrency: String? = null,
    val exchangeRate: Double? = null
) {
    @get:Exclude val isTransfer: Boolean get() = transferTo != null
}

data class HouseholdRecurring(
    @DocumentId val id: String = "",
    val amount: Double = 0.0,
    val categoryId: String = "",
    val name: String = "",
    val notes: String = "",
    val dayOfMonth: Int = 1,
    val createdBy: String = "",
    val createdByName: String = "",
    val createdAt: Long = 0L,
    /** Member who pays this each month. Blank on old docs → falls back to createdBy. */
    val paidBy: String = "",
    val paidByName: String = "",
    /**
     * "yyyy-MM" of the last month an expense was generated for.
     * This is what stops two phones from double-creating the same month's expense,
     * and stops a deleted generated expense from being resurrected.
     */
    val lastGenerated: String = ""
) {
    // @get:Exclude keeps Firestore from writing these computed values into the document
    @get:Exclude val effectivePaidBy: String get() = paidBy.ifBlank { createdBy }
    @get:Exclude val effectivePaidByName: String get() = paidByName.ifBlank { createdByName }
}

data class HouseholdBudget(
    @DocumentId val id: String = "",   // "yyyy_MM"
    val month: Int = 0,
    val year: Int = 0,
    val monthlyLimit: Double = 0.0,
    val currencySymbol: String = "$"
)

/**
 * Result of looking up one expense by ID. The wrapper lets the UI tell
 * "still loading" (no value yet) apart from "doesn't exist" (expense == null).
 * Not stored in Firestore.
 */
data class ExpenseLookup(val expense: HouseholdExpense?)

/**
 * users/{uid}: the user's CSpend Plus status. Written only by Cloud Functions
 * after checking with Google Play; the app just reads it.
 */
@IgnoreExtraProperties
data class Entitlement(
    val premium: Boolean = false,
    val premiumUntil: Long = 0L,
    val subscriptionState: String = "",
    val basePlanId: String = "",
    val autoRenewing: Boolean = false
) {
    /** Plus right now (the stored flag, and the paid period hasn't ended). */
    @get:Exclude val isActive: Boolean
        get() = premium && premiumUntil > System.currentTimeMillis()
}

/**
 * config/plans: the free-plan switch, changed only in the Firebase console.
 * The server enforces it; the app reads it to decide whether Create should
 * offer CSpend Plus. A missing document means the limit is off.
 */
@IgnoreExtraProperties
data class PlanConfig(
    val freeLimitEnabled: Boolean = false
)
