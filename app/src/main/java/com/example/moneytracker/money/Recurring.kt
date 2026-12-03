package com.example.moneytracker.money

import android.content.Context
import com.example.moneytracker.data.FamilyRepository
import com.example.moneytracker.data.TransactionEntity
import com.example.moneytracker.sync.FamilySync
import com.example.moneytracker.ui.TYPE_EXPENSE
import java.time.LocalDate
import java.time.YearMonth

/**
 * Recurring engine: auto-pays bills with the Auto toggle on their due day.
 * Idempotent: deterministic remoteIds mean two phones (or repeat runs) converge
 * on the same cloud docs instead of duplicating. Safe to call on every launch.
 * (Salary auto-post was removed in v2.20 — payday income is logged manually.)
 */
suspend fun postDueRecurring(context: Context, repo: FamilyRepository) {
    postBills(repo)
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
