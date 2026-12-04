package com.example.moneytracker.ai

import android.content.Context
import com.example.moneytracker.ui.MoneyUiState
import com.example.moneytracker.ui.TYPE_EXPENSE
import com.example.moneytracker.ui.money
import com.example.moneytracker.money.PaydayStatus
import com.example.moneytracker.money.formatPayday
import com.example.moneytracker.money.spentSinceCutoff
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

private const val AI_PREFS = "ai_buddy"
private const val KEY_API = "gemini_api_key"
private const val KEY_MODEL = "gemini_model"

/** Free-tier default. Changeable in the app if Google renames models. */
/** Models the picker offers. 3.8 has been flaky (503s) — the picker lets you dodge it. */
val KNOWN_MODELS: List<Pair<String, String>> = listOf(
    "gemini-3.5-flash-lite" to "3.5 Flash-Lite",
    "gemini-3.8-flash" to "3.8 Flash"
)
const val DEFAULT_MODEL = "gemini-3.5-flash-lite"

fun modelLabel(id: String): String =
    KNOWN_MODELS.firstOrNull { it.first == id }?.second ?: id

// ---------- local key storage (this phone only, never synced) ----------

fun getApiKey(context: Context): String =
    context.getSharedPreferences(AI_PREFS, Context.MODE_PRIVATE)
        .getString(KEY_API, "")?.trim() ?: ""

fun saveApiKey(context: Context, key: String) {
    context.getSharedPreferences(AI_PREFS, Context.MODE_PRIVATE)
        .edit().putString(KEY_API, key.trim()).apply()
}

fun clearApiKey(context: Context) {
    context.getSharedPreferences(AI_PREFS, Context.MODE_PRIVATE)
        .edit().remove(KEY_API).apply()
}

fun getModel(context: Context): String {
    val prefs = context.getSharedPreferences(AI_PREFS, Context.MODE_PRIVATE)
    val saved = prefs.getString(KEY_MODEL, DEFAULT_MODEL)?.trim()?.ifBlank { DEFAULT_MODEL }
        ?: DEFAULT_MODEL
    // Dead-model migration (Dec 2026): 2.x IDs are retired — move to 3.x.
    return if (saved.startsWith("gemini-2")) {
        prefs.edit().putString(KEY_MODEL, DEFAULT_MODEL).apply()
        DEFAULT_MODEL
    } else saved
}

fun saveModel(context: Context, model: String) {
    context.getSharedPreferences(AI_PREFS, Context.MODE_PRIVATE)
        .edit().putString(KEY_MODEL, model.trim().ifBlank { DEFAULT_MODEL }).apply()
}

// ---------- offline smart insights (no key, no internet) ----------

data class Insight(val emoji: String, val title: String, val body: String)

