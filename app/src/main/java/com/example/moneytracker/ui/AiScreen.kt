// Copyright (c) 2026 Kevin D.L. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.ui
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.example.moneytracker.ai.parseTransactions
import com.example.moneytracker.ai.isAutoSave
import com.example.moneytracker.ai.setAutoSave
import com.example.moneytracker.ai.TxDraft
import com.example.moneytracker.data.TransactionEntity
import java.io.ByteArrayOutputStream
import java.time.LocalDate

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.moneytracker.ai.AiAnswer
import com.example.moneytracker.ai.ChatMessage
import com.example.moneytracker.ai.askGemini
import com.example.moneytracker.ai.KNOWN_MODELS
import com.example.moneytracker.ai.buildDigest
import com.example.moneytracker.ai.computeInsights
import com.example.moneytracker.ai.getApiKey
import com.example.moneytracker.ai.getModel
import com.example.moneytracker.ai.saveApiKey
import com.example.moneytracker.ai.saveModel
import com.example.moneytracker.money.currentPaydayStatus
import com.example.moneytracker.sync.FamilySync
import kotlinx.coroutines.launch

private val boldRe = Regex("\\*\\*(.+?)\\*\\*")
private val spacedStarRe = Regex("(\\s)\\*(\\s)")
private val numberedRe = Regex("\\d+\\.\\s+.*")

/** Tiny markdown tamer: **bold** → bold, bullets/headers → plain, stray * dropped. */
private fun chatFormat(raw: String): AnnotatedString {
    val clean = raw.lines().joinToString("\n") { line ->
        val t = line.trimStart()
        when {
            t.startsWith("### ") -> t.removePrefix("### ")
            t.startsWith("## ") -> t.removePrefix("## ")
            t.startsWith("# ") -> t.removePrefix("# ")
            t.startsWith("* ") -> "• " + t.removePrefix("* ")
            t.startsWith("- ") -> "• " + t.removePrefix("- ")
            t.matches(numberedRe) -> "• " + t.replaceFirst(Regex("\\d+\\.\\s+"), "")
            else -> line.trimEnd()
        }
    }.replace("`", "").replace(spacedStarRe, "$1$2").trim()
    return buildAnnotatedString {
        var last = 0
        for (m in boldRe.findAll(clean)) {
            append(clean.substring(last, m.range.first))
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(m.groupValues[1]) }
            last = m.range.last + 1
        }
        append(clean.substring(last))
    }
}

private data class Tip(val text: String, val keys: Set<String>)

