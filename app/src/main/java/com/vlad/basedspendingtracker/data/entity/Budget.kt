package com.vlad.basedspendingtracker.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(
    tableName = "budget",
    indices = [androidx.room.Index(value = ["currentMonth", "currentYear"], unique = true)]
)
data class Budget(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,
    val monthlyLimit: Double,
    val currentMonth: Int,
    val currentYear: Int,
    val currencySymbol: String = "$"
)