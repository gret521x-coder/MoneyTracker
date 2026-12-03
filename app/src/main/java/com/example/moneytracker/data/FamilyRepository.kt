package com.example.moneytracker.data

import android.app.Application
import com.example.moneytracker.sync.FamilySync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local Room DB first (always works offline), cloud sync second (best effort).
 */
class FamilyRepository(app: Application) {
    private val dao = MoneyDatabase.get(app).moneyDao()

    val transactions: Flow<List<TransactionEntity>> = dao.observeTransactions()
    val budgets: Flow<List<BudgetEntity>> = dao.observeBudgets()

    suspend fun save(transaction: TransactionEntity) {
        val stamped = transaction.copy(
            updatedAt = System.currentTimeMillis(),
            owner = transaction.owner.ifBlank { FamilySync.ownerName() }
        )
        val rowId = dao.saveTransaction(stamped)
        FamilySync.pushTransaction(stamped.copy(id = rowId))
    }

    /** Saves only if no local row has this remoteId. Returns false if skipped. */
    suspend fun saveIfAbsent(transaction: TransactionEntity): Boolean {
        if (transaction.remoteId.isNotBlank() && dao.getByRemoteId(transaction.remoteId) != null) {
            return false
        }
        save(transaction)
        return true
    }

    suspend fun delete(transaction: TransactionEntity) {
        dao.deleteTransaction(transaction.id)
        FamilySync.pushDeleteTransaction(transaction.remoteId)
    }

    suspend fun setBudget(month: String, limitCentavos: Long?) {
        if (limitCentavos == null) {
            dao.deleteBudget(month)
        } else {
            dao.saveBudget(
                BudgetEntity(
                    month = month,
                    limitCentavos = limitCentavos,
                    updatedAt = System.currentTimeMillis(),
                    owner = FamilySync.ownerName()
                )
            )
        }
        FamilySync.pushBudget(month)
    }

    // ---------- backup export / import ----------

    suspend fun exportAll(): String = withContext(Dispatchers.IO) {
        val txArr = JSONArray()
        for (t in dao.getAllOnce()) {
            txArr.put(
                JSONObject()
                    .put("amountCentavos", t.amountCentavos)
                    .put("type", t.type)
                    .put("category", t.category)
                    .put("epochDay", t.epochDay)
                    .put("note", t.note)
                    .put("owner", t.owner)
            )
        }
        val budgetArr = JSONArray()
        for (b in dao.getAllBudgetsOnce()) {
            budgetArr.put(
                JSONObject()
                    .put("month", b.month)
                    .put("limitCentavos", b.limitCentavos)
                    .put("owner", b.owner)
            )
        }
        JSONObject()
            .put("app", "MoneyTracker")
            .put("version", 1)
            .put("transactions", txArr)
            .put("budgets", budgetArr)
            .toString(2)
    }

    /**
     * Imports a backup file. Returns number of transactions imported.
     * Imported rows are treated as new so they upload to the family cloud.
     */
    suspend fun importAll(json: String): Int = withContext(Dispatchers.IO) {
        val root = JSONObject(json)
        val txArr = root.optJSONArray("transactions") ?: JSONArray()
        val now = System.currentTimeMillis()
        val owner = FamilySync.ownerName()
        var count = 0
        for (i in 0 until txArr.length()) {
            val o = txArr.getJSONObject(i)
            dao.saveTransaction(
                TransactionEntity(
                    id = 0,
                    amountCentavos = o.optLong("amountCentavos"),
                    type = o.optString("type", "EXPENSE").ifBlank { "EXPENSE" },
                    category = o.optString("category", "Other").ifBlank { "Other" },
                    epochDay = o.optLong("epochDay"),
                    note = o.optString("note", ""),
                    remoteId = "",
                    updatedAt = now,
                    owner = o.optString("owner", owner)
                )
            )
            count++
        }
        val budgetArr = root.optJSONArray("budgets") ?: JSONArray()
        for (i in 0 until budgetArr.length()) {
            val o = budgetArr.getJSONObject(i)
            val month = o.optString("month", "")
            if (month.isNotBlank()) {
                dao.saveBudget(
                    BudgetEntity(
                        month = month,
                        limitCentavos = o.optLong("limitCentavos"),
                        updatedAt = now,
                        owner = o.optString("owner", owner)
                    )
                )
            }
        }
        // Best-effort upload of everything imported.
        for (t in dao.getAllOnce()) FamilySync.pushTransaction(t)
        for (b in dao.getAllBudgetsOnce()) FamilySync.pushBudget(b.month)
        count
    }
}