private val suggestionPool = listOf(
    Tip("Am I on track this month?", setOf("track", "month", "budget", "overview", "status")),
    Tip("Where's my money leaking?", setOf("leak", "waste", "where", "overview")),
    Tip("Give me 3 saving tips", setOf("tips", "save", "advice")),
    Tip("Summarize my spending", setOf("summary", "summarize", "overview", "month")),
    Tip("How's my food spending?", setOf("food", "eat", "meal", "diet", "grocery")),
    Tip("Food vs last month?", setOf("food", "month", "compare", "last")),
    Tip("Cut my food budget how?", setOf("food", "cut", "save", "budget")),
    Tip("How much on snacks?", setOf("snack", "food", "chips")),
    Tip("Transport costing me?", setOf("transport", "commute", "grab", "jeep", "fare", "gas")),
    Tip("Cheaper commute ideas?", setOf("commute", "transport", "save", "cheap")),
    Tip("Bills breakdown?", setOf("bills", "bill", "utilities", "kuryente", "miralco", "water", "internet")),
    Tip("Which bill grew most?", setOf("bill", "grew", "compare", "increase")),
    Tip("Lower my electric bill?", setOf("electric", "kuryente", "bill", "save")),
    Tip("Shopping damage report?", setOf("shopping", "shop", "shopee", "lazada", "buy")),
    Tip("Am I impulse buying?", setOf("impulse", "shopping", "buy")),
    Tip("Shopping vs last month?", setOf("shopping", "compare", "month", "last")),
    Tip("How to save \u20B15,000?", setOf("save", "goal", "5000")),
    Tip("Savings rate healthy?", setOf("savings", "rate", "healthy", "percent")),
    Tip("Build emergency fund?", setOf("emergency", "fund", "savings", "goal")),
    Tip("50/30/20 for us?", setOf("50/30/20", "rule", "budget", "split")),
    Tip("Set a food budget?", setOf("budget", "food", "set", "limit")),
    Tip("Budget check, all cats?", setOf("budget", "categor", "cap", "check")),
    Tip("What can I still spend?", setOf("spend", "left", "remaining", "budget")),
    Tip("Daily spending limit?", setOf("daily", "limit", "spend")),
    Tip("Stretch salary to payday?", setOf("salary", "payday", "stretch", "payroll", "sweldo")),
    Tip("Payday plan?", setOf("payday", "plan", "salary")),
    Tip("Salary split advice?", setOf("salary", "split", "allocate")),
    Tip("Tackle our loan?", setOf("loan", "debt", "repay", "utang")),
    Tip("Pay loan faster?", setOf("loan", "repay", "faster", "debt")),
    Tip("Loan vs savings first?", setOf("loan", "savings", "first", "priority")),
    Tip("Family spending report?", setOf("family", "report", "spending")),
    Tip("Who spends most?", setOf("who", "spends", "most", "member")),
    Tip("Kids' costs this month?", setOf("kids", "kid", "baby", "child", "family")),
    Tip("Health spending check?", setOf("health", "medical", "medicine", "doctor", "checkup", "pharmacy")),
    Tip("Load & data spend?", setOf("load", "data", "prepaid", "globe", "smart", "phone")),
    Tip("Entertainment worth it?", setOf("entertainment", "fun", "movie", "game", "leisure", "gala")),
    Tip("This month vs last?", setOf("compare", "month", "last", "versus", "trend")),
    Tip("Biggest expense changes?", setOf("biggest", "change", "increase", "expense")),
    Tip("Weekend vs weekday spend?", setOf("weekend", "weekday", "spend", "pattern")),
    Tip("Top 3 money leaks?", setOf("leak", "top", "waste")),
    Tip("One change, biggest impact?", setOf("change", "impact", "best", "one")),
    Tip("Subscriptions to cut?", setOf("subscription", "netflix", "spotify", "cut", "recurring")),
    Tip("Rainy-day ready?", setOf("rainy", "ready", "prepared", "emergency")),
    Tip("Roast my spending \uD83D\uDE05", setOf("roast", "funny", "honest")),
    Tip("Grade my budget (A-F)?", setOf("grade", "score", "rate", "budget")),
    Tip("Celebrate a win?", setOf("win", "celebrate", "good", "progress")),
    Tip("Next money move?", setOf("next", "move", "advice", "do"))
)

/**
 * Picks follow-up chips: already-asked ones are skipped, the pool rotates
 * each turn for variety, then entries score by keyword overlap with the
 * recent conversation (stable sort keeps ties in pool order).
 */
private fun pickSuggestions(messages: List<ChatMessage>, count: Int, seed: Int): List<String> {
    val asked = messages.filter { it.fromUser }.map { it.text.trim() }.toSet()
    val fresh = suggestionPool.filter { it.text !in asked }
    if (fresh.isEmpty()) return emptyList()
    val rotated = if (fresh.size > 1) {
        val k = (messages.size + seed) % fresh.size
        fresh.drop(k) + fresh.take(k)
    } else fresh
    if (messages.isEmpty()) return rotated.take(count).map { it.text }
    val hay = messages.takeLast(4).joinToString(" ") { it.text }.lowercase()
    return rotated
        .map { tip -> tip to tip.keys.count { hay.contains(it) } }
        .sortedByDescending { it.second }
        .take(count)
        .map { it.first.text }
}

/**
 * AI Budget Buddy: offline smart insights on top (always work),
 * Gemini chat below (needs your own free API key, stored on this phone only).
 */
private val MONEY_HINT = Regex("\\d")

/** Downscale a receipt photo to a 1024px JPEG base64 for Gemini vision (v2.84). */
private fun uriToReceiptB64(context: Context, uri: Uri): String? = runCatching {
    val bmp = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
        ?: return@runCatching null
    val longest = maxOf(bmp.width, bmp.height).coerceAtLeast(1)
    val scale = if (longest > 1024) 1024f / longest else 1f
    val small = Bitmap.createScaledBitmap(
        bmp,
        (bmp.width * scale).toInt().coerceAtLeast(1),
        (bmp.height * scale).toInt().coerceAtLeast(1),
        true
    )
    val out = ByteArrayOutputStream()
    small.compress(Bitmap.CompressFormat.JPEG, 80, out)
    Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
}.getOrNull()

