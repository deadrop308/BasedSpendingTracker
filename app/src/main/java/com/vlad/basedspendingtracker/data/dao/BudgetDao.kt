package com.vlad.basedspendingtracker.data.dao

import androidx.room.*
import com.vlad.basedspendingtracker.data.entity.Budget
import kotlinx.coroutines.flow.Flow

@Dao
interface BudgetDao {
    @Query("SELECT * FROM budget WHERE currentMonth = :month AND currentYear = :year")
    fun getBudget(month: Int, year: Int): Flow<Budget?>

    /** Number of budget rows ever created. 0 means the user hasn't finished onboarding. */
    @Query("SELECT COUNT(*) FROM budget")
    fun countBudgets(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBudget(budget: Budget)

    @Update
    suspend fun updateBudget(budget: Budget)
}