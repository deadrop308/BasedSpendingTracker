package com.vlad.basedspendingtracker.ui.screens.household

import com.vlad.basedspendingtracker.ui.screens.RecurringRow
import com.vlad.basedspendingtracker.ui.components.ClosedGroupBanner
import com.vlad.basedspendingtracker.ui.components.ListGroup
import com.vlad.basedspendingtracker.ui.components.ListDivider
import com.vlad.basedspendingtracker.ui.components.EmptyState
import com.vlad.basedspendingtracker.ui.IconHelper
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.foundation.layout.PaddingValues
import com.vlad.basedspendingtracker.ui.categoryDisplayName
import com.vlad.basedspendingtracker.ui.screens.formWindowInsets
import com.vlad.basedspendingtracker.ui.formatMoney
import com.vlad.basedspendingtracker.ui.filterAmountInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vlad.basedspendingtracker.R
import com.vlad.basedspendingtracker.ui.components.ScreenTopBar
import com.vlad.basedspendingtracker.data.household.HouseholdCategory
import com.vlad.basedspendingtracker.data.household.HouseholdRecurring
import com.vlad.basedspendingtracker.data.household.Member
import com.vlad.basedspendingtracker.ui.theme.Dimens
import com.vlad.basedspendingtracker.viewmodel.HouseholdViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HouseholdRecurringScreen(
    viewModel: HouseholdViewModel,
    onNavigateBack: () -> Unit,
    onAddRecurringClick: () -> Unit
) {
    val recurring by viewModel.recurring.collectAsState()
    val categories by viewModel.categories.collectAsState()
    val members by viewModel.members.collectAsState()
    val budget by viewModel.currentMonthBudget.collectAsState()
    val currency = budget?.currencySymbol ?: "$"
    val currentUserId = viewModel.currentUserId
    val group by viewModel.household.collectAsState()
    val readOnly = group?.isReadOnly == true

    var toDelete by remember { mutableStateOf<HouseholdRecurring?>(null) }

    Scaffold(
        topBar = {
            ScreenTopBar(title = stringResource(R.string.recurring_payments_title), onNavigateBack = onNavigateBack)
        },
        floatingActionButton = {
            if (!readOnly) {
                FloatingActionButton(onClick = onAddRecurringClick) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.add_recurring_payment_description))
                }
            }
        }
    ) { padding ->
        if (recurring.isEmpty()) {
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
                    bottom = Dimens.FabClearance
                )
            ) {
                if (readOnly) {
                    item {
                        ClosedGroupBanner(modifier = Modifier.padding(bottom = Dimens.HeaderSpacing), locked = group?.locked == true)
                    }
                }
                item {
                    ListGroup {
                        recurring.forEachIndexed { index, item ->
                            if (index > 0) ListDivider()
                            val category = categories.find { it.id == item.categoryId }
                            val categoryName = category?.let { categoryDisplayName(it.name, it.custom) }
                                ?: stringResource(R.string.unknown_category)
                            val payer = if (item.effectivePaidBy == currentUserId) {
                                stringResource(R.string.member_you, item.effectivePaidByName)
                            } else storedName(item.effectivePaidByName)
                            // Not generated any more (see generateDueRecurringExpenses)
                            val payerLeft = members.isNotEmpty() && members.none { it.id == item.effectivePaidBy }
                            val delete: () -> Unit = { toDelete = item }
                            RecurringRow(
                                icon = IconHelper.getIconByName(category?.iconName ?: "category"),
                                name = item.name,
                                caption = listOfNotNull(
                                    categoryName,
                                    if (payerLeft) stringResource(R.string.recurring_payer_left, payer)
                                    else stringResource(R.string.paid_by_name, payer),
                                    item.notes.takeIf { it.isNotBlank() }
                                ).joinToString(" · "),
                                dayText = stringResource(R.string.recurring_recurs_on_day, item.dayOfMonth),
                                amountText = formatMoney(currency, item.amount),
                                onDelete = if (readOnly) null else delete
                            )
                        }
                    }
                }
            }
        }
    }

    // Unlike personal, group data is shared — confirm before deleting for everyone
    toDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.delete_recurring_dialog_title)) },
            text = { Text(stringResource(R.string.delete_recurring_dialog_text, item.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteRecurring(item)
                        toDelete = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text(stringResource(R.string.delete_button)) }
            },
            dismissButton = {
                TextButton(onClick = { toDelete = null }) { Text(stringResource(R.string.cancel_button)) }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HouseholdAddRecurringScreen(
    viewModel: HouseholdViewModel,
    onNavigateBack: () -> Unit
) {
    val categories by viewModel.categories.collectAsState()
    val members by viewModel.members.collectAsState()
    val budget by viewModel.currentMonthBudget.collectAsState()
    val currency = budget?.currencySymbol ?: "$"
    val currentUserId = viewModel.currentUserId

    // Saveable: what was typed survives rotation and dark mode switching. IDs are
    // saved (the objects can't be); the objects come from the live lists.
    var name by rememberSaveable { mutableStateOf("") }
    var amount by rememberSaveable { mutableStateOf("") }
    var selectedCategoryId by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedCategory = categories.find { it.id == selectedCategoryId }
    var selectedPayerId by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedPayer = members.find { it.id == selectedPayerId }
    var notes by rememberSaveable { mutableStateOf("") }
    var dayOfMonth by rememberSaveable { mutableIntStateOf(1) }
    var dayOfMonthText by rememberSaveable { mutableStateOf("1") }
    var isDayFieldFocused by remember { mutableStateOf(false) }
    var showError by remember { mutableStateOf(false) }

    LaunchedEffect(members) {
        if (selectedPayer == null && members.isNotEmpty()) {
            selectedPayerId = (members.find { it.id == currentUserId } ?: members.first()).id
        }
    }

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
                prefix = { Text(currency) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                isError = showError && amount.toDoubleOrNull() == null,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(Dimens.HeaderSpacing))

            HouseholdCategoryDropdown(
                categories = categories,
                selected = selectedCategory,
                isError = showError && selectedCategory == null,
                onSelected = {
                    selectedCategoryId = it.id
                    showError = false
                }
            )

            Spacer(modifier = Modifier.height(Dimens.HeaderSpacing))

            PayerDropdown(
                members = members,
                selected = selectedPayer,
                currentUserId = currentUserId,
                onSelected = { selectedPayerId = it.id }
            )

            Spacer(modifier = Modifier.height(Dimens.HeaderSpacing))

            OutlinedTextField(
                value = dayOfMonthText,
                onValueChange = { input ->
                    // Digits only, max 2 characters
                    dayOfMonthText = input.filter { it.isDigit() }.take(2)
                    dayOfMonthText.toIntOrNull()?.takeIf { it in 1..31 }?.let { dayOfMonth = it }
                },
                label = { Text(stringResource(R.string.day_of_month_label)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                isError = showError && dayOfMonthText.toIntOrNull() !in 1..31,
                singleLine = true,
                supportingText = {
                    if (dayOfMonthText.toIntOrNull() in 1..31) {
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
                        // Clear the "1" placeholder on first tap, like the personal form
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
                    val value = amount.toDoubleOrNull()
                    val category = selectedCategory
                    val dayValid = dayOfMonthText.toIntOrNull() in 1..31
                    if (name.isBlank() || value == null || value <= 0 || category == null || !dayValid) {
                        showError = true
                        return@Button
                    }
                    viewModel.addRecurring(
                        amount = value,
                        categoryId = category.id,
                        name = name,
                        notes = notes,
                        dayOfMonth = dayOfMonth,
                        paidBy = selectedPayer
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
