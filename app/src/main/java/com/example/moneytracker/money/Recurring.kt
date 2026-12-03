package com.example.moneytracker.money

import android.content.Context
import com.example.moneytracker.data.FamilyRepository
import com.example.moneytracker.data.TransactionEntity
import com.example.moneytracker.sync.FamilySync
import com.example.moneytracker.ui.TYPE_EXPENSE
import com.example.moneytracker.ui.TYPE_INCOME
import java.time.LocalDate
import java.time.YearMonth

/**
 * Recurring engine: auto-posts salary each payday + auto-pays bills on due day.
 * Idempotent: deterministic remoteIds mean two phones (or repeat runs) converge
 * on the same cloud docs instead of duplicating. Safe to call on every launch.
 */
suspend fun postDueRecurring(context: Context, repo: FamilyRepository) {
    postSalary(context, repo)
    postBills(repo)
}

private suspend fun postSalary(context: Context, repo: FamilyRepository) {
    val s = loadPaySettings(context) ?: return
    if (s.salaryCentavos <= 0) return
    val today = LocalDate.now()
    val savedCursor = loadSalaryCursor(context)
    var cursor = if (savedCursor < 0) today.minusDays(1).toEpochDay() else savedCursor
    val stop = lastPayday(s, today)
    var guard = 0
    var d = nextPayday(s, LocalDate.ofEpochDay(cursor).plusDays(1))
    while (!d.isAfter(stop) && guard++ < 12) {
        repo.saveIfAbsent(
            TransactionEntity(
                amountCentavos = s.salaryCentavos,
                type = TYPE_INCOME,
                category = "Salary",
                epochDay = d.toEpochDay(),
                note = "Auto salary · ${formatPayday(d)}",
                remoteId = "salary_${d.toEpochDay()}",
                owner = ""
            )
        )
        cursor = d.toEpochDay()
        saveSalaryCursor(context, cursor)
        d = nextPayday(s, d.plusDays(1))
    }
}

private suspend fun postBills(repo: FamilyRepository) {
    val today = LocalDate.now()
    val current = YearMonth.from(today)
    for (bill in FamilySync.bills.value) {
        if (!bill.autoPay || bill.amountCentavos <= 0) continue
        val months = mutableListOf<YearMonth>()
        val last = runCatching { YearMonth.parse(bill.lastPaidMonth) }.getOrNull()
        if (last == null) {
            months += current
        } else {
            var m = last.plusMonths(1)
            while (!m.isAfter(current) && months.size < 3) {
                months += m
                m = m.plusMonths(1)
            }
        }
        for (m in months) {
            val due = m.atDay(minOf(bill.dueDay, m.lengthOfMonth()))
            if (due.isAfter(today)) continue
            repo.saveIfAbsent(
                TransactionEntity(
                    amountCentavos = bill.amountCentavos,
                    type = TYPE_EXPENSE,
                    category = "Bills",
                    epochDay = due.toEpochDay(),
                    note = "Paid: ${bill.name} (auto)",
                    remoteId = "billpay_${bill.id}_${m}",
                    owner = ""
                )
            )
        }
        val currentDue = current.atDay(minOf(bill.dueDay, current.lengthOfMonth()))
        if (!currentDue.isAfter(today) && bill.lastPaidMonth != current.toString()) {
            FamilySync.markBillPaid(bill.id)
        }
    }
}
