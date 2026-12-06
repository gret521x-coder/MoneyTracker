// Copyright (c) 2026 Kevin D.L. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MoneyDao {
    @Query("SELECT * FROM transactions ORDER BY epochDay DESC, id DESC")
    fun observeTransactions(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM budgets")
    fun observeBudgets(): Flow<List<BudgetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveTransaction(transaction: TransactionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveBudget(budget: BudgetEntity)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteTransaction(id: Long)

    @Query("DELETE FROM budgets WHERE month = :month")
    suspend fun deleteBudget(month: String)

    // ---- Family sync helpers ----
    @Query("SELECT * FROM transactions WHERE remoteId = :remoteId LIMIT 1")
    suspend fun getByRemoteId(remoteId: String): TransactionEntity?

    @Query("SELECT * FROM transactions")
    suspend fun getAllOnce(): List<TransactionEntity>

    @Query("DELETE FROM transactions WHERE remoteId = :remoteId")
    suspend fun deleteByRemoteId(remoteId: String)

    @Query("DELETE FROM transactions")
    suspend fun deleteAllTransactions()

    @Query("DELETE FROM budgets")
    suspend fun deleteAllBudgets()

    @Query("SELECT * FROM budgets WHERE month = :month LIMIT 1")
    suspend fun getBudget(month: String): BudgetEntity?

    @Query("SELECT * FROM budgets")
    suspend fun getAllBudgetsOnce(): List<BudgetEntity>

    // ---- Per-category budgets (DB v3) ----
    @Query("SELECT * FROM category_budgets")
    fun observeCatBudgets(): Flow<List<CategoryBudgetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveCatBudget(budget: CategoryBudgetEntity)

    // ---- Personal recurring rules (DB v4, local only) ----
    @Query("SELECT * FROM recurring_rules ORDER BY dayOfMonth, name")
    suspend fun listRules(): List<RecurringRule>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveRule(rule: RecurringRule): Long

    @Query("DELETE FROM recurring_rules WHERE id = :id")
    suspend fun deleteRule(id: Long)

    @Query("DELETE FROM category_budgets WHERE month = :month AND category = :category")
    suspend fun deleteCatBudget(month: String, category: String)

    @Query("DELETE FROM category_budgets WHERE month = :month")
    suspend fun deleteCatBudgetsForMonth(month: String)

    @Query("SELECT * FROM category_budgets WHERE month = :month")
    suspend fun getCatBudgetsOnce(month: String): List<CategoryBudgetEntity>

    @Query("SELECT * FROM category_budgets")
    suspend fun getAllCatBudgetsOnce(): List<CategoryBudgetEntity>

    @Query("DELETE FROM category_budgets")
    suspend fun deleteAllCatBudgets()
}
