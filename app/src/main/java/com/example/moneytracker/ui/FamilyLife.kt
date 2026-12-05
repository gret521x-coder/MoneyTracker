// Copyright (c) 2026 gret521x-coder. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.ui

import android.app.DatePickerDialog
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.moneytracker.sync.FamilySync
import com.example.moneytracker.sync.Poll
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun EventsPanel() {
    val context = LocalContext.current
    val events by FamilySync.events.collectAsState()
    val scope = rememberCoroutineScope()
    var showForm by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var epochDay by remember { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    val today = LocalDate.now().toEpochDay()
    val upcoming = remember(events) { events.filter { it.epochDay >= today - 1 } }

    fun pickDate() {
        val current = LocalDate.ofEpochDay(epochDay)
        DatePickerDialog(
            context,
            { _, y, m, d -> epochDay = LocalDate.of(y, m + 1, d).toEpochDay() },
            current.year, current.monthValue - 1, current.dayOfMonth
        ).show()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Text(
                "Birthdays, school events, paydays — the family gets reminded.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (upcoming.isEmpty()) {
            item {
                Text(
                    "No upcoming events.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(upcoming, key = { it.id }) { event ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "📅 ${event.title.ifBlank { "Event" }}",
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                eventLabel(event.epochDay) +
                                    (event.note.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = {
                                scope.launch { FamilySync.deleteEvent(event.id) }
                            }
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete event")
                        }
                    }
                }
            }
        }
        if (showForm) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        OutlinedTextField(
                            value = title,
                            onValueChange = { title = it },
                            label = { Text("Event (Mama's birthday…)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { pickDate() },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Date: ${eventLabel(epochDay)}")
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = note,
                            onValueChange = { note = it },
                            label = { Text("Note (optional)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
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
                                enabled = !saving,
                                onClick = {
                                    scope.launch {
                                        saving = true
                                        message = null
                                        runCatching {
                                            if (title.isBlank()) throw IllegalStateException("Name the event first")
                                            val ok = FamilySync.addEvent(title.trim(), epochDay, note.trim())
                                            if (!ok) throw IllegalStateException("Save failed — check connection & rules")
                                            title = ""
                                            note = ""
                                            showForm = false
                                        }.onFailure { message = it.message }
                                        saving = false
                                    }
                                }
                            ) {
                                Text(if (saving) "Saving…" else "Save event")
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
                    Text("＋ Add event")
                }
            }
        }
    }
}

private fun eventLabel(epochDay: Long): String {
    val today = LocalDate.now().toEpochDay()
    return when ((epochDay - today).toInt()) {
        0 -> "Today"
        1 -> "Tomorrow"
        else -> DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
            .format(LocalDate.ofEpochDay(epochDay))
    }
}

@Composable
fun PollsPanel(myUid: String?) {
    val polls by FamilySync.polls.collectAsState()
    val scope = rememberCoroutineScope()
    var showForm by remember { mutableStateOf(false) }
    var question by remember { mutableStateOf("") }
    var opt0 by remember { mutableStateOf("") }
    var opt1 by remember { mutableStateOf("") }
    var opt2 by remember { mutableStateOf("") }
    var opt3 by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Text(
                "Settle it with a vote. Jollibee always wins. 🍗",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (polls.isEmpty()) {
            item {
                Text(
                    "No polls yet — start one!",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(polls, key = { it.id }) { poll ->
                PollCard(
                    poll = poll,
                    myVote = myUid?.let { poll.votes[it] },
                    onVote = { idx ->
                        scope.launch { FamilySync.votePoll(poll.id, idx) }
                    },
                    onClose = {
                        scope.launch { FamilySync.closePoll(poll.id) }
                    }
                )
            }
        }
        if (showForm) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        OutlinedTextField(
                            value = question,
                            onValueChange = { question = it },
                            label = { Text("Question (Saan tayo kain?)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Spacer(Modifier.height(8.dp))
                        listOf(
                            Triple(opt0, { v: String -> opt0 = v }, "Option 1"),
                            Triple(opt1, { v: String -> opt1 = v }, "Option 2"),
                            Triple(opt2, { v: String -> opt2 = v }, "Option 3 (optional)"),
                            Triple(opt3, { v: String -> opt3 = v }, "Option 4 (optional)")
                        ).forEach { (value, set, label) ->
                            OutlinedTextField(
                                value = value,
                                onValueChange = set,
                                label = { Text(label) },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        TextButton(
                            onClick = {
                                question = "Saan tayo kain?"
                                opt0 = "Jollibee"
                                opt1 = "McDo"
                                opt2 = "Chowking"
                                opt3 = "KFC"
                            }
                        ) {
                            Text("🍗 Fill food presets")
                        }
                        if (message != null) {
                            Text(
                                message!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(4.dp))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                enabled = !saving,
                                onClick = {
                                    scope.launch {
                                        saving = true
                                        message = null
                                        runCatching {
                                            val opts = listOf(opt0, opt1, opt2, opt3)
                                                .map { it.trim() }.filter { it.isNotBlank() }
                                            if (question.isBlank()) throw IllegalStateException("Ask something first")
                                            if (opts.size < 2) throw IllegalStateException("Need at least 2 options")
                                            val ok = FamilySync.createPoll(question.trim(), opts)
                                            if (!ok) throw IllegalStateException("Save failed — check connection & rules")
                                            question = ""
                                            opt0 = ""; opt1 = ""; opt2 = ""; opt3 = ""
                                            showForm = false
                                        }.onFailure { message = it.message }
                                        saving = false
                                    }
                                }
                            ) {
                                Text(if (saving) "Saving…" else "Start poll")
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
                    Text("＋ New poll")
                }
            }
        }
    }
}

@Composable
private fun PollCard(
    poll: Poll,
    myVote: Int?,
    onVote: (Int) -> Unit,
    onClose: () -> Unit
) {
    val counts = IntArray(poll.options.size) { 0 }
    poll.votes.values.forEach { if (it in counts.indices) counts[it]++ }
    val realTotal = counts.sum()
    val total = realTotal.coerceAtLeast(1)
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "📊 ${poll.question.ifBlank { "Poll" }}",
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (!poll.open) {
                    Text(
                        "Closed",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (poll.by.isNotBlank()) {
                Text(
                    "by ${poll.by}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(8.dp))
            poll.options.forEachIndexed { idx, option ->
                val mine = myVote == idx
                OutlinedButton(
                    enabled = poll.open,
                    onClick = { onVote(idx) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        (if (mine) "✓ " else "") + option,
                        modifier = Modifier.weight(1f),
                        fontWeight = if (mine) FontWeight.Bold else FontWeight.Normal
                    )
                    Text("${counts.getOrElse(idx) { 0 }}")
                }
                LinearProgressIndicator(
                    progress = { counts.getOrElse(idx) { 0 }.toFloat() / total.toFloat() },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "$realTotal vote${if (realTotal == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (poll.open) {
                    TextButton(onClick = onClose) {
                        Text("Close poll")
                    }
                }
            }
        }
    }
}
