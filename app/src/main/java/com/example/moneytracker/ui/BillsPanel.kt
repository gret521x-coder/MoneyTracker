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
fun BillsPanel(onPay: suspend (Bill) -> Boolean) {
    val context = LocalContext.current
    val bills by FamilySync.bills.collectAsState()
    val scope = rememberCoroutineScope()
    var payingId by remember { mutableStateOf<String?>(null) }
    var showForm by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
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
                "Monthly bills, shared with the family. Paying adds the expense automatically — or toggle Auto and it logs itself on the due day.",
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
                            "🧾 ${bill.name.ifBlank { "Bill" }}",
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            money(bill.amountCentavos) + " · " + dueLabel(bill, paid),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (!paid && isDueSoon(bill)) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    if (paid) {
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
                    FilterChip(
                        selected = bill.autoPay,
                        onClick = {
                            scope.launch { FamilySync.setBillAutoPay(bill.id, !bill.autoPay) }
                        },
                        label = { Text("Auto") }
                    )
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
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Bill name (Meralco, PLDT…)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = amountText,
                            onValueChange = { amountText = it },
                            label = { Text("Amount in pesos") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                        )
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
                                enabled = !saving && !dueDayError,
                                onClick = {
                                    scope.launch {
                                        saving = true
                                        message = null
                                        runCatching {
                                            if (name.isBlank()) throw IllegalStateException("Name the bill first")
                                            val amt = parseAmount(amountText)
                                                ?: throw IllegalStateException("Enter a valid amount")
                                            val day = dueDayText.toIntOrNull()
                                                ?: throw IllegalStateException("Enter a due day 1-31")
                                            if (day !in 1..31) throw IllegalStateException("Due day must be 1-31")
                                            val ok = FamilySync.addBill(name.trim(), amt, day)
                                            if (!ok) throw IllegalStateException("Save failed — check connection & rules")
                                            name = ""
                                            amountText = ""
                                            dueDayText = ""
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
