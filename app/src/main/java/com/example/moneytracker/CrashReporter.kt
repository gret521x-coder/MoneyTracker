// Copyright (c) 2026 gret521x-coder. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker

import android.content.Context
import android.os.Build
import com.example.moneytracker.sync.FamilySync
import java.io.File

/**
 * Crash inbox uploader (v2.73). After a crash, the next launch sends the
 * saved log to the family's shared crashReports collection — once per
 * crash (tracked by file mtime), only when the member opted in (Account
 * toggle, ON by default), and only to family members under the published
 * Firestore rules. Pre-rules-publish uploads fail silently and retry on a
 * later launch; nothing is ever emailed anywhere.
 */
object CrashReporter {
    private const val PREFS = "crash_reporter"
    private const val KEY_SHARE = "share_crashes"
    private const val KEY_SENT_MTIME = "sent_mtime"

    fun isSharingOn(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_SHARE, true)

    fun setSharing(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_SHARE, on).apply()
    }

    suspend fun maybeUpload(context: Context) {
        runCatching {
            if (!isSharingOn(context)) return
            val f = File(context.filesDir, CrashLog.NAME)
            if (!f.exists()) return
            val mtime = f.lastModified()
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (mtime <= prefs.getLong(KEY_SENT_MTIME, 0L)) return
            val trace = f.readText().take(4000)
            val device = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
                .replaceFirstChar { it.uppercase() }
            val ok = FamilySync.uploadCrashReport(
                device = device.ifBlank { "Android phone" },
                android = Build.VERSION.RELEASE ?: "?",
                appVersion = BuildConfig.VERSION_NAME,
                trace = trace
            )
            if (ok) prefs.edit().putLong(KEY_SENT_MTIME, mtime).apply()
        }
    }
}
