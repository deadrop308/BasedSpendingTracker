package com.vlad.basedspendingtracker.data.household

import android.content.Context
import androidx.core.content.edit
import com.vlad.basedspendingtracker.data.rates.CurrencyCodes
import com.vlad.basedspendingtracker.data.rates.ExchangeRates
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlin.math.roundToLong

/** How a group's spending shows in your personal budget. */
enum class ShareMode {
    /** Not at all: the group stays separate (the default) */
    OFF,
    /** Your share of every expense you're part of, whoever paid */
    SHARE,
    /** Every expense you paid, in full; paying back and getting paid back you log yourself */
    FULL
}

/**
 * Each group's [ShareMode], kept on this phone: it's a personal choice, not the
 * group's. Every group is [ShareMode.OFF] until changed.
 */
object GroupShareSettings {
    private const val PREFS = "group_shares"
    // Groups set to "My share" (the key from when it was a plain on/off switch)
    private const val KEY_SHARE = "enabled_group_ids"
    // Groups set to "Full amount I paid"
    private const val KEY_FULL = "full_group_ids"
    private var modesFlow: MutableStateFlow<Map<String, ShareMode>>? = null

    /** Group id to its mode (groups left OFF aren't listed), updated the moment it changes. */
    fun modes(context: Context): StateFlow<Map<String, ShareMode>> = state(context).asStateFlow()

    private fun state(context: Context): MutableStateFlow<Map<String, ShareMode>> =
        modesFlow ?: MutableStateFlow(load(context)).also { modesFlow = it }

    private fun load(context: Context): Map<String, ShareMode> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val share = prefs.getStringSet(KEY_SHARE, emptySet()).orEmpty()
        val full = prefs.getStringSet(KEY_FULL, emptySet()).orEmpty()
        return share.associateWith { ShareMode.SHARE } + full.associateWith { ShareMode.FULL }
    }

    fun mode(context: Context, groupId: String): ShareMode = modes(context).value[groupId] ?: ShareMode.OFF

    fun set(context: Context, groupId: String, mode: ShareMode) {
        val flow = state(context)
        val now = if (mode == ShareMode.OFF) flow.value - groupId else flow.value + (groupId to mode)
        flow.value = now
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putStringSet(KEY_SHARE, now.filterValues { it == ShareMode.SHARE }.keys)
            .putStringSet(KEY_FULL, now.filterValues { it == ShareMode.FULL }.keys)
            .apply()
    }
}

/** Your share of one group expense, ready for the personal dashboard. */
data class ShareLine(
    val groupName: String,
    val expenseId: String,
    val notes: String,
    val date: Long,
    /** In [currencySymbol]: your currency when [converted], else the group's */
    val amount: Double,
    val currencySymbol: String,
    val converted: Boolean,
    /** True for "Full amount I paid" (the whole expense), false for your share */
    val full: Boolean = false
)

/** Everything one month adds to your personal budget from groups and trips. */
data class MonthShares(val lines: List<ShareLine> = emptyList()) {
    /** Only what could be shown in your own currency counts toward your budget */
    val total: Double get() = lines.filter { it.converted }.sumOf { it.amount }
    val hasUnconverted: Boolean get() = lines.any { !it.converted }
}