fun computeInsights(state: MoneyUiState, payday: PaydayStatus? = null): List<Insight> {
    val out = mutableListOf<Insight>()
    val monthTx = state.monthlyTransactions.filter { it.type == TYPE_EXPENSE }
    if (monthTx.isEmpty()) {
        out += Insight("🌱", "No expenses logged", "Add transactions and I'll start spotting trends for you.")
        return out
    }
    val today = LocalDate.now()
    val viewingCurrent = state.month == YearMonth.from(today)
    val daysLeft = if (viewingCurrent) {
        (state.month.lengthOfMonth() - today.dayOfMonth).coerceAtLeast(0)
    } else 0

    // Budget burn-down.
    val budget = state.budget
    if (budget != null && budget > 0) {
        val pct = (state.expenses * 100 / budget).toInt()
        when {
            state.expenses >= budget ->
                out += Insight("🚨", "Budget blown", "${money(state.expenses)} of ${money(budget)} ($pct%). Time for damage control — ask below for a rescue plan.")
            pct >= 80 && viewingCurrent && daysLeft > 0 -> {
                val remaining = budget - state.expenses
                out += Insight("⚠️", "Almost at the limit", "$pct% spent with $daysLeft days left. That's ${money(remaining / (daysLeft + 1))}/day max to stay inside.")
            }
            viewingCurrent && daysLeft > 0 -> {
                val remaining = budget - state.expenses
                out += Insight("✅", "On track", "$pct% of budget used, $daysLeft days to go. Daily allowance: ${money(remaining / (daysLeft + 1))}.")
            }
            else ->
                out += Insight("📊", "Month closed at $pct%", "${money(state.expenses)} of ${money(budget)} spent.")
        }
    }

    // Payday countdown (cutoff thinking for salaried folks).
    if (payday != null) {
        val spent = spentSinceCutoff(state.allTransactions, payday.last)
        val daysSince = (today.toEpochDay() - payday.last.toEpochDay()).coerceAtLeast(0)
        val pace = if (daysSince > 0) spent / daysSince else spent
        if (payday.daysUntil == 0) {
            out += Insight("🎉", "Payday today!", "New cutoff starts. You spent ${money(spent)} since ${formatPayday(payday.last)}.")
        } else {
            val extra = if (budget != null && budget > 0) {
                val remaining = (budget - state.expenses).coerceAtLeast(0)
                " ${money(remaining)} left in the budget — ${money(remaining / payday.daysUntil)}/day until payday."
            } else ""
            out += Insight("💰", "Payday ${formatPayday(payday.next)} — ${payday.daysUntil} days to go",
                "Spent ${money(spent)} since cutoff (${money(pace)}/day).$extra")
        }
    }

    // Top category + share.
    val top = state.categoryExpenses.maxByOrNull { it.value }
    if (top != null && state.expenses > 0) {
        val share = (top.value * 100 / state.expenses).toInt()
        out += Insight("🏆", "Top spend: ${top.key}", "${money(top.value)} — $share% of everything this month.")
    }

    // Per-category budget breaches.
    if (state.catBudgets.isNotEmpty()) {
        state.catBudgets.forEach { (cat, lim) ->
            val spent = state.categoryExpenses[cat] ?: 0L
            if (lim > 0 && spent >= lim) {
                out += Insight("🚨", "$cat over budget", "${money(spent)} of ${money(lim)} — the cap is blown.")
            }
        }
    }

    // Biggest single hit.
    val biggest = monthTx.maxByOrNull { it.amountCentavos }
    if (biggest != null && monthTx.size > 1) {
        val label = biggest.note.ifBlank { biggest.category }
        out += Insight("💥", "Biggest single expense", "${money(biggest.amountCentavos)} on $label.")
    }

    // Month-over-month movers on shared categories.
    val prevMonth = state.month.minusMonths(1)
    val prevByCat = state.allTransactions
        .filter { it.type == TYPE_EXPENSE && YearMonth.from(LocalDate.ofEpochDay(it.epochDay)) == prevMonth }
        .groupBy { it.category }
        .mapValues { (_, items) -> items.sumOf { it.amountCentavos } }
    if (prevByCat.isNotEmpty()) {
        val movers = state.categoryExpenses.mapNotNull { (cat, now) ->
            val prev = prevByCat[cat] ?: return@mapNotNull null
            if (prev <= 0) null else cat to ((now - prev) * 100 / prev).toInt()
        }.sortedByDescending { abs(it.second) }.take(2)
        for ((cat, pct) in movers) {
            if (pct >= 25) out += Insight("📈", "$cat is climbing", "Up $pct% vs last month (${money(prevByCat[cat]!!)} → ${money(state.categoryExpenses[cat]!!)}).")
            else if (pct <= -25) out += Insight("📉", "$cat is cooling down", "Down ${-pct}% vs last month. Whatever you're doing, keep it up.")
        }
    }

    // Savings pace (current month only).
    if (viewingCurrent && state.income > 0) {
        val saved = state.income - state.expenses
        val day = today.dayOfMonth.coerceAtLeast(1)
        val projected = state.income - state.expenses * state.month.lengthOfMonth() / day
        out += Insight(
            if (saved >= 0) "🐷" else "🕳️",
            if (saved >= 0) "Saved ${money(saved)} so far" else "Spending past income",
            if (saved >= 0) "At this pace you'll end the month around ${money(projected)}."
            else "Expenses are ${money(-saved)} over income. The chat below can help trim."
        )
    }
    return out.take(6)
}

// ---------- Gemini chat ----------

