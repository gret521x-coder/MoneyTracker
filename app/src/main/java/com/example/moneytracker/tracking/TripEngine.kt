// Copyright (c) 2026 Kevin D.L. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.tracking

import android.content.Context
import android.location.Location
import com.example.moneytracker.sync.Trip
import com.example.moneytracker.sync.TripPoint
import kotlin.math.roundToInt

/**
 * Fully-automatic trip recorder: feeds on the background location stream and
 * detects drives with zero taps. (Deliberately driving-only in v1: anything
 * slower than 8 km/h never starts a trip, so GPS drift can't fake one.)
 *
 * - Trip STARTS after 2 consecutive fixes at 8+ km/h (GPS drift can't fake
 *   sustained speed, so parked phones never start trips) — or a single fix
 *   at 15+ km/h, which drift can't fake either.
 * - Trip ENDS after 3+ min below 3 km/h (red lights don't end trips).
 * - Blind fixes (accuracy > 100 m, no speed) count as STOPPED while
 *   recording (v2.95): GPS can't prove motion in a garage/tunnel, so the
 *   trip ends instead of sticking forever — a stuck trip pins LIVE GPS +
 *   the crash sensor and blocks saver sleep. A tunnel just splits one
 *   drive into two segments.
 * - Absolute 12 h cap (v2.95): backstop against any other stuck path. A
 *   real drive segments at every 3-min stop anyway, so the cap only ever
 *   hits pathological cases.
 * - Trips under 300 m or 60 s are discarded (parking-lot shuffles).
 * - Teleport segments over 500 m don't count toward distance.
 * - Fixes worse than 100 m accuracy are ignored entirely.
 * - State persists to prefs, so a trip survives service death (30-min resume
 *   window) — but NOT a reboot mid-trip (acceptable: reboot ends the drive
 *   segment, and the next movement starts a fresh trip).
 *
 * All logic is synchronized: the service calls it from its IO scope.
 */
object TripEngine {
    private const val PREFS = "trip_engine"
    private const val START_KMH = 8f
    /** Single-fix start threshold — GPS drift can't fake this speed. */
    private const val START_KMH_INSTANT = 15f
    private const val STOP_KMH = 3f
    private const val START_FIXES = 2
    private const val STOP_GRACE_MS = 180_000L
    private const val MIN_DIST_M = 300f
    private const val MIN_DUR_MS = 60_000L
    private const val MAX_PTS = 240
    private const val MIN_PT_GAP_M = 25f
    private const val MAX_SEG_M = 500f
    private const val MAX_ACC_M = 100f
    private const val RESUME_WINDOW_MS = 30 * 60_000L
    /** Absolute backstop: no trip outlives 12 h (v2.95 stuck-trip fix). */
    private const val MAX_TRIP_MS = 12 * 60 * 60 * 1000L

    private var recording = false
    private var startAt = 0L
    private var distanceM = 0f
    private var maxMps = 0f
    private var fastStreak = 0
    private var stopSince = 0L
    private var lastLat = 0.0
    private var lastLng = 0.0
    private var lastTime = 0L
    private var hasLast = false
    private val points = mutableListOf<TripPoint>()
    private var persistTick = 0
    private var persistNow = false

    /** Fired once when a trip starts (service publishes the drive event). */
    var onTripStarted: ((lat: Double, lng: Double, at: Long) -> Unit)? = null

    /** True mid-trip (red lights included) — the service pins LIVE tracking. */
    @Synchronized
    fun isActive(): Boolean = recording

