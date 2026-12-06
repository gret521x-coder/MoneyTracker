// Copyright (c) 2026 Kevin D.L. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker

import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.moneytracker.tracking.CrashGuard
import com.example.moneytracker.ui.theme.MoneyTrackerTheme
import com.example.moneytracker.ui.theme.loadThemeMode
import kotlinx.coroutines.delay

/**
 * Crash countdown screen (v2.95): dumb display over [CrashGuard]'s
 * service-owned timer — if this activity dies, the SOS still sends.
 * "I'm OK" cancels; zero sends a crash SOS (except in test mode).
 */
class CrashActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
        )
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            MoneyTrackerTheme(mode = loadThemeMode(this)) {
                CrashScreen(onDone = { finish() })
            }
        }
    }
}

@Composable
private fun CrashScreen(onDone: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val until by CrashGuard.countdownUntil.collectAsState()
    val test by CrashGuard.testMode.collectAsState()
    val outcome by CrashGuard.outcome.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(250)
        }
    }
    val remaining = (until - now).coerceAtLeast(0L)
    val live = until > 0L && remaining > 0L

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            if (test) "🧪 CRASH TEST" else "🚨 Possible crash detected",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            if (test) "Test mode — no SOS will be sent."
            else "Stay calm. SOS sends at zero unless you cancel.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        Text(
            "${remaining / 1000}",
            fontSize = 96.sp,
            fontWeight = FontWeight.Black,
            color = if (test) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.error
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "seconds",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(32.dp))
        if (live) {
            Button(
                onClick = {
                    CrashGuard.userOk(context)
                    Toast.makeText(context, "Glad you're OK ✓", Toast.LENGTH_SHORT).show()
                    onDone()
                },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("I'M OK — CANCEL", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        } else {
            // Honest end-state (v2.96 H1): sent, queued, or cancelled.
            val endText = when {
                test -> "Test passed ✓"
                outcome == CrashGuard.Outcome.SENT -> "SOS sent to family ✓"
                outcome == CrashGuard.Outcome.QUEUED -> "No signal — SOS queued"
                else -> "Cancelled — no SOS sent"
            }
            Text(
                endText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) {
                Text("Close")
            }
        }
    }
}
