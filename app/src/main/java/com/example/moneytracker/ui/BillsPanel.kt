// Copyright (c) 2026 gret521x-coder. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import android.widget.Toast
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.moneytracker.sync.Bill
import com.example.moneytracker.sync.FamilySync
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BillsPanel(
    onPay: suspend (Bill) -> Boolean,
    onTopUp: suspend (Bill, Long, Long) -> Boolean
) {
    val context = LocalContext.current
    val bills by FamilySync.bills.collectAsState()
    val scope = rememberCoroutineScope()
    var payingId by remember { mutableStateOf<String?>(null) }
    var showForm by remember { mutableStateOf(false) }
    var topUpBill by remember { mutableStateOf<Bill?>(null) }
    var name by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var isPrepaid by remember { mutableStateOf(false) }
    var dueDayText by remember { mutableStateOf("") }
    // Inline 1-31 guard: typos like 99 flag instantly, never silently coerce.
    val dueDayNum = dueDayText.toIntOrNull()
    val dueDayError = dueDayText.isNotBlank() && (dueDayNum == null || dueDayNum !in 1..31)
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    val monthKey = YearMonth.now().toString()
    val sorted = remember(bills) {
        bills.sortedWith(compareBy({ it.lastPaidMonth == monthKey }, { it.dueDay }))
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Text(
                "Monthly bills & Kload top-ups, shared with the family. Paying adds the expense automatically — or toggle Auto and it logs itself on the due day.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        items(sorted, key = { it.id }) { bill ->
            val paid = bill.lastPaidMonth == monthKey
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            (if (bill.prepaid) "⚡ " else "🧾 ") + bill.name.ifBlank { "Bill" },
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            if (bill.prepaid) {
                                money(bill.amountCentavos) + " usual · top up anytime"
                            } else {
                                money(bill.amountCentavos) + " · " + dueLabel(bill, paid)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (!bill.prepaid && !paid && isDueSoon(bill)) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    if (bill.prepaid) {
                        Button(onClick = { topUpBill = bill }) { Text("⚡ Top up") }
                    } else if (paid) {
                        Text(
                            "✓ Paid",
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Button(
                            enabled = payingId != bill.id,
                            onClick = {
                                scope.launch {
                                    payingId = bill.id
                                    val fresh = runCatching { onPay(bill) }.getOrDefault(false)
                                    payingId = null
                                    if (!fresh) {
                                        Toast.makeText(context, "Already logged ✓", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        ) { Text(if (payingId == bill.id) "Paying…" else "Pay") }
                    }
                    if (!bill.prepaid) {
                        FilterChip(
                            selected = bill.autoPay,
                            onClick = {
                                scope.launch { FamilySync.setBillAutoPay(bill.id, !bill.autoPay) }
                            },
                            label = { Text("Auto") }
                        )
                    }
                    IconButton(
                        onClick = {
                            scope.launch { FamilySync.deleteBill(bill.id) }
                        }
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete bill")
                    }
                }
            }
        }
        if (showForm) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !isPrepaid,
                                onClick = { isPrepaid = false },
                                label = { Text("🧾 Monthly bill") }
                            )
                            FilterChip(
                                selected = isPrepaid,
                                onClick = { isPrepaid = true },
                                label = { Text("⚡ Kload prepaid") }
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text(if (isPrepaid) "Name (Meralco Kload…)" else "Bill name (Meralco, PLDT…)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = amountText,
                            onValueChange = { amountText = it },
                            label = { Text(if (isPrepaid) "Usual top-up in pesos" else "Amount in pesos") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                        )
                        if (!isPrepaid) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = dueDayText,
                                onValueChange = { dueDayText = it.filter { c -> c.isDigit() }.take(2) },
                                label = { Text("Due day of month (1-31)") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                isError = dueDayError,
                                supportingText = {
                                    if (dueDayError) Text("Due day must be 1-31")
                                }
                            )
                        }
                        if (message != null) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                message!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                enabled = !saving && (isPrepaid || !dueDayError),
                                onClick = {
                                    scope.launch {
                                        saving = true
                                        message = null
                                        runCatching {
                                            if (name.isBlank()) throw IllegalStateException("Name the bill first")
                                            val amt = parseAmount(amountText)
                                                ?: throw IllegalStateException("Enter a valid amount")
                                            val day = if (isPrepaid) {
                                                1
                                            } else {
                                                val d = dueDayText.toIntOrNull()
                                                    ?: throw IllegalStateException("Enter a due day 1-31")
                                                if (d !in 1..31) throw IllegalStateException("Due day must be 1-31")
                                                d
                                            }
                                            val ok = FamilySync.addBill(name.trim(), amt, day, isPrepaid)
                                            if (!ok) throw IllegalStateException("Save failed — check connection & rules")
                                            name = ""
                                            amountText = ""
                                            dueDayText = ""
                                            isPrepaid = false
                                            showForm = false
                                        }.onFailure { message = it.message }
                                        saving = false
                                    }
                                }
                            ) {
                                Text(if (saving) "Saving…" else "Save bill")
                            }
                            TextButton(onClick = { showForm = false }) {
                                Text("Cancel")
                            }
                        }
                    }
                }
            }
        } else {
            item {
                Button(onClick = { showForm = true }) {
                    Text("＋ Add bill")
                }
            }
        }
    }

    if (topUpBill != null) {
        TopUpDialog(
            bill = topUpBill!!,
            onDismiss = { topUpBill = null },
            onConfirm = { load, fee ->
                scope.launch {
                    val bill = topUpBill!!
                    topUpBill = null
                    runCatching { onTopUp(bill, load, fee) }
                    Toast.makeText(context, "Top-up logged ⚡", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }
}

/** Kload top-up: load amount + fee, logged as one Bills expense. */
@Composable
private fun TopUpDialog(
    bill: Bill,
    onDismiss: () -> Unit,
    onConfirm: (loadCentavos: Long, feeCentavos: Long) -> Unit
) {
    var loadText by remember(bill.id) { mutableStateOf(centavosToInput(bill.amountCentavos)) }
    var feeText by remember(bill.id) { mutableStateOf("") }
    val load = parseAmount(loadText)
    val fee = parseAmountOrZero(feeText)
    val total = if (load != null && fee != null) load + fee else null
    // Official Meralco e-wallet schedule (GCash/Maya/GoTyme/…): pesos.
    val ewalletFees = mapOf(100L to 8L, 200L to 16L, 300L to 24L, 500L to 30L, 1000L to 40L)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("⚡ Top up ${bill.name.ifBlank { "Kload" }}") },
        text = {
            Column {
                Text(
                    "Denomination — fee auto-fills (GCash/Maya)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                listOf(100L, 200L, 300L, 500L, 1000L).chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { denom ->
                            FilterChip(
                                selected = load != null && load == denom * 100L,
                                onClick = {
                                    loadText = denom.toString()
                                    feeText = (ewalletFees[denom] ?: 0L).toString()
                                },
                                label = { Text("₱$denom") }
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = loadText,
                    onValueChange = { loadText = it },
                    label = { Text("Load amount in pesos") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = loadText.isNotBlank() && load == null
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = feeText,
                    onValueChange = { feeText = it },
                    label = { Text("Fee (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = feeText.isNotBlank() && fee == null
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    if (total != null) "Total logged: ${money(total)}" else "Enter a valid amount",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Fee editable — change it if yours differs.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(enabled = total != null, onClick = { onConfirm(load!!, fee!!) }) {
                Text("Log top-up")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun dueLabel(bill: Bill, paid: Boolean): String {
    if (paid) return "paid this month"
    val today = LocalDate.now()
    val dom = today.withDayOfMonth(minOf(bill.dueDay, today.lengthOfMonth()))
    val daysUntil = ChronoUnit.DAYS.between(today, dom).toInt()
    return when {
        daysUntil < 0 -> "overdue by ${-daysUntil}d"
        daysUntil == 0 -> "due today"
        else -> "due in ${daysUntil}d (every ${bill.dueDay}${daySuffix(bill.dueDay)})"
    }
}

private fun isDueSoon(bill: Bill): Boolean {
    val today = LocalDate.now()
    val dom = today.withDayOfMonth(minOf(bill.dueDay, today.lengthOfMonth()))
    return ChronoUnit.DAYS.between(today, dom) <= 3
}

private fun daySuffix(day: Int): String = when {
    day in 11..13 -> "th"
    day % 10 == 1 -> "st"
    day % 10 == 2 -> "nd"
    day % 10 == 3 -> "rd"
    else -> "th"
}
