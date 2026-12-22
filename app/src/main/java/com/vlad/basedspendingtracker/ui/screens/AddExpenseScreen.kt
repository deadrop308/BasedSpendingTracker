package com.vlad.basedspendingtracker.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import com.vlad.basedspendingtracker.R
import com.vlad.basedspendingtracker.viewmodel.MainViewModel

@Composable
fun AddExpenseScreen(
    viewModel: MainViewModel,
    onNavigateBack: () -> Unit
) {
    val categories by viewModel.allCategories.collectAsState(initial = emptyList())
    val budget by viewModel.currentMonthBudget.collectAsState(initial = null)

    ExpenseForm(
        title = stringResource(R.string.add_expense_title),
        saveLabel = stringResource(R.string.save_expense_button),
        categories = categories,
        currencySymbol = budget?.currencySymbol ?: "$",
        onNavigateBack = onNavigateBack,
        onSave = { signedAmount, category, notes, original ->
            viewModel.addExpense(
                amount = signedAmount,
                categoryId = category.id,
                date = System.currentTimeMillis(),
                notes = notes,
                original = original
            )
            onNavigateBack()
        }
    )
}
