package com.vlad.basedspendingtracker.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vlad.basedspendingtracker.R
import com.vlad.basedspendingtracker.data.rates.CurrencyCodes
import com.vlad.basedspendingtracker.data.rates.ExchangeRates
import com.vlad.basedspendingtracker.data.rates.RecentCurrencies

/**
 * Picks a currency. With an empty search it shows, in order:
 * - Your currencies: ones you added (with an x to remove them after a trip)
 * - Popular: [pinnedCode] (the budget's or group's own) and the top 8
 * - All currencies, A to Z
 * Typing searches every currency by code, name, symbol or country.
 * Built from Android's own currency list: nothing to download, works offline.
 */
@Composable
fun CurrencyPickerDialog(
    selectedCode: String?,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
    pinnedCode: String? = null
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var mine by remember { mutableStateOf(RecentCurrencies.get(context)) }
    // Currencies with a daily rate; the rest are typed by hand. Empty before the first download.
    val withRates = remember { ExchangeRates.knownCodes(context) }
    val popular = remember(pinnedCode) { (listOfNotNull(pinnedCode) + CurrencyCodes.TOP).distinct() }

    val pick: (String) -> Unit = { code ->
        // Only additions go to "Your currencies"; the popular ones are always there
        if (code !in popular) RecentCurrencies.add(context, code)
        onPick(code)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.select_currency_title)) },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.currency_search_hint)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .padding(top = 8.dp)
                ) {
                    val row: @Composable (String, Boolean) -> Unit = { code, removable ->
                        CurrencyRow(
                            code = code,
                            selected = code == selectedCode,
                            noDailyRate = withRates.isNotEmpty() && code !in withRates,
                            onClick = { pick(code) },
                            onRemove = if (removable) {
                                {
                                    RecentCurrencies.remove(context, code)
                                    mine = RecentCurrencies.get(context)
                                }
                            } else null
                        )
                    }
                    if (query.isBlank()) {
                        if (mine.isNotEmpty()) {
                            item { PickerHeader(stringResource(R.string.currency_section_mine)) }
                            items(mine, key = { "mine_$it" }) { row(it, true) }
                        }
                        item { PickerHeader(stringResource(R.string.currency_section_popular)) }
                        items(popular.filter { it !in mine }, key = { "top_$it" }) { row(it, false) }
                        item { PickerHeader(stringResource(R.string.currency_section_all)) }
                        items(CurrencyCodes.all.map { it.currencyCode }, key = { "all_$it" }) { row(it, false) }
                    } else {
                        val found = CurrencyCodes.all.filter { CurrencyCodes.matches(it, query) }
                        if (found.isEmpty()) {
                            item {
                                Text(
                                    text = stringResource(R.string.currency_search_none),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 16.dp)
                                )
                            }
                        }
                        items(found.map { it.currencyCode }, key = { "found_$it" }) { row(it, false) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel_button)) }
        }
    )
}

@Composable
private fun PickerHeader(text: String) {
    Column {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
        )
        HorizontalDivider()
    }
}

@Composable
private fun CurrencyRow(
    code: String,
    selected: Boolean,
    noDailyRate: Boolean,
    onClick: () -> Unit,
    onRemove: (() -> Unit)?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = code,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(48.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = CurrencyCodes.nameFor(code),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium
            )
            if (noDailyRate) {
                Text(
                    text = stringResource(R.string.currency_no_daily_rate),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = CurrencyCodes.symbolFor(code),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (selected) {
            Icon(
                Icons.Default.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .size(20.dp)
            )
        }
        if (onRemove != null) {
            IconButton(onClick = onRemove, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = stringResource(R.string.currency_remove),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
