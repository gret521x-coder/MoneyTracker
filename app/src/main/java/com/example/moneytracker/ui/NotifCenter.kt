// Copyright (c) 2026 Kevin D.L. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.moneytracker.CrashLog
import com.example.moneytracker.sync.ArrivalEvent
import com.example.moneytracker.sync.CrashReport
import com.example.moneytracker.sync.DriveEvent
import com.example.moneytracker.sync.FamilySync
import java.io.File

/**
 * The 🔔 bell feed: family tracker + errors ONLY. Money (budgets, bills,
 * transactions, payday, AI) never appears here by design.
 */
data class NotifItem(
    val icon: String,
    val title: String,
    val body: String,
    val at: Long,
    val urgent: Boolean = false
)

private const val NOTIF_PREFS = "notif_center"
private const val KEY_LAST_SEEN = "last_seen"

private fun notifLastSeen(context: Context): Long =
    context.getSharedPreferences(NOTIF_PREFS, Context.MODE_PRIVATE)
        .getLong(KEY_LAST_SEEN, 0L)

private fun markNotifSeen(context: Context) {
    context.getSharedPreferences(NOTIF_PREFS, Context.MODE_PRIVATE)
        .edit().putLong(KEY_LAST_SEEN, System.currentTimeMillis()).apply()
}

private fun crashFileAt(context: Context): Long =
    File(context.filesDir, CrashLog.NAME).let { if (it.exists()) it.lastModified() else 0L }

private fun timeAgoShort(at: Long): String {
    if (at <= 0) return ""
    val m = ((System.currentTimeMillis() - at) / 60_000L).coerceAtLeast(0)
    return when {
        m < 1 -> "now"
        m < 60 -> "${m}m ago"
        m < 1440 -> "${m / 60}h ago"
        else -> "${m / 1440}d ago"
    }
}

private fun driveLine(ev: DriveEvent): NotifItem {
    val who = ev.name.ifBlank { "Family" }
    return when (ev.type) {
        "finished" -> {
            val km = "%.1f km".format(ev.distanceM / 1000f)
            val min = (ev.durationS / 60L).coerceAtLeast(1)
            NotifItem("🏁", "$who finished a drive", "$km · ${min} min · top ${ev.maxKmh} km/h", ev.at)
        }
        "overspeed" -> NotifItem("⚠️", "$who hit ${ev.kmh} km/h", "Overspeed ping", ev.at, urgent = true)
        else -> NotifItem("🚗", "$who started driving", "", ev.at)
    }
}

private fun crashLine(r: CrashReport): NotifItem {
    val who = r.name.ifBlank { "Family" }
    val device = r.device.ifBlank { "A phone" }
    val meta = "$who · v${r.appVersion.ifBlank { "?" }} · Android ${r.android.ifBlank { "?" }}"
    val exc = r.trace.lines().getOrNull(1)?.take(120)?.takeIf { it.isNotBlank() }
    val sub = listOf(meta, exc).filterNotNull().joinToString(" · ")
    val isAnr = r.trace.lines().getOrNull(1)?.startsWith("ANR") == true
    val verb = if (isAnr) "froze" else "crashed"
    return NotifItem("🔴", "$device $verb", sub, r.at, urgent = true)
}

private fun arrivalLine(ev: ArrivalEvent): NotifItem {
    val who = ev.name.ifBlank { "Family" }
    val place = ev.place.ifBlank { "a place" }
    return if (ev.kind == "left") {
        NotifItem("👋", "$who left $place", "", ev.at)
    } else {
        NotifItem("📍", "$who arrived at $place", "", ev.at)
    }
}

/**
 * Builds the feed + unread count. [seenTick] must bump every time the
 * dialog closes so the badge clears against the fresh last-seen stamp.
 */
@Composable
fun notifFeed(updateError: String?, seenTick: Int): Pair<List<NotifItem>, Int> {
    val context = LocalContext.current
    val sos by FamilySync.activeSos.collectAsState()
    val alarm by FamilySync.incomingAlarm.collectAsState()
    val checkins by FamilySync.checkins.collectAsState()
    var drives by remember { mutableStateOf<List<DriveEvent>>(emptyList()) }
    var arrivals by remember { mutableStateOf<List<ArrivalEvent>>(emptyList()) }
    var crashes by remember { mutableStateOf<List<CrashReport>>(emptyList()) }
    LaunchedEffect(Unit) {
        drives = FamilySync.getDriveEvents(10)
        arrivals = FamilySync.getArrivals(10)
        crashes = FamilySync.getCrashReports(10)
    }
    val lastSeen = remember(seenTick) { notifLastSeen(context) }
    val crash = remember(seenTick) { CrashLog.read(context) }
    val crashAt = remember(seenTick) { crashFileAt(context) }
    val items = remember(sos, alarm, checkins, drives, arrivals, crashes, crash, updateError) {
        buildList {
            // Own movement never lights your own bell (v2.76) — others still
            // see it. Own crashes stay: those matter to you too.
            val me = FamilySync.myUid()
            sos?.let { s ->
                val batt = if (s.battery >= 0) " · 🔋${s.battery}%" else ""
                // Crash SOS (v2.95): red bell with impact severity.
                if (s.kind == "crash") {
                    val g = if (s.maxG > 0) "%.1fG impact".format(s.maxG) else "impact"
                    add(NotifItem("🚨", "Possible crash — ${s.name.ifBlank { "family" }}", "$g$batt", s.at, urgent = true))
                } else {
                    add(NotifItem("🆘", "SOS from ${s.name.ifBlank { "family" }}", "Active now$batt", s.at, urgent = true))
                }
            }
            alarm?.let { a ->
                add(NotifItem("⏰", "Wake-up blast incoming", "From ${a.fromName.ifBlank { "family" }}", a.at, urgent = true))
            }
            crashes.forEach { add(crashLine(it)) }
            drives.filter { it.uid != me }.forEach { add(driveLine(it)) }
            arrivals.filter { it.uid != me }.forEach { add(arrivalLine(it)) }
            checkins.filter { it.uid != me }.sortedByDescending { it.at }.take(5).forEach { c ->
                add(NotifItem("💬", c.name.ifBlank { "Family" }, c.text.take(140), c.at))
            }
            if (crash != null) {
                val exc = crash.lines().getOrNull(1)?.take(140) ?: "See Account for details"
                add(NotifItem("🔴", "Last crash · this phone", exc, crashAt))
            }
            // Update errors show but never badge (at = 0): they'd relight
            // the badge on every recompute while the problem persists.
            updateError?.let { add(NotifItem("⚠️", "Update problem", it.take(140), 0L)) }
        }.sortedByDescending { it.at }
    }
    return items to items.count { it.at > lastSeen }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotifDialog(feed: List<NotifItem>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { markNotifSeen(context) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("🔔 Notifications") },
        text = {
            if (feed.isEmpty()) {
                Text(
                    "All quiet — no family updates or errors.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    feed.forEach { item ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(item.icon, style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    item.title,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = if (item.urgent) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.onSurface
                                )
                                val ago = timeAgoShort(item.at)
                                val sub = listOf(
                                    item.body.takeIf { it.isNotBlank() },
                                    ago.takeIf { it.isNotBlank() }
                                ).filterNotNull().joinToString(" · ")
                                if (sub.isNotBlank()) {
                                    Text(
                                        sub,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
