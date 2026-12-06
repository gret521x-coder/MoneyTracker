// Copyright (c) 2026 Kevin D.L. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.ui

import android.animation.ValueAnimator
import android.content.Context
import kotlin.math.roundToInt
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.view.animation.LinearInterpolator
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.moneytracker.BuildConfig
import com.example.moneytracker.sync.HistoryPoint
import com.example.moneytracker.sync.MemberLocation
import com.example.moneytracker.sync.Place
import com.example.moneytracker.traffic.CommuteRoute
import com.example.moneytracker.traffic.fetchCommuteRoute
import com.example.moneytracker.traffic.fmtRouteDist
import com.example.moneytracker.traffic.fmtRouteTime
import com.example.moneytracker.traffic.getHomePlaceId
import com.example.moneytracker.traffic.getTomTomKey
import com.example.moneytracker.traffic.getWorkPlaceId
import com.example.moneytracker.traffic.pickCommuteEndpoints
import kotlinx.coroutines.delay
import java.time.LocalTime
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.cachemanager.CacheManager
import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay

private const val MAP_PREFS = "family_map"
private const val KEY_STYLE = "map_style"
private const val KEY_OFFLINE = "offline_mode"
private const val TRAIL_MAX_POINTS = 120

/**
 * Free basemap styles. CARTO tiles are the default because
 * OpenStreetMap's volunteer servers aggressively rate-limit/block app
 * traffic; Esri satellite needs no key; OSM streets stay as an option.
 */
enum class MapStyle(val displayName: String, val chip: String) {
    LIGHT("Light", "☀️ Light"),
    DARK("Dark", "🌙 Dark"),
    SATELLITE("Satellite", "🛰️ Satellite"),
    STREETS("Streets", "🛣️ Streets");

    fun next(): MapStyle = when (this) {
        LIGHT -> DARK
        DARK -> SATELLITE
        SATELLITE -> STREETS
        STREETS -> LIGHT
    }
}

private fun loadMapStyle(context: Context, systemDark: Boolean): MapStyle {
    val name = context.getSharedPreferences(MAP_PREFS, Context.MODE_PRIVATE)
        .getString(KEY_STYLE, null)
    if (name != null) {
        runCatching { return MapStyle.valueOf(name) }
    }
    return if (systemDark) MapStyle.DARK else MapStyle.LIGHT
}

private fun saveMapStyle(context: Context, style: MapStyle) {
    context.getSharedPreferences(MAP_PREFS, Context.MODE_PRIVATE)
        .edit().putString(KEY_STYLE, style.name).apply()
}

private fun loadOfflineMode(context: Context): Boolean =
    context.getSharedPreferences(MAP_PREFS, Context.MODE_PRIVATE)
        .getBoolean(KEY_OFFLINE, false)

private fun saveOfflineMode(context: Context, offline: Boolean) {
    context.getSharedPreferences(MAP_PREFS, Context.MODE_PRIVATE)
        .edit().putBoolean(KEY_OFFLINE, offline).apply()
}

private class CartoTileSource(style: String, apiKey: String) : OnlineTileSourceBase(
    "Carto-$style",
    0, 20, 256, ".png",
    arrayOf("https://basemaps.cartocdn.com/rastertiles/$style/"),
    "© OpenStreetMap contributors © CARTO"
) {
    private val keyQuery = "?key=$apiKey"
    override fun getTileURLString(pMapTileIndex: Long): String {
        return baseUrl + MapTileIndex.getZoom(pMapTileIndex) + "/" +
            MapTileIndex.getX(pMapTileIndex) + "/" +
            MapTileIndex.getY(pMapTileIndex) + mImageFilenameEnding + keyQuery
    }
}

/** Free Esri satellite imagery — no key needed. Note z/y/x URL order. */
private class EsriSatelliteSource : OnlineTileSourceBase(
    "Esri-Satellite",
    0, 19, 256, "",
    arrayOf("https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/"),
    "Imagery © Esri, Maxar, Earthstar Geographics"
) {
    override fun getTileURLString(pMapTileIndex: Long): String {
        return baseUrl + MapTileIndex.getZoom(pMapTileIndex) + "/" +
            MapTileIndex.getY(pMapTileIndex) + "/" +
            MapTileIndex.getX(pMapTileIndex)
    }
}

private fun cartoStyle(style: MapStyle): String = when (style) {
    MapStyle.LIGHT -> "light_all" // Positron
    MapStyle.DARK -> "dark_all" // Dark Matter
    else -> "voyager" // unused: only Light/Dark use CARTO
}

/**
 * CARTO needs the family API key (baked in at build time from secrets).
 * Without it, fall back to OSM so the map still tries to load.
 */
private fun sourceFor(style: MapStyle): ITileSource {
    if (style == MapStyle.STREETS) return TileSourceFactory.MAPNIK
    if (style == MapStyle.SATELLITE) return EsriSatelliteSource()
    val key = BuildConfig.CARTO_API_KEY
    if (key.isBlank()) return TileSourceFactory.MAPNIK
    return CartoTileSource(cartoStyle(style), key)
}

private fun attributionFor(style: MapStyle): String = when (style) {
    MapStyle.STREETS -> "© OpenStreetMap contributors"
    MapStyle.SATELLITE -> "Imagery © Esri, Maxar, Earthstar Geographics"
    else -> "© OpenStreetMap · © CARTO"
}

private val trailColors = listOf(
    0xFF4CAF50.toInt(),
    0xFF2196F3.toInt(),
    0xFFFF9800.toInt(),
    0xFF9C27B0.toInt(),
    0xFFE91E63.toInt(),
    0xFF00BCD4.toInt()
)

/** One stable color per member: trails, pin tails, and the map strip all agree. */
internal fun memberColorFor(uid: String): Int =
    trailColors[(uid.hashCode() and Int.MAX_VALUE) % trailColors.size]

/** Trail point with timestamp, so gaps split instead of drawing city slashes. */
private data class TrailPt(val point: GeoPoint, val at: Long)

/**
 * Splits breadcrumbs into drawable segments. Consecutive points joined
 * across a teleport/time gap become separate segments instead of one
 * insane straight line across the city.
 */
