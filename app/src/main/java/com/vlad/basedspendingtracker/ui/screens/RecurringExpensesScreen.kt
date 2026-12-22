package com.vlad.basedspendingtracker.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.vlad.basedspendingtracker.R
import com.vlad.basedspendingtracker.data.entity.RecurringExpense
import com.vlad.basedspendingtracker.ui.IconHelper
import com.vlad.basedspendingtracker.ui.categoryDisplayName
import com.vlad.basedspendingtracker.ui.components.EmptyState
import com.vlad.basedspendingtracker.ui.components.ListDivider
import com.vlad.basedspendingtracker.ui.components.ListGroup
import com.vlad.basedspendingtracker.ui.components.ManageRow
import com.vlad.basedspendingtracker.ui.components.ScreenTopBar
import com.vlad.basedspendingtracker.ui.formatMoney
import com.vlad.basedspendingtracker.ui.theme.Dimens
import com.vlad.basedspendingtracker.viewmodel.MainViewModel

@Composable
fun RecurringExpensesScreen(
    viewModel: MainViewModel,
    onNavigateBack: () -> Unit,
    onAddRecurringClick: () -> Unit
) {
    val recurringExpenses by viewModel.allRecurringExpenses.collectAsState(initial = emptyList())
    val categories by viewModel.allCategories.collectAsState(initial = emptyList())
    val budget by viewModel.currentMonthBudget.collectAsState(initial = null)
    val currencySymbol = budget?.currencySymbol ?: "$"
    var toDelete by remember { mutableStateOf<RecurringExpense?>(null) }

    Scaffold(
        topBar = {
            ScreenTopBar(title = stringResource(R.string.recurring_payments_title), onNavigateBack = onNavigateBack)
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAddRecurringClick) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = stringResource(R.string.add_recurring_payment_description)
                )
            }
        }
    ) { padding ->
        if (recurringExpenses.isEmpty()) {
            EmptyState(
                icon = Icons.Default.Repeat,
                title = stringResource(R.string.no_recurring_payments),
                hint = stringResource(R.string.tap_plus_to_add),
                modifier = Modifier.padding(padding)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(
                    start = Dimens.ScreenHorizontal,
                    end = Dimens.ScreenHorizontal,
                    top = Dimens.ScreenTop,
                    // Keeps the last row clear of the + button
                    bottom = Dimens.FabClearance
                )
            ) {
                item {
                    ListGroup {
                        recurringExpenses.forEachIndexed { index, recurring ->
                            if (index > 0) ListDivider()
                            val category = categories.find { it.id == recurring.categoryId }
                            RecurringRow(
                                icon = IconHelper.getIconByName(category?.iconName ?: "category"),
                                name = recurring.name,
                                caption = listOfNotNull(
                                    category?.let { categoryDisplayName(it.name, it.isCustom) }
                                        ?: stringResource(R.string.unknown_category),
                                    recurring.notes.takeIf { it.isNotBlank() }
                                ).joinToString(" · "),
                                dayText = stringResource(R.string.recurring_recurs_on_day, recurring.dayOfMonth),
                                amountText = formatMoney(currencySymbol, recurring.amount),
                                onDelete = { toDelete = recurring }
                            )
                        }
                    }
                }
            }
        }
    }

    toDelete?.let { recurring ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.delete_recurring_dialog_title)) },
            text = { Text(stringResource(R.string.delete_recurring_personal_text, recurring.name)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteRecurringExpense(recurring)
                    toDelete = null
                }) {
                    Text(stringResource(R.string.delete_button), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { toDelete = null }) { Text(stringResource(R.string.cancel_button)) }
            }
        )
    }
}

/**
 * One recurring payment in a list group: category icon, name, category and
 * notes, the day it repeats, then the amount and a delete button.
 * Shared by the personal and group recurring screens.
 */
@Composable
fun RecurringRow(
    icon: ImageVector,
    name: String,
    caption: String,
    dayText: String,
    amountText: String,
    onDelete: (() -> Unit)?
) {
    ManageRow(
        icon = icon,
        title = name,
        caption = caption,
        accent = dayText
    ) {
        Text(
            text = amountText,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = Dimens.TightGap, end = if (onDelete == null) Dimens.TightGap else 0.dp)
        )
        if (onDelete != null) {
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Default.DeleteOutline,
                    contentDescription = stringResource(R.string.delete_description),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