    /**
     * Feeds one location fix through the state machine. Returns a finished
     * [Trip] exactly when a qualifying trip ends, else null.
     */
    @Synchronized
    fun onFix(
        context: Context,
        lat: Double,
        lng: Double,
        time: Long,
        speedMps: Float,
        accuracyM: Float
    ): Trip? {
        if (accuracyM > MAX_ACC_M) {
            // GPS blind (garage/tunnel/dead zone): unproven motion counts
            // as STOPPED mid-trip (v2.95 stuck-trip fix) — position still
            // remembered for continuity either way.
            if (recording) {
                val done = noteRecordingFix(stopped = true)
                updateLast(lat, lng, time)
                afterFix(context, done)
                return done
            }
            updateLast(lat, lng, time)
            maybePersist(context)
            return null
        }
        if (speedMps < 0) {
            // No speed info: same rule — a recording trip's stop clock
            // still advances, since motion can't be proven.
            if (recording) {
                val done = noteRecordingFix(stopped = true)
                updateLast(lat, lng, time)
                afterFix(context, done)
                return done
            }
            updateLast(lat, lng, time)
            maybePersist(context)
            return null
        }
        val kmh = speedMps * 3.6f
        var finished: Trip? = null
        if (!recording) {
            if (kmh >= START_KMH_INSTANT) {
                // 15+ km/h can't be drift: start on the very first fix.
                startTrip(lat, lng, time, speedMps)
            } else if (kmh >= START_KMH) {
                fastStreak++
                if (fastStreak >= START_FIXES) startTrip(lat, lng, time, speedMps)
            } else {
                fastStreak = 0
            }
        } else {
            if (speedMps > maxMps) maxMps = speedMps
            appendPoint(lat, lng, time)
            finished = noteRecordingFix(stopped = kmh < STOP_KMH)
        }
        updateLast(lat, lng, time)
        afterFix(context, finished)
        return finished
    }

    /**
     * Advances a recording trip by one fix. Wall-clock stop timer (immune
     * to frozen GPS time) + absolute duration cap (backstop against any
     * other stuck path). Called only under the onFix monitor.
     */
    private fun noteRecordingFix(stopped: Boolean): Trip? {
        val now = System.currentTimeMillis()
        if (now - startAt > MAX_TRIP_MS) {
            val done = finishTrip(now)
            reset()
            return done
        }
        if (stopped) {
            if (stopSince == 0L) stopSince = now
            if (now - stopSince > STOP_GRACE_MS) {
                val done = finishTrip(stopSince)
                reset()
                return done
            }
        } else {
            stopSince = 0L
        }
        return null
    }

    private fun afterFix(context: Context, finished: Trip?) {
        if (finished != null) {
            persistNow = false
            persist(context)
        } else {
            maybePersist(context)
        }
    }

    /**
     * Throttled persist: every 10th fix instead of every fix (prefs writes
     * on every GPS tick drain battery + wear flash). Trip start/finish
     * always persist immediately via [persistNow] / the finished path.
     */
    private fun maybePersist(context: Context) {
        if (persistNow || ++persistTick % 10 == 0) {
            persistNow = false
            persist(context)
        }
    }

    private fun startTrip(lat: Double, lng: Double, time: Long, speedMps: Float) {
        recording = true
        startAt = if (hasLast) lastTime else time
        distanceM = 0f
        maxMps = speedMps.coerceAtLeast(0f)
        stopSince = 0L
        points.clear()
        if (hasLast) {
            points.add(TripPoint(lastLat, lastLng, lastTime))
            // Backfill the opening segment — the drive started at the last
            // fix, so its distance counts too (teleports still excluded).
            val r = FloatArray(1)
            Location.distanceBetween(lastLat, lastLng, lat, lng, r)
            if (r[0] in MIN_PT_GAP_M..MAX_SEG_M) distanceM += r[0]
        }
        points.add(TripPoint(lat, lng, time))
        fastStreak = 0
        persistNow = true
        onTripStarted?.invoke(lat, lng, time)
    }

    private fun appendPoint(lat: Double, lng: Double, time: Long) {
        val prev = points.lastOrNull()
        if (prev != null) {
            val r = FloatArray(1)
            Location.distanceBetween(prev.lat, prev.lng, lat, lng, r)
            if (r[0] < MIN_PT_GAP_M) return
            if (r[0] <= MAX_SEG_M) distanceM += r[0]
        }
        points.add(TripPoint(lat, lng, time))
        if (points.size > MAX_PTS) decimate()
    }

