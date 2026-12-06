// Copyright (c) 2026 Kevin D.L. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.data

import android.app.Application
import com.example.moneytracker.money.PaySchedule
import com.example.moneytracker.money.PaySettings
import com.example.moneytracker.money.loadPaySettings
import com.example.moneytracker.money.savePaySettings
import com.example.moneytracker.sync.FamilySync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * Local Room DB first (always works offline), cloud sync second (best effort).
 */
class FamilyRepository(private val app: Application) {
    private val dao = MoneyDatabase.get(app).moneyDao()
    // Serializes check-then-save so a double-tap can never slip two rows
    // with the same remoteId past saveIfAbsent.
    private val writeMutex = Mutex()

    val transactions: Flow<List<TransactionEntity>> = dao.observeTransactions()
    val budgets: Flow<List<BudgetEntity>> = dao.observeBudgets()
    val catBudgets: Flow<List<CategoryBudgetEntity>> = dao.observeCatBudgets()

    suspend fun save(transaction: TransactionEntity) = writeMutex.withLock {
        saveLocked(transaction)
    }

    private suspend fun saveLocked(transaction: TransactionEntity) {
        val stamped = transaction.copy(
            updatedAt = System.currentTimeMillis(),
            owner = transaction.owner.ifBlank { FamilySync.ownerName() }
        )
        val rowId = dao.saveTransaction(stamped)
        FamilySync.pushTransaction(stamped.copy(id = rowId))
    }

    /** Saves only if no local row has this remoteId. Returns false if skipped. */
    suspend fun saveIfAbsent(transaction: TransactionEntity): Boolean = writeMutex.withLock {
        if (transaction.remoteId.isNotBlank() && dao.getByRemoteId(transaction.remoteId) != null) {
            return@withLock false
        }
        saveLocked(transaction)
        true
    }

    suspend fun delete(transaction: TransactionEntity) = writeMutex.withLock {
        dao.deleteTransaction(transaction.id)
        FamilySync.pushDeleteTransaction(transaction.remoteId)
    }

    // Personal recurring rules (v2.94): local only, never synced.
    suspend fun listRules(): List<RecurringRule> = dao.listRules()

    suspend fun saveRule(rule: RecurringRule) = writeMutex.withLock {
        dao.saveRule(rule)
    }

    suspend fun deleteRule(rule: RecurringRule) = writeMutex.withLock {
        dao.deleteRule(rule.id)
    }

