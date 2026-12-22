package com.vlad.basedspendingtracker.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.vlad.basedspendingtracker.R
import com.vlad.basedspendingtracker.ui.formatMoney

/**
 * Asked before changing the currency once there are expenses. Changing it only
 * swaps the symbol: converting every saved amount would reprice history at
 * today's rate and shift balances people already settled.
 */
@Composable
fun CurrencyChangeConfirmDialog(
    fromSymbol: String,
    toSymbol: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.currency_change_title)) },
        text = {
            Text(
                stringResource(
                    R.string.currency_change_text,
                    formatMoney(fromSymbol, 100.0),
                    formatMoney(toSymbol, 100.0)
                )
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.currency_change_anyway)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel_button)) }
        }
    )
}
