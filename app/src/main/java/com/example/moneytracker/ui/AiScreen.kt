package com.example.moneytracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.moneytracker.ai.AiAnswer
import com.example.moneytracker.ai.ChatMessage
import com.example.moneytracker.ai.askGemini
import com.example.moneytracker.ai.buildDigest
import com.example.moneytracker.ai.clearApiKey
import com.example.moneytracker.ai.computeInsights
import com.example.moneytracker.ai.getApiKey
import com.example.moneytracker.ai.getModel
import com.example.moneytracker.ai.saveApiKey
import com.example.moneytracker.ai.saveModel
import com.example.moneytracker.money.currentPaydayStatus
import kotlinx.coroutines.launch

private val suggestions = listOf(
    "Am I on track this month?",
    "How's my food spending?",
    "Give me 3 saving tips",
    "Where's my money leaking?"
)

/**
 * AI Budget Buddy: offline smart insights on top (always work),
 * Gemini chat below (needs your own free API key, stored on this phone only).
 */
@Composable
fun AiScreen(state: MoneyUiState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var keySaved by remember { mutableStateOf(getApiKey(context).isNotBlank()) }
    var keyTail by remember { mutableStateOf(getApiKey(context).takeLast(4)) }
    var showKeyDialog by remember { mutableStateOf(false) }
    var showHelp by remember { mutableStateOf(false) }
    val payday = remember { currentPaydayStatus(context) }
    val insights = remember(state) { computeInsights(state, payday) }
    val messages = remember { mutableStateListOf<ChatMessage>() }
    var input by remember { mutableStateOf("") }
    var thinking by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    fun send(question: String) {
        val q = question.trim()
        if (q.isEmpty() || thinking) return
        if (!keySaved) {
            showKeyDialog = true
            return
        }
        messages += ChatMessage(true, q)
        input = ""
        thinking = true
        scope.launch {
            val history = messages.dropLast(1).toList()
            when (val ans = askGemini(context, buildDigest(state, payday), history, q)) {
                is AiAnswer.Ok -> messages += ChatMessage(false, ans.text)
                is AiAnswer.Err -> messages += ChatMessage(false, "⚠️ " + ans.text)
            }
            thinking = false
        }
    }

    // Item count is deterministic: key card + 2 headers + insights + messages + typing row.
    val totalItems = 3 + insights.size + messages.size + if (thinking) 1 else 0
    LaunchedEffect(messages.size, thinking) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(totalItems - 1)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                if (keySaved) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "🔑 Key saved (••••$keyTail)",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { showKeyDialog = true }) { Text("Change") }
                            TextButton(
                                onClick = {
                                    clearApiKey(context)
                                    keySaved = false
                                    keyTail = ""
                                }
                            ) { Text("Remove") }
                        }
                    }
                } else {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                "🔑 Add your free Gemini API key",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Unlocks the chat below. The key stays on this phone only — never synced, never shared.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { showKeyDialog = true }) { Text("Add key") }
                                TextButton(onClick = { showHelp = !showHelp }) {
                                    Text(if (showHelp) "Hide steps" else "How do I get one?")
                                }
                            }
                            if (showHelp) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "1. Open aistudio.google.com and sign in\n" +
                                        "2. Click “Get API key” → “Create API key”\n" +
                                        "3. Copy the key and paste it here\n" +
                                        "Free tier, no credit card. Takes 2 minutes.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }
            item {
                Text(
                    "💡 Smart Insights",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
            items(insights) { insight ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(insight.emoji, style = MaterialTheme.typography.headlineSmall)
                        Column {
                            Text(insight.title, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                insight.body,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            item {
                Column {
                    Text(
                        "💬 Ask Budget Buddy",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Each question sends a short spending summary to Google Gemini.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(messages) { m ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (m.fromUser) Arrangement.End else Arrangement.Start
                ) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (m.fromUser) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            }
                        )
                    ) {
                        Text(
                            m.text,
                            modifier = Modifier.padding(12.dp),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
            if (thinking) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Start
                    ) {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Text("Thinking…", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
        if (messages.isEmpty() && !thinking) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                items(suggestions) { s ->
                    FilterChip(
                        selected = false,
                        onClick = { send(s) },
                        label = { Text(s) }
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(if (keySaved) "Ask about your spending…" else "Add API key above to chat")
                },
                singleLine = true,
                enabled = !thinking,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send(input) })
            )
            IconButton(
                onClick = { send(input) },
                enabled = input.isNotBlank() && !thinking
            ) {
                Icon(Icons.Filled.Send, contentDescription = "Send")
            }
        }
    }

    if (showKeyDialog) {
        KeyDialog(
            onDismiss = { showKeyDialog = false },
            onSave = { key, model ->
                saveApiKey(context, key)
                saveModel(context, model)
                keySaved = true
                keyTail = key.trim().takeLast(4)
                showKeyDialog = false
            }
        )
    }
}

@Composable
private fun KeyDialog(onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    val context = LocalContext.current
    var keyText by remember { mutableStateOf(getApiKey(context)) }
    var modelText by remember { mutableStateOf(getModel(context)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Gemini API key") },
        text = {
            Column {
                Text(
                    "Free at aistudio.google.com → Get API key. Stored on this phone only.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = keyText,
                    onValueChange = { keyText = it },
                    label = { Text("API key") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = modelText,
                    onValueChange = { modelText = it },
                    label = { Text("Model (advanced)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                enabled = keyText.isNotBlank(),
                onClick = { onSave(keyText, modelText) }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
