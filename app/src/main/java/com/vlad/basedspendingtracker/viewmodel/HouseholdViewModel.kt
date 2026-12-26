package com.vlad.basedspendingtracker.viewmodel

import android.app.Activity
import android.content.Context
import com.google.firebase.functions.FirebaseFunctionsException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseUser
import com.vlad.basedspendingtracker.data.auth.AuthManager
import com.vlad.basedspendingtracker.data.billing.BillingManager
import com.vlad.basedspendingtracker.data.household.Entitlement
import com.vlad.basedspendingtracker.data.household.ExpenseLookup
import com.vlad.basedspendingtracker.data.household.Household
import com.vlad.basedspendingtracker.data.household.HouseholdBudget
import com.vlad.basedspendingtracker.data.household.HouseholdCategory
import com.vlad.basedspendingtracker.data.household.HouseholdExpense
import com.vlad.basedspendingtracker.data.household.HouseholdRecurring
import com.vlad.basedspendingtracker.data.household.HouseholdRepository
import com.vlad.basedspendingtracker.data.household.NeedsConnectionException
import com.vlad.basedspendingtracker.util.CurrentMonth
import com.vlad.basedspendingtracker.data.NetworkStatus
import com.vlad.basedspendingtracker.data.OfflineException
import com.vlad.basedspendingtracker.data.household.Member
import com.vlad.basedspendingtracker.data.household.PlanConfig
import com.vlad.basedspendingtracker.data.rates.ForeignAmount
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Calendar
import kotlin.math.abs

// How long the group list may stay on a spinner before saying it can't load
private const val GROUP_LIST_TIMEOUT_MS = 8_000L

