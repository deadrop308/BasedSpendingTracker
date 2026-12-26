package com.vlad.basedspendingtracker.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.vlad.basedspendingtracker.R
import com.vlad.basedspendingtracker.data.rates.CurrencyCodes
import com.vlad.basedspendingtracker.data.rates.ExchangeRates
import com.vlad.basedspendingtracker.data.rates.ForeignAmount
import com.vlad.basedspendingtracker.ui.filterAmountInput
import com.vlad.basedspendingtracker.ui.formatMoney
import com.vlad.basedspendingtracker.ui.theme.Dimens
import java.math.BigDecimal
import java.math.MathContext
import java.util.Locale
import kotlin.math.roundToLong

/**
 * Which currency an amount was paid in, and the rate to the "home" currency
 * (the personal budget's, or the group's). Shared by the personal and group
 * expense forms.
 */
@Stable
class ForeignCurrencyState {
    /** ISO code of the currency paid in; null = the home currency. */
    var code by mutableStateOf<String?>(null)
    /** Home-currency units per 1 unit of [code], as typed or fetched. */
    var rateText by mutableStateOf("")
    /** Publication date of a fetched rate; null for typed or saved rates. */
    var rateDate by mutableStateOf<String?>(null)
    var loading by mutableStateOf(false)
    var editing by mutableStateOf(false)
    /** An existing expense's saved rate stays as it was unless the currency changes. */
    var keepSavedRate by mutableStateOf(false)

    val rate: Double? get() = rateText.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }

    /** Fills in an existing expense's currency and the rate it was saved with. */
    fun restore(savedCode: String?, savedRate: Double?) {
        if (savedCode == null || savedRate == null) return
        code = savedCode
        rateText = formatRate(savedRate)
        keepSavedRate = true
    }

    /** [value] in the home currency; null while a foreign rate is still missing. */
    fun toHome(value: Double): Double? = if (code == null) value else rate?.let { roundCents(value * it) }

    /** What to store about the original payment, or null when it's the home currency. */
    fun foreignAmount(signedValue: Double): ForeignAmount? =
        code?.let { c -> rate?.let { ForeignAmount(signedValue, c, it) } }
}

// What the user picked or typed survives rotation and dark mode switching
private val ForeignCurrencySaver = listSaver<ForeignCurrencyState, Any?>(
    save = { listOf(it.code, it.rateText, it.rateDate, it.editing, it.keepSavedRate) },
    restore = { saved ->
        ForeignCurrencyState().apply {
            code = saved[0] as String?
            rateText = saved[1] as String
            rateDate = saved[2] as String?
            editing = saved[3] as Boolean
            keepSavedRate = saved[4] as Boolean
        }
    }
)

@Composable
fun rememberForeignCurrencyState(): ForeignCurrencyState =
    rememberSaveable(saver = ForeignCurrencySaver) { ForeignCurrencyState() }

/**
 * Amount field with a currency button beside it. Picking another currency
 * fills in today's rate (cached on the phone; works offline with the last
 * one), shows "≈ ₪79.00 · 1 € = 3.95 ₪", and lets the user type their own.
 * When the home currency's code can't be told, it's just the amount field.
 */
@Composable
fun AmountWithCurrency(
    amount: String,
    onAmountChange: (String) -> Unit,
    homeSymbol: String,
    state: ForeignCurrencyState,
    isAmountError: Boolean,
    isRateError: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val homeCode = remember(homeSymbol) { CurrencyCodes.codeFor(homeSymbol) }

    LaunchedEffect(state.code, homeCode, state.keepSavedRate) {
        val code = state.code ?: return@LaunchedEffect
        if (homeCode == null || state.keepSavedRate) return@LaunchedEffect
        state.loading = true
        val table = ExchangeRates.table(context, homeCode)
        val rate = table?.valueOf(code)
        if (rate != null) {
            state.rateText = formatRate(rate)
            state.rateDate = table.date
            state.editing = false
        } else {
            // Offline and never downloaded: let them type it
            state.rateText = ""
            state.rateDate = null
            state.editing = true
        }
        state.loading = false
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = amount,
                onValueChange = { onAmountChange(filterAmountInput(it, amount)) },
                label = { Text(stringResource(R.string.amount_label)) },
                prefix = { Text(state.code?.let { CurrencyCodes.symbolFor(it) } ?: homeSymbol) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                isError = isAmountError,
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            if (homeCode != null) {
                Spacer(modifier = Modifier.width(Dimens.TightGap))
                CurrencyPicker(
                    homeCode = homeCode,
                    selected = state.code ?: homeCode,
                    onSelected = { picked ->
                        state.code = picked.takeIf { it != homeCode }
                        state.keepSavedRate = false
                    }
                )
            }
        }

        val code = state.code
        if (code != null) {
            Spacer(modifier = Modifier.height(Dimens.TightGap))
            ConversionLine(
                homeSymbol = homeSymbol,
                foreignCode = code,
                converted = amount.toDoubleOrNull()?.let { state.toHome(it) },
                state = state,
                isError = isRateError
            )
        }
    }
}

