// Copyright (c) 2026 gret521x-coder. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.data

import androidx.room.Entity

@Entity(tableName = "category_budgets", primaryKeys = ["month", "category"])
data class CategoryBudgetEntity(
    val month: String,
    val category: String,
    val limitCentavos: Long,
    val updatedAt: Long = 0L,
    val owner: String = ""
)
