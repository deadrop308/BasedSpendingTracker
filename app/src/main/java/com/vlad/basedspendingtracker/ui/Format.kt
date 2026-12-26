package com.vlad.basedspendingtracker.ui

import com.vlad.basedspendingtracker.data.rates.CurrencyCodes
import java.math.BigDecimal
import java.util.Currency
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.pow

/**
 * Money for display, the way the app language writes it:
 * "$1,234.50" in English and Hebrew, "$1.234,50" in Spanish, and
 * "1 234,50 ₽" in Russian, where the symbol goes after the number.
 * Negative amounts read "-$10.00" rather than "$-10.00".
 */
fun formatMoney(currency: String, amount: Double): String {
    // Yen, won and the like have no cents: "¥1,000", not "¥1,000.00"
    val digits = fractionDigits(currency)
    // Treat anything that rounds to zero as zero, so we never show "-$0.00"
    val negative = amount < 0 && abs(amount) >= 0.5 / 10.0.pow(digits)
    val locale = Locale.getDefault()
    val number = String.format(locale, "%,.${digits}f", abs(amount))
    val sign = if (negative) "-" else ""
    return when {
        currency.isEmpty() -> "$sign$number"
        locale.language == "ru" -> "$sign$number\u00A0$currency"
        else -> "$sign$currency$number"
    }
}

// Symbol -> decimals, worked out once per symbol: formatMoney runs for every row
// of every list, and finding a symbol's currency can mean scanning them all
private val fractionDigitsCache = ConcurrentHashMap<String, Int>()

/** How many decimals [symbol]'s currency uses (0 for yen, 2 for most). 2 when unknown. */
private fun fractionDigits(symbol: String): Int = fractionDigitsCache.getOrPut(symbol) {
    CurrencyCodes.codeFor(symbol)
        ?.let { runCatching { Currency.getInstance(it).defaultFractionDigits }.getOrNull() }
        ?.takeIf { it in 0..3 }
        ?: 2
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