    suspend fun setBudget(month: String, limitCentavos: Long?) {
        // Diff-before-write: an unchanged value on a synced month skips
        // the cloud write. Unsynced months always push (offline-first row).
        if (dao.getBudget(month)?.limitCentavos == limitCentavos && FamilySync.isMonthKnown(month)) return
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

    suspend fun setCatBudget(month: String, category: String, limitCentavos: Long?) {
        val cur = dao.getCatBudgetsOnce(month).firstOrNull { it.category == category }?.limitCentavos
        if (cur == limitCentavos && FamilySync.isMonthKnown(month)) return
        if (limitCentavos == null) {
            dao.deleteCatBudget(month, category)
            FamilySync.noteCatDeleted(month, category)
        } else {
            dao.saveCatBudget(
                CategoryBudgetEntity(
                    month = month,
                    category = category,
                    limitCentavos = limitCentavos,
                    updatedAt = System.currentTimeMillis(),
                    owner = FamilySync.ownerName()
                )
            )
            FamilySync.clearCatTombstone(month, category)
        }
        FamilySync.pushBudget(month)
    }

    /**
     * Batch budget save: diffs every field, writes only changes locally,
     * uploads once. The dialog's Save used to fire 10 full-doc writes.
     */
    suspend fun setBudgets(month: String, limitCentavos: Long?, cats: Map<String, Long?>) {
        var changed = false
        if (dao.getBudget(month)?.limitCentavos != limitCentavos) {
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
            changed = true
        }
        val current = dao.getCatBudgetsOnce(month).associate { it.category to it.limitCentavos }
        for ((cat, lim) in cats) {
            if (current[cat] == lim) continue
            if (lim == null) {
                dao.deleteCatBudget(month, cat)
                FamilySync.noteCatDeleted(month, cat)
            } else {
                dao.saveCatBudget(
                    CategoryBudgetEntity(
                        month = month,
                        category = cat,
                        limitCentavos = lim,
                        updatedAt = System.currentTimeMillis(),
                        owner = FamilySync.ownerName()
                    )
                )
                FamilySync.clearCatTombstone(month, cat)
            }
            changed = true
        }
        if (changed || !FamilySync.isMonthKnown(month)) FamilySync.pushBudget(month)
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
        val catArr = JSONArray()
        for (b in dao.getAllCatBudgetsOnce()) {
            catArr.put(
                JSONObject()
                    .put("month", b.month)
                    .put("category", b.category)
                    .put("limitCentavos", b.limitCentavos)
                    .put("owner", b.owner)
            )
        }
        val root = JSONObject()
            .put("app", "MoneyTracker")
            .put("version", 2)
            .put("transactions", txArr)
            .put("budgets", budgetArr)
            .put("catBudgets", catArr)
            .put(
                "pots", JSONObject()
                    .put("savings", FamilySync.savings.value)
                    .put("loanable", FamilySync.loanable.value)
                    .put("loaned", FamilySync.loaned.value)
                    .put("opening", FamilySync.opening.value)
            )
        loadPaySettings(app)?.let { ps ->
            root.put(
                "payday", JSONObject()
                    .put("schedule", ps.schedule.name)
                    .put("day", ps.day)
                    .put("anchor", ps.anchorEpochDay)
            )
        }
        root.toString(2)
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
        // Exact-match dedupe: re-importing the same file adds nothing.
        val seen = dao.getAllOnce().map {
            "${it.amountCentavos}|${it.type}|${it.category}|${it.epochDay}|${it.note}"
        }.toMutableSet()
        val newIds = mutableListOf<Long>()
        var count = 0
        for (i in 0 until txArr.length()) {
            val o = txArr.getJSONObject(i)
            val type = o.optString("type", "EXPENSE").ifBlank { "EXPENSE" }
            val category = o.optString("category", "Other").ifBlank { "Other" }
            val epochDay = o.optLong("epochDay")
            if (epochDay <= 0) continue
            val amount = o.optLong("amountCentavos")
            val note = o.optString("note", "")
            if (!seen.add("$amount|$type|$category|$epochDay|$note")) continue
            newIds += dao.saveTransaction(
                TransactionEntity(
                    id = 0,
                    amountCentavos = amount,
                    type = type,
                    category = category,
                    epochDay = epochDay,
                    note = note,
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
        val catArr = root.optJSONArray("catBudgets") ?: JSONArray()
        val catMonths = mutableSetOf<String>()
        for (i in 0 until catArr.length()) {
            val o = catArr.getJSONObject(i)
            val cm = o.optString("month", "")
            val cc = o.optString("category", "")
            if (cm.isBlank() || cc.isBlank()) continue
            dao.saveCatBudget(
                CategoryBudgetEntity(
                    month = cm,
                    category = cc,
                    limitCentavos = o.optLong("limitCentavos"),
                    updatedAt = now,
                    owner = o.optString("owner", owner)
                )
            )
            FamilySync.clearCatTombstone(cm, cc)
            catMonths += cm
        }
        // Best-effort upload of just the imported rows (union: months with
        // both a monthly row and caps push once, not twice).
        for (t in dao.getAllOnce().filter { it.id in newIds }) FamilySync.pushTransaction(t)
        val pushMonths = dao.getAllBudgetsOnce().map { it.month }.toMutableSet()
        pushMonths += catMonths
        for (m in pushMonths) FamilySync.pushBudget(m)
        // Pots + payday ride along in v2 backups (missing keys = untouched).
        root.optJSONObject("pots")?.let { p ->
            if (p.has("savings")) FamilySync.setSavings(p.optLong("savings"))
            if (p.has("loanable")) FamilySync.setLoanable(p.optLong("loanable"))
            if (p.has("loaned")) FamilySync.setLoaned(p.optLong("loaned"))
            if (p.has("opening")) FamilySync.setOpening(p.optLong("opening"))
        }
        root.optJSONObject("payday")?.let { j ->
            val schedule = runCatching { PaySchedule.valueOf(j.optString("schedule")) }.getOrNull()
            if (schedule != null) {
                savePaySettings(
                    app,
                    PaySettings(
                        schedule,
                        j.optInt("day", 15).coerceIn(1, 28),
                        j.optLong("anchor", LocalDate.now().toEpochDay())
                    )
                )
            }
        }
        count
    }
}
