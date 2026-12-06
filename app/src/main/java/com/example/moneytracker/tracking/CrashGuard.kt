// Copyright (c) 2026 Kevin D.L. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.tracking

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import com.example.moneytracker.CrashActivity
import com.example.moneytracker.sync.FamilySync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * Crash guard (v2.95): impact detection for drivers.
 *
 * Chain (ALL must hold — conservative on purpose):
 * 1. TripEngine says a trip is active (accelerometer only runs then).
 * 2. Recent GPS speed was over 30 km/h.
 * 3. Accelerometer spike over 4G sustained 100 ms+.
 * 4. A GPS fix under 5 km/h within 10 s of the spike.
 *
 * Then a 60 s countdown runs in THIS object's scope (survives the activity
 * dying) — "I'm OK" cancels it, expiry sends a crash SOS to the family.
 */
object CrashGuard {
    private const val PREFS = "crash_guard"
    private const val KEY_ON = "enabled"
    private const val KEY_MAXG = "max_g_x100"
    private const val NOTIF_ID = 4201
    const val COUNTDOWN_MS = 60_000L
    const val TEST_COUNTDOWN_MS = 10_000L
    private const val SPIKE_G = 4.0
    private const val SPIKE_MIN_MS = 100L
    private const val ARM_KMH = 30f
    private const val STOP_KMH = 5f
    private const val STOP_WINDOW_MS = 10_000L
    private const val SPEED_FRESH_MS = 30_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private data class PendingCrash(
        val lat: Double,
        val lng: Double,
        val battery: Int,
        val maxG: Float
    )

    // Countdown state — service-owned so activity death can't lose the SOS.
    private val _until = MutableStateFlow(0L)
    val countdownUntil: StateFlow<Long> = _until.asStateFlow()
    private val _test = MutableStateFlow(false)
    val testMode: StateFlow<Boolean> = _test.asStateFlow()
    private var countdownJob: Job? = null
    private var pending: PendingCrash? = null
    private var appCtx: Context? = null

    // Battery micros (v2.95): 50 Hz sampling must not touch prefs per
    // sample — in-memory gates, prefs only on real change.
    @Volatile private var memMaxG = -1f
    @Volatile private var memEnabled: Boolean? = null

