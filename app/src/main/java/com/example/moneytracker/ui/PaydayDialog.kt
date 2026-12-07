// Copyright (c) 2026 Kevin D.L. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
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
import com.example.moneytracker.money.FamilyPayday
import com.example.moneytracker.money.formatPayday
import com.example.moneytracker.money.nextPayday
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
    family: List<FamilyPayday> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (PaySettings) -> Unit,
    onClear: () -> Unit
) {
    var schedule by remember { mutableStateOf(current?.schedule ?: PaySchedule.SEMI_15_EOM) }
    var dayText by remember { mutableStateOf((current?.day ?: 15).toString()) }
    val day = dayText.toIntOrNull()?.takeIf { it in 1..28 }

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
                    val kept = current?.takeIf { it.schedule == PaySchedule.BIWEEKLY }
                    Text(
                        kept?.let {
                            "Anchor kept: ${formatPayday(LocalDate.ofEpochDay(it.anchorEpochDay))} — every 2 weeks from then."
                        } ?: "Uses today as the anchor — every 2 weeks from now.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            if (family.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "Family paydays",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val today = LocalDate.now()
                family.sortedBy { nextPayday(it.settings, today).toEpochDay() }.forEach { f ->
                    val n = nextPayday(f.settings, today)
                    val d = (n.toEpochDay() - today.toEpochDay()).toInt()
                    val sched = f.settings.schedule.label +
                        if (f.settings.schedule == PaySchedule.MONTHLY) " (day ${f.settings.day})" else ""
                    Text(
                        "\u2022 ${f.name} — $sched · ${formatPayday(n)}" + when (d) {
                            0 -> " (today!)"
                            1 -> " (tomorrow!)"
                            else -> " (${d}d)"
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = schedule != PaySchedule.MONTHLY || day != null,
                onClick = {
                    // Keep the anchor when the schedule didn't change — re-saving
                    // must not silently shift every future biweekly payday.
                    val anchor = current?.takeIf { it.schedule == schedule }?.anchorEpochDay
                        ?: LocalDate.now().toEpochDay()
                    onSave(PaySettings(schedule, day ?: 15, anchor))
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