private fun splitGaps(pts: List<TrailPt>, maxGapM: Double, maxGapMs: Long): List<List<GeoPoint>> {
    if (pts.size < 2) return emptyList()
    val segments = mutableListOf<MutableList<GeoPoint>>()
    var current = mutableListOf(pts[0].point)
    for (i in 1 until pts.size) {
        val gapM = pts[i - 1].point.distanceToAsDouble(pts[i].point)
        val gapMs = pts[i].at - pts[i - 1].at
        if (gapM > maxGapM || gapMs > maxGapMs || gapMs < 0) {
            if (current.size >= 2) segments.add(current)
            current = mutableListOf(pts[i].point)
        } else {
            current.add(pts[i].point)
        }
    }
    if (current.size >= 2) segments.add(current)
    return segments
}

/**
 * Flat-earth circle polygon points (exact enough for 100-500 m geofences).
 */
private fun circlePoints(center: GeoPoint, radiusM: Double): List<GeoPoint> {
    val pts = mutableListOf<GeoPoint>()
    val latScale = 111_320.0
    val lngScale = 111_320.0 * kotlin.math.cos(Math.toRadians(center.latitude))
    for (i in 0..36) {
        val a = Math.toRadians(i * 10.0)
        pts.add(
            GeoPoint(
                center.latitude + radiusM * kotlin.math.sin(a) / latScale,
                center.longitude + radiusM * kotlin.math.cos(a) / lngScale
            )
        )
    }
    return pts
}

/** Members within this distance fuse into one "together" pin. */
private const val CLUSTER_M = 40.0

/**
 * Groups member uids into "together" pins. Two rules, in order:
 * 1. Same place: 2+ members inside one saved place circle fuse, no matter
 *    how far GPS scatter pushes their pins apart (one household = one pin).
 * 2. Close together: the rest fuse when ALL lie within [CLUSTER_M] of each
 *    other (complete linkage — no daisy chains across town).
 */
private fun clusterUids(
    points: Map<String, GeoPoint>,
    places: List<Place> = emptyList()
): List<List<String>> {
    val clusters = mutableListOf<MutableList<String>>()
    val grouped = mutableSetOf<String>()
    for (place in places) {
        if (place.radius <= 0) continue
        val center = GeoPoint(place.lat, place.lng)
        val inside = points.keys.filter { uid ->
            uid !in grouped &&
                (points[uid]?.distanceToAsDouble(center)?.let { it <= place.radius } == true)
        }
        if (inside.size >= 2) {
            clusters.add(inside.toMutableList())
            grouped += inside
        }
    }
    for ((uid, pt) in points) {
        if (uid in grouped) continue
        val target = clusters.firstOrNull { c ->
            c.all { member ->
                points[member]?.distanceToAsDouble(pt)?.let { it <= CLUSTER_M } == true
            }
        }
        if (target != null) {
            target.add(uid)
        } else {
            clusters.add(mutableListOf(uid))
        }
    }
    return clusters
}

/**
 * "Together" pin: overlapping photo circles (max 3 faces + a +N badge).
 * Null photos become purple dots.
 */
private fun clusterPinBitmap(context: Context, photos: List<Bitmap?>): Bitmap {
    val density = context.resources.displayMetrics.density
    val d = (56 * density).toInt().coerceAtLeast(1)
    val shown = photos.take(3)
    val extra = if (photos.size > 3) 1 else 0
    val slots = shown.size + extra
    val step = (d * 0.55f).toInt().coerceAtLeast(1)
    val tailH = (15 * density).toInt().coerceAtLeast(1)
    val out = Bitmap.createBitmap(d + step * (slots - 1), d + tailH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    shown.forEachIndexed { i, photo ->
        val face = if (photo != null) circlePinBitmap(context, photo) else dotPinBitmap(context, d)
        canvas.drawBitmap(face, (step * i).toFloat(), 0f, paint)
    }
    if (extra > 0) {
        val cx = step * shown.size + d / 2f
        val cy = d / 2f
        paint.style = Paint.Style.FILL
        paint.color = android.graphics.Color.WHITE
        canvas.drawCircle(cx, cy, d / 2f, paint)
        paint.color = 0xFF6750A4.toInt()
        canvas.drawCircle(cx, cy, d / 2f - 3 * density, paint)
        paint.color = android.graphics.Color.WHITE
        paint.textSize = 18 * density
        paint.textAlign = Paint.Align.CENTER
        val baseline = cy - (paint.descent() + paint.ascent()) / 2f
        canvas.drawText("+${photos.size - 3}", cx, baseline, paint)
    }
    drawPinTail(canvas, out.width / 2f, d.toFloat(), density)
    return out
}

/** Circular white-bordered pin bitmap from a square photo bitmap. */
private fun circlePinBitmap(context: Context, bmp: Bitmap): Bitmap {
    val density = context.resources.displayMetrics.density
    val size = (56 * density).toInt().coerceAtLeast(1)
    val border = 3 * density
    val scaled = Bitmap.createScaledBitmap(bmp, size, size, true)
    val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = android.graphics.Color.WHITE
    canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
    paint.shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    canvas.drawCircle(size / 2f, size / 2f, size / 2f - border, paint)
    return out
}

/** Pill text for the pin badge: activity emoji + km/h, speed-inferred when unknown. */
private fun badgeLabel(activity: String, kmh: Int, fresh: Boolean, saver: Boolean = false): String {
    // Saver (v2.95): the pill says so — a sleeping pin never fakes Still/Live.
    if (saver) return "🌱 saver"
    val speed = if (kmh >= 0) " $kmh km/h" else ""
    return when (activity) {
        // PH traffic: driving under 8 km/h is a turtle crawl, not a cruise.
        // ("cycling" survives only in old cloud docs — same treatment.)
        "driving", "cycling" -> if (kmh in 0..7) "\uD83D\uDC22$speed" else "\uD83D\uDE97$speed"
        "walking" -> "\uD83D\uDEB6$speed"
        "running" -> "\uD83C\uDFC3$speed"
        "still" -> "\uD83E\uDDCD Still"
        // Unknown activity: infer from GPS speed (fast = driving, slow = walking).
        else -> when {
            !fresh -> ""
            kmh >= 8 -> "\uD83D\uDE97 $kmh km/h"
            kmh >= 0 -> "\uD83D\uDEB6 $kmh km/h"
            else -> ""
        }
    }
}

/** Dot pin in the member's color (avatar-style fallback when no photo). */
private fun dotPinBitmap(context: Context, sizePx: Int, color: Int = 0xFF6750A4.toInt()): Bitmap {
    val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = android.graphics.Color.WHITE
    canvas.drawCircle(sizePx / 2f, sizePx / 2f, sizePx / 2f, paint)
    paint.color = color
    val border = 3 * context.resources.displayMetrics.density
    canvas.drawCircle(sizePx / 2f, sizePx / 2f, sizePx / 2f - border, paint)
    return out
}

/**
 * Teardrop tail under a pin face: white-bordered funnel in the member's
 * color whose tip is the exact geo-point (markers anchor bottom-center,
 * so the tip never lies).
 */
private fun drawPinTail(canvas: Canvas, cx: Float, topY: Float, density: Float, tailColor: Int = 0xFF6750A4.toInt()) {
    val tailW = 22 * density
    val tailH = 15 * density
    val border = 3 * density
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = android.graphics.Color.WHITE
    }
    canvas.drawPath(
        Path().apply {
            moveTo(cx - tailW / 2f, topY)
            lineTo(cx + tailW / 2f, topY)
            lineTo(cx, topY + tailH)
            close()
        },
        paint
    )
    paint.color = tailColor
    canvas.drawPath(
        Path().apply {
            moveTo(cx - tailW / 2f + border, topY)
            lineTo(cx + tailW / 2f - border, topY)
            lineTo(cx, topY + tailH - border * 1.5f)
            close()
        },
        paint
    )
}

