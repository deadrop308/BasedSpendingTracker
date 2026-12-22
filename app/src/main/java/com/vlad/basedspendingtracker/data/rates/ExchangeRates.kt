package com.vlad.basedspendingtracker.data.rates

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Currency
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Daily exchange rates from ExchangeRate-API's open endpoint (open.er-api.com):
 * free, no API key, about 160 currencies, updated once a day. Their terms ask
 * for a "Rates By Exchange Rate API" link wherever rates are shown (the
 * expense form's rate line has it) and allow commercial use and caching, but
 * not passing the raw rates on as a data feed.
 *
 * Cost and speed:
 * - One request gets every currency against USD; any pair is worked out from
 *   that, so a phone asks at most once per [MAX_AGE_MS], whatever currencies
 *   it uses. The answer is kept in memory and a small file.
 * - No Firebase, no server of ours: nothing to pay.
 * - Offline, the last downloaded rates are used, however old; the form shows
 *   their date and lets the user type a rate instead.
 *
 * The rate used is saved on each expense, so balances never shift later.
 */
object ExchangeRates {
    private const val TAG = "ExchangeRates"
    private const val ENDPOINT = "https://open.er-api.com/v6/latest/USD"
    const val ATTRIBUTION_URL = "https://www.exchangerate-api.com"
    private const val MAX_AGE_MS = 12 * 60 * 60 * 1000L
    private const val PREFS = "exchange_rates"
    private const val KEY_BODY = "erapi_body"
    private const val KEY_AT = "erapi_at"

    /** Rates for one base currency: how many units of each currency 1 [base] buys. */
    data class Table(
        val base: String,
        /** The day the rates were published, "2026-10-28" */
        val date: String,
        val fetchedAt: Long,
        val rates: Map<String, Double>
    ) {
        /** How many [base] units one unit of [currency] is worth. Null if unknown. */
        fun valueOf(currency: String): Double? =
            if (currency == base) 1.0 else rates[currency]?.takeIf { it > 0 }?.let { 1.0 / it }

        /** The same rates seen from [newBase]; null if [newBase] isn't in the table. */
        fun rebased(newBase: String): Table? {
            if (newBase == base) return this
            val perBase = rates[newBase]?.takeIf { it > 0 } ?: return null
            return copy(base = newBase, rates = rates.mapValues { it.value / perBase } + (base to 1.0 / perBase))
        }
    }

    @Volatile private var usd: Table? = null
    private val lock = Mutex()

    /** Today's table for [base], from memory, the saved file, or the network. Null if never loaded and offline. */
    suspend fun table(context: Context, base: String): Table? = usdTable(context)?.rebased(base)

    /** Currencies there's a rate for (empty until the first download). */
    fun knownCodes(context: Context): Set<String> =
        (usd ?: load(context))?.let { it.rates.keys + it.base } ?: emptySet()

    private suspend fun usdTable(context: Context): Table? = lock.withLock {
        val now = System.currentTimeMillis()
        val cached = usd ?: load(context)?.also { usd = it }
        if (cached != null && now - cached.fetchedAt < MAX_AGE_MS) return@withLock cached

        val fresh = fetch(context)
        if (fresh != null) {
            usd = fresh
            return@withLock fresh
        }
        cached // offline: last known rates, however old
    }

    private suspend fun fetch(context: Context): Table? = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 5_000
            }
            if (connection.responseCode != 200) return@withContext null
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val now = System.currentTimeMillis()
            parse(body, now)?.also {
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(KEY_BODY, body)
                    .putLong(KEY_AT, now)
                    .apply()
            }
        } catch (e: Exception) {
            Log.i(TAG, "Couldn't fetch rates: ${e.message}")
            null
        } finally {
            connection?.disconnect()
        }
    }

    private fun parse(body: String, fetchedAt: Long): Table? = try {
        val json = JSONObject(body)
        if (json.optString("result") != "success") null else {
            val ratesJson = json.getJSONObject("rates")
            val rates = ratesJson.keys().asSequence().associateWith { ratesJson.getDouble(it) }
            val published = json.optLong("time_last_update_unix", fetchedAt / 1000) * 1000
            val date = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                .apply { timeZone = TimeZone.getTimeZone("UTC") }
                .format(Date(published))
            Table(json.optString("base_code", "USD"), date, fetchedAt, rates)
        }
    } catch (e: Exception) {
        Log.w(TAG, "Unexpected rates response", e)
        null
    }

    private fun load(context: Context): Table? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val body = prefs.getString(KEY_BODY, null) ?: return null
        return parse(body, prefs.getLong(KEY_AT, 0L))
    }
}

/**
 * Currency codes, names and symbols. CSpend stores a currency as a symbol
 * ("₪", "€", "CA$"), while exchange rates use ISO codes ("ILS").
 */
object CurrencyCodes {
    /** Offered first, before anything else: the most used currencies. */
    val TOP = listOf("USD", "EUR", "GBP", "ILS", "JPY", "CNY", "INR", "CAD")

