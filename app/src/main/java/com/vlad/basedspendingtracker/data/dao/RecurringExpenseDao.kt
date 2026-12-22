package com.vlad.basedspendingtracker.data.dao

import androidx.room.*
import com.vlad.basedspendingtracker.data.entity.RecurringExpense
import kotlinx.coroutines.flow.Flow

@Dao
interface RecurringExpenseDao {
    @Query("SELECT * FROM recurring_expenses ORDER BY name ASC")
    fun getAllRecurringExpenses(): Flow<List<RecurringExpense>>

    @Insert
    suspend fun insertRecurringExpense(recurringExpense: RecurringExpense)

    @Delete
    suspend fun deleteRecurringExpense(recurringExpense: RecurringExpense)

    @Query("DELETE FROM recurring_expenses")
    suspend fun deleteAllRecurringExpenses()
}