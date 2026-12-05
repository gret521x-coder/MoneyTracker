// Copyright (c) 2026 gret521x-coder. All rights reserved.
// Proprietary — see LICENSE at the repository root.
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
        val last = runCatching { YearMonth.parse(bill.lastPaidMonth) }.getOrNull()
        // Catch up oldest-first (up to a year back). Already-posted months
        // count as covered, and lastPaidMonth advances only through months
        // actually covered — no month is ever silently skipped.
        var m = (last ?: current.minusMonths(1)).plusMonths(1)
        var covered: YearMonth? = last
        var guard = 0
        while (!m.isAfter(current) && guard < 12) {
            guard++
            val due = m.atDay(minOf(bill.dueDay, m.lengthOfMonth()))
            if (due.isAfter(today)) break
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
            covered = m
            m = m.plusMonths(1)
        }
        if (covered != null && covered != last) {
            FamilySync.markBillPaidThrough(bill.id, covered.toString())
        }
    }
}
