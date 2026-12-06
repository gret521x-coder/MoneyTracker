// Copyright (c) 2026 Kevin D.L. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.ui

import android.graphics.BitmapFactory
import android.util.Base64
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.tasks.await
import com.example.moneytracker.BuildConfig
import com.example.moneytracker.CrashReporter
import com.example.moneytracker.data.TransactionEntity
import com.example.moneytracker.ai.isAutoSave
import com.example.moneytracker.money.PaydayStatus
import com.example.moneytracker.money.clearPaySettings
import com.example.moneytracker.money.currentPaydayStatus
import com.example.moneytracker.money.formatPayday
import com.example.moneytracker.money.loadPaySettings
import com.example.moneytracker.money.savePaySettings
import com.example.moneytracker.money.spentSinceCutoff
import com.example.moneytracker.sync.Bill
import com.example.moneytracker.sync.FamilySync
import com.example.moneytracker.tracking.CrashGuard
import com.example.moneytracker.ui.theme.ThemeMode
import com.example.moneytracker.ui.theme.isAppDarkTheme
import com.example.moneytracker.update.UpdateChecker
import com.example.moneytracker.update.UpdateInfo
import kotlinx.coroutines.launch
import java.io.File
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.compose.ui.text.TextStyle
import kotlin.math.roundToLong
import androidx.compose.ui.semantics.Role

private val dateFormat: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE, MMM d, yyyy", Locale.US)

private val chartColors: List<Color> = listOf(
    Color(0xFF00A651),
    Color(0xFF006A6A),
    Color(0xFF8C4A00),
    Color(0xFFB3261E),
    Color(0xFF465E91),
    Color(0xFF6D4C41)
)

private fun categoryEmoji(category: String): String = when (category) {
    "Food" -> "🍔"
    "Transport" -> "🚕"
    "Bills" -> "🧾"
    "Shopping" -> "🛍️"
    "Health" -> "💊"
    "Kids" -> "🧒"
    "Load" -> "📱"
    "Entertainment" -> "🎬"
    "Income" -> "💰"
    "Salary" -> "💰" // legacy rows, pre-v2.52
    "Savings" -> "🔄"
    "Loan" -> "🏦"
    else -> "📦"
}

/** Dark-mode lift (v2.93): muddy tints get mixed toward white on dark backgrounds. */
private fun Color.brightenForDark(): Color {
    val lum = 0.2126f * red + 0.7152f * green + 0.0722f * blue
    if (lum >= 0.38f) return this
    val f = (0.38f - lum + 0.22f).coerceIn(0f, 0.55f)
    return Color(red + (1f - red) * f, green + (1f - green) * f, blue + (1f - blue) * f)
}

