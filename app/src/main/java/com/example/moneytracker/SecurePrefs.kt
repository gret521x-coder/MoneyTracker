// Copyright (c) 2026 Kevin D.L. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Encrypted API-key storage (U-M1, v2.93): Gemini + TomTom keys live in
 * Keystore-backed prefs instead of plain XML. One-time migration lifts keys
 * out of the legacy plain files (key-by-key — legacy files may also hold
 * non-secret settings, so they're never deleted wholesale). If the Keystore
 * is broken on a device, falls back to plain rather than crashing.
 */
object SecurePrefs {
    private fun encrypted(context: Context, file: String): SharedPreferences? = runCatching {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            file,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }.getOrNull()

    private fun legacy(context: Context, file: String): SharedPreferences =
        context.getSharedPreferences(file, Context.MODE_PRIVATE)

    fun getMigrated(context: Context, encFile: String, legacyFile: String, key: String): String {
        val enc = encrypted(context, encFile)
            ?: return legacy(context, legacyFile).getString(key, "")?.trim() ?: ""
        val v = enc.getString(key, "")?.trim() ?: ""
        if (v.isNotEmpty()) return v
        val old = legacy(context, legacyFile).getString(key, "")?.trim() ?: ""
        if (old.isNotEmpty()) {
            runCatching { enc.edit().putString(key, old).apply() }
            runCatching { legacy(context, legacyFile).edit().remove(key).apply() }
        }
        return old
    }

    fun putMigrated(context: Context, encFile: String, legacyFile: String, key: String, value: String) {
        val enc = encrypted(context, encFile)
        if (enc != null) {
            runCatching { enc.edit().putString(key, value.trim()).apply() }
            runCatching { legacy(context, legacyFile).edit().remove(key).apply() }
        } else {
            legacy(context, legacyFile).edit().putString(key, value.trim()).apply()
        }
    }

    fun removeMigrated(context: Context, encFile: String, legacyFile: String, key: String) {
        runCatching { encrypted(context, encFile)?.edit()?.remove(key)?.apply() }
        runCatching { legacy(context, legacyFile).edit().remove(key).apply() }
    }
}
