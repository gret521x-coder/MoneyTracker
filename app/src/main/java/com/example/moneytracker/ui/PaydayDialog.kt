package com.example.moneytracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.moneytracker.money.PaySchedule
import com.example.moneytracker.money.PaySettings
import java.time.LocalDate

private fun chipLabel(s: PaySchedule): String = when (s) {
    PaySchedule.SEMI_15_EOM -> "15th & month-end (typical BPO)"
    PaySchedule.SEMI_15_30 -> "15th & 30th"
    PaySchedule.MONTHLY -> "Monthly (pick day)"
    PaySchedule.BIWEEKLY -> "Every 2 weeks"
}

/** Salary schedule picker. Stored per phone so each earner sets their own. */
@Composable
fun PaydayDialog(
    current: PaySettings?,
    onDismiss: () -> Unit,
    onSave: (PaySettings) -> Unit,
    onClear: () -> Unit
) {
    var schedule by remember { mutableStateOf(current?.schedule ?: PaySchedule.SEMI_15_EOM) }
    var dayText by remember { mutableStateOf((current?.day ?: 15).toString()) }
    val day = dayText.toIntOrNull()?.takeIf { it in 1..28 }
    var salaryText by remember {
        mutableStateOf(
            current?.salaryCentavos?.takeIf { it > 0 }?.let { c ->
                if (c % 100 == 0L) (c / 100).toString()
                else "${c / 100}.${(c % 100).toString().padStart(2, '0')}"
            } ?: ""
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Salary payday") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "When do you get paid? Insights will count down to it.",
                    style = MaterialTheme.typography.bodySmall
                )
                PaySchedule.entries.forEach { s ->
                    FilterChip(
                        selected = schedule == s,
                        onClick = { schedule = s },
                        label = { Text(chipLabel(s)) }
                    )
                }
                if (schedule == PaySchedule.MONTHLY) {
                    OutlinedTextField(
                        value = dayText,
                        onValueChange = { dayText = it.filter { c -> c.isDigit() }.take(2) },
                        label = { Text("Payday (1–28)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        isError = day == null
                    )
                }
                if (schedule == PaySchedule.BIWEEKLY) {
                    Text(
                        "Uses today as the anchor — every 2 weeks from now.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                OutlinedTextField(
                    value = salaryText,
                    onValueChange = { salaryText = it },
                    label = { Text("Salary per payday — auto-added (blank = off)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                enabled = schedule != PaySchedule.MONTHLY || day != null,
                onClick = {
                    onSave(
                        PaySettings(
                            schedule,
                            day ?: 15,
                            LocalDate.now().toEpochDay(),
                            parseAmount(salaryText) ?: 0L
                        )
                    )
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            Row {
                if (current != null) {
                    TextButton(onClick = onClear) {
                        Text("Clear")
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}
