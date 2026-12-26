package com.vlad.basedspendingtracker.ui.screens

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.vlad.basedspendingtracker.R
import com.vlad.basedspendingtracker.ui.components.ScreenTopBar
import com.vlad.basedspendingtracker.data.rates.ForeignAmount
import com.vlad.basedspendingtracker.ui.components.AmountWithCurrency
import com.vlad.basedspendingtracker.ui.components.rememberForeignCurrencyState
import com.vlad.basedspendingtracker.data.entity.Category
import com.vlad.basedspendingtracker.ui.categoryDisplayName
import com.vlad.basedspendingtracker.ui.filterAmountInput
import com.vlad.basedspendingtracker.ui.theme.Dimens
import com.vlad.basedspendingtracker.ui.theme.PositiveGreen
import com.vlad.basedspendingtracker.ui.theme.PositiveGreenDark

/*
 * Pieces shared by the form screens, so they all look and behave the same.
 */

/**
 * Scaffold insets that include the on-screen keyboard. With edge-to-edge the
 * window doesn't shrink when the keyboard opens, so without this the Save button
 * ends up hidden behind it. Pass as `contentWindowInsets` on form screens.
 */
@Composable
fun formWindowInsets(): WindowInsets = ScaffoldDefaults.contentWindowInsets.union(WindowInsets.ime)

/** "This is a refund/income" switch plus the explanation line under it. */
@Composable
fun RefundToggle(isRefund: Boolean, onChange: (Boolean) -> Unit) {
    val darkTheme = isSystemInDarkTheme()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = stringResource(R.string.refund_income_label),
            style = MaterialTheme.typography.bodyMedium
        )
        Switch(checked = isRefund, onCheckedChange = onChange)
    }
    Text(
        text = stringResource(if (isRefund) R.string.refund_note_positive else R.string.refund_note_negative),
        style = MaterialTheme.typography.bodySmall,
        color = if (isRefund) {
            if (darkTheme) PositiveGreenDark else PositiveGreen
        } else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
    )
}

/** Category picker for personal categories, with translated default names. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryDropdown(
    categories: List<Category>,
    selected: Category?,
    isError: Boolean,
    onSelected: (Category) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = selected?.let { categoryDisplayName(it.name, it.isCustom) } ?: "",
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(R.string.category_label)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            isError = isError,
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            categories.forEach { category ->
                DropdownMenuItem(
                    text = { Text(categoryDisplayName(category.name, category.isCustom)) },
                    onClick = {
                        onSelected(category)
                        expanded = false
                    }
                )
            }
        }
    }
}

/**
 * The add/edit expense form. The initial values are read once, when the form
 * first appears, so callers should only show it after their data has loaded.
 *
 * [onSave] receives the signed amount (negative for refunds), already in the
 * budget's currency, plus the original payment when it was in another currency.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpenseForm(
    title: String,
    saveLabel: String,
    categories: List<Category>,
    currencySymbol: String,
    onNavigateBack: () -> Unit,
    onSave: (signedAmount: Double, category: Category, notes: String, original: ForeignAmount?) -> Unit,
    initialAmount: String = "",
    initialIsRefund: Boolean = false,
    initialCategory: Category? = null,
    initialNotes: String = "",
    initialCurrency: String? = null,
    initialRate: Double? = null
) {
    // Saveable: what was typed survives rotation, dark mode switching and language changes
    var amount by rememberSaveable { mutableStateOf(initialAmount) }
    // Paid in another currency? Restored once from an existing expense
    val foreignCurrency = rememberForeignCurrencyState()
    // Only the first time: after a rotation the state comes back by itself, maybe changed
    var currencyRestored by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!currencyRestored) {
            foreignCurrency.restore(initialCurrency, initialRate)
            currencyRestored = true
        }
    }
    var isRefund by rememberSaveable { mutableStateOf(initialIsRefund) }
    // The ID is saved (a Category can't be); the category itself comes from the list
    var selectedCategoryId by rememberSaveable { mutableStateOf(initialCategory?.id) }
    val selectedCategory = categories.find { it.id == selectedCategoryId }
        ?: initialCategory?.takeIf { it.id == selectedCategoryId }
    var notes by rememberSaveable { mutableStateOf(initialNotes) }
    var showError by remember { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = formWindowInsets(),
        topBar = {
            ScreenTopBar(title = title, onNavigateBack = onNavigateBack)
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Dimens.ScreenHorizontal, vertical = Dimens.ScreenTop)
        ) {
            AmountWithCurrency(
                amount = amount,
                onAmountChange = {
                    amount = it
                    showError = false
                },
                homeSymbol = currencySymbol,
                state = foreignCurrency,
                isAmountError = showError && amount.toDoubleOrNull() == null,
                isRateError = showError && foreignCurrency.code != null && foreignCurrency.rate == null
            )

            Spacer(modifier = Modifier.height(Dimens.ItemSpacing))

            RefundToggle(isRefund = isRefund, onChange = { isRefund = it })

            Spacer(modifier = Modifier.height(Dimens.HeaderSpacing))

            CategoryDropdown(
                categories = categories,
                selected = selectedCategory,
                isError = showError && selectedCategory == null,
                onSelected = {
                    selectedCategoryId = it.id
                    showError = false
                }
            )

            Spacer(modifier = Modifier.height(Dimens.HeaderSpacing))

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text(stringResource(R.string.notes_optional_label)) },
                maxLines = 4,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
            )

            Spacer(modifier = Modifier.height(Dimens.SectionSpacing))

            if (showError) {
                Text(
                    text = stringResource(R.string.error_amount_category),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(modifier = Modifier.height(Dimens.ItemSpacing))
            }

            Button(
                onClick = {
                    val value = amount.toDoubleOrNull()
                    val category = selectedCategory
                    val inBudgetCurrency = value?.let { foreignCurrency.toHome(it) }
                    if (value == null || value <= 0 || category == null || inBudgetCurrency == null) {
                        showError = true
                        return@Button
                    }
                    val sign = if (isRefund) -1 else 1
                    onSave(sign * inBudgetCurrency, category, notes, foreignCurrency.foreignAmount(sign * value))
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(Dimens.ButtonHeight)
            ) {
                Text(saveLabel)
            }
        }
    }
}
