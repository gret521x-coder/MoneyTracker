// Copyright (c) 2026 Kevin D.L. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.money

import android.content.Context
import android.content.SharedPreferences
import com.example.moneytracker.data.TransactionEntity
import com.example.moneytracker.ui.TYPE_EXPENSE
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val PAY_PREFS = "payday"
private const val KEY_SCHEDULE = "schedule"
private const val KEY_DAY = "day"
private const val KEY_ANCHOR = "anchor"

/** Salary schedules. Semi-monthly 15th + month-end is the typical PH BPO setup. */
enum class PaySchedule(val label: String) {
    SEMI_15_EOM("15th & month-end"),
    SEMI_15_30("15th & 30th"),
    MONTHLY("Monthly"),
    BIWEEKLY("Every 2 weeks")
}

data class PaySettings(
    val schedule: PaySchedule = PaySchedule.SEMI_15_EOM,
    val day: Int = 15,
    val anchorEpochDay: Long = 0L
)

data class PaydayStatus(
    val next: LocalDate,
    val daysUntil: Int,
    val last: LocalDate,
    val label: String
)

/** Null = user never set a payday; insights fall back to month-end behavior. */
fun loadPaySettings(context: Context): PaySettings? {
    val p = context.getSharedPreferences(PAY_PREFS, Context.MODE_PRIVATE)
    val name = p.getString(KEY_SCHEDULE, null) ?: return null
    val schedule = runCatching { PaySchedule.valueOf(name) }.getOrNull() ?: return null
    return PaySettings(
        schedule = schedule,
        day = p.getInt(KEY_DAY, 15).coerceIn(1, 28),
        anchorEpochDay = p.getLong(KEY_ANCHOR, LocalDate.now().toEpochDay())
    )
}

fun savePaySettings(context: Context, settings: PaySettings) {
    context.getSharedPreferences(PAY_PREFS, Context.MODE_PRIVATE).edit()
        .putString(KEY_SCHEDULE, settings.schedule.name)
        .putInt(KEY_DAY, settings.day.coerceIn(1, 28))
        .putLong(KEY_ANCHOR, settings.anchorEpochDay)
        .apply()
}

fun clearPaySettings(context: Context) {
    context.getSharedPreferences(PAY_PREFS, Context.MODE_PRIVATE).edit().clear().apply()
}

fun currentPaydayStatus(context: Context): PaydayStatus? {
    val today = LocalDate.now()
    // Defensive: a future anchor (clock change) would push payday absurdly far.
    val s = loadPaySettings(context)?.let {
        if (it.anchorEpochDay > today.toEpochDay()) it.copy(anchorEpochDay = today.toEpochDay()) else it
    } ?: return null
    val next = nextPayday(s, today)
    val label = when (s.schedule) {
        PaySchedule.MONTHLY -> "Monthly (day ${s.day})"
        else -> s.schedule.label
    }
    return PaydayStatus(
        next = next,
        daysUntil = (next.toEpochDay() - today.toEpochDay()).toInt().coerceAtLeast(0),
        last = lastPayday(s, today),
        label = label
    )
}

fun nextPayday(s: PaySettings, today: LocalDate): LocalDate = when (s.schedule) {
    PaySchedule.SEMI_15_EOM -> semiNext(today, 15, null)
    PaySchedule.SEMI_15_30 -> semiNext(today, 15, 30)
    PaySchedule.MONTHLY -> monthlyNext(today, s.day)
    PaySchedule.BIWEEKLY -> biweeklyNext(s.anchorEpochDay, today)
}

fun lastPayday(s: PaySettings, today: LocalDate): LocalDate = when (s.schedule) {
    PaySchedule.SEMI_15_EOM -> semiLast(today, 15, null)
    PaySchedule.SEMI_15_30 -> semiLast(today, 15, 30)
    PaySchedule.MONTHLY -> monthlyLast(today, s.day)
    PaySchedule.BIWEEKLY -> biweeklyLast(s.anchorEpochDay, today)
}

