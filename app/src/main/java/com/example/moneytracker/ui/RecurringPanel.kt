// Copyright (c) 2026 Kevin D.L. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.ui

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.moneytracker.data.RecurringRule

/**
 * Personal monthly auto-post rules (v2.94): sahod, subscriptions, allowances.
 * Rules live on this phone only; posted instances sync as normal transactions.
 */
@Composable
fun RecurringPanel(
    rules: List<RecurringRule>,
    onSaveRule: (RecurringRule) -> Unit,
    onDeleteRule: (RecurringRule) -> Unit
) {
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<RecurringRule?>(null) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("🔁 Monthly auto-post", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Posts on its day · rules stay on this phone",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(onClick = { adding = true }) { Text("+ Add") }
        }
        Spacer(Modifier.height(12.dp))
        if (rules.isEmpty()) {
            Text(
                "No rules yet — add sahod, Netflix, rent and never log them by hand again.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(rules, key = { it.id }) { rule ->
                    Card(onClick = { editing = rule }, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rule.name, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    (if (rule.type == TYPE_INCOME) "+" else "−") + money(rule.amountCentavos) +
                                        " · ${rule.category} · every ${rule.dayOfMonth}${ordinal(rule.dayOfMonth)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = rule.enabled,
                                onCheckedChange = { onSaveRule(rule.copy(enabled = it)) }
                            )
                            IconButton(onClick = { onDeleteRule(rule) }) { Text("🗑") }
                        }
                    }
                }
            }
        }
    }

    if (adding) {
        RuleDialog(
            existing = null,
            onDismiss = { adding = false },
            onSave = { onSaveRule(it); adding = false }
        )
    }
    val edit = editing
    if (edit != null) {
        RuleDialog(
            existing = edit,
            onDismiss = { editing = null },
            onSave = { onSaveRule(it); editing = null }
        )
    }
}

private fun ordinal(day: Int): String = when {
    day in 11..13 -> "th"
    day % 10 == 1 -> "st"
    day % 10 == 2 -> "nd"
    day % 10 == 3 -> "rd"
    else -> "th"
}

@Composable
private fun RuleDialog(
    existing: RecurringRule?,
    onDismiss: () -> Unit,
    onSave: (RecurringRule) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var amountText by remember {
        mutableStateOf(existing?.let { centavosToInput(it.amountCentavos) } ?: "")
    }
    var isIncome by remember { mutableStateOf(existing?.type == TYPE_INCOME) }
    var category by remember { mutableStateOf(existing?.category ?: categories.first()) }
    var dayText by remember { mutableStateOf(existing?.dayOfMonth?.toString() ?: "") }
    var note by remember { mutableStateOf(existing?.note ?: "") }

    val amount = parseAmount(amountText)
    val dayNum = dayText.toIntOrNull()
    val dayError = dayText.isNotBlank() && (dayNum == null || dayNum !in 1..31)
    val valid = name.isNotBlank() && amount != null && !dayError && dayNum != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add monthly rule" else "Edit rule") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name (Sahod, Netflix…)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Amount") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !isIncome,
                        onClick = { isIncome = false },
                        label = { Text("Expense") }
                    )
                    FilterChip(
                        selected = isIncome,
                        onClick = { isIncome = true },
                        label = { Text("Income") }
                    )
                }
                Text("Category", style = MaterialTheme.typography.bodySmall)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    categories.forEach { c ->
                        FilterChip(
                            selected = category == c,
                            onClick = { category = c },
                            label = { Text(c) }
                        )
                    }
                }
                OutlinedTextField(
                    value = dayText,
                    onValueChange = { dayText = it.filter { ch -> ch.isDigit() }.take(2) },
                    label = { Text("Day of month (1-31)") },
                    singleLine = true,
                    isError = dayError,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Note (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = valid,
                onClick = {
                    val day = dayNum ?: return@Button
                    val amt = amount ?: return@Button
                    onSave(
                        RecurringRule(
                            id = existing?.id ?: 0,
                            name = name.trim(),
                            amountCentavos = amt,
                            type = if (isIncome) TYPE_INCOME else TYPE_EXPENSE,
                            category = category,
                            note = note.trim().take(80),
                            dayOfMonth = day,
                            lastPostedMonth = existing?.lastPostedMonth ?: 0,
                            enabled = existing?.enabled ?: true
                        )
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
