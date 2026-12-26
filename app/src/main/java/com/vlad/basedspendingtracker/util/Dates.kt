package com.vlad.basedspendingtracker.util

import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/*
 * Month arithmetic helpers.
 *
 * java.util.Calendar keeps today's day-of-month when you only set MONTH/YEAR,
 * so on the 31st "September" silently becomes October 1st. Every helper here
 * pins the day to the 1st (and the time to noon, away from DST edges) before
 * doing any month math.
 */

/** Calendar for the 1st of [month] (1–12) in [year], at noon. */
fun monthStart(year: Int, month: Int): Calendar = Calendar.getInstance().apply {
    clear()
    set(year, month - 1, 1, 12, 0, 0)
}

/** (year, month) of the month before [year]/[month]. Month is 1–12. */
fun previousMonth(year: Int, month: Int): Pair<Int, Int> {
    val cal = monthStart(year, month).apply { add(Calendar.MONTH, -1) }
    return cal.get(Calendar.YEAR) to cal.get(Calendar.MONTH) + 1
}

/** (year, month) for [monthsBack] months before the current month. 0 = this month. */
fun monthsAgo(monthsBack: Int): Pair<Int, Int> {
    val now = Calendar.getInstance()
    val cal = monthStart(now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1)
        .apply { add(Calendar.MONTH, -monthsBack) }
    return cal.get(Calendar.YEAR) to cal.get(Calendar.MONTH) + 1
}

/**
 * How many months a dashboard can page through: from the month of the oldest
 * expense up to this month, inclusive. At least 1.
 */
fun monthsToShow(oldestExpenseMillis: Long?): Int {
    if (oldestExpenseMillis == null) return 1
    val now = Calendar.getInstance()
    val oldest = Calendar.getInstance().apply { timeInMillis = oldestExpenseMillis }
    val diff = (now.get(Calendar.YEAR) - oldest.get(Calendar.YEAR)) * 12 +
        (now.get(Calendar.MONTH) - oldest.get(Calendar.MONTH)) + 1
    return diff.coerceAtLeast(1)
}

/**
 * [start, end) in epoch millis for [year]/[month] (1–12), local time:
 * midnight on the 1st up to midnight on the 1st of the next month.
 * Matches [isInMonth], so a range query returns exactly that month's expenses.
 */
fun monthRangeMillis(year: Int, month: Int): Pair<Long, Long> {
    val start = Calendar.getInstance().apply {
        clear()
        set(year, month - 1, 1, 0, 0, 0)
    }
    val end = (start.clone() as Calendar).apply { add(Calendar.MONTH, 1) }
    return start.timeInMillis to end.timeInMillis
}

/** Number of days in [year]/[month]. */
fun daysInMonth(year: Int, month: Int): Int =
    monthStart(year, month).getActualMaximum(Calendar.DAY_OF_MONTH)

/**
 * "March 2026", in the app's current language. Safe on any day of the month.
 * "LLLL" is the stand-alone month name: Russian gets "март 2026", not the
 * "марта 2026" form that "MMMM" produces for use inside a full date.
 */
fun monthYearText(month: Int, year: Int): String {
    // The language's own month-and-year pattern: "October 2026", "octubre de 2026",
    // "октябрь 2026 г.", "אוקטובר 2026"; then a capital first letter, since it's a title
    val locale = Locale.getDefault()
    val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, "MMMMyyyy")
    val text = SimpleDateFormat(pattern, locale).format(monthStart(year, month).time)
    return text.replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
}

/**
 * Date and time in the app language's own style ("Oct 25, 2026, 11:14 AM",
 * "25 окт. 2026 г., 11:14"). Replaces a hand-written pattern with an English
 * "at" in it, which showed up untranslated in Hebrew, Russian and Spanish.
 */
fun formatDateTime(millis: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.getDefault())
        .format(Date(millis))

/** True when the timestamp [millis] falls in [month] (1–12) of [year]. */
fun isInMonth(millis: Long, month: Int, year: Int): Boolean {
    val cal = Calendar.getInstance().apply { timeInMillis = millis }
    return cal.get(Calendar.MONTH) + 1 == month && cal.get(Calendar.YEAR) == year
}

/**
 * (year, month 1-12) of today, for screens that follow "this month". Android can
 * keep the app alive in the background for days, so this is refreshed each time
 * the app comes back to the front ([refresh], from MainActivity) instead of
 * being read once at startup.
 */
object CurrentMonth {
    private val _value = MutableStateFlow(now())
    val value: StateFlow<Pair<Int, Int>> = _value.asStateFlow()

    fun refresh() {
        _value.value = now()
    }

    private fun now(): Pair<Int, Int> =
        Calendar.getInstance().let { it.get(Calendar.YEAR) to it.get(Calendar.MONTH) + 1 }
}