private fun semiNext(today: LocalDate, first: Int, second: Int?): LocalDate {
    val eom = today.lengthOfMonth()
    val s2 = second?.coerceAtMost(eom) ?: eom
    val d = today.dayOfMonth
    return when {
        d <= first -> today.withDayOfMonth(first.coerceAtMost(eom))
        d <= s2 -> today.withDayOfMonth(s2)
        else -> {
            val n = today.plusMonths(1)
            n.withDayOfMonth(first.coerceAtMost(n.lengthOfMonth()))
        }
    }
}

private fun semiLast(today: LocalDate, first: Int, second: Int?): LocalDate {
    val eom = today.lengthOfMonth()
    val s2 = second?.coerceAtMost(eom) ?: eom
    val d = today.dayOfMonth
    return when {
        d >= s2 -> today.withDayOfMonth(s2)
        d >= first -> today.withDayOfMonth(first.coerceAtMost(eom))
        else -> {
            val p = today.minusMonths(1)
            val peom = p.lengthOfMonth()
            p.withDayOfMonth(second?.coerceAtMost(peom) ?: peom)
        }
    }
}

private fun monthlyNext(today: LocalDate, day: Int): LocalDate =
    if (today.dayOfMonth <= day) today.withDayOfMonth(day)
    else today.plusMonths(1).withDayOfMonth(day)

private fun monthlyLast(today: LocalDate, day: Int): LocalDate =
    if (today.dayOfMonth >= day) today.withDayOfMonth(day)
    else today.minusMonths(1).withDayOfMonth(day)

private fun biweeklyNext(anchor: Long, today: LocalDate): LocalDate {
    var p = LocalDate.ofEpochDay(anchor)
    if (p.isAfter(today)) return p
    p = p.plusDays((today.toEpochDay() - anchor) / 14 * 14)
    while (p.isBefore(today)) p = p.plusDays(14)
    return p
}

private fun biweeklyLast(anchor: Long, today: LocalDate): LocalDate {
    var p = LocalDate.ofEpochDay(anchor)
    if (!p.isAfter(today)) {
        p = p.plusDays((today.toEpochDay() - anchor) / 14 * 14)
    }
    while (p.isAfter(today)) p = p.minusDays(14)
    return p
}

private val paydayFormat: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d", Locale.US)

fun formatPayday(d: LocalDate): String = paydayFormat.format(d)

/** Total expenses from the last payday (inclusive) — the current cutoff spend. */
fun spentSinceCutoff(all: List<TransactionEntity>, last: LocalDate): Long {
    val from = last.toEpochDay()
    return all.filter { it.type == TYPE_EXPENSE && it.epochDay >= from }
        .sumOf { it.amountCentavos }
}

/** One member's payday for the family list. */
data class FamilyPayday(val name: String, val settings: PaySettings)

private const val KEY_PD_UIDS = "pd_uids"
private const val KEY_PD_PREFIX = "pd_"

/** Write-through cache so the payday alarm works without Firestore. */
fun cachePaydaySnapshot(prefs: SharedPreferences, map: Map<String, PaySettings>, names: Map<String, String>) {
    val e = prefs.edit()
    val old = prefs.getStringSet(KEY_PD_UIDS, emptySet()) ?: emptySet()
    (old - map.keys).forEach { e.remove(KEY_PD_PREFIX + it) }
    e.putStringSet(KEY_PD_UIDS, map.keys)
    map.forEach { (uid, st) ->
        val nm = (names[uid] ?: "").replace(",", " ").trim()
        e.putString(KEY_PD_PREFIX + uid, "${st.schedule.name},${st.day},${st.anchorEpochDay},$nm")
    }
    e.apply()
}

data class CachedPayday(val uid: String, val settings: PaySettings, val name: String)

fun readPaydayCache(prefs: SharedPreferences): List<CachedPayday> {
    val uids = prefs.getStringSet(KEY_PD_UIDS, emptySet()) ?: emptySet()
    return uids.mapNotNull { uid ->
        val parts = (prefs.getString(KEY_PD_PREFIX + uid, null) ?: return@mapNotNull null).split(",", limit = 4)
        if (parts.size < 4) return@mapNotNull null
        val sched = runCatching { PaySchedule.valueOf(parts[0]) }.getOrNull() ?: return@mapNotNull null
        CachedPayday(uid, PaySettings(sched, parts[1].toIntOrNull()?.coerceIn(1, 28) ?: 15, parts[2].toLongOrNull() ?: 0L), parts[3])
    }
}