/** Compact spending digest sent with each question (keeps token use tiny). */
fun buildDigest(state: MoneyUiState, payday: PaydayStatus? = null, savings: Long = 0L): String {
    val monthName = state.month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US))
    val sb = StringBuilder()
    sb.append("Month: $monthName. Income ${money(state.income)}, expenses ${money(state.expenses)}. ")
    if (savings > 0) sb.append("Savings pot ${money(savings)} (separate envelope). ")
    state.budget?.let { sb.append("Budget limit ${money(it)}. ") }
    if (state.catBudgets.isNotEmpty()) {
        sb.append("Category caps: ")
        sb.append(state.catBudgets.entries.take(6).joinToString { (cat, lim) ->
            "$cat ${money(state.categoryExpenses[cat] ?: 0L)}/${money(lim)}"
        })
        sb.append(". ")
    }
    payday?.let {
        sb.append("Next payday ${formatPayday(it.next)} (${it.daysUntil} days). ")
        sb.append("Spent since cutoff ${money(spentSinceCutoff(state.allTransactions, it.last))}. ")
    }
    if (state.categoryExpenses.isNotEmpty()) {
        sb.append("By category: ")
        sb.append(state.categoryExpenses.entries.sortedByDescending { it.value }.take(8)
            .joinToString { "${it.key} ${money(it.value)}" })
        sb.append(". ")
    }
    val big = state.monthlyTransactions.filter { it.type == TYPE_EXPENSE }
        .sortedByDescending { it.amountCentavos }.take(3)
    if (big.isNotEmpty()) {
        sb.append("Biggest: ")
        sb.append(big.joinToString { t ->
            val note = t.note.trim()
            money(t.amountCentavos) + " " + t.category + (if (note.isEmpty()) "" else " ($note)")
        })
        sb.append(".")
    }
    return sb.toString()
}

data class ChatMessage(val fromUser: Boolean, val text: String)

sealed interface AiAnswer {
    data class Ok(val text: String) : AiAnswer
    data class Err(val text: String) : AiAnswer
}

private data class PostResult(val ok: Boolean, val text: String, val retryOtherModel: Boolean)

suspend fun askGemini(
    context: Context,
    digest: String,
    history: List<ChatMessage>,
    question: String
): AiAnswer = withContext(Dispatchers.IO) {
    val key = getApiKey(context)
    if (key.isBlank()) return@withContext AiAnswer.Err("Add your free Gemini API key first — Account (top-right person icon) → AI Buddy key.")
    val model = getModel(context)
    val prompt = "You are Budget Buddy, a friendly family budgeting coach in the Philippines. " +
        "Peso amounts start with ₱. Keep answers short (under 120 words), warm, practical, " +
        "with at most 3 bullet tips. Plain text only — no asterisks, no markdown, no # headers; " +
        "use • for bullets. Never invent transactions beyond this summary:\n$digest"
    // Try the picked model first, then the other known ones (IDs die / 503 often).
    val candidates = listOf(model) + KNOWN_MODELS.map { it.first }.filter { it != model }
    var lastErr = "Gemini didn't answer."
    for (m in candidates) {
        val r = postQuestion(m, key, prompt, history, question)
        if (r.ok) return@withContext AiAnswer.Ok(r.text)
        lastErr = r.text
        if (!r.retryOtherModel) break
    }
    AiAnswer.Err(lastErr)
}

private fun postQuestion(
    model: String,
    key: String,
    system: String,
    history: List<ChatMessage>,
    question: String
): PostResult {
    return try {
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$key")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 30_000
            readTimeout = 30_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }
        val body = JSONObject()
        body.put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
        val contents = JSONArray()
        for (m in history.takeLast(6)) {
            contents.put(
                JSONObject()
                    .put("role", if (m.fromUser) "user" else "model")
                    .put("parts", JSONArray().put(JSONObject().put("text", m.text)))
            )
        }
        contents.put(
            JSONObject()
                .put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", question)))
        )
        body.put("contents", contents)
        body.put("generationConfig", JSONObject().put("maxOutputTokens", 400).put("temperature", 0.7))
        conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        if (code == 200) {
            val text = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            val answer = runCatching {
                JSONObject(text).getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts").getJSONObject(0)
                    .getString("text").trim()
            }.getOrNull()
            if (!answer.isNullOrBlank()) PostResult(true, answer, false)
            else PostResult(false, "Gemini returned an empty answer — try rephrasing.", false)
        } else {
            val errText = runCatching {
                conn.errorStream?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            }.getOrDefault("")
            when (code) {
                400 -> if (errText.contains("API key") || errText.contains("API_KEY")) {
                    PostResult(false, "That API key was rejected. Double-check it in AI Studio (aistudio.google.com → Get API key).", false)
                } else {
                    PostResult(false, "Gemini said no (400). Try rephrasing your question.", false)
                }
                404 -> PostResult(false, "Model '$model' isn't available.", true)
                429 -> PostResult(false, "Free quota used up for now — try again in a bit.", false)
                503 -> PostResult(false, "Model '$model' is overloaded (503).", true)
                else -> PostResult(false, "Gemini error $code. Check your connection and try again.", false)
            }
        }
    } catch (e: Exception) {
        PostResult(false, "Couldn't reach Gemini: ${e.message ?: "network error"}.", false)
    }
}
