// Copyright (c) 2026 Kevin D.L. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.tracking

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.location.Location
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.TriggerEvent
import android.hardware.TriggerEventListener
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.moneytracker.sync.FamilySync
import com.example.moneytracker.sync.Place
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Shares this phone's location with the family while enabled.
 * Runs as a foreground service (with notification) so updates keep
 * flowing when the app is in the background.
 *
 * Two tracking profiles, switched automatically by motion state:
 * - ECO (still): every 30 s / 25 m, balanced power, no batching.
 * - LIVE (driving/walking/…): every ~5 s, high accuracy, NO displacement
 *   gate so red lights still report (speed ~0 + fresh timestamp = stopped).
 * An active trip pins LIVE until it ends — stopping never drops to ECO.
 * GPS speed/activity fallback keeps motion + Driving visible when activity
 * recognition is silent (denied / slow / dead).
 */
class LocationShareService : Service() {

    companion object {
        private const val CHANNEL_ID = "location_sharing"
        private const val NOTIF_ID = 1001
        private const val ACTION_PROFILE = "com.example.moneytracker.action.PROFILE"
        private const val ACTION_SLEEP = "com.example.moneytracker.action.SLEEP_NOW"
        private const val ACTION_WAKE = "com.example.moneytracker.action.WAKE_NOW"
        private const val EXTRA_MOVING = "moving"
        // Saver mode (v2.95): stillness budget + GPS standstill bar.
        private const val SAVER_STILL_MS = 7 * 60 * 1000L
        private const val SAVER_STILL_MPS = 0.8f
        // Blip budget (v2.95): right after a wake, 2 still minutes re-sleep
        // (the motion was a vibration, not a journey). Any real motion
        // restores the full 7 min budget.
        private const val SAVER_BLIP_MS = 2 * 60 * 1000L
        // Still-freeze (v2.95): a known standstill publishes at most every
        // 5 min — identical coords every 30 s is pure radio waste.
        private const val STILL_FREEZE_MS = 5 * 60 * 1000L
        private const val LEDGER_PREFS = "tracker_ledger"

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, LocationShareService::class.java)
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, LocationShareService::class.java))
        }

        /** Switch between eco tracking (still) and live tracking (moving). */
        fun applyProfile(context: Context, moving: Boolean) {
            val intent = Intent(context, LocationShareService::class.java)
                .setAction(ACTION_PROFILE)
                .putExtra(EXTRA_MOVING, moving)
            ContextCompat.startForegroundService(context, intent)
        }

        /** Manual saver button: sleep now (guards may refuse with a toast). */
        fun sleepNow(context: Context) {
            val intent = Intent(context, LocationShareService::class.java)
                .setAction(ACTION_SLEEP)
            ContextCompat.startForegroundService(context, intent)
        }

        /** Manual saver button: wake now (silent no-op when already awake). */
        fun wakeNow(context: Context) {
            val intent = Intent(context, LocationShareService::class.java)
                .setAction(ACTION_WAKE)
            ContextCompat.startForegroundService(context, intent)
        }

        /** Tracker ledger for settings: (liveMs, ecoMs, sleepMs) today. */
        fun readLedger(context: Context): Triple<Long, Long, Long> = runCatching {
            val p = context.getSharedPreferences(LEDGER_PREFS, Context.MODE_PRIVATE)
            if (p.getLong("day", -1L) != System.currentTimeMillis() / 86_400_000L) {
                Triple(0L, 0L, 0L)
            } else {
                Triple(p.getLong("live", 0L), p.getLong("eco", 0L), p.getLong("sleep", 0L))
            }
        }.getOrDefault(Triple(0L, 0L, 0L))
    }

    private val scopeJob = SupervisorJob()
    private val scope = CoroutineScope(scopeJob + Dispatchers.IO)
    private data class Fix(val lat: Double, val lng: Double, val time: Long)
    private var lastFix: Fix? = null

    /** Last published pin (v2.77 filters) — survives across callbacks. */
    private var lastPin: Fix? = null

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            // Fused batches under max-delay: feed EVERY fix through the trip
            // engine in order, publish only the freshest.
            val fixes = result.locations.ifEmpty { listOfNotNull(result.lastLocation) }
            if (fixes.isEmpty()) return
            scope.launch {
                val svc = this@LocationShareService
                val battery = FamilySync.deviceBattery(svc)
                var speed = -1f
                var accuracy = -1f
                for (fix in fixes) {
                    val acc = if (fix.hasAccuracy()) fix.accuracy else -1f
                    var spd = if (fix.hasSpeed()) fix.speed else -1f
                    if (spd < 0) {
                        // Fix carries no speed (common on balanced-power fixes):
                        // derive it from the previous fix.
                        val prev = lastFix
                        if (prev != null) {
                            val dt = (fix.time - prev.time) / 1000f
                            if (dt in 2f..300f) {
                                val r = FloatArray(1)
                                Location.distanceBetween(
                                    prev.lat, prev.lng, fix.latitude, fix.longitude, r
                                )
                                val computed = r[0] / dt
                                if (computed in 0f..90f) spd = computed
                            }
                        }
                    }
                    lastFix = Fix(fix.latitude, fix.longitude, fix.time)
                    speed = spd
                    accuracy = acc
                    TripEngine.onFix(svc, fix.latitude, fix.longitude, fix.time, spd, acc)?.let { trip ->
                        FamilySync.saveTrip(trip)
                        if (trip.distanceM >= 1000) {
                            FamilySync.publishDriveEvent(
                                "finished",
                                trip.endLat, trip.endLng,
                                trip.distanceM, (trip.endAt - trip.startAt) / 1000L, trip.maxKmh
                            )
                        }
                    }
                }
                val loc = fixes.last()
                // Crash guard (v2.95): feed GPS to the impact state machine.
                // The accelerometer only runs mid-trip to sip battery.
                val tripOn = TripEngine.isActive()
                // NOTE: `this` here is the launch CoroutineScope, not the
                // service — pass the captured service reference instead.
                CrashGuard.setArmed(svc, tripOn)
                if (tripOn) {
                    CrashGuard.onFix(applicationContext, speed * 3.6f, true, loc.latitude, loc.longitude, battery)
                }
                // Saver stillness (v2.95): one predicate feeds the sleep
                // vote AND the still-freeze publish gate below. Unknown
                // speed (-1) never counts — only a KNOWN standstill.
                val stillBatch = speed in 0f..SAVER_STILL_MPS &&
                    !movingProfile &&
                    !TripEngine.isActive() &&
                    CrashGuard.countdownUntil.value <= System.currentTimeMillis()
                this@LocationShareService.noteStillBatch(stillBatch)
                lastBatchSpeed = speed
                // Pin filters (v2.77): the family sees pinLat/pinLng, never
                // raw fixes — kills visible jumping while stationary.
                // Trips/geofence above already used raw fixes (own guards).
                var pinLat = loc.latitude
                var pinLng = loc.longitude
                val pinAcc = if (loc.hasAccuracy()) loc.accuracy else Float.MAX_VALUE
                if (pinAcc <= 50f) {
                    // Impossible-jump clamp: jumps needing 300+ km/h aren't real.
                    lastPin?.let { prev ->
                        val r = FloatArray(1)
                        Location.distanceBetween(prev.lat, prev.lng, pinLat, pinLng, r)
                        val dtS = ((loc.time - prev.time) / 1000f).coerceAtLeast(1f)
                        if (r[0] / dtS > 300_000f / 3600f) {
                            pinLat = prev.lat
                            pinLng = prev.lng
                        }
                    }
                    // Snap-to-place: inside a circle with a poor fix, rest
                    // at center. Good GPS (<=25 m) still shows real movement.
                    if (pinAcc > 25f) {
                        placesCache.firstOrNull { p ->
                            val rr = FloatArray(1)
                            Location.distanceBetween(pinLat, pinLng, p.lat, p.lng, rr)
                            rr[0] <= p.radius
                        }?.let { pinLat = it.lat; pinLng = it.lng }
                    }
                    lastPin = Fix(pinLat, pinLng, loc.time)
                } else {
                    // Poor fix: hold the last pin (raw if we never had one).
                    lastPin?.let { pinLat = it.lat; pinLng = it.lng }
                }
                // Speed-is-truth: GPS speed overrides AR (AR lags 30-90 s on
                // transitions and often reports confident "still" mid-drive).
                // Bands (v2.75): 8+ driving, 1-5 walking, 5-8 defers to AR
                // (jog/cycle/run territory — only AR knows the difference).
                // Vetoes: fresh bike/run claims veto driving; a fresh
                // confident still vetoes walking (couch GPS drift must not
                // relabel a stationary phone) — but never vetoes driving.
                val kmh = speed * 3.6f
                val inferred: String? = when {
                    speed < 0 -> null
                    kmh >= 8 ->
                        if (FamilySync.arClaimsHumanPower()) null else "driving"
                    kmh >= 1 && kmh <= 5 ->
                        if (FamilySync.arClaimsHumanPower() || FamilySync.arClaimsStill()) null
                        else "walking"
                    FamilySync.isActivitySilent() -> "still"
                    else -> null
                }
                if (TripEngine.isActive()) {
                    // Mid-trip: pin LIVE even at red lights — speed ~0 must
                    // never drop to ECO, or the pin freezes when watched.
                    FamilySync.setMoving(svc, true, immediate = true)
                } else if (inferred == "driving") {
                    // Fast GPS movement always deserves LIVE tracking, now.
                    FamilySync.setMoving(svc, true, immediate = true)
                } else if (inferred != null) {
                    FamilySync.setMoving(svc, inferred != "still")
                }
                if (speed >= 0 && speed * 3.6f >= 100) {
                    // Speed guardian: one overspeed ping per 5 min.
                    val lastOver = geoPrefs().getLong("last_overspeed_at", 0L)
                    if (loc.time - lastOver > 5 * 60_000L) {
                        geoPrefs().edit().putLong("last_overspeed_at", loc.time).apply()
                        FamilySync.publishDriveEvent("overspeed", kmh = (speed * 3.6f).toInt())
                    }
                }
                // Still-freeze (v2.95): a known standstill publishes at
                // most every 5 min. The pin stays honest ("Still · x min
                // ago"); arrivals still compute locally every batch, and an
                // edge crossing forces a fresh publish right below.
                val nowMs = System.currentTimeMillis()
                val frozen = stillBatch && lastPublishAt != 0L &&
                    nowMs - lastPublishAt < STILL_FREEZE_MS
                if (!frozen) {
                    FamilySync.publishLocation(pinLat, pinLng, battery, speed, inferred, accuracy)
                    lastPublishAt = nowMs
                }
                // Fence follows the filtered pin (v2.80): what the family
                // sees crossing the edge is exactly what fires arrived/left.
                val edgeFired = checkArrivals(pinLat, pinLng)
                if (edgeFired && frozen) {
                    // Drift nudged the pin across an edge mid-freeze: the
                    // arrival event fired, so the pin must match it now.
                    FamilySync.publishLocation(pinLat, pinLng, battery, speed, inferred, accuracy)
                    lastPublishAt = System.currentTimeMillis()
                }
                checkBatteryAlert(battery)
            }
        }
    }

    private fun geoPrefs() = getSharedPreferences("geo_fence", Context.MODE_PRIVATE)

    /** Consecutive outside readings per place — exits need 2 to fire. */
    private val exitVotes = mutableMapOf<String, Int>()

    /** Consecutive inside readings per place — entries need 2 to fire (v2.76). */
    private val enterVotes = mutableMapOf<String, Int>()

    /**
     * Publisher-side geofence: arriving at a saved place alerts the family.
     * Returns true when an edge fired (still-freeze forces a publish then).
     */
    private fun checkArrivals(lat: Double, lng: Double): Boolean {
        if (placesCache.isEmpty()) return false
        val results = FloatArray(1)
        // Edge-triggered both ways (v2.80): the pin crossing the circle
        // edge IS the event. Both directions need 2 consecutive fixes so
        // one drifty blip can't spam — the pin filters upstream (accuracy
        // gate + jump clamp) do the rest. No distance band, ever.
        val distById = placesCache.associate { place ->
            Location.distanceBetween(lat, lng, place.lat, place.lng, results)
            place.id to results[0].toDouble()
        }
        val rawInside = distById.filter { (id, d) ->
            d <= (placesCache.find { it.id == id }?.radius ?: 0)
        }.keys
        rawInside.forEach { exitVotes.remove(it) }
        // Enter debounce (v2.76): mirror of exits — a single inside blip
        // (edge drift) must not fire "arrived". Inside = silent, always.
        val confirmed = rawInside.filter { id ->
            if (id in insideNow) {
                enterVotes.remove(id)
                true
            } else {
                val votes = (enterVotes[id] ?: 0) + 1
                if (votes >= 2) {
                    enterVotes.remove(id)
                    true
                } else {
                    enterVotes[id] = votes
                    false
                }
            }
        }.toMutableSet()
        (distById.keys - rawInside).forEach { enterVotes.remove(it) }
        // Exits: outside the true fence 2 fixes running = left. The pin
        // filters already hold drift still, so no band is needed.
        for (id in insideNow - rawInside) {
            val votes = (exitVotes[id] ?: 0) + 1
            if (votes < 2) {
                exitVotes[id] = votes
                confirmed.add(id) // First outside blip: hold the exit.
            } else {
                exitVotes.remove(id)
            }
        }
        val inside = confirmed
        val entered = inside - insideNow
        val exited = insideNow - inside
        if (entered.isNotEmpty() || exited.isNotEmpty()) {
            insideNow = inside.toMutableSet()
            geoPrefs().edit().putStringSet("inside", insideNow).apply()
            scope.launch {
                entered.forEach { id ->
                    placesCache.find { it.id == id }?.let { FamilySync.publishArrival(it.id, it.name, "arrived") }
                }
                exited.forEach { id ->
                    placesCache.find { it.id == id }?.let { FamilySync.publishArrival(it.id, it.name, "left") }
                }
            }
        } else if (inside != insideNow) {
            insideNow = inside.toMutableSet()
            geoPrefs().edit().putStringSet("inside", insideNow).apply()
        }
        return entered.isNotEmpty() || exited.isNotEmpty()
    }

    /** Alert the family once each at 15/10/5% battery; re-arms above 20%. */
    private fun checkBatteryAlert(battery: Int) {
        if (battery < 0) return
        val p = geoPrefs()
        val armed = p.getInt("batt_armed", 100)
        if (battery > 20) {
            if (armed != 100) p.edit().putInt("batt_armed", 100).apply()
            return
        }
        // Lowest rung crossed: 8% must fire the 10% alert, not re-fire 15%.
        val hit = listOf(15, 10, 5).filter { battery <= it }.minOrNull() ?: return
        if (hit < armed) {
            p.edit().putInt("batt_armed", hit).apply()
            scope.launch { FamilySync.publishBatteryAlert(battery) }
        }
    }

    private var movingProfile = false
    // Saver mode (v2.95): sleep state. Trigger + sensor die with the
    // process; the pref tells a revival it died mid-sleep (→ wake clean).
    private var saverAsleep = false
    private var saverTrigger: TriggerEventListener? = null
    private var saverSensor: Sensor? = null
    private var stillSinceElapsed = 0L
    private var stillBudgetMs = SAVER_STILL_MS
    private var lastPublishAt = 0L
    private var lastBatchSpeed = -1f
    // Tracker ledger (v2.95): field proof of the battery fix — time per
    // state per day, shown in Account settings.
    private var ledgerState = ""
    private var ledgerStamp = 0L
    private var placesCache: List<Place> = emptyList()
    private var insideNow: MutableSet<String> = mutableSetOf()
    private var collectingPlaces = false
    private var collectingAlarms = false

    override fun onCreate() {
        super.onCreate()
        AlarmPlayer.recoverUnrestoredVolume(this)
        TripEngine.restore(this)
        // Crashed countdown (v2.96 H2): resume a timer that died with the
        // process — a no-op without a persisted timer.
        CrashGuard.resumeCountdown(this)
        TripEngine.onTripStarted = { lat, lng, _ ->
            scope.launch {
                FamilySync.publishDriveEvent("started", lat, lng)
            }
        }
        insideNow = geoPrefs().getStringSet("inside", emptySet())?.toMutableSet() ?: mutableSetOf()
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Family location sharing",
                NotificationManager.IMPORTANCE_LOW
            )
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_PROFILE) {
            movingProfile = intent.getBooleanExtra(EXTRA_MOVING, false)
        }
        // Queued crash SOS (v2.96 H1): retry on every service start —
        // cheap no-op when the queue is empty.
        CrashGuard.retryQueued(this)
        // Manual saver button (v2.95): explicit sleep/wake from my member
        // card. Sleep guards refuse mid-trip / mid-countdown / mid-LIVE.
        if (intent?.action == ACTION_SLEEP) {
            handleSleepNow()
        } else if (intent?.action == ACTION_WAKE) {
            if (saverAsleep) {
                wakeIntoLive()
                toast("Waking up — LIVE")
            }
        }
        // Saver wake (v2.95): a LIVE profile while asleep (motion trigger
        // → setMoving → applyProfile) wakes; a stale asleep flag with no
        // live trigger (process death, first start) wakes too. An ECO
        // refresh on a live sleeping service stays asleep.
        if (saverAsleep && intent?.action == ACTION_PROFILE && movingProfile) {
            wakeSaver()
        } else if (saverPrefs().getBoolean("asleep", false) && saverTrigger == null) {
            wakeSaver()
        }
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
        runCatching {
            FamilySync.init(application as Application)
            FamilySync.start()
            // Re-arm on EVERY start: reboot/START_STICKY/task-swipe revivals
            // come through here, and activity requests die with the process.
            // Mid-sleep ECO refresh skips this — saver means ALL stops.
            if (!saverAsleep) FamilySync.ensureActivityUpdates(this)
        }
        if (!collectingPlaces) {
            collectingPlaces = true
            scope.launch { FamilySync.places.collect { placesCache = it } }
        }
        if (!collectingAlarms) {
            collectingAlarms = true
            scope.launch {
                FamilySync.incomingAlarm.collect { alarm ->
                    if (alarm != null) {
                        AlarmPlayer.start(this@LocationShareService, alarm.id, alarm.fromName, alarm.sound, alarm.force)
                    } else {
                        // Alarm doc gone (sender stopped it / timeout) — kill any sound.
                        AlarmPlayer.stop(this@LocationShareService, silent = true)
                    }
                }
            }
        }
        // Mid-sleep ECO refresh: stay asleep (wake paths above already
        // cleared the flag when GPS is actually wanted).
        if (!saverAsleep) startUpdates()
        ledgerNote()
        return START_STICKY
    }

    private fun buildNotification(): Notification {
        val text = if (saverAsleep) {
            "Saver on — resting while you're still. Motion wakes it."
        } else if (movingProfile) {
            "Live tracking while you move — turn off anytime in the Family tab."
        } else {
            "Your family can see where you are. Turn off anytime in the Family tab."
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Sharing location with family")
            .setContentText(text)
            .setSmallIcon(com.example.moneytracker.R.drawable.ic_notif_pin)
            .setOngoing(true)
            .build()
    }

    private fun startUpdates() {
        runCatching {
            LocationServices.getFusedLocationProviderClient(this)
                .removeLocationUpdates(callback)
        }
        val request = if (movingProfile) {
            LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5_000L)
                .setMinUpdateIntervalMillis(3_000L)
                .setMinUpdateDistanceMeters(0f)
                .setMaxUpdateDelayMillis(10_000L)
                .build()
        } else {
            // 30 s cadence, no batching: the first motion fix arrives fast
            // enough for speed-is-truth to flip the label in ~30 s worst
            // case, while still sipping battery when truly stationary.
            LocationRequest.Builder(
                Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                30 * 1000L
            ).setMinUpdateDistanceMeters(25f)
                .setMaxUpdateDelayMillis(30 * 1000L)
                .build()
        }
        try {
            LocationServices.getFusedLocationProviderClient(this)
                .requestLocationUpdates(request, callback, Looper.getMainLooper())
        } catch (_: SecurityException) {
            // Permission revoked while running: turn sharing off cleanly.
            FamilySync.setSharing(this, false)
        }
    }

    // ---------- saver mode (v2.95) ----------
    //
    // 7 straight still minutes → GPS off, activity sensing off, family pin
    // gets the 🌱 tag. A one-shot significant-motion trigger (near-zero
    // power, wake-up capable) restarts everything within seconds of moving.
    // Sleep never survives a dead process: any revival wakes clean and
    // stillness re-accumulates from zero, so a stuck flag can't freeze a
    // pin forever. Opening the app does NOT wake — the pin is already
    // correct (no motion happened or the trigger would have fired).

    private fun saverPrefs() = getSharedPreferences("saver_mode", Context.MODE_PRIVATE)

    /**
     * One GPS batch votes still-or-not; a full budget of straight still
     * minutes sleeps. Any real motion restores the full 7 min budget.
     */
    private fun noteStillBatch(still: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (!still || saverAsleep) {
            stillSinceElapsed = now
            stillBudgetMs = SAVER_STILL_MS
            return
        }
        if (stillSinceElapsed == 0L) stillSinceElapsed = now
        if (now - stillSinceElapsed >= stillBudgetMs) enterSaver()
    }

    /** Everything stops: GPS off, activity sensing off, motion trigger on. */
    private fun enterSaver(): Boolean {
        if (saverAsleep) return false
        val sm = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val motion = sm?.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION)
        // No wake-up path on this device → stay on ECO, never sleep blind.
        if (sm == null || motion == null) {
            stillSinceElapsed = SystemClock.elapsedRealtime()
            return false
        }
        val listener = object : TriggerEventListener() {
            override fun onTrigger(event: TriggerEvent?) {
                // Binder thread: hop to the service scope for the wake.
                scope.launch { wakeIntoLive() }
            }
        }
        if (!sm.requestTriggerSensor(listener, motion)) {
            stillSinceElapsed = SystemClock.elapsedRealtime()
            return false
        }
        saverTrigger = listener
        saverSensor = motion
        saverAsleep = true
        saverPrefs().edit().putBoolean("asleep", true).apply()
        stillSinceElapsed = 0L
        runCatching {
            LocationServices.getFusedLocationProviderClient(this)
                .removeLocationUpdates(callback)
        }
        FamilySync.pauseActivityUpdates(this)
        CrashGuard.setArmed(this, false)
        refreshNotif()
        scope.launch { FamilySync.publishSaver(true) }
        ledgerNote()
        return true
    }

    /** Manual sleep button: sleep now unless a guard refuses (with a toast). */
    private fun handleSleepNow() {
        // Already asleep: silent no-op (double-taps through cloud lag).
        if (saverAsleep) return
        val countdownLive = CrashGuard.countdownUntil.value > System.currentTimeMillis()
        when {
            TripEngine.isActive() -> toast("Can't sleep mid-trip")
            countdownLive -> toast("Can't sleep during crash countdown")
            // LIVE profile but GPS-proven still (v2.96 L2): AR is just
            // lagging behind — allow the sleep. Unknown speed stays strict.
            movingProfile && lastBatchSpeed !in 0f..SAVER_STILL_MPS ->
                toast("Can't sleep while moving — stop first")
            else -> if (enterSaver()) toast("Saver on") else toast("No motion sensor — can't sleep")
        }
    }

    private fun toast(msg: String) {
        runCatching { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() }
    }

    /**
     * Wake path: motion trigger or manual button — everything back on,
     * straight into LIVE. Silent (callers own any toast).
     */
    private fun wakeIntoLive() {
        if (!saverAsleep) return
        movingProfile = true
        wakeSaver()
        // Converge the shared flag (idempotent if AR already flipped it);
        // its profile push re-runs our start path harmlessly.
        FamilySync.setMoving(applicationContext, true, immediate = true)
        FamilySync.ensureActivityUpdates(this)
        startUpdates()
        refreshNotif()
    }

    /**
     * Clears the sleep state (trigger, flags, cloud tag). The caller owns
     * restarting GPS/AR — onStartCommand's normal flow or wakeIntoLive.
     */
    private fun wakeSaver() {
        val sm = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val t = saverTrigger
        val sn = saverSensor
        if (sm != null && t != null && sn != null) {
            runCatching { sm.cancelTriggerSensor(t, sn) }
        }
        saverTrigger = null
        saverSensor = null
        val wasAsleep = saverAsleep
        saverAsleep = false
        saverPrefs().edit().putBoolean("asleep", false).apply()
        stillSinceElapsed = SystemClock.elapsedRealtime()
        // Blip budget: re-sleep fast if the wake was a vibration, not a
        // journey — and force a fresh pin publish on the next batch.
        stillBudgetMs = SAVER_BLIP_MS
        lastPublishAt = 0L
        if (wasAsleep) scope.launch { FamilySync.publishSaver(false) }
        ledgerNote()
    }

    private fun refreshNotif() {
        runCatching {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(NOTIF_ID, buildNotification())
        }
    }

    /**
     * Tracker ledger (v2.95): credits elapsed time to the previous state's
     * bucket (LIVE/ECO/SLEEP) per day. Called on every transition; steady
     * states credit at the next transition, so a process death loses at
     * most one segment — directional field proof, not billing.
     */
    private fun ledgerNote() {
        runCatching {
            val now = SystemClock.elapsedRealtime()
            val cur = if (saverAsleep) "sleep" else if (movingProfile) "live" else "eco"
            val p = getSharedPreferences(LEDGER_PREFS, Context.MODE_PRIVATE)
            val day = System.currentTimeMillis() / 86_400_000L
            if (p.getLong("day", -1L) != day) {
                p.edit().clear().putLong("day", day).apply()
            }
            if (ledgerStamp != 0L) {
                val dt = (now - ledgerStamp).coerceAtLeast(0L)
                val key = ledgerState.ifEmpty { cur }
                p.edit().putLong(key, p.getLong(key, 0L) + dt).apply()
            }
            ledgerState = cur
            ledgerStamp = now
        }
    }

    override fun onDestroy() {
        ledgerNote()
        scopeJob.cancel()
        TripEngine.onTripStarted = null
        // Saver dies with the service: cancel the wake trigger so a dead
        // service never wakes; the cloud flag clears in setSharing(false).
        runCatching {
            val sm = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            val t = saverTrigger
            val sn = saverSensor
            if (sm != null && t != null && sn != null) sm.cancelTriggerSensor(t, sn)
        }
        saverTrigger = null
        saverSensor = null
        saverAsleep = false
        saverPrefs().edit().putBoolean("asleep", false).apply()
        // Countdown lives in CrashGuard's own scope, so a dead service
        // can't lose a pending SOS — only the sensor stands down here.
        CrashGuard.setArmed(this, false)
        runCatching {
            LocationServices.getFusedLocationProviderClient(this)
                .removeLocationUpdates(callback)
        }
        super.onDestroy()
    }

    /**
     * Swiped from recents: resurrect immediately so alarms + tracking live
     * on. Best-effort (newer Androids may refuse a background FGS start —
     * then START_STICKY + locking the app in recents still cover it).
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        runCatching {
            if (FamilySync.sharingEnabled.value) {
                ContextCompat.startForegroundService(
                    applicationContext,
                    Intent(applicationContext, LocationShareService::class.java)
                )
            }
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