@Composable
fun AiScreen(state: MoneyUiState, onDraft: (List<TransactionEntity>) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var keySaved by remember { mutableStateOf(getApiKey(context).isNotBlank()) }
    var showKeyDialog by remember { mutableStateOf(false) }
    val payday = remember { currentPaydayStatus(context) }
    val savings by FamilySync.savings.collectAsState()
    val loanable by FamilySync.loanable.collectAsState()
    val loaned by FamilySync.loaned.collectAsState()
    val bills by FamilySync.bills.collectAsState()
    val insights = remember(state, savings, loaned) { computeInsights(state, payday, savings, loaned) }
    val messages = remember { mutableStateListOf<ChatMessage>() }
    var input by remember { mutableStateOf("") }
    var thinking by remember { mutableStateOf(false) }
    var shuffleSeed by remember { mutableStateOf(0) }
    val listState = rememberLazyListState()

    var pendingImage by rememberSaveable { mutableStateOf<Uri?>(null) }
    var autoSave by remember { mutableStateOf(isAutoSave(context)) }
    val receiptPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) pendingImage = uri
    }

    fun ensureKey(): Boolean {
        // Key may have been added via Account settings while this tab was open.
        keySaved = getApiKey(context).isNotBlank()
        if (!keySaved) showKeyDialog = true
        return keySaved
    }

    /** M2 (v2.92): map TxDrafts to entities, dropping rows already saved. */
    fun toFresh(drafts: List<TxDraft>): List<TransactionEntity> = drafts.map { draft ->
        TransactionEntity(
            amountCentavos = draft.amountCentavos,
            type = draft.type,
            category = draft.category,
            epochDay = LocalDate.now().minusDays(draft.daysAgo.toLong()).toEpochDay(),
            note = draft.note
        )
    }.filter { d ->
        state.allTransactions.none { t ->
            t.type == d.type && t.amountCentavos == d.amountCentavos && t.epochDay == d.epochDay
        }
    }

    /** M2 (v2.92): honest queue report — never promise forms that won't come. */
    fun queueMsg(fresh: Int, skipped: Int, shared: Boolean): String {
        // Auto-save wording (v2.94): no forms coming — straight to ledger.
        if (autoSave && fresh > 0) {
            return "Auto-saved $fresh ✓" + if (skipped > 0) " ($skipped already-saved skipped)" else ""
        }
        val v = if (shared) "Shared receipt drafted" else "Drafted"
        return when {
            fresh == 0 -> "All $skipped already saved — nothing new. ✅"
            fresh == 1 && skipped == 0 -> "$v it — check the form and hit Save. ✏️"
            skipped == 0 -> "$v $fresh — I'll show each form one by one. Hit Save on each. ✏️"
            else -> "$v $fresh (skipped $skipped already-saved) — I'll show each form one by one. ✏️"
        }
    }

    fun send(question: String) {
        val q = question.trim()
        val img = pendingImage
        if ((q.isEmpty() && img == null) || thinking) return
        if (!ensureKey()) return
        val shown = when {
            img != null && q.isEmpty() -> "🖼 Receipt photo — add this"
            img != null -> "🖼 $q"
            else -> q
        }
        messages += ChatMessage(true, shown)
        input = ""
        pendingImage = null
        thinking = true
        scope.launch {
            // Parse-first when there's a photo or money-ish text (v2.84);
            // anything unclear falls through to normal coach chat.
            if (img != null || MONEY_HINT.containsMatchIn(q)) {
                val drafts = runCatching {
                    parseTransactions(context, q.ifBlank { null }, img?.let { uriToReceiptB64(context, it) }, categories)
                }.getOrElse { emptyList() }
                if (drafts.isNotEmpty()) {
                    val fresh = toFresh(drafts)
                    onDraft(fresh)
                    messages += ChatMessage(false, queueMsg(fresh.size, drafts.size - fresh.size, false))
                    thinking = false
                    return@launch
                }
            }
            val history = messages.dropLast(1).toList()
            // U-M2 (v2.93): a dead model/network must never kill the app.
            val ans = runCatching {
                askGemini(context, buildDigest(state, payday, savings, loanable, loaned, bills), history, q.ifBlank { "What do you see in this receipt?" })
            }.getOrElse { AiAnswer.Err("Brain hiccup — try again 🔄") }
            when (ans) {
                is AiAnswer.Ok -> messages += ChatMessage(false, ans.text)
                is AiAnswer.Err -> messages += ChatMessage(false, "⚠️ " + ans.text)
            }
            thinking = false
        }
    }

    // System share-sheet (v2.84): auto-handle text/receipts shared from other apps.
    val sharedInbox by SharedInbox.pending.collectAsState()
    LaunchedEffect(sharedInbox) {
        val sh = sharedInbox ?: return@LaunchedEffect
        SharedInbox.consume()
        if (!ensureKey()) return@LaunchedEffect
        val uris = sh.imageUris.mapNotNull { runCatching { Uri.parse(it) }.getOrNull() }.take(5)
        val photoLabel = if (uris.size > 1) "${uris.size} receipt photos" else "receipt photo"
        messages += ChatMessage(true, "📤 Shared: " + (sh.text?.take(120) ?: photoLabel))
        thinking = true
        // Multi-photo batch (v2.94): each photo parses (text rides the first),
        // combined queue capped at 20.
        val drafts = runCatching {
            if (uris.isEmpty()) {
                parseTransactions(context, sh.text, null, categories)
            } else {
                uris.flatMapIndexed { i, u ->
                    parseTransactions(
                        context,
                        if (i == 0) sh.text else null,
                        uriToReceiptB64(context, u),
                        categories
                    )
                }.take(20)
            }
        }.getOrElse { emptyList() }
        if (drafts.isNotEmpty()) {
            val fresh = toFresh(drafts)
            onDraft(fresh)
            messages += ChatMessage(false, queueMsg(fresh.size, drafts.size - fresh.size, true))
        } else {
            val history = messages.dropLast(1).toList()
            val ans = runCatching {
                askGemini(context, buildDigest(state, payday, savings, loanable, loaned, bills), history, sh.text ?: "What do you see in this receipt?")
            }.getOrElse { AiAnswer.Err("Brain hiccup — try again 🔄") }
            when (ans) {
                is AiAnswer.Ok -> messages += ChatMessage(false, ans.text)
                is AiAnswer.Err -> messages += ChatMessage(false, "⚠️ " + ans.text)
            }
        }
        thinking = false
    }

    // Item count is deterministic: 2 headers + insights + messages + typing row.
    val totalItems = 2 + insights.size + messages.size + if (thinking) 1 else 0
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
                Text(
                    "💡 Smart Insights",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            items(insights) { insight ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(insight.emoji, style = MaterialTheme.typography.titleLarge)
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
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Each question sends a short spending summary to Google Gemini.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Auto-save drafts ⚡",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Switch(
                            checked = autoSave,
                            onCheckedChange = {
                                autoSave = it
                                setAutoSave(context, it)
                            }
                        )
                    }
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
                            if (m.fromUser) AnnotatedString(m.text) else chatFormat(m.text),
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
        if (!thinking) {
            BoxWithConstraints(modifier = Modifier.padding(bottom = 8.dp)) {
                val chipCount = if (maxWidth < 420.dp) 3 else 4
                val picks = remember(messages.size, chipCount, shuffleSeed) {
                    pickSuggestions(messages.toList(), chipCount, shuffleSeed)
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(picks) { s ->
                        FilterChip(
                            selected = false,
                            onClick = { send(s) },
                            label = { Text(s) }
                        )
                    }
                    item {
                        FilterChip(
                            selected = false,
                            onClick = { shuffleSeed++ },
                            label = { Text("\u21BB More") }
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Receipt attach (v2.84): photo → Buddy parses → pre-filled form.
            TextButton(
                onClick = { receiptPicker.launch("image/*") },
                enabled = !thinking
            ) {
                Text(if (pendingImage != null) "🖼✓" else "📎")
            }
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(if (keySaved) "Ask about your spending…" else "Add API key in Account to chat")
                },
                singleLine = true,
                enabled = !thinking,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send(input) })
            )
            IconButton(
                onClick = { send(input) },
                // Photo alone can send (v2.85): attach → tap send, no words needed.
                enabled = (input.isNotBlank() || pendingImage != null) && !thinking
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
                showKeyDialog = false
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KeyDialog(onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    val context = LocalContext.current
    var keyText by remember { mutableStateOf(getApiKey(context)) }
    val currentModel = remember { getModel(context) }
    var picked by remember {
        mutableStateOf<String?>(currentModel.takeIf { id -> KNOWN_MODELS.any { it.first == id } })
    }
    var customText by remember { mutableStateOf(if (picked == null) currentModel else "") }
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
                Spacer(Modifier.height(12.dp))
                Text(
                    "Model — switch if one errors or 503s:",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    KNOWN_MODELS.forEach { (id, label) ->
                        FilterChip(
                            selected = picked == id,
                            onClick = { picked = id },
                            label = { Text(label) }
                        )
                    }
                    FilterChip(
                        selected = picked == null,
                        onClick = { picked = null },
                        label = { Text("Custom…") }
                    )
                }
                if (picked == null) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = customText,
                        onValueChange = { customText = it },
                        label = { Text("Custom model id") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }
            }
        },
        confirmButton = {
            val model = picked ?: customText.trim()
            Button(
                enabled = keyText.isNotBlank() && model.isNotBlank(),
                onClick = { onSave(keyText, model) }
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
