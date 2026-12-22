package com.vlad.basedspendingtracker.data.repository

import com.vlad.basedspendingtracker.data.dao.BudgetDao
import com.vlad.basedspendingtracker.data.dao.CategoryDao
import com.vlad.basedspendingtracker.data.dao.ExpenseDao
import com.vlad.basedspendingtracker.data.dao.RecurringExpenseDao
import com.vlad.basedspendingtracker.data.entity.Budget
import com.vlad.basedspendingtracker.data.entity.Category
import com.vlad.basedspendingtracker.data.entity.Expense
import com.vlad.basedspendingtracker.data.entity.RecurringExpense
import kotlinx.coroutines.flow.Flow

class SpendingRepository(
    private val categoryDao: CategoryDao,
    private val expenseDao: ExpenseDao,
    private val budgetDao: BudgetDao,
    private val recurringExpenseDao: RecurringExpenseDao
) {
    // Category operations
    val allCategories: Flow<List<Category>> = categoryDao.getAllCategories()

    suspend fun insertCategory(category: Category) {
        categoryDao.insertCategory(category)
    }

    suspend fun deleteCategory(category: Category) {
        categoryDao.deleteCategory(category)
    }

    suspend fun getCategoryCount(): Int {
        return categoryDao.getCategoryCount()
    }

    suspend fun updateCategoryBudget(categoryId: Int, budget: Double?) {
        categoryDao.updateCategoryBudget(categoryId, budget)
    }

    // Expense operations
    val allExpenses: Flow<List<Expense>> = expenseDao.getAllExpenses()

    suspend fun insertExpense(expense: Expense) {
        expenseDao.insertExpense(expense)
    }

    suspend fun deleteExpense(expense: Expense) {
        expenseDao.deleteExpense(expense)
    }

    suspend fun deleteAllExpenses() {
        expenseDao.deleteAllExpenses()
    }

    // Budget operations
    fun getBudget(month: Int, year: Int): Flow<Budget?> = budgetDao.getBudget(month, year)

    fun getCurrentMonthBudget(): Flow<Budget?> {
        val calendar = java.util.Calendar.getInstance()
        val currentMonth = calendar.get(java.util.Calendar.MONTH) + 1
        val currentYear = calendar.get(java.util.Calendar.YEAR)
        return budgetDao.getBudget(currentMonth, currentYear)
    }

    val budgetCount: Flow<Int> = budgetDao.countBudgets()

    suspend fun insertBudget(budget: Budget) {
        budgetDao.insertBudget(budget)
    }

    suspend fun updateBudget(budget: Budget) {
        budgetDao.updateBudget(budget)
    }

    suspend fun updateExpense(expense: Expense) {
        expenseDao.updateExpense(expense)
    }

    // Recurring expense operations
    val allRecurringExpenses: Flow<List<RecurringExpense>> = recurringExpenseDao.getAllRecurringExpenses()

    suspend fun insertRecurringExpense(recurringExpense: RecurringExpense) {
        recurringExpenseDao.insertRecurringExpense(recurringExpense)
    }

    suspend fun deleteRecurringExpense(recurringExpense: RecurringExpense) {
        recurringExpenseDao.deleteRecurringExpense(recurringExpense)
    }

    suspend fun deleteAllRecurringExpenses() {
        recurringExpenseDao.deleteAllRecurringExpenses()
    }
}