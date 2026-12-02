package com.example.moneytracker.data

import kotlinx.coroutines.flow.Flow

class MoneyRepository(private val dao: MoneyDao) {
    val transactions: Flow<List<TransactionEntity>> = dao.observeTransactions()
    val budgets: Flow<List<BudgetEntity>> = dao.observeBudgets()

    suspend fun save(transaction: TransactionEntity) {
        dao.saveTransaction(transaction)
    }

    suspend fun delete(id: Long) {
        dao.deleteTransaction(id)
    }

    suspend fun setBudget(month: String, limitCentavos: Long?) {
        if (limitCentavos == null) {
            dao.deleteBudget(month)
        } else {
            dao.saveBudget(BudgetEntity(month = month, limitCentavos = limitCentavos))
        }
    }
}
