package com.example.moneytracker.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.moneytracker.sync.FamilySync
import com.example.moneytracker.sync.MemberLocation
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.tasks.await

@Composable
fun FamilyScreen(session: SessionViewModel) {
    val context = LocalContext.current
    val familyId by session.familyId.collectAsState()
    val sharing by FamilySync.sharingEnabled.collectAsState()
    val memberUids by FamilySync.memberUids.collectAsState()
    val memberNames by FamilySync.memberNames.collectAsState()
    val locations by FamilySync.memberLocations.collectAsState()
    var myLatLng by remember { mutableStateOf<Pair<Double, Double>?>(null) }

    // Tap a member card to center the map on them.
    var focusUid by remember { mutableStateOf<String?>(null) }
    var focusSeq by remember { mutableIntStateOf(0) }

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
        if (granted) FamilySync.setSharing(context, true)
    }

    // One-shot own position for "X km away" labels.
    LaunchedEffect(familyId) {
        if (hasLocationPermission()) {
            runCatching {
                val loc = LocationServices.getFusedLocationProviderClient(context)
                    .lastLocation.await()
                if (loc != null) myLatLng = loc.latitude to loc.longitude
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
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Share my location", fontWeight = FontWeight.SemiBold)
                        Text(
                            "While ON, your family sees where you are — even with the app closed. Your last spot stays visible when you turn it off.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = sharing,
                        onCheckedChange = { on ->
                            if (!on) {
                                FamilySync.setSharing(context, false)
                            } else if (hasLocationPermission()) {
                                FamilySync.setSharing(context, true)
                            } else {
                                val perms = mutableListOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                                if (Build.VERSION.SDK_INT >= 29) {
                                    perms.add(Manifest.permission.ACTIVITY_RECOGNITION)
                                }
                                if (Build.VERSION.SDK_INT >= 33) {
                                    perms.add(Manifest.permission.POST_NOTIFICATIONS)
                                }
                                permissionLauncher.launch(perms.toTypedArray())
                            }
                        }
                    )
                }
            }
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1.5f)
        ) {
            FamilyMap(
                locations = locations,
                names = memberNames,
                focus = focusUid?.let { locations[it] },
                focusSeq = focusSeq,
                modifier = Modifier.fillMaxSize()
            )
        }

        Text(
            "Family members (${memberUids.size})",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (memberUids.isEmpty()) {
                item { Text("No members yet.") }
            } else {
                items(memberUids, key = { it }) { uid ->
                    MemberRow(
                        name = memberNames[uid]?.takeIf { it.isNotBlank() } ?: "Family member",
                        location = locations[uid],
                        myLatLng = myLatLng,
                        onFocus = {
                            focusUid = uid
                            focusSeq++
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun MemberRow(
    name: String,
    location: MemberLocation?,
    myLatLng: Pair<Double, Double>?,
    onFocus: () -> Unit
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
            // Avatar: initial letter in a theme-colored circle.
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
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
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(name, fontWeight = FontWeight.SemiBold)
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
                    val statusLine = if (live) {
                        "🟢 Live · ${activityEmoji(location.activity)}${activityLabel(location.activity)}"
                    } else {
                        "${activityEmoji(location.activity)}${activityLabel(location.activity)} · ${timeAgo(location.updatedAt)}"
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
                }
            }
            if (location != null) {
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
