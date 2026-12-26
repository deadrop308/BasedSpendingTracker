package com.vlad.basedspendingtracker.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.vlad.basedspendingtracker.R
import com.vlad.basedspendingtracker.ui.components.ScreenTopBar
import com.vlad.basedspendingtracker.data.entity.Category
import com.vlad.basedspendingtracker.ui.filterAmountInput
import com.vlad.basedspendingtracker.ui.theme.Dimens
import com.vlad.basedspendingtracker.viewmodel.MainViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddRecurringExpenseScreen(
    viewModel: MainViewModel,
    onNavigateBack: () -> Unit
) {
    val categories by viewModel.allCategories.collectAsState(initial = emptyList())
    val budget by viewModel.currentMonthBudget.collectAsState(initial = null)
    val currencySymbol = budget?.currencySymbol ?: "$"

    // Saveable: what was typed survives rotation and dark mode switching
    var name by rememberSaveable { mutableStateOf("") }
    var amount by rememberSaveable { mutableStateOf("") }
    var selectedCategoryId by rememberSaveable { mutableStateOf<Int?>(null) }
    val selectedCategory = categories.find { it.id == selectedCategoryId }
    var notes by rememberSaveable { mutableStateOf("") }
    var dayOfMonthText by rememberSaveable { mutableStateOf("1") }
    var isDayFieldFocused by remember { mutableStateOf(false) }
    var showError by remember { mutableStateOf(false) }

    // The text field is the single source of truth: an empty field or "45" is
    // invalid, rather than silently keeping the last valid day.
    val dayOfMonth = dayOfMonthText.toIntOrNull()?.takeIf { it in 1..31 }

    Scaffold(
        contentWindowInsets = formWindowInsets(),
        topBar = {
            ScreenTopBar(title = stringResource(R.string.add_recurring_title), onNavigateBack = onNavigateBack)
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Dimens.ScreenHorizontal, vertical = Dimens.ScreenTop)
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it
                    showError = false
                },
                label = { Text(stringResource(R.string.recurring_name_label)) },
                isError = showError && name.isBlank(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(Dimens.HeaderSpacing))

            OutlinedTextField(
                value = amount,
                onValueChange = {
                    amount = filterAmountInput(it, amount)
                    showError = false
                },
                label = { Text(stringResource(R.string.amount_label)) },
                prefix = { Text(currencySymbol) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                isError = showError && amount.toDoubleOrNull() == null,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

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
                value = dayOfMonthText,
                onValueChange = { input ->
                    dayOfMonthText = input.filter { it.isDigit() }.take(2)
                },
                label = { Text(stringResource(R.string.day_of_month_label)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                isError = showError && dayOfMonth == null,
                singleLine = true,
                supportingText = {
                    if (dayOfMonth != null) {
                        Text(
                            stringResource(R.string.day_of_month_supporting_text, dayOfMonth),
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else if (showError) {
                        Text(
                            stringResource(R.string.error_day_range),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focusState ->
                        // Clear the "1" placeholder on first tap
                        if (focusState.isFocused && !isDayFieldFocused) {
                            isDayFieldFocused = true
                            dayOfMonthText = ""
                        }
                    }
            )

            Spacer(modifier = Modifier.height(Dimens.ItemSpacing))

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
                    text = stringResource(R.string.error_fill_required_fields),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(modifier = Modifier.height(Dimens.ItemSpacing))
            }

            Button(
                onClick = {
                    val amountValue = amount.toDoubleOrNull()
                    val category = selectedCategory
                    val day = dayOfMonth
                    if (name.isBlank() || amountValue == null || amountValue <= 0 || category == null || day == null) {
                        showError = true
                        return@Button
                    }
                    viewModel.addRecurringExpense(
                        amount = amountValue,
                        categoryId = category.id,
                        name = name.trim(),
                        notes = notes,
                        dayOfMonth = day
                    )
                    onNavigateBack()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(Dimens.ButtonHeight)
            ) {
                Text(stringResource(R.string.save_recurring_button))
            }
        }
    }
}
