// Copyright (c) 2026 Kevin D.L. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.location.Geocoder
import android.location.Location
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import android.app.NotificationManager
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.core.content.ContextCompat
import androidx.compose.ui.unit.dp
import com.example.moneytracker.sync.Checkin
import com.example.moneytracker.sync.FamilySync
import com.example.moneytracker.tracking.LocationShareService
import com.example.moneytracker.traffic.getHomePlaceId
import com.example.moneytracker.traffic.getWorkPlaceId
import com.example.moneytracker.traffic.saveHomePlaceId
import com.example.moneytracker.traffic.saveWorkPlaceId
import com.example.moneytracker.sync.DriveEvent
import com.example.moneytracker.sync.HistoryPoint
import com.example.moneytracker.sync.Trip
import com.example.moneytracker.sync.MemberLocation
import com.example.moneytracker.sync.Place
import com.example.moneytracker.sync.SosAlert
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.osmdroid.util.GeoPoint
import kotlinx.coroutines.withContext
import java.time.Instant
import kotlin.math.roundToInt
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun FamilyScreen(session: SessionViewModel) {
    val context = LocalContext.current
    val familyId by session.familyId.collectAsState()
    val memberUids by FamilySync.memberUids.collectAsState()
    val memberNames by FamilySync.memberNames.collectAsState()
    val locations by FamilySync.memberLocations.collectAsState()
    val places by FamilySync.places.collectAsState()
    val photos by FamilySync.photos.collectAsState()
    val me by session.user.collectAsState()
    val activeSos by FamilySync.activeSos.collectAsState()
    val checkins by FamilySync.checkins.collectAsState()
    val events by FamilySync.events.collectAsState()
    val polls by FamilySync.polls.collectAsState()
    val sharing by FamilySync.sharingEnabled.collectAsState()
    var dayTrails by remember { mutableStateOf<Map<String, List<HistoryPoint>>>(emptyMap()) }
    var tripRoute by remember { mutableStateOf<List<GeoPoint>>(emptyList()) }
    var tripTitle by remember { mutableStateOf("") }
    var pendingPlace by remember { mutableStateOf<GeoPoint?>(null) }
    var placeName by remember { mutableStateOf("") }
    var placeRadius by remember { mutableIntStateOf(200) }
    var placeSaving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var buzzCooldowns by remember { mutableStateOf(mapOf<String, Long>()) }
    var wakeTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var wakeSound by remember { mutableStateOf("siren") }
    var wakeForce by remember { mutableStateOf(false) }
    var wakeBusy by remember { mutableStateOf(false) }
    var wakeBlast by remember { mutableStateOf<Triple<String, String, Long>?>(null) }
    var wakeStopFor by remember { mutableStateOf<Pair<String, String>?>(null) }
    var wakeStopBusy by remember { mutableStateOf(false) }
    var myLatLng by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var subTab by remember { mutableIntStateOf(0) } // 0 Members, 1 History, 2 Places, 3 Events, 4 Stats, 5 Polls
    var renameName by remember { mutableStateOf<String?>(null) }

    fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            FamilySync.setSharing(context, true)
            Toast.makeText(context, "Location sharing on ✓", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Location permission needed to share", Toast.LENGTH_SHORT).show()
        }
    }

    // One-shot join/create confirmation.
    val notice by session.notice.collectAsState()
    LaunchedEffect(notice) {
        if (notice != null) {
            Toast.makeText(context, notice!!, Toast.LENGTH_LONG).show()
            session.clearNotice()
        }
    }

    // U-H2 (v2.93): Android 14+ fresh installs deny full-screen intent by
    // default, silently downgrading the siren to a heads-up. Re-check on
    // every resume so returning from Settings clears the card instantly.
    val fsiLifecycle = LocalLifecycleOwner.current.lifecycle
    var fsiDenied by remember { mutableStateOf(false) }
    DisposableEffect(fsiLifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) fsiDenied = !sirenFullScreenReady(context)
        }
        fsiLifecycle.addObserver(observer)
        onDispose { fsiLifecycle.removeObserver(observer) }
    }

    // Tap a member card (or history row) to center the map on them.
    var focusUid by remember { mutableStateOf<String?>(null) }
    var focusPoint by remember { mutableStateOf<MemberLocation?>(null) }
    var focusSeq by remember { mutableIntStateOf(0) }
    var downloadSeq by remember { mutableIntStateOf(0) }

    val latestCheckins = remember(checkins) {
        checkins.filter { System.currentTimeMillis() - it.at < 24 * 3600_000L }
            .groupBy { it.uid }
            .mapValues { (_, v) -> v.maxBy { it.at } ?: v.first() }
    }

    // Today's persisted trail per member (from saved history), fetched in parallel.
    LaunchedEffect(memberUids) {
        val startOfDay = LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault())
            .toInstant().toEpochMilli()
        dayTrails = memberUids.map { uid ->
            async {
                runCatching {
                    val pts = FamilySync.getHistory(uid)
                        .filter { it.at >= startOfDay }
                        .sortedBy { it.at }
                        .takeLast(200)
                    if (pts.size >= 2) uid to pts else null
                }.getOrNull()
            }
        }.awaitAll().filterNotNull().toMap()
    }

    val photoBitmaps = remember(photos) {
        photos.mapNotNull { (uid, b64) -> decodePhoto(b64)?.let { uid to it } }.toMap()
    }

    // One-shot own position for "X km away" labels.
    LaunchedEffect(familyId) {
        // Revive the tracker if the system killed it while sharing is on.
        FamilySync.resumeSharingIfEnabled(context)
        runCatching {
            val loc = LocationServices.getFusedLocationProviderClient(context)
                .lastLocation.await()
            if (loc != null) {
                myLatLng = loc.latitude to loc.longitude
                // Instant refresh: publish the fresh fix right away so pins un-stale on open.
                if (FamilySync.sharingEnabled.value) {
                    val speed = if (loc.hasSpeed()) loc.speed else -1f
                    FamilySync.publishLocation(
                        loc.latitude, loc.longitude,
                        FamilySync.deviceBattery(context), speed
                    )
                }
            }
        }
    }

    if (!session.configured || familyId == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Sign in and join a family to track members.")
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val sos = activeSos
        if (sos != null) {
            SosBanner(
                sos = sos,
                onView = {
                    focusUid = null
                    focusPoint = MemberLocation(
                        uid = sos.uid,
                        name = sos.name,
                        lat = sos.lat,
                        lng = sos.lng,
                        updatedAt = sos.at,
                        battery = sos.battery
                    )
                    focusSeq++
                },
                onResolve = {
                    scope.launch {
                        if (!FamilySync.resolveSos(sos.id)) {
                            Toast.makeText(context, "Resolve failed — check connection", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            )
        }
        if (!sharing) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "📍 You're invisible — family can't see you on the map",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            if (hasLocationPermission()) {
                                FamilySync.setSharing(context, true)
                                Toast.makeText(context, "Location sharing on ✓", Toast.LENGTH_SHORT).show()
                            } else {
                                permissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            }
                        }
                    ) {
                        Text("Enable")
                    }
                }
            }
        }
        val code = familyId
        if (memberUids.size <= 1 && code != null) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "👥 Only you here — code: $code",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("Family code", code))
                            Toast.makeText(context, "Code copied — send it to family", Toast.LENGTH_SHORT).show()
                        }
                    ) {
                        Text("Copy")
                    }
                }
            }
        }
        if (fsiDenied) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "🔔 Siren full-screen is off — alarms won't pop over the lock screen",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { openFullScreenSettings(context) }) {
                        Text("Enable")
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1.9f)
        ) {
            Card(
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(24.dp)
            ) {
                FamilyMap(
                locations = locations,
                names = memberNames,
                focus = focusPoint ?: focusUid?.let { locations[it] },
                focusSeq = focusSeq,
                photos = photoBitmaps,
                selfPhoto = me?.uid?.let { photoBitmaps[it] },
                myUid = me?.uid,
                dayTrails = dayTrails,
                tripRoute = tripRoute,
                places = places,
                pendingPlace = pendingPlace,
                onMapLongPress = { pendingPlace = it },
                downloadSeq = downloadSeq,
                modifier = Modifier.fillMaxSize()
                )
            }
            if (tripRoute.isNotEmpty()) {
                AssistChip(
                    onClick = {
                        tripRoute = emptyList()
                        tripTitle = ""
                    },
                    label = { Text("$tripTitle ✕") },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 8.dp)
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState())
        ) {
            FilterChip(
                selected = subTab == 0,
                onClick = { subTab = 0 },
                label = { Text("Members (${memberUids.size})") }
            )
            FilterChip(
                selected = subTab == 1,
                onClick = { subTab = 1 },
                label = { Text("History") }
            )
            FilterChip(
                selected = subTab == 2,
                onClick = { subTab = 2 },
                label = { Text("Places (${places.size})") }
            )
            FilterChip(
                selected = subTab == 3,
                onClick = { subTab = 3 },
                label = { Text("Events (${events.size})") }
            )
            FilterChip(
                selected = subTab == 4,
                onClick = { subTab = 4 },
                label = { Text("Stats") }
            )
            FilterChip(
                selected = subTab == 5,
                onClick = { subTab = 5 },
                label = { Text("Polls") }
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            when (subTab) {
                0 -> MembersList(
                    memberUids = memberUids,
                    blastingUid = wakeBlast?.takeIf {
                        System.currentTimeMillis() - it.third < 180_000L
                    }?.first,
                    memberNames = memberNames,
                    locations = locations,
                    places = places,
                    photoBitmaps = photoBitmaps,
                    myLatLng = myLatLng,
                    latestCheckins = latestCheckins,
                    myUid = me?.uid,
                    onWake = { uid, name ->
                        val b = wakeBlast
                        if (b != null && b.first == uid &&
                            System.currentTimeMillis() - b.third < 180_000L
                        ) {
                            wakeStopFor = uid to name
                        } else {
                            if (b != null && b.first == uid) wakeBlast = null
                            wakeTarget = uid to name
                        }
                    },
                    onBuzz = { uid, name ->
                        // Buzz cooldown (v2.90): 30 s per member, no spam cannons.
                        val now = System.currentTimeMillis()
                        val last = buzzCooldowns[uid] ?: 0L
                        if (now - last < 30_000L) {
                            Toast.makeText(context, "Buzz cooling down…", Toast.LENGTH_SHORT).show()
                        } else {
                            buzzCooldowns = buzzCooldowns + (uid to now)
                            scope.launch {
                                val ok = FamilySync.sendBuzz(uid)
                                Toast.makeText(
                                    context,
                                    if (ok) "Buzzed $name 📳" else "Buzz failed — check connection",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
                    onCheckin = { text ->
                        scope.launch {
                            val ok = FamilySync.sendCheckin(text)
                            Toast.makeText(
                                context,
                                if (ok) "Checked in ✓" else "Check-in failed — check connection",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    onFocus = { uid ->
                        focusPoint = null
                        focusUid = uid
                        focusSeq++
                    },
                    onRename = { renameName = it },
                    sharing = sharing,
                    onSaver = {
                        // Cloud flag decides the direction; the service
                        // no-ops both ways through flag lag, so a wrong
                        // guess here is harmless.
                        val asleep = me?.uid?.let { locations[it]?.saver } == true
                        if (asleep) LocationShareService.wakeNow(context)
                        else LocationShareService.sleepNow(context)
                    }
                )
                1 -> HistoryPanel(
                    memberUids = memberUids,
                    memberNames = memberNames,
                    onFocusPoint = { point ->
                        focusUid = null
                        focusPoint = point
                        focusSeq++
                    },
                    onShowTrip = { trip ->
                        tripTitle = "${activityEmoji(trip.activity)}${fmtDist(trip.distanceM)} · ${fmtDur(trip.endAt - trip.startAt)}"
                        tripRoute = trip.points.map { GeoPoint(it.lat, it.lng) }
                    }
                )
                2 -> PlacesPanel(
                    places = places,
                    onSaveOffline = { downloadSeq++ },
                    onFlyTo = { place ->
                        tripRoute = emptyList()
                        tripTitle = ""
                        focusUid = null
                        focusPoint = MemberLocation(
                            name = place.name,
                            lat = place.lat,
                            lng = place.lng,
                            updatedAt = System.currentTimeMillis()
                        )
                        focusSeq++
                    }
                )
                3 -> EventsPanel()
                4 -> StatsPanel(memberUids = memberUids, memberNames = memberNames)
                else -> PollsPanel(myUid = me?.uid)
            }
        }
    }
    if (renameName != null) {
        var newName by remember(renameName) { mutableStateOf(renameName!!) }
        AlertDialog(
            onDismissRequest = { renameName = null },
            title = { Text("Your display name") },
            text = {
                Column {
                    Text(
                        "Everyone in the family will see this.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it.take(30) },
                        label = { Text("Name") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = newName.isNotBlank(),
                    onClick = {
                        scope.launch {
                            val ok = FamilySync.renameMember(newName)
                            Toast.makeText(
                                context,
                                if (ok) "Name updated ✓" else "Couldn't save — check connection",
                                Toast.LENGTH_SHORT
                            ).show()
                            if (ok) renameName = null
                        }
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameName = null }) { Text("Cancel") }
            }
        )
    }
    val pending = pendingPlace
    if (pending != null) {
        AlertDialog(
            onDismissRequest = { pendingPlace = null },
            title = { Text("Save this place?") },
            text = {
                Column {
                    OutlinedTextField(
                        value = placeName,
                        onValueChange = { placeName = it },
                        label = { Text("Place name (Home, School…)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(100, 200, 500).forEach { r ->
                            FilterChip(
                                selected = placeRadius == r,
                                onClick = { placeRadius = r },
                                label = { Text("±${r} m") }
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        String.format(Locale.US, "%.5f, %.5f", pending.latitude, pending.longitude),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !placeSaving,
                    onClick = {
                        scope.launch {
                            placeSaving = true
                            runCatching {
                                if (placeName.isBlank()) throw IllegalStateException("Name the place first")
                                val saved = FamilySync.addPlace(
                                    placeName.trim(), pending.latitude, pending.longitude, placeRadius
                                )
                                if (!saved) throw IllegalStateException("Save failed — check connection & rules")
                                Toast.makeText(context, "Place saved 📍", Toast.LENGTH_SHORT).show()
                                placeName = ""
                                pendingPlace = null
                            }.onFailure {
                                Toast.makeText(context, it.message ?: "Save failed", Toast.LENGTH_SHORT).show()
                            }
                            placeSaving = false
                        }
                    }
                ) {
                    Text(if (placeSaving) "Saving…" else "Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingPlace = null }) {
                    Text("Cancel")
                }
            }
        )
    }
    val target = wakeTarget
    if (target != null) {
        AlertDialog(
            onDismissRequest = { if (!wakeBusy) wakeTarget = null },
            title = { Text("Wake ${target.second} up?") },
            text = {
                Column {
                    Text("Their phone will blast the siren until they solve the math challenge. \uD83D\uDE08")
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = wakeSound == "siren",
                            onClick = { wakeSound = "siren" },
                            label = { Text("\uD83D\uDEA8 Siren") }
                        )
                        FilterChip(
                            selected = wakeSound == "beeps",
                            onClick = { wakeSound = "beeps" },
                            label = { Text("⏰ Beeps") }
                        )
                        FilterChip(
                            selected = wakeSound == "baby",
                            onClick = { wakeSound = "baby" },
                            label = { Text("😭 Baby") }
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    FilterChip(
                        selected = wakeForce,
                        onClick = { wakeForce = !wakeForce },
                        label = { Text("🔥 Max violence") }
                    )
                    if (wakeForce) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Forces full Eater mode on their phone even if it's OFF. Needs the new update on their side.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !wakeBusy,
                    onClick = {
                        scope.launch {
                            wakeBusy = true
                            val ok = FamilySync.sendAlarm(target.first, wakeSound, wakeForce)
                            Toast.makeText(
                                context,
                                if (ok && wakeForce) "🔥 Max blast sent" else if (ok) "Alarm sent \uD83D\uDEA8" else "Send failed — check connection",
                                Toast.LENGTH_SHORT
                            ).show()
                            wakeBusy = false
                            if (ok) {
                                wakeTarget = null
                                wakeForce = false
                                wakeBlast = Triple(target.first, target.second, System.currentTimeMillis())
                                wakeStopFor = target.first to target.second
                            }
                        }
                    }
                ) {
                    Text(if (wakeBusy) "Sending…" else "Blast it")
                }
            },
            dismissButton = {
                TextButton(onClick = { wakeTarget = null }) {
                    Text("Cancel")
                }
            }
        )
    }
    val stopFor = wakeStopFor
    if (stopFor != null) {
        AlertDialog(
            onDismissRequest = { if (!wakeStopBusy) wakeStopFor = null },
            title = { Text("🔊 Blasting ${stopFor.second}") },
            text = {
                Column {
                    Text("Siren ringing on their phone. Changed your mind?")
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Stop kills the siren + math screen remotely. Otherwise it rings up to 3 minutes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !wakeStopBusy,
                    onClick = {
                        scope.launch {
                            wakeStopBusy = true
                            val stopped = FamilySync.cancelAlarmsTo(stopFor.first)
                            Toast.makeText(
                                context,
                                if (stopped) "Alarm stopped ⏹" else "Stop failed — check connection",
                                Toast.LENGTH_SHORT
                            ).show()
                            wakeStopBusy = false
                            if (stopped) {
                                wakeBlast = null
                                wakeStopFor = null
                            }
                        }
                    }
                ) {
                    Text(if (wakeStopBusy) "Stopping…" else "Stop it")
                }
            },
            dismissButton = {
                TextButton(onClick = { wakeStopFor = null }) {
                    Text("Leave it ringing")
                }
            }
        )
    }
}

private val checkinPresets = listOf(
    "On my way home 🏠",
    "Nasa work na 💼",
    "OTW 🚗",
    "Traffic 😩"
)

/** U-H2 (v2.93): true when the siren is allowed to pop full-screen. */
private fun sirenFullScreenReady(context: android.content.Context): Boolean {
    if (Build.VERSION.SDK_INT < 34) return true
    return runCatching {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.canUseFullScreenIntent()
    }.getOrDefault(true)
}

/** U-H2 (v2.93): deepest settings screen that can grant the permission. */
private fun openFullScreenSettings(context: android.content.Context) {
    val intent = if (Build.VERSION.SDK_INT >= 34) {
        Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
            data = Uri.parse("package:${context.packageName}")
        }
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
    }
    runCatching { context.startActivity(intent) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MembersList(
    memberUids: List<String>,
    memberNames: Map<String, String>,
    locations: Map<String, MemberLocation>,
    places: List<Place>,
    photoBitmaps: Map<String, Bitmap>,
    myLatLng: Pair<Double, Double>?,
    latestCheckins: Map<String, Checkin>,
    myUid: String?,
    blastingUid: String?,
    onCheckin: (String) -> Unit,
    onWake: (String, String) -> Unit,
    onBuzz: (String, String) -> Unit,
    onFocus: (String) -> Unit,
    onRename: (String) -> Unit,
    sharing: Boolean,
    onSaver: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        stickyHeader {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(bottom = 4.dp)
            ) {
                Text(
                    "Check in with one tap:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    checkinPresets.forEach { preset ->
                        FilterChip(
                            selected = false,
                            onClick = { onCheckin(preset) },
                            label = { Text(preset) }
                        )
                    }
                }
            }
        }
        if (memberUids.isEmpty()) {
            item { Text("No members yet.") }
        } else {
            items(memberUids, key = { it }) { uid ->
                val displayName = memberNames[uid]?.takeIf { it.isNotBlank() }
                    ?: locations[uid]?.name?.takeIf { it.isNotBlank() } ?: "Family member"
                val atPlace = locations[uid]?.let { loc ->
                    places.firstOrNull { p ->
                        p.radius > 0 && GeoPoint(loc.lat, loc.lng)
                            .distanceToAsDouble(GeoPoint(p.lat, p.lng)) <= p.radius
                    }?.name?.takeIf { it.isNotBlank() }
                }
                MemberRow(
                    name = displayName,
                    location = locations[uid],
                    photo = photoBitmaps[uid],
                    myLatLng = myLatLng,
                    checkin = latestCheckins[uid],
                    currentPlace = atPlace,
                    showWake = uid != myUid,
                    blasting = uid == blastingUid,
                    onWake = { onWake(uid, displayName) },
                    onBuzz = { onBuzz(uid, displayName) },
                    onFocus = { onFocus(uid) },
                    canRename = uid == myUid,
                    onRename = { onRename(displayName) },
                    showSaver = uid == myUid && sharing,
                    onSaver = onSaver
                )
            }
        }
    }
}

@Composable
private fun MemberRow(
    name: String,
    location: MemberLocation?,
    photo: Bitmap?,
    myLatLng: Pair<Double, Double>?,
    checkin: Checkin?,
    currentPlace: String?,
    showWake: Boolean,
    blasting: Boolean,
    onWake: () -> Unit,
    onBuzz: () -> Unit,
    onFocus: () -> Unit,
    canRename: Boolean,
    onRename: () -> Unit,
    showSaver: Boolean,
    onSaver: () -> Unit
) {
    val context = LocalContext.current
    Card(
        onClick = { if (location != null) onFocus() },
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Avatar(name = name, photo = photo, sizeDp = 48)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // One line, always: name + At-tag share a single Text so
                    // long names ellipsize instead of wrapping the row.
                    Text(
                        buildAnnotatedString {
                            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                                append(name)
                            }
                            if (!currentPlace.isNullOrBlank()) {
                                withStyle(
                                    SpanStyle(
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = MaterialTheme.typography.bodySmall.fontSize
                                    )
                                ) {
                                    append(" · At $currentPlace")
                                }
                            }
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (canRename) {
                        IconButton(
                            onClick = onRename,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                Icons.Filled.Edit,
                                contentDescription = "Rename",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
                if (location == null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Not sharing yet",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Spacer(Modifier.height(2.dp))
                    val live = System.currentTimeMillis() - location.updatedAt < 60_000L
                    val speedKmh = if (location.speedMps >= 0) (location.speedMps * 3.6f).roundToInt() else -1
                    val act = effectiveActivity(location.activity, location.speedMps)
                    val speedBit = if (speedKmh >= 0 && (live || act != "still")) {
                        " · $speedKmh km/h"
                    } else ""
                    // Saver (v2.95): asleep phone shows the tag, never fake-Live.
                    val saverBit = if (location.saver) "🌱 Saver on · " else ""
                    val statusLine = if (live && !location.saver) {
                        "🟢 Live · ${activityEmoji(act)}${activityLabel(act)}$speedBit"
                    } else {
                        "$saverBit${activityEmoji(act)}${activityLabel(act)}$speedBit · ${timeAgo(location.updatedAt)}"
                    }
                    Text(
                        statusLine,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        listOfNotNull(
                            distanceText(myLatLng, location),
                            batteryText(location.battery)
                        ).joinToString(" · ").ifEmpty { " " },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (checkin != null) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "💬 ${checkin.text}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
            if (showWake) {
                TextButton(onClick = onWake) {
                    Text(if (blasting) "⏹" else "⏰")
                }
                // Buzz (v2.90): gentle vibrate nudge beside the siren.
                TextButton(onClick = onBuzz) {
                    Text("📳")
                }
            }
            if (location != null) {
                // Saver toggle (v2.95): my card only — sleep now / wake now.
                if (showSaver) {
                    TextButton(onClick = onSaver) {
                        Text("🌱")
                    }
                }
                TextButton(
                    onClick = {
                        val uri = Uri.parse(
                            "geo:0,0?q=${location.lat},${location.lng}(${Uri.encode(name)})"
                        )
                        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        runCatching { context.startActivity(intent) }
                    }
                ) {
                    Text("Maps")
                }
            }
        }
    }
}

@Composable
private fun Avatar(name: String, photo: Bitmap?, sizeDp: Int) {
    if (photo != null) {
        Image(
            photo.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(CircleShape)
        )
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(sizeDp.dp)
                .background(
                    MaterialTheme.colorScheme.primaryContainer,
                    CircleShape
                )
        ) {
            Text(
                name.trim().firstOrNull()?.uppercase() ?: "•",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
private fun HistoryPanel(
    memberUids: List<String>,
    memberNames: Map<String, String>,
    onFocusPoint: (MemberLocation) -> Unit,
    onShowTrip: (Trip) -> Unit
) {
    val context = LocalContext.current
    var selectedUid by remember(memberUids) { mutableStateOf(memberUids.firstOrNull()) }
    var points by remember { mutableStateOf<List<HistoryPoint>?>(null) }
    var trips by remember { mutableStateOf<List<Trip>?>(null) }
    val geoLabels = remember { mutableStateMapOf<String, String>() }

    LaunchedEffect(selectedUid) {
        val uid = selectedUid
        points = null
        trips = null
        if (uid != null) {
            points = FamilySync.getHistory(uid)
            trips = FamilySync.getTrips(uid)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState())
        ) {
            memberUids.forEach { uid ->
                FilterChip(
                    selected = selectedUid == uid,
                    onClick = { selectedUid = uid },
                    label = { Text(memberNames[uid]?.takeIf { it.isNotBlank() } ?: "Member") }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        val loaded = points
        when {
            selectedUid == null -> Text("No members yet.")
            loaded == null -> Text(
                "Loading…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            loaded.isEmpty() -> Text(
                "No history yet — keep sharing and check back.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val tripList = trips
                if (!tripList.isNullOrEmpty()) {
                    item(key = "trips-header") {
                        Text("Trips", fontWeight = FontWeight.SemiBold)
                    }
                    items(tripList, key = { "trip-${it.id}" }) { trip ->
                        TripCard(
                            trip = trip,
                            geoLabels = geoLabels,
                            onShow = { onShowTrip(trip) }
                        )
                    }
                    item(key = "points-header") {
                        Text("Checkpoints", fontWeight = FontWeight.SemiBold)
                    }
                }
                items(loaded, key = { "${it.at}-${it.lat}-${it.lng}" }) { p ->
                    val key = "${p.lat},${p.lng}"
                    LaunchedEffect(key) {
                        if (!geoLabels.containsKey(key)) {
                            geoLabels[key] = geocodeLabel(context, p.lat, p.lng)
                        }
                    }
                    Card(
                        onClick = {
                            onFocusPoint(
                                MemberLocation(
                                    uid = selectedUid!!,
                                    name = memberNames[selectedUid] ?: "",
                                    lat = p.lat,
                                    lng = p.lng,
                                    updatedAt = p.at,
                                    activity = p.activity,
                                    battery = p.battery
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Text(
                                "${activityEmoji(p.activity)}${fmtTime(p.at)}",
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                geoLabels[key] ?: key,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class MemberStats(
    val uid: String,
    val name: String,
    val trips: Int,
    val km: Float,
    val driveMs: Long,
    val topKmh: Int,
    val longestM: Float
)

@Composable
private fun StatsPanel(
    memberUids: List<String>,
    memberNames: Map<String, String>
) {
    var rows by remember { mutableStateOf<List<MemberStats>?>(null) }
    var drives by remember { mutableStateOf<List<DriveEvent>?>(null) }

    LaunchedEffect(memberUids) {
        rows = null
        drives = null
        val cutoff = System.currentTimeMillis() - 7 * 24 * 3600_000L
        rows = memberUids.map { uid ->
            async {
                val trips = FamilySync.getTrips(uid).filter { it.endAt >= cutoff }
                MemberStats(
                    uid = uid,
                    name = memberNames[uid]?.takeIf { it.isNotBlank() } ?: "Member",
                    trips = trips.size,
                    km = trips.sumOf { it.distanceM.toDouble() }.toFloat() / 1000f,
                    driveMs = trips.sumOf { it.endAt - it.startAt },
                    topKmh = trips.maxOfOrNull { it.maxKmh } ?: 0,
                    longestM = trips.maxOfOrNull { it.distanceM } ?: 0f
                )
            }
        }.awaitAll()
        drives = FamilySync.getDriveEvents(10)
    }

    val loaded = rows
    when {
        memberUids.isEmpty() -> Text("No members yet.")
        loaded == null -> Text(
            "Loading…",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val champs = loaded.filter { it.trips > 0 }
            if (champs.isNotEmpty()) {
                item(key = "crowns") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Text("🏆 This week", fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            val speedKing = champs.maxByOrNull { it.topKmh }!!
                            val roadWarrior = champs.maxByOrNull { it.km }!!
                            Text("🏎️ Speed: ${speedKing.name} · ${speedKing.topKmh} km/h")
                            Text("🛣️ Distance: ${roadWarrior.name} · ${fmtKm(roadWarrior.km)}")
                        }
                    }
                }
            }
            items(loaded, key = { it.uid }) { r ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(r.name, fontWeight = FontWeight.SemiBold)
                        if (r.trips == 0) {
                            Text(
                                "No drives this week.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Text("${r.trips} trips · ${fmtKm(r.km)} · ${fmtDur(r.driveMs)}")
                            Text(
                                "max ${r.topKmh} km/h · longest ${fmtDist(r.longestM)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            val feed = drives
            if (!feed.isNullOrEmpty()) {
                item(key = "feed-header") {
                    Text("Recent drives", fontWeight = FontWeight.SemiBold)
                }
                items(feed, key = { it.id }) { ev ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            driveFeedLine(ev),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }
}

private fun fmtKm(km: Float): String =
    if (km < 10) String.format(Locale.US, "%.1f km", km)
    else "${km.roundToInt()} km"

private fun driveFeedLine(ev: DriveEvent): String = when (ev.type) {
    "started" -> "🚗 ${ev.name} started driving · ${fmtTime(ev.at)}"
    "finished" -> "🏁 ${ev.name}: ${fmtDist(ev.distanceM)} in ${fmtDur(ev.durationS * 1000L)} · ${fmtTime(ev.at)}"
    "overspeed" -> "🏎️ ${ev.name} hit ${ev.kmh} km/h · ${fmtTime(ev.at)}"
    else -> "🚗 ${ev.name} · ${fmtTime(ev.at)}"
}

@Composable
private fun TripCard(
    trip: Trip,
    geoLabels: MutableMap<String, String>,
    onShow: () -> Unit
) {
    val context = LocalContext.current
    val fromKey = "${trip.startLat},${trip.startLng}"
    val toKey = "${trip.endLat},${trip.endLng}"
    LaunchedEffect(fromKey) {
        if (!geoLabels.containsKey(fromKey)) {
            geoLabels[fromKey] = geocodeLabel(context, trip.startLat, trip.startLng)
        }
    }
    LaunchedEffect(toKey) {
        if (!geoLabels.containsKey(toKey)) {
            geoLabels[toKey] = geocodeLabel(context, trip.endLat, trip.endLng)
        }
    }
    Card(onClick = onShow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                "${activityEmoji(trip.activity)}${fmtTime(trip.startAt)} → ${fmtTime(trip.endAt)}",
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(2.dp))
            Text(
                "${fmtDist(trip.distanceM)} · ${fmtDur(trip.endAt - trip.startAt)} · max ${trip.maxKmh} km/h",
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(2.dp))
            Text(
                "${geoLabels[fromKey] ?: fromKey} → ${geoLabels[toKey] ?: toKey}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun fmtDist(meters: Float): String =
    if (meters < 1000) "${meters.roundToInt()} m"
    else String.format(Locale.US, "%.1f km", meters / 1000f)

private fun fmtDur(ms: Long): String {
    val min = (ms / 60_000L).coerceAtLeast(0)
    return if (min < 60) "$min min" else "${min / 60} h ${min % 60} min"
}

@Composable
private fun PlacesPanel(
    places: List<Place>,
    onSaveOffline: () -> Unit,
    onFlyTo: (Place) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showForm by remember { mutableStateOf(false) }
    var homeId by remember { mutableStateOf(getHomePlaceId(context)) }
    var workId by remember { mutableStateOf(getWorkPlaceId(context)) }
    var name by remember { mutableStateOf("") }
    var radius by remember { mutableIntStateOf(200) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Text(
                "Long-press the map to pin a place anywhere · tap one to fly there. Arrivals notify the family — keep sharing ON. Tag 🏠 Home + 🏢 Work for the traffic line.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        item {
            Button(
                onClick = onSaveOffline,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("⏬ Save visible map for offline")
            }
        }
        items(places, key = { it.id }) { place ->
            Card(
                onClick = { onFlyTo(place) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("📍 ${place.name}", fontWeight = FontWeight.SemiBold)
                        Text(
                            "±${place.radius} m",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = homeId == place.id,
                                onClick = {
                                    homeId = if (homeId == place.id) "" else place.id
                                    saveHomePlaceId(context, homeId)
                                },
                                label = { Text("🏠 Home") }
                            )
                            FilterChip(
                                selected = workId == place.id,
                                onClick = {
                                    workId = if (workId == place.id) "" else place.id
                                    saveWorkPlaceId(context, workId)
                                },
                                label = { Text("🏢 Work") }
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            scope.launch {
                                val ok = FamilySync.deletePlace(place.id)
                                if (ok) {
                                    if (homeId == place.id) {
                                        homeId = ""
                                        saveHomePlaceId(context, "")
                                    }
                                    if (workId == place.id) {
                                        workId = ""
                                        saveWorkPlaceId(context, "")
                                    }
                                } else {
                                    Toast.makeText(context, "Delete failed \u2014 check connection & rules", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete place")
                    }
                }
            }
        }
        if (showForm) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Place name (Home, School…)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(100, 200, 500).forEach { r ->
                                FilterChip(
                                    selected = radius == r,
                                    onClick = { radius = r },
                                    label = { Text("±${r} m") }
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Uses your current location.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (message != null) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                message!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                enabled = !saving,
                                onClick = {
                                    scope.launch {
                                        saving = true
                                        message = null
                                        runCatching {
                                            if (name.isBlank()) throw IllegalStateException("Name the place first")
                                            val loc = LocationServices.getFusedLocationProviderClient(context)
                                                .lastLocation.await()
                                                ?: throw IllegalStateException("No location yet — turn sharing on first")
                                            val saved = FamilySync.addPlace(name.trim(), loc.latitude, loc.longitude, radius)
                                            if (!saved) throw IllegalStateException("Save failed \u2014 publish the new Firestore rules?")
                                            name = ""
                                            showForm = false
                                        }.onFailure { message = it.message }
                                        saving = false
                                    }
                                }
                            ) {
                                Text(if (saving) "Saving…" else "Save here")
                            }
                            TextButton(onClick = { showForm = false }) {
                                Text("Cancel")
                            }
                        }
                    }
                }
            }
        } else {
            item {
                Button(onClick = { showForm = true }) {
                    Text("＋ Add this place")
                }
            }
        }
    }
}

@Composable
private fun SosBanner(
    sos: SosAlert,
    onView: () -> Unit,
    onResolve: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "🆘 SOS from ${sos.name.ifBlank { "Family" }}",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    "${timeAgo(sos.at)} · tap View to locate",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            TextButton(onClick = onView) { Text("View") }
            TextButton(onClick = onResolve) { Text("Resolve") }
        }
    }
}

private fun decodePhoto(b64: String): Bitmap? = runCatching {
    val bytes = Base64.decode(b64, Base64.DEFAULT)
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
}.getOrNull()

private suspend fun geocodeLabel(context: Context, lat: Double, lng: Double): String {
    val fallback = String.format(Locale.US, "%.4f, %.4f", lat, lng)
    return withContext(Dispatchers.IO) {
        runCatching {
            @Suppress("DEPRECATION")
            val results = Geocoder(context, Locale.getDefault())
                .getFromLocation(lat, lng, 1) ?: emptyList()
            val a = results.firstOrNull() ?: return@runCatching fallback
            val street = a.thoroughfare ?: a.subLocality ?: ""
            val area = a.locality ?: a.adminArea ?: ""
            listOf(street, area).filter { it.isNotBlank() }.joinToString(", ").ifBlank { fallback }
        }.getOrDefault(fallback)
    }
}

private fun fmtTime(at: Long): String = runCatching {
    DateTimeFormatter.ofPattern("MMM d · h:mm a", Locale.US).format(
        Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
    )
}.getOrDefault("")

private fun batteryText(battery: Int): String? =
    if (battery in 0..100) "🔋 $battery%" else null

private fun distanceText(
    mine: Pair<Double, Double>?,
    theirs: MemberLocation
): String? {
    if (mine == null) return null
    val results = FloatArray(1)
    Location.distanceBetween(mine.first, mine.second, theirs.lat, theirs.lng, results)
    val meters = results[0]
    return if (meters < 1000) {
        "${meters.toInt()} m away"
    } else {
        String.format(java.util.Locale.US, "%.1f km away", meters / 1000f)
    }
}
