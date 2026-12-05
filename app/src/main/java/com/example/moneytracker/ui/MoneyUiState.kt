// Copyright (c) 2026 gret521x-coder. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.ui

import com.example.moneytracker.data.TransactionEntity
import java.time.YearMonth

data class MoneyUiState(
    val month: YearMonth = YearMonth.now(),
    val monthlyTransactions: List<TransactionEntity> = emptyList(),
    val allTransactions: List<TransactionEntity> = emptyList(),
    val income: Long = 0,
    val expenses: Long = 0,
    val balance: Long = 0,
    val opening: Long = 0,
    val categoryExpenses: Map<String, Long> = emptyMap(),
    val budget: Long? = null,
    val catBudgets: Map<String, Long> = emptyMap()
)
