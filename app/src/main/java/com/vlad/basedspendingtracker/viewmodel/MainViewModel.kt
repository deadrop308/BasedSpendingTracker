package com.vlad.basedspendingtracker.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vlad.basedspendingtracker.data.LastCheckManager
import com.vlad.basedspendingtracker.data.entity.Budget
import com.vlad.basedspendingtracker.data.entity.Category
import com.vlad.basedspendingtracker.data.entity.Expense
import com.vlad.basedspendingtracker.data.rates.ForeignAmount
import com.vlad.basedspendingtracker.data.entity.RecurringExpense
import com.vlad.basedspendingtracker.data.repository.SpendingRepository
import com.vlad.basedspendingtracker.util.daysInMonth
import com.vlad.basedspendingtracker.util.isInMonth
import com.vlad.basedspendingtracker.util.previousMonth
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.vlad.basedspendingtracker.util.CurrentMonth
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import android.util.Log
import com.vlad.basedspendingtracker.R
import java.util.Calendar

/**
 * @param onDataChanged called after every write that can change the totals the
 * home-screen widget shows. The Activity passes a function that refreshes the widget.
 */
class MainViewModel(
    private val repository: SpendingRepository,
    private val onDataChanged: () -> Unit = {}
) : ViewModel() {

    private companion object {
        // Shared by every MainViewModel in the process (the app and the widget dialog)
        val checkLock = Mutex()
    }

    // Expose data from repository
    val allCategories: Flow<List<Category>> = repository.allCategories
    val allExpenses: Flow<List<Expense>> = repository.allExpenses
    fun getBudget(month: Int, year: Int): Flow<Budget?> = repository.getBudget(month, year)

    // This month's budget; follows the calendar when the app stays open into a new month
    @OptIn(ExperimentalCoroutinesApi::class)
    val currentMonthBudget: Flow<Budget?> = CurrentMonth.value
        .flatMapLatest { (year, month) -> repository.getBudget(month, year) }

    /** How many monthly budgets exist. 0 means onboarding hasn't been completed. */
    val budgetCount: Flow<Int> = repository.budgetCount

    /** Short messages for the user (string resources), e.g. a save that failed. */
    private val _errors = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    val errors: SharedFlow<Int> = _errors.asSharedFlow()

    /**
     * Runs a database write, then refreshes the widget once it has actually finished.
     * A failed write (say, Undo for an expense whose category was deleted meanwhile)
     * shows a message instead of crashing the app.
     */
    private fun write(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
                onDataChanged()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("MainViewModel", "Database write failed", e)
                _errors.tryEmit(R.string.error_save_failed)
            }
        }
    }

    fun addCategory(name: String, isCustom: Boolean = true, iconName: String = "category") = write {
        repository.insertCategory(Category(name = name, isCustom = isCustom, iconName = iconName))
    }

    fun deleteCategory(deletedCategory: Category) = write {
        // Cascades to the category's expenses, so the widget total can change
        repository.deleteCategory(deletedCategory)
    }

    fun updateCategoryBudget(categoryId: Int, budget: Double?) = write {
        repository.updateCategoryBudget(categoryId, budget)
    }

    /** [original]: set when it was paid in another currency ([amount] is already converted). */
    fun addExpense(amount: Double, categoryId: Int, date: Long, notes: String = "", original: ForeignAmount? = null) = write {
        insertExpense(amount, categoryId, date, notes, original)
    }

    /**
     * Same as [addExpense], but suspends until the expense is saved and the widget
     * has been told to refresh. Used by the widget's quick-add dialog, which closes
     * right afterwards and would otherwise cancel the save.
     */
    suspend fun addExpenseNow(amount: Double, categoryId: Int, date: Long, notes: String = ""): Boolean =
        try {
            insertExpense(amount, categoryId, date, notes)
            onDataChanged()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // E.g. its category was deleted while the dialog was open
            Log.w("MainViewModel", "Quick-add save failed", e)
            false
        }

    private suspend fun insertExpense(
        amount: Double,
        categoryId: Int,
        date: Long,
        notes: String,
        original: ForeignAmount? = null
    ) {
        repository.insertExpense(
            Expense(
                amount = amount,
                categoryId = categoryId,
                date = date,
                notes = notes,
                originalAmount = original?.amount,
                originalCurrency = original?.currency,
                exchangeRate = original?.rate
            )
        )
    }

    fun deleteExpense(deletedExpense: Expense) = write {
        repository.deleteExpense(deletedExpense)
    }

    /** Undo for a delete: puts the same expense (same id) back. */
    fun restoreExpense(expense: Expense) = write {
        repository.insertExpense(expense)
    }

    fun setInitialBudget(monthlyLimit: Double, currentMonth: Int, currentYear: Int, currencySymbol: String = "$") = write {
        repository.insertBudget(
            Budget(
                monthlyLimit = monthlyLimit,
                currentMonth = currentMonth,
                currentYear = currentYear,
                currencySymbol = currencySymbol
            )
        )
    }

    fun updateBudgetLimit(newLimit: Double) = write {
        val calendar = Calendar.getInstance()
        val currentMonth = calendar.get(Calendar.MONTH) + 1
        val currentYear = calendar.get(Calendar.YEAR)

        val currentBudget = repository.getBudget(currentMonth, currentYear).first()
        currentBudget?.let {
            repository.updateBudget(it.copy(monthlyLimit = newLimit))
        }
    }

    fun initializeDefaultCategories() {
        viewModelScope.launch {
            val count = repository.getCategoryCount()
            if (count == 0) {
                // Stored in English; translated on screen by categoryDisplayName()
                val defaultCategories = listOf(
                    Category(name = "House", isCustom = false, iconName = "home"),
                    Category(name = "Healthcare", isCustom = false, iconName = "medical_services"),
                    Category(name = "Groceries", isCustom = false, iconName = "shopping_cart"),
                    Category(name = "Hobbies", isCustom = false, iconName = "sports_esports"),
                    Category(name = "Bars & Restaurants", isCustom = false, iconName = "restaurant"),
                    Category(name = "Entertainment", isCustom = false, iconName = "movie")
                )
                defaultCategories.forEach { repository.insertCategory(it) }
            }
        }
    }

    /**
     * Makes sure this month has a budget and creates every recurring payment that
     * fell due since the last check. Suspends until all of it is saved, so callers
     * can safely refresh the widget or close afterwards.
     */
    suspend fun checkAndResetBudgetIfNewMonth(context: Context) = checkLock.withLock {
        // One at a time across the app (resume, widget): two overlapping runs could
        // both see a payment as missing and add it twice
        val calendar = Calendar.getInstance()
        val currentMonth = calendar.get(Calendar.MONTH) + 1
        val currentYear = calendar.get(Calendar.YEAR)

        ensureBudgetExists(currentYear, currentMonth)
        checkRecurringPaymentsSinceLastCheck(context)
        onDataChanged()
    }

    // Date-range checker - checks all days since last run
    private suspend fun checkRecurringPaymentsSinceLastCheck(context: Context) {
        val lastCheckManager = LastCheckManager(context)
        val datesToCheck = lastCheckManager.getDatesSinceLastCheck()
        if (datesToCheck.isEmpty()) return // Already checked today

        val recurringExpenses = repository.allRecurringExpenses.first()
        val existingExpenses = repository.allExpenses.first()

        datesToCheck.forEach { (year, month, day) ->
            // Fills in budgets for any months skipped while the app wasn't opened
            ensureBudgetExists(year, month)

            recurringExpenses.forEach { recurring ->
                // e.g. a payment on the 31st happens on the 30th in April, 28th/29th in February
                val actualDay = minOf(recurring.dayOfMonth, daysInMonth(year, month))
                if (day != actualDay) return@forEach

                val notes = recurringNote(recurring.name, recurring.notes)
                // Match the full generated note, not "contains the name", so
                // "Netflix" isn't mistaken for "Netflix Family"
                val alreadyCreated = existingExpenses.any { expense ->
                    val expenseCal = Calendar.getInstance().apply { timeInMillis = expense.date }
                    isInMonth(expense.date, month, year) &&
                        expenseCal.get(Calendar.DAY_OF_MONTH) == day &&
                        expense.categoryId == recurring.categoryId &&
                        expense.notes == notes
                }

                if (!alreadyCreated) {
                    val expenseDate = Calendar.getInstance().apply {
                        clear()
                        set(year, month - 1, day, 12, 0, 0)
                    }.timeInMillis
                    insertExpense(recurring.amount, recurring.categoryId, expenseDate, notes)
                }
            }
        }

        lastCheckManager.updateLastCheckDate(datesToCheck.last())
    }

    private fun recurringNote(name: String, notes: String): String =
        if (notes.isNotEmpty()) "$name - $notes" else name

    // Helper to ensure budget exists for a given month/year
    private suspend fun ensureBudgetExists(year: Int, month: Int) {
        if (repository.getBudget(month, year).first() != null) return

        val (prevYear, prevMonth) = previousMonth(year, month)
        val previousBudget = repository.getBudget(prevMonth, prevYear).first() ?: return

        repository.insertBudget(
            Budget(
                monthlyLimit = previousBudget.monthlyLimit,
                currentMonth = month,
                currentYear = year,
                currencySymbol = previousBudget.currencySymbol
            )
        )
    }

    fun updateExpense(
        expenseId: Int,
        amount: Double,
        categoryId: Int,
        notes: String,
        original: ForeignAmount? = null
    ) = write {
        val expense = repository.allExpenses.first().find { it.id == expenseId }
        if (expense != null) {
            repository.updateExpense(
                expense.copy(
                    amount = amount,
                    categoryId = categoryId,
                    notes = notes,
                    originalAmount = original?.amount,
                    originalCurrency = original?.currency,
                    exchangeRate = original?.rate
                )
            )
        }
    }

    // Recurring expense operations
    val allRecurringExpenses: Flow<List<RecurringExpense>> = repository.allRecurringExpenses

    fun addRecurringExpense(amount: Double, categoryId: Int, name: String, notes: String = "", dayOfMonth: Int = 1) = write {
        repository.insertRecurringExpense(
            RecurringExpense(
                amount = amount,
                categoryId = categoryId,
                name = name,
                notes = notes,
                dayOfMonth = dayOfMonth
            )
        )

        // Create this month's expense right away if its day has already come
        val calendar = Calendar.getInstance()
        val currentDay = calendar.get(Calendar.DAY_OF_MONTH)
        val actualDay = minOf(dayOfMonth, calendar.getActualMaximum(Calendar.DAY_OF_MONTH))

        if (currentDay >= actualDay) {
            insertExpense(amount, categoryId, System.currentTimeMillis(), recurringNote(name, notes))
        }
        // Otherwise it's created on its day by checkAndResetBudgetIfNewMonth
    }

    fun deleteRecurringExpense(recurringExpense: RecurringExpense) = write {
        repository.deleteRecurringExpense(recurringExpense)
    }

    // Statistics functions
    data class CategoryStats(
        val category: Category,
        val totalSpent: Double,
        val percentage: Double,
        val expenseCount: Int
    )

    fun getCategoryStatistics(month: Int, year: Int): Flow<List<CategoryStats>> {
        return combine(allCategories, allExpenses) { categories, expenses ->
            val monthExpenses = expenses.filter { isInMonth(it.date, month, year) }
            val totalSpent = monthExpenses.sumOf { it.amount }

            categories.mapNotNull { category ->
                val categoryExpenses = monthExpenses.filter { it.categoryId == category.id }
                val categoryTotal = categoryExpenses.sumOf { it.amount }

                if (categoryTotal > 0) {
                    CategoryStats(
                        category = category,
                        totalSpent = categoryTotal,
                        percentage = if (totalSpent > 0) (categoryTotal / totalSpent) * 100 else 0.0,
                        expenseCount = categoryExpenses.size
                    )
                } else null
            }.sortedByDescending { it.totalSpent }
        }
    }

    // Other Operations
    fun updateCurrency(currencySymbol: String) = write {
        val calendar = Calendar.getInstance()
        val currentMonth = calendar.get(Calendar.MONTH) + 1
        val currentYear = calendar.get(Calendar.YEAR)

        val currentBudget = repository.getBudget(currentMonth, currentYear).first()
        currentBudget?.let {
            repository.updateBudget(it.copy(currencySymbol = currencySymbol))
        }
    }

    fun clearAllHistory() = write {
        repository.deleteAllExpenses()
        repository.deleteAllRecurringExpenses()
    }
}
