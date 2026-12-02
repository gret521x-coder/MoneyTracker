package com.example.moneytracker.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "budgets")
data class BudgetEntity(
    @PrimaryKey val month: String,
    val limitCentavos: Long,
    // Family sync fields (added in DB v2)
    val updatedAt: Long = 0L,
    val owner: String = ""
)
