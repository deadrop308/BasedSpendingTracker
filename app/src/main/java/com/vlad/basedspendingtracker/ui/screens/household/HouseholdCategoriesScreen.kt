package com.vlad.basedspendingtracker.ui.screens.household

import com.vlad.basedspendingtracker.ui.categoryDisplayName
import com.vlad.basedspendingtracker.ui.formatAmountForInput
import com.vlad.basedspendingtracker.ui.screens.formWindowInsets
import com.vlad.basedspendingtracker.ui.formatMoney
import com.vlad.basedspendingtracker.ui.filterAmountInput
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vlad.basedspendingtracker.R
import com.vlad.basedspendingtracker.ui.screens.CategoryManageRow
import com.vlad.basedspendingtracker.ui.components.ClosedGroupBanner
import com.vlad.basedspendingtracker.ui.components.ListGroup
import com.vlad.basedspendingtracker.ui.components.ListDivider
import androidx.compose.foundation.layout.PaddingValues
import com.vlad.basedspendingtracker.ui.components.ScreenTopBar
import com.vlad.basedspendingtracker.data.household.HouseholdCategory
import com.vlad.basedspendingtracker.ui.IconHelper
import com.vlad.basedspendingtracker.ui.theme.Dimens
import com.vlad.basedspendingtracker.viewmodel.HouseholdViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HouseholdCategoriesScreen(
    viewModel: HouseholdViewModel,
    onNavigateBack: () -> Unit,
    onAddCategoryClick: () -> Unit
) {
    val categories by viewModel.categories.collectAsState()
    val expenseCounts by viewModel.categoryExpenseCounts.collectAsState()
    // Counted on the server when the screen opens (or categories change), not by
    // downloading every expense
    val categoryIds = categories.map { it.id }
    LaunchedEffect(categoryIds) { viewModel.refreshCategoryExpenseCounts(categoryIds) }
    val currency by viewModel.groupCurrency.collectAsState()
    val group by viewModel.household.collectAsState()
    // Closed groups are read-only; trips have no monthly category budgets
    val readOnly = group?.isReadOnly == true
    val isTrip = group?.isTrip == true

    var categoryToDelete by remember { mutableStateOf<HouseholdCategory?>(null) }
    var categoryToSetBudget by remember { mutableStateOf<HouseholdCategory?>(null) }

    Scaffold(
        topBar = {
            ScreenTopBar(title = stringResource(R.string.manage_categories_title), onNavigateBack = onNavigateBack)
        },
        floatingActionButton = {
            if (!readOnly) {
                FloatingActionButton(onClick = onAddCategoryClick) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.add_category_description))
                }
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
            if (readOnly) {
                item {
                    ClosedGroupBanner(locked = group?.locked == true && group?.archived != true)
                    Spacer(modifier = Modifier.height(Dimens.ItemSpacing))
                }
            } else if (!isTrip) {
                item {
                    Text(
                        text = stringResource(R.string.categories_tap_hint),
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, bottom = Dimens.TightGap)
                    )
                }
            }

            // All categories in one group, like the personal screen. Trips have no
            // monthly budgets, so their rows aren't tappable.
            item {
                ListGroup {
                    categories.forEachIndexed { index, category ->
                        if (index > 0) ListDivider()
                        val setBudget: () -> Unit = { categoryToSetBudget = category }
                        val delete: () -> Unit = { categoryToDelete = category }
                        CategoryManageRow(
                            icon = IconHelper.getIconByName(category.iconName),
                            name = categoryDisplayName(category.name, category.custom),
                            isCustom = category.custom,
                            expenseCount = expenseCounts[category.id] ?: 0,
                            budgetText = category.monthlyBudget?.takeIf { !isTrip }?.let {
                                stringResource(R.string.category_budget_per_month, formatMoney(currency, it))
                            },
                            onClick = if (readOnly || isTrip) null else setBudget,
                            onDelete = if (readOnly) null else delete
                        )
                    }
                }
            }
        }
    }

    categoryToDelete?.let { category ->
        val count = expenseCounts[category.id] ?: 0
        AlertDialog(
            onDismissRequest = { categoryToDelete = null },
            title = { Text(stringResource(R.string.delete_category_dialog_title)) },
            text = {
                Text(
                    if (count > 0) pluralStringResource(R.plurals.expense_count_delete_warning, count, categoryDisplayName(category.name, category.custom), count)
                    else stringResource(R.string.delete_category_confirm_no_expenses, categoryDisplayName(category.name, category.custom))
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteCategory(category)
                        categoryToDelete = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text(stringResource(R.string.delete_button)) }
            },
            dismissButton = {
                TextButton(onClick = { categoryToDelete = null }) {
                    Text(stringResource(R.string.cancel_button))
                }
            }
        )
    }

    categoryToSetBudget?.let { category ->
        // Keyed on the category so the text resets when a different one is opened
        var budgetText by remember(category.id) { mutableStateOf(category.monthlyBudget?.let { formatAmountForInput(it) } ?: "") }
        var showError by remember(category.id) { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { categoryToSetBudget = null },
            title = { Text(stringResource(R.string.set_budget_dialog_title, categoryDisplayName(category.name, category.custom))) },
            text = {
                Column {
                    Text(stringResource(R.string.set_budget_dialog_subtitle))
                    Spacer(modifier = Modifier.height(Dimens.HeaderSpacing))
                    OutlinedTextField(
                        value = budgetText,
                        onValueChange = {
                            budgetText = filterAmountInput(it, budgetText)
                            showError = false
                        },
                        label = { Text(stringResource(R.string.monthly_budget_label)) },
                        prefix = { Text(currency) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        isError = showError,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val value = budgetText.toDoubleOrNull()
                    if (budgetText.isEmpty() || (value != null && value > 0)) {
                        viewModel.updateCategoryBudget(category.id, if (budgetText.isEmpty()) null else value)
                        categoryToSetBudget = null
                    } else {
                        showError = true
                    }
                }) { Text(stringResource(R.string.save_button)) }
            },
            dismissButton = {
                TextButton(onClick = { categoryToSetBudget = null }) {
                    Text(stringResource(R.string.cancel_button))
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HouseholdAddCategoryScreen(
    viewModel: HouseholdViewModel,
    onNavigateBack: () -> Unit
) {
    var categoryName by rememberSaveable { mutableStateOf("") }
    var selectedIcon by rememberSaveable { mutableStateOf("category") }
    var showError by remember { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = formWindowInsets(),
        topBar = {
            ScreenTopBar(title = stringResource(R.string.add_category_title), onNavigateBack = onNavigateBack)
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = Dimens.ScreenHorizontal, vertical = Dimens.ScreenTop)
        ) {
            Text(
                text = stringResource(R.string.create_category_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )

            Spacer(modifier = Modifier.height(Dimens.SectionSpacing))

            OutlinedTextField(
                value = categoryName,
                onValueChange = {
                    categoryName = it
                    showError = false
                },
                label = { Text(stringResource(R.string.category_name_label)) },
                isError = showError,
                singleLine = true,
                supportingText = if (showError) {
                    { Text(stringResource(R.string.error_category_name)) }
                } else null,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(Dimens.SectionSpacing))

            Text(
                text = stringResource(R.string.select_icon_label),
                style = MaterialTheme.typography.titleMedium
            )

            Spacer(modifier = Modifier.height(Dimens.HeaderSpacing))

            LazyVerticalGrid(
                columns = GridCells.Fixed(6),
                horizontalArrangement = Arrangement.spacedBy(Dimens.ItemSpacing),
                verticalArrangement = Arrangement.spacedBy(Dimens.ItemSpacing),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                items(IconHelper.availableIcons) { iconName ->
                    val isSelected = selectedIcon == iconName
                    Box(
                        modifier = Modifier
                            .aspectRatio(1f)
                            .border(
                                width = 2.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline,
                                shape = MaterialTheme.shapes.medium
                            )
                            .clickable { selectedIcon = iconName }
                            .padding(Dimens.ListCardPadding),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = IconHelper.getIconByName(iconName),
                            contentDescription = iconName,
                            tint = if (isSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(Dimens.IconSize)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(Dimens.SectionSpacing))

            // Live preview, same row style as the dashboard
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(Dimens.ListCardPadding),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Dimens.ListCardPadding)
                ) {
                    Icon(
                        imageVector = IconHelper.getIconByName(selectedIcon),
                        contentDescription = null,
                        modifier = Modifier.size(Dimens.IconSize),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = categoryName.ifEmpty { stringResource(R.string.preview_placeholder) },
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }

            Spacer(modifier = Modifier.height(Dimens.HeaderSpacing))

            Button(
                onClick = {
                    if (categoryName.isNotBlank()) {
                        viewModel.addCategory(categoryName, selectedIcon)
                        onNavigateBack()
                    } else {
                        showError = true
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(Dimens.ButtonHeight)
            ) {
                Text(stringResource(R.string.add_category_button))
            }
        }
    }
}