    /** Halves the point list, always keeping first + last. */
    private fun decimate() {
        if (points.size < 3) return
        val kept = mutableListOf<TripPoint>()
        kept.add(points.first())
        for (i in 1 until points.size - 1) {
            if (i % 2 == 1) kept.add(points[i])
        }
        kept.add(points.last())
        points.clear()
        points.addAll(kept)
    }

    private fun finishTrip(endAt: Long): Trip? {
        val dur = endAt - startAt
        if (distanceM < MIN_DIST_M || dur < MIN_DUR_MS || points.size < 2) return null
        val maxKmh = (maxMps * 3.6f).roundToInt()
        return Trip(
            startAt = startAt,
            endAt = endAt,
            distanceM = distanceM,
            maxKmh = maxKmh,
            startLat = points.first().lat,
            startLng = points.first().lng,
            endLat = points.last().lat,
            endLng = points.last().lng,
            // Driving-only by design (v1): trips start at 8+ km/h, so even a
            // traffic crawl is a drive — never mislabeled "walking" again.
            activity = "driving",
            points = points.toList()
        )
    }

    private fun reset() {
        recording = false
        startAt = 0L
        distanceM = 0f
        maxMps = 0f
        fastStreak = 0
        stopSince = 0L
        points.clear()
    }

    private fun updateLast(lat: Double, lng: Double, time: Long) {
        lastLat = lat
        lastLng = lng
        lastTime = time
        hasLast = true
    }

    private fun persist(context: Context) {
        val sb = StringBuilder()
        for (pt in points) {
            if (sb.isNotEmpty()) sb.append(';')
            sb.append(pt.lat).append(',').append(pt.lng).append(',').append(pt.at)
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("recording", recording)
            .putLong("startAt", startAt)
            .putFloat("distanceM", distanceM)
            .putFloat("maxMps", maxMps)
            .putInt("fastStreak", fastStreak)
            .putLong("stopSince", stopSince)
            .putLong("lastLat", java.lang.Double.doubleToRawLongBits(lastLat))
            .putLong("lastLng", java.lang.Double.doubleToRawLongBits(lastLng))
            .putLong("lastTime", lastTime)
            .putBoolean("hasLast", hasLast)
            .putString("points", sb.toString())
            .apply()
    }

    /** Restores mid-trip state after service death. Call in onCreate. */
    @Synchronized
    fun restore(context: Context) {
        runCatching {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            recording = p.getBoolean("recording", false)
            startAt = p.getLong("startAt", 0L)
            distanceM = p.getFloat("distanceM", 0f)
            maxMps = p.getFloat("maxMps", 0f)
            fastStreak = p.getInt("fastStreak", 0)
            stopSince = p.getLong("stopSince", 0L)
            lastLat = java.lang.Double.longBitsToDouble(p.getLong("lastLat", 0L))
            lastLng = java.lang.Double.longBitsToDouble(p.getLong("lastLng", 0L))
            lastTime = p.getLong("lastTime", 0L)
            hasLast = p.getBoolean("hasLast", false)
            points.clear()
            p.getString("points", "")?.split(';')?.forEach { seg ->
                val parts = seg.split(',')
                if (parts.size == 3) {
                    val la = parts[0].toDoubleOrNull()
                    val ln = parts[1].toDoubleOrNull()
                    val at = parts[2].toLongOrNull()
                    if (la != null && ln != null && at != null) points.add(TripPoint(la, ln, at))
                }
            }
            // Stale recording (service dead too long): discard.
            if (recording && System.currentTimeMillis() - lastTime > RESUME_WINDOW_MS) {
                reset()
                persist(context)
            }
        }
    }
}
