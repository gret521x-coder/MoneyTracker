// Copyright (c) 2026 Kevin D.L. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.example.moneytracker.ui.AnimatedSplash
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.moneytracker.ui.AuthGate
import com.example.moneytracker.ui.MoneyTrackerApp
import com.example.moneytracker.ui.SessionViewModel
import com.example.moneytracker.ui.SharedInbox
import com.example.moneytracker.ui.theme.MoneyTrackerTheme
import com.example.moneytracker.ui.theme.loadAppTheme
import com.example.moneytracker.ui.theme.loadThemeMode
import com.example.moneytracker.ui.theme.saveAppTheme
import com.example.moneytracker.ui.theme.saveThemeMode

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleShareIntent(intent)
        // Crash recorder now installs app-wide in FamilyApp (covers
        // background processes too), so no per-activity install here.
        installSplashScreen()
        enableEdgeToEdge()
        setContent {
            var themeMode by remember { mutableStateOf(loadThemeMode(this@MainActivity)) }
            var appTheme by remember { mutableStateOf(loadAppTheme(this@MainActivity)) }
            // Saveable: rotation mid-splash must not replay the brand moment.
            var showSplash by rememberSaveable { mutableStateOf(true) }
            MoneyTrackerTheme(mode = themeMode, theme = appTheme) {
                val session: SessionViewModel = viewModel()
                Box(modifier = Modifier.fillMaxSize()) {
                    AuthGate(session = session) {
                        MoneyTrackerApp(
                            session = session,
                            themeMode = themeMode,
                            onThemeModeChange = {
                                themeMode = it
                                saveThemeMode(this@MainActivity, it)
                            },
                            theme = appTheme,
                            onThemeChange = {
                                appTheme = it
                                saveAppTheme(this@MainActivity, it)
                            }
                        )
                    }
                    // Animated brand moment over first content, then gone.
                    AnimatedVisibility(
                        visible = showSplash,
                        exit = fadeOut(animationSpec = tween(600))
                    ) {
                        AnimatedSplash(onFinished = { showSplash = false })
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShareIntent(intent)
    }

    // System share-sheet (v2.84): stash shared text/image for AI Buddy.
    @Suppress("DEPRECATION") // getParcelableExtra(String) works on all API levels.
    private fun handleShareIntent(intent: Intent?) {
        // M4 (v2.92): multi-photo share takes the first image — Buddy parses one.
        if (intent != null && intent.action == Intent.ACTION_SEND_MULTIPLE) {
            val streams = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
            val first = streams?.firstOrNull()
            if (first == null) return
            if ((streams?.size ?: 0) > 1) {
                Toast.makeText(this, "Taking the first photo 📷", Toast.LENGTH_SHORT).show()
            }
            SharedInbox.offer(null, first.toString())
            return
        }
        if (intent == null || intent.action != Intent.ACTION_SEND) return
        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.take(4000)
        val stream = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        if (text.isNullOrBlank() && stream == null) return
        SharedInbox.offer(text, stream?.toString())
    }
}
