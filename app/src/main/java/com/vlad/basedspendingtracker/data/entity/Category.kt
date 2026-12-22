package com.vlad.basedspendingtracker.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "categories")
data class Category(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,
    val name: String,
    val isCustom: Boolean = false,
    val monthlyBudget: Double? = null,
    val iconName: String = "category"
)