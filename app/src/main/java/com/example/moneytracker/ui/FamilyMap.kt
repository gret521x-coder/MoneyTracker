package com.example.moneytracker.ui

import android.animation.ValueAnimator
import android.content.Context
import kotlin.math.roundToInt
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.view.animation.LinearInterpolator
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.moneytracker.BuildConfig
import com.example.moneytracker.sync.MemberLocation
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

private fun trailColorFor(uid: String): Int =
    trailColors[(uid.hashCode() and Int.MAX_VALUE) % trailColors.size]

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

/** Circular white-bordered pin drawable from a square photo bitmap. */
private fun circlePinDrawable(context: Context, bmp: Bitmap): Drawable =
    BitmapDrawable(context.resources, circlePinBitmap(context, bmp))

/** Pill text for the live activity badge (fresh but unknown = Live pill, else none). */
private fun badgeLabel(activity: String, kmh: Int, fresh: Boolean): String {
    val speed = if (kmh >= 0) " $kmh km/h" else ""
    return when (activity) {
        "driving" -> "\uD83D\uDE97$speed"
        "walking" -> "\uD83D\uDEB6$speed"
        "running" -> "\uD83C\uDFC3$speed"
        "cycling" -> "\uD83D\uDEB4$speed"
        "still" -> "\uD83E\uDDCD Still"
        else -> if (fresh) "Live" else ""
    }
}

/** Purple dot pin (avatar-style fallback when the member has no photo). */
private fun dotPinBitmap(context: Context, sizePx: Int): Bitmap {
    val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = android.graphics.Color.WHITE
    canvas.drawCircle(sizePx / 2f, sizePx / 2f, sizePx / 2f, paint)
    paint.color = 0xFF6750A4.toInt()
    val border = 3 * context.resources.displayMetrics.density
    canvas.drawCircle(sizePx / 2f, sizePx / 2f, sizePx / 2f - border, paint)
    return out
}

/**
 * Life360-style marker: a white pill with activity emoji + speed floating
 * above the member's photo circle (or a purple dot when no photo).
 */