/** What the group list screen should show. */
sealed interface HouseholdUiState {
    data object Loading : HouseholdUiState
    data object SignedOut : HouseholdUiState
    /** No answer for a while: offline with nothing cached, or the list failed to load. */
    data object Unavailable : HouseholdUiState
    /** Signed in. [groups] can be empty: the user hasn't created or joined one yet. */
    data class Ready(val groups: List<Household>) : HouseholdUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
class HouseholdViewModel(
    private val repository: HouseholdRepository,
    private val authManager: AuthManager,
    private val billing: BillingManager,
    private val network: NetworkStatus,
    // Survives Android killing the app in the background (see selectedId)
    private val savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    // ---------------------------------------------------------------------
    // Auth & group state
    // ---------------------------------------------------------------------

    val user: StateFlow<FirebaseUser?> = authManager.authState
        .stateIn(viewModelScope, SharingStarted.Eagerly, authManager.currentUser)

    // Bumped by "Try again" to restart the group list listener
    private val groupListAttempt = MutableStateFlow(0)

    val uiState: StateFlow<HouseholdUiState> = combine(user, groupListAttempt) { u, _ -> u }
        .flatMapLatest<FirebaseUser?, HouseholdUiState> { u ->
            if (u == null) {
                flowOf(HouseholdUiState.SignedOut)
            } else {
                channelFlow<HouseholdUiState> {
                    send(HouseholdUiState.Loading)
                    // No answer yet: say so instead of spinning forever. A late answer
                    // (back online) still replaces it.
                    val timer = launch {
                        delay(GROUP_LIST_TIMEOUT_MS)
                        send(HouseholdUiState.Unavailable)
                    }
                    repository.observeMyHouseholds(u.uid).collect { groups ->
                        timer.cancel()
                        send(HouseholdUiState.Ready(groups))
                    }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, HouseholdUiState.Loading)

    /** "Try again" after the group list couldn't load. */
    fun retryGroupList() {
        groupListAttempt.value++
    }

    /** Every group the user is in. Null while loading. Empty when signed out. */
    private val groups: StateFlow<List<Household>?> = uiState
        .map { state ->
            when (state) {
                HouseholdUiState.Loading -> null
                HouseholdUiState.SignedOut -> emptyList()
                HouseholdUiState.Unavailable -> null
                is HouseholdUiState.Ready -> state.groups
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // The group whose screens are open. Everything below (members, expenses,
    // budgets...) follows this one group, so only it is ever loaded.
    // Kept in the saved state: after Android kills the app, a restored sub-screen
    // (add expense, settings...) still knows its group instead of bouncing to the list.
    private val selectedId: MutableStateFlow<String?> = savedState.getMutableStateFlow("selectedGroupId", null)

    /** Opens [householdId] for the group screens. */
    fun selectHousehold(householdId: String) {
        selectedId.value = householdId
    }

    /** The open group, or null while loading or if it's no longer in the user's list. */
    val household: StateFlow<Household?> = combine(groups, selectedId) { list, id ->
        list?.find { it.id == id }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** ID of the open group (it may not be loaded yet, or may be gone). */
    val selectedHouseholdId: StateFlow<String?> = selectedId.asStateFlow()

    // Opens a group right after the user creates or joins it
    private val _openGroupEvents = Channel<String>(Channel.BUFFERED)
    val openGroupEvents: Flow<String> = _openGroupEvents.receiveAsFlow()

    val currentUserId: String?
        get() = user.value?.uid

    private val householdId: Flow<String?> = household.map { it?.id }.distinctUntilChanged()

    /*
     * Per-group data. Two details stop one group's data from flashing on another
     * group's screen when switching: onStart clears the value as soon as the group
     * changes, and replayExpirationMillis = 0 forgets the old value once nobody is
     * watching.
     */
    private val perGroup = SharingStarted.WhileSubscribed(
        stopTimeoutMillis = 5_000,
        replayExpirationMillis = 0
    )

    private fun <T> forGroup(empty: T, load: (String) -> Flow<T>): Flow<T> = householdId
        .flatMapLatest { id -> if (id == null) flowOf(empty) else load(id).onStart { emit(empty) } }

    val members: StateFlow<List<Member>> = forGroup(emptyList()) { repository.observeMembers(it) }
        .stateIn(viewModelScope, perGroup, emptyList())

    val categories: StateFlow<List<HouseholdCategory>> = forGroup(emptyList()) { repository.observeCategories(it) }
        .stateIn(viewModelScope, perGroup, emptyList())

    // One shared flow per group and month, so every screen showing that month
    // uses the same listener
    private val monthExpenseFlows = mutableMapOf<String, StateFlow<List<HouseholdExpense>>>()

    /** Expenses in [month] (1–12) of [year] for the open group. Only that month is read. */
    fun monthExpenses(month: Int, year: Int): StateFlow<List<HouseholdExpense>> {
        val id = selectedId.value ?: return MutableStateFlow(emptyList<HouseholdExpense>()).asStateFlow()
        return monthExpenseFlows.getOrPut("$id|${HouseholdRepository.budgetDocId(year, month)}") {
            repository.observeMonthExpenses(id, year, month)
                .stateIn(viewModelScope, perGroup, emptyList())
        }
    }

    /** Oldest expense date, which decides how many months the dashboard can page back. */
    val oldestExpenseDate: StateFlow<Long?> = forGroup<Long?>(null) { repository.observeOldestExpenseDate(it) }
        .stateIn(viewModelScope, perGroup, null)

    /**
     * Every expense of the open group. Trips only: a trip's history is short, and
     * its balances cover the whole trip, not a month.
     */
    fun allExpenses(): StateFlow<List<HouseholdExpense>> {
        val id = selectedId.value ?: return MutableStateFlow(emptyList<HouseholdExpense>()).asStateFlow()
        return monthExpenseFlows.getOrPut("$id|all") {
            repository.observeAllExpenses(id).stateIn(viewModelScope, perGroup, emptyList())
        }
    }

    /** One expense by ID, for the edit form. No value until loaded. */
    fun expense(expenseId: String): Flow<ExpenseLookup> = householdId
        .flatMapLatest { id ->
            if (id == null) flowOf(ExpenseLookup(null)) else repository.observeExpense(id, expenseId)
        }

    // All-time expense count per category, for the categories screen. Loaded on
    // demand with cheap count queries instead of downloading every expense.
    private val _categoryExpenseCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
    val categoryExpenseCounts: StateFlow<Map<String, Int>> = _categoryExpenseCounts.asStateFlow()

    fun refreshCategoryExpenseCounts(categoryIds: List<String>) {
        val id = household.value?.id ?: return
        if (categoryIds.isEmpty()) return
        viewModelScope.launch {
            _categoryExpenseCounts.value = repository.countExpensesByCategory(id, categoryIds)
        }
    }

    val recurring: StateFlow<List<HouseholdRecurring>> = forGroup(emptyList()) { repository.observeRecurring(it) }
        .stateIn(viewModelScope, perGroup, emptyList())

    fun getBudget(month: Int, year: Int): Flow<HouseholdBudget?> = householdId
        .flatMapLatest { id -> if (id == null) flowOf(null) else repository.observeBudget(id, month, year) }

    // Follows the calendar when the app stays open into a new month
    val currentMonthBudget: StateFlow<HouseholdBudget?> = CurrentMonth.value
        .flatMapLatest { (year, month) ->
            forGroup<HouseholdBudget?>(null) { repository.observeBudget(it, month, year) }
        }
        .stateIn(viewModelScope, perGroup, null)

    /**
     * The open group's currency: a trip's own, or a household's current month.
     * Use this for screens that aren't about one specific month.
     */
    val groupCurrency: StateFlow<String> = combine(household, currentMonthBudget) { h, budget ->
        if (h?.isTrip == true) h.currencySymbol else budget?.currencySymbol ?: "$"
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "$")

    // ---------------------------------------------------------------------
    // CSpend Plus
    // ---------------------------------------------------------------------

    /** The user's Plus status, as recorded by the server after checking with Google Play. */
    val entitlement: StateFlow<Entitlement> = user
        .flatMapLatest { u -> if (u == null) flowOf(Entitlement()) else repository.observeEntitlement(u.uid) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Entitlement())

    /**
     * Whether the free plan's group limit is switched on (config/plans, set in
     * the Firebase console). Off by default; the server enforces it either way.
     */
    val planConfig: StateFlow<PlanConfig> = user
        .flatMapLatest { u -> if (u == null) flowOf(PlanConfig()) else repository.observePlanConfig() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlanConfig())

    /** Monthly and yearly plans with local prices, loaded from Google Play. */
    val plans: StateFlow<BillingManager.PlansState> = billing.plans

    /** Short messages for the user about purchases; shown as toasts by the app. */
    enum class Notice {
        PURCHASE_PENDING, PURCHASE_FAILED, PLUS_ACTIVE, OTHER_ACCOUNT, NOTHING_TO_RESTORE,
        ACCOUNT_DELETED, WRONG_ACCOUNT_CHOSEN, GUEST_IN_USE, TOO_MANY_JOIN_ATTEMPTS,
        NEEDS_CONNECTION
    }

    private val _notices = Channel<Notice>(Channel.BUFFERED)
    val notices: Flow<Notice> = _notices.receiveAsFlow()

    private val _paywallEvents = Channel<Unit>(Channel.CONFLATED)
    /** Emits when the CSpend Plus screen should open. */
    val paywallEvents: Flow<Unit> = _paywallEvents.receiveAsFlow()

    fun openPaywall() {
        _paywallEvents.trySend(Unit)
    }

    /**
     * Whether the free plan still allows creating a group: with Plus always,
     * otherwise while the user has fewer than [FREE_OPEN_GROUPS] open groups
     * they created. The server checks this too; this only decides whether the
     * Create button opens the form or the paywall.
     */
    fun canCreateGroup(groups: List<Household>, entitlement: Entitlement, config: PlanConfig): Boolean {
        if (!config.freeLimitEnabled || entitlement.isActive) return true
        val uid = currentUserId ?: return false
        return groups.count { it.createdBy == uid && !it.archived } < FREE_OPEN_GROUPS
    }

    fun loadPlans() {
        viewModelScope.launch { billing.loadPlans() }
    }

    /** Opens Google Play's purchase sheet. [activity] must be an Activity. */
    fun startPurchase(activity: Activity, plan: BillingManager.PlanOption) {
        val uid = currentUserId ?: return
        billing.launchPurchase(activity, plan, uid)
    }

    /**
     * Sends every active Play purchase on this phone to the server. Restores Plus
     * on a new phone, and finishes a purchase whose check didn't go through
     * (Google refunds purchases that aren't confirmed within 3 days).
     */
    fun restorePurchases(announce: Boolean = false) {
        if (currentUserId == null) return
        viewModelScope.launch {
            val tokens = billing.activePurchaseTokens()
            if (tokens.isEmpty()) {
                if (announce) _notices.send(Notice.NOTHING_TO_RESTORE)
                return@launch
            }
            tokens.forEach { verify(it, announce) }
        }
    }

    private suspend fun verify(purchaseToken: String, announce: Boolean) {
        _isBusy.value = true
        try {
            repository.verifyPurchase(purchaseToken)
            if (announce) _notices.send(Notice.PLUS_ACTIVE)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val reason = ((e as? FirebaseFunctionsException)?.details as? Map<*, *>)?.get("reason")
            if (reason == "other_account") _notices.send(Notice.OTHER_ACCOUNT)
            else _error.value = messageFor(e)
        } finally {
            _isBusy.value = false
        }
    }

    // ---------------------------------------------------------------------
    // UI feedback
    // ---------------------------------------------------------------------

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    /** Translated messages only: raw exception text is English and technical. */
    private val _error = MutableStateFlow<UiMessage?>(null)
    val error: StateFlow<UiMessage?> = _error.asStateFlow()

    fun clearError() { _error.value = null }

    /**
     * Actions that wait for the server (Cloud Functions, sign-in), with the busy
     * spinner. [needsNetwork]: offline, fail at once with "You're offline" instead
     * of spinning until the call times out.
     */
    private fun runBusy(needsNetwork: Boolean = true, block: suspend () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                if (needsNetwork && !network.isOnline()) throw OfflineException()
                block()
            } catch (_: GetCredentialCancellationException) {
                // User closed the account picker — not an error worth showing
            } catch (e: Exception) {
                val reason = ((e as? FirebaseFunctionsException)?.details as? Map<*, *>)?.get("reason")
                if (HouseholdRepository.isFreeLimitError(e)) {
                    // Free plan used up: offer CSpend Plus instead of an error
                    openPaywall()
                } else if (reason == "too_many_attempts") {
                    // Too many wrong invite codes in an hour (the server's guessing guard)
                    _notices.send(Notice.TOO_MANY_JOIN_ATTEMPTS)
                } else {
                    _error.value = messageFor(e)
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    /**
     * Group data writes (expenses, categories, budgets...). Firestore saves them
     * on the phone immediately, and every screen updates at once; the upload to
     * the server happens in the background. So these never show the busy
     * spinner or disable buttons, even offline, where the upload can take hours.
     */
    private fun runWrite(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: NeedsConnectionException) {
                // Deleting a category or all history offline would only reach part of the data
                _notices.send(Notice.NEEDS_CONNECTION)
            } catch (e: Exception) {
                _error.value = messageFor(e)
            }
        }
    }

    // Declared after _isBusy and _error above, which these coroutines use
    init {
        // Results from Google Play's purchase sheet
        viewModelScope.launch {
            billing.events.collect { event ->
                when (event) {
                    is BillingManager.PurchaseEvent.Purchased -> verify(event.purchaseToken, announce = true)
                    BillingManager.PurchaseEvent.Pending -> _notices.send(Notice.PURCHASE_PENDING)
                    is BillingManager.PurchaseEvent.Failed -> _notices.send(Notice.PURCHASE_FAILED)
                    BillingManager.PurchaseEvent.Cancelled -> Unit
                    // Already subscribed: restore it, with a message either way
                    BillingManager.PurchaseEvent.AlreadyOwned -> restorePurchases(announce = true)
                }
            }
        }
        // Once per sign-in: link any purchase made on this Google account. Users
        // who never subscribed have none, so this costs them nothing.
        viewModelScope.launch {
            user.map { it?.uid }.distinctUntilChanged().filterNotNull().collect { restorePurchases() }
        }
    }

    // ---------------------------------------------------------------------
    // Monthly maintenance: runs whenever a group is opened
    // ---------------------------------------------------------------------

    init {
        viewModelScope.launch {
            householdId.filterNotNull().collect { id -> runMaintenance(id) }
        }
    }

    /** Call when the group screen opens so a device closed for weeks catches up. */
    fun refreshMaintenance() {
        val id = household.value?.id ?: return
        viewModelScope.launch { runMaintenance(id) }
    }

    // "householdId|yyyy-MM-dd" of each maintenance run that finished. Recurring
    // payments are due by the day, so one run per group per day is enough; without
    // this, every trip back to a group re-read all its recurring payments.
    private val finishedMaintenance = mutableSetOf<String>()

    // Opening the group screen triggers a run from both init and refreshMaintenance();
    // the lock makes the second one wait and then skip instead of repeating the reads.
    private val maintenanceLock = Mutex()

    private suspend fun runMaintenance(id: String) {
        // Trips have no monthly budget or recurring payments, and a closed or
        // locked group is read-only, so there's nothing to catch up
        val group = household.value?.takeIf { it.id == id } ?: return
        if (group.isTrip || group.isReadOnly) return
        maintenanceLock.withLock {
            val cal = Calendar.getInstance()
            val key = "$id|${cal.get(Calendar.YEAR)}-${cal.get(Calendar.MONTH) + 1}-${cal.get(Calendar.DAY_OF_MONTH)}"
            if (key in finishedMaintenance) return
            try {
                val budgetDone = repository.ensureBudgetExists(id, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1)
                val recurringDone = repository.generateDueRecurringExpenses(id)
                // Only mark the day done when both finished, so an offline attempt retries next open
                if (budgetDone && recurringDone) finishedMaintenance += key
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Best effort: retried on the next open
            }
        }
    }

    // ---------------------------------------------------------------------
    // Auth
    // ---------------------------------------------------------------------

    /** [activityContext] MUST be an Activity — see AuthManager. */
    fun signIn(activityContext: Context) = runBusy {
        authManager.signInWithGoogle(activityContext).getOrThrow()
    }

    fun signOut(activityContext: Context) = runBusy(needsNetwork = false) {
        authManager.signOut(activityContext)
    }

    /**
     * Deletes the user's CSpend account (Google Play requires this option).
     *
     * Asks them to pick their Google account again first: the server only
     * deletes after a fresh sign-in, and it confirms it's really them. If they
     * pick a different account, nothing is deleted.
     */
    fun deleteAccount(activityContext: Context) = runBusy {
        if (currentUserId == null) return@runBusy
        // Confirms without signing in: picking another account by mistake must not
        // switch this phone over to that account
        if (!authManager.confirmCurrentAccount(activityContext).getOrThrow()) {
            _notices.send(Notice.WRONG_ACCOUNT_CHOSEN)
            return@runBusy
        }
        repository.deleteAccount()
        selectedId.value = null
        authManager.signOut(activityContext)
        _notices.send(Notice.ACCOUNT_DELETED)
    }

    // ---------------------------------------------------------------------
    // Household lifecycle
    // ---------------------------------------------------------------------

    fun createHousehold(name: String, currencySymbol: String, type: String = Household.TYPE_HOUSEHOLD) = runBusy {
        openWhenListed(repository.createHousehold(name, currencySymbol, type))
    }

    /** Closes the open group (read-only for everyone) or reopens it. Creator only. */
    fun setArchived(archived: Boolean) {
        val id = household.value?.id ?: return
        runBusy { repository.setArchived(id, archived) }
    }

    /** Gives the open group a new invite code; the old one stops working. Creator only. */
    fun newInviteCode() {
        val id = household.value?.id ?: return
        runBusy { repository.newInviteCode(id) }
    }

    fun joinHousehold(inviteCode: String) = runBusy {
        openWhenListed(repository.joinHousehold(inviteCode))
    }

    /**
     * Opens a group the user just created or joined, once it shows up in their
     * list. A joined group arrives a moment later through the listener (the
     * server added us), and opening it before that would bounce straight back
     * to the list. If it takes too long, it simply appears in the list instead.
     */
    private suspend fun openWhenListed(householdId: String) {
        val listed = withTimeoutOrNull(15_000) {
            groups.first { list -> list?.any { it.id == householdId } == true }
        }
        if (listed != null) {
            selectHousehold(householdId)
            _openGroupEvents.send(householdId)
        }
    }

    /** Leaves the open group. Its screens then return to the group list. */
    fun leaveHousehold() {
        val id = household.value?.id ?: return
        runBusy { repository.leaveHousehold(id) }
    }

    fun setShowBalances(show: Boolean) {
        val id = household.value?.id ?: return
        runWrite { repository.setShowBalances(id, show) }
    }

    fun renameHousehold(newName: String) {
        val id = household.value?.id ?: return
        runWrite { repository.renameHousehold(id, newName) }
    }

    // ---------------------------------------------------------------------
    // Expenses
    // ---------------------------------------------------------------------

    /**
     * [splitWith]: IDs of the members and guests who share it equally.
     * [original]: set when it was paid in another currency (amount is already converted).
     */
    fun addExpense(
        amount: Double,
        categoryId: String,
        splitWith: List<String>,
        notes: String = "",
        paidBy: Member? = null,
        original: ForeignAmount? = null,
        date: Long = System.currentTimeMillis()
    ) {
        val id = household.value?.id ?: return
        runWrite {
            repository.addExpense(
                householdId = id,
                amount = amount,
                categoryId = categoryId,
                date = date,
                notes = notes,
                splitWith = splitWith,
                paidBy = paidBy?.id,
                paidByName = paidBy?.displayName,
                originalAmount = original?.amount,
                originalCurrency = original?.currency,
                exchangeRate = original?.rate
            )
        }
    }

    /** Undo for a delete: puts the same expense (same id) back. */
    fun restoreExpense(expense: HouseholdExpense) {
        val id = household.value?.id ?: return
        runWrite { repository.updateExpense(id, expense) }
    }

    // ---------------------------------------------------------------------
    // Guests: people without the app
    // ---------------------------------------------------------------------

    fun addGuest(name: String) {
        val id = household.value?.id ?: return
        if (name.isBlank()) return
        runWrite { repository.addGuest(id, name) }
    }

    /** Removes a guest who isn't part of any expense yet; otherwise tells the user why not. */
    fun removeGuest(guest: Member) {
        val id = household.value?.id ?: return
        runBusy {
            if (!repository.removeGuest(id, guest.id)) _notices.send(Notice.GUEST_IN_USE)
        }
    }

    /** "That's me": takes over a guest's expenses now that you've joined. */
    fun claimGuest(guest: Member) {
        val id = household.value?.id ?: return
        runBusy { repository.claimGuest(id, guest.id) }
    }

    fun updateExpense(expense: HouseholdExpense) {
        val id = household.value?.id ?: return
        runWrite { repository.updateExpense(id, expense) }
    }

    fun deleteExpense(expense: HouseholdExpense) {
        val id = household.value?.id ?: return
        runWrite { repository.deleteExpense(id, expense.id) }
    }

    // ---------------------------------------------------------------------
    // Categories
    // ---------------------------------------------------------------------

    fun addCategory(name: String, iconName: String = "category") {
        val id = household.value?.id ?: return
        runWrite { repository.addCategory(id, name, iconName) }
    }

    fun deleteCategory(category: HouseholdCategory) {
        val id = household.value?.id ?: return
        runWrite { repository.deleteCategory(id, category.id) }
    }

    fun updateCategoryBudget(categoryId: String, budget: Double?) {
        val id = household.value?.id ?: return
        runWrite { repository.updateCategoryBudget(id, categoryId, budget) }
    }

    // ---------------------------------------------------------------------
    // Recurring
    // ---------------------------------------------------------------------

    fun addRecurring(
        amount: Double,
        categoryId: String,
        name: String,
        notes: String = "",
        dayOfMonth: Int = 1,
        paidBy: Member? = null
    ) {
        val id = household.value?.id ?: return
        runWrite {
            repository.addRecurring(id, amount, categoryId, name, notes, dayOfMonth, paidBy?.id, paidBy?.displayName)
        }
    }

    fun deleteRecurring(recurring: HouseholdRecurring) {
        val id = household.value?.id ?: return
        runWrite { repository.deleteRecurring(id, recurring.id) }
    }

    // ---------------------------------------------------------------------
    // Budget / currency (always operate on the current month, like personal)
    // ---------------------------------------------------------------------

    fun updateBudgetLimit(newLimit: Double) {
        val id = household.value?.id ?: return
        val cal = Calendar.getInstance()
        runWrite { repository.updateBudgetLimit(id, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, newLimit) }
    }

    fun updateCurrency(symbol: String) {
        val group = household.value ?: return
        if (group.isTrip) {
            runWrite { repository.updateGroupCurrency(group.id, symbol) }
            return
        }
        val cal = Calendar.getInstance()
        runWrite { repository.updateCurrency(group.id, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, symbol) }
    }

    /**
     * Records that [from] paid [to] back [amount], from the Settle up screen.
     * [date] decides which month it counts toward in a household.
     */
    fun recordTransfer(from: Member, to: Member, amount: Double, date: Long = System.currentTimeMillis()) {
        val id = household.value?.id ?: return
        runWrite {
            repository.recordTransfer(id, from.id, from.displayName, to.id, to.displayName, amount, date)
        }
    }

    fun clearAllHistory() {
        val id = household.value?.id ?: return
        runWrite {
            repository.deleteAllExpenses(id)
            repository.deleteAllRecurring(id)
        }
    }

    // ---------------------------------------------------------------------
    // Statistics
    // ---------------------------------------------------------------------

    data class CategoryStats(
        val category: HouseholdCategory,
        val totalSpent: Double,
        val percentage: Double,
        val expenseCount: Int
    )

    /**
     * Per-member breakdown for a month (households) or the whole group (trips).
     * [balance] = totalPaid - fairShare, adjusted by settle-up payments. Positive
     * means others owe them; negative means they owe the group.
     */
    data class MemberStats(
        val member: Member,
        val totalPaid: Double,
        val fairShare: Double,
        val balance: Double,
        val expenseCount: Int
    )

    fun getCategoryStatistics(month: Int, year: Int): Flow<List<CategoryStats>> =
        combine(categories, monthExpenses(month, year)) { cats, exps ->
            val monthExpenses = exps.filter { it.isInMonth(month, year) && !it.isTransfer }
            val total = monthExpenses.sumOf { it.amount }
            cats.mapNotNull { cat ->
                val catExpenses = monthExpenses.filter { it.categoryId == cat.id }
                val catTotal = catExpenses.sumOf { it.amount }
                if (catTotal > 0) CategoryStats(
                    category = cat,
                    totalSpent = catTotal,
                    percentage = if (total > 0) catTotal / total * 100 else 0.0,
                    expenseCount = catExpenses.size
                ) else null
            }.sortedByDescending { it.totalSpent }
        }

    fun getMemberStatistics(month: Int, year: Int): Flow<List<MemberStats>> =
        combine(members, monthExpenses(month, year)) { mems, exps -> computeMemberStats(mems, exps, month, year) }

    /** Pure version used by the dashboard, which already holds members and expenses. */
    fun computeMemberStats(
        members: List<Member>,
        expenses: List<HouseholdExpense>,
        month: Int,
        year: Int
    ): List<MemberStats> = computeBalances(members, expenses.filter { it.isInMonth(month, year) })

    /**
     * Balances over exactly [expenses] (a month, or a whole trip).
     *
     * Each expense is split equally between the people in its splitWith list
     * (older expenses without one: the group's app members). A settle-up payment
     * isn't spending: it raises the payer's balance and lowers the receiver's by
     * the same amount, so once everyone pays what Settle up suggests, every
     * balance is zero.
     *
     * Everyone who still has money to settle is listed, including people who
     * have since left the group (shown by the name stored on their expenses),
     * so the balances always add up to zero.
     *
     * [MemberStats.fairShare] is each person's own share of the spending.
     */
    fun computeBalances(members: List<Member>, expenses: List<HouseholdExpense>): List<MemberStats> {
        val legacySplit = members.filter { !it.guest }.map { it.id }
        val paid = mutableMapOf<String, Double>()
        val owed = mutableMapOf<String, Double>()
        val transfersNet = mutableMapOf<String, Double>()
        val counts = mutableMapOf<String, Int>()
        val storedNames = mutableMapOf<String, String>()

        fun add(map: MutableMap<String, Double>, id: String, value: Double) {
            map[id] = (map[id] ?: 0.0) + value
        }

        for (expense in expenses) {
            if (expense.paidByName.isNotBlank()) storedNames.putIfAbsent(expense.paidBy, expense.paidByName)
            val receiver = expense.transferTo
            if (receiver != null) {
                if (expense.transferToName.isNotBlank()) storedNames.putIfAbsent(receiver, expense.transferToName)
                add(transfersNet, expense.paidBy, expense.amount)
                add(transfersNet, receiver, -expense.amount)
                continue
            }
            add(paid, expense.paidBy, expense.amount)
            counts[expense.paidBy] = (counts[expense.paidBy] ?: 0) + 1
            val sharers = expense.splitWith?.takeIf { it.isNotEmpty() } ?: legacySplit
            if (sharers.isEmpty()) continue
            val share = expense.amount / sharers.size
            sharers.forEach { add(owed, it, share) }
        }

        fun balance(id: String) = (paid[id] ?: 0.0) - (owed[id] ?: 0.0) + (transfersNet[id] ?: 0.0)

        val memberIds = members.map { it.id }.toSet()
        val formerWithMoney = (paid.keys + owed.keys + transfersNet.keys)
            .filter { it !in memberIds && abs(balance(it)) >= SETTLED_EPSILON }
            .map { Member(id = it, displayName = storedNames[it] ?: "") }

        return (members + formerWithMoney).map { person ->
            MemberStats(
                member = person,
                totalPaid = paid[person.id] ?: 0.0,
                fairShare = owed[person.id] ?: 0.0,
                balance = balance(person.id),
                expenseCount = counts[person.id] ?: 0
            )
        }.sortedByDescending { it.totalPaid }
    }
}

/** Open groups a user can have created without CSpend Plus. Must match functions/src/shared.ts. */
const val FREE_OPEN_GROUPS = 1

/**
 * Balances closer to zero than this count as settled. Splitting leaves
 * fractions of a cent (100 / 3), which can add up to a few cents after paying
 * back, more with uneven splits in big groups; nobody should be asked to
 * transfer 0.07.
 */
const val SETTLED_EPSILON = 0.10
private const val SETTLED_EPSILON_CENTS = 10L

/** One payment that Settle up suggests: [from] pays [to] [amount]. */
data class SettleTransfer(val from: Member, val to: Member, val amount: Double)

/**
 * The fewest payments that bring every balance to zero (or as close as cents
 * allow). Greedy: the biggest debtor pays the biggest creditor as much as one
 * of them needs, then repeat. With n people this needs at most n - 1 payments.
 *
 * Works in whole cents so floating-point leftovers like 0.0000001 never turn
 * into a "pay 0.00" row.
 */
fun settleUp(stats: List<HouseholdViewModel.MemberStats>): List<SettleTransfer> {
    val debtors = stats
        .map { it.member to -Math.round(it.balance * 100) }
        .filter { it.second > SETTLED_EPSILON_CENTS }
        .sortedByDescending { it.second }
        .toMutableList()
    val creditors = stats
        .map { it.member to Math.round(it.balance * 100) }
        .filter { it.second > SETTLED_EPSILON_CENTS }
        .sortedByDescending { it.second }
        .toMutableList()

    val result = mutableListOf<SettleTransfer>()
    var d = 0
    var c = 0
    while (d < debtors.size && c < creditors.size) {
        val (debtor, owes) = debtors[d]
        val (creditor, due) = creditors[c]
        val pay = minOf(owes, due)
        if (pay > 0) result += SettleTransfer(debtor, creditor, pay / 100.0)
        debtors[d] = debtor to owes - pay
        creditors[c] = creditor to due - pay
        if (debtors[d].second == 0L) d++
        if (creditors[c].second == 0L) c++
    }
    return result
}

/** True when this expense falls in the given month (1–12) and year. */
fun HouseholdExpense.isInMonth(month: Int, year: Int): Boolean =
    com.vlad.basedspendingtracker.util.isInMonth(date, month, year)

class HouseholdViewModelFactory(
    private val repository: HouseholdRepository,
    private val authManager: AuthManager,
    private val billing: BillingManager,
    private val network: NetworkStatus
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
        if (modelClass.isAssignableFrom(HouseholdViewModel::class.java)) {
            return HouseholdViewModel(repository, authManager, billing, network, extras.createSavedStateHandle()) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