/** The currency button; opens the full picker with the home currency first. */
@Composable
private fun CurrencyPicker(homeCode: String, selected: String, onSelected: (String) -> Unit) {
    var pickerOpen by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { pickerOpen = true }, modifier = Modifier.heightIn(min = 56.dp)) {
        Text(selected)
    }
    if (pickerOpen) {
        CurrencyPickerDialog(
            selectedCode = selected,
            pinnedCode = homeCode,
            onPick = {
                onSelected(it)
                pickerOpen = false
            },
            onDismiss = { pickerOpen = false }
        )
    }
}

/** "≈ ₪79.00 · 1 € = 3.95 ₪ · rate of 2026-10-23", with Change, or the rate field. */
@Composable
private fun ConversionLine(
    homeSymbol: String,
    foreignCode: String,
    converted: Double?,
    state: ForeignCurrencyState,
    isError: Boolean
) {
    val foreignSymbol = CurrencyCodes.symbolFor(foreignCode)
    val rate = state.rate
    Column(modifier = Modifier.fillMaxWidth()) {
        when {
            state.loading -> Text(
                text = stringResource(R.string.rate_loading),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            converted != null && rate != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.rate_converted, formatMoney(homeSymbol, converted)),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = stringResource(R.string.rate_line, foreignSymbol, formatRate(rate), homeSymbol) +
                            (state.rateDate?.let { " · " + stringResource(R.string.rate_date, it) } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    // Required by the rates provider wherever its rates are shown
                    if (state.rateDate != null) {
                        val uriHandler = LocalUriHandler.current
                        Text(
                            text = stringResource(R.string.rates_attribution),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { uriHandler.openUri(ExchangeRates.ATTRIBUTION_URL) }
                        )
                    }
                }
                if (!state.editing) {
                    TextButton(onClick = { state.editing = true }) { Text(stringResource(R.string.rate_change)) }
                }
            }
        }
        if (state.editing && !state.loading) {
            Spacer(modifier = Modifier.height(Dimens.TightGap))
            OutlinedTextField(
                value = state.rateText,
                onValueChange = {
                    state.rateText = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(12)
                    state.rateDate = null
                },
                label = { Text(stringResource(R.string.rate_field_label, foreignSymbol, homeSymbol)) },
                supportingText = if (rate == null) {
                    { Text(stringResource(R.string.rate_needed)) }
                } else null,
                isError = isError,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** "€20.00" for an expense paid in another currency, or null. */
fun originalAmountText(originalAmount: Double?, originalCurrency: String?): String? =
    if (originalAmount == null || originalCurrency == null) null
    else formatMoney(CurrencyCodes.symbolFor(originalCurrency), originalAmount)

private fun roundCents(value: Double): Double = (value * 100).roundToLong() / 100.0

/**
 * A rate as typed and saved, always with a dot and no trailing zeros. Up to 4
 * decimals for normal rates ("3.95"), and 4 significant digits for tiny ones,
 * so 1 dong stays exact enough ("0.0001437", not "0.0001").
 */
fun formatRate(rate: Double): String {
    val text = if (rate >= 1.0 || rate <= 0.0) {
        String.format(Locale.US, "%.4f", rate)
    } else {
        BigDecimal(rate).round(MathContext(4)).toPlainString()
    }
    return if ('.' in text) text.trimEnd('0').trimEnd('.') else text
}