/**
 * Life360-style marker: a white pill with activity emoji + speed floating
 * above the member's photo circle (or a dot in their color when no
 * photo), with a funnel tail whose tip marks the exact spot.
 */
private fun activityBadgeDrawable(
    context: Context,
    photo: Bitmap?,
    activity: String,
    kmh: Int,
    fresh: Boolean,
    ringColor: Int,
    saver: Boolean = false
): Drawable {
    val density = context.resources.displayMetrics.density
    val pinSize = (56 * density).toInt().coerceAtLeast(1)
    val label = badgeLabel(activity, kmh, fresh, saver)
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 13 * density
        color = android.graphics.Color.BLACK
        textAlign = Paint.Align.CENTER
    }
    val pillW = if (label.isBlank()) 0f else textPaint.measureText(label) + 20 * density
    val pillH = 28 * density
    val gap = 5 * density
    val tailH = (15 * density).toInt().coerceAtLeast(1)
    val faceTop = if (label.isBlank()) 0f else pillH + gap
    val w = maxOf(pillW.toInt(), pinSize)
    val h = (faceTop + pinSize + tailH).toInt()
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    if (label.isNotBlank()) {
        val pillLeft = (w - pillW) / 2f
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
        }
        canvas.drawRoundRect(pillLeft, 0f, pillLeft + pillW, pillH, pillH / 2f, pillH / 2f, pillPaint)
        val baseline = pillH / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(label, w / 2f, baseline, textPaint)
    }
    val pinBmp = if (photo != null) {
        circlePinBitmap(context, photo)
    } else {
        dotPinBitmap(context, pinSize, ringColor)
    }
    val faceLeft = (w - pinBmp.width) / 2f
    canvas.drawBitmap(pinBmp, faceLeft, faceTop, null)
    if (!fresh) {
        // Stale pins grey out so a dead phone never looks live.
        canvas.drawCircle(
            faceLeft + pinBmp.width / 2f, faceTop + pinSize / 2f, pinSize / 2f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99000000.toInt() }
        )
    }
    drawPinTail(canvas, faceLeft + pinBmp.width / 2f, faceTop + pinSize, density, ringColor)
    return BitmapDrawable(context.resources, out)
}

/**
 * Interactive family map (free basemaps — no API key).
 * Shows every sharing member as a tappable pin, with smooth live movement
 * and a breadcrumb trail of where each member has been. The visible area
 * can be saved for offline use.
 *
 * @param focus when [focusSeq] changes, the map centers on this member.
 */
