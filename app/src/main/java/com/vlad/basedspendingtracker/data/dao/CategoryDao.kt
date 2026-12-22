package com.vlad.basedspendingtracker.data.dao

import androidx.room.*
import com.vlad.basedspendingtracker.data.entity.Category
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY name ASC")
    fun getAllCategories(): Flow<List<Category>>

    // Plain insert, never REPLACE: SQLite performs REPLACE as delete + insert,
    // and the delete cascades to every expense and recurring payment in the category.
    @Insert
    suspend fun insertCategory(category: Category)

    @Query("UPDATE categories SET monthlyBudget = :budget WHERE id = :categoryId")
    suspend fun updateCategoryBudget(categoryId: Int, budget: Double?)

    @Delete
    suspend fun deleteCategory(category: Category)

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun getCategoryCount(): Int
}