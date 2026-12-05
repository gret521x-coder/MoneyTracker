// Copyright (c) 2026 gret521x-coder. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.moneytracker.sync.FamilySync
import com.example.moneytracker.tracking.AlarmPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Full-screen wake-up alarm. A correct answer stops the siren — unless it
 * was solved suspiciously fast (under 30s), in which case: prank round.
 */
class AlarmActivity : ComponentActivity() {
    private var alarmWatch: Job? = null
    private val actScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        // Flashbang: max brightness + keep the screen on while the alarm shows.
        // Window-scoped only — the system setting is untouched and auto-restores.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply { screenBrightness = 1.0f }
        // Remote cancel / timeout / dismiss elsewhere: no live alarm left,
        // so kill the sound and close this screen by ourselves.
        alarmWatch = actScope.launch {
            FamilySync.incomingAlarm.collect { alarm ->
                if (alarm == null) {
                    runOnUiThread {
                        AlarmPlayer.stop(this@AlarmActivity, silent = true)
                        if (!isFinishing) finish()
                    }
                }
            }
        }
        val from = intent.getStringExtra("from") ?: "Family"
        val id = intent.getStringExtra("id") ?: ""
        setContent {
            MaterialTheme {
                AlarmScreen(
                    fromName = from,
                    onDismiss = {
                        AlarmPlayer.stop(this, ackId = id.ifBlank { null })
                        finish()
                    }
                )
            }
        }
    }

    override fun onDestroy() {
        alarmWatch?.cancel()
        alarmWatch = null
        actScope.cancel()
        super.onDestroy()
    }
}

@Composable
private fun AlarmScreen(fromName: String, onDismiss: () -> Unit) {
    var problem by remember { mutableStateOf(generateEasyProblem()) }
    var answerText by remember { mutableStateOf("") }
    var attempts by remember { mutableIntStateOf(0) }
    var wrong by remember { mutableStateOf(false) }
    var pranked by remember { mutableStateOf(false) }
    val startTime = remember { System.currentTimeMillis() }

    fun check() {
        val given = answerText.trim().toIntOrNull()
        if (given != null && given == problem.answer) {
            if (!pranked && System.currentTimeMillis() - startTime < 30_000L) {
                // Solved too fast — no dismissal, bonus round instead. 😈
                pranked = true
                wrong = false
                problem = generateMediumProblem()
                answerText = ""
            } else {
                onDismiss()
            }
        } else {
            attempts++
            wrong = true
            problem = if (pranked) generateMediumProblem() else generateEasyProblem()
            answerText = ""
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFB3261E))
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp)
        ) {
            Text("⏰", fontSize = 72.sp)
            Text(
                "WAKE UP!",
                fontSize = 48.sp,
                fontWeight = FontWeight.Black,
                color = Color.White,
                textAlign = TextAlign.Center
            )
            Text(
                "$fromName is waking you up",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(24.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(24.dp)
                ) {
                    if (pranked) {
                        Text(
                            "Since you answered it quickly… here's another question 😈",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFB3261E),
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(8.dp))
                    } else {
                        Text(
                            "Solve to stop the alarm:",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color(0xFFB3261E)
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    Text(
                        "${problem.text} = ?",
                        fontSize = 40.sp,
                        fontWeight = FontWeight.Black,
                        color = Color(0xFFB3261E),
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(16.dp))
                    OutlinedTextField(
                        value = answerText,
                        onValueChange = { answerText = it.filter { c -> c.isDigit() }.take(4) },
                        label = { Text("Answer") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { check() }),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { check() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFB3261E),
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(60.dp)
                    ) {
                        Text(
                            "STOP THE ALARM",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                    if (wrong) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "❌ Nope — here's a new one 😈 (attempt $attempts)",
                            color = Color(0xFFB3261E),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}
