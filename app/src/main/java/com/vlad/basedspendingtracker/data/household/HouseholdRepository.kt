package com.vlad.basedspendingtracker.data.household

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.vlad.basedspendingtracker.util.monthRangeMillis
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.Calendar
import java.util.Locale
import kotlin.math.min

/**
 * All Firestore access for households lives here.
 *
 * Firestore's offline persistence is on by default on Android, so every write
 * below succeeds immediately against the local cache and syncs when online.
 * Reads via snapshot listeners also serve from cache first.
 */
class HouseholdRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    // Region must match the one set in functions/src/index.ts
    private val functions: FirebaseFunctions = FirebaseFunctions.getInstance(FUNCTIONS_REGION)
) {

    companion object {
        private const val TAG = "HouseholdRepository"
        const val FUNCTIONS_REGION = "europe-west1"


        // Writes per batch, safely under Firestore's limit of 500
        private const val BATCH_LIMIT = 400

        private const val GUEST_ID_CHARS ="abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"

        fun budgetDocId(year: Int, month: Int): String =
            String.format(Locale.US, "%04d_%02d", year, month)

        fun generatedMonthKey(year: Int, month: Int): String =
            String.format(Locale.US, "%04d-%02d", year, month)

        /** True when a Cloud Function refused because the free plan allows no more groups. */
        fun isFreeLimitError(e: Throwable): Boolean =
            e is FirebaseFunctionsException &&
                e.code == FirebaseFunctionsException.Code.FAILED_PRECONDITION &&
                (e.details as? Map<*, *>)?.get("reason") == "free_limit"
    }

    private val households get() = db.collection("households")
    private fun household(id: String) = households.document(id)

    val uid: String?
        get() = auth.currentUser?.uid

    /**
     * The name stored on what this user adds. A Google account without a name
     * falls back to the part of the email before "@": every member sees this
     * name, so never the whole address, and never a fixed English word.
     * Must match displayNameOf in functions/src/groups.ts.
     */
    val displayName: String
        get() = auth.currentUser?.displayName?.takeIf { it.isNotBlank() }
            ?: auth.currentUser?.email?.substringBefore('@')?.takeIf { it.isNotBlank() }
            ?: ""

    // ---------------------------------------------------------------------
    // Observing
    // ---------------------------------------------------------------------

    /**
     * Every group this user belongs to, newest first. One read per group, and
     * only the group documents themselves: no expenses are loaded for the list.
     */
    fun observeMyHouseholds(userId: String): Flow<List<Household>> = callbackFlow {
        val registration = households
            .whereArrayContains("memberIds", userId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    // Not "no groups": sending an empty list would bounce open group
                    // screens and zero the group share in the personal budget and the
                    // widget. Keep the last good list; with none yet, the group screen
                    // says it can't load (HouseholdUiState.Unavailable).
                    Log.w(TAG, "Group list listener failed", error)
                    return@addSnapshotListener
                }
                // An empty result served only from the local cache doesn't mean
                // "no groups": on a fresh install or while offline the cache is
                // simply empty. Wait for the server's answer instead of flashing
                // an empty list.
                if (snapshot?.isEmpty == true && snapshot.metadata.isFromCache) {
                    return@addSnapshotListener
                }
                val list = snapshot?.toObjects(Household::class.java) ?: emptyList()
                trySend(list.sortedByDescending { it.createdAt })
            }
        awaitClose { registration.remove() }
    }

    fun observeMembers(householdId: String): Flow<List<Member>> =
        household(householdId).collection("members")
            .orderBy("joinedAt")
            .listenList(Member::class.java)

    fun observeCategories(householdId: String): Flow<List<HouseholdCategory>> =
        household(householdId).collection("categories")
            .orderBy("name")
            .listenList(HouseholdCategory::class.java)

    /*
     * Expenses are read one month at a time, never the whole history.
     *
     * Firestore bills one read per document a listener returns. Listening to the
     * full collection made every app open cost the group's entire history, which
     * grows forever. A month-sized query keeps the cost per open flat no matter
     * how old the group is. Identical queries share one listener inside the SDK,
     * so the dashboard and statistics screens watching the same month cost nothing
     * extra.
     */

    fun observeMonthExpenses(householdId: String, year: Int, month: Int): Flow<List<HouseholdExpense>> {
        val (start, end) = monthRangeMillis(year, month)
        return household(householdId).collection("expenses")
            .whereGreaterThanOrEqualTo("date", start)
            .whereLessThan("date", end)
            .orderBy("date", Query.Direction.DESCENDING)
            .listenList(HouseholdExpense::class.java)
    }

    /**
     * Every expense in the group. Only for trips: they're bounded in time (days or
     * weeks), so the whole history is small, and balances span the whole trip.
     */
    fun observeAllExpenses(householdId: String): Flow<List<HouseholdExpense>> =
        household(householdId).collection("expenses")
            .orderBy("date", Query.Direction.DESCENDING)
            .listenList(HouseholdExpense::class.java)

    /** Date of the group's oldest expense (null if none). One document read, for month paging. */
    fun observeOldestExpenseDate(householdId: String): Flow<Long?> = callbackFlow {
        val registration = household(householdId).collection("expenses")
            .orderBy("date", Query.Direction.ASCENDING)
            .limit(1)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "Oldest expense listener failed", error)
                    return@addSnapshotListener
                }
                trySend(snapshot?.documents?.firstOrNull()?.getLong("date"))
            }
        awaitClose { registration.remove() }
    }

    /**
     * A single expense, for the edit form, so editing works for any month.
     * Emits [ExpenseLookup.expense] = null only once the server confirms it's gone,
     * not for a cache miss.
     */
    fun observeExpense(householdId: String, expenseId: String): Flow<ExpenseLookup> = callbackFlow {
        val registration = household(householdId).collection("expenses").document(expenseId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "Expense listener failed", error)
                    trySend(ExpenseLookup(null))
                    return@addSnapshotListener
                }
                if (snapshot?.exists() != true && snapshot?.metadata?.isFromCache == true) {
                    return@addSnapshotListener
                }
                trySend(ExpenseLookup(snapshot?.toObject(HouseholdExpense::class.java)))
            }
        awaitClose { registration.remove() }
    }

    /**
     * All-time expense count per category, using Firestore count queries: each
     * costs one read per 1,000 matching expenses instead of one read per expense.
     * Returns an empty map when offline (counts are only informational).
     */
    suspend fun countExpensesByCategory(householdId: String, categoryIds: List<String>): Map<String, Int> =
        try {
            coroutineScope {
                val col = household(householdId).collection("expenses")
                categoryIds.map { id ->
                    async {
                        id to col.whereEqualTo("categoryId", id)
                            .count()
                            .get(AggregateSource.SERVER)
                            .await()
                            .count.toInt()
                    }
                }.awaitAll().toMap()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Category counts unavailable", e)
            emptyMap()
        }

    fun observeRecurring(householdId: String): Flow<List<HouseholdRecurring>> =
        household(householdId).collection("recurring")
            .orderBy("name")
            .listenList(HouseholdRecurring::class.java)

    fun observeBudget(householdId: String, month: Int, year: Int): Flow<HouseholdBudget?> = callbackFlow {
        val registration = household(householdId).collection("budgets")
            .document(budgetDocId(year, month))
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "Budget listener failed", error)
                    trySend(null)
                    return@addSnapshotListener
                }
                trySend(snapshot?.toObject(HouseholdBudget::class.java))
            }
        awaitClose { registration.remove() }
    }

    private fun <T> Query.listenList(clazz: Class<T>): Flow<List<T>> = callbackFlow {
        val registration = addSnapshotListener { snapshot, error ->
            if (error != null) {
                Log.w(TAG, "List listener failed", error)
                trySend(emptyList())
                return@addSnapshotListener
            }
            trySend(snapshot?.toObjects(clazz) ?: emptyList())
        }
        awaitClose { registration.remove() }
    }

    // ---------------------------------------------------------------------
    // CSpend Plus
    // ---------------------------------------------------------------------

    /**
     * The user's CSpend Plus status (users/{uid}), written by Cloud Functions
     * after checking with Google Play. One document read, then only changes.
     */
    fun observeEntitlement(userId: String): Flow<Entitlement> = callbackFlow {
        val registration = db.collection("users").document(userId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "Entitlement listener failed", error)
                    return@addSnapshotListener
                }
                trySend(snapshot?.toObject(Entitlement::class.java) ?: Entitlement())
            }
        awaitClose { registration.remove() }
    }

    /**
     * Deletes the signed-in user's CSpend account on the server: leaves every
     * group, removes their Plus record, and deletes the sign-in account.
     * The server only accepts a sign-in from the last few minutes, so the caller
     * signs in again right before this.
     */
    suspend fun deleteAccount() {
        functions.getHttpsCallable("deleteAccount").call().await()
    }

    /** The free-plan switch (config/plans). One read, then only changes. Off if missing. */
    fun observePlanConfig(): Flow<PlanConfig> = callbackFlow {
        val registration = db.collection("config").document("plans")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "Plan config listener failed", error)
                    return@addSnapshotListener
                }
                trySend(snapshot?.toObject(PlanConfig::class.java) ?: PlanConfig())
            }
        awaitClose { registration.remove() }
    }

    /** Sends a Play purchase token to the server, which checks it with Google and records it. */
    suspend fun verifyPurchase(purchaseToken: String) {
        functions.getHttpsCallable("verifyPurchase")
            .call(hashMapOf("purchaseToken" to purchaseToken))
            .await()
    }

    // ---------------------------------------------------------------------
    // Household lifecycle
    // ---------------------------------------------------------------------

    /**
     * Creates a group through the createHousehold Cloud Function, which checks
     * the free plan's limit, then writes the group, its first member, default
     * categories and (for households) this month's budget.
     *
     * Throws [FirebaseFunctionsException] with details reason "free_limit" when
     * the user needs CSpend Plus for another group (see [isFreeLimitError]).
     */
    suspend fun createHousehold(
        name: String,
        currencySymbol: String,
        type: String = Household.TYPE_HOUSEHOLD
    ): String {
        val cal = Calendar.getInstance()
        val payload = hashMapOf(
            "name" to name.trim(),
            "currencySymbol" to currencySymbol,
            "type" to type,
            // The phone's own month, so the first budget matches the user's calendar
            "year" to cal.get(Calendar.YEAR),
            "month" to cal.get(Calendar.MONTH) + 1
        )
        val result = functions.getHttpsCallable("createHousehold").call(payload).await()
        val data = result.getData() as? Map<*, *> ?: error("Unexpected response from createHousehold")
        return data["householdId"] as? String ?: error("createHousehold returned no householdId")
    }

    /** Joins via Cloud Function (the only path that can modify memberIds). */
    suspend fun joinHousehold(inviteCode: String): String {
        val payload = hashMapOf("inviteCode" to inviteCode.trim().uppercase(Locale.US))
        val result = functions.getHttpsCallable("joinHousehold").call(payload).await()
        val data = result.getData() as? Map<*, *> ?: error("Unexpected response from joinHousehold")
        return data["householdId"] as? String ?: error("joinHousehold returned no householdId")
    }

    /** Leaves via Cloud Function. If you were the last member, the group is deleted. */
    suspend fun leaveHousehold(householdId: String) {
        functions.getHttpsCallable("leaveHousehold")
            .call(hashMapOf("householdId" to householdId))
            .await()
    }

    suspend fun renameHousehold(householdId: String, newName: String) {
        household(householdId).update("name", newName.trim()).await()
    }

    /**
     * Closes (read-only for everyone) or reopens a group. Creator only. Goes
     * through a Cloud Function because reopening counts against the free plan's
     * limit, and closing can unlock another of the creator's groups.
     */
    suspend fun setArchived(householdId: String, archived: Boolean) {
        functions.getHttpsCallable("setHouseholdClosed")
            .call(hashMapOf("householdId" to householdId, "closed" to archived))
            .await()
    }

    /**
     * Replaces the group's invite code (creator only, on the server). The old code
     * and link stop working; the group listener picks up the new one.
     */
    suspend fun newInviteCode(householdId: String) {
        functions.getHttpsCallable("newInviteCode")
            .call(hashMapOf("householdId" to householdId))
            .await()
    }

    /** Show or hide balances on a household's dashboard (one setting for the whole group). */
    suspend fun setShowBalances(householdId: String, show: Boolean) {
        household(householdId).update("showBalances", show).await()
    }

    /** Trip currency. Households keep theirs on each month's budget instead. */
    suspend fun updateGroupCurrency(householdId: String, symbol: String) {
        household(householdId).update("currencySymbol", symbol).await()
    }

    // ---------------------------------------------------------------------
    // Expenses
    // ---------------------------------------------------------------------

    /**
     * [paidBy]/[paidByName] default to the signed-in user, but can be set to any
     * member — handy when one person logs an expense the other paid for.
     */
    /**
     * Adds an expense. [splitWith] is who shares it (equally).
     *
     * The expense is saved on the phone immediately and shows up in every
     * listener at once; Firestore uploads it when there's a connection. With
     * [waitForServer] false this returns right away, which the widget's
     * quick-add needs (it closes straight after, possibly offline).
     */
    suspend fun addExpense(
        householdId: String,
        amount: Double,
        categoryId: String,
        date: Long,
        notes: String,
        splitWith: List<String>,
        paidBy: String? = null,
        paidByName: String? = null,
        originalAmount: Double? = null,
        originalCurrency: String? = null,
        exchangeRate: Double? = null,
        waitForServer: Boolean = true
    ) {
        val userId = uid ?: error("Not signed in")
        val task = household(householdId).collection("expenses").document().set(
            HouseholdExpense(
                amount = amount,
                categoryId = categoryId,
                date = date,
                notes = notes,
                paidBy = paidBy ?: userId,
                paidByName = paidByName ?: displayName,
                splitWith = splitWith,
                originalAmount = originalAmount,
                originalCurrency = originalCurrency,
                exchangeRate = exchangeRate
            )
        )
        if (waitForServer) task.await()
    }

    // ---------------------------------------------------------------------
    // Guests: people without the app
    // ---------------------------------------------------------------------

    /** Adds someone by name, so they can pay and share expenses without the app. */
    suspend fun addGuest(householdId: String, name: String) {
        val id = Member.GUEST_PREFIX + (1..12).map { GUEST_ID_CHARS.random() }.joinToString("")
        household(householdId).collection("members").document(id)
            .set(Member(displayName = name.trim().take(40), joinedAt = System.currentTimeMillis(), guest = true))
            .await()
    }

    /**
     * Removes a guest, but only if no expense or payment mentions them: removing
     * someone who's part of the numbers would quietly change everyone's balance.
     * Returns false (and removes nothing) when they're still in use.
     */
    suspend fun removeGuest(householdId: String, guestId: String): Boolean {
        val expenses = household(householdId).collection("expenses")
        val uses = coroutineScope {
            listOf(
                async { expenses.whereEqualTo("paidBy", guestId).count().get(AggregateSource.SERVER).await().count },
                async { expenses.whereEqualTo("transferTo", guestId).count().get(AggregateSource.SERVER).await().count },
                async { expenses.whereArrayContains("splitWith", guestId).count().get(AggregateSource.SERVER).await().count }
            ).awaitAll().sum()
        }
        if (uses > 0) return false
        household(householdId).collection("members").document(guestId).delete().await()
        return true
    }

    /** "That's me": the caller takes over a guest's expenses and payments (Cloud Function). */
    suspend fun claimGuest(householdId: String, guestId: String) {
        functions.getHttpsCallable("claimGuest")
            .call(hashMapOf("householdId" to householdId, "guestId" to guestId))
            .await()
    }

    // ---------------------------------------------------------------------
    // Widget quick-add: cache first, so the dialog never waits on the network
    // ---------------------------------------------------------------------

    /**
     * Open groups the user can add to, newest first, from the phone's copy when
     * possible. [fresh]: straight from the server instead (the phone's copy can be
     * days old). Null when it couldn't be loaded.
     */
    suspend fun quickAddGroups(userId: String, fresh: Boolean = false): List<Household>? {
        val query = households.whereArrayContains("memberIds", userId)
        val snapshot = load(fresh) { source -> query.get(source).await() } ?: return null
        return snapshot.toObjects(Household::class.java)
            .filter { !it.isReadOnly }
            .sortedByDescending { it.createdAt }
    }

    /**
     * Categories, participants and currency for adding to [group] from the widget.
     * [fresh]: from the server, and null if that fails, so a failed check never
     * replaces what's shown with nothing.
     */
    suspend fun quickAddDetails(group: Household, fresh: Boolean = false): QuickAddDetails? {
        val hh = household(group.id)
        val categoryDocs = load(fresh) { hh.collection("categories").orderBy("name").get(it).await() }
        // Members and guests, in the order they joined (the widget lists them by name)
        val memberDocs = load(fresh) { hh.collection("members").get(it).await() }
        if (fresh && (categoryDocs == null || memberDocs == null)) return null
        val categories = categoryDocs?.toObjects(HouseholdCategory::class.java).orEmpty()
        val members = memberDocs?.toObjects(Member::class.java).orEmpty()
            .sortedBy { it.joinedAt }
        val currency = if (group.isTrip) group.currencySymbol else {
            val cal = Calendar.getInstance()
            val budgetDoc = budgetDocId(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1)
            load(fresh) { hh.collection("budgets").document(budgetDoc).get(it).await().takeIf { d -> d.exists() } }
                ?.getString("currencySymbol") ?: group.currencySymbol
        }
        return QuickAddDetails(categories, members, currency)
    }

    /**
     * Reads from the phone's cache first (free and instant), and only asks the
     * server when the cache has nothing. Null when neither works (offline and
     * never loaded).
     */
    private suspend fun <T> load(fresh: Boolean, read: suspend (Source) -> T?): T? =
        if (fresh) {
            try { read(Source.SERVER) } catch (_: Exception) { null }
        } else cacheFirst(read)

    private suspend fun <T> cacheFirst(read: suspend (Source) -> T?): T? {
        val cached = try { read(Source.CACHE) } catch (_: Exception) { null }
        val usable = when (cached) {
            null -> false
            is com.google.firebase.firestore.QuerySnapshot -> !cached.isEmpty
            else -> true
        }
        if (usable) return cached
        return try { read(Source.DEFAULT) } catch (_: Exception) { cached }
    }

    /**
     * Records a settle-up payment: [fromId] gave [amount] to [toId]. Stored as an
     * expense with [HouseholdExpense.transferTo] set, so it syncs and can be
     * deleted like any expense, but it only moves balances.
     */
    suspend fun recordTransfer(
        householdId: String,
        fromId: String,
        fromName: String,
        toId: String,
        toName: String,
        amount: Double,
        date: Long = System.currentTimeMillis()
    ) {
        household(householdId).collection("expenses").add(
            HouseholdExpense(
                amount = amount,
                categoryId = "",
                date = date,
                paidBy = fromId,
                paidByName = fromName,
                transferTo = toId,
                transferToName = toName
            )
        ).await()
    }

    /** Saves [expense] under its id. Also used to undo a delete: the same document comes back. */
    suspend fun updateExpense(householdId: String, expense: HouseholdExpense) {
        require(expense.id.isNotBlank()) { "Expense must have an id to update" }
        household(householdId).collection("expenses").document(expense.id).set(expense).await()
    }

    suspend fun deleteExpense(householdId: String, expenseId: String) {
        household(householdId).collection("expenses").document(expenseId).delete().await()
    }

    suspend fun deleteAllExpenses(householdId: String) {
        // From the server: offline, the cache holds only recently viewed months,
        // so a "delete everything" would quietly leave the rest behind
        val snapshot = serverGet(household(householdId).collection("expenses"))
        snapshot.documents.chunked(BATCH_LIMIT).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { batch.delete(it.reference) }
            batch.commit().await()
        }
    }

    /** A full, current result from the server, or [NeedsConnectionException] when offline. */
    private suspend fun serverGet(query: Query): QuerySnapshot = try {
        query.get(Source.SERVER).await()
    } catch (e: FirebaseFirestoreException) {
        if (e.code == FirebaseFirestoreException.Code.UNAVAILABLE) throw NeedsConnectionException()
        throw e
    }

    // ---------------------------------------------------------------------
    // Categories
    // ---------------------------------------------------------------------

    suspend fun addCategory(householdId: String, name: String, iconName: String) {
        household(householdId).collection("categories")
            .add(HouseholdCategory(name = name.trim(), iconName = iconName, custom = true))
            .await()
    }

    /**
     * Mirrors Room's ON DELETE CASCADE: removes the category plus its expenses and
     * recurring payments.
     *
     * Needs a connection: offline, the cache holds only some of the category's
     * expenses, and the rest would be left pointing at a category that's gone.
     * Deletes in chunks (Firestore allows 500 writes per batch), with the category
     * itself in the last one, so if a chunk fails the category is still there and
     * deleting it again finishes the job.
     */
    suspend fun deleteCategory(householdId: String, categoryId: String) {
        val hh = household(householdId)
        val expenses = serverGet(hh.collection("expenses").whereEqualTo("categoryId", categoryId))
        val recurring = serverGet(hh.collection("recurring").whereEqualTo("categoryId", categoryId))

        val refs = expenses.documents.map { it.reference } + recurring.documents.map { it.reference } +
            hh.collection("categories").document(categoryId)
        refs.chunked(BATCH_LIMIT).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { batch.delete(it) }
            batch.commit().await()
        }
    }

    suspend fun updateCategoryBudget(householdId: String, categoryId: String, budget: Double?) {
        // update(), not a merge: a category another member just deleted must not come
        // back as a stub. If it's gone, there's nothing to set a budget on.
        try {
            household(householdId).collection("categories").document(categoryId)
                .update("monthlyBudget", budget)
                .await()
        } catch (e: FirebaseFirestoreException) {
            if (e.code != FirebaseFirestoreException.Code.NOT_FOUND) throw e
        }
    }

    // ---------------------------------------------------------------------
    // Recurring payments
    // ---------------------------------------------------------------------

    suspend fun addRecurring(
        householdId: String,
        amount: Double,
        categoryId: String,
        name: String,
        notes: String,
        dayOfMonth: Int,
        paidBy: String? = null,
        paidByName: String? = null
    ) {
        val userId = uid ?: error("Not signed in")
        household(householdId).collection("recurring").add(
            HouseholdRecurring(
                amount = amount,
                categoryId = categoryId,
                name = name.trim(),
                notes = notes,
                dayOfMonth = dayOfMonth.coerceIn(1, 31),
                createdBy = userId,
                createdByName = displayName,
                createdAt = System.currentTimeMillis(),
                paidBy = paidBy ?: userId,
                paidByName = paidByName ?: displayName
            )
        ).await()
        // Generate this month's expense right away if the due day has passed
        generateDueRecurringExpenses(householdId)
    }

    suspend fun deleteRecurring(householdId: String, recurringId: String) {
        household(householdId).collection("recurring").document(recurringId).delete().await()
    }

    suspend fun deleteAllRecurring(householdId: String) {
        val snapshot = household(householdId).collection("recurring").get().await()
        val batch = db.batch()
        snapshot.documents.forEach { batch.delete(it.reference) }
        batch.commit().await()
    }

    /**
     * Generates expenses for every recurring payment whose due day has passed,
     * for every month from (lastGenerated + 1) up to the current month.
     *
     * Safe to call from multiple devices: expense docs use the deterministic ID
     * "{recurringId}_{yyyy}_{MM}", so a second device's write is a no-op, and
     * [HouseholdRecurring.lastGenerated] prevents re-creating deleted ones.
     *
     * Returns false if it had to stop early (offline), so the caller can retry.
     */
    suspend fun generateDueRecurringExpenses(householdId: String): Boolean {
        val hh = household(householdId)
        val recurringList = hh.collection("recurring").get().await()
            .toObjects(HouseholdRecurring::class.java)
        if (recurringList.isEmpty()) return true
        var complete = true
        var participants: List<String>? = null

        val now = Calendar.getInstance()
        val nowYear = now.get(Calendar.YEAR)
        val nowMonth = now.get(Calendar.MONTH) + 1
        val nowDay = now.get(Calendar.DAY_OF_MONTH)

        for (rec in recurringList) {
            val cursor = Calendar.getInstance().apply {
                timeInMillis = if (rec.createdAt > 0) rec.createdAt else now.timeInMillis
                set(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 12); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            // Resume from the month after the last one we generated
            if (rec.lastGenerated.isNotBlank()) {
                val parts = rec.lastGenerated.split("-")
                if (parts.size == 2) {
                    cursor.set(Calendar.YEAR, parts[0].toInt())
                    cursor.set(Calendar.MONTH, parts[1].toInt() - 1)
                    cursor.add(Calendar.MONTH, 1)
                }
            }

            var newLastGenerated = rec.lastGenerated

            while (isMonthOnOrBefore(cursor, nowYear, nowMonth)) {
                val year = cursor.get(Calendar.YEAR)
                val month = cursor.get(Calendar.MONTH) + 1
                val dueDay = min(rec.dayOfMonth, cursor.getActualMaximum(Calendar.DAY_OF_MONTH))
                val isCurrentMonth = year == nowYear && month == nowMonth

                // Not due yet this month — stop here, we'll pick it up later
                if (isCurrentMonth && nowDay < dueDay) break

                // Who is in the group now (read once per run, only when something is due).
                // A list without this user means the read came from an empty or stale
                // cache: stop rather than act on it.
                val people = try {
                    participants ?: hh.collection("members").get().await().documents.map { it.id }
                        .also { participants = it }
                } catch (_: Exception) {
                    complete = false
                    break
                }
                if (uid == null || uid !in people) {
                    complete = false
                    break
                }

                // The payer left the group or deleted their account: paused. Generating it
                // would make everyone else owe a person who will never be paid back. The
                // month is still marked done, so it doesn't pile up if they rejoin.
                if (rec.effectivePaidBy !in people) {
                    newLastGenerated = generatedMonthKey(year, month)
                    cursor.add(Calendar.MONTH, 1)
                    continue
                }

                val docId = "${rec.id}_${budgetDocId(year, month)}"
                val docRef = hh.collection("expenses").document(docId)

                // If we can't tell (e.g. offline and not cached), stop here rather than
                // assume it's missing: writing it anyway could overwrite an expense
                // someone already edited. lastGenerated isn't advanced, so the next
                // run picks this month up again.
                val alreadyExists = try {
                    docRef.get().await().exists()
                } catch (_: Exception) {
                    complete = false
                    break
                }
                if (!alreadyExists) {
                    val expenseDate = (cursor.clone() as Calendar).apply {
                        set(Calendar.DAY_OF_MONTH, dueDay)
                    }.timeInMillis

                    // Split between whoever is in the group when the payment is due
                    val splitWith = people

                    docRef.set(
                        HouseholdExpense(
                            amount = rec.amount,
                            categoryId = rec.categoryId,
                            date = expenseDate,
                            notes = if (rec.notes.isNotBlank()) "${rec.name} - ${rec.notes}" else rec.name,
                            paidBy = rec.effectivePaidBy,
                            paidByName = rec.effectivePaidByName,
                            recurringId = rec.id,
                            splitWith = splitWith
                        )
                    ).await()
                }

                newLastGenerated = generatedMonthKey(year, month)
                cursor.add(Calendar.MONTH, 1)
            }

            if (newLastGenerated != rec.lastGenerated) {
                // update(), not a merge: a payment another member just deleted must stay
                // deleted, not come back as a stub. Its NOT_FOUND is fine; the rest go on.
                try {
                    hh.collection("recurring").document(rec.id)
                        .update("lastGenerated", newLastGenerated)
                        .await()
                } catch (e: FirebaseFirestoreException) {
                    if (e.code != FirebaseFirestoreException.Code.NOT_FOUND) throw e
                }
            }
        }
        return complete
    }

    private fun isMonthOnOrBefore(cursor: Calendar, year: Int, month: Int): Boolean {
        val cy = cursor.get(Calendar.YEAR)
        val cm = cursor.get(Calendar.MONTH) + 1
        return cy < year || (cy == year && cm <= month)
    }

    // ---------------------------------------------------------------------
    // Budgets
    // ---------------------------------------------------------------------

    /**
     * Creates the budget doc for [year]/[month] if missing, copying limit and
     * currency from the most recent earlier month. Idempotent across devices
     * because the doc ID is deterministic.
     *
     * Returns false if it couldn't tell whether the budget exists (offline).
     */
    suspend fun ensureBudgetExists(householdId: String, year: Int, month: Int, fallbackCurrency: String = "$"): Boolean {
        val budgets = household(householdId).collection("budgets")
        val targetId = budgetDocId(year, month)
        val targetRef = budgets.document(targetId)

        // Free check first: the dashboard's budget listener usually has this month's
        // doc in the local cache already, and cache reads aren't billed.
        val cachedExists = try {
            targetRef.get(Source.CACHE).await().exists()
        } catch (_: Exception) {
            false // not in the cache; ask the server below
        }
        if (cachedExists) return true

        // If either lookup fails (offline, nothing cached), do nothing. Guessing
        // "doesn't exist" here used to write a 0 budget over the real one on sync.
        val exists = try {
            targetRef.get().await().exists()
        } catch (e: Exception) {
            Log.w(TAG, "Budget check failed for $targetId", e)
            return false
        }
        if (exists) return true

        // Doc IDs are "yyyy_MM", so string ordering == chronological ordering
        val previous = try {
            budgets.whereLessThan(FieldPath.documentId(), targetId)
                .orderBy(FieldPath.documentId(), Query.Direction.DESCENDING)
                .limit(1)
                .get().await()
                .documents.firstOrNull()
                ?.toObject(HouseholdBudget::class.java)
        } catch (e: Exception) {
            Log.w(TAG, "Previous budget lookup failed before $targetId", e)
            return false
        }

        // In a transaction: if another member's phone created this month a moment ago
        // and already changed its limit, a plain set() would put last month's back
        val newBudget = HouseholdBudget(
            month = month,
            year = year,
            monthlyLimit = previous?.monthlyLimit ?: 0.0,
            currencySymbol = previous?.currencySymbol ?: fallbackCurrency
        )
        return try {
            db.runTransaction { tx ->
                if (!tx.get(targetRef).exists()) tx.set(targetRef, newBudget)
            }.await()
            true
        } catch (e: Exception) {
            // Transactions need the server. If the connection drops here, report
            // "couldn't tell" like the checks above, instead of failing the caller
            // (writeBudgetField still saves its change with a merge write).
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.w(TAG, "Creating budget $targetId failed", e)
            false
        }
    }

    suspend fun updateBudgetLimit(householdId: String, year: Int, month: Int, newLimit: Double) =
        writeBudgetField(householdId, year, month, "monthlyLimit", newLimit)

    suspend fun updateCurrency(householdId: String, year: Int, month: Int, symbol: String) =
        writeBudgetField(householdId, year, month, "currencySymbol", symbol)

    /**
     * Sets one field of a month's budget. A merge write, not update(): if
     * ensureBudgetExists couldn't create the month (old group with no record
     * for this month yet, or a failed lookup), update() would throw NOT_FOUND.
     * A merge creates the record instead and never touches the other fields.
     */
    private suspend fun writeBudgetField(householdId: String, year: Int, month: Int, field: String, value: Any) {
        ensureBudgetExists(householdId, year, month)
        household(householdId).collection("budgets")
            .document(budgetDocId(year, month))
            .set(mapOf("year" to year, "month" to month, field to value), SetOptions.merge())
            .await()
    }
}

/** What the widget needs to add an expense to one group. */
data class QuickAddDetails(
    val categories: List<HouseholdCategory>,
    /** Members and guests, oldest first: who a widget expense can be split between */
    val members: List<Member>,
    val currencySymbol: String
)

/** A change that needs the full, current data from the server, attempted offline. */
class NeedsConnectionException : Exception("Needs a connection")
