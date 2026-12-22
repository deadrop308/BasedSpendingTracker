package com.vlad.basedspendingtracker.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.vlad.basedspendingtracker.R
import com.vlad.basedspendingtracker.data.entity.Category
import com.vlad.basedspendingtracker.data.entity.Expense
import com.vlad.basedspendingtracker.ui.formatAmountForInput
import com.vlad.basedspendingtracker.viewmodel.MainViewModel
import kotlin.math.abs

@Composable
fun EditExpenseScreen(
    viewModel: MainViewModel,
    expenseId: Int,
    onNavigateBack: () -> Unit
) {
    // null = still loading. An empty list here would mean "loaded, nothing there",
    // which used to flash "Expense not found" for a moment on every open.
    val categories: List<Category>? by viewModel.allCategories.collectAsState(initial = null)
    val allExpenses: List<Expense>? by viewModel.allExpenses.collectAsState(initial = null)
    val budget by viewModel.currentMonthBudget.collectAsState(initial = null)

    val loadedCategories = categories
    val loadedExpenses = allExpenses
    if (loadedCategories == null || loadedExpenses == null) return

    val expense = loadedExpenses.find { it.id == expenseId }
    if (expense == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.expense_not_found))
        }
        return
    }

    // Refunds are stored as negative amounts: show the positive number with the
    // refund switch on, rather than "-25.0" (which the field would reject).
    ExpenseForm(
        title = stringResource(R.string.edit_expense_title),
        saveLabel = stringResource(R.string.save_changes_button),
        categories = loadedCategories,
        currencySymbol = budget?.currencySymbol ?: "$",
        onNavigateBack = onNavigateBack,
        // Paid in another currency: show what was actually paid, in that currency
        initialAmount = formatAmountForInput(abs(expense.originalAmount ?: expense.amount)),
        initialIsRefund = (expense.originalAmount ?: expense.amount) < 0,
        initialCurrency = expense.originalCurrency,
        initialRate = expense.exchangeRate,
        initialCategory = loadedCategories.find { it.id == expense.categoryId },
        initialNotes = expense.notes,
        onSave = { signedAmount, category, notes, original ->
            viewModel.updateExpense(
                expenseId = expense.id,
                amount = signedAmount,
                categoryId = category.id,
                notes = notes,
                original = original
            )
            onNavigateBack()
        }
    )
}
