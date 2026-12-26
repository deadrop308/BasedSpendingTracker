package com.vlad.basedspendingtracker.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import java.time.LocalDate

/**
 * Remembers the last day personal recurring payments were checked, so a catch-up
 * after a few days away covers every missed day exactly once.
 */
class LastCheckManager(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("recurring_payment_prefs", Context.MODE_PRIVATE)

    // Get last check date as "YYYY-MM-DD" string
    fun getLastCheckDate(): String? {
        return prefs.getString(KEY_LAST_CHECK_DATE, null)
    }

    /**
     * Marks [date] (year, month 1-12, day) as checked. Pass the last day that was
     * actually processed, not "now": a check running past midnight must not mark
     * the new day as done.
     */
    fun updateLastCheckDate(date: Triple<Int, Int, Int>) {
        val (year, month, day) = date
        prefs.edit { putString(KEY_LAST_CHECK_DATE, LocalDate.of(year, month, day).toString()) }
    }

    /** Days (year, month 1-12, day) from the day after the last check up to today. */
    fun getDatesSinceLastCheck(today: LocalDate = LocalDate.now()): List<Triple<Int, Int, Int>> =
        datesToCheck(getLastCheckDate(), today)

    companion object {
        private const val KEY_LAST_CHECK_DATE = "last_check_date"

        /**
         * Pure date math, kept separate so it can be unit tested. Works on whole
         * days (LocalDate), never on timestamps, so today is always included.
         * First run (or an unreadable value) checks just today.
         */
        fun datesToCheck(lastCheck: String?, today: LocalDate): List<Triple<Int, Int, Int>> {
            val last = lastCheck?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            var day = last?.plusDays(1) ?: today
            val dates = mutableListOf<Triple<Int, Int, Int>>()
            while (!day.isAfter(today)) {
                dates.add(Triple(day.year, day.monthValue, day.dayOfMonth))
                day = day.plusDays(1)
            }
            return dates
        }
    }
}