/**
 * What groups add to your personal budget, per each group's [ShareMode]:
 * - My share: your share of every expense you're part of, whoever paid.
 * - Full amount I paid: every expense you paid, in full.
 * Payments between members (settling up) are left out of both: with "My share"
 * they aren't new spending, and with "Full amount" you log paybacks yourself.
 *
 * Live: it follows edits, deletes and expenses your friends add. Nothing is
 * read from Firestore unless at least one group is switched on, and then only
 * that month's expenses of those groups (which the phone usually has cached).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GroupShareTracker(private val repository: HouseholdRepository = HouseholdRepository()) {

    fun observeMonth(context: Context, year: Int, month: Int, personalSymbol: String): Flow<MonthShares> {
        val uid = repository.uid ?: return flowOf(MonthShares())
        val appContext = context.applicationContext
        return GroupShareSettings.modes(appContext).flatMapLatest { modes ->
            if (modes.isEmpty()) flowOf(MonthShares())
            else repository.observeMyHouseholds(uid)
                .map { groups -> groups.filter { it.id in modes } }
                .flatMapLatest { groups ->
                    if (groups.isEmpty()) flowOf(emptyList())
                    else combine(groups.map { groupLines(it, modes.getValue(it.id), uid, year, month) }) { perGroup ->
                        perGroup.toList().flatten()
                    }
                }
                .mapLatest { lines -> MonthShares(convert(appContext, lines, personalSymbol)) }
        }
    }

    /** What one group adds for the month, in that group's own currency. */
    private fun groupLines(group: Household, mode: ShareMode, uid: String, year: Int, month: Int): Flow<List<ShareLine>> {
        val currency: Flow<String> =
            if (group.isTrip) flowOf(group.currencySymbol)
            else repository.observeBudget(group.id, month, year).map { it?.currencySymbol ?: group.currencySymbol }
        return combine(
            repository.observeMonthExpenses(group.id, year, month),
            repository.observeMembers(group.id),
            currency
        ) { expenses, members, symbol ->
            // Older expenses have no list: they were split between the app members
            val legacySharers = members.filter { !it.guest }.map { it.id }
            expenses.filter { !it.isTransfer }.mapNotNull { expense ->
                val amount = when (mode) {
                    ShareMode.FULL -> expense.amount.takeIf { expense.paidBy == uid }
                    ShareMode.SHARE -> {
                        val sharers = expense.splitWith ?: legacySharers
                        if (uid in sharers && sharers.isNotEmpty()) expense.amount / sharers.size else null
                    }
                    ShareMode.OFF -> null
                } ?: return@mapNotNull null
                ShareLine(
                    groupName = group.name,
                    expenseId = expense.id,
                    notes = expense.notes,
                    date = expense.date,
                    amount = amount,
                    currencySymbol = symbol,
                    converted = false,
                    full = mode == ShareMode.FULL
                )
            }
        }
    }

    /**
     * Into your own currency at today's rate (cached on the phone). A group in
     * your currency needs no rate; one whose rate isn't known yet (offline, never
     * downloaded) stays in its own currency and isn't added to your budget.
     */
    private suspend fun convert(context: Context, lines: List<ShareLine>, personalSymbol: String): List<ShareLine> {
        if (lines.isEmpty()) return lines
        val personalCode = CurrencyCodes.codeFor(personalSymbol)
        val table = if (lines.all { it.currencySymbol == personalSymbol } || personalCode == null) null
        else ExchangeRates.table(context, personalCode)
        return lines.map { line ->
            when {
                line.currencySymbol == personalSymbol -> line.copy(converted = true)
                else -> {
                    val rate = CurrencyCodes.codeFor(line.currencySymbol)?.let { table?.valueOf(it) }
                    if (rate == null) line
                    else line.copy(amount = roundCents(line.amount * rate), currencySymbol = personalSymbol, converted = true)
                }
            }
        }.sortedByDescending { it.date }
    }

    private fun roundCents(value: Double): Double = (value * 100).roundToLong() / 100.0
}

/**
 * The current month's group-share total, remembered for the home screen widget
 * (which can't listen to Firestore). Written whenever the personal dashboard
 * shows the current month.
 */
object GroupShareCache {
    private const val PREFS = "group_shares"

    // Whole cents in a Long: a Float loses cents on large totals (1,234,567.89 pesos)
    fun get(context: Context, year: Int, month: Int): Double =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(key(year, month), 0L) / 100.0

    /** True when the saved value changed (so the widget is worth refreshing). */
    fun put(context: Context, year: Int, month: Int, total: Double): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val cents = Math.round(total * 100)
        if (prefs.contains(key(year, month)) && prefs.getLong(key(year, month), 0L) == cents) return false
        prefs.edit { putLong(key(year, month), cents) }
        return true
    }

    // New key name: the old "total_" ones held Floats (reading those as Long would throw)
    private fun key(year: Int, month: Int) = "cents_${HouseholdRepository.budgetDocId(year, month)}"
}
