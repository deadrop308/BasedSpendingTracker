package com.vlad.basedspendingtracker.ui.screens

import com.vlad.basedspendingtracker.ui.categoryDisplayName
import com.vlad.basedspendingtracker.ui.filterAmountInput
import com.vlad.basedspendingtracker.ui.formatAmountForInput
import com.vlad.basedspendingtracker.ui.theme.Dimens
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vlad.basedspendingtracker.R
import androidx.compose.foundation.layout.PaddingValues
import com.vlad.basedspendingtracker.ui.formatMoney
import com.vlad.basedspendingtracker.ui.components.ManageRow
import com.vlad.basedspendingtracker.ui.components.ListGroup
import com.vlad.basedspendingtracker.ui.components.ListDivider
import com.vlad.basedspendingtracker.ui.IconHelper
import androidx.compose.material.icons.filled.DeleteOutline
import com.vlad.basedspendingtracker.ui.components.ScreenTopBar
import com.vlad.basedspendingtracker.data.entity.Category
import com.vlad.basedspendingtracker.viewmodel.MainViewModel
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.ui.text.input.KeyboardType
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageCategoriesScreen(
    viewModel: MainViewModel,
    onNavigateBack: () -> Unit,
    onAddCategoryClick: () -> Unit
) {
    val categories by viewModel.allCategories.collectAsState(initial = emptyList())
    val expenses by viewModel.allExpenses.collectAsState(initial = emptyList())
    val budget by viewModel.currentMonthBudget.collectAsState(initial = null)
    val currencySymbol = budget?.currencySymbol ?: "$"

    var categoryToDelete by remember { mutableStateOf<Category?>(null) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    var categoryToSetBudget by remember { mutableStateOf<Category?>(null) }
    var showBudgetDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            ScreenTopBar(title = stringResource(R.string.manage_categories_title), onNavigateBack = onNavigateBack)
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAddCategoryClick) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.add_category_description))
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(
                start = Dimens.ScreenHorizontal,
                end = Dimens.ScreenHorizontal,
                top = Dimens.TightGap,
                // Keeps the last row clear of the + button
                bottom = Dimens.FabClearance
            )
        ) {
            item {
                Text(
                    text = stringResource(R.string.categories_tap_hint),
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, bottom = Dimens.TightGap)
                )
            }

            // All categories in one group: tap a row for its budget, the bin to delete
            item {
                ListGroup {
                    categories.forEachIndexed { index, category ->
                        if (index > 0) ListDivider()
                        val count = expenses.count { it.categoryId == category.id }
                        CategoryManageRow(
                            icon = IconHelper.getIconByName(category.iconName),
                            name = categoryDisplayName(category.name, category.isCustom),
                            isCustom = category.isCustom,
                            expenseCount = count,
                            budgetText = category.monthlyBudget?.let {
                                stringResource(R.string.category_budget_per_month, formatMoney(currencySymbol, it))
                            },
                            onClick = {
                                categoryToSetBudget = category
                                showBudgetDialog = true
                            },
                            onDelete = {
                                categoryToDelete = category
                                showDeleteDialog = true
                            }
                        )
                    }
                }
            }
        }
    }

    // Delete confirmation dialog
    if (showDeleteDialog && categoryToDelete != null) {
        val category = categoryToDelete!!
        val expenseCount = expenses.filter { it.categoryId == category.id }.size

        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.delete_category_dialog_title)) },
            text = {
                Text(
                    if (expenseCount > 0) {
                        pluralStringResource(R.plurals.expense_count_delete_warning, expenseCount, categoryDisplayName(category.name, category.isCustom), expenseCount)
                    } else {
                        stringResource(R.string.delete_category_confirm_no_expenses, categoryDisplayName(category.name, category.isCustom))
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteCategory(category)
                        showDeleteDialog = false
                        categoryToDelete = null
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text(stringResource(R.string.delete_button))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    categoryToDelete = null
                }) {
                    Text(stringResource(R.string.cancel_button))
                }
            }
        )
    }

    // Set budget dialog
    if (showBudgetDialog && categoryToSetBudget != null) {
        val category = categoryToSetBudget!!
        var budgetText by remember { mutableStateOf(category.monthlyBudget?.let { formatAmountForInput(it) } ?: "") }
        var showError by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showBudgetDialog = false },
            title = { Text(stringResource(R.string.set_budget_dialog_title, categoryDisplayName(category.name, category.isCustom))) },
            text = {
                Column {
                    Text(stringResource(R.string.set_budget_dialog_subtitle))
                    Spacer(modifier = Modifier.height(16.dp))
                    OutlinedTextField(
                        value = budgetText,
                        onValueChange = {
                            budgetText = filterAmountInput(it, budgetText)
                            showError = false
                        },
                        label = { Text(stringResource(R.string.monthly_budget_label)) },
                        prefix = { Text(currencySymbol) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        isError = showError,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val budget = budgetText.toDoubleOrNull()
                        if (budgetText.isEmpty() || (budget != null && budget > 0)) {
                            viewModel.updateCategoryBudget(
                                categoryId = category.id,
                                budget = if (budgetText.isEmpty()) null else budget
                            )
                            showBudgetDialog = false
                            categoryToSetBudget = null
                        } else {
                            showError = true
                        }
                    }
                ) {
                    Text(stringResource(R.string.save_button))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showBudgetDialog = false
                    categoryToSetBudget = null
                }) {
                    Text(stringResource(R.string.cancel_button))
                }
            }
        )
    }
}

/**
 * One category in a manage list: icon, name, "Custom · 12 expenses", its
 * monthly budget when set, and a delete button. Shared with group categories.
 * Null [onClick] / [onDelete] hide those actions (closed groups, trips).
 */
@Composable
fun CategoryManageRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    name: String,
    isCustom: Boolean,
    expenseCount: Int,
    budgetText: String?,
    onClick: (() -> Unit)?,
    onDelete: (() -> Unit)?
) {
    val kind = stringResource(if (isCustom) R.string.custom_category_label else R.string.default_category_label)
    val caption = if (expenseCount > 0) {
        kind + " · " + pluralStringResource(R.plurals.expense_count, expenseCount, expenseCount)
    } else kind
    ManageRow(
        icon = icon,
        title = name,
        caption = caption,
        accent = budgetText,
        onClick = onClick
    ) {
        if (onDelete != null) {
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Default.DeleteOutline,
                    contentDescription = stringResource(R.string.delete_button),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
