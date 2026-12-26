package com.vlad.basedspendingtracker.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.vlad.basedspendingtracker.data.dao.BudgetDao
import com.vlad.basedspendingtracker.data.dao.CategoryDao
import com.vlad.basedspendingtracker.data.dao.ExpenseDao
import com.vlad.basedspendingtracker.data.dao.RecurringExpenseDao
import com.vlad.basedspendingtracker.data.entity.Budget
import com.vlad.basedspendingtracker.data.entity.Category
import com.vlad.basedspendingtracker.data.entity.Expense
import com.vlad.basedspendingtracker.data.entity.RecurringExpense


@Database(
    entities = [Category::class, Expense::class, Budget::class, RecurringExpense::class],
    version = 10,
    exportSchema = true
)

abstract class AppDatabase : RoomDatabase() {
    abstract fun categoryDao(): CategoryDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun budgetDao(): BudgetDao
    abstract fun recurringExpenseDao(): RecurringExpenseDao

    companion object {
        /**
         * 9 -> 10: expenses paid in another currency. Three new optional
         * columns; every existing expense keeps its data and gets NULL (paid in
         * the budget's own currency).
         */
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `expenses` ADD COLUMN `originalAmount` REAL")
                db.execSQL("ALTER TABLE `expenses` ADD COLUMN `originalCurrency` TEXT")
                db.execSQL("ALTER TABLE `expenses` ADD COLUMN `exchangeRate` REAL")
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "spending_tracker_database"
                )
                    // Version 9 is the first schema real users have. Databases from
                    // older development builds (1-8) are still wiped and recreated,
                    // but from 9 on every schema change needs a real Migration,
                    // added with .addMigrations(...). Without one, Room crashes on
                    // upgrade instead of silently deleting the user's data.
                    .fallbackToDestructiveMigrationFrom(true, 1, 2, 3, 4, 5, 6, 7, 8)
                    .addMigrations(MIGRATION_9_10)
                    // No destructive fallback on downgrade: installing an older build
                    // over a newer one would silently delete every personal expense.
                    // A crash is safer; installing the newer build again fixes it.
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}