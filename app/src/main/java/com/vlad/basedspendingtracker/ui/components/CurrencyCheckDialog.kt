package com.vlad.basedspendingtracker.ui.components

import android.content.Context
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import com.vlad.basedspendingtracker.R
import com.vlad.basedspendingtracker.data.rates.CurrencyCodes
import java.util.Currency
import java.util.Locale

private const val PREFS = "currency_check"
private const val KEY_DONE = "dollar_checked"

/**
 * Older versions saved the phone's own currency symbol at onboarding. For the
 * Mexican peso, Canadian dollar and other local dollars that symbol is a plain
 * "$", which conversions read as US dollars. When the budget says "$" on a phone
 * whose currency is another dollar, ask once which one it is (never guess).
 * [onChoose] gets the symbol to save; nothing is called when US dollar is picked.
 */
@Composable
fun DollarCurrencyCheck(budgetSymbol: String?, onChoose: (String) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    var done by remember { mutableStateOf(prefs.getBoolean(KEY_DONE, false)) }
    if (done || budgetSymbol?.trim() != "$") return

    val locale = Locale.getDefault()
    val local = remember(locale) { runCatching { Currency.getInstance(locale) }.getOrNull() }
    if (local == null || local.currencyCode == "USD" || local.getSymbol(locale) != "$") return

    val finish: (String) -> Unit = { code ->
        prefs.edit { putBoolean(KEY_DONE, true) }
        done = true
        if (code != "USD") onChoose(CurrencyCodes.storageSymbolFor(code))
    }
    val name: (Currency) -> String = { it.getDisplayName(locale).replaceFirstChar { c -> c.titlecase(locale) } }

    AlertDialog(
        // A real choice is needed: tapping outside doesn't count as one
        onDismissRequest = {},
        title = { Text(stringResource(R.string.currency_check_title)) },
        text = { Text(stringResource(R.string.currency_check_text)) },
        confirmButton = {
            TextButton(onClick = { finish(local.currencyCode) }) { Text(name(local)) }
        },
        dismissButton = {
            TextButton(onClick = { finish("USD") }) { Text(name(Currency.getInstance("USD"))) }
        }
    )
}