private fun categoryTint(category: String, dark: Boolean = false): Color {
    val base = when (category) {
    "Food" -> Color(0xFFE8590C)
    "Baon" -> Color(0xFF9C6B30)
    "Transport" -> Color(0xFF0CA678)
    "Groceries" -> Color(0xFF66A80F)
    "Bills" -> Color(0xFFE03131)
    "Shopping" -> Color(0xFF7048E8)
    "Health" -> Color(0xFFE64980)
    "Kids" -> Color(0xFFFAB005)
    "Load" -> Color(0xFF15AABF)
    "Entertainment" -> Color(0xFF748FFC)
    "Income" -> Color(0xFF2F9E44)
    "Salary" -> Color(0xFF2F9E44) // legacy rows, pre-v2.52
    "Savings" -> Color(0xFF00838F)
    "Loan" -> Color(0xFF1971C2)
    else -> Color(0xFF3B82F6)
    }
    return if (dark) base.brightenForDark() else base
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoneyTrackerApp(
    viewModel: MoneyViewModel = viewModel(),
    session: SessionViewModel = viewModel(),
    themeMode: ThemeMode = ThemeMode.DARK,
    onThemeModeChange: (ThemeMode) -> Unit = {}
) {
    val state by viewModel.state.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) }
    var showTransactionDialog by remember { mutableStateOf(false) }
    var editingTransaction by remember { mutableStateOf<TransactionEntity?>(null) }
    var showBudgetDialog by remember { mutableStateOf(false) }
    var showMoneyEdit by remember { mutableStateOf(false) }
    var showTransferDialog by remember { mutableStateOf(false) }
    var transferMode by remember { mutableIntStateOf(0) }
    val savings by FamilySync.savings.collectAsState()
    val loanable by FamilySync.loanable.collectAsState()
    val loaned by FamilySync.loaned.collectAsState()
    val opening by FamilySync.opening.collectAsState()
    // Gallery profile photo (v2.82): my synced member shot — never Google.
    // Square 128px at save time, so plain Fit inside a circle crop is exact.
    val memberPhotos by FamilySync.photos.collectAsState()
    val myPhotoBmp = remember(memberPhotos) {
        runCatching {
            val uid = FamilySync.myUid() ?: return@runCatching null
            val b64 = memberPhotos[uid] ?: return@runCatching null
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }
    var showPaydayDialog by remember { mutableStateOf(false) }
    var paydayTick by remember { mutableIntStateOf(0) }
    var showAccountDialog by remember { mutableStateOf(false) }
    var themeMenuExpanded by remember { mutableStateOf(false) }
    var showSosConfirm by remember { mutableStateOf(false) }
    var sosBusy by remember { mutableStateOf(false) }
    // System share-sheet (v2.84): flip to AI Buddy when a share lands.
    val sharedPending by SharedInbox.pending.collectAsState()
    LaunchedEffect(sharedPending) {
        if (sharedPending != null) selectedTab = 2
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val paydaySettings = remember(paydayTick) { loadPaySettings(context) }
    val payday = remember(paydayTick) { currentPaydayStatus(context) }
    var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    var checkingUpdate by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var downloadedApk by remember { mutableStateOf<File?>(null) }
    var updateError by remember { mutableStateOf<String?>(null) }
    // AI Buddy draft queue (v2.84 single, v2.86 batch): pre-filled entities,
    // one form at a time, each awaiting one-tap Save. Survives rotation (M3).
    var aiDrafts by rememberSaveable(saver = AiDraftSaver) { mutableStateOf(emptyList()) }
    var aiTotal by rememberSaveable { mutableStateOf(0) }
    var showNotif by remember { mutableStateOf(false) }
    var notifTick by remember { mutableIntStateOf(0) }
    val (notifItems, notifUnread) = notifFeed(updateError, notifTick)
    var showUpdateDialog by remember { mutableStateOf(false) }
    var downloadStartedFor by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    var lastDeleted by remember { mutableStateOf<TransactionEntity?>(null) }
    var pendingDupTx by remember { mutableStateOf<TransactionEntity?>(null) }
    var dupFromAi by remember { mutableStateOf(false) }
    var dupMatches by remember { mutableStateOf<List<TransactionEntity>>(emptyList()) }
    var showDupDialog by remember { mutableStateOf(false) }

    fun deleteWithUndo(tx: TransactionEntity) {
        lastDeleted = tx
        viewModel.deleteWithPots(tx)
        scope.launch {
            val r = snackbarHostState.showSnackbar(
                message = "Transaction deleted",
                actionLabel = "Undo",
                duration = SnackbarDuration.Short
            )
            if (r == SnackbarResult.ActionPerformed) {
                lastDeleted?.let { viewModel.saveWithPots(it, null) }
                lastDeleted = null
            }
        }
    }

    // Silent-update: fire the system installer exactly once per version, right
    // when the background download lands. If the user backs out, the top-bar
    // icon stays badged and re-opens the installer on tap.
    fun autoLaunchInstaller(version: String, apk: File) {
        if (!UpdateChecker.isValidApk(apk)) {
            downloadedApk = null
            updateError = "Download was incomplete — tap Retry."
            return
        }
        if (UpdateChecker.wasInstallPrompted(context, version)) return
        UpdateChecker.markInstallPrompted(context, version)
        showUpdateDialog = false
        scope.launch {
            snackbarHostState.showSnackbar("Update $version downloaded \u2014 opening installer\u2026")
        }
        UpdateChecker.installApk(context, apk)
    }

    suspend fun startDownload(info: UpdateInfo) {
        // Reuse a previous download if the APK is already cached.
        UpdateChecker.cachedApk(context, info.versionName)?.let { apk ->
            downloadedApk = apk
            downloadProgress = 1f
            autoLaunchInstaller(info.versionName, apk)
            return
        }
        downloading = true
        updateError = null
        try {
            val apk = UpdateChecker.downloadApk(context, info) { progress ->
                downloadProgress = progress
            }
            downloadedApk = apk
            autoLaunchInstaller(info.versionName, apk)
        } catch (e: Exception) {
            downloadedApk = null
            downloadStartedFor = null
            updateError = e.message ?: "Download failed."
        } finally {
            downloading = false
        }
    }

    suspend fun checkUpdates(autoDownload: Boolean = false) {
        checkingUpdate = true
        updateError = null
        try {
            updateInfo = UpdateChecker.checkForUpdate()
            val info = updateInfo
            if (info != null && autoDownload && downloadStartedFor != info.versionName) {
                downloadStartedFor = info.versionName
                startDownload(info)
            }
        } catch (e: Exception) {
            updateError = e.message ?: "Could not check for updates."
        } finally {
            checkingUpdate = false
        }
    }

    if (BuildConfig.SELF_UPDATE_ENABLED) {
        LaunchedEffect(Unit) {
            checkUpdates(autoDownload = true)
        }
    }

    // Crash inbox: after a crash, the first launch with a family uploads
    // the log once (CrashReporter dedupes by file mtime).
    val familyId by FamilySync.familyId.collectAsState()
    LaunchedEffect(familyId) {
        if (familyId != null) CrashReporter.maybeUpload(context)
    }

    // Queued crash SOS (v2.96 H1): an SOS that expired offline retries on
    // every app open (cheap no-op when the queue is empty).
    LaunchedEffect(Unit) {
        CrashGuard.retryQueued(context)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(when (selectedTab) { 0 -> "Family" 1 -> "Money" else -> "AI Buddy" }, fontWeight = FontWeight.Bold)
                        Text(
                            "Money and family, in focus",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    if (selectedTab == 0) {
                        IconButton(onClick = { showSosConfirm = true }) {
                            Text("🆘", style = MaterialTheme.typography.titleLarge)
                        }
                    }
                    Box {
                        IconButton(onClick = { themeMenuExpanded = true }) {
                            // Maya glow-up (v2.97): sun in white mode, moon in dark.
                            Icon(
                                if (themeMode == ThemeMode.LIGHT) Icons.Filled.LightMode
                                else Icons.Filled.DarkMode,
                                contentDescription = "Theme"
                            )
                        }
                        DropdownMenu(
                            expanded = themeMenuExpanded,
                            onDismissRequest = { themeMenuExpanded = false }
                        ) {
                            // Maya glow-up (v2.97): exactly two looks.
                            DropdownMenuItem(
                                text = { Text("White") },
                                leadingIcon = {
                                    if (themeMode == ThemeMode.LIGHT) Icon(Icons.Filled.Check, contentDescription = null)
                                    else Icon(Icons.Filled.LightMode, contentDescription = null)
                                },
                                onClick = {
                                    onThemeModeChange(ThemeMode.LIGHT)
                                    themeMenuExpanded = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Dark AMOLED") },
                                leadingIcon = {
                                    if (themeMode == ThemeMode.DARK) Icon(Icons.Filled.Check, contentDescription = null)
                                    else Icon(Icons.Filled.DarkMode, contentDescription = null)
                                },
                                onClick = {
                                    onThemeModeChange(ThemeMode.DARK)
                                    themeMenuExpanded = false
                                }
                            )
                        }
                    }
                    IconButton(onClick = { showAccountDialog = true }) {
                        // Photo-first account button (v2.82): gallery shot
                        // when set, generic silhouette until then.
                        if (myPhotoBmp != null) {
                            Image(
                                myPhotoBmp.asImageBitmap(),
                                contentDescription = "Account & family",
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                            )
                        } else {
                            Icon(Icons.Filled.AccountCircle, contentDescription = "Account & family")
                        }
                    }
                    // 🔔 Family + errors only — money never appears here.
                    IconButton(onClick = { showNotif = true }) {
                        BadgedBox(
                            badge = { if (notifUnread > 0) Badge { Text("$notifUnread") } }
                        ) {
                            Icon(Icons.Filled.Notifications, contentDescription = "Notifications")
                        }
                    }
                    if (BuildConfig.SELF_UPDATE_ENABLED) {
                        if (checkingUpdate || downloading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            IconButton(onClick = {
                                if (updateInfo != null || downloadedApk != null || updateError != null) {
                                    showUpdateDialog = true
                                } else {
                                    scope.launch {
                                        checkUpdates(autoDownload = true)
                                        if (updateInfo == null && updateError == null) {
                                            snackbarHostState.showSnackbar("You're up to date ✓")
                                        } else {
                                            showUpdateDialog = true
                                        }
                                    }
                                }
                            }) {
                                BadgedBox(
                                    badge = { if (downloadedApk != null) Badge() }
                                ) {
                                    Icon(Icons.Filled.SystemUpdate, contentDescription = "Updates")
                                }
                            }
                        }
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Filled.People, contentDescription = "Family") },
                    label = { Text("Family") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Filled.Home, contentDescription = "Money") },
                    label = { Text("Money") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Filled.AutoAwesome, contentDescription = "AI Buddy") },
                    label = { Text("AI") }
                )
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Box(modifier = Modifier.weight(1f)) {
                if (selectedTab == 0) {
                    FamilyScreen(session = session)
                } else if (selectedTab == 1) {
                    MoneySection(
                        state = state,
                        onShiftMonth = viewModel::shiftMonth,
                        onSetBudget = { showBudgetDialog = true },
                        payday = payday,
                        onSetPayday = { showPaydayDialog = true },
                        onAdd = {
                            // H3 (v2.91): never stack the blank form over AI drafts.
                            if (aiDrafts.isNotEmpty()) {
                                Toast.makeText(context, "Finish the AI drafts first ✏️", Toast.LENGTH_SHORT).show()
                            } else {
                                editingTransaction = null
                                showTransactionDialog = true
                            }
                        },
                        savings = savings,
                        onEditSavings = { showMoneyEdit = true },
                        onTransfer = { m -> transferMode = m; showTransferDialog = true },
                        loanable = loanable,
                        loaned = loaned,
                        onEditLoanable = { showMoneyEdit = true },
                        onEdit = {
                            editingTransaction = it
                            showTransactionDialog = true
                        },
                        onDelete = { deleteWithUndo(it) },
                        onPayBill = { bill ->
                            viewModel.payBill(bill.id, bill.name, bill.amountCentavos)
                        },
                        onTopUpBill = { bill, load, fee ->
                            viewModel.topUpBill(bill.id, bill.name, load, fee)
                        },
                    )
                } else {
                    AiScreen(state = state, onDraft = { list ->
                        // AI dedupe (v2.88): drop rows already saved (type+amount+day).
                        val fresh = list.filter { d ->
                            state.allTransactions.none { t ->
                                t.type == d.type && t.amountCentavos == d.amountCentavos && t.epochDay == d.epochDay
                            }
                        }
                        val skipped = list.size - fresh.size
                        if (skipped > 0) {
                            Toast.makeText(context, "Skipped $skipped already-saved row" + if (skipped == 1) "" else "s", Toast.LENGTH_SHORT).show()
                        }
                        if (isAutoSave(context) && fresh.isNotEmpty()) {
                            // Auto-save (v2.94): straight to ledger, no forms.
                            fresh.forEach { viewModel.saveWithPots(it, null) }
                            Toast.makeText(context, "Auto-saved ${fresh.size} ✓", Toast.LENGTH_SHORT).show()
                            aiDrafts = emptyList()
                            aiTotal = 0
                        } else {
                            aiDrafts = fresh
                            aiTotal = fresh.size
                        }
                    })
                }
            }
        }
    }

    if (showNotif) {
        NotifDialog(feed = notifItems) {
            showNotif = false
            notifTick++
        }
    }

    // AI batch queue (v2.86): one form per draft, Save advances to the next.
    val queue = aiDrafts
    val head = queue.firstOrNull()
    if (head != null) {
        TransactionDialog(
            existing = head,
            titleSuffix = if (aiTotal > 1) " (${aiTotal - queue.size + 1} of $aiTotal)" else "",
            onDismiss = { aiDrafts = emptyList() },
            onSave = {
                // Queue dupe check (v2.88): same guard as the manual form.
                val matches = if (it.type == TYPE_INCOME || it.type == TYPE_EXPENSE) {
                    state.allTransactions.filter { t ->
                        t.type == it.type && t.amountCentavos == it.amountCentavos &&
                            t.category == it.category && t.note == it.note &&
                            t.epochDay in (it.epochDay - 1)..it.epochDay
                    }
                } else emptyList()
                if (matches.isNotEmpty()) {
                    pendingDupTx = it
                    dupMatches = matches
                    dupFromAi = true
                    showDupDialog = true
                } else {
                    viewModel.saveWithPots(it, null)
                    aiDrafts = queue.drop(1)
                }
            }
        )
    }

    if (showTransactionDialog) {
        TransactionDialog(
            existing = editingTransaction,
            onDismiss = { showTransactionDialog = false },
            onSave = {
                val editing = editingTransaction
                val matches = if (editing == null &&
                    (it.type == TYPE_INCOME || it.type == TYPE_EXPENSE)
                ) {
                    state.allTransactions.filter { t ->
                        t.type == it.type && t.amountCentavos == it.amountCentavos &&
                            t.category == it.category && t.note == it.note &&
                            t.epochDay in (it.epochDay - 1)..it.epochDay
                    }
                } else emptyList()
                if (matches.isNotEmpty()) {
                    pendingDupTx = it
                    dupMatches = matches
                    showDupDialog = true
                } else {
                    viewModel.saveWithPots(it, editing)
                    showTransactionDialog = false
                }
            },
            onDelete = editingTransaction?.let { transaction ->
                {
                    deleteWithUndo(transaction)
                    showTransactionDialog = false
                }
            }
        )
    }

    val dupTx = pendingDupTx
    if (showDupDialog && dupTx != null) {
        AlertDialog(
            onDismissRequest = { showDupDialog = false; dupFromAi = false },
            title = { Text("Possible double entry?") },
            text = {
                val first = dupMatches.firstOrNull()
                Text(
                    if (first != null) {
                        "You already logged ${money(first.amountCentavos)} ${first.category}" +
                            (first.note.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "") +
                            " on ${dateFormat.format(LocalDate.ofEpochDay(first.epochDay))}" +
                            (if (dupMatches.size > 1) " (+${dupMatches.size - 1} more like it)" else "") +
                            ". Save another one?"
                    } else "A similar entry already exists. Save another one?"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.saveWithPots(dupTx, null)
                        pendingDupTx = null
                        showDupDialog = false
                        showTransactionDialog = false
                        // AI queue (v2.88): confirmed dupe still advances the batch.
                        if (dupFromAi) aiDrafts = aiDrafts.drop(1)
                        dupFromAi = false
                    }
                ) {
                    Text("Save anyway")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDupDialog = false; dupFromAi = false }) {
                    Text("Keep one")
                }
            }
        )
    }

    if (showPaydayDialog) {
        PaydayDialog(
            current = paydaySettings,
            onDismiss = { showPaydayDialog = false },
            onSave = {
                savePaySettings(context, it)
                paydayTick++
                showPaydayDialog = false
            },
            onClear = {
                clearPaySettings(context)
                paydayTick++
                showPaydayDialog = false
            }
        )
    }

    if (showBudgetDialog) {
        BudgetDialog(
            currentBudget = state.budget,
            currentCats = state.catBudgets,
            spentByCat = state.categoryExpenses,
            onDismiss = { showBudgetDialog = false },
            onSave = { limit, cats ->
                viewModel.setBudgets(limit, cats)
                showBudgetDialog = false
            }
        )
    }

    if (showMoneyEdit) {
        // Snapshot at open: the opening shift must use the figures the
        // user SAW, not live ones a mid-edit sync may have changed.
        val openBalance = remember { state.balance }
        val openOpening = remember { opening }
        MoneyEditDialog(
            balance = openBalance,
            savings = savings,
            loanable = loanable,
            loaned = loaned,
            onDismiss = { showMoneyEdit = false },
            onSave = { b, s, l, d ->
                showMoneyEdit = false
                // Balance is computed (opening + ledger net): overwrite it by
                // shifting the opening offset. No transactions = no doubles.
                val net = openBalance - openOpening
                scope.launch {
                    FamilySync.setOpening(b - net)
                    FamilySync.setSavings(s)
                    FamilySync.setLoanable(l)
                    FamilySync.setLoaned(d)
                }
            }
        )
    }

    if (showTransferDialog) {
        TransferDialog(
            balance = state.balance,
            savings = savings,
            loanable = loanable,
            loaned = loaned,
            initialMode = transferMode,
            onDismiss = { showTransferDialog = false },
            onSave = { mode, amount, fromSavings ->
                showTransferDialog = false
                scope.launch {
                    if (mode == 2) {
                        FamilySync.adjustLoanable(-amount)
                        FamilySync.adjustLoaned(amount)
                    } else if (mode == 3) {
                        // Revolving credit: repaying frees the loanable line back up.
                        if (fromSavings) FamilySync.adjustSavings(-amount)
                        FamilySync.adjustLoaned(-amount)
                        FamilySync.adjustLoanable(amount)
                    } else {
                        FamilySync.adjustSavings(if (mode == 0) amount else -amount)
                    }
                    viewModel.save(
                        TransactionEntity(
                            id = 0,
                            amountCentavos = amount,
                            type = when (mode) {
                                0 -> TYPE_TRANSFER_OUT
                                1 -> TYPE_TRANSFER_IN
                                2 -> TYPE_LOAN
                                else -> if (fromSavings) TYPE_REPAY_SAV else TYPE_REPAY
                            },
                            category = if (mode >= 2) "Loan" else "Savings",
                            epochDay = LocalDate.now().toEpochDay(),
                            note = if (mode == 0) "→ Savings" else if (mode == 3) "→ Loan" else "→ Balance",
                            remoteId = "",
                            owner = ""
                        )
                    )
                }
            }
        )
    }

    if (showAccountDialog) {
        AccountDialog(
            vm = viewModel,
            session = session,
            onDismiss = { showAccountDialog = false }
        )
    }

    if (showSosConfirm) {
        AlertDialog(
            onDismissRequest = { if (!sosBusy) showSosConfirm = false },
            title = { Text("Send SOS?") },
            text = { Text("This alerts ALL family members with your current location. Only for real emergencies.") },
            confirmButton = {
                Button(
                    enabled = !sosBusy,
                    onClick = {
                        scope.launch {
                            sosBusy = true
                            runCatching {
                                val loc = LocationServices.getFusedLocationProviderClient(context)
                                    .lastLocation.await()
                                    ?: throw IllegalStateException("No location yet — turn sharing on first")
                                val ok = FamilySync.sendSos(
                                    loc.latitude, loc.longitude, FamilySync.deviceBattery(context)
                                )
                                if (!ok) throw IllegalStateException("Send failed — check connection & rules")
                                Toast.makeText(context, "SOS sent to family", Toast.LENGTH_SHORT).show()
                                showSosConfirm = false
                            }.onFailure {
                                Toast.makeText(context, it.message ?: "SOS failed", Toast.LENGTH_SHORT).show()
                            }
                            sosBusy = false
                        }
                    }
                ) {
                    Text(if (sosBusy) "Sending…" else "Send SOS")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSosConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showUpdateDialog && (updateInfo != null || updateError != null)) {
        val info = updateInfo
        AlertDialog(
            onDismissRequest = { showUpdateDialog = false },
            title = { Text(if (downloadedApk != null) "Update ready to install" else "Update available") },
            text = {
                Column {
                    if (info != null) {
                        Text("Version ${BuildConfig.VERSION_NAME} → ${info.versionName}")
                        if (info.publishedAt.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                info.publishedAt,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (info.releaseNotes.isNotBlank()) {
                            Spacer(Modifier.height(12.dp))
                            Text(info.releaseNotes)
                        }
                        if (downloadedApk != null) {
                            Spacer(Modifier.height(12.dp))
                            Text("Downloaded ✓ \u2014 tap Install to finish.")
                        }
                    }
                    if (downloading) {
                        Spacer(Modifier.height(16.dp))
                        LinearProgressIndicator(
                            progress = { downloadProgress },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        Text("Downloading update… ${(downloadProgress * 100).toInt()}%")
                    }
                    if (updateError != null) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            updateError!!,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                val apk = downloadedApk
                if (apk != null) {
                    Button(
                        onClick = {
                            if (UpdateChecker.isValidApk(apk)) {
                                UpdateChecker.installApk(context, apk)
                            } else {
                                downloadedApk = null
                                updateError = "Download was incomplete — tap Retry."
                            }
                        }
                    ) {
                        Text("Install")
                    }
                } else if (info != null && !downloading) {
                    Button(
                        onClick = { scope.launch { startDownload(info) } }
                    ) {
                        Text(if (updateError != null) "Retry" else "Download")
                    }
                } else if (info == null) {
                    Button(
                        onClick = { scope.launch { checkUpdates(autoDownload = true) } }
                    ) {
                        Text("Retry")
                    }
                } else {
                    Button(enabled = false, onClick = {}) {
                        Text("Downloading…")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showUpdateDialog = false }) {
                    Text("Later")
                }
            }
        )
    }
}

@Composable
private fun MoneySection(
    state: MoneyUiState,
    onShiftMonth: (Long) -> Unit,
    onSetBudget: () -> Unit,
    payday: PaydayStatus?,
    onSetPayday: () -> Unit,
    onEdit: (TransactionEntity) -> Unit,
    onDelete: (TransactionEntity) -> Unit,
    onPayBill: suspend (Bill) -> Boolean,
    onTopUpBill: suspend (Bill, Long, Long) -> Boolean,
    onAdd: () -> Unit,
    savings: Long,
    onEditSavings: () -> Unit,
    onTransfer: (Int) -> Unit,
    loanable: Long,
    loaned: Long,
    onEditLoanable: () -> Unit,
) {
    var moneySubTab by remember { mutableIntStateOf(0) } // 0 Overview, 1 Transactions, 2 Bills
    Column(modifier = Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = moneySubTab,
            transitionSpec = { (fadeIn(tween(250)) togetherWith fadeOut(tween(250))).using(SizeTransform(clip = false)) },
            label = "greetTab"
        ) { tab ->
            if (tab == 0) {
                GreetingHeader(
                    modifier = Modifier.padding(horizontal = 16.dp).padding(top = 4.dp)
                )
            }
        }
        MayaPills(
            options = listOf("Overview", "Transactions", "Bills"),
            selected = moneySubTab,
            onSelect = { moneySubTab = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
        Box(modifier = Modifier.weight(1f)) {
            AnimatedContent(
                targetState = moneySubTab,
                transitionSpec = { (fadeIn(tween(250)) togetherWith fadeOut(tween(250))).using(SizeTransform(clip = false)) },
                label = "moneyTab"
            ) { tab ->
            if (tab == 0) {
                Dashboard(
                    state = state,
                    onShiftMonth = onShiftMonth,
                    onSetBudget = onSetBudget,
                    payday = payday,
                    onSetPayday = onSetPayday,
                    onViewAll = { moneySubTab = 1 },
                    onViewBills = { moneySubTab = 2 },
                    onAdd = onAdd,
                    savings = savings,
                    onEditSavings = onEditSavings,
                    onTransfer = onTransfer,
                    loanable = loanable,
                    loaned = loaned,
                    onEditLoanable = onEditLoanable
                )
            } else if (tab == 1) {
                History(
                    state = state,
                    onEdit = onEdit,
                    onDelete = onDelete,
                    onAdd = onAdd
                )
            } else {
                BillsPanel(onPay = onPayBill, onTopUp = onTopUpBill)
            }
            }
        }
    }
}

@Composable
private fun Dashboard(
    state: MoneyUiState,
    onShiftMonth: (Long) -> Unit,
    onSetBudget: () -> Unit,
    payday: PaydayStatus?,
    onSetPayday: () -> Unit,
    onViewAll: () -> Unit,
    onViewBills: () -> Unit,
    onAdd: () -> Unit,
    savings: Long,
    onEditSavings: () -> Unit,
    onTransfer: (Int) -> Unit,
    loanable: Long,
    loaned: Long,
    onEditLoanable: () -> Unit
) {
    val savingsLoaded by FamilySync.savingsLoaded.collectAsState()
    val loanableLoaded by FamilySync.loanableLoaded.collectAsState()
    val loanedLoaded by FamilySync.loanedLoaded.collectAsState()
    var heroTab by rememberSaveable { mutableIntStateOf(0) } // 0 Balance, 1 Savings, 2 Credits
    var hidden by rememberSaveable { mutableStateOf(false) }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            var monthMenu by remember { mutableStateOf(false) }
            EnterIn(60) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    AnimatedContent(
                        targetState = heroTab,
                        transitionSpec = { (fadeIn(tween(250)) togetherWith fadeOut(tween(250))).using(SizeTransform(clip = false)) },
                        label = "heroTab"
                    ) { tab ->
                        if (tab == 0) {
                            Card(
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box {
                                    Box(
                                        modifier = Modifier
                                            .matchParentSize()
                                            .background(
                                                Brush.linearGradient(
                                                    listOf(
                                                        MaterialTheme.colorScheme.primary,
                                                        MaterialTheme.colorScheme.tertiary
                                                    )
                                                )
                                            )
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(120.dp)
                                            .align(Alignment.TopEnd)
                                            .background(
                                                MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.12f),
                                                CircleShape
                                            )
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(80.dp)
                                            .align(Alignment.BottomStart)
                                            .background(
                                                MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.10f),
                                                CircleShape
                                            )
                                    )
                                    Column(Modifier.padding(16.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "Available Balance",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(
                                                onClick = { hidden = !hidden },
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Icon(
                                                    if (hidden) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                                    contentDescription = if (hidden) "Show balance" else "Hide balance",
                                                    tint = MaterialTheme.colorScheme.onPrimary
                                                )
                                            }
                                            Box {
                                                TextButton(onClick = { monthMenu = true }) {
                                                    Text(
                                                        state.month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)),
                                                        color = MaterialTheme.colorScheme.onPrimary,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                    Icon(
                                                        Icons.Filled.ArrowDropDown,
                                                        contentDescription = "Change month",
                                                        tint = MaterialTheme.colorScheme.onPrimary
                                                    )
                                                }
                                                DropdownMenu(
                                                    expanded = monthMenu,
                                                    onDismissRequest = { monthMenu = false }
                                                ) {
                                                    val now = YearMonth.now()
                                                    DropdownMenuItem(
                                                        text = { Text("This month") },
                                                        onClick = {
                                                            monthMenu = false
                                                            onShiftMonth(ChronoUnit.MONTHS.between(state.month, now))
                                                        }
                                                    )
                                                    for (i in 0..11) {
                                                        val m = now.minusMonths(i.toLong())
                                                        DropdownMenuItem(
                                                            text = {
                                                                Text(
                                                                    m.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US))
                                                                )
                                                            },
                                                            leadingIcon = {
                                                                if (m == state.month) {
                                                                    Icon(Icons.Filled.Check, contentDescription = null)
                                                                }
                                                            },
                                                            onClick = {
                                                                monthMenu = false
                                                                onShiftMonth(ChronoUnit.MONTHS.between(state.month, m))
                                                            }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        // Long figures step down a size instead of clipping.
                                        val balanceStr = if (hidden) "₱ •" else money(state.balance)
                                        val balanceStyle = when {
                                            balanceStr.length > 16 -> MaterialTheme.typography.titleLarge
                                            balanceStr.length > 11 -> MaterialTheme.typography.headlineMedium
                                            else -> MaterialTheme.typography.displayMedium
                                        }
                                        CountUpMoney(
                                            centavos = state.balance,
                                            hidden = hidden,
                                            style = balanceStyle,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    Spacer(Modifier.height(12.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        BalancePanel(
                                            arrow = "▲",
                                            label = "Income",
                                            amount = if (hidden) "••••••" else money(state.income),
                                            modifier = Modifier.weight(1f)
                                        )
                                        BalancePanel(
                                            arrow = "▼",
                                            label = "Expenses",
                                            amount = if (hidden) "••••••" else money(state.expenses),
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    val budgetAmt = state.budget
                                    if (budgetAmt != null && budgetAmt > 0) {
                                        Spacer(Modifier.height(8.dp))
                                        val budgetFrac = (state.expenses.toFloat() / budgetAmt.toFloat()).coerceIn(0f, 1f)
                                        val budgetAnim = remember { Animatable(0f) }
                                        LaunchedEffect(budgetFrac) { budgetAnim.animateTo(budgetFrac, tween(600)) }
                                        LinearProgressIndicator(
                                            progress = { budgetAnim.value },
                                            modifier = Modifier.fillMaxWidth(),
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            trackColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.3f)
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            (if (hidden) "•••••• of ••••••" else "${money(state.expenses)} of ${money(budgetAmt)}") +
                                                if (!hidden && state.expenses >= budgetAmt) " · over limit!" else "",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    } else {
                                        Spacer(Modifier.height(4.dp))
                                        TextButton(onClick = onSetBudget) {
                                            Text("Set a spending limit →", color = MaterialTheme.colorScheme.onPrimary)
                                        }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    FocusMiniRow(
                                        label = "Savings",
                                        amountText = if (!savingsLoaded) "\u22EF" else if (hidden) "\u20B1 \u2022\u2022\u2022\u2022\u2022\u2022" else money(savings),
                                        onClick = { heroTab = 1; monthMenu = false }
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    FocusMiniRow(
                                        label = "Credits",
                                        amountText = if (!loanableLoaded) "\u22EF" else if (hidden) "\u20B1 \u2022\u2022\u2022\u2022\u2022\u2022" else money(loanable),
                                        onClick = { heroTab = 2; monthMenu = false }
                                    )
                                    }
                                }
                            }
                        } else if (tab == 1) {
                            PotHeroCard(
                                savings = savings,
                                loaded = savingsLoaded,
                                hidden = hidden,
                                onToggleHidden = { hidden = !hidden },
                                onEdit = onEditSavings,
                                balance = state.balance,
                                credit = loanable,
                                creditLoaded = loanableLoaded,
                                onFocus = { heroTab = it; monthMenu = false }
                            )
                        } else {
                            CreditHeroCard(
                                loanable = loanable,
                                loanableLoaded = loanableLoaded,
                                loaned = loaned,
                                loanedLoaded = loanedLoaded,
                                hidden = hidden,
                                onToggleHidden = { hidden = !hidden },
                                onEdit = onEditLoanable,
                                onRepay = { onTransfer(3) },
                                balance = state.balance,
                                savings = savings,
                                savingsLoaded = savingsLoaded,
                                onFocus = { heroTab = it; monthMenu = false }
                            )
                        }
                    }
                }
            }
        }
        item {
            EnterIn(140) {
                QuickActions(
                    onAdd = onAdd,
                    onTransfer = onTransfer,
                    onBills = onViewBills,
                    onHistory = onViewAll,
                    onBudget = onSetBudget,
                    onPots = onEditSavings
                )
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Spending by Category",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onSetBudget) {
                            Text("See Details ›")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    CategoryDonut(
                        expenses = state.categoryExpenses,
                        budgets = state.catBudgets,
                        centerSub = state.month.format(DateTimeFormatter.ofPattern("MMM yyyy", Locale.US)),
                        hidden = hidden
                    )
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("Family spending", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    val mine = FamilySync.ownerName()
                    val byMember = state.monthlyTransactions
                        .filter { it.type == TYPE_EXPENSE }
                        .groupBy { it.owner.ifBlank { mine } }
                        .mapValues { (_, items) -> items.sumOf { it.amountCentavos } }
                        .entries
                        .sortedByDescending { it.value }
                    if (byMember.isEmpty()) {
                        Text("No expenses this month yet.")
                    } else {
                        val maxSpent = byMember.maxOf { it.value }.coerceAtLeast(1L)
                        byMember.forEachIndexed { index, (name, amount) ->
                            val barAnim = remember { Animatable(0f) }
                            LaunchedEffect(amount) {
                                barAnim.animateTo(amount.toFloat() / maxSpent.toFloat(), tween(700))
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    if (name.isBlank() || name == mine) "You" else name,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(if (hidden) "\u20B1 \u2022\u2022\u2022\u2022\u2022\u2022" else money(amount), fontWeight = FontWeight.SemiBold)
                            }
                            Spacer(Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = { barAnim.value },
                                modifier = Modifier.fillMaxWidth(),
                                color = chartColors[index % chartColors.size]
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Recent Transactions",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onViewAll) {
                            Text("See All ›")
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    val recent = state.monthlyTransactions.take(5)
                    if (recent.isEmpty()) {
                        Text("No transactions this month yet.")
                    } else {
                        recent.forEach { t ->
                            val isIn = t.type == TYPE_INCOME ||
                                t.type == TYPE_TRANSFER_IN || t.type == TYPE_LOAN
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(40.dp)
                                        .background(
                                            categoryTint(t.category, isAppDarkTheme()).copy(alpha = 0.15f),
                                            RoundedCornerShape(12.dp)
                                        )
                                ) {
                                    Text(categoryEmoji(t.category))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        t.note.ifBlank { t.category.ifBlank { prettyType(t.type) } },
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                    Text(
                                        dateFormat.format(LocalDate.ofEpochDay(t.epochDay)) +
                                            (t.category.takeIf { it.isNotBlank() }?.let { " • $it" } ?: ""),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                                Text(
                                    (if (isIn) "+" else "−") + if (hidden) "\u2022\u2022\u2022\u2022\u2022\u2022" else money(t.amountCentavos),
                                    fontWeight = FontWeight.Bold,
                                    color = if (isIn) {
                                        incomeColor()
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Greeting header (v2.97.3): sits above the section pills on Overview. */
@Composable
private fun GreetingHeader(modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
            val hour = LocalTime.now().hour
            val greet = when (hour) {
                in 5..11 -> "Good morning!"
                in 12..17 -> "Good afternoon!"
                else -> "Good evening!"
            }
            val mine = FamilySync.ownerName().substringBefore(" ").ifBlank { "there" }
            // Same photo decode as the top bar (v2.82): Dashboard is a
            // separate composable, so it reads the synced map itself.
            val dashPhotos by FamilySync.photos.collectAsState()
            val myPhotoBmp = remember(dashPhotos) {
                runCatching {
                    val uid = FamilySync.myUid() ?: return@runCatching null
                    val b64 = dashPhotos[uid] ?: return@runCatching null
                    val bytes = Base64.decode(b64, Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }.getOrNull()
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        greet,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Take control of your tomorrow",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                // Photo-first greeting avatar (v2.82): the letter K shows
                // only until a gallery photo is set in the account dialog.
                if (myPhotoBmp != null) {
                    Image(
                        myPhotoBmp.asImageBitmap(),
                        contentDescription = null,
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
                            mine.trim().firstOrNull()?.uppercase() ?: "•",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
    }
}

/** In-card account switcher (v2.97.3): non-focused accounts as tap rows. */
@Composable
private fun FocusMiniRow(label: String, amountText: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.14f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.weight(1f)
        )
        Text(
            amountText,
            style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimary
        )
        Spacer(Modifier.width(4.dp))
        Icon(
            Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary
        )
    }
}

/** Maya segmented pills (v2.97.1): one green pill on a soft track. */
@Composable
private fun MayaPills(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(
                MaterialTheme.colorScheme.surfaceVariant,
                RoundedCornerShape(28.dp)
            )
            .padding(4.dp)
    ) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        if (on) MaterialTheme.colorScheme.primary else Color.Transparent
                    )
                    .clickable { onSelect(i) }
                    .padding(vertical = 10.dp)
            ) {
                Text(
                    label,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (on) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}

/** Staggered entrance (v2.97.1): dashboard sections cascade in on first paint. */
@Composable
private fun EnterIn(delayMs: Int, content: @Composable () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    AnimatedVisibility(
        visible = shown,
        enter = fadeIn(tween(450, delayMillis = delayMs)) +
            slideInVertically(tween(450, delayMillis = delayMs)) { it / 4 }
    ) {
        content()
    }
}

/** Count-up money (v2.97.1): hero figures roll instead of popping in. */
@Composable
private fun CountUpMoney(
    centavos: Long,
    hidden: Boolean,
    style: TextStyle,
    color: Color
) {
    val anim = remember { Animatable(0f) }
    var settled by remember(centavos) { mutableStateOf(false) }
    LaunchedEffect(centavos) {
        anim.animateTo(centavos.toFloat(), tween(600))
        settled = true
    }
    Text(
        if (hidden) "\u20B1 \u2022\u2022\u2022\u2022\u2022\u2022" else if (settled) money(centavos) else money(anim.value.roundToLong()),
        style = style.copy(fontFeatureSettings = "tnum"),
        fontWeight = FontWeight.Bold,
        color = color,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis
    )
}

/** Pulsing dots while pots/credit load. */
@Composable
private fun LoadingDots(color: Color) {
    val shimmer = rememberInfiniteTransition(label = "dots")
    val alpha by shimmer.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "dotsAlpha"
    )
    Text(
        "\u22EF",
        style = MaterialTheme.typography.displayMedium,
        fontWeight = FontWeight.Bold,
        color = color.copy(alpha = alpha)
    )
}

/** Savings hero (v2.97.1): same green shell as the balance hero. */
@Composable
private fun PotHeroCard(
    savings: Long,
    loaded: Boolean,
    hidden: Boolean,
    onToggleHidden: () -> Unit,
    onEdit: () -> Unit,
    balance: Long,
    credit: Long,
    creditLoaded: Boolean,
    onFocus: (Int) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Box {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.linearGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.tertiary
                            )
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .size(120.dp)
                    .align(Alignment.TopEnd)
                    .background(
                        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.12f),
                        CircleShape
                    )
            )
            Column(Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Total Savings",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onToggleHidden,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            if (hidden) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (hidden) "Show savings" else "Hide savings",
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
                if (loaded) {
                    CountUpMoney(
                        centavos = savings,
                        hidden = hidden,
                        style = MaterialTheme.typography.displayMedium,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    LoadingDots(MaterialTheme.colorScheme.onPrimary)
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = onEdit) {
                    Text("Manage pots \u2192", color = MaterialTheme.colorScheme.onPrimary)
                }
                Spacer(Modifier.height(8.dp))
                FocusMiniRow(
                    label = "Balance",
                    amountText = if (hidden) "\u20B1 \u2022\u2022\u2022\u2022\u2022\u2022" else money(balance),
                    onClick = { onFocus(0) }
                )
                Spacer(Modifier.height(8.dp))
                FocusMiniRow(
                    label = "Credits",
                    amountText = if (!creditLoaded) "\u22EF" else if (hidden) "\u20B1 \u2022\u2022\u2022\u2022\u2022\u2022" else money(credit),
                    onClick = { onFocus(2) }
                )
            }
        }
    }
}

/** Credit hero (v2.97.1): available credit up top, owed + repay below. */
@Composable
private fun CreditHeroCard(
    loanable: Long,
    loanableLoaded: Boolean,
    loaned: Long,
    loanedLoaded: Boolean,
    hidden: Boolean,
    onToggleHidden: () -> Unit,
    onEdit: () -> Unit,
    onRepay: () -> Unit,
    balance: Long,
    savings: Long,
    savingsLoaded: Boolean,
    onFocus: (Int) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Box {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.linearGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.tertiary
                            )
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .size(120.dp)
                    .align(Alignment.TopEnd)
                    .background(
                        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.12f),
                        CircleShape
                    )
            )
            Column(Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Available Credit",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onToggleHidden,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            if (hidden) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (hidden) "Show credit" else "Hide credit",
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
                if (loanableLoaded) {
                    CountUpMoney(
                        centavos = loanable,
                        hidden = hidden,
                        style = MaterialTheme.typography.displayMedium,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    LoadingDots(MaterialTheme.colorScheme.onPrimary)
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (hidden || !loanedLoaded) {
                            "Owed \u2022\u2022\u2022\u2022\u2022\u2022"
                        } else {
                            "Owed ${money(loaned)}"
                        },
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onEdit) {
                        Text("Edit", color = MaterialTheme.colorScheme.onPrimary)
                    }
                    TextButton(onClick = onRepay) {
                        Text("\uD83D\uDCB3 Repay \u2192", color = MaterialTheme.colorScheme.onPrimary)
                    }
                Spacer(Modifier.height(8.dp))
                FocusMiniRow(
                    label = "Balance",
                    amountText = if (hidden) "\u20B1 \u2022\u2022\u2022\u2022\u2022\u2022" else money(balance),
                    onClick = { onFocus(0) }
                )
                Spacer(Modifier.height(8.dp))
                FocusMiniRow(
                    label = "Savings",
                    amountText = if (!savingsLoaded) "\u22EF" else if (hidden) "\u20B1 \u2022\u2022\u2022\u2022\u2022\u2022" else money(savings),
                    onClick = { onFocus(1) }
                )
                }
            }
        }
    }
}

/** Maya quick-action grid (v2.97.1): every money move, one tap away. */
@Composable
private fun QuickActions(
    onAdd: () -> Unit,
    onTransfer: (Int) -> Unit,
    onBills: () -> Unit,
    onHistory: () -> Unit,
    onBudget: () -> Unit,
    onPots: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                ActionTile("\u2795", "Add", Modifier.weight(1f), onAdd)
                ActionTile("\uD83D\uDD04", "Transfer", Modifier.weight(1f)) { onTransfer(0) }
                ActionTile("\uD83E\uDDFE", "Bills", Modifier.weight(1f), onBills)
                ActionTile("\uD83C\uDFAF", "Budget", Modifier.weight(1f), onBudget)
            }
            Row(modifier = Modifier.fillMaxWidth()) {
                ActionTile("\uD83C\uDFE6", "Take", Modifier.weight(1f)) { onTransfer(2) }
                ActionTile("\uD83D\uDCB3", "Repay", Modifier.weight(1f)) { onTransfer(3) }
                ActionTile("\uD83D\uDCBE", "Pots", Modifier.weight(1f), onPots)
                ActionTile("\uD83D\uDCDC", "History", Modifier.weight(1f), onHistory)
            }
        }
    }
}

/** One grid tile with a press-bounce instead of a ripple. */
@Composable
private fun ActionTile(
    emoji: String,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = tween(120),
        label = "tilePress"
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(16.dp))
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(52.dp)
                .background(
                    MaterialTheme.colorScheme.primaryContainer,
                    RoundedCornerShape(18.dp)
                )
        ) {
            Text(emoji, style = MaterialTheme.typography.titleLarge)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Frosted Income/Expenses panel inside the balance card. */
@Composable
private fun BalancePanel(
    arrow: String,
    label: String,
    amount: String,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .background(
                MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.18f),
                RoundedCornerShape(12.dp)
            )
            .padding(12.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(32.dp)
                .background(
                    MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.25f),
                    CircleShape
                )
        ) {
            Text(
                arrow,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimary
            )
        }
        Column {
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimary
            )
            Text(
                amount,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Friendly label for rows that carry no category (income has none). */
private fun prettyType(type: String): String = when (type) {
    TYPE_INCOME -> "Income"
    TYPE_TRANSFER_OUT -> "To savings"
    TYPE_TRANSFER_IN -> "From savings"
    TYPE_LOAN -> "Loan taken"
    TYPE_REPAY -> "Loan repaid"
    TYPE_REPAY_SAV -> "Loan repaid"
    else -> "Expense"
}

/** Donut legend percent: sub-1% slices show <1%, never a lying 0%. */
private fun donutPct(amount: Long, total: Long): String {
    if (total <= 0 || amount <= 0) return "0%"
    val pct = amount * 100.0 / total
    return if (pct < 1.0) "<1%" else "${(pct + 0.5).toInt()}%"
}

@Composable
private fun CategoryDonut(
    expenses: Map<String, Long>,
    budgets: Map<String, Long> = emptyMap(),
    centerSub: String = "",
    hidden: Boolean = false
) {
    val positive = expenses.filterValues { it > 0 }
    if (positive.isEmpty()) {
        Text("No expenses this month yet.")
        return
    }
    val total = positive.values.sum().coerceAtLeast(1L)
    val sorted = positive.entries.sortedByDescending { it.value }
    // Slice colors = category identity (same tints as the transaction
    // chips) so Food is orange everywhere — not rank-purple in the donut.
    val slices = sorted.take(5).map { e ->
        Triple(e.key, e.value, categoryTint(e.key, isAppDarkTheme()))
    } + (sorted.drop(5).sumOf { it.value }.takeIf { it > 0 }?.let {
        listOf(Triple("Rest", it, Color(0xFF9E9E9E)))
    } ?: emptyList())
    val sweepAnim = remember { Animatable(0f) }
    LaunchedEffect(total) {
        sweepAnim.snapTo(0f)
        sweepAnim.animateTo(1f, tween(900))
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        // Roomier donut (v2.82): 140dp ring, legend pushed right —
        // trackless bars are short now so they don't need the width.
        // Pushed-right legend (v2.83): donut takes the room, fixed legend
        // hugs the right edge, slack lives in the middle as breathing space.
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.size(150.dp)) {
                var start = -90f
                slices.forEach { (_, amount, color) ->
                    val sweep = amount.toFloat() / total.toFloat() * 360f
                    drawArc(
                        color = color,
                        startAngle = start,
                        sweepAngle = ((sweep - 3f).coerceAtLeast(1f)) * sweepAnim.value,
                        useCenter = false,
                        style = Stroke(width = 26.dp.toPx())
                    )
                    start += sweep
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // Compact amount: full "₱12,345.67" is wider than the hole
                // once spend passes ~₱999 and would spill over the ring.
                Text(
                    if (hidden) "\u20B1 \u2022\u2022" else moneyCompact(total),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    centerSub.ifBlank { "spent" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        // Compact legend (v2.83): 124dp fixed — short percent bars
        // don't need fluid width; the donut takes the rest.
        Column(
            modifier = Modifier.width(124.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            slices.forEach { (name, amount, color) ->
                val cap = budgets[name]
                val over = cap != null && cap > 0 && amount >= cap
                val progress = if (cap != null && cap > 0) {
                    (amount.toFloat() / cap.toFloat()).coerceIn(0f, 1f)
                } else {
                    (amount.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                }
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            name,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            if (hidden) "\u2022\u2022%" else donutPct(amount, total),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        if (hidden) "\u20B1 \u2022\u2022\u2022\u2022\u2022\u2022" else if (cap != null && cap > 0) "${money(amount)} / ${money(cap)}" else money(amount),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (over) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1
                    )
                    Spacer(Modifier.height(2.dp))
                    // Trackless bar (v2.81): length IS the share — the
                    // unfilled part shows nothing, so rows stop looking
                    // full. 5% floor keeps dust slices visible as a nub.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth((progress.coerceAtLeast(0.05f)) * sweepAnim.value)
                                .height(6.dp)
                                .background(
                                    color = if (over) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        color
                                    },
                                    shape = RoundedCornerShape(3.dp)
                                )
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun History(
    state: MoneyUiState,
    onEdit: (TransactionEntity) -> Unit,
    onDelete: (TransactionEntity) -> Unit,
    onAdd: () -> Unit
) {
    var typeFilter by remember { mutableStateOf<String?>(null) }
    var categoryFilter by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    val filtered = remember(state.allTransactions, typeFilter, categoryFilter, query) {
        val tf = typeFilter
        val q = query.trim().lowercase()
        state.allTransactions.filter { transaction ->
            (tf == null || typeMatches(tf, transaction.type)) &&
                (categoryFilter == null || transaction.category == categoryFilter ||
                    (categoryFilter == "Income" && transaction.category == "Salary")) &&
                (q.isEmpty() || matchesQuery(transaction, q))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Transactions",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                val fOut = filtered.filter { it.type == TYPE_EXPENSE }.sumOf { it.amountCentavos }
                val fIn = filtered.filter { it.type == TYPE_INCOME }.sumOf { it.amountCentavos }
                Text(
                    "${filtered.size} items · ${money(fIn)} in · ${money(fOut)} out",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(onClick = onAdd) {
                Text("＋ Add")
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Search note, category, amount…") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Filled.Clear, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true
        )
        Spacer(Modifier.height(8.dp))
        FilterMenu(
            selectedType = typeFilter,
            selectedCategory = categoryFilter,
            onTypeSelected = { typeFilter = it },
            onCategorySelected = { categoryFilter = it }
        )
        Spacer(Modifier.height(8.dp))
        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text("No transactions found for these filters.")
            }
        } else {
            val today = LocalDate.now().toEpochDay()
            val grouped = remember(filtered) {
                filtered.sortedByDescending { it.epochDay }.groupBy { it.epochDay }
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                grouped.forEach { (day, txns) ->
                    item(key = "day-$day") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                when (day) {
                                    today -> "Today"
                                    today - 1 -> "Yesterday"
                                    else -> dateFormat.format(LocalDate.ofEpochDay(day))
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            val dayOut = txns.filter { it.type == TYPE_EXPENSE }.sumOf { it.amountCentavos }
                            val dayIn = txns.filter { it.type == TYPE_INCOME }.sumOf { it.amountCentavos }
                            if (dayOut > 0 || dayIn > 0) {
                                Text(
                                    listOf(
                                        if (dayIn > 0) "↑ ${money(dayIn)}" else null,
                                        if (dayOut > 0) "↓ ${money(dayOut)}" else null
                                    ).filterNotNull().joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    items(txns, key = { it.id }) { transaction ->
                        val dismissState = rememberSwipeToDismissBoxState(
                            confirmValueChange = { value ->
                                if (value == SwipeToDismissBoxValue.EndToStart) {
                                    onDelete(transaction)
                                    true
                                } else {
                                    false
                                }
                            }
                        )
                        SwipeToDismissBox(
                            state = dismissState,
                            backgroundContent = {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 16.dp),
                                    contentAlignment = Alignment.CenterEnd
                                ) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = "Delete",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        ) {
                            TransactionRow(
                                transaction = transaction,
                                onEdit = { onEdit(transaction) }
                            )
                        }
                    }
                }
            }
        }
    }
}

private const val FILTER_TRANSFERS = "TRANSFERS"
private const val FILTER_LOANS = "LOANS"

private fun typeMatches(filter: String, type: String): Boolean = when (filter) {
    FILTER_TRANSFERS -> type == TYPE_TRANSFER_OUT || type == TYPE_TRANSFER_IN
    FILTER_LOANS -> type == TYPE_LOAN || type == TYPE_REPAY || type == TYPE_REPAY_SAV
    else -> type == filter
}

private fun matchesQuery(t: TransactionEntity, q: String): Boolean {
    if (t.note.lowercase().contains(q)) return true
    if (t.category.lowercase().contains(q)) return true
    if (t.owner.lowercase().contains(q)) return true
    if (centavosToInput(t.amountCentavos).contains(q)) return true
    return (t.amountCentavos / 100).toString().contains(q)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterMenu(
    selectedType: String?,
    selectedCategory: String?,
    onTypeSelected: (String?) -> Unit,
    onCategorySelected: (String?) -> Unit
) {
    var typeExpanded by remember { mutableStateOf(false) }
    var catExpanded by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box {
            FilterChip(
                selected = selectedType != null,
                onClick = { typeExpanded = true },
                label = {
                    Text(
                        when (selectedType) {
                            TYPE_INCOME -> "Income"
                            TYPE_EXPENSE -> "Expenses"
                            FILTER_TRANSFERS -> "Transfers"
                            FILTER_LOANS -> "Loans"
                            else -> "All"
                        }
                    )
                }
            )
            DropdownMenu(
                expanded = typeExpanded,
                onDismissRequest = { typeExpanded = false }
            ) {
                DropdownMenuItem(
                    text = { Text("All") },
                    leadingIcon = {
                        if (selectedType == null) Icon(Icons.Filled.Check, contentDescription = null)
                    },
                    onClick = { onTypeSelected(null); typeExpanded = false }
                )
                DropdownMenuItem(
                    text = { Text("Income") },
                    leadingIcon = {
                        if (selectedType == TYPE_INCOME) Icon(Icons.Filled.Check, contentDescription = null)
                    },
                    onClick = { onTypeSelected(TYPE_INCOME); typeExpanded = false }
                )
                DropdownMenuItem(
                    text = { Text("Expenses") },
                    leadingIcon = {
                        if (selectedType == TYPE_EXPENSE) Icon(Icons.Filled.Check, contentDescription = null)
                    },
                    onClick = { onTypeSelected(TYPE_EXPENSE); typeExpanded = false }
                )
                DropdownMenuItem(
                    text = { Text("Transfers") },
                    leadingIcon = {
                        if (selectedType == FILTER_TRANSFERS) Icon(Icons.Filled.Check, contentDescription = null)
                    },
                    onClick = { onTypeSelected(FILTER_TRANSFERS); typeExpanded = false }
                )
                DropdownMenuItem(
                    text = { Text("Loans") },
                    leadingIcon = {
                        if (selectedType == FILTER_LOANS) Icon(Icons.Filled.Check, contentDescription = null)
                    },
                    onClick = { onTypeSelected(FILTER_LOANS); typeExpanded = false }
                )
            }
        }
        Box {
            FilterChip(
                selected = selectedCategory != null,
                onClick = { catExpanded = true },
                label = { Text(selectedCategory ?: "All categories") }
            )
            DropdownMenu(
                expanded = catExpanded,
                onDismissRequest = { catExpanded = false }
            ) {
                DropdownMenuItem(
                    text = { Text("All categories") },
                    leadingIcon = {
                        if (selectedCategory == null) Icon(Icons.Filled.Check, contentDescription = null)
                    },
                    onClick = { onCategorySelected(null); catExpanded = false }
                )
                categories.forEach { category ->
                    DropdownMenuItem(
                        text = { Text(category) },
                        leadingIcon = {
                            if (selectedCategory == category) Icon(Icons.Filled.Check, contentDescription = null)
                        },
                        onClick = { onCategorySelected(category); catExpanded = false }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Savings") },
                    leadingIcon = {
                        if (selectedCategory == "Savings") Icon(Icons.Filled.Check, contentDescription = null)
                    },
                    onClick = { onCategorySelected("Savings"); catExpanded = false }
                )
                DropdownMenuItem(
                    text = { Text("Loan") },
                    leadingIcon = {
                        if (selectedCategory == "Loan") Icon(Icons.Filled.Check, contentDescription = null)
                    },
                    onClick = { onCategorySelected("Loan"); catExpanded = false }
                )
                DropdownMenuItem(
                    text = { Text("Income") },
                    leadingIcon = {
                        if (selectedCategory == "Income") Icon(Icons.Filled.Check, contentDescription = null)
                    },
                    onClick = { onCategorySelected("Income"); catExpanded = false }
                )
            }
        }
    }
}

@Composable
private fun TransactionRow(
    transaction: TransactionEntity,
    onEdit: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .background(
                        categoryTint(transaction.category, isAppDarkTheme()).copy(alpha = 0.15f),
                        RoundedCornerShape(14.dp)
                    )
            ) {
                Text(
                    categoryEmoji(transaction.category),
                    style = MaterialTheme.typography.titleMedium
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    when (transaction.type) {
                        TYPE_TRANSFER_OUT -> "Balance → Savings"
                        TYPE_TRANSFER_IN -> "Savings → Balance"
                        TYPE_LOAN -> "Loan → Balance"
                        TYPE_REPAY -> "Balance → Loan"
                        TYPE_REPAY_SAV -> "Savings → Loan"
                        else -> transaction.category +
                            (transaction.note.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
                    },
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    listOf(
                        transaction.owner.takeIf { it.isNotBlank() },
                        dateFormat.format(LocalDate.ofEpochDay(transaction.epochDay))
                    ).filterNotNull().joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Text(
                (if (transaction.type == TYPE_TRANSFER_OUT || transaction.type == TYPE_REPAY || transaction.type == TYPE_REPAY_SAV) "−" else if (transaction.type == TYPE_INCOME || transaction.type == TYPE_TRANSFER_IN || transaction.type == TYPE_LOAN) "+" else "") + money(transaction.amountCentavos),
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = if (transaction.type == TYPE_INCOME || transaction.type == TYPE_TRANSFER_IN || transaction.type == TYPE_LOAN) {
                    incomeColor()
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** M3 (v2.92): AI queue across rotation — entity as a Bundle-safe field list. */
private val AiDraftSaver = Saver<MutableState<List<TransactionEntity>>, ArrayList<List<Any>>>(
    save = { state ->
        ArrayList(
            state.value.map { d ->
                listOf(d.id, d.amountCentavos, d.type, d.category, d.epochDay, d.note, d.remoteId, d.updatedAt, d.owner)
            }
        )
    },
    restore = { lists ->
        mutableStateOf(
            lists.map { l ->
                TransactionEntity(
                    id = l[0] as Long,
                    amountCentavos = l[1] as Long,
                    type = l[2] as String,
                    category = l[3] as String,
                    epochDay = l[4] as Long,
                    note = l[5] as String,
                    remoteId = (l.getOrNull(6) as? String) ?: "",
                    updatedAt = (l.getOrNull(7) as? Long) ?: 0L,
                    owner = (l.getOrNull(8) as? String) ?: ""
                )
            }
        )
    }
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TransactionDialog(
    existing: TransactionEntity?,
    onDismiss: () -> Unit,
    onSave: (TransactionEntity) -> Unit,
    titleSuffix: String = "",
    onDelete: (() -> Unit)? = null
) {
    var amountText by remember(existing) {
        mutableStateOf(existing?.let { centavosToInput(it.amountCentavos) } ?: "")
    }
    var noteText by remember(existing) { mutableStateOf(existing?.note ?: "") }
    var selectedType by remember(existing) { mutableStateOf(existing?.type ?: TYPE_EXPENSE) }
    var selectedCategory by remember(existing) {
        mutableStateOf(existing?.category?.takeIf { it in categories } ?: categories.first())
    }
    var selectedEpochDay by remember(existing) { mutableLongStateOf(existing?.epochDay ?: LocalDate.now().toEpochDay()) }
    var showDatePicker by remember { mutableStateOf(false) }
    var categoryMenuExpanded by remember { mutableStateOf(false) }

    val parsedAmount = parseAmount(amountText)
    val amountError = amountText.isNotBlank() && parsedAmount == null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text((if (existing == null || existing.id == 0L) "Add transaction" else "Edit transaction") + titleSuffix) },
        text = {
            // Scrollable: chips + fields + buttons overflow small screens
            // and keyboard-up states without this.
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedType == TYPE_INCOME,
                        onClick = { selectedType = TYPE_INCOME },
                        label = { Text("Income") }
                    )
                    FilterChip(
                        selected = selectedType == TYPE_EXPENSE,
                        onClick = { selectedType = TYPE_EXPENSE },
                        label = { Text("Expense") }
                    )
                    if (existing?.type == TYPE_TRANSFER_OUT || existing?.type == TYPE_TRANSFER_IN || existing?.type == TYPE_LOAN || existing?.type == TYPE_REPAY || existing?.type == TYPE_REPAY_SAV) {
                        FilterChip(
                            selected = selectedType == TYPE_TRANSFER_OUT || selectedType == TYPE_TRANSFER_IN || selectedType == TYPE_LOAN || selectedType == TYPE_REPAY || selectedType == TYPE_REPAY_SAV,
                            onClick = { selectedType = existing?.type ?: TYPE_EXPENSE },
                            label = { Text(if (existing?.type == TYPE_LOAN || existing?.type == TYPE_REPAY || existing?.type == TYPE_REPAY_SAV) "Loan" else "Transfer") }
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Amount in pesos") },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = amountError,
                    supportingText = {
                        if (amountError) {
                            Text("Enter a positive amount with up to 2 decimals.")
                        }
                    },
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                // Two per row: all four clip on 320dp screens / big fonts.
                listOf(50L, 100L, 500L, 1000L).chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { q ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    val cur = parseAmount(amountText) ?: 0L
                                    amountText = centavosToInput(cur + q * 100L)
                                },
                                label = { Text("+$q") }
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
                if (selectedType == TYPE_EXPENSE) {
                    Spacer(Modifier.height(12.dp))
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { categoryMenuExpanded = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Category: $selectedCategory")
                        }
                        DropdownMenu(
                            expanded = categoryMenuExpanded,
                            onDismissRequest = { categoryMenuExpanded = false }
                        ) {
                            categories.forEach { category ->
                                DropdownMenuItem(
                                    text = { Text(category) },
                                    onClick = {
                                        selectedCategory = category
                                        categoryMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = { showDatePicker = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Date: ${dateFormat.format(LocalDate.ofEpochDay(selectedEpochDay))}")
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("Note (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                enabled = parsedAmount != null,
                onClick = {
                    onSave(
                        TransactionEntity(
                            id = existing?.id ?: 0,
                            amountCentavos = parsedAmount!!,
                            type = selectedType,
                            category = if (selectedType == TYPE_EXPENSE) selectedCategory
                                else if (selectedType == TYPE_INCOME) "Income"
                                else existing?.category ?: "Savings",
                            epochDay = selectedEpochDay,
                            note = noteText.trim(),
                            remoteId = existing?.remoteId ?: "",
                            owner = existing?.owner ?: ""
                        )
                    )
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("Delete")
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = LocalDate.ofEpochDay(selectedEpochDay)
                .atStartOfDay(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli(),
            // No future dates: a tx logged next month would vanish from view.
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                    utcTimeMillis <= System.currentTimeMillis()
            }
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            val picked = Instant.ofEpochMilli(millis)
                                .atZone(ZoneId.systemDefault())
                                .toLocalDate()
                                .toEpochDay()
                            selectedEpochDay = minOf(picked, LocalDate.now().toEpochDay())
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("OK")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

@Composable
private fun MoneyEditDialog(
    balance: Long,
    savings: Long,
    loanable: Long,
    loaned: Long,
    onDismiss: () -> Unit,
    onSave: (newBalance: Long, newSavings: Long, newLoanable: Long, newLoaned: Long) -> Unit
) {
    var balanceText by remember(balance) { mutableStateOf(centavosToInput(balance)) }
    var savingsText by remember(savings) { mutableStateOf(centavosToInput(savings)) }
    var loanText by remember(loanable) { mutableStateOf(centavosToInput(loanable)) }
    var loanedText by remember(loaned) { mutableStateOf(centavosToInput(loaned)) }
    val pBal = parseAmountOrZero(balanceText)
    val pSav = parseAmountOrZero(savingsText)
    val pLoan = parseAmountOrZero(loanText)
    val pLoaned = parseAmountOrZero(loanedText)
    val allOk = pBal != null && pSav != null && pLoan != null && pLoaned != null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit money") },
        text = {
            Column {
                Text("All four figures, pre-filled. Saving overwrites — nothing gets added twice.")
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = balanceText,
                    onValueChange = { balanceText = it },
                    label = { Text("Available Balance") },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = balanceText.isNotBlank() && pBal == null,
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = savingsText,
                    onValueChange = { savingsText = it },
                    label = { Text("Savings") },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = savingsText.isNotBlank() && pSav == null,
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = loanText,
                    onValueChange = { loanText = it },
                    label = { Text("Credits") },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = loanText.isNotBlank() && pLoan == null,
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = loanedText,
                    onValueChange = { loanedText = it },
                    label = { Text("Loaned (owed)") },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = loanedText.isNotBlank() && pLoaned == null,
                    singleLine = true
                )
                if (!allOk) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Enter 0 or more in every field (up to 2 decimals).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = allOk,
                onClick = { onSave(pBal!!, pSav!!, pLoan!!, pLoaned!!) }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TransferDialog(
    balance: Long,
    savings: Long,
    loanable: Long,
    loaned: Long,
    initialMode: Int = 0,
    onDismiss: () -> Unit,
    onSave: (mode: Int, amountCentavos: Long, fromSavings: Boolean) -> Unit
) {
    var mode by remember(initialMode) { mutableIntStateOf(initialMode) } // 0 →Savings, 1 →Balance, 2 Take, 3 Repay
    var repayFromSavings by remember { mutableStateOf(false) }
    var amountText by remember { mutableStateOf("") }
    val parsedAmount = parseAmount(amountText)
    val repaySource = if (repayFromSavings) savings else balance
    val limit = when (mode) { 0 -> balance 1 -> savings 2 -> loanable else -> minOf(repaySource, loaned) }
    val overLimit = parsedAmount != null && parsedAmount > limit
    val badFormat = amountText.isNotBlank() && parsedAmount == null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Transfer") },
        text = {
            Column {
                Text(
                    "Balance ${money(balance)} · Savings ${money(savings)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Credits ${money(loanable)} · Loaned ${money(loaned)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "Move money",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = mode == 0,
                        onClick = { mode = 0 },
                        label = { Text("→ Savings") }
                    )
                    FilterChip(
                        selected = mode == 1,
                        onClick = { mode = 1 },
                        label = { Text("→ Balance") }
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Loans",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = mode == 2,
                        onClick = { mode = 2 },
                        label = { Text("🏦 Take") }
                    )
                    FilterChip(
                        selected = mode == 3,
                        onClick = { mode = 3 },
                        label = { Text("💳 Repay") }
                    )
                }
                if (mode == 3) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Pay from",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !repayFromSavings,
                            onClick = { repayFromSavings = false },
                            label = { Text("Balance") }
                        )
                        FilterChip(
                            selected = repayFromSavings,
                            onClick = { repayFromSavings = true },
                            label = { Text("Savings") }
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    when (mode) {
                        0 -> "Balance ${money(balance)} → Savings"
                        1 -> "Savings ${money(savings)} → Balance"
                        2 -> "Credits ${money(loanable)} → Balance"
                        else -> if (repayFromSavings) "Savings ${money(savings)} → Loan (owe ${money(loaned)})"
                        else "Balance ${money(balance)} → Loan (owe ${money(loaned)})"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Amount in pesos") },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = overLimit || badFormat,
                    supportingText = {
                        if (overLimit) {
                            Text("Only " + money(limit) + if (mode == 3) " repayable." else " available.")
                        } else if (badFormat) {
                            Text("Enter a positive amount with up to 2 decimals.")
                        }
                    },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                enabled = parsedAmount != null && !overLimit,
                onClick = { onSave(mode, parsedAmount!!, repayFromSavings && mode == 3) }
            ) {
                Text("Transfer")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun BudgetDialog(
    currentBudget: Long?,
    currentCats: Map<String, Long>,
    spentByCat: Map<String, Long>,
    onDismiss: () -> Unit,
    onSave: (Long?, Map<String, Long?>) -> Unit
) {
    var amountText by remember(currentBudget) {
        mutableStateOf(currentBudget?.let { centavosToInput(it) } ?: "")
    }
    val parsedAmount = parseAmount(amountText)
    val amountError = amountText.isNotBlank() && parsedAmount == null
    val catTexts = remember {
        mutableStateMapOf<String, String>().apply {
            categories.forEach { put(it, currentCats[it]?.let { lim -> centavosToInput(lim) } ?: "") }
        }
    }
    val parsedCats = categories.associateWith { cat ->
        val t = catTexts[cat].orEmpty()
        if (t.isBlank()) null else parseAmount(t)
    }
    val catErrors = categories.filter { cat ->
        catTexts[cat].orEmpty().isNotBlank() && parsedCats[cat] == null
    }
    val allOk = (amountText.isBlank() || parsedAmount != null) && catErrors.isEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Budgets") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Monthly cap. Clear a field to remove that limit.")
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Monthly limit in pesos") },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = amountError,
                    supportingText = {
                        if (amountError) {
                            Text("Enter a positive amount with up to 2 decimals.")
                        }
                    },
                    singleLine = true
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "Per-category limits",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                categories.forEach { cat ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(vertical = 4.dp)
                    ) {
                        Text(categoryEmoji(cat), style = MaterialTheme.typography.titleMedium)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(cat, fontWeight = FontWeight.SemiBold)
                            spentByCat[cat]?.let { spent ->
                                Text(
                                    "spent ${money(spent)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        OutlinedTextField(
                            value = catTexts[cat].orEmpty(),
                            onValueChange = { catTexts[cat] = it },
                            modifier = Modifier.width(132.dp),
                            placeholder = { Text("—") },
                            singleLine = true,
                            isError = catErrors.contains(cat),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                        )
                    }
                }
                if (catErrors.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Fix the highlighted limits (positive amounts only).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = allOk,
                onClick = {
                    onSave(
                        if (amountText.isBlank()) null else parsedAmount,
                        categories.associateWith { parsedCats[it] }
                    )
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

/** Compact pesos for tight spots (donut hole): ₱12.3k / ₱1.2M. */
internal fun moneyCompact(centavos: Long): String {
    val abs = kotlin.math.abs(centavos / 100.0)
    val prefix = if (centavos < 0) "−₱" else "₱"
    return when {
        abs >= 1_000_000 -> prefix + String.format(Locale.US, "%.1fM", abs / 1_000_000)
        abs >= 10_000 -> prefix + String.format(Locale.US, "%.1fk", abs / 1_000)
        else -> money(centavos)
    }
}

/** Income green that stays readable on light AND dark/AMOLED surfaces. */
@Composable
private fun incomeColor(): Color {
    val s = MaterialTheme.colorScheme.surface
    val dark = s.red + s.green + s.blue < 1.5f
    return if (dark) Color(0xFF51CF66) else Color(0xFF2F9E44)
}

internal fun money(centavos: Long): String {
    val format = NumberFormat.getNumberInstance(Locale.US).apply {
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }
    val prefix = if (centavos < 0) "−₱" else "₱"
    val value = BigDecimal.valueOf(centavos).abs().movePointLeft(2)
    return prefix + format.format(value)
}

internal fun parseAmount(text: String): Long? {
    val trimmed = text.trim().replace(Regex("[,\\s₱\\$]"), "")
    if (!Regex("^[0-9]{1,10}(\\.[0-9]{1,2})?$").matches(trimmed)) return null
    return try {
        val centavos = BigDecimal(trimmed).movePointRight(2).longValueExact()
        if (centavos > 0) centavos else null
    } catch (_: Exception) {
        null
    }
}

/** Same as parseAmount but accepts 0 (for the money editor). Blank = invalid. */
internal fun parseAmountOrZero(text: String): Long? {
    val trimmed = text.trim().replace(Regex("[,\\s₱\\$]"), "")
    if (trimmed.isEmpty()) return null
    if (!Regex("^[0-9]{1,10}(\\.[0-9]{1,2})?$").matches(trimmed)) return null
    return try {
        val centavos = BigDecimal(trimmed).movePointRight(2).longValueExact()
        if (centavos >= 0) centavos else null
    } catch (_: Exception) {
        null
    }
}

internal fun centavosToInput(centavos: Long): String {
    return String.format(Locale.US, "%.2f", centavos / 100.0)
}
