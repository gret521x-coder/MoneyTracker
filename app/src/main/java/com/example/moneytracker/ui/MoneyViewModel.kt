package com.example.moneytracker.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.moneytracker.data.FamilyRepository
import com.example.moneytracker.data.TransactionEntity
import com.example.moneytracker.money.postDueRecurring
import com.example.moneytracker.sync.FamilySync
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

val categories: List<String> = listOf(
    "Food",
    "Transport",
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
    }

    val state: StateFlow<MoneyUiState> = combine(
        repository.transactions,
        repository.budgets,
        selectedMonth,
        FamilySync.opening
    ) { transactions, budgets, month, opening ->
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
            balance = opening + income - expenses - transferOut + transferIn + loanIn - repayOut,
            opening = opening,
            categoryExpenses = categoryExpenses,
            budget = budgets.firstOrNull { it.month == month.toString() }?.limitCentavos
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

    fun setBudget(limitCentavos: Long?) {
        val month = selectedMonth.value.toString()
        viewModelScope.launch {
            repository.setBudget(month, limitCentavos)
        }
    }

    fun shiftMonth(deltaMonths: Long) {
        selectedMonth.value = selectedMonth.value.plusMonths(deltaMonths)
    }

    suspend fun exportJson(): String = repository.exportAll()

    suspend fun importJson(json: String): Int = repository.importAll(json)
}
