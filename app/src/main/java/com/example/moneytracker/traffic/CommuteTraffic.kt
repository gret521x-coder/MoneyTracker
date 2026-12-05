// Copyright (c) 2026 gret521x-coder. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.traffic

import android.content.Context
import com.example.moneytracker.sync.Place
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.osmdroid.util.GeoPoint
import java.net.HttpURLConnection
import java.net.URL

private const val PREFS = "commute_traffic"
private const val KEY_TOMTOM = "tomtom_key"
private const val KEY_HOME = "home_place_id"
private const val KEY_WORK = "work_place_id"

/** Free key from developer.tomtom.com — stored on this phone only. */
fun getTomTomKey(context: Context): String =
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getString(KEY_TOMTOM, "")?.trim() ?: ""

fun saveTomTomKey(context: Context, key: String) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .edit().putString(KEY_TOMTOM, key.trim()).apply()
}

fun clearTomTomKey(context: Context) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .edit().remove(KEY_TOMTOM).apply()
}

/** Places-tab tags: which saved place is Home / Work for the traffic line. */
fun getHomePlaceId(context: Context): String =
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getString(KEY_HOME, "") ?: ""

fun saveHomePlaceId(context: Context, id: String) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        .apply { if (id.isBlank()) remove(KEY_HOME) else putString(KEY_HOME, id) }
        .apply()
}

fun getWorkPlaceId(context: Context): String =
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getString(KEY_WORK, "") ?: ""

fun saveWorkPlaceId(context: Context, id: String) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        .apply { if (id.isBlank()) remove(KEY_WORK) else putString(KEY_WORK, id) }
        .apply()
}

/** Live-traffic slice of the route: point range + jam size 1-4. */
data class TrafficSection(val fromIdx: Int, val toIdx: Int, val magnitude: Int)

data class CommuteRoute(
    val points: List<GeoPoint>,
    val sections: List<TrafficSection>,
    val distanceM: Int,
    val liveSec: Int,
    val delaySec: Int,
    val dirLabel: String // e.g. "🏢→🏠"
)

data class CommuteEndpoints(
    val from: Place,
    val to: Place,
    val dirLabel: String,
    val key: String // changes when endpoints/direction change
)

/**
 * Reads Work/Home from saved places by name. Mornings (before noon) run
 * Home→Work, afternoons/evenings run Work→Home.
 */
fun pickCommuteEndpoints(
    places: List<Place>,
    hour: Int,
    homeId: String = "",
    workId: String = ""
): CommuteEndpoints? {
    // Explicit tags win (Places tab chips); name-guessing is the fallback.
    val home = places.firstOrNull { homeId.isNotBlank() && it.id == homeId }
        ?: places.firstOrNull { p ->
            val n = p.name.lowercase()
            "home" in n || "house" in n || "bahay" in n
        } ?: return null
    val work = places.firstOrNull { workId.isNotBlank() && it.id == workId }
        ?: places.firstOrNull { p ->
            val n = p.name.lowercase()
            "work" in n || "office" in n || "opisina" in n
        } ?: return null
    return if (hour < 12) {
        CommuteEndpoints(home, work, "🏠→🏢", "${home.id}>${work.id}")
    } else {
        CommuteEndpoints(work, home, "🏢→🏠", "${work.id}>${home.id}")
    }
}

/**
 * Live route via TomTom (1 free-tier call): geometry + TRAFFIC sections for
 * jam colors + live ETA. Null on any failure — the map just shows no line.
 */
suspend fun fetchCommuteRoute(
    fromLat: Double,
    fromLng: Double,
    toLat: Double,
    toLng: Double,
    key: String,
    dirLabel: String
): CommuteRoute? = withContext(Dispatchers.IO) {
    runCatching {
        val url =
            "https://api.tomtom.com/routing/1/calculateRoute/" +
                "$fromLat,$fromLng:$toLat,$toLng/json" +
                "?key=$key&traffic=true&travelMode=car&sectionType=traffic"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 15_000
            requestMethod = "GET"
        }
        if (conn.responseCode != HttpURLConnection.HTTP_OK) return@runCatching null
        val route = JSONObject(conn.inputStream.bufferedReader().readText())
            .getJSONArray("routes").getJSONObject(0)
        val summary = route.getJSONObject("summary")
        val pts = route.getJSONArray("legs").getJSONObject(0).getJSONArray("points")
        val points = (0 until pts.length()).map { i ->
            val p = pts.getJSONObject(i)
            GeoPoint(p.getDouble("latitude"), p.getDouble("longitude"))
        }
        if (points.size < 2) return@runCatching null
        val sections = mutableListOf<TrafficSection>()
        route.optJSONArray("sections")?.let { arr ->
            for (i in 0 until arr.length()) {
                val s = arr.getJSONObject(i)
                if (s.optString("sectionType") != "TRAFFIC") continue
                val mag = s.optInt("magnitudeOfDelay", 0)
                if (mag < 1) continue
                val a = s.optInt("startPointIndex", -1).coerceIn(0, points.size - 1)
                val b = s.optInt("endPointIndex", -1).coerceIn(0, points.size - 1)
                if (b > a) sections.add(TrafficSection(a, b, mag.coerceIn(1, 4)))
            }
        }
        CommuteRoute(
            points = points,
            sections = sections,
            distanceM = summary.optInt("lengthInMeters", 0),
            liveSec = summary.optInt("travelTimeInSeconds", 0),
            delaySec = summary.optInt("trafficDelayInSeconds", 0),
            dirLabel = dirLabel
        )
    }.getOrNull()
}

/** "8.2 km" / "25 min" / "1 h 5 min" formatters for the map chip. */
fun fmtRouteDist(m: Int): String = "%.1f km".format(m / 1000.0)

fun fmtRouteTime(sec: Int): String {
    val min = (sec + 30) / 60
    return if (min < 60) "$min min" else "${min / 60} h ${min % 60} min"
}
