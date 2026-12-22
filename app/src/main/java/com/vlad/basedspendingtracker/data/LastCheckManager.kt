package com.vlad.basedspendingtracker.data

import android.content.Context
import android.content.SharedPreferences
import java.util.Calendar
import java.util.Locale
import androidx.core.content.edit

class LastCheckManager(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("recurring_payment_prefs", Context.MODE_PRIVATE)

    private companion object {
        const val KEY_LAST_CHECK_DATE = "last_check_date"
    }

    // Get last check date as "YYYY-MM-DD" string
    fun getLastCheckDate(): String? {
        return prefs.getString(KEY_LAST_CHECK_DATE, null)
    }

    // Set last check date to today
    fun updateLastCheckDate() {
        val today = getTodayString()
        prefs.edit { putString(KEY_LAST_CHECK_DATE, today) }
    }

    // Get today's date as "YYYY-MM-DD"
    private fun getTodayString(): String {
        val calendar = Calendar.getInstance()
        val year = calendar.get(Calendar.YEAR)
        val month = calendar.get(Calendar.MONTH) + 1
        val day = calendar.get(Calendar.DAY_OF_MONTH)
        return String.format(Locale.US,"%04d-%02d-%02d", year, month, day)
    }

    // Get list of dates between last check and today
    fun getDatesSinceLastCheck(): List<Triple<Int, Int, Int>> {
        val lastCheck = getLastCheckDate()
        val today = Calendar.getInstance()

        val startDate = if (lastCheck != null) {
            // Parse "YYYY-MM-DD"
            val parts = lastCheck.split("-")
            Calendar.getInstance().apply {
                set(Calendar.YEAR, parts[0].toInt())
                set(Calendar.MONTH, parts[1].toInt() - 1)
                set(Calendar.DAY_OF_MONTH, parts[2].toInt())
                add(Calendar.DAY_OF_MONTH, 1) // Start from day AFTER last check
            }
        } else {
            // First time - just check today
            today.clone() as Calendar
        }

        val dates = mutableListOf<Triple<Int, Int, Int>>()

        while (startDate <= today) {
            val year = startDate.get(Calendar.YEAR)
            val month = startDate.get(Calendar.MONTH) + 1
            val day = startDate.get(Calendar.DAY_OF_MONTH)
            dates.add(Triple(year, month, day))
            startDate.add(Calendar.DAY_OF_MONTH, 1)
        }

        return dates
    }
}