private fun activityBadgeDrawable(
    context: Context,
    photo: Bitmap?,
    activity: String,
    kmh: Int,
    fresh: Boolean
): Drawable {
    val density = context.resources.displayMetrics.density
    val pinSize = (56 * density).toInt().coerceAtLeast(1)
    val label = badgeLabel(activity, kmh, fresh)
    if (label.isBlank()) {
        if (photo != null) return circlePinDrawable(context, photo)
        return BitmapDrawable(context.resources, dotPinBitmap(context, pinSize))
    }
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 13 * density
        color = android.graphics.Color.BLACK
        textAlign = Paint.Align.CENTER
    }
    val pillW = textPaint.measureText(label) + 20 * density
    val pillH = 28 * density
    val gap = 5 * density
    val w = maxOf(pillW.toInt(), pinSize)
    val h = (pillH + gap + pinSize).toInt()
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val pillLeft = (w - pillW) / 2f
    val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
    }
    canvas.drawRoundRect(pillLeft, 0f, pillLeft + pillW, pillH, pillH / 2f, pillH / 2f, pillPaint)
    val baseline = pillH / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
    canvas.drawText(label, w / 2f, baseline, textPaint)
    val pinTop = pillH + gap
    val pinBmp = if (photo != null) {
        circlePinBitmap(context, photo)
    } else {
        dotPinBitmap(context, pinSize)
    }
    canvas.drawBitmap(pinBmp, (w - pinBmp.width) / 2f, pinTop, null)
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
    dayTrails: Map<String, List<GeoPoint>> = emptyMap(),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val systemDark = isSystemInDarkTheme()
    var mapRef by remember { mutableStateOf<MapView?>(null) }
    var fitted by remember { mutableStateOf(false) }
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
    val trails = remember { mutableMapOf<String, MutableList<GeoPoint>>() }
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
        val fresh = System.currentTimeMillis() - loc.updatedAt < 60_000L
        val key = loc.activity + "|" + kmh + "|" + fresh + "|" + (bmp?.let { System.identityHashCode(it) } ?: 0)
        val cached = pinDrawables[uid]
        if (cached != null && cached.first == key) return cached.second
        return runCatching {
            activityBadgeDrawable(context, bmp, loc.activity, kmh, fresh)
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
                    setUseDataConnection(!offlineMode)
                    controller.setZoom(13.0)
                    runCatching {
                        val myOverlay = MyLocationNewOverlay(
                            GpsMyLocationProvider(ctx), this
                        )
                        myOverlay.enableMyLocation()
                        overlays.add(myOverlay)
                    }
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
                map.overlays.removeAll { it is Marker || it is Polyline }
                val points = mutableListOf<GeoPoint>()
                for ((uid, loc) in locations) {
                    val point = GeoPoint(loc.lat, loc.lng)
                    points.add(point)
                    // Breadcrumb trail (session-local).
                    val trail = trails.getOrPut(uid) { mutableListOf() }
                    if (trail.lastOrNull() != point) {
                        trail.add(point)
                        while (trail.size > TRAIL_MAX_POINTS) trail.removeAt(0)
                    }
                    val battery = if (loc.battery in 0..100) " · 🔋${loc.battery}%" else ""
                    val badge = badgePin(uid, loc)
                    val marker = Marker(map).apply {
                        title = names[uid]?.takeIf { it.isNotBlank() } ?: loc.name.ifBlank { "Family" }
                        snippet = "${activityEmoji(loc.activity)}${activityLabel(loc.activity)} · ${timeAgo(loc.updatedAt)}$battery"
                        if (badge != null) {
                            icon = badge
                        }
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    }
                    animateMarker(map, uid, marker, point)
                    map.overlays.add(marker)
                }
                // Today's persisted trails (from history) under the live session trails.
                for ((uid, dayTrail) in dayTrails) {
                    if (dayTrail.size < 2) continue
                    val dayLine = Polyline().apply {
                        setPoints(dayTrail)
                        outlinePaint.color = trailColorFor(uid)
                        outlinePaint.alpha = 110
                        outlinePaint.strokeWidth = 7f
                    }
                    map.overlays.add(0, dayLine)
                }
                // Draw trails under the pins.
                for ((uid, trail) in trails) {
                    if (trail.size < 2 || !locations.containsKey(uid)) continue
                    val line = Polyline().apply {
                        setPoints(trail.toList())
                        outlinePaint.color = trailColorFor(uid)
                        outlinePaint.strokeWidth = 10f
                    }
                    map.overlays.add(0, line)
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
                } else if (!fitted && points.isNotEmpty()) {
                    fitted = true
                    map.post { fitAll(map, points) }
                }
            },
            modifier = Modifier.fillMaxSize()
        )
        // Member quick-jump strip + map style switcher + offline toggle.
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            val sortedMembers = remember(locations, names) {
                locations.entries.sortedBy { (uid, loc) ->
                    (names[uid]?.takeIf { it.isNotBlank() } ?: loc.name).lowercase()
                }
            }
            if (sortedMembers.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(sortedMembers, key = { it.key }) { (uid, loc) ->
                        val displayName = names[uid]?.takeIf { it.isNotBlank() }
                            ?: loc.name.ifBlank { "Family" }
                        MemberStripChip(
                            name = displayName,
                            photo = photos[uid],
                            activity = loc.activity,
                            speedMps = loc.speedMps,
                            updatedAt = loc.updatedAt,
                            onTap = {
                                val map = mapRef ?: return@MemberStripChip
                                map.post {
                                    map.controller.setZoom(16.0)
                                    map.controller.setCenter(GeoPoint(loc.lat, loc.lng))
                                }
                            }
                        )
                    }
                }
            }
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
        // Save-offline + fit-all buttons.
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp)
        ) {
            SmallFloatingActionButton(
                onClick = { mapRef?.controller?.zoomIn() }
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Zoom in")
            }
            SmallFloatingActionButton(
                onClick = { mapRef?.controller?.zoomOut() }
            ) {
                Icon(Icons.Filled.Remove, contentDescription = "Zoom out")
            }
            SmallFloatingActionButton(
                onClick = {
                    val map = mapRef ?: return@SmallFloatingActionButton
                    startOfflineDownload(map)
                }
            ) {
                Icon(Icons.Filled.Download, contentDescription = "Save offline map")
            }
            FloatingActionButton(
                onClick = {
                    val map = mapRef ?: return@FloatingActionButton
                    val points = locations.values.map { GeoPoint(it.lat, it.lng) }
                    map.post { fitAll(map, points) }
                }
            ) {
                Icon(Icons.Filled.MyLocation, contentDescription = "Fit family")
            }
        }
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
    "cycling" -> "🚴 "
    "still" -> "🧍 "
    else -> ""
}

internal fun activityLabel(activity: String): String = when (activity) {
    "driving" -> "Driving"
    "walking" -> "Walking"
    "running" -> "Running"
    "cycling" -> "Cycling"
    "still" -> "Still"
    else -> "Moving"
}

internal fun timeAgo(updatedAt: Long): String {
    val minutes = ((System.currentTimeMillis() - updatedAt) / 60_000L).coerceAtLeast(0)
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> "$minutes min ago"
        else -> "${minutes / 60} h ago"
    }
}

/** Live speed in km/h, or -1 when the GPS fix carries no speed. */
private fun stripKmh(speedMps: Float): Int =
    if (speedMps >= 0) (speedMps * 3.6f).roundToInt() else -1

/**
 * Quick-jump member chip for the map strip: avatar + name + live
 * activity/speed. Tapping centers the map on that member.
 */
@Composable
private fun MemberStripChip(
    name: String,
    photo: Bitmap?,
    activity: String,
    speedMps: Float,
    updatedAt: Long,
    onTap: () -> Unit
) {
    val kmh = stripKmh(speedMps)
    val fresh = System.currentTimeMillis() - updatedAt < 60_000L
    val sub = when {
        activity == "still" -> "🧍 Still"
        activity.isNotBlank() && kmh >= 0 ->
            activityEmoji(activity).trim() + " $kmh km/h"
        activity.isNotBlank() -> activityEmoji(activity) + activityLabel(activity)
        else -> if (fresh) "🟢 Live" else "\u2026"
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
        tonalElevation = 4.dp,
        modifier = Modifier.clickable(onClick = onTap)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            if (photo != null) {
                Image(
                    photo.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                )
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(32.dp)
                        .background(
                            MaterialTheme.colorScheme.primaryContainer,
                            CircleShape
                        )
                ) {
                    Text(
                        name.trim().firstOrNull()?.uppercase() ?: "-",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            Column {
                Text(
                    name,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Text(
                    sub,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}
