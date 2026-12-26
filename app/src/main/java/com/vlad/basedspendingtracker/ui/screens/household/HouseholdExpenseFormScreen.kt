package com.vlad.basedspendingtracker.ui.screens.household

import com.vlad.basedspendingtracker.ui.formatAmountForInput
import com.vlad.basedspendingtracker.ui.screens.formWindowInsets
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vlad.basedspendingtracker.R
import com.vlad.basedspendingtracker.ui.components.ScreenTopBar
import com.vlad.basedspendingtracker.data.household.ExpenseLookup
import com.vlad.basedspendingtracker.data.household.HouseholdCategory
import com.vlad.basedspendingtracker.data.household.Member
import com.vlad.basedspendingtracker.ui.components.AmountWithCurrency
import com.vlad.basedspendingtracker.ui.components.rememberForeignCurrencyState
import com.vlad.basedspendingtracker.ui.formatMoney
import com.vlad.basedspendingtracker.ui.theme.Dimens
import com.vlad.basedspendingtracker.ui.theme.PositiveGreen
import com.vlad.basedspendingtracker.ui.theme.PositiveGreenDark
import com.vlad.basedspendingtracker.viewmodel.HouseholdViewModel
import kotlin.math.abs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Add a group expense when [expenseId] is null, edit an existing one otherwise.
 *
 * Besides amount, category, payer and notes:
 * - Split between: who shares it (everyone by default).
 * - Currency: paid in another currency? Pick it next to the amount; today's
 *   rate fills in by itself, can be changed, and is saved with the expense.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HouseholdExpenseFormScreen(
    viewModel: HouseholdViewModel,
    expenseId: String?,
    onNavigateBack: () -> Unit
) {
    val categories by viewModel.categories.collectAsState()
    // App members and guests
    val members by viewModel.members.collectAsState()
    // Look up just this one expense, so editing works for any month
    val lookupFlow: Flow<ExpenseLookup?> = remember(expenseId) {
        expenseId?.let { viewModel.expense(it) } ?: flowOf(null)
    }
    val lookup by lookupFlow.collectAsState(initial = null)
    // A trip's own currency, or a household's current month
    val currency by viewModel.groupCurrency.collectAsState()
    val currentUserId = viewModel.currentUserId
    val darkTheme = isSystemInDarkTheme()

    val isEdit = expenseId != null
    val existing = lookup?.expense

    // Saveable: what was typed survives rotation, dark mode switching and language changes
    var amount by rememberSaveable { mutableStateOf("") }
    var isRefund by rememberSaveable { mutableStateOf(false) }
    // IDs are saved (the objects can't be); the objects come from the live lists
    var selectedCategoryId by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedCategory = categories.find { it.id == selectedCategoryId }
    var selectedPayerId by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedPayer = members.find { it.id == selectedPayerId }
    var splitIds by rememberSaveable(stateSaver = StringSetSaver) { mutableStateOf<Set<String>>(emptySet()) }
    var notes by rememberSaveable { mutableStateOf("") }
    var showError by remember { mutableStateOf(false) }
    // Saved too, so a rotation doesn't refill the form over the user's changes
    var initialized by rememberSaveable { mutableStateOf(false) }

    // Paid in another currency? (the picker next to the amount)
    val foreignCurrency = rememberForeignCurrencyState()

    // Fill the form once the data arrives (edit), or set defaults (add)
    LaunchedEffect(existing, categories, members) {
        if (initialized) return@LaunchedEffect
        if (isEdit) {
            if (existing != null && categories.isNotEmpty() && members.isNotEmpty()) {
                val shownAmount = existing.originalAmount ?: existing.amount
                amount = formatAmountForInput(abs(shownAmount))
                isRefund = shownAmount < 0
                notes = existing.notes
                selectedCategoryId = categories.find { it.id == existing.categoryId }?.id
                selectedPayerId = members.find { it.id == existing.paidBy }?.id
                // Older expenses have no list: they were split between the app members
                splitIds = existing.splitWith?.toSet()
                    ?: members.filter { !it.guest }.map { it.id }.toSet()
                foreignCurrency.restore(existing.originalCurrency, existing.exchangeRate)
                initialized = true
            }
        } else if (members.isNotEmpty()) {
            selectedPayerId = (members.find { it.id == currentUserId } ?: members.first()).id
            splitIds = members.map { it.id }.toSet()
            initialized = true
        }
    }

    val enteredValue = amount.toDoubleOrNull()
    // What the expense is worth in the group's currency
    val converted: Double? = enteredValue?.let { foreignCurrency.toHome(it) }
    val sharers = members.filter { it.id in splitIds }
    // People in the original split who have left the group since. They can't be
    // ticked or unticked any more, but dropping them would quietly move their
    // share onto everyone else, so they stay in the split.
    val formerSplitIds = remember(existing, members) {
        existing?.splitWith.orEmpty().filter { id -> members.none { it.id == id } }
    }
    val shareCount = sharers.size + formerSplitIds.size

    Scaffold(
        contentWindowInsets = formWindowInsets(),
        topBar = {
            ScreenTopBar(
                title = stringResource(if (isEdit) R.string.edit_expense_title else R.string.add_group_expense_title),
                onNavigateBack = onNavigateBack
            )
        }
    ) { padding ->
        // lookup != null means the server answered, so null here really means deleted
        if (isEdit && lookup != null && existing == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Text(stringResource(R.string.expense_not_found))
            }
            return@Scaffold
        }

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
                homeSymbol = currency,
                state = foreignCurrency,
                isAmountError = showError && amount.toDoubleOrNull() == null,
                isRateError = showError && foreignCurrency.code != null && foreignCurrency.rate == null
            )

            Spacer(modifier = Modifier.height(Dimens.ItemSpacing))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.refund_income_label),
                    style = MaterialTheme.typography.bodyMedium
                )
                Switch(checked = isRefund, onCheckedChange = { isRefund = it })
            }
            Text(
                text = stringResource(
                    if (isRefund) R.string.refund_note_positive else R.string.refund_note_negative
                ),
                style = MaterialTheme.typography.bodySmall,
                color = if (isRefund) {
                    if (darkTheme) PositiveGreenDark else PositiveGreen
                } else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )

            Spacer(modifier = Modifier.height(Dimens.SectionSpacing - Dimens.ItemSpacing))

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

            // Only worth showing when there's someone to leave out
            if (members.size > 1) {
                Spacer(modifier = Modifier.height(Dimens.HeaderSpacing))
                SplitSelector(
                    people = members,
                    selectedIds = splitIds,
                    currentUserId = currentUserId,
                    shareText = if (converted != null && shareCount > 0) {
                        stringResource(R.string.split_each, formatMoney(currency, abs(converted) / shareCount))
                    } else null,
                    isError = showError && shareCount == 0,
                    onChange = {
                        splitIds = it
                        showError = false
                    }
                )
            }
            if (formerSplitIds.isNotEmpty()) {
                Spacer(modifier = Modifier.height(Dimens.ItemSpacing))
                Text(
                    text = stringResource(R.string.split_keeps_former_members),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }

            Spacer(modifier = Modifier.height(Dimens.HeaderSpacing))

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text(stringResource(R.string.notes_optional_label)) },
                maxLines = 4,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp)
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
                    val value = enteredValue
                    val category = selectedCategory
                    val inGroupCurrency = converted
                    if (value == null || value <= 0 || category == null || inGroupCurrency == null ||
                        shareCount == 0
                    ) {
                        showError = true
                        return@Button
                    }
                    val sign = if (isRefund) -1 else 1
                    val signedAmount = sign * inGroupCurrency
                    val payer = selectedPayer
                    // Keep the members' order so the list reads naturally everywhere
                    // (people who left stay at the end)
                    val splitWith = sharers.map { it.id } + formerSplitIds
                    val foreign = foreignCurrency.foreignAmount(sign * value)

                    if (isEdit && existing != null) {
                        viewModel.updateExpense(
                            existing.copy(
                                amount = signedAmount,
                                categoryId = category.id,
                                notes = notes,
                                paidBy = payer?.id ?: existing.paidBy,
                                paidByName = payer?.displayName ?: existing.paidByName,
                                splitWith = splitWith,
                                originalAmount = foreign?.amount,
                                originalCurrency = foreign?.currency,
                                exchangeRate = foreign?.rate
                            )
                        )
                    } else {
                        viewModel.addExpense(
                            amount = signedAmount,
                            categoryId = category.id,
                            splitWith = splitWith,
                            notes = notes,
                            paidBy = payer,
                            original = foreign
                        )
                    }
                    onNavigateBack()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(Dimens.ButtonHeight)
            ) {
                Text(
                    stringResource(if (isEdit) R.string.save_changes_button else R.string.save_expense_button)
                )
            }
        }
    }
}
