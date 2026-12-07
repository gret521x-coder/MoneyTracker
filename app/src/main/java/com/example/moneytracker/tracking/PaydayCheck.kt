// Copyright (c) 2026 Kevin D.L. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.tracking

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.example.moneytracker.MainActivity
import com.example.moneytracker.money.PaySettings
import com.example.moneytracker.money.loadPaySettings
import com.example.moneytracker.money.nextPayday
import com.example.moneytracker.money.readPaydayCache
import java.time.LocalDate

private const val ACTION_PAYDAY_CHECK = "com.example.moneytracker.PAYDAY_CHECK"

/** Daily payday ping: fires 1-day + day-of for me + synced family. */
class PaydayCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_PAYDAY_CHECK) return
        val appCtx = context.applicationContext
        runCatching { checkPaydays(appCtx) }
        runCatching { schedulePaydayCheck(appCtx) }
    }
}

/** Rolling inexact daily alarm — no exact-alarm permission needed. */
fun schedulePaydayCheck(ctx: Context) {
    val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
    val pi = PendingIntent.getBroadcast(
        ctx, 41,
        Intent(ctx, PaydayCheckReceiver::class.java).setAction(ACTION_PAYDAY_CHECK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    am.setInexactRepeating(
        AlarmManager.RTC_WAKEUP,
        System.currentTimeMillis() + 60_000L,
        AlarmManager.INTERVAL_DAY,
        pi
    )
}

/** Compares every known payday against today; notifies on 1-day + day-of, deduped per date. */
fun checkPaydays(ctx: Context) {
    val today = LocalDate.now()
    val syncPrefs = ctx.getSharedPreferences("family_sync", Context.MODE_PRIVATE)
    val mine = syncPrefs.getString("owner_name", "") ?: ""
    val own = loadPaySettings(ctx)
    data class Item(val key: String, val name: String, val s: PaySettings, val self: Boolean)
    val items = mutableListOf<Item>()
    if (own != null) items += Item("self", "Your", own, true)
    readPaydayCache(syncPrefs).forEach { c ->
        // My own doc synced from another device — the "Your" line covers it.
        if (c.settings == own && (c.name.isBlank() || c.name == mine)) return@forEach
        items += Item(c.uid, c.name.ifBlank { "A family member" }, c.settings, false)
    }
    if (items.isEmpty()) return
    val prefs = ctx.getSharedPreferences("payday", Context.MODE_PRIVATE)
    val manager = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    manager.createNotificationChannel(
        NotificationChannel("paydays", "Paydays", NotificationManager.IMPORTANCE_DEFAULT)
    )
    val intent = Intent(ctx, MainActivity::class.java).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
    val pending = PendingIntent.getActivity(
        ctx, 42, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    items.forEach { item ->
        val days = (nextPayday(item.s, today).toEpochDay() - today.toEpochDay()).toInt()
        if (days != 0 && days != 1) return@forEach
        val mark = "${item.key}_${today.toEpochDay()}_$days"
        if (prefs.getBoolean(mark, false)) return@forEach
        prefs.edit().putBoolean(mark, true).apply()
        val title = when {
            item.self && days == 0 -> "💵 Payday is today — enjoy!"
            item.self -> "💵 Your payday is tomorrow"
            days == 0 -> "💵 ${item.name}'s payday is today 🎉"
            else -> "💵 ${item.name}'s payday is tomorrow"
        }
        runCatching {
            manager.notify(
                mark.hashCode(),
                NotificationCompat.Builder(ctx, "paydays")
                    .setContentTitle(title)
                    .setContentText("Tap to open Family.")
                    .setSmallIcon(com.example.moneytracker.R.drawable.ic_notif_pin)
                    .setContentIntent(pending)
                    .setAutoCancel(true)
                    .build()
            )
        }
    }
}
