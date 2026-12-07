// Copyright (c) 2026 Kevin D.L. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.tracking

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.moneytracker.sync.FamilySync

/**
 * Restarts location sharing after a phone reboot when the user left it on.
 * Without this, tracking silently dies on every restart (the toggle still
 * says ON, but nothing publishes).
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != "android.intent.action.QUICKBOOT_POWERON"
        ) return
        val app = context.applicationContext as? Application ?: return
        runCatching {
            FamilySync.init(app)
            FamilySync.resumeSharingIfEnabled(app)
            runCatching { schedulePaydayCheck(app) }
        }
    }
}
