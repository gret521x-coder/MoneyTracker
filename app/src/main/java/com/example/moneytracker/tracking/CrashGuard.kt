// Copyright (c) 2026 Kevin D.L. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.tracking

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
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
 * 4. A GPS fix under 5 km/h within 10 s of the spike — or 15 s of GPS
 *    silence while watching (tunnel gap, v2.96: fires on last-known).
 *
 * SOS delivery (v2.96 H1/H2): the queue + timer persist to prefs, so a
 * dead process or dead zone can't lose the SOS — revival resumes the
 * timer, app/service starts retry the queue.
 * Then a 60 s countdown runs in THIS object's scope (survives the activity
 * dying) — "I'm OK" cancels it, expiry sends a crash SOS to the family.
 */
object CrashGuard {
    private const val PREFS = "crash_guard"
    private const val KEY_ON = "enabled"
    private const val KEY_MAXG = "max_g_x100"
    private const val KEY_Q_LAT = "q_lat_bits"
    private const val KEY_Q_LNG = "q_lng_bits"
    private const val KEY_Q_BATT = "q_batt"
    private const val KEY_Q_GX100 = "q_g_x100"
    private const val KEY_Q_AT = "q_at"
    private const val KEY_CD_UNTIL = "cd_until"
    private const val NOTIF_ID = 4201
    // Queued SOS older than this is stale (matches the 2 h SOS freshness).
    private const val QUEUE_FRESH_MS = 2 * 60 * 60 * 1000L
    // Tunnel gap (v2.96 M2): watching + GPS silence fires on last-known.
    private const val GPS_SILENCE_MS = 15_000L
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
    /** Honest end-state for the countdown screen (v2.96 H1). */
    enum class Outcome { NONE, SENT, QUEUED, CANCELLED }
    private val _outcome = MutableStateFlow(Outcome.NONE)
    val outcome: StateFlow<Outcome> = _outcome.asStateFlow()
    private var retrying = false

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
    private var lastFixAt = 0L
    private var lastFixLat = 0.0
    private var lastFixLng = 0.0
    private var lastFixBatt = -1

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
        var fire: PendingCrash? = null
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
            // Tunnel gap (v2.96 M2): watching + GPS silence fires on the
            // last-known fix instead of standing down with no SOS.
            if (watchingUntil != 0L && armedTrip && lastFixAt != 0L &&
                now - lastFixAt > GPS_SILENCE_MS
            ) {
                fire = PendingCrash(lastFixLat, lastFixLng, lastFixBatt, watchMaxG)
                watchingUntil = 0L
                spikeStart = 0L
            }
        }
        if (fire != null) startCountdown(app, fire, test = false)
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
            // Last-known fix (v2.96 M2): the silence trigger fires on this.
            lastFixAt = now
            lastFixLat = lat
            lastFixLng = lng
            lastFixBatt = battery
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

    /** "I'm OK" — stops the timer, clears queue + alert. Nothing is sent. */
    fun userOk(context: Context) {
        cancel(context.applicationContext)
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(NOTIF_ID)
        }
    }

    fun cancel(app: Context? = null) {
        synchronized(lock) {
            countdownJob?.cancel()
            countdownJob = null
            pending = null
            _until.value = 0L
            _test.value = false
            _outcome.value = Outcome.CANCELLED
        }
        // Clear persisted timer + queued SOS (v2.96 H1/H2).
        (app ?: appCtx)?.let {
            clearQueuePrefs(it)
            clearCdPref(it)
        }
    }

    private fun startCountdown(
        app: Context,
        crash: PendingCrash,
        test: Boolean,
        remainMs: Long = -1L
    ) {
        synchronized(lock) {
            if (countdownJob != null) return // one countdown at a time
            val total = if (remainMs > 0) remainMs
            else if (test) TEST_COUNTDOWN_MS else COUNTDOWN_MS
            appCtx = app
            pending = crash
            _test.value = test
            _outcome.value = Outcome.NONE
            _until.value = System.currentTimeMillis() + total
            if (!test) {
                // Persist first (v2.96 H1/H2): process death can no longer
                // lose the timer or the SOS.
                writeQueuePrefs(app, crash)
                prefs(app).edit().putLong(KEY_CD_UNTIL, _until.value).apply()
            }
            countdownJob = scope.launch {
                // Audible ticks (v2.96 M1): vibration alone is too easy to
                // miss — beeps give a conscious user the chance to cancel.
                beepCountdown(total)
                val p: PendingCrash?
                synchronized(lock) {
                    p = pending
                    pending = null
                    countdownJob = null
                    _until.value = 0L
                    // NOTE: _test stays — the screen reads it for "Test passed".
                }
                clearCdPref(app)
                cancelNotif(app)
                if (!test && p != null) {
                    attemptSend(app, p)
                }
            }
        }
        showCountdownNotif(app, test)
    }

    /**
     * SOS send with honest outcome (v2.96 H1): success clears the queue,
     * failure keeps it for [retryQueued] and reports QUEUED.
     */
    private suspend fun attemptSend(app: Context, q: PendingCrash): Boolean {
        val ok = runCatching {
            FamilySync.sendSos(q.lat, q.lng, q.battery, kind = "crash", maxG = q.maxG)
        }.getOrDefault(false)
        if (ok) clearQueuePrefs(app)
        synchronized(lock) {
            _outcome.value = if (ok) Outcome.SENT else Outcome.QUEUED
        }
        return ok
    }

    /**
     * Retry a queued SOS (v2.96 H1): cheap no-op when the queue is empty
     * or stale. Called on service starts + app opens. Single-flight.
     */
    fun retryQueued(app: Context) {
        synchronized(lock) {
            if (retrying) return
            retrying = true
        }
        scope.launch {
            try {
                readQueue(app.applicationContext)?.let { attemptSend(app.applicationContext, it) }
            } finally {
                synchronized(lock) { retrying = false }
            }
        }
    }

    /**
     * Restart a countdown that died with the process (v2.96 H2). Called
     * from the service's onCreate; a no-op without a persisted timer.
     */
    fun resumeCountdown(app: Context) {
        val ctx = app.applicationContext
        val q = readQueue(ctx) ?: return
        val until = prefs(ctx).getLong(KEY_CD_UNTIL, 0L)
        if (until > System.currentTimeMillis()) {
            startCountdown(ctx, q, test = false, remainMs = until - System.currentTimeMillis())
        } else {
            // Died at/after expiry: skip the timer, send now.
            clearCdPref(ctx)
            scope.launch { attemptSend(ctx, q) }
        }
    }

    /** Queued SOS, or null when empty/stale (stale clears itself). */
    private fun readQueue(app: Context): PendingCrash? {
        val p = prefs(app)
        val at = p.getLong(KEY_Q_AT, 0L)
        if (at == 0L) return null
        if (System.currentTimeMillis() - at > QUEUE_FRESH_MS) {
            clearQueuePrefs(app)
            return null
        }
        return PendingCrash(
            lat = Double.fromBits(p.getLong(KEY_Q_LAT, 0L)),
            lng = Double.fromBits(p.getLong(KEY_Q_LNG, 0L)),
            battery = p.getInt(KEY_Q_BATT, -1),
            maxG = p.getInt(KEY_Q_GX100, 0) / 100f
        )
    }

    private fun writeQueuePrefs(app: Context, q: PendingCrash) {
        prefs(app).edit()
            .putLong(KEY_Q_LAT, q.lat.toBits())
            .putLong(KEY_Q_LNG, q.lng.toBits())
            .putInt(KEY_Q_BATT, q.battery)
            .putInt(KEY_Q_GX100, (q.maxG * 100).toInt().coerceAtLeast(0))
            .putLong(KEY_Q_AT, System.currentTimeMillis())
            .apply()
    }

    private fun clearQueuePrefs(app: Context) {
        prefs(app).edit()
            .remove(KEY_Q_LAT).remove(KEY_Q_LNG).remove(KEY_Q_BATT)
            .remove(KEY_Q_GX100).remove(KEY_Q_AT).apply()
    }

    private fun clearCdPref(app: Context) {
        prefs(app).edit().remove(KEY_CD_UNTIL).apply()
    }

    /**
     * Alarm-stream pips for the countdown window (v2.96 M1): audible in
     * vibrate mode + through DND, like a morning alarm. Cancel-safe.
     */
    private suspend fun beepCountdown(totalMs: Long) {
        val tone = runCatching {
            ToneGenerator(AudioManager.STREAM_ALARM, 80)
        }.getOrNull()
        if (tone == null) {
            delay(totalMs)
            return
        }
        try {
            val end = SystemClock.elapsedRealtime() + totalMs
            while (true) {
                val left = end - SystemClock.elapsedRealtime()
                if (left <= 0) break
                runCatching {
                    if (left <= 10_000L) {
                        tone.startTone(ToneGenerator.TONE_PROP_ACK, 150)
                        delay(250)
                        tone.startTone(ToneGenerator.TONE_PROP_ACK, 150)
                    } else {
                        tone.startTone(ToneGenerator.TONE_PROP_ACK, 150)
                    }
                }
                delay(1000L)
            }
        } finally {
            runCatching { tone.release() }
        }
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
