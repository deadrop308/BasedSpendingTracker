package com.vlad.basedspendingtracker.ui

import java.math.BigDecimal
import java.util.Locale
import kotlin.math.abs

/**
 * Money for display, the way the app language writes it:
 * "$1,234.50" in English and Hebrew, "$1.234,50" in Spanish, and
 * "1 234,50 ₽" in Russian, where the symbol goes after the number.
 * Negative amounts read "-$10.00" rather than "$-10.00".
 */
fun formatMoney(currency: String, amount: Double): String {
    // Treat anything that rounds to 0.00 as zero, so we never show "-$0.00"
    val negative = amount < 0 && abs(amount) >= 0.005
    val locale = Locale.getDefault()
    val number = String.format(locale, "%,.2f", abs(amount))
    val sign = if (negative) "-" else ""
    return when {
        currency.isEmpty() -> "$sign$number"
        locale.language == "ru" -> "$sign$number\u00A0$currency"
        else -> "$sign$currency$number"
    }
}

/**
 * A number as it should appear inside an editable amount field:
 * "10" not "10.0", and never scientific notation ("1.0E7").
 */
fun formatAmountForInput(value: Double): String =
    BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()

/**
 * Filter for amount fields: digits plus one decimal point.
 * A comma is accepted as the decimal point, since Russian and Spanish
 * keyboards type "," on the decimal key.
 */
fun filterAmountInput(input: String, previous: String): String {
    val filtered = input.replace(',', '.').filter { it.isDigit() || it == '.' }
    return if (filtered.count { it == '.' } <= 1) filtered else previous
}
