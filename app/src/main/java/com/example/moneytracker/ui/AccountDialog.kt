// Copyright (c) 2026 Kevin D.L. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Switch
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.moneytracker.BuildConfig
import com.example.moneytracker.ai.clearApiKey
import com.example.moneytracker.ai.getApiKey
import com.example.moneytracker.ai.getModel
import com.example.moneytracker.ai.modelLabel
import com.example.moneytracker.ai.saveApiKey
import com.example.moneytracker.traffic.clearTomTomKey
import com.example.moneytracker.traffic.getTomTomKey
import com.example.moneytracker.tracking.AlarmPlayer
import com.example.moneytracker.tracking.CrashGuard
import com.example.moneytracker.tracking.LocationShareService
import com.example.moneytracker.traffic.saveTomTomKey
import com.example.moneytracker.ai.saveModel
import com.example.moneytracker.CrashLog
import com.example.moneytracker.CrashReporter
import com.example.moneytracker.sync.FamilySync
import java.io.ByteArrayOutputStream

@Composable
fun AccountDialog(
    vm: MoneyViewModel,
    session: SessionViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val user by session.user.collectAsState()
    val familyId by session.familyId.collectAsState()
    val syncStatus by session.syncStatus.collectAsState()
    var message by remember { mutableStateOf<String?>(null) }

    val photos by FamilySync.photos.collectAsState()
    val sharing by FamilySync.sharingEnabled.collectAsState()
    var eater by remember { mutableStateOf(FamilySync.isEaterOn()) }
    var shareCrashes by remember { mutableStateOf(CrashReporter.isSharingOn(context)) }
    var keySaved by remember { mutableStateOf(getApiKey(context).isNotBlank()) }
    var keyTail by remember { mutableStateOf(getApiKey(context).takeLast(4)) }
    var modelName by remember { mutableStateOf(modelLabel(getModel(context))) }
    var showKeyDialog by remember { mutableStateOf(false) }
    var tomKeySaved by remember { mutableStateOf(getTomTomKey(context).isNotBlank()) }
    var tomKeyTail by remember { mutableStateOf(getTomTomKey(context).takeLast(4)) }
    var showTomDialog by remember { mutableStateOf(false) }
    var sirenPlaying by remember { mutableStateOf(false) }
    var sirenInfo by remember { mutableStateOf(AlarmPlayer.debugAudioState(context)) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var showLeaveConfirm by remember { mutableStateOf(false) }
    var showSignoutConfirm by remember { mutableStateOf(false) }
    var resetBusy by remember { mutableStateOf(false) }
    var crashLog by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { crashLog = CrashLog.read(context) }
    val myPhotoBmp = remember(photos) {
        runCatching {
            val uid = user?.uid ?: return@runCatching null
            val b64 = photos[uid] ?: return@runCatching null
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val bmp = context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it)
                } ?: throw IllegalStateException("Could not read image")
                val s = minOf(bmp.width, bmp.height)
                val cropped = Bitmap.createBitmap(bmp, (bmp.width - s) / 2, (bmp.height - s) / 2, s, s)
                val small = Bitmap.createScaledBitmap(cropped, 128, 128, true)
                val out = ByteArrayOutputStream()
                small.compress(Bitmap.CompressFormat.JPEG, 70, out)
                val ok = FamilySync.setMyPhoto(Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP))
                if (!ok) throw IllegalStateException("Upload failed \u2014 publish the new Firestore rules?")
                message = "Photo updated \u2713"
            }.onFailure { message = "Photo failed: ${it.message}" }
        }
    }

    fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
    }

    // Second-stage prompt: "Allow all the time". Declared BEFORE the main
    // launcher (Kotlin has no forward refs) — fired from its callback.
    // No-op callback: sharing is already on; this only upgrades the grant.
    val bgPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (!granted) return@rememberLauncherForActivityResult
        FamilySync.setSharing(context, true)
        // Background location MUST be asked separately (Android 11+ ignores
        // it when bundled with foreground): this second prompt is what
        // offers "Allow all the time" so tracking survives app-closed.
        if (Build.VERSION.SDK_INT >= 29 && ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            bgPermissionLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
    }

    var healthTick by remember { mutableStateOf(0) }
    val healthPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { healthTick++ }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val json = vm.exportJson()
                context.contentResolver.openOutputStream(uri)?.use {
                    it.write(json.toByteArray(Charsets.UTF_8))
                } ?: throw IllegalStateException("Could not write file")
                message = "Backup saved ✓"
            }.onFailure { message = "Export failed: ${it.message}" }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)?.use {
                    it.readBytes().toString(Charsets.UTF_8)
                } ?: throw IllegalStateException("Could not read file")
                val count = vm.importJson(text)
                message = "Imported $count transactions ✓"
            }.onFailure { message = "Import failed: ${it.message}" }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Account & family") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (session.configured) {
                    Text(
                        user?.email ?: "Not signed in",
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Family code: ", style = MaterialTheme.typography.bodyMedium)
                        SelectionContainer(modifier = Modifier.weight(1f)) {
                            Text(
                                familyId ?: "—",
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (familyId != null) {
                            IconButton(
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(
                                        ClipData.newPlainText("Family code", familyId)
                                    )
                                    message = "Code copied — send it to your wife ✓"
                                }
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy code")
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Sync: $syncStatus",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))
                } else {
                    Text("Offline mode — family sync is not set up yet.")
                    Spacer(Modifier.height(16.dp))
                }
                Text("Profile photo", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (myPhotoBmp != null) {
                        Image(
                            myPhotoBmp.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                        )
                    } else {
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
                                "\u2022",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    OutlinedButton(
                        onClick = { photoPicker.launch("image/*") },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Choose photo")
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Share my location", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Family sees you live — even with the app closed.",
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
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Eater of Dreams mode", fontWeight = FontWeight.SemiBold)
                        Text(
                            "For a dedicated waker tablet: dual-stream max blast + 200% boost + voice shouts. No mercy.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = eater,
                        onCheckedChange = { on ->
                            eater = on
                            FamilySync.setEaterOn(on)
                        }
                    )
                }
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Share crash reports", fontWeight = FontWeight.SemiBold)
                        Text(
                            "After a crash, the next launch sends the log to your family so it can be fixed. Shows in the 🔔 bell.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = shareCrashes,
                        onCheckedChange = { on ->
                            shareCrashes = on
                            CrashReporter.setSharing(context, on)
                        }
                    )
                }
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Siren test", fontWeight = FontWeight.SemiBold)
                        Text(
                            sirenInfo,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(onClick = {
                        if (sirenPlaying) {
                            AlarmPlayer.stop(context)
                            AlarmPlayer.stopSystemBeep()
                            sirenPlaying = false
                        } else {
                            AlarmPlayer.start(context, "siren-test", "Test", "siren")
                            sirenPlaying = true
                        }
                        sirenInfo = AlarmPlayer.debugAudioState(context)
                    }) { Text(if (sirenPlaying) "Stop" else "Test") }
                    TextButton(onClick = {
                        AlarmPlayer.playSystemBeep(context)
                        sirenInfo = AlarmPlayer.debugAudioState(context)
                    }) { Text("🔔") }
                }
                Spacer(Modifier.height(16.dp))
                // Crash guard (v2.95): toggle + live max-G + safe test mode.
                val crashMax = CrashGuard.maxG(context)
                var crashOn by remember { mutableStateOf(CrashGuard.isEnabled(context)) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Crash guard", fontWeight = FontWeight.SemiBold)
                        Text(
                            if (crashOn) "On · max ${"%.1f".format(crashMax)}G · auto-SOS on heavy impact"
                            else "Off — no impact detection",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { CrashGuard.test(context) }) { Text("Test") }
                    Switch(
                        checked = crashOn,
                        onCheckedChange = {
                            crashOn = it
                            CrashGuard.setEnabled(context, it)
                        }
                    )
                }
                Spacer(Modifier.height(12.dp))
                // Tracker ledger (v2.95): field proof of the battery fix.
                val ledger = remember { LocationShareService.readLedger(context) }
                fun fmtLedger(ms: Long): String {
                    val m = ms / 60_000L
                    return if (m < 60) "${m}m" else "${m / 60}h${m % 60}m"
                }
                Text(
                    "Tracker today · LIVE ${fmtLedger(ledger.first)} · ECO ${fmtLedger(ledger.second)} · SLEEP ${fmtLedger(ledger.third)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("AI Buddy key", fontWeight = FontWeight.SemiBold)
                        Text(
                            if (keySaved) "Key saved (••••$keyTail) · $modelName."
                            else "No key — AI chat is locked.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (keySaved) {
                        TextButton(onClick = { showKeyDialog = true }) { Text("Change") }
                        TextButton(
                            onClick = {
                                clearApiKey(context)
                                keySaved = false
                                keyTail = ""
                            }
                        ) { Text("Remove") }
                    } else {
                        Button(onClick = { showKeyDialog = true }) { Text("Add key") }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Live traffic key", fontWeight = FontWeight.SemiBold)
                        Text(
                            if (tomKeySaved) "Key saved (••••$tomKeyTail) — commute line is live."
                            else "No key — the Work⇄Home traffic line stays hidden.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (tomKeySaved) {
                        TextButton(onClick = { showTomDialog = true }) { Text("Change") }
                        TextButton(
                            onClick = {
                                clearTomTomKey(context)
                                tomKeySaved = false
                                tomKeyTail = ""
                            }
                        ) { Text("Remove") }
                    } else {
                        Button(onClick = { showTomDialog = true }) { Text("Add key") }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text("Tracking health", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                val fgLoc = remember(healthTick) { hasLocationPermission() }
                val bgLoc = remember(healthTick) {
                    Build.VERSION.SDK_INT < 29 || ContextCompat.checkSelfPermission(
                        context, Manifest.permission.ACCESS_BACKGROUND_LOCATION
                    ) == PackageManager.PERMISSION_GRANTED
                }
                val unmetered = remember(healthTick) {
                    runCatching {
                        (context.getSystemService(Context.POWER_SERVICE) as PowerManager)
                            .isIgnoringBatteryOptimizations(context.packageName)
                    }.getOrDefault(false)
                }
                val notifOn = remember(healthTick) {
                    runCatching {
                        NotificationManagerCompat.from(context).areNotificationsEnabled()
                    }.getOrDefault(true)
                }
                HealthRow(
                    ok = fgLoc,
                    label = "Location permission",
                    action = if (!fgLoc) "Grant" else null,
                    onAction = {
                        healthPermLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    }
                )
                HealthRow(
                    ok = bgLoc,
                    label = if (Build.VERSION.SDK_INT < 29) "Background location (not needed here)"
                    else "Background location (Allow all the time)",
                    action = if (!bgLoc) "Settings" else null,
                    onAction = { openAppDetails(context) }
                )
                HealthRow(
                    ok = unmetered,
                    label = "Battery: unrestricted",
                    action = if (!unmetered) "Fix" else null,
                    onAction = { openBatterySettings(context) }
                )
                HealthRow(
                    ok = notifOn,
                    label = "Notifications on",
                    action = if (!notifOn) "Settings" else null,
                    onAction = { openNotifSettings(context) }
                )
                HealthRow(
                    ok = sharing,
                    label = "Location sharing",
                    action = if (sharing) "Turn off" else "Turn on",
                    onAction = { FamilySync.setSharing(context, !sharing) }
                )
                if (Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true)) {
                    HealthRow(
                        ok = null,
                        label = "Autostart allowed (verify!)",
                        action = "Open",
                        onAction = {
                            if (!openAutostart(context)) {
                                message = "Couldn't open it — try Settings → Apps → MoneyTracker → Autostart"
                            }
                        }
                    )
                }
                TextButton(onClick = { healthTick++ }) {
                    Text("🔄 Recheck")
                }
                Spacer(Modifier.height(16.dp))
                Text("Backup", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { exportLauncher.launch("moneytracker-backup.json") },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Export")
                    }
                    Spacer(Modifier.weight(0.1f))
                    OutlinedButton(
                        onClick = { importLauncher.launch(arrayOf("application/json")) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Import")
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    "Danger zone",
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showResetConfirm = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Reset money data", color = MaterialTheme.colorScheme.error)
                }
                if (crashLog != null) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "Last crash",
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.height(8.dp))
                    SelectionContainer {
                        Text(
                            crashLog!!.take(1500),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    TextButton(
                        onClick = {
                            CrashLog.clear(context)
                            crashLog = null
                        }
                    ) { Text("Clear") }
                }
                if (message != null) {
                    Spacer(Modifier.height(12.dp))
                    Text(message!!, color = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    "© 2026 Kevin D.L. · v${BuildConfig.VERSION_NAME} · All rights reserved",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
        dismissButton = {
            if (session.configured && user != null) {
                Row {
                    TextButton(
                        onClick = { showLeaveConfirm = true }
                    ) { Text("Leave family") }
                    TextButton(
                        onClick = { showSignoutConfirm = true }
                    ) { Text("Sign out") }
                }
            }
        }
    )

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { if (!resetBusy) showResetConfirm = false },
            title = { Text("Reset ALL money data?") },
            text = { Text("Balance, savings, credits, transactions, and budgets go back to zero on every family phone. Bills, payday, and family setup stay. This cannot be undone.") },
            confirmButton = {
                Button(
                    enabled = !resetBusy,
                    onClick = {
                        scope.launch {
                            resetBusy = true
                            val ok = FamilySync.resetMoneyData()
                            resetBusy = false
                            if (ok) {
                                showResetConfirm = false
                                message = "Money data reset ✓"
                            } else {
                                message = "Reset failed — check connection and retry"
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(if (resetBusy) "Resetting…" else "Reset everything")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showLeaveConfirm) {
        AlertDialog(
            onDismissRequest = { showLeaveConfirm = false },
            title = { Text("Leave this family?") },
            text = { Text("Syncing stops on this phone until you rejoin with the family code. Your family keeps everything.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLeaveConfirm = false
                        session.leaveFamily()
                        onDismiss()
                    }
                ) { Text("Leave", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showLeaveConfirm = false }) { Text("Stay") }
            }
        )
    }

    if (showSignoutConfirm) {
        AlertDialog(
            onDismissRequest = { showSignoutConfirm = false },
            title = { Text("Sign out?") },
            text = { Text("You'll stop syncing until you sign back in. Your data stays safe in the family cloud.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSignoutConfirm = false
                        session.signOut()
                        onDismiss()
                    }
                ) { Text("Sign out") }
            },
            dismissButton = {
                TextButton(onClick = { showSignoutConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showKeyDialog) {
        KeyDialog(
            onDismiss = { showKeyDialog = false },
            onSave = { key, model ->
                saveApiKey(context, key)
                saveModel(context, model)
                keySaved = true
                keyTail = key.trim().takeLast(4)
                modelName = modelLabel(model)
                showKeyDialog = false
            }
        )
    }

    if (showTomDialog) {
        TomTomKeyDialog(
            onDismiss = { showTomDialog = false },
            onSave = { key ->
                saveTomTomKey(context, key)
                tomKeySaved = true
                tomKeyTail = key.trim().takeLast(4)
                showTomDialog = false
            }
        )
    }
}

@Composable
private fun TomTomKeyDialog(onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val context = LocalContext.current
    var keyText by remember { mutableStateOf(getTomTomKey(context)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("TomTom traffic key") },
        text = {
            Column {
                Text(
                    "Free at developer.tomtom.com → sign up → Dashboard → copy your API key. " +
                        "Stored on this phone only. The map uses ~100 calls/day max; the free tier allows 2,500.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = keyText,
                    onValueChange = { keyText = it },
                    label = { Text("API key") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = keyText.isNotBlank(),
                onClick = { onSave(keyText) }
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun HealthRow(ok: Boolean?, label: String, action: String?, onAction: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            when (ok) {
                true -> "🟢"
                false -> "🔴"
                null -> "⚪"
            },
            modifier = Modifier.padding(end = 8.dp)
        )
        Text(
            label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium
        )
        if (action != null) {
            TextButton(onClick = onAction) { Text(action) }
        }
    }
}

private fun launchSettings(context: Context, intent: Intent): Boolean = runCatching {
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
    true
}.getOrDefault(false)

private fun openAppDetails(context: Context) {
    launchSettings(
        context,
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        )
    )
}

private fun openBatterySettings(context: Context) {
    if (!launchSettings(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))) {
        openAppDetails(context)
    }
}

private fun openNotifSettings(context: Context) {
    val ok = if (Build.VERSION.SDK_INT >= 26) {
        launchSettings(
            context,
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        )
    } else false
    if (!ok) openAppDetails(context)
}

/** Xiaomi/HyperOS autostart page. False when the component doesn't exist. */
private fun openAutostart(context: Context): Boolean = runCatching {
    context.startActivity(
        Intent().setComponent(
            ComponentName(
                "com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity"
            )
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
    true
}.getOrDefault(false)