@Composable
fun FamilyMap(
    locations: Map<String, MemberLocation>,
    names: Map<String, String>,
    focus: MemberLocation?,
    focusSeq: Int,
    photos: Map<String, Bitmap> = emptyMap(),
    selfPhoto: Bitmap? = null,
    myUid: String? = null,
    dayTrails: Map<String, List<HistoryPoint>> = emptyMap(),
    tripRoute: List<GeoPoint> = emptyList(),
    places: List<Place> = emptyList(),
    pendingPlace: GeoPoint? = null,
    onMapLongPress: (GeoPoint) -> Unit = {},
    downloadSeq: Int = 0,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val systemDark = isSystemInDarkTheme()
    var mapRef by remember { mutableStateOf<MapView?>(null) }
    var fittedUids by remember { mutableStateOf(emptySet<String>()) }
    var lastTripKey by remember { mutableStateOf("") }
    var style by remember { mutableStateOf(loadMapStyle(context, systemDark)) }
    var appliedStyle by remember { mutableStateOf<MapStyle?>(null) }
    var lastFocusSeq by remember { mutableIntStateOf(focusSeq) }
    var offlineMode by remember { mutableStateOf(loadOfflineMode(context)) }

    // Offline download progress.
    var dlActive by remember { mutableStateOf(false) }
    var dlProgress by remember { mutableFloatStateOf(0f) }
    var dlText by remember { mutableStateOf("") }
    var cacheMgr by remember { mutableStateOf<CacheManager?>(null) }

    // Live-movement state (local only — trails live for this session).
    val trails = remember { mutableMapOf<String, MutableList<TrailPt>>() }
    val shownPos = remember { mutableMapOf<String, GeoPoint>() }
    val animators = remember { mutableMapOf<String, ValueAnimator>() }
    val pinDrawables = remember { mutableMapOf<String, Pair<String, Drawable>>() }
    var lastSelfPhoto by remember { mutableStateOf<Bitmap?>(null) }

    fun fitAll(map: MapView, points: List<GeoPoint>) {
        if (points.isEmpty()) return
        if (points.size == 1) {
            map.controller.setZoom(15.0)
            map.controller.setCenter(points[0])
        } else {
            val box = BoundingBox.fromGeoPoints(points)
            map.zoomToBoundingBox(box.increaseByScale(1.3f), false, 120)
        }
    }

    /** Life360-style pin: activity + speed pill above the photo (cached by content). */
    fun badgePin(uid: String, loc: MemberLocation): Drawable? {
        val bmp = photos[uid]
        val kmh = if (loc.speedMps >= 0) (loc.speedMps * 3.6f).roundToInt() else -1
        val act = effectiveActivity(loc.activity, loc.speedMps)
        val fresh = System.currentTimeMillis() - loc.updatedAt < 60_000L
        val key = act + "|" + kmh + "|" + fresh + "|" + loc.saver + "|" + (bmp?.let { System.identityHashCode(it) } ?: 0)
        val cached = pinDrawables[uid]
        if (cached != null && cached.first == key) return cached.second
        return runCatching {
            activityBadgeDrawable(context, bmp, act, kmh, fresh, memberColorFor(uid), loc.saver)
                .also { pinDrawables[uid] = key to it }
        }.getOrNull()
    }


    /** Glide a pin from its last shown spot to the new one. */
    fun animateMarker(map: MapView, uid: String, marker: Marker, target: GeoPoint) {
        animators[uid]?.cancel()
        val start = shownPos[uid]
        if (start == null || start == target ||
            start.distanceToAsDouble(target) > 2000.0
        ) {
            marker.position = target
            shownPos[uid] = target
            return
        }
        runCatching {
            val animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 1200L
                interpolator = LinearInterpolator()
                addUpdateListener { v ->
                    val f = v.animatedValue as Float
                    val pos = GeoPoint(
                        start.latitude + (target.latitude - start.latitude) * f,
                        start.longitude + (target.longitude - start.longitude) * f
                    )
                    marker.position = pos
                    shownPos[uid] = pos
                    map.invalidate()
                }
            }
            animators[uid] = animator
            animator.start()
        }.onFailure {
            marker.position = target
            shownPos[uid] = target
        }
    }

    /** Places one pin: solo badge pin, or a fused "together" pin for groups. */
    fun placeMarker(map: MapView, uids: List<String>) {
        if (uids.size == 1) {
            val uid = uids[0]
            val loc = locations[uid] ?: return
            val point = GeoPoint(loc.lat, loc.lng)
            val battery = if (loc.battery in 0..100) " · 🔋${loc.battery}%" else ""
            val badge = badgePin(uid, loc)
            val marker = Marker(map).apply {
                title = names[uid]?.takeIf { it.isNotBlank() } ?: loc.name.ifBlank { "Family" }
                val act = effectiveActivity(loc.activity, loc.speedMps)
                val winSpeed = if (loc.speedMps >= 0 && act != "still") {
                    " ${(loc.speedMps * 3.6f).roundToInt()} km/h"
                } else ""
                val saverBit = if (loc.saver) " · 🌱 saver" else ""
                snippet = "${activityEmoji(act)}${activityLabel(act)}$winSpeed · ${timeAgo(loc.updatedAt)}$battery$saverBit"
                if (badge != null) {
                    icon = badge
                }
                // No info window (the card below has it all): tap centers +
                // zooms to the pin instead of doing nothing.
                setOnMarkerClickListener { marker, mapView ->
                    runCatching {
                        if (mapView.zoomLevelDouble < 16.0) mapView.controller.setZoom(16.0)
                        mapView.controller.animateTo(marker.position)
                    }
                    true
                }
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            }
            animateMarker(map, uid, marker, point)
            map.overlays.add(marker)
            return
        }
        // Together pin at the centroid with stacked photos.
        val members = uids.mapNotNull { uid -> locations[uid]?.let { uid to it } }
        if (members.size < 2) return
        val center = GeoPoint(
            members.sumOf { it.second.lat } / members.size,
            members.sumOf { it.second.lng } / members.size
        )
        val key = "together:" + members.map { it.first }.sorted().joinToString("+")
        val contentKey = key + "|" + members.joinToString(",") { (uid, _) ->
            photos[uid]?.let { System.identityHashCode(it).toString() } ?: "0"
        }
        val cached = pinDrawables[key]
        val icon = if (cached != null && cached.first == contentKey) {
            cached.second
        } else {
            runCatching {
                BitmapDrawable(
                    context.resources,
                    clusterPinBitmap(context, members.map { photos[it.first] })
                ).also { pinDrawables[key] = contentKey to it }
            }.getOrNull() ?: return
        }
        val displayNames = members.map { (uid, loc) ->
            names[uid]?.takeIf { it.isNotBlank() } ?: loc.name.ifBlank { "Family" }
        }
        val title = if (displayNames.size <= 3) displayNames.joinToString(", ")
        else displayNames.take(2).joinToString(", ") + " +${displayNames.size - 2}"
        val acts = members.map { effectiveActivity(it.second.activity, it.second.speedMps) }.distinct()
        val freshest = members.maxOf { it.second.updatedAt }
        val atPlace = places.firstOrNull { p ->
            p.radius > 0 && members.all { (_, loc) ->
                GeoPoint(loc.lat, loc.lng).distanceToAsDouble(GeoPoint(p.lat, p.lng)) <= p.radius
            }
        }?.name?.takeIf { it.isNotBlank() }
        val snippet = if (atPlace != null) {
            "👥 ${members.size} at $atPlace · ${timeAgo(freshest)}"
        } else if (acts.size == 1) {
            "${activityEmoji(acts[0])}${activityLabel(acts[0])} · ${timeAgo(freshest)}"
        } else {
            "👥 ${members.size} together · ${timeAgo(freshest)}"
        }
        val marker = Marker(map).apply {
            this.title = title
            this.snippet = snippet
            this.icon = icon
            setOnMarkerClickListener { marker, mapView ->
                runCatching {
                    if (mapView.zoomLevelDouble < 16.0) mapView.controller.setZoom(16.0)
                    mapView.controller.animateTo(marker.position)
                }
                true
            }
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        }
        animateMarker(map, key, marker, center)
        map.overlays.add(marker)
    }

    /** Save the visible area into the offline tile cache. */
    fun startOfflineDownload(map: MapView) {
        val zoom = map.zoomLevelDouble.toInt()
        if (zoom < 12) {
            Toast.makeText(context, "Zoom in closer first", Toast.LENGTH_SHORT).show()
            return
        }
        val mgr = CacheManager(map)
        cacheMgr = mgr
        dlActive = true
        dlProgress = 0f
        dlText = "Starting…"
        val zoomMax = minOf(zoom + 2, 17)
        runCatching {
            mgr.downloadAreaAsync(
                context, map.boundingBox, zoom, zoomMax,
                object : CacheManager.CacheManagerCallback {
                    var total = 0
                    override fun downloadStarted() {
                        map.post { dlText = "Downloading…" }
                    }
                    override fun setPossibleTilesInArea(n: Int) {
                        total = n
                    }
                    override fun updateProgress(progress: Int, currentZoom: Int, zoomMin: Int, zoomMax: Int) {
                        map.post {
                            dlText = "$progress / $total tiles (z$currentZoom)"
                            if (total > 0) dlProgress = progress.toFloat() / total
                        }
                    }
                    override fun onTaskComplete() {
                        map.post {
                            dlActive = false
                            Toast.makeText(context, "Offline map saved ✓", Toast.LENGTH_SHORT).show()
                        }
                    }
                    override fun onTaskFailed(errors: Int) {
                        map.post {
                            dlActive = false
                            Toast.makeText(context, "Saved with $errors errors", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            )
        }.onFailure {
            dlActive = false
            Toast.makeText(context, "Download failed", Toast.LENGTH_SHORT).show()
        }
    }

    // Offline-save requests from the Places tab (the map owns the tiles).
    LaunchedEffect(downloadSeq) {
        if (downloadSeq > 0) {
            mapRef?.let { startOfflineDownload(it) }
        }
    }

    // Live commute line (TomTom): re-reads the key every minute (a newly
    // pasted key lights up fast), refetches the route every 15 min or when
    // the endpoints/direction change. ~4 calls/hour while the map is open.
    var commute by remember { mutableStateOf<CommuteRoute?>(null) }
    LaunchedEffect(places, offlineMode) {
        var lastKey = ""
        var lastEp = ""
        var lastAt = 0L
        while (true) {
            val key = getTomTomKey(context)
            val ep = pickCommuteEndpoints(
                places, LocalTime.now().hour,
                getHomePlaceId(context), getWorkPlaceId(context)
            )
            if (key.isBlank() || ep == null || offlineMode) {
                if (commute != null && (key.isBlank() || ep == null)) commute = null
                lastKey = key
            } else if (key != lastKey || ep.key != lastEp || commute == null ||
                System.currentTimeMillis() - lastAt > 15 * 60_000L
            ) {
                fetchCommuteRoute(
                    ep.from.lat, ep.from.lng, ep.to.lat, ep.to.lng, key, ep.dirLabel
                )?.let {
                    commute = it
                    lastAt = System.currentTimeMillis()
                }
                lastKey = key
                lastEp = ep.key
            }
            delay(60_000L)
        }
    }

    // Member traffic: route from the TAPPED member to Work/Home (time-based),
    // refetched every 3 min as they move. Toggle via the 🚦 button.
    var trafficOn by remember { mutableStateOf(false) }
    var memberRoute by remember { mutableStateOf<CommuteRoute?>(null) }
    var trafficName by remember { mutableStateOf("") }
    // Follow-trip (v2.89): live member → saved-place route, auto-refreshed.
    // M3 (v2.92): follow-trip survives rotation — uid + dest id + name are
    // saveable; the Place re-resolves from the list, the route refetches.
    var followUid by rememberSaveable { mutableStateOf<String?>(null) }
    var followDestId by rememberSaveable { mutableStateOf<String?>(null) }
    val followDest = places.find { it.id == followDestId }
    var followRoute by remember { mutableStateOf<CommuteRoute?>(null) }
    var followName by rememberSaveable { mutableStateOf("") }
    var showFollowPicker by remember { mutableStateOf(false) }
    LaunchedEffect(trafficOn, focusSeq, places) {
        if (!trafficOn) {
            memberRoute = null
            return@LaunchedEffect
        }
        while (true) {
            val key = getTomTomKey(context)
            val f = focus
            val destEmoji = if (LocalTime.now().hour < 12) "🏢" else "🏠"
            val ep = pickCommuteEndpoints(
                places, LocalTime.now().hour,
                getHomePlaceId(context), getWorkPlaceId(context)
            )
            if (key.isNotBlank() && f != null && ep != null && !offlineMode) {
                fetchCommuteRoute(
                    f.lat, f.lng, ep.to.lat, ep.to.lng, key, "→ $destEmoji"
                )?.let {
                    memberRoute = it
                    trafficName = (names[f.uid]?.takeIf { n -> n.isNotBlank() }
                        ?: f.name.ifBlank { "Family" }).split(" ").first().take(12)
                }
            }
            delay(180_000L)
        }
    }

    // Follow-trip loop (v2.89, stop rules v2.91): refetch every 60 s from the
    // member's LIVE spot when moved 75 m+ (or 3 min stale) — the line shrinks.
    // Auto-stops inside the circle, after 120 fetches, or 15 min stale.
    val latestLocations by rememberUpdatedState(locations)
    LaunchedEffect(followUid, followDest) {
        val uid = followUid
        val dest = followDest
        if (uid == null || dest == null) {
            followRoute = null
            return@LaunchedEffect
        }
        var lastLat = Double.NaN
        var lastLng = Double.NaN
        var lastAt = 0L
        var fetches = 0
        while (true) {
            val live = latestLocations[uid]
            val key = getTomTomKey(context)
            if (live != null && key.isNotBlank() && !offlineMode) {
                // H1 stop rule (v2.91): no fresh fix in 15 min → stop, don't burn quota.
                if (System.currentTimeMillis() - live.updatedAt > 15 * 60_000L) {
                    Toast.makeText(context, "🧭 Follow stopped: no fresh location from $followName", Toast.LENGTH_LONG).show()
                    followRoute = null
                    followUid = null
                    followDestId = null
                }
                val toDest = GeoPoint(live.lat, live.lng)
                    .distanceToAsDouble(GeoPoint(dest.lat, dest.lng))
                if (toDest <= dest.radius) {
                    Toast.makeText(context, "🎉 $followName arrived at ${dest.name}", Toast.LENGTH_LONG).show()
                    followRoute = null
                    followUid = null
                    followDestId = null
                } else {
                    val moved = if (lastLat.isNaN()) Double.MAX_VALUE
                    else GeoPoint(lastLat, lastLng).distanceToAsDouble(GeoPoint(live.lat, live.lng))
                    val now = System.currentTimeMillis()
                    if (followRoute == null || moved > 75 || now - lastAt > 180_000L) {
                        // H1 stop rule (v2.91): 120-fetch cap (~2 h of live trip).
                        if (fetches >= 120) {
                            Toast.makeText(context, "🧭 Follow stopped: trip ran long — start it again if needed", Toast.LENGTH_LONG).show()
                            followRoute = null
                            followUid = null
                            followDestId = null
                        } else {
                            fetches++
                            fetchCommuteRoute(live.lat, live.lng, dest.lat, dest.lng, key, "→ ${dest.name}")?.let {
                                followRoute = it
                                lastLat = live.lat
                                lastLng = live.lng
                                lastAt = now
                            }
                        }
                    }
                }
            }
            delay(60_000L)
        }
    }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapRef?.onResume()
                Lifecycle.Event.ON_PAUSE -> mapRef?.onPause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            runCatching { cacheMgr?.cancelAllJobs() }
            animators.values.forEach { runCatching { it.cancel() } }
            animators.clear()
            mapRef?.onDetach()
            mapRef = null
        }
    }

    // Policy-compliant User-Agent: app name + version + contact. Set both
    // before AND after load() so a stale cached value can never win.
    val userAgent =
        "Family/${BuildConfig.VERSION_NAME} (${context.packageName}; +https://github.com/gret521x-coder/MoneyTracker)"

    Box(modifier = modifier) {
        AndroidView(
            factory = { ctx ->
                val config = Configuration.getInstance()
                config.userAgentValue = userAgent
                config.load(
                    ctx,
                    ctx.getSharedPreferences("osmdroid", Context.MODE_PRIVATE)
                )
                config.userAgentValue = userAgent
                MapView(ctx).apply {
                    setTileSource(sourceFor(style))
                    appliedStyle = style
                    setMultiTouchControls(true)
                    // No on-map buttons at all: pinch-zoom only, by family vote.
                    setBuiltInZoomControls(false)
                    setUseDataConnection(!offlineMode)
                    controller.setZoom(13.0)
                    runCatching {
                        val myOverlay = MyLocationNewOverlay(
                            GpsMyLocationProvider(ctx), this
                        )
                        myOverlay.enableMyLocation()
                        overlays.add(myOverlay)
                    }
                    // Long-press drops a place pin. (Captured once: the passed
                    // lambda only calls a stable state setter, so no staleness.)
                    overlays.add(
                        MapEventsOverlay(object : MapEventsReceiver {
                            override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean = false
                            override fun longPressHelper(p: GeoPoint?): Boolean {
                                if (p != null) onMapLongPress(p)
                                return true
                            }
                        })
                    )
                    mapRef = this
                }
            },
            update = { map ->
                if (appliedStyle != style) {
                    appliedStyle = style
                    map.setTileSource(sourceFor(style))
                }
                map.setUseDataConnection(!offlineMode)
                // Wear my profile photo on the my-location arrow instead of the white arrow.
                val mine = selfPhoto
                if (mine != null && mine !== lastSelfPhoto) {
                    lastSelfPhoto = mine
                    runCatching {
                        val overlay = map.overlays.filterIsInstance<MyLocationNewOverlay>().firstOrNull()
                        if (overlay != null) {
                            val icon = circlePinBitmap(context, mine)
                            overlay.setPersonIcon(icon)
                            overlay.setDirectionIcon(icon)
                        }
                    }
                }
                // Single-pin rule: when my own shared pin is live, hide the
                // raw-GPS dot (it drifts indoors and double-faces confuse).
                // Offline / stale / signed-out: the dot still shows position.
                runCatching {
                    val overlay = map.overlays.filterIsInstance<MyLocationNewOverlay>().firstOrNull()
                    if (overlay != null) {
                        val selfLoc = myUid?.let { locations[it] }
                        val selfFresh = selfLoc != null &&
                            System.currentTimeMillis() - selfLoc.updatedAt < 120_000L
                        overlay.isEnabled = !selfFresh
                    }
                }
                map.overlays.removeAll { it is Marker || it is Polyline || it is Polygon }
                // Saved-place geofence circles: green + thicker when occupied.
                for (place in places) {
                    val center = GeoPoint(place.lat, place.lng)
                    val occupied = locations.values.any { loc ->
                        GeoPoint(loc.lat, loc.lng).distanceToAsDouble(center) <= place.radius
                    }
                    val fence = Polygon().apply {
                        points = circlePoints(center, place.radius.toDouble())
                        fillPaint.color = if (occupied) 0x334CAF50 else 0x336750A4
                        outlinePaint.color = (if (occupied) 0xFF4CAF50 else 0xFF6750A4).toInt()
                        outlinePaint.strokeWidth = if (occupied) 5f else 3f
                        title = "📍 ${place.name}"
                    }
                    map.overlays.add(fence)
                }
                // Pending long-press pin for the new-place dialog.
                val pending = pendingPlace
                if (pending != null) {
                    map.overlays.add(
                        Marker(map).apply {
                            position = pending
                            title = "New place"
                            setOnMarkerClickListener { marker, mapView ->
                                runCatching {
                                    if (mapView.zoomLevelDouble < 16.0) mapView.controller.setZoom(16.0)
                                    mapView.controller.animateTo(marker.position)
                                }
                                true
                            }
                        }
                    )
                }
                val points = mutableListOf<GeoPoint>()
                val geoByUid = mutableMapOf<String, GeoPoint>()
                for ((uid, loc) in locations) {
                    val point = GeoPoint(loc.lat, loc.lng)
                    points.add(point)
                    geoByUid[uid] = point
                    // Breadcrumb trail (session-local): 10 m min spacing kills
                    // GPS jitter; timestamps let rendering split gaps.
                    val trail = trails.getOrPut(uid) { mutableListOf() }
                    val lastPt = trail.lastOrNull()?.point
                    if (lastPt == null || lastPt.distanceToAsDouble(point) > 10.0) {
                        trail.add(TrailPt(point, loc.updatedAt))
                        while (trail.size > TRAIL_MAX_POINTS) trail.removeAt(0)
                    }
                }
                // Member pins, fused into "together" pins when sharing a place or close.
                for (group in clusterUids(geoByUid, places)) {
                    placeMarker(map, group)
                }
                // Today's persisted trails (from history) under the live session trails.
                for ((uid, dayTrail) in dayTrails) {
                    val segs = splitGaps(
                        dayTrail.map { TrailPt(GeoPoint(it.lat, it.lng), it.at) },
                        500.0, 10 * 60_000L
                    )
                    for (seg in segs) {
                        val dayLine = Polyline().apply {
                            setPoints(seg)
                            outlinePaint.color = memberColorFor(uid)
                            outlinePaint.alpha = 110
                            outlinePaint.strokeWidth = 7f
                        }
                        map.overlays.add(0, dayLine)
                    }
                }
                // Draw trails under the pins.
                for ((uid, trail) in trails) {
                    if (!locations.containsKey(uid)) continue
                    for (seg in splitGaps(trail, 300.0, 5 * 60_000L)) {
                        val line = Polyline().apply {
                            setPoints(seg)
                            outlinePaint.color = memberColorFor(uid)
                            outlinePaint.strokeWidth = 10f
                        }
                        map.overlays.add(0, line)
                    }
                }
                // Selected trip route: white casing + pink core, fitted on change.
                if (tripRoute.size >= 2) {
                    val casing = Polyline().apply {
                        setPoints(tripRoute)
                        outlinePaint.color = android.graphics.Color.WHITE
                        outlinePaint.strokeWidth = 16f
                    }
                    val core = Polyline().apply {
                        setPoints(tripRoute)
                        outlinePaint.color = 0xFFE91E63.toInt()
                        outlinePaint.strokeWidth = 9f
                    }
                    map.overlays.add(casing)
                    map.overlays.add(core)
                    val tripKey = "${tripRoute.size}:${tripRoute.first()}:${tripRoute.last()}"
                    if (tripKey != lastTripKey) {
                        lastTripKey = tripKey
                        map.post { fitAll(map, tripRoute) }
                    }
                } else if (lastTripKey.isNotEmpty()) {
                    lastTripKey = ""
                }
                // Live commute line: blue base + traffic overlays by jam size.
                val commutePts = commute?.points ?: emptyList()
                if (trafficOn && commutePts.size >= 2) {
                    map.overlays.add(Polyline().apply {
                        setPoints(commutePts)
                        outlinePaint.color = android.graphics.Color.WHITE
                        outlinePaint.strokeWidth = 14f
                    })
                    map.overlays.add(Polyline().apply {
                        setPoints(commutePts)
                        outlinePaint.color = 0xFF1E88E5.toInt()
                        outlinePaint.strokeWidth = 8f
                    })
                    for (sec in commute?.sections ?: emptyList()) {
                        val a = sec.fromIdx.coerceIn(0, commutePts.size - 1)
                        val b = sec.toIdx.coerceIn(0, commutePts.size - 1)
                        if (b - a < 1) continue
                        map.overlays.add(Polyline().apply {
                            setPoints(commutePts.subList(a, b + 1))
                            outlinePaint.color = when (sec.magnitude) {
                                1 -> 0xFFFDD835.toInt()
                                2 -> 0xFFFB8C00.toInt()
                                3 -> 0xFFE53935.toInt()
                                else -> 0xFF9E9E9E.toInt()
                            }
                            outlinePaint.strokeWidth = 8f
                        })
                    }
                }
                // Tapped-member traffic line: purple base + same jam overlays.
                val memberPts = memberRoute?.points ?: emptyList()
                if (trafficOn && memberPts.size >= 2) {
                    map.overlays.add(Polyline().apply {
                        setPoints(memberPts)
                        outlinePaint.color = android.graphics.Color.WHITE
                        outlinePaint.strokeWidth = 14f
                    })
                    map.overlays.add(Polyline().apply {
                        setPoints(memberPts)
                        outlinePaint.color = 0xFF7B1FA2.toInt()
                        outlinePaint.strokeWidth = 8f
                    })
                    for (sec in memberRoute?.sections ?: emptyList()) {
                        val a = sec.fromIdx.coerceIn(0, memberPts.size - 1)
                        val b = sec.toIdx.coerceIn(0, memberPts.size - 1)
                        if (b - a < 1) continue
                        map.overlays.add(Polyline().apply {
                            setPoints(memberPts.subList(a, b + 1))
                            outlinePaint.color = when (sec.magnitude) {
                                1 -> 0xFFFDD835.toInt()
                                2 -> 0xFFFB8C00.toInt()
                                3 -> 0xFFE53935.toInt()
                                else -> 0xFF9E9E9E.toInt()
                            }
                            outlinePaint.strokeWidth = 8f
                        })
                    }
                }
                // Follow-trip line (v2.89): green base + same jam overlays.
                val followPts = followRoute?.points ?: emptyList()
                if (followPts.size >= 2) {
                    map.overlays.add(Polyline().apply {
                        setPoints(followPts)
                        outlinePaint.color = android.graphics.Color.WHITE
                        outlinePaint.strokeWidth = 14f
                    })
                    map.overlays.add(Polyline().apply {
                        setPoints(followPts)
                        outlinePaint.color = 0xFF2E7D32.toInt()
                        outlinePaint.strokeWidth = 8f
                    })
                    for (sec in followRoute?.sections ?: emptyList()) {
                        val a = sec.fromIdx.coerceIn(0, followPts.size - 1)
                        val b = sec.toIdx.coerceIn(0, followPts.size - 1)
                        if (b - a < 1) continue
                        map.overlays.add(Polyline().apply {
                            setPoints(followPts.subList(a, b + 1))
                            outlinePaint.color = when (sec.magnitude) {
                                1 -> 0xFFFDD835.toInt()
                                2 -> 0xFFFB8C00.toInt()
                                3 -> 0xFFE53935.toInt()
                                else -> 0xFF9E9E9E.toInt()
                            }
                            outlinePaint.strokeWidth = 8f
                        })
                    }
                }
                map.invalidate()
                if (focusSeq != lastFocusSeq) {
                    lastFocusSeq = focusSeq
                    val target = focus
                    if (target != null) {
                        map.post {
                            map.controller.setZoom(16.0)
                            map.controller.setCenter(GeoPoint(target.lat, target.lng))
                        }
                    }
                } else if (points.isNotEmpty()) {
                    // Re-fit when the member SET changes (late joiners land
                    // on-screen); position updates never yank the camera.
                    val uids = locations.keys.toSet()
                    if (uids != fittedUids) {
                        fittedUids = uids
                        map.post { fitAll(map, points) }
                    }
                }
            },
            modifier = Modifier.fillMaxSize()
        )
        // Map style switcher + offline toggle.
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                tonalElevation = 4.dp,
                modifier = Modifier.clickable {
                    style = style.next()
                    saveMapStyle(context, style)
                    if (offlineMode) {
                        Toast.makeText(
                            context,
                            "Offline mode: only cached ${style.displayName} tiles will show",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            ) {
                Text(
                    style.chip,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                tonalElevation = 4.dp,
                modifier = Modifier.clickable {
                    offlineMode = !offlineMode
                    saveOfflineMode(context, offlineMode)
                    Toast.makeText(
                        context,
                        if (offlineMode) "Offline mode: cached maps only" else "Online mode",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            ) {
                Text(
                    if (offlineMode) "📴 Offline" else "📶 Online",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (trafficOn) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                tonalElevation = 4.dp,
                modifier = Modifier.clickable {
                    if (trafficOn) {
                        trafficOn = false
                    } else if (getTomTomKey(context).isBlank()) {
                        Toast.makeText(
                            context,
                            "Add your free TomTom key in Account settings",
                            Toast.LENGTH_LONG
                        ).show()
                    } else if (pickCommuteEndpoints(
                            places, LocalTime.now().hour,
                            getHomePlaceId(context), getWorkPlaceId(context)
                        ) == null
                    ) {
                        Toast.makeText(
                            context,
                            "Tag Home + Work in the Places tab",
                            Toast.LENGTH_LONG
                        ).show()
                    } else {
                        trafficOn = true
                    }
                }
            ) {
                Text(
                    "🚦 Traffic",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
            // Follow-trip button (v2.89): tap a member pin first, then follow.
            val fUid = focus?.uid
            if (fUid != null && followDest == null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    tonalElevation = 4.dp,
                    modifier = Modifier.clickable {
                        if (getTomTomKey(context).isBlank()) {
                            Toast.makeText(context, "Add your free TomTom key in Account settings", Toast.LENGTH_LONG).show()
                        } else if (places.isEmpty()) {
                            Toast.makeText(context, "Add a place in the Places tab first", Toast.LENGTH_LONG).show()
                        } else {
                            showFollowPicker = true
                        }
                    }
                ) {
                    Text(
                        "🧭 Follow",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
            }
            // Live commute chip: tap to fit the whole route.
            val commuteRoute = commute
            if (trafficOn && commuteRoute != null && commuteRoute.points.size >= 2) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        tonalElevation = 4.dp,
                        modifier = Modifier.clickable {
                            mapRef?.let { fitAll(it, commuteRoute.points) }
                        }
                    ) {
                        Text(
                            "🚗 ${commuteRoute.dirLabel} ${fmtRouteDist(commuteRoute.distanceM)} · ~${fmtRouteTime(commuteRoute.liveSec)}" +
                                if (commuteRoute.delaySec >= 120) " (+${commuteRoute.delaySec / 60} traffic)" else "",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            } else if (!offlineMode && getTomTomKey(context).isBlank() &&
                pickCommuteEndpoints(
                    places, LocalTime.now().hour,
                    getHomePlaceId(context), getWorkPlaceId(context)
                ) != null
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        tonalElevation = 4.dp,
                        modifier = Modifier.clickable {
                            Toast.makeText(
                                context,
                                "Add your free TomTom key in Account settings",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    ) {
                        Text(
                            "🚗 Traffic key?",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
            // Tapped-member traffic chip: tap to fit their route.
            val mRoute = memberRoute
            if (trafficOn && mRoute != null && mRoute.points.size >= 2) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.95f),
                        tonalElevation = 4.dp,
                        modifier = Modifier.clickable {
                            mapRef?.let { fitAll(it, mRoute.points) }
                        }
                    ) {
                        Text(
                            "🚗 $trafficName ${mRoute.dirLabel} · ~${fmtRouteTime(mRoute.liveSec)}" +
                                if (mRoute.delaySec >= 120) " (+${mRoute.delaySec / 60} traffic)" else "",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
            // Follow-trip chip (v2.89): tap to fit, ✕ to stop.
            val fRoute = followRoute
            val fDest = followDest
            if (fRoute != null && fDest != null && fRoute.points.size >= 2) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.95f),
                        tonalElevation = 4.dp,
                        modifier = Modifier.clickable {
                            mapRef?.let { fitAll(it, fRoute.points) }
                        }
                    ) {
                        Text(
                            "🧭 $followName → ${fDest.name} · ${fmtRouteDist(fRoute.distanceM)} · ~${fmtRouteTime(fRoute.liveSec)}",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        tonalElevation = 4.dp,
                        modifier = Modifier.clickable {
                            followRoute = null
                            followUid = null
                            followDestId = null
                        }
                    ) {
                        Text(
                            "✕",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
        // Required basemap attribution.
        Text(
            attributionFor(style),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(12.dp)
        )
    }

    // Follow-trip place picker (v2.89): saved places only.
    if (showFollowPicker) {
        val fUid2 = focus?.uid
        AlertDialog(
            onDismissRequest = { showFollowPicker = false },
            title = { Text("Follow to where?") },
            text = {
                Column {
                    val fName = fUid2?.let { names[it]?.takeIf { n -> n.isNotBlank() } }
                        ?: focus?.name?.takeIf { it.isNotBlank() } ?: "Family"
                    Text("Member: $fName", fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    places.forEach { place ->
                        TextButton(
                            onClick = {
                                if (fUid2 != null) {
                                    followUid = fUid2
                                    followRoute = null
                                    followDestId = place.id
                                    followName = fName.split(" ").first().take(12)
                                }
                                showFollowPicker = false
                            }
                        ) {
                            Text("📍 ${place.name}")
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showFollowPicker = false }) { Text("Cancel") }
            }
        )
    }

    if (dlActive) {
        AlertDialog(
            onDismissRequest = { /* must finish or cancel */ },
            title = { Text("Saving offline map") },
            text = {
                Column {
                    Text(dlText)
                    LinearProgressIndicator(
                        progress = { dlProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp)
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = {
                        runCatching { cacheMgr?.cancelAllJobs() }
                        dlActive = false
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

internal fun activityEmoji(activity: String): String = when (activity) {
    "driving" -> "🚗 "
    "walking" -> "🚶 "
    "running" -> "🏃 "
    "cycling" -> "🚗 "
    "still" -> "🧍 "
    else -> ""
}

internal fun activityLabel(activity: String): String = when (activity) {
    "driving" -> "Driving"
    "walking" -> "Walking"
    "running" -> "Running"
    "cycling" -> "Driving"
    "still" -> "Still"
    else -> "Moving"
}

/**
 * GPS-truth activity: phone sensors often report "still" in slow traffic
 * while the GPS clearly moves. Speed overrules a stale still/blank.
 */
internal fun effectiveActivity(activity: String, speedMps: Float): String {
    val kmh = if (speedMps >= 0) speedMps * 3.6f else -1f
    if ((activity == "still" || activity.isBlank()) && kmh >= 3f) {
        return if (kmh >= 8f) "driving" else "walking"
    }
    return activity
}

internal fun timeAgo(updatedAt: Long): String {
    val minutes = ((System.currentTimeMillis() - updatedAt) / 60_000L).coerceAtLeast(0)
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> "$minutes min ago"
        else -> "${minutes / 60} h ago"
    }
}
