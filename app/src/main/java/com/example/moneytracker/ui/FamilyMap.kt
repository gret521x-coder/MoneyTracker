package com.example.moneytracker.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.moneytracker.sync.MemberLocation
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay

/**
 * Interactive family map (OpenStreetMap — free, no API key).
 * Shows every sharing member as a tappable pin.
 */
@Composable
fun FamilyMap(
    locations: Map<String, MemberLocation>,
    names: Map<String, String>,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var mapRef by remember { mutableStateOf<MapView?>(null) }
    var fitted by remember { mutableStateOf(false) }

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
            mapRef?.onDetach()
            mapRef = null
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            factory = { ctx ->
                Configuration.getInstance().load(
                    ctx,
                    ctx.getSharedPreferences("osmdroid", Context.MODE_PRIVATE)
                )
                Configuration.getInstance().userAgentValue = ctx.packageName
                MapView(ctx).apply {
                    setTileSource(TileSourceFactory.MAPNIK)
                    setMultiTouchControls(true)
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
                map.overlays.removeAll { it is Marker }
                val points = mutableListOf<GeoPoint>()
                for ((uid, loc) in locations) {
                    val point = GeoPoint(loc.lat, loc.lng)
                    points.add(point)
                    val marker = Marker(map).apply {
                        position = point
                        title = names[uid]?.takeIf { it.isNotBlank() } ?: loc.name.ifBlank { "Family" }
                        snippet = "${activityEmoji(loc.activity)}${activityLabel(loc.activity)} · ${timeAgo(loc.updatedAt)}"
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    }
                    map.overlays.add(marker)
                }
                map.invalidate()
                if (!fitted && points.isNotEmpty()) {
                    fitted = true
                    map.post { fitAll(map, points) }
                }
            },
            modifier = Modifier.fillMaxSize()
        )
        FloatingActionButton(
            onClick = {
                val map = mapRef ?: return@FloatingActionButton
                val points = locations.values.map { GeoPoint(it.lat, it.lng) }
                map.post { fitAll(map, points) }
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp)
        ) {
            Icon(Icons.Filled.MyLocation, contentDescription = "Fit family")
        }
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
