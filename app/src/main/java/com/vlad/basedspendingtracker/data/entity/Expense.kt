package com.vlad.basedspendingtracker.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "expenses",
    foreignKeys = [
        ForeignKey(
            entity = Category::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["categoryId"])]
)
data class Expense(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,
    val amount: Double,
    val categoryId: Int,
    val date: Long,
    val notes: String = "",
    // Paid in another currency (added in database version 10): the original
    // amount and ISO currency code, and the rate used (budget currency per 1
    // unit). [amount] is already converted, so totals never shift later.
    val originalAmount: Double? = null,
    val originalCurrency: String? = null,
    val exchangeRate: Double? = null
)

