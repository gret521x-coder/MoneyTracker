// Copyright (c) 2026 gret521x-coder. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.sync

import android.content.Context
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions

/**
 * Web client id for Google Sign-In, or null when the Google provider hasn't
 * been enabled in the Firebase console yet (google-services.json then has no
 * oauth client and the build generates no default_web_client_id).
 */
fun googleWebClientId(context: Context): String? {
    val id = context.resources.getIdentifier(
        "default_web_client_id", "string", context.packageName
    )
    if (id == 0) return null
    return runCatching { context.getString(id) }.getOrNull()?.takeIf { it.isNotBlank() }
}

fun googleSignInClient(context: Context): GoogleSignInClient? {
    val webClientId = googleWebClientId(context) ?: return null
    val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
        .requestIdToken(webClientId)
        .requestEmail()
        .build()
    return GoogleSignIn.getClient(context, gso)
}