    // Detection state — always under [lock].
    private val lock = Any()
    private var sensorOn = false
    private var listener: SensorEventListener? = null
    private var armedTrip = false
    private var spikeStart = 0L
    private var watchingUntil = 0L
    private var watchMaxG = 0f
    private var lastSpeedKmh = -1f
    private var lastSpeedAt = 0L

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Default ON — protection you have to opt out of, not into. */
    fun isEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ON, true)

    fun setEnabled(context: Context, on: Boolean) {
        memEnabled = on
        prefs(context).edit().putBoolean(KEY_ON, on).apply()
        if (!on) {
            setArmed(context, false)
            cancel()
        }
    }

    /** Max impact while driving, in G. Persists until reset. */
    fun maxG(context: Context): Float =
        prefs(context).getInt(KEY_MAXG, 0) / 100f

    fun resetMaxG(context: Context) {
        memMaxG = 0f
        prefs(context).edit().putInt(KEY_MAXG, 0).apply()
    }

    private fun recordMaxG(context: Context, g: Float) {
        // -1 = unloaded: seed from prefs once, then gate in memory.
        if (memMaxG < 0f) memMaxG = prefs(context).getInt(KEY_MAXG, 0) / 100f
        if (g <= memMaxG) return
        memMaxG = g
        val c = (g * 100).toInt().coerceAtLeast(0)
        val p = prefs(context)
        if (c > p.getInt(KEY_MAXG, 0)) p.edit().putInt(KEY_MAXG, c).apply()
    }

    /**
     * Service calls this every GPS batch: the accelerometer only runs
     * mid-trip (and only when enabled) to sip battery.
     */
    fun setArmed(context: Context, active: Boolean) {
        val app = context.applicationContext
        val enabled = memEnabled ?: isEnabled(app).also { memEnabled = it }
        val want = active && enabled
        synchronized(lock) {
            armedTrip = active
            if (want == sensorOn) return
            sensorOn = want
        }
        val sm = app.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        if (want) {
            val sensor = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
            val l = object : SensorEventListener {
                override fun onSensorChanged(e: SensorEvent) {
                    val g = sqrt(
                        (e.values[0] * e.values[0] + e.values[1] * e.values[1] +
                            e.values[2] * e.values[2]).toDouble()
                    ) / 9.81
                    onSample(app, g)
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
            }
            synchronized(lock) { listener = l }
            sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_GAME)
        } else {
            val l = synchronized(lock) {
                val cur = listener
                listener = null
                spikeStart = 0L
                watchingUntil = 0L
                cur
            }
            if (l != null) runCatching { sm?.unregisterListener(l) }
        }
    }

    private fun onSample(app: Context, g: Double) {
        recordMaxG(app, g.toFloat())
        val now = SystemClock.elapsedRealtime()
        synchronized(lock) {
            if (g >= SPIKE_G) {
                if (spikeStart == 0L) spikeStart = now
                if (now - spikeStart >= SPIKE_MIN_MS && watchingUntil == 0L) {
                    // Confirmed spike — open the stop-watch only if we were
                    // genuinely driving (fast + fresh fix + live trip).
                    if (armedTrip && lastSpeedKmh >= ARM_KMH &&
                        now - lastSpeedAt < SPEED_FRESH_MS
                    ) {
                        watchingUntil = now + STOP_WINDOW_MS
                        watchMaxG = g.toFloat()
                    }
                    // Re-arm the spike latch so one long shake doesn't spam.
                    spikeStart = 0L
                }
            } else {
                spikeStart = 0L
            }
            if (watchingUntil != 0L && g > watchMaxG) watchMaxG = g.toFloat()
        }
    }

    /** Service forwards every GPS batch; a slow fix inside the window fires. */
    fun onFix(
        context: Context,
        speedKmh: Float,
        tripActive: Boolean,
        lat: Double,
        lng: Double,
        battery: Int
    ) {
        val app = context.applicationContext
        val now = SystemClock.elapsedRealtime()
        var fire: PendingCrash? = null
        synchronized(lock) {
            if (speedKmh >= 0) {
                lastSpeedKmh = speedKmh
                lastSpeedAt = now
            }
            if (watchingUntil != 0L) {
                if (!tripActive || now > watchingUntil + 30_000L) {
                    // Trip ended or GPS died long ago — stand down (v1).
                    watchingUntil = 0L
                } else if (now <= watchingUntil && speedKmh >= 0 && speedKmh < STOP_KMH) {
                    fire = PendingCrash(lat, lng, battery, watchMaxG)
                    watchingUntil = 0L
                    spikeStart = 0L
                }
            }
        }
        if (fire != null) startCountdown(app, fire, test = false)
    }

    /** Test button: 10 s countdown, bannered, NEVER sends an SOS. */
    fun test(context: Context) {
        startCountdown(
            context.applicationContext,
            PendingCrash(0.0, 0.0, -1, 0f),
            test = true
        )
    }

    /** "I'm OK" — stops the timer and clears the alert. */
    fun userOk(context: Context) {
        cancel()
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(NOTIF_ID)
        }
    }

    fun cancel() {
        synchronized(lock) {
            countdownJob?.cancel()
            countdownJob = null
            pending = null
            _until.value = 0L
            _test.value = false
        }
    }

    private fun startCountdown(app: Context, crash: PendingCrash, test: Boolean) {
        synchronized(lock) {
            if (countdownJob != null) return // one countdown at a time
            appCtx = app
            pending = crash
            _test.value = test
            _until.value = System.currentTimeMillis() +
                if (test) TEST_COUNTDOWN_MS else COUNTDOWN_MS
            countdownJob = scope.launch {
                delay(if (test) TEST_COUNTDOWN_MS else COUNTDOWN_MS)
                val p: PendingCrash?
                synchronized(lock) {
                    p = pending
                    pending = null
                    countdownJob = null
                    _until.value = 0L
                }
                cancelNotif(app)
                if (!test && p != null) {
                    FamilySync.sendSos(p.lat, p.lng, p.battery, kind = "crash", maxG = p.maxG)
                }
            }
        }
        showCountdownNotif(app, test)
    }

    private fun cancelNotif(app: Context) {
        runCatching {
            val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(NOTIF_ID)
        }
    }

    private fun showCountdownNotif(app: Context, test: Boolean) {
        runCatching {
            val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(
                NotificationChannel(
                    "crash",
                    "Crash guard",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 500, 250, 500)
                }
            )
            val intent = Intent(app, CrashActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pendingIntent = PendingIntent.getActivity(
                app, 9, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val secs = (if (test) TEST_COUNTDOWN_MS else COUNTDOWN_MS) / 1000
            val notification = NotificationCompat.Builder(app, "crash")
                .setContentTitle(if (test) "🧪 Crash TEST — tap" else "🚨 Possible crash — tap!")
                .setContentText(
                    if (test) "Test mode — no SOS will be sent."
                    else "SOS sends in ${secs}s unless you cancel."
                )
                .setSmallIcon(com.example.moneytracker.R.drawable.ic_notif_pin)
                .setContentIntent(pendingIntent)
                .setFullScreenIntent(pendingIntent, true)
                .setOngoing(true)
                .setAutoCancel(false)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
            nm.notify(NOTIF_ID, notification)
        }
    }
}
