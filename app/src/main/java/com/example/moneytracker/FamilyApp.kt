// Copyright (c) 2026 gret521x-coder. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker

import android.app.Application

/**
 * Application entry point. Installs the crash recorder here (not in an
 * activity) so EVERY process is covered — including background starts via
 * BootReceiver, alarms, and the location service that never touch
 * MainActivity.
 */
class FamilyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
    }
}
