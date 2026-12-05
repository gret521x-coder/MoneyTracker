// Copyright (c) 2026 gret521x-coder. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.sync

import android.content.Context
import com.example.moneytracker.R

object FirebaseStatus {
    private const val DUMMY_APP_ID = "1:000000000000:android:0000000000000000"

    /**
     * True only when a real google-services.json from the Firebase console
     * has replaced the dummy placeholder. Until then the app works offline.
     */
    fun isConfigured(context: Context): Boolean {
        return try {
            context.getString(R.string.google_app_id) != DUMMY_APP_ID
        } catch (_: Exception) {
            false
        }
    }
}