    /**
     * Every currency in use today (ISO 4217, without funds, metals and retired
     * ones). Codes this phone's Android doesn't know yet are skipped.
     */
    private val ACTIVE = """
        AED AFN ALL AMD AOA ARS AUD AWG AZN BAM BBD BDT BHD BIF BMD BND BOB BRL BSD BTN BWP
        BYN BZD CAD CDF CHF CLP CNY COP CRC CUP CVE CZK DJF DKK DOP DZD EGP ERN ETB EUR FJD
        FKP GBP GEL GHS GIP GMD GNF GTQ GYD HKD HNL HTG HUF IDR ILS INR IQD IRR ISK JMD JOD
        JPY KES KGS KHR KMF KPW KRW KWD KYD KZT LAK LBP LKR LRD LSL LYD MAD MDL MGA MKD MMK
        MNT MOP MRU MUR MVR MWK MXN MYR MZN NAD NGN NIO NOK NPR NZD OMR PAB PEN PGK PHP PKR
        PLN PYG QAR RON RSD RUB RWF SAR SBD SCR SDG SEK SGD SHP SLE SOS SRD SSP STN SVC SYP
        SZL THB TJS TMT TND TOP TRY TTD TWD TZS UAH UGX USD UYU UZS VES VND VUV WST XAF XCD
        XCG XOF XPF YER ZAR ZMW ZWG
    """.trim().split(Regex("\\s+"))

    // The symbols CSpend's currency pickers offer, so these never depend on the phone's language
    private val KNOWN = mapOf(
        "$" to "USD", "US$" to "USD", "€" to "EUR", "£" to "GBP", "₪" to "ILS", "¥" to "JPY",
        "CA$" to "CAD", "A$" to "AUD", "CHF" to "CHF", "₹" to "INR", "zł" to "PLN", "₽" to "RUB",
        "CN¥" to "CNY"
    )

    /** Every active currency this phone knows, A to Z by code. */
    val all: List<Currency> by lazy {
        ACTIVE.mapNotNull { runCatching { Currency.getInstance(it) }.getOrNull() }
    }

    /** Country names per currency ("VND" -> "Vietnam"), so people can search by country. */
    private val countries: Map<String, List<String>> by lazy {
        val byCode = mutableMapOf<String, MutableSet<String>>()
        for (locale in Locale.getAvailableLocales()) {
            if (locale.country.length != 2) continue
            val code = runCatching { Currency.getInstance(locale)?.currencyCode }.getOrNull() ?: continue
            val names = byCode.getOrPut(code) { mutableSetOf() }
            names += locale.getDisplayCountry(Locale.getDefault())
            names += locale.getDisplayCountry(Locale.US)
        }
        byCode.mapValues { it.value.toList() }
    }

    /** "Vietnamese Dong" in the phone's language. */
    fun nameFor(code: String): String =
        runCatching { Currency.getInstance(code).getDisplayName(Locale.getDefault()) }.getOrDefault(code)

    /** Matches a code, a name (the phone's language or English), a symbol or a country. */
    fun matches(currency: Currency, query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        val code = currency.currencyCode
        return code.contains(q, ignoreCase = true) ||
            currency.getDisplayName(Locale.getDefault()).contains(q, ignoreCase = true) ||
            currency.getDisplayName(Locale.US).contains(q, ignoreCase = true) ||
            currency.getSymbol(Locale.getDefault()) == q ||
            countries[code].orEmpty().any { it.contains(q, ignoreCase = true) }
    }

    /** ISO code for a stored currency symbol, or null if it can't be told. */
    fun codeFor(symbol: String): String? {
        val trimmed = symbol.trim()
        KNOWN[trimmed]?.let { return it }
        // Already a code ("CHF", "SEK")
        if (trimmed.length == 3 && trimmed.all { it.isUpperCase() }) {
            runCatching { Currency.getInstance(trimmed) }.getOrNull()?.let { return it.currencyCode }
        }
        // Whatever the phone's language calls it (onboarding stored that symbol)
        return Currency.getAvailableCurrencies().firstOrNull {
            it.getSymbol(Locale.getDefault()) == trimmed || it.getSymbol(Locale.US) == trimmed
        }?.currencyCode
    }

    /** Symbol to show for a code, in the phone's language: "ILS" -> "₪". */
    fun symbolFor(code: String): String =
        runCatching { Currency.getInstance(code).getSymbol(Locale.getDefault()) }.getOrDefault(code)

    /**
     * The symbol to save as a budget's or group's currency: a familiar one when
     * it can't be mistaken for another currency, otherwise the code itself
     * ("¥" means yen here, so the yuan is saved as "CN¥").
     */
    fun storageSymbolFor(code: String): String {
        val candidates = listOfNotNull(
            KNOWN.entries.firstOrNull { it.value == code }?.key,
            runCatching { Currency.getInstance(code).getSymbol(Locale.US) }.getOrNull(),
            symbolFor(code)
        )
        return candidates.firstOrNull { it.isNotBlank() && codeFor(it) == code } ?: code
    }
}

/**
 * "Your currencies": ones someone added beyond the popular list, newest first,
 * offered at the top of every currency picker. Removable once a trip is over.
 */
object RecentCurrencies {
    private const val PREFS = "currency_recents"
    private const val KEY = "codes"
    private const val MAX = 8

    fun get(context: Context): List<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, "").orEmpty().split(',').filter { it.length == 3 }

    fun add(context: Context, code: String) = save(context, (listOf(code) + get(context).filter { it != code }).take(MAX))

    fun remove(context: Context, code: String) = save(context, get(context).filter { it != code })

    private fun save(context: Context, codes: List<String>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, codes.joinToString(","))
            .apply()
    }
}

/**
 * An amount paid in another currency: the original [amount] (signed: negative
 * for refunds), its ISO [currency] code, and the [rate] used to convert it
 * (home-currency units per 1 unit of [currency]). Stored with the expense so
 * the conversion never changes later.
 */
data class ForeignAmount(val amount: Double, val currency: String, val rate: Double)
