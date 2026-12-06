// Copyright (c) 2026 Kevin D.L. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.moneytracker.data.FamilyRepository
import com.example.moneytracker.data.TransactionEntity
import com.example.moneytracker.data.RecurringRule
import com.example.moneytracker.money.postDueRecurring
import com.example.moneytracker.sync.FamilySync
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

// Order matters: Food, Baon, Transport lead (v2.84), then the rest.
val categories: List<String> = listOf(
    "Food",
    "Baon",
    "Transport",
    "Groceries",
    "Bills",
    "Shopping",
    "Health",
    "Kids",
    "Load",
    "Entertainment",
    "Other"
)

const val TYPE_INCOME = "INCOME"
const val TYPE_EXPENSE = "EXPENSE"
const val TYPE_TRANSFER_OUT = "TRANSFER_OUT"
const val TYPE_TRANSFER_IN = "TRANSFER_IN"
const val TYPE_LOAN = "LOAN"
const val TYPE_REPAY = "REPAY"
const val TYPE_REPAY_SAV = "REPAY_SAV"

class MoneyViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = FamilyRepository(application)
    private val selectedMonth = MutableStateFlow(YearMonth.now())

    init {
        // Recurring engine: post due salary/bills now, and re-check whenever
        // the shared bills list changes (cold start often has an empty cache).
        viewModelScope.launch {
            runCatching { postDueRecurring(getApplication(), repository) }
            FamilySync.bills
                .map { list -> list.map { it.id to it.lastPaidMonth to it.autoPay } }
                .distinctUntilChanged()
                .collect { runCatching { postDueRecurring(getApplication(), repository) } }
        }
        // Personal monthly rules (v2.94): post on every app open (catch-up
        // included — a rule due on the 5th posts when opened on the 20th).
        viewModelScope.launch { runCatching { postDueRules() } }
    }

    private val _rules = MutableStateFlow<List<RecurringRule>>(emptyList())
    val rules: StateFlow<List<RecurringRule>> = _rules.asStateFlow()

    fun saveRule(rule: RecurringRule) {
        viewModelScope.launch {
            repository.saveRule(rule)
            _rules.value = repository.listRules()
        }
    }

    fun deleteRule(rule: RecurringRule) {
        viewModelScope.launch {
            repository.deleteRule(rule)
            _rules.value = repository.listRules()
        }
    }

    private suspend fun postDueRules() {
        val today = LocalDate.now()
        val ym = YearMonth.now()
        val yyyymm = ym.year * 100 + ym.monthValue
        for (r in repository.listRules()) {
            if (!r.enabled || r.lastPostedMonth >= yyyymm) continue
            // Clamp: a 31st rule posts on Feb 28th, never skipped, never crashed.
            if (today.dayOfMonth < minOf(r.dayOfMonth, ym.lengthOfMonth())) continue
            repository.save(
                TransactionEntity(
                    amountCentavos = r.amountCentavos,
                    type = r.type,
                    category = r.category,
                    epochDay = today.toEpochDay(),
                    note = ((if (r.note.isNotBlank()) r.note else r.name) + " 🔁").take(80)
                )
            )
            repository.saveRule(r.copy(lastPostedMonth = yyyymm))
        }
        _rules.value = repository.listRules()
    }

    val state: StateFlow<MoneyUiState> = combine(
        repository.transactions,
        repository.budgets,
        repository.catBudgets,
        selectedMonth,
        FamilySync.opening
    ) { args ->
        @Suppress("UNCHECKED_CAST")
        val transactions = args[0] as List<TransactionEntity>
        val budgets = args[1] as List<com.example.moneytracker.data.BudgetEntity>
        val catRows = args[2] as List<com.example.moneytracker.data.CategoryBudgetEntity>
        val month = args[3] as YearMonth
        val opening = args[4] as Long
        val monthlyTransactions = transactions
            .filter { transaction ->
                val date = LocalDate.ofEpochDay(transaction.epochDay)
                YearMonth.from(date) == month
            }
            .sortedWith(compareByDescending<TransactionEntity> { it.epochDay }.thenByDescending { it.id })

        val income = monthlyTransactions
            .filter { it.type == TYPE_INCOME }
            .sumOf { it.amountCentavos }
        val expenses = monthlyTransactions
            .filter { it.type == TYPE_EXPENSE }
            .sumOf { it.amountCentavos }
        val transferOut = monthlyTransactions
            .filter { it.type == TYPE_TRANSFER_OUT }
            .sumOf { it.amountCentavos }
        val transferIn = monthlyTransactions
            .filter { it.type == TYPE_TRANSFER_IN }
            .sumOf { it.amountCentavos }
        val loanIn = monthlyTransactions
            .filter { it.type == TYPE_LOAN }
            .sumOf { it.amountCentavos }
        val repayOut = monthlyTransactions
            .filter { it.type == TYPE_REPAY }
            .sumOf { it.amountCentavos }
        // Balance is LIFETIME (opening + everything ever): past months'
        // surplus must survive the month flip. Income/expenses stay scoped.
        val allIncome = transactions.filter { it.type == TYPE_INCOME }.sumOf { it.amountCentavos }
        val allExpenses = transactions.filter { it.type == TYPE_EXPENSE }.sumOf { it.amountCentavos }
        val allTransferOut = transactions.filter { it.type == TYPE_TRANSFER_OUT }.sumOf { it.amountCentavos }
        val allTransferIn = transactions.filter { it.type == TYPE_TRANSFER_IN }.sumOf { it.amountCentavos }
        val allLoanIn = transactions.filter { it.type == TYPE_LOAN }.sumOf { it.amountCentavos }
        val allRepayOut = transactions.filter { it.type == TYPE_REPAY }.sumOf { it.amountCentavos }
        val categoryExpenses = monthlyTransactions
            .filter { it.type == TYPE_EXPENSE }
            .groupBy { it.category }
            .mapValues { (_, items) -> items.sumOf { it.amountCentavos } }
            .entries
            .sortedByDescending { it.value }
            .associate { it.key to it.value }

        MoneyUiState(
            month = month,
            monthlyTransactions = monthlyTransactions,
            allTransactions = transactions.sortedWith(
                compareByDescending<TransactionEntity> { it.epochDay }.thenByDescending { it.id }
            ),
            income = income,
            expenses = expenses,
            balance = opening + allIncome - allExpenses - allTransferOut + allTransferIn + allLoanIn - allRepayOut,
            opening = opening,
            categoryExpenses = categoryExpenses,
            budget = budgets.firstOrNull { it.month == month.toString() }?.limitCentavos,
            catBudgets = catRows.filter { it.month == month.toString() }
                .associate { it.category to it.limitCentavos }
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MoneyUiState()
    )

    fun save(transaction: TransactionEntity) {
        viewModelScope.launch {
            repository.save(transaction)
        }
    }

    fun delete(transaction: TransactionEntity) {
        viewModelScope.launch {
            repository.delete(transaction)
        }
    }

    private fun isPotType(type: String): Boolean =
        type == TYPE_TRANSFER_OUT || type == TYPE_TRANSFER_IN ||
            type == TYPE_LOAN || type == TYPE_REPAY || type == TYPE_REPAY_SAV

    /** Applies (+1) or reverses (-1) a transfer/loan row's pot effect. */
    private suspend fun applyPotDelta(type: String, amountCentavos: Long, sign: Int) {
        val a = amountCentavos * sign
        when (type) {
            TYPE_TRANSFER_OUT -> FamilySync.adjustSavings(a)
            TYPE_TRANSFER_IN -> FamilySync.adjustSavings(-a)
            TYPE_LOAN -> {
                FamilySync.adjustLoanable(-a)
                FamilySync.adjustLoaned(a)
            }
            // Revolving credit: repaying frees the loanable line back up.
            TYPE_REPAY -> {
                FamilySync.adjustLoaned(-a)
                FamilySync.adjustLoanable(a)
            }
            TYPE_REPAY_SAV -> {
                FamilySync.adjustSavings(-a)
                FamilySync.adjustLoaned(-a)
                FamilySync.adjustLoanable(a)
            }
        }
    }

    /**
     * Saves an edited row, keeping pots in sync: reverses the old
     * transfer/loan effect (if any) and applies the new one. Unchanged
     * rows skip both. Plain income/expense rows pass straight through.
     */
    fun saveWithPots(newTx: TransactionEntity, oldTx: TransactionEntity?) {
        viewModelScope.launch {
            val oldEff = oldTx?.takeIf { isPotType(it.type) }
            val newEff = newTx.takeIf { isPotType(it.type) }
            val changed = oldEff?.type != newEff?.type ||
                oldEff?.amountCentavos != newEff?.amountCentavos
            if (oldEff != null && (newEff == null || changed)) {
                applyPotDelta(oldEff.type, oldEff.amountCentavos, -1)
            }
            if (newEff != null && (oldEff == null || changed)) {
                applyPotDelta(newEff.type, newEff.amountCentavos, 1)
            }
            repository.save(newTx)
        }
    }

    /** Deletes a row, reversing its pot effect first when transfer/loan. */
    fun deleteWithPots(transaction: TransactionEntity) {
        viewModelScope.launch {
            if (isPotType(transaction.type)) {
                applyPotDelta(transaction.type, transaction.amountCentavos, -1)
            }
            repository.delete(transaction)
        }
    }

    /**
     * Manual bill pay that can never double-log: same deterministic id as
     * auto-pay, so a second tap (or a phone that already auto-paid) just
     * converges. Returns true when this call logged a fresh row.
     */
    suspend fun payBill(billId: String, name: String, amountCentavos: Long): Boolean {
        val month = YearMonth.now().toString()
        val fresh = repository.saveIfAbsent(
            TransactionEntity(
                id = 0,
                amountCentavos = amountCentavos,
                type = TYPE_EXPENSE,
                category = "Bills",
                epochDay = LocalDate.now().toEpochDay(),
                note = "Paid: $name",
                remoteId = "billpay_${billId}_${month}",
                owner = ""
            )
        )
        runCatching { FamilySync.markBillPaid(billId) }
        return fresh
    }

    /**
     * Kload-style prepaid top-up: every tap logs a FRESH row (load + fee as
     * one Bills expense) with a unique id — top-ups have no monthly cycle,
     * so no dedup and no Paid badge.
     */
    suspend fun topUpBill(billId: String, name: String, loadCentavos: Long, feeCentavos: Long): Boolean {
        val amt = { c: Long -> "₱%.2f".format(c / 100.0) }
        val note = "Top-up: $name ${amt(loadCentavos)}" +
            if (feeCentavos > 0) " + ${amt(feeCentavos)} fee" else ""
        repository.saveIfAbsent(
            TransactionEntity(
                id = 0,
                amountCentavos = loadCentavos + feeCentavos,
                type = TYPE_EXPENSE,
                category = "Bills",
                epochDay = LocalDate.now().toEpochDay(),
                note = note,
                remoteId = "kload_${billId}_${System.currentTimeMillis()}",
                owner = ""
            )
        )
        return true
    }

    fun setBudget(limitCentavos: Long?) {
        val month = selectedMonth.value.toString()
        viewModelScope.launch {
            repository.setBudget(month, limitCentavos)
        }
    }

    fun setCatBudget(category: String, limitCentavos: Long?) {
        val month = selectedMonth.value.toString()
        viewModelScope.launch {
            repository.setCatBudget(month, category, limitCentavos)
        }
    }

    /** Batch dialog save: diffs locally, uploads the month once. */
    fun setBudgets(limitCentavos: Long?, cats: Map<String, Long?>) {
        val month = selectedMonth.value.toString()
        viewModelScope.launch {
            repository.setBudgets(month, limitCentavos, cats)
        }
    }

    fun shiftMonth(deltaMonths: Long) {
        selectedMonth.value = selectedMonth.value.plusMonths(deltaMonths)
    }

    suspend fun exportJson(): String = repository.exportAll()

    suspend fun importJson(json: String): Int = repository.importAll(json)
}
