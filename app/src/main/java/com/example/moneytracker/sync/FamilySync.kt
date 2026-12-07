// Copyright (c) 2026 Kevin D.L. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.sync

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.content.Intent
import android.location.Location
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.moneytracker.MainActivity
import com.example.moneytracker.data.BudgetEntity
import com.example.moneytracker.data.MoneyDatabase
import com.example.moneytracker.data.MoneyDao
import com.example.moneytracker.data.TransactionEntity
import com.example.moneytracker.money.PaySchedule
import com.example.moneytracker.money.PaySettings
import com.example.moneytracker.money.cachePaydaySnapshot
import com.example.moneytracker.tracking.ActivityReceiver
import com.example.moneytracker.tracking.LocationShareService
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import android.os.SystemClock
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionRequest
import com.google.android.gms.location.DetectedActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

data class MemberLocation(
    val uid: String = "",
    val name: String = "",
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    val updatedAt: Long = 0L,
    val activity: String = "",
    val battery: Int = -1,
    val speedMps: Float = -1f,
    // Saver mode (v2.95): phone asleep after 7 min still; pin shows 🌱.
    val saver: Boolean = false
)

data class Place(
    val id: String = "",
    val name: String = "",
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    val radius: Int = 200
)

data class HistoryPoint(
    val at: Long = 0L,
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    val activity: String = "",
    val battery: Int = -1,
    val acc: Float = -1f
)

data class TripPoint(
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    val at: Long = 0L
)

data class Trip(
    val id: String = "",
    val startAt: Long = 0L,
    val endAt: Long = 0L,
    val distanceM: Float = 0f,
    val maxKmh: Int = 0,
    val startLat: Double = 0.0,
    val startLng: Double = 0.0,
    val endLat: Double = 0.0,
    val endLng: Double = 0.0,
    val activity: String = "driving",
    val points: List<TripPoint> = emptyList()
)

data class DriveEvent(
    val id: String = "",
    val uid: String = "",
    val name: String = "Family",
    val type: String = "started",
    val at: Long = 0L,
    val distanceM: Float = 0f,
    val durationS: Long = 0L,
    val maxKmh: Int = 0,
    val kmh: Int = 0
)

data class ArrivalEvent(
    val id: String = "",
    val uid: String = "",
    val name: String = "Family",
    val place: String = "",
    val kind: String = "arrived",
    val at: Long = 0L
)

data class CrashReport(
    val id: String = "",
    val uid: String = "",
    val name: String = "Family",
    val device: String = "",
    val android: String = "",
    val appVersion: String = "",
    val trace: String = "",
    val at: Long = 0L
)

data class SosAlert(
    val id: String = "",
    val uid: String = "",
    val name: String = "",
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    val battery: Int = -1,
    val at: Long = 0L,
    // Crash guard (v2.95): kind="crash" + impact G. Old docs read as "".
    val kind: String = "",
    val maxG: Float = 0f
)

data class Bill(
    val id: String = "",
    val name: String = "",
    val amountCentavos: Long = 0L,
    val dueDay: Int = 1,
    val lastPaidMonth: String = "",
    val by: String = "",
    val autoPay: Boolean = false,
    /** Kload-style prepaid load: no due day, no Paid badge — just top-ups. */
    val prepaid: Boolean = false
)

data class Checkin(
    val uid: String = "",
    val name: String = "",
    val text: String = "",
    val at: Long = 0L
)

data class FamilyEvent(
    val id: String = "",
    val title: String = "",
    val epochDay: Long = 0L,
    val note: String = "",
    val by: String = ""
)

data class Poll(
    val id: String = "",
    val question: String = "",
    val options: List<String> = emptyList(),
    val votes: Map<String, Int> = emptyMap(),
    val by: String = "",
    val open: Boolean = true,
    val at: Long = 0L
)

data class AlarmCall(
    val id: String = "",
    val toUid: String = "",
    val fromUid: String = "",
    val fromName: String = "",
    val sound: String = "siren",
    val at: Long = 0L,
    val force: Boolean = false
)

/**
 * Family cloud sync backed by Firebase (Auth + Firestore).
 *
 * - Local Room DB always works offline; sync runs when signed in + family joined.
 * - Money: last-write-wins by [TransactionEntity.updatedAt].
 * - Members: live location + activity docs at families/{code}/locations/{uid}.
 */
object FamilySync {
    private const val PREFS = "family_sync"
    private const val KEY_FAMILY = "family_id"
    private const val KEY_OWNER = "owner_name"
    private const val KEY_SHARING = "sharing_on"
    private const val KEY_EATER = "eater_on"
    private const val KEY_AUTH_UID = "auth_uid"
    private const val KEY_KNOWN_TX = "known_tx_ids"
    private const val KEY_KNOWN_BUDGET = "known_budget_ids"
    private const val KEY_PENDING = "pending_deletes"
    private const val KEY_LAST_ARR = "last_arrival_at"
    private const val KEY_LAST_DRIVE = "last_drive_at"
    private const val KEY_LASTH_LAT = "lasth_lat"
    private const val KEY_LASTH_LNG = "lasth_lng"
    private const val KEY_LAST_SOS = "last_sos_at"
    private const val KEY_LAST_BATT = "last_batt_at"
    private const val KEY_LAST_CHECKIN = "last_checkin_at"
    private const val KEY_LAST_POLL = "last_poll_at"
    private const val KEY_LAST_EVENTN = "last_event_notif_day"
    private const val KEY_ALARM_DONE = "alarm_done_id"
    private const val KEY_BUZZ_DONE = "buzz_done_id"
    private const val KEY_LAST_FAMILY = "last_family_code"

    private lateinit var app: Application
    private lateinit var dao: MoneyDao
    private var configured = false
    private var inited = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _familyId = MutableStateFlow<String?>(null)
    val familyId: StateFlow<String?> = _familyId.asStateFlow()

    private val _status = MutableStateFlow("Not syncing")
    val status: StateFlow<String> = _status.asStateFlow()

    private val _sharingEnabled = MutableStateFlow(false)
    val sharingEnabled: StateFlow<Boolean> = _sharingEnabled.asStateFlow()

    private val _memberUids = MutableStateFlow<List<String>>(emptyList())
    val memberUids: StateFlow<List<String>> = _memberUids.asStateFlow()

    private val _memberNames = MutableStateFlow<Map<String, String>>(emptyMap())
    val memberNames: StateFlow<Map<String, String>> = _memberNames.asStateFlow()

    private val _memberLocations = MutableStateFlow<Map<String, MemberLocation>>(emptyMap())
    val memberLocations: StateFlow<Map<String, MemberLocation>> = _memberLocations.asStateFlow()

    private val _places = MutableStateFlow<List<Place>>(emptyList())
    val places: StateFlow<List<Place>> = _places.asStateFlow()

    private val _photos = MutableStateFlow<Map<String, String>>(emptyMap())
    val photos: StateFlow<Map<String, String>> = _photos.asStateFlow()
    private val _paydays = MutableStateFlow<Map<String, PaySettings>>(emptyMap())
    val paydays: StateFlow<Map<String, PaySettings>> = _paydays.asStateFlow()

    private val _activeSos = MutableStateFlow<SosAlert?>(null)
    val activeSos: StateFlow<SosAlert?> = _activeSos.asStateFlow()

    private val _bills = MutableStateFlow<List<Bill>>(emptyList())
    val bills: StateFlow<List<Bill>> = _bills.asStateFlow()

    private val _savings = MutableStateFlow(0L)
    /** Family savings pot (centavos) — independent from balance, edited explicitly. */
    val savings: StateFlow<Long> = _savings.asStateFlow()

    private val _savingsLoaded = MutableStateFlow(false)
    val savingsLoaded: StateFlow<Boolean> = _savingsLoaded.asStateFlow()

    private val _loanable = MutableStateFlow(0L)
    /** Available loan amount (centavos) — display only, never touches balance. */
    val loanable: StateFlow<Long> = _loanable.asStateFlow()

    private val _loanableLoaded = MutableStateFlow(false)
    val loanableLoaded: StateFlow<Boolean> = _loanableLoaded.asStateFlow()

    private val _loaned = MutableStateFlow(0L)
    /** Total borrowed and still owed (centavos) — grows on take, shrinks on repay. */
    val loaned: StateFlow<Long> = _loaned.asStateFlow()

    private val _loanedLoaded = MutableStateFlow(false)
    val loanedLoaded: StateFlow<Boolean> = _loanedLoaded.asStateFlow()

    private val _opening = MutableStateFlow(0L)
    /** Opening-balance offset (centavos, may be negative) — the correction dial for the computed balance. */
    val opening: StateFlow<Long> = _opening.asStateFlow()

    private val _openingLoaded = MutableStateFlow(false)
    val openingLoaded: StateFlow<Boolean> = _openingLoaded.asStateFlow()

    private val _checkins = MutableStateFlow<List<Checkin>>(emptyList())
    val checkins: StateFlow<List<Checkin>> = _checkins.asStateFlow()

    private val _events = MutableStateFlow<List<FamilyEvent>>(emptyList())
    val events: StateFlow<List<FamilyEvent>> = _events.asStateFlow()

    private val _polls = MutableStateFlow<List<Poll>>(emptyList())
    val polls: StateFlow<List<Poll>> = _polls.asStateFlow()

    private val _incomingAlarm = MutableStateFlow<AlarmCall?>(null)
    val incomingAlarm: StateFlow<AlarmCall?> = _incomingAlarm.asStateFlow()

    private var txListener: ListenerRegistration? = null
    private var budgetListener: ListenerRegistration? = null
    private var familyListener: ListenerRegistration? = null
    private var locationsListener: ListenerRegistration? = null
    private var placesListener: ListenerRegistration? = null
    private var photosListener: ListenerRegistration? = null
    private var paydaysListener: ListenerRegistration? = null
    private var arrivalsListener: ListenerRegistration? = null
    private var drivesListener: ListenerRegistration? = null
    private var sosListener: ListenerRegistration? = null
    private var batteryListener: ListenerRegistration? = null
    private var billsListener: ListenerRegistration? = null
    private var savingsListener: ListenerRegistration? = null
    private var loanableListener: ListenerRegistration? = null
    private var loanedListener: ListenerRegistration? = null
    private var openingListener: ListenerRegistration? = null
    private var checkinsListener: ListenerRegistration? = null
    private var eventsListener: ListenerRegistration? = null
    private var pollsListener: ListenerRegistration? = null
    private var alarmsListener: ListenerRegistration? = null
    /** Family code the live listeners belong to — repeat start() is a no-op. */
    private var startedFor: String? = null
    private var firstTxSnapshot = true
    private var firstBudgetSnapshot = true
    private var membershipRepaired = false

    @Synchronized
    fun init(application: Application) {
        if (inited) return
        inited = true
        app = application
        dao = MoneyDatabase.get(application).moneyDao()
        configured = FirebaseStatus.isConfigured(application)
        _familyId.value = prefs().getString(KEY_FAMILY, null)
        _sharingEnabled.value = prefs().getBoolean(KEY_SHARING, false)
        _status.value = if (configured) "Not syncing" else "Offline mode"
    }

    fun hasFamily(): Boolean = _familyId.value != null

    /**
     * Tracks the signed-in account. If [uid] differs from the last account on
     * this phone, the saved family is dropped (the new account must join
     * explicitly) and true is returned. Otherwise stores [uid], returns false.
     */
    fun onAuthChanged(uid: String): Boolean {
        val last = prefs().getString(KEY_AUTH_UID, null)
        prefs().edit().putString(KEY_AUTH_UID, uid).apply()
        if (last != null && last != uid) {
            leaveFamily()
            return true
        }
        return false
    }
    fun ownerName(): String = prefs().getString(KEY_OWNER, "") ?: ""
    fun setOwner(name: String) {
        prefs().edit().putString(KEY_OWNER, name).apply()
    }

    /**
     * Renames this member for the whole family: local default + the shared
     * memberNames map + my live location doc so pins agree immediately.
     */
    suspend fun renameMember(name: String): Boolean {
        val clean = name.trim().take(30)
        if (clean.isEmpty()) return false
        setOwner(clean)
        if (!ready()) return true
        val uid = currentUid() ?: return true
        return runCatching {
            familyDoc().update("memberNames.$uid", clean).await()
            locationsCol().document(uid)
                .set(mapOf("name" to clean), SetOptions.merge()).await()
        }.isSuccess
    }

    private fun prefs() = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun setStatus(s: String) {
        _status.value = s
    }

    private fun currentUid(): String? = runCatching {
        if (!configured) null else Firebase.auth.currentUser?.uid
    }.getOrNull()

    /** This device's uid (null offline) — the bell uses it to hide own events. */
    fun myUid(): String? = currentUid()

    private fun familyDoc() = Firebase.firestore.collection("families")
        .document(_familyId.value!!)

    private fun txCol() = familyDoc().collection("transactions")

    private fun budgetCol() = familyDoc().collection("budgets")

    private fun locationsCol() = familyDoc().collection("locations")

    private fun placesCol() = familyDoc().collection("places")

    private fun photosCol() = familyDoc().collection("memberPhotos")
    private fun paydaysCol() = familyDoc().collection("paydays")

    private fun arrivalsCol() = familyDoc().collection("arrivals")
    private fun crashReportsCol() = familyDoc().collection("crashReports")

    private fun sosCol() = familyDoc().collection("sos")

    private fun batteryCol() = familyDoc().collection("batteryAlerts")

    private fun billsCol() = familyDoc().collection("bills")

    private fun metaCol() = familyDoc().collection("meta")

    private fun checkinsCol() = familyDoc().collection("checkins")

    private fun eventsCol() = familyDoc().collection("events")

    private fun pollsCol() = familyDoc().collection("polls")

    private fun alarmsCol() = familyDoc().collection("alarms")

    private fun ready(): Boolean {
        if (!configured) return false
        if (_familyId.value == null) return false
        if (currentUid() == null) return false
        return true
    }

    // ---------- family management ----------

    suspend fun createFamily(): String {
        val uid = currentUid() ?: throw IllegalStateException("Not signed in")
        repeat(5) {
            val code = generateCode()
            val ref = Firebase.firestore.collection("families").document(code)
            // Transactional claim: two phones racing the same code can't both win.
            val claimed = runCatching {
                Firebase.firestore.runTransaction { tr ->
                    if (tr.get(ref).exists()) false
                    else {
                        tr.set(
                            ref,
                            mapOf(
                                "code" to code,
                                "members" to listOf(uid),
                                "memberNames" to mapOf(uid to ownerName()),
                                "createdAt" to System.currentTimeMillis(),
                                "createdBy" to uid
                            )
                        )
                        true
                    }
                }.await()
            }.getOrDefault(false)
            if (claimed) {
                if (isFamilySwitch(code)) wipeSyncedLocal()
                saveFamily(code)
                start()
                return code
            }
        }
        throw IllegalStateException("Could not create family, try again")
    }

    suspend fun joinFamily(rawCode: String): String {
        val uid = currentUid() ?: throw IllegalStateException("Not signed in")
        val code = rawCode.trim().uppercase().replace(" ", "").replace("-", "")
        if (code.isEmpty()) throw IllegalStateException("Enter a family code")
        val normalized = if (code.length == 8) code.substring(0, 4) + "-" + code.substring(4) else rawCode.trim().uppercase()
        val ref = Firebase.firestore.collection("families").document(normalized)
        val doc = ref.get().await()
        if (!doc.exists()) throw IllegalStateException("Code not found — check with your family")
        ref.update(
            mapOf(
                "members" to FieldValue.arrayUnion(uid),
                "memberNames.$uid" to ownerName()
            )
        ).await()
        if (isFamilySwitch(normalized)) wipeSyncedLocal()
        saveFamily(normalized)
        start()
        return normalized
    }

    private fun saveFamily(code: String) {
        prefs().edit().putString(KEY_FAMILY, code).putString(KEY_LAST_FAMILY, code).apply()
        _familyId.value = code
    }

    /**
     * Wipes locally synced rows (they belong to the previous family and
     * would otherwise upload into the new one). Offline-created rows with
     * no remoteId are yours — they stay and merge into the new wallet.
     */
    private suspend fun wipeSyncedLocal() {
        val knownBudgets = getKnownBudgets()
        runCatching {
            dao.getAllOnce().filter { it.remoteId.isNotBlank() }
                .forEach { dao.deleteTransaction(it.id) }
            knownBudgets.forEach {
                dao.deleteBudget(it)
                dao.deleteCatBudgetsForMonth(it)
            }
        }
        prefs().edit().remove(KEY_KNOWN_TX).remove(KEY_KNOWN_BUDGET).remove(KEY_PENDING).apply()
    }

    /** True when [code] differs from the last family on this phone. */
    private fun isFamilySwitch(code: String): Boolean {
        val last = prefs().getString(KEY_LAST_FAMILY, null)
        return last != null && last != code
    }

    fun leaveFamily() {
        // Revoke our own membership server-side (fire-and-forget): under
        // membership-enforced rules a stale uid would keep read access.
        runCatching {
            val uid = currentUid()
            val fid = _familyId.value
            if (uid != null && fid != null) {
                val ref = Firebase.firestore.collection("families").document(fid)
                scope.launch {
                    runCatching {
                        ref.update(
                            mapOf(
                                "members" to FieldValue.arrayRemove(uid),
                                "memberNames.$uid" to FieldValue.delete()
                            )
                        ).await()
                    }
                }
            }
        }
        setSharing(app, false)
        stop()
        prefs().edit()
            .remove(KEY_FAMILY)
            .remove(KEY_KNOWN_TX)
            .remove(KEY_KNOWN_BUDGET)
            .remove(KEY_PENDING)
            .apply()
        _familyId.value = null
        _memberUids.value = emptyList()
        _memberNames.value = emptyMap()
        _memberLocations.value = emptyMap()
        setStatus("Not syncing")
    }

    // ---------- member location sharing ----------

    /** Eater of Dreams mode: dedicated waker tablet, maximum violence. Local only. */
    fun isEaterOn(): Boolean = prefs().getBoolean(KEY_EATER, false)

    fun setEaterOn(on: Boolean) {
        prefs().edit().putBoolean(KEY_EATER, on).apply()
    }

    fun setSharing(context: Context, on: Boolean) {
        if (on && !ready()) {
            prefs().edit().putBoolean(KEY_SHARING, false).apply()
            _sharingEnabled.value = false
            return
        }
        prefs().edit().putBoolean(KEY_SHARING, on).apply()
        _sharingEnabled.value = on
        _moving.value = false
        val appContext = context.applicationContext
        if (on) {
            LocationShareService.start(appContext)
            ensureActivityUpdates(appContext)
        } else {
            LocationShareService.stop(appContext)
            // Saver off with sharing: no stale 🌱 on a dark pin.
            scope.launch { publishSaver(false) }
            runCatching {
                ActivityRecognition.getClient(appContext)
                    .removeActivityUpdates(activityPendingIntent(appContext))
            }
            runCatching {
                ActivityRecognition.getClient(appContext)
                    .removeActivityTransitionUpdates(transitionPendingIntent(appContext))
            }
        }
    }

    /**
     * Restarts the tracker after process death / reboot when the user left
     * sharing on. Called from UI entry points only — never from the service
     * itself (that would loop service start -> sync start -> service start).
     */
    fun resumeSharingIfEnabled(context: Context) {
        if (!_sharingEnabled.value) return
        if (_familyId.value == null) return
        val fine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) return
        LocationShareService.start(context.applicationContext)
        ensureActivityUpdates(context.applicationContext)
    }

    /**
     * (Re)arms activity detection. Must run on every service (re)start — not
     * just toggle-on — because reboot / update / process death clears the
     * request while sharing still says ON.
     */
    fun ensureActivityUpdates(context: Context) {
        val appContext = context.applicationContext
        runCatching {
            ActivityRecognition.getClient(appContext)
                .requestActivityUpdates(30_000L, activityPendingIntent(appContext))
        }
        // Event-driven transitions (ENTER/EXIT vehicle/foot/bike/still): fire
        // in seconds instead of waiting for the next 30 s poll — the
        // Life360-style fast path for drive/walk start detection.
        runCatching {
            val transitions = listOf(
                DetectedActivity.IN_VEHICLE,
                DetectedActivity.ON_BICYCLE,
                DetectedActivity.ON_FOOT,
                DetectedActivity.RUNNING,
                DetectedActivity.STILL
            ).flatMap { type ->
                listOf(
                    ActivityTransition.Builder()
                        .setActivityType(type)
                        .setActivityTransition(ActivityTransition.ACTIVITY_TRANSITION_ENTER)
                        .build(),
                    ActivityTransition.Builder()
                        .setActivityType(type)
                        .setActivityTransition(ActivityTransition.ACTIVITY_TRANSITION_EXIT)
                        .build()
                )
            }
            ActivityRecognition.getClient(appContext)
                .requestActivityTransitionUpdates(
                    ActivityTransitionRequest(transitions),
                    transitionPendingIntent(appContext)
                )
        }
    }

    /** Heartbeat of the last activity result; the GPS fallback covers silence. */
    @Volatile private var lastArAt = 0L

    /** Last label AR itself reported (never overwritten by GPS overrides). */
    @Volatile private var lastArLabel = ""

    fun noteActivityResult() {
        lastArAt = SystemClock.elapsedRealtime()
    }

    fun noteArLabel(label: String) {
        lastArLabel = label
        lastArAt = SystemClock.elapsedRealtime()
    }

    fun isActivitySilent(): Boolean =
        SystemClock.elapsedRealtime() - lastArAt > 120_000L

    /**
     * True when AR recently claimed running. GPS speed can't tell a fast
     * runner from a slow car — only AR can — so a fresh run claim vetoes
     * the speed-is-truth driving override. (Bicycles count as driving:
     * PH trikes and e-bikes move like traffic, not pedestrians.)
     */
    fun arClaimsHumanPower(): Boolean =
        !isActivitySilent() && lastArLabel == "running"

    /**
     * True when AR recently + confidently said still (poll stills pass a
     * 50 gate before they're noted). Vetoes the 1–5 km/h walking override:
     * couch GPS drift must not relabel a stationary phone as walking.
     */
    fun arClaimsStill(): Boolean =
        !isActivitySilent() && lastArLabel == "still"

    private val _moving = MutableStateFlow(false)
    val moving: StateFlow<Boolean> = _moving.asStateFlow()

    /** Consecutive same-state votes; debounced flips need 2. */
    @Volatile private var movingVotes = 0

    /** Minimum LIVE time before a downgrade to ECO is honored (v2.75). */
    private const val LIVE_MIN_MS = 60_000L

    @Volatile private var lastLiveAt = 0L

    /**
     * Called when motion state changes; switches the tracking profile.
     * Debounced by default: a flip needs 2 consecutive same-state votes,
     * so one borderline AR update can't flap the GPS profile (each flip
     * re-registers the Fused client and stalls fixes for seconds).
     * Pass immediate = true for high-signal evidence (GPS speed, trip
     * state, transition events) that must flip the profile NOW.
     *
     * Hysteresis (v2.75): UPGRADES to LIVE are always instant (drive
     * detection must be fast), but DOWNGRADES to ECO wait 60 s of LIVE
     * first. AR transitions flap STILL↔FOOT when the phone is handled at
     * home — without this, every flap restarts GPS (blinking 📍 icon,
     * stalled pins, drained battery).
     */
    fun setMoving(context: Context, moving: Boolean, immediate: Boolean = false) {
        if (_moving.value == moving) {
            movingVotes = 0
            return
        }
        if (!moving && SystemClock.elapsedRealtime() - lastLiveAt < LIVE_MIN_MS) return
        if (!immediate && ++movingVotes < 2) return
        movingVotes = 0
        _moving.value = moving
        if (moving) lastLiveAt = SystemClock.elapsedRealtime()
        if (_sharingEnabled.value) {
            LocationShareService.applyProfile(context.applicationContext, moving)
        }
    }

    private fun activityPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context.applicationContext, ActivityReceiver::class.java)
        return PendingIntent.getBroadcast(
            context.applicationContext,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
    }

    /** Separate request code: poll + transition requests coexist. */
    private fun transitionPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context.applicationContext, ActivityReceiver::class.java)
        return PendingIntent.getBroadcast(
            context.applicationContext,
            1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
    }

    /** Battery % of this phone. No permission needed. -1 when unknown. */
    fun deviceBattery(context: Context): Int = runCatching {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as android.os.BatteryManager
        bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
    }.getOrNull()?.takeIf { it in 0..100 } ?: -1

    private var lastActivityName = ""

    suspend fun publishLocation(
        lat: Double,
        lng: Double,
        battery: Int = -1,
        speedMps: Float = -1f,
        activityOverride: String? = null,
        accuracyM: Float = -1f
    ) {
        if (!ready()) return
        val uid = currentUid() ?: return
        runCatching {
            val data = mutableMapOf<String, Any>(
                "name" to ownerName(),
                "lat" to lat,
                "lng" to lng,
                "battery" to battery,
                "speed" to speedMps,
                "updatedAt" to System.currentTimeMillis()
            )
            if (activityOverride != null) {
                data["activity"] = activityOverride
                lastActivityName = activityOverride
            }
            locationsCol().document(uid).set(data, SetOptions.merge()).await()
        }
        writeHistoryPoint(uid, lat, lng, battery, accuracyM)
    }

    /** Breadcrumb history: stored only when moved 75m+ since the last point. */
    private suspend fun writeHistoryPoint(
        uid: String,
        lat: Double,
        lng: Double,
        battery: Int,
        accuracyM: Float = -1f
    ) {
        runCatching {
            if (accuracyM > 100f) return
            val p = prefs()
            val plat = p.getFloat(KEY_LASTH_LAT, Float.NaN)
            val plng = p.getFloat(KEY_LASTH_LNG, Float.NaN)
            var moved = plat.isNaN() || plng.isNaN()
            if (!moved) {
                val r = FloatArray(1)
                Location.distanceBetween(plat.toDouble(), plng.toDouble(), lat, lng, r)
                moved = r[0] > 75f
            }
            if (!moved) return
            locationsCol().document(uid).collection("history").add(
                mapOf(
                    "lat" to lat,
                    "lng" to lng,
                    "activity" to lastActivityName,
                    "battery" to battery,
                    "acc" to accuracyM,
                    "at" to System.currentTimeMillis()
                )
            ).await()
            p.edit().putFloat(KEY_LASTH_LAT, lat.toFloat()).putFloat(KEY_LASTH_LNG, lng.toFloat()).apply()
        }
    }

    suspend fun publishActivity(activity: String, battery: Int = -1) {
        if (!ready()) return
        val uid = currentUid() ?: return
        lastActivityName = activity
        runCatching {
            locationsCol().document(uid).set(
                mapOf(
                    "activity" to activity,
                    "battery" to battery,
                    "activityAt" to System.currentTimeMillis()
                ),
                SetOptions.merge()
            ).await()
        }
    }

    /** Saver flag (v2.95): asleep phone tags its pin 🌱; wake clears it. */
    suspend fun publishSaver(saver: Boolean) {
        if (!ready()) return
        val uid = currentUid() ?: return
        runCatching {
            locationsCol().document(uid).set(
                mapOf(
                    "saver" to saver,
                    "saverAt" to System.currentTimeMillis()
                ),
                SetOptions.merge()
            ).await()
        }
    }

    /**
     * Saver sleep (v2.95): stop activity sensing; the significant-motion
     * trigger owns the wake-up. Wake path re-arms via ensureActivityUpdates.
     */
    fun pauseActivityUpdates(context: Context) {
        val appContext = context.applicationContext
        runCatching {
            ActivityRecognition.getClient(appContext)
                .removeActivityUpdates(activityPendingIntent(appContext))
        }
        runCatching {
            ActivityRecognition.getClient(appContext)
                .removeActivityTransitionUpdates(transitionPendingIntent(appContext))
        }
    }

    // ---------- saved places ----------

    suspend fun addPlace(name: String, lat: Double, lng: Double, radius: Int): Boolean {
        if (!ready()) return false
        return runCatching {
            placesCol().add(
                mapOf(
                    "name" to name,
                    "lat" to lat,
                    "lng" to lng,
                    "radius" to radius,
                    "by" to ownerName(),
                    "at" to System.currentTimeMillis()
                )
            ).await()
        }.isSuccess
    }

    suspend fun deletePlace(id: String): Boolean {
        if (!ready()) return false
        return runCatching { placesCol().document(id).delete().await() }.isSuccess
    }

    // ---------- arrival alerts ----------

    suspend fun publishArrival(placeId: String, place: String, kind: String = "arrived") {
        if (!ready()) return
        val uid = currentUid() ?: return
        runCatching {
            arrivalsCol().add(
                mapOf(
                    "uid" to uid,
                    "name" to ownerName(),
                    "placeId" to placeId,
                    "place" to place,
                    "kind" to kind,
                    "at" to System.currentTimeMillis()
                )
            ).await()
        }
    }

    private fun showArrivalNotification(name: String, place: String, kind: String = "arrived") {
        runCatching {
            val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel(
                    "arrivals",
                    "Family arrivals",
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
            val intent = Intent(app, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pending = PendingIntent.getActivity(
                app, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(app, "arrivals")
                .setContentTitle(if (kind == "left") "\uD83D\uDC4B $name left $place" else "\uD83D\uDCCD $name arrived at $place")
                .setContentText("Tap to open the family map.")
                .setSmallIcon(com.example.moneytracker.R.drawable.ic_notif_pin)
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()
            manager.notify(System.currentTimeMillis().toInt(), notification)
        }
    }

    // ---------- SOS + battery alerts ----------

    suspend fun sendSos(
        lat: Double,
        lng: Double,
        battery: Int,
        kind: String = "",
        maxG: Float = 0f
    ): Boolean {
        if (!ready()) return false
        val uid = currentUid() ?: return false
        return runCatching {
            sosCol().add(
                mapOf(
                    "uid" to uid,
                    "name" to ownerName(),
                    "lat" to lat,
                    "lng" to lng,
                    "battery" to battery,
                    "at" to System.currentTimeMillis(),
                    "kind" to kind,
                    "maxG" to maxG
                )
            ).await()
        }.isSuccess
    }

    suspend fun resolveSos(id: String): Boolean {
        if (!ready()) return false
        return runCatching { sosCol().document(id).delete().await() }.isSuccess
    }

    suspend fun publishBatteryAlert(battery: Int) {
        if (!ready()) return
        val uid = currentUid() ?: return
        runCatching {
            batteryCol().add(
                mapOf(
                    "uid" to uid,
                    "name" to ownerName(),
                    "battery" to battery,
                    "at" to System.currentTimeMillis()
                )
            ).await()
        }
    }

    /** Buzz receiver (v2.90): latest fresh buzz → vibrate + heads-up, never a siren. */
    private fun handleBuzzDocs(docs: List<DocumentSnapshot>, meUid: String?, now: Long) {
        val buzz = docs.mapNotNull { d ->
            val data = d.data ?: return@mapNotNull null
            val at = (data["at"] as? Number)?.toLong() ?: 0L
            if (now - at > 2 * 60_000L) return@mapNotNull null
            Triple(d.id, (data["fromName"] as? String).orEmpty(), (data["fromUid"] as? String).orEmpty()) to at
        }.maxByOrNull { it.second }?.first ?: return
        val (id, fromName, fromUid) = buzz
        if (fromUid == meUid || fromUid.isEmpty()) return
        if (prefs().getString(KEY_BUZZ_DONE, null) == id) return
        prefs().edit().putString(KEY_BUZZ_DONE, id).apply()
        showBuzzNotification(fromName.ifBlank { "Family" })
        runCatching { alarmsCol().document(id).delete() }
    }

    private fun showBuzzNotification(name: String) {
        runCatching {
            val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel(
                    "buzz",
                    "Family buzz",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 200, 120, 200)
                }
            )
            val intent = Intent(app, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pending = PendingIntent.getActivity(
                app, 3, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(app, "buzz")
                .setContentTitle("📳 Buzz from $name")
                .setContentText("Tap to open the family map.")
                .setSmallIcon(com.example.moneytracker.R.drawable.ic_notif_pin)
                .setContentIntent(pending)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
            manager.notify(System.currentTimeMillis().toInt(), notification)
        }
    }

    private fun showSosNotification(name: String, kind: String = "", maxG: Float = 0f) {
        // Crash copy (v2.95): family sees impact severity at a glance.
        val sosTitle = if (kind == "crash") "\uD83D\uDEA8 Possible crash — $name" else "\uD83C\uDD98 SOS from $name"
        val sosText = if (kind == "crash" && maxG > 0) {
            "Impact ${"%.1f".format(maxG)}G · tap to open the map."
        } else {
            "Tap to open the family map."
        }
        runCatching {
            val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel(
                    "sos",
                    "Family SOS",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 500, 250, 500)
                }
            )
            val intent = Intent(app, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pending = PendingIntent.getActivity(
                app, 1, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(app, "sos")
                .setContentTitle(sosTitle)
                .setContentText(sosText)
                .setSmallIcon(com.example.moneytracker.R.drawable.ic_notif_pin)
                .setContentIntent(pending)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
            manager.notify(System.currentTimeMillis().toInt(), notification)
        }
    }

    private fun showBatteryNotification(name: String, battery: Int) {
        runCatching {
            val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel(
                    "battery",
                    "Battery alerts",
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
            val intent = Intent(app, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pending = PendingIntent.getActivity(
                app, 2, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(app, "battery")
                .setContentTitle("\uD83D\uDD0B $name's phone is at $battery%")
                .setContentText("Tap to open the family map.")
                .setSmallIcon(com.example.moneytracker.R.drawable.ic_notif_pin)
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()
            manager.notify(System.currentTimeMillis().toInt(), notification)
        }
    }

    // ---------- bills ----------

    suspend fun addBill(name: String, amountCentavos: Long, dueDay: Int, prepaid: Boolean = false): Boolean {
        if (!ready()) return false
        return runCatching {
            billsCol().add(
                mapOf(
                    "name" to name,
                    "amountCentavos" to amountCentavos,
                    "dueDay" to dueDay.coerceIn(1, 31),
                    "lastPaidMonth" to "",
                    "autoPay" to false,
                    "prepaid" to prepaid,
                    "by" to ownerName(),
                    "at" to System.currentTimeMillis()
                )
            ).await()
        }.isSuccess
    }

    suspend fun deleteBill(id: String): Boolean {
        if (!ready()) return false
        return runCatching { billsCol().document(id).delete().await() }.isSuccess
    }

    suspend fun setBillAutoPay(id: String, auto: Boolean): Boolean {
        if (!ready()) return false
        return runCatching {
            billsCol().document(id).update("autoPay", auto).await()
        }.isSuccess
    }

    /** Sets the available loan amount. Display only — never touches balance. */
    suspend fun setLoanable(amountCentavos: Long): Boolean {
        val amt = amountCentavos.coerceAtLeast(0L)
        _loanable.value = amt
        if (!ready()) {
            queueMeta("loanable", amt)
            return false
        }
        return runCatching {
            metaCol().document("loanable").set(
                mapOf(
                    "amount" to amt,
                    "updatedAt" to System.currentTimeMillis(),
                    "by" to ownerName()
                ),
                SetOptions.merge()
            ).await()
        }.isSuccess
    }

    /**
     * Sets the opening-balance offset. NOT clamped — it may be negative (a
     * correction dial, not a pot). Displayed balance = opening + ledger net,
     * so the family can fix the figure directly without touching the ledger.
     */
    suspend fun setOpening(amountCentavos: Long): Boolean {
        _opening.value = amountCentavos
        if (!ready()) {
            queueMeta("opening", amountCentavos)
            return false
        }
        return runCatching {
            metaCol().document("opening").set(
                mapOf(
                    "amount" to amountCentavos,
                    "updatedAt" to System.currentTimeMillis(),
                    "by" to ownerName()
                ),
                SetOptions.merge()
            ).await()
        }.isSuccess
    }

    /** Queues a meta-pot write for replay on reconnect (replaces older queued value). */
    private fun queueMeta(pot: String, amount: Long) {
        getPending().filter { it.startsWith("m:$pot=") }.forEach { removePending(it) }
        addPending("m:$pot=$amount@${System.currentTimeMillis()}")
    }

    /**
     * Nuclear money reset: wipes transactions + budgets locally AND in the
     * cloud, zeroes savings/loanable/opening everywhere. Bills, payday, and
     * family setup are untouched. Offline-safe: cloud deletes replay on
     * reconnect via the pending queue.
     */
    suspend fun resetMoneyData(): Boolean {
        runCatching { dao.deleteAllTransactions() }
        runCatching { dao.deleteAllBudgets() }
        runCatching { dao.deleteAllCatBudgets() }
        _savings.value = 0L
        _loanable.value = 0L
        _loaned.value = 0L
        _opening.value = 0L
        if (!ready()) {
            getKnownTx().forEach { addPending("tx:$it") }
            getKnownBudgets().forEach { addPending("b:$it") }
            queueMeta("savings", 0L)
            queueMeta("loanable", 0L)
            queueMeta("loaned", 0L)
            queueMeta("opening", 0L)
            prefs().edit().remove(KEY_KNOWN_TX).remove(KEY_KNOWN_BUDGET).apply()
            return true
        }
        return runCatching {
            for (chunk in txCol().get().await().documents.chunked(400)) {
                val batch = Firebase.firestore.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            for (chunk in budgetCol().get().await().documents.chunked(400)) {
                val batch = Firebase.firestore.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            prefs().edit().remove(KEY_KNOWN_TX).remove(KEY_KNOWN_BUDGET).apply()
            setSavings(0L)
            setLoanable(0L)
            setLoaned(0L)
            setOpening(0L)
            true
        }.getOrDefault(false)
    }

    /** Syncs my payday so family can see it (optimistic local echo included). */
    suspend fun setPayday(st: PaySettings): Boolean {
        val uid = currentUid() ?: return false
        _paydays.value = _paydays.value + (uid to st)
        runCatching { cachePaydaySnapshot(prefs(), _paydays.value, _memberNames.value) }
        if (!ready()) return false
        return runCatching {
            paydaysCol().document(uid).set(
                mapOf(
                    "schedule" to st.schedule.name,
                    "day" to st.day,
                    "anchor" to st.anchorEpochDay,
                    "updatedAt" to System.currentTimeMillis()
                )
            ).await()
            true
        }.getOrDefault(false)
    }

    /** Removes my synced payday (local clear also calls this). */
    suspend fun clearPayday(): Boolean {
        val uid = currentUid() ?: return false
        _paydays.value = _paydays.value - uid
        runCatching { cachePaydaySnapshot(prefs(), _paydays.value, _memberNames.value) }
        if (!ready()) return false
        return runCatching { paydaysCol().document(uid).delete().await(); true }.getOrDefault(false)
    }

    /** Sets the savings pot. Never touches balance — the two are independent. */
    suspend fun setSavings(amountCentavos: Long): Boolean {
        val amt = amountCentavos.coerceAtLeast(0L)
        _savings.value = amt
        if (!ready()) {
            queueMeta("savings", amt)
            return false
        }
        return runCatching {
            metaCol().document("savings").set(
                mapOf(
                    "amount" to amt,
                    "updatedAt" to System.currentTimeMillis(),
                    "by" to ownerName()
                ),
                SetOptions.merge()
            ).await()
        }.isSuccess
    }

    /**
     * Atomic pot move via a Firestore transaction: the server value is read
     * and written in one step, so two phones adjusting at once both land
     * (no more read-modify-write race). Clamped at zero. Offline: applies
     * locally and queues for replay.
     */
    private suspend fun adjustPot(
        pot: String,
        delta: Long,
        local: () -> Long,
        setLocal: (Long) -> Unit
    ): Boolean {
        if (delta == 0L) return true
        if (!ready()) {
            val v = (local() + delta).coerceAtLeast(0L)
            setLocal(v)
            queueMeta(pot, v)
            return false
        }
        val ref = metaCol().document(pot)
        val now = System.currentTimeMillis()
        val result = runCatching {
            Firebase.firestore.runTransaction { tr ->
                val cur = tr.get(ref).getLong("amount") ?: local()
                val new = (cur + delta).coerceAtLeast(0L)
                tr.set(
                    ref,
                    mapOf("amount" to new, "updatedAt" to now, "by" to ownerName()),
                    SetOptions.merge()
                )
                new
            }.await()
        }.getOrNull()
        return if (result != null) {
            setLocal(result)
            true
        } else {
            val v = (local() + delta).coerceAtLeast(0L)
            setLocal(v)
            queueMeta(pot, v)
            false
        }
    }

    /** Moves the savings pot by delta (transfers). Clamped at zero. */
    suspend fun adjustSavings(deltaCentavos: Long): Boolean =
        adjustPot("savings", deltaCentavos, { _savings.value }, { _savings.value = it })

    /** Moves the loanable figure by delta (take-loan transfers). Clamped at zero. */
    suspend fun adjustLoanable(deltaCentavos: Long): Boolean =
        adjustPot("loanable", deltaCentavos, { _loanable.value }, { _loanable.value = it })

    /** Sets the owed-loan total. Never touches balance directly — repay/take transactions do. */
    suspend fun setLoaned(amountCentavos: Long): Boolean {
        val amt = amountCentavos.coerceAtLeast(0L)
        _loaned.value = amt
        if (!ready()) {
            queueMeta("loaned", amt)
            return false
        }
        return runCatching {
            metaCol().document("loaned").set(
                mapOf(
                    "amount" to amt,
                    "updatedAt" to System.currentTimeMillis(),
                    "by" to ownerName()
                ),
                SetOptions.merge()
            ).await()
        }.isSuccess
    }

    /** Moves the owed total by delta (take/repay). Clamped at zero. */
    suspend fun adjustLoaned(deltaCentavos: Long): Boolean =
        adjustPot("loaned", deltaCentavos, { _loaned.value }, { _loaned.value = it })

    suspend fun markBillPaid(id: String): Boolean {
        if (!ready()) return false
        return runCatching {
            billsCol().document(id)
                .update("lastPaidMonth", YearMonth.now().toString()).await()
        }.isSuccess
    }

    /** Marks a bill paid through a specific month (catch-up safe). */
    suspend fun markBillPaidThrough(id: String, month: String): Boolean {
        if (!ready()) return false
        return runCatching {
            billsCol().document(id)
                .update("lastPaidMonth", month).await()
        }.isSuccess
    }

    private fun checkBillDues(bills: List<Bill>) {
        val today = LocalDate.now()
        val monthKey = YearMonth.from(today).toString()
        val p = prefs()
        bills.forEach { bill ->
            if (bill.prepaid) return@forEach // Load has no due date, never nags.
            if (bill.lastPaidMonth == monthKey) return@forEach
            val dom = today.withDayOfMonth(minOf(bill.dueDay, today.lengthOfMonth()))
            val daysUntil = ChronoUnit.DAYS.between(today, dom).toInt()
            if (daysUntil > 3) return@forEach
            if (p.getLong("billn_" + bill.id, -1L) == today.toEpochDay()) return@forEach
            p.edit().putLong("billn_" + bill.id, today.toEpochDay()).apply()
            val whenText = when {
                daysUntil < 0 -> "overdue by ${-daysUntil}d"
                daysUntil == 0 -> "due today"
                else -> "due in ${daysUntil}d"
            }
            showBillNotification(bill.name.ifBlank { "Bill" }, whenText)
        }
    }

    private fun showBillNotification(name: String, whenText: String) {
        runCatching {
            val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel("bills", "Bill reminders", NotificationManager.IMPORTANCE_DEFAULT)
            )
            val intent = Intent(app, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pending = PendingIntent.getActivity(
                app, 3, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(app, "bills")
                .setContentTitle("\uD83E\uDDFE $name $whenText")
                .setContentText("Tap to open Money and pay it.")
                .setSmallIcon(com.example.moneytracker.R.drawable.ic_notif_pin)
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()
            manager.notify(System.currentTimeMillis().toInt(), notification)
        }
    }

    // ---------- check-ins ----------

    suspend fun sendCheckin(text: String): Boolean {
        if (!ready()) return false
        val uid = currentUid() ?: return false
        return runCatching {
            checkinsCol().add(
                mapOf(
                    "uid" to uid,
                    "name" to ownerName(),
                    "text" to text,
                    "at" to System.currentTimeMillis()
                )
            ).await()
        }.isSuccess
    }

    private fun showCheckinNotification(name: String, text: String) {
        runCatching {
            val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel("checkins", "Family check-ins", NotificationManager.IMPORTANCE_DEFAULT)
            )
            val intent = Intent(app, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pending = PendingIntent.getActivity(
                app, 4, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(app, "checkins")
                .setContentTitle("\uD83D\uDCAC $name")
                .setContentText(text)
                .setSmallIcon(com.example.moneytracker.R.drawable.ic_notif_pin)
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()
            manager.notify(System.currentTimeMillis().toInt(), notification)
        }
    }

    // ---------- family calendar ----------

    suspend fun addEvent(title: String, epochDay: Long, note: String): Boolean {
        if (!ready()) return false
        return runCatching {
            eventsCol().add(
                mapOf(
                    "title" to title,
                    "epochDay" to epochDay,
                    "note" to note,
                    "by" to ownerName(),
                    "at" to System.currentTimeMillis()
                )
            ).await()
        }.isSuccess
    }

    suspend fun deleteEvent(id: String): Boolean {
        if (!ready()) return false
        return runCatching { eventsCol().document(id).delete().await() }.isSuccess
    }

    private fun checkEventSoon(events: List<FamilyEvent>) {
        val today = LocalDate.now().toEpochDay()
        val p = prefs()
        // Prune notification keys for past days (they'd pile up forever).
        runCatching {
            val stale = p.all.keys.filter { k ->
                k.startsWith("eventn_") &&
                    (k.substringAfterLast("_").toLongOrNull()?.let { it < today } == true)
            }
            if (stale.isNotEmpty()) {
                p.edit().apply { stale.forEach { remove(it) } }.apply()
            }
        }
        events.filter { it.epochDay in today..today + 2 }.take(3).forEach { e ->
            val key = "eventn_${e.id}_${e.epochDay}"
            if (p.getBoolean(key, false)) return@forEach
            p.edit().putBoolean(key, true).apply()
            val whenText = when ((e.epochDay - today).toInt()) {
                0 -> "today"
                1 -> "tomorrow"
                else -> "in 2 days"
            }
            showEventNotification(e.title, whenText)
        }
    }

    private fun showEventNotification(title: String, whenText: String) {
        runCatching {
            val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel("events", "Family events", NotificationManager.IMPORTANCE_DEFAULT)
            )
            val intent = Intent(app, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pending = PendingIntent.getActivity(
                app, 5, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(app, "events")
                .setContentTitle("\uD83D\uDCC5 $title")
                .setContentText("Family event $whenText.")
                .setSmallIcon(com.example.moneytracker.R.drawable.ic_notif_pin)
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()
            manager.notify(System.currentTimeMillis().toInt(), notification)
        }
    }

    // ---------- food polls ----------

    suspend fun createPoll(question: String, options: List<String>): Boolean {
        if (!ready()) return false
        return runCatching {
            pollsCol().add(
                mapOf(
                    "question" to question,
                    "options" to options,
                    "votes" to emptyMap<String, Int>(),
                    "by" to ownerName(),
                    "byUid" to (currentUid() ?: ""),
                    "open" to true,
                    "at" to System.currentTimeMillis()
                )
            ).await()
        }.isSuccess
    }

    suspend fun votePoll(id: String, optionIdx: Int): Boolean {
        if (!ready()) return false
        val uid = currentUid() ?: return false
        return runCatching {
            pollsCol().document(id).update("votes.$uid", optionIdx).await()
        }.isSuccess
    }

    suspend fun closePoll(id: String): Boolean {
        if (!ready()) return false
        return runCatching {
            pollsCol().document(id).update("open", false).await()
        }.isSuccess
    }

    private fun showPollNotification(by: String, question: String) {
        runCatching {
            val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel("polls", "Family polls", NotificationManager.IMPORTANCE_DEFAULT)
            )
            val intent = Intent(app, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pending = PendingIntent.getActivity(
                app, 6, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(app, "polls")
                .setContentTitle("\uD83D\uDCCA New family poll")
                .setContentText("$question — tap to vote.")
                .setSmallIcon(com.example.moneytracker.R.drawable.ic_notif_pin)
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()
            manager.notify(System.currentTimeMillis().toInt(), notification)
        }
    }

    // ---------- wake-up alarms ----------

    suspend fun sendAlarm(toUid: String, sound: String, forceEater: Boolean = false): Boolean {
        if (!ready()) return false
        val uid = currentUid() ?: return false
        return runCatching {
            alarmsCol().add(
                mapOf(
                    "toUid" to toUid,
                    "fromUid" to uid,
                    "fromName" to ownerName(),
                    "sound" to sound,
                    "force" to forceEater,
                    "at" to System.currentTimeMillis()
                )
            ).await()
        }.isSuccess
    }

    /** Buzz (v2.90): gentle vibrate nudge — same alarms pipe, sound="buzz". */
    suspend fun sendBuzz(toUid: String): Boolean {
        if (!ready()) return false
        val uid = currentUid() ?: return false
        if (toUid == uid) return false
        return runCatching {
            alarmsCol().add(
                mapOf(
                    "toUid" to toUid,
                    "fromUid" to uid,
                    "fromName" to ownerName(),
                    "sound" to "buzz",
                    "force" to false,
                    "at" to System.currentTimeMillis()
                )
            ).await()
        }.isSuccess
    }

    suspend fun acknowledgeAlarm(id: String) {
        if (!ready()) return
        runCatching { alarmsCol().document(id).delete().await() }
        markAlarmDone(id)
    }

    /** Sender-side kill switch: delete my live alarm docs to [toUid]. */
    suspend fun cancelAlarmsTo(toUid: String): Boolean {
        if (!ready()) return false
        val me = currentUid() ?: return false
        return runCatching {
            val snap = alarmsCol().whereEqualTo("toUid", toUid).get().await()
            val batch = Firebase.firestore.batch()
            var n = 0
            snap.documents.forEach { d ->
                val data = d.data ?: return@forEach
                if ((data["fromUid"] as? String) != me) return@forEach
                val at = (data["at"] as? Number)?.toLong() ?: 0L
                if (System.currentTimeMillis() - at > 10 * 60_000L) return@forEach
                batch.delete(d.reference)
                n++
            }
            if (n > 0) batch.commit().await()
            true
        }.getOrDefault(false)
    }

    fun markAlarmDone(id: String) {
        prefs().edit().putString(KEY_ALARM_DONE, id).apply()
        if (_incomingAlarm.value?.id == id) _incomingAlarm.value = null
    }

    /** Fire-and-forget prune of docs older than [days] (cap 50 per pass). */
    private fun pruneOldDocs(docs: List<DocumentSnapshot>, days: Int) {
        val cutoff = System.currentTimeMillis() - days * 24 * 3600_000L
        val stale = docs.filter {
            ((it.data?.get("at") as? Number)?.toLong() ?: 0L) < cutoff
        }
        if (stale.isEmpty()) return
        runCatching {
            val batch = Firebase.firestore.batch()
            stale.take(50).forEach { batch.delete(it.reference) }
            batch.commit()
        }
    }

    // ---------- profile photos ----------

    suspend fun setMyPhoto(base64: String): Boolean {
        if (!ready()) return false
        val uid = currentUid() ?: return false
        return runCatching {
            photosCol().document(uid).set(mapOf("photo" to base64)).await()
        }.isSuccess
    }

    // ---------- history ----------

    suspend fun getHistory(uid: String): List<HistoryPoint> {
        if (!configured || _familyId.value == null) return emptyList()
        return runCatching {
            val snap = locationsCol().document(uid).collection("history")
                .orderBy("at", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(100).get().await()
            val cutoff = System.currentTimeMillis() - 7 * 24 * 3600_000L
            val stale = snap.documents.filter {
                ((it.data?.get("at") as? Number)?.toLong() ?: 0L) < cutoff
            }
            if (stale.isNotEmpty()) {
                val batch = Firebase.firestore.batch()
                stale.take(50).forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            snap.documents.mapNotNull { d ->
                val data = d.data ?: return@mapNotNull null
                HistoryPoint(
                    at = (data["at"] as? Number)?.toLong() ?: 0L,
                    lat = (data["lat"] as? Number)?.toDouble() ?: 0.0,
                    lng = (data["lng"] as? Number)?.toDouble() ?: 0.0,
                    activity = data["activity"] as? String ?: "",
                    battery = (data["battery"] as? Number)?.toInt() ?: -1,
                    acc = (data["acc"] as? Number)?.toFloat() ?: -1f
                )
            }
        }.getOrDefault(emptyList())
    }

    // ---------- trips (auto trip log) ----------

    suspend fun saveTrip(trip: Trip): Boolean {
        if (!ready()) return false
        val uid = currentUid() ?: return false
        return runCatching {
            val col = locationsCol().document(uid).collection("trips")
            col.add(
                mapOf(
                    "startAt" to trip.startAt,
                    "endAt" to trip.endAt,
                    "distanceM" to trip.distanceM,
                    "maxKmh" to trip.maxKmh,
                    "startLat" to trip.startLat,
                    "startLng" to trip.startLng,
                    "endLat" to trip.endLat,
                    "endLng" to trip.endLng,
                    "activity" to trip.activity,
                    "points" to trip.points.map { mapOf("lat" to it.lat, "lng" to it.lng, "at" to it.at) }
                )
            ).await()
            // Prune trips older than 30 days (keeps the log lean + free-tier safe).
            val cutoff = System.currentTimeMillis() - 30 * 24 * 3600_000L
            val old = col.whereLessThan("startAt", cutoff).limit(50).get().await()
            if (!old.isEmpty) {
                val batch = Firebase.firestore.batch()
                old.documents.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            true
        }.getOrDefault(false)
    }

    suspend fun getTrips(uid: String): List<Trip> {
        if (!configured || _familyId.value == null) return emptyList()
        return runCatching {
            val snap = locationsCol().document(uid).collection("trips")
                .orderBy("startAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(30).get().await()
            snap.documents.mapNotNull { d ->
                val data = d.data ?: return@mapNotNull null
                Trip(
                    id = d.id,
                    startAt = (data["startAt"] as? Number)?.toLong() ?: 0L,
                    endAt = (data["endAt"] as? Number)?.toLong() ?: 0L,
                    distanceM = (data["distanceM"] as? Number)?.toFloat() ?: 0f,
                    maxKmh = (data["maxKmh"] as? Number)?.toInt() ?: 0,
                    startLat = (data["startLat"] as? Number)?.toDouble() ?: 0.0,
                    startLng = (data["startLng"] as? Number)?.toDouble() ?: 0.0,
                    endLat = (data["endLat"] as? Number)?.toDouble() ?: 0.0,
                    endLng = (data["endLng"] as? Number)?.toDouble() ?: 0.0,
                    activity = data["activity"] as? String ?: "driving",
                    points = (data["points"] as? List<*>)?.mapNotNull { e ->
                        val m = e as? Map<*, *> ?: return@mapNotNull null
                        val la = (m["lat"] as? Number)?.toDouble()
                        val ln = (m["lng"] as? Number)?.toDouble()
                        val at = (m["at"] as? Number)?.toLong()
                        if (la != null && ln != null && at != null) TripPoint(la, ln, at) else null
                    } ?: emptyList()
                )
            }
        }.getOrDefault(emptyList())
    }

    // ---------- drive events (started / finished / overspeed) ----------

    private fun driveEventsCol() = familyDoc().collection("driveEvents")

    suspend fun publishDriveEvent(
        type: String,
        lat: Double = 0.0,
        lng: Double = 0.0,
        distanceM: Float = 0f,
        durationS: Long = 0L,
        maxKmh: Int = 0,
        kmh: Int = 0
    ) {
        if (!ready()) return
        val uid = currentUid() ?: return
        runCatching {
            driveEventsCol().add(
                mapOf(
                    "uid" to uid,
                    "name" to ownerName(),
                    "type" to type,
                    "at" to System.currentTimeMillis(),
                    "lat" to lat,
                    "lng" to lng,
                    "distanceM" to distanceM,
                    "durationS" to durationS,
                    "maxKmh" to maxKmh,
                    "kmh" to kmh
                )
            ).await()
        }
    }

    suspend fun getDriveEvents(limit: Int = 20): List<DriveEvent> {
        if (!configured || _familyId.value == null) return emptyList()
        return runCatching {
            val snap = driveEventsCol()
                .orderBy("at", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(limit.toLong()).get().await()
            snap.documents.mapNotNull { d ->
                val data = d.data ?: return@mapNotNull null
                DriveEvent(
                    id = d.id,
                    uid = data["uid"] as? String ?: "",
                    name = data["name"] as? String ?: "Family",
                    type = data["type"] as? String ?: "started",
                    at = (data["at"] as? Number)?.toLong() ?: 0L,
                    distanceM = (data["distanceM"] as? Number)?.toFloat() ?: 0f,
                    durationS = (data["durationS"] as? Number)?.toLong() ?: 0L,
                    maxKmh = (data["maxKmh"] as? Number)?.toInt() ?: 0,
                    kmh = (data["kmh"] as? Number)?.toInt() ?: 0
                )
            }
        }.getOrDefault(emptyList())
    }

    /** Recent place arrivals/departures for the in-app notification bell. */
    suspend fun getArrivals(limit: Int = 20): List<ArrivalEvent> {
        if (!configured || _familyId.value == null) return emptyList()
        return runCatching {
            val snap = arrivalsCol()
                .orderBy("at", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(limit.toLong()).get().await()
            snap.documents.mapNotNull { d ->
                val data = d.data ?: return@mapNotNull null
                ArrivalEvent(
                    id = d.id,
                    uid = data["uid"] as? String ?: "",
                    name = data["name"] as? String ?: "Family",
                    place = data["place"] as? String ?: "",
                    kind = data["kind"] as? String ?: "arrived",
                    at = (data["at"] as? Number)?.toLong() ?: 0L
                )
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Family crash inbox (v2.73): uploads this phone's last crash so the
     * whole family can see it in the bell. Returns true only if the server
     * accepted it (caller marks the crash sent). Fails silently when the
     * updated rules aren't published yet — retries on a later launch.
     */
    suspend fun uploadCrashReport(
        device: String,
        android: String,
        appVersion: String,
        trace: String
    ): Boolean {
        if (!ready()) return false
        val uid = currentUid() ?: return false
        return runCatching {
            crashReportsCol().add(
                mapOf(
                    "uid" to uid,
                    "name" to ownerName(),
                    "device" to device,
                    "android" to android,
                    "appVersion" to appVersion,
                    "trace" to trace.take(4000),
                    "at" to System.currentTimeMillis()
                )
            ).await()
            pruneCrashReports()
            true
        }.getOrDefault(false)
    }

    suspend fun getCrashReports(limit: Int = 10): List<CrashReport> {
        if (!configured || _familyId.value == null) return emptyList()
        return runCatching {
            val snap = crashReportsCol()
                .orderBy("at", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(limit.toLong()).get().await()
            snap.documents.mapNotNull { d ->
                val data = d.data ?: return@mapNotNull null
                CrashReport(
                    id = d.id,
                    uid = data["uid"] as? String ?: "",
                    name = data["name"] as? String ?: "Family",
                    device = data["device"] as? String ?: "",
                    android = data["android"] as? String ?: "",
                    appVersion = data["appVersion"] as? String ?: "",
                    trace = data["trace"] as? String ?: "",
                    at = (data["at"] as? Number)?.toLong() ?: 0L
                )
            }
        }.getOrDefault(emptyList())
    }

    /** Deletes crash reports older than 30 days. Best-effort, family-scale. */
    private suspend fun pruneCrashReports() {
        runCatching {
            val cutoff = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
            val snap = crashReportsCol()
                .orderBy("at", com.google.firebase.firestore.Query.Direction.ASCENDING)
                .limit(20).get().await()
            snap.documents.forEach { d ->
                val at = (d.get("at") as? Number)?.toLong() ?: 0L
                if (at < cutoff) runCatching { d.reference.delete().await() }
            }
        }
    }

    private fun driveNotificationText(data: Map<String, Any?>): Pair<String, String>? {
        val name = (data["name"] as? String)?.takeIf { it.isNotBlank() } ?: "Family"
        return when (data["type"] as? String) {
            "started" -> "🚗 $name started driving" to "Tap to open the family map."
            "finished" -> {
                val dist = (data["distanceM"] as? Number)?.toFloat() ?: 0f
                val durMin = ((data["durationS"] as? Number)?.toLong() ?: 0L) / 60L
                val distBit = if (dist < 1000) "${dist.toInt()} m"
                    else String.format(java.util.Locale.US, "%.1f km", dist / 1000f)
                "🏁 $name finished a drive" to "$distBit · $durMin min · Tap to see the route."
            }
            "overspeed" -> {
                val kmh = (data["kmh"] as? Number)?.toInt() ?: 0
                "🏎️ $name hit $kmh km/h!" to "Tap to open the family map."
            }
            else -> null
        }
    }

    private fun showDriveNotification(title: String, text: String) {
        runCatching {
            val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel(
                    "drives",
                    "Family drives",
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
            val intent = Intent(app, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pending = PendingIntent.getActivity(
                app, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(app, "drives")
                .setContentTitle(title)
                .setContentText(text)
                .setSmallIcon(com.example.moneytracker.R.drawable.ic_notif_pin)
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()
            manager.notify(System.currentTimeMillis().toInt(), notification)
        }
    }

    // ---------- sync engine ----------

    fun start() {
        if (!ready()) return
        // The tracker calls start() on every (re)start + motion flip: when
        // the 19 listeners are already live for THIS family, keep them —
        // tearing down re-reads + reconciles everything for nothing.
        if (startedFor == _familyId.value && txListener != null) return
        setStatus("Syncing…")
        firstTxSnapshot = true
        firstBudgetSnapshot = true
        membershipRepaired = false
        txListener?.remove()
        budgetListener?.remove()
        familyListener?.remove()
        locationsListener?.remove()
        placesListener?.remove()
        photosListener?.remove()
        paydaysListener?.remove()
        arrivalsListener?.remove()
        drivesListener?.remove()
        sosListener?.remove()
        batteryListener?.remove()
        billsListener?.remove()
        savingsListener?.remove()
        loanableListener?.remove()
        loanedListener?.remove()
        openingListener?.remove()
        checkinsListener?.remove()
        eventsListener?.remove()
        pollsListener?.remove()
        alarmsListener?.remove()
        txListener = txCol().addSnapshotListener { snap, err ->
            if (err != null) {
                setStatus("Waiting for internet…")
                return@addSnapshotListener
            }
            if (snap == null) return@addSnapshotListener
            scope.launch {
                runCatching {
                    if (firstTxSnapshot) {
                        firstTxSnapshot = false
                        reconcileTransactions(
                            snap.documents.associate { d -> d.id to (d.data ?: emptyMap()) }
                        )
                    } else {
                        for (change in snap.documentChanges) {
                            val id = change.document.id
                            when (change.type) {
                                DocumentChange.Type.ADDED, DocumentChange.Type.MODIFIED ->
                                    applyRemoteTx(id, change.document.data ?: emptyMap())
                                DocumentChange.Type.REMOVED -> {
                                    dao.deleteByRemoteId(id)
                                    removeKnownTx(id)
                                }
                            }
                        }
                    }
                    setStatus("Synced ✓")
                }.onFailure { setStatus("Waiting for internet…") }
            }
        }
        budgetListener = budgetCol().addSnapshotListener { snap, err ->
            if (err != null) {
                setStatus("Waiting for internet…")
                return@addSnapshotListener
            }
            if (snap == null) return@addSnapshotListener
            scope.launch {
                runCatching {
                    if (firstBudgetSnapshot) {
                        firstBudgetSnapshot = false
                        reconcileBudgets(
                            snap.documents.associate { d -> d.id to (d.data ?: emptyMap()) }
                        )
                    } else {
                        for (change in snap.documentChanges) {
                            val month = change.document.id
                            when (change.type) {
                                DocumentChange.Type.ADDED, DocumentChange.Type.MODIFIED ->
                                    applyRemoteBudget(month, change.document.data ?: emptyMap())
                                DocumentChange.Type.REMOVED -> {
                                    dao.deleteBudget(month)
                                    dao.deleteCatBudgetsForMonth(month)
                                    removeKnownBudget(month)
                                }
                            }
                        }
                    }
                    setStatus("Synced ✓")
                }.onFailure { setStatus("Waiting for internet…") }
            }
        }
        familyListener = familyDoc().addSnapshotListener { snap, _ ->
            if (snap == null || !snap.exists()) return@addSnapshotListener
            val data = snap.data ?: return@addSnapshotListener
            val members = (data["members"] as? List<*>)
                ?.mapNotNull { it as? String } ?: emptyList()
            val names = (data["memberNames"] as? Map<*, *>)
                ?.mapNotNull { (k, v) -> (k as? String)?.let { it to (v as? String ?: "") } }
                ?.toMap() ?: emptyMap()
            _memberUids.value = members
            _memberNames.value = names
            // Self-heal: if I have this family saved but my uid slipped out of
            // the members array (killed mid-join, failed write), re-add me once.
            // Also repairs a blank display-name entry.
            if (!membershipRepaired) {
                membershipRepaired = true
                val me = currentUid()
                if (me != null && (!members.contains(me) || names[me].isNullOrBlank())) {
                    scope.launch {
                        runCatching {
                            familyDoc().update(
                                mapOf(
                                    "members" to FieldValue.arrayUnion(me),
                                    "memberNames.$me" to ownerName()
                                )
                            ).await()
                        }
                    }
                }
            }
        }
        locationsListener = locationsCol().addSnapshotListener { snap, _ ->
            if (snap == null) return@addSnapshotListener
            _memberLocations.value = snap.documents.associate { d ->
                val data = d.data ?: emptyMap()
                d.id to MemberLocation(
                    uid = d.id,
                    name = data["name"] as? String ?: "",
                    lat = (data["lat"] as? Number)?.toDouble() ?: 0.0,
                    lng = (data["lng"] as? Number)?.toDouble() ?: 0.0,
                    updatedAt = (data["updatedAt"] as? Number)?.toLong() ?: 0L,
                    activity = data["activity"] as? String ?: "",
                    battery = (data["battery"] as? Number)?.toInt() ?: -1,
                    speedMps = (data["speed"] as? Number)?.toFloat() ?: -1f,
                    saver = data["saver"] as? Boolean ?: false
                )
            }
        }
        placesListener = placesCol().addSnapshotListener { snap, _ ->
            if (snap == null) return@addSnapshotListener
            _places.value = snap.documents.mapNotNull { d ->
                val data = d.data ?: return@mapNotNull null
                Place(
                    id = d.id,
                    name = data["name"] as? String ?: "",
                    lat = (data["lat"] as? Number)?.toDouble() ?: 0.0,
                    lng = (data["lng"] as? Number)?.toDouble() ?: 0.0,
                    radius = (data["radius"] as? Number)?.toInt() ?: 200
                )
            }
        }
        photosListener = photosCol().addSnapshotListener { snap, _ ->
            if (snap == null) return@addSnapshotListener
            _photos.value = snap.documents.mapNotNull { d ->
                val b64 = d.data?.get("photo") as? String
                if (b64.isNullOrEmpty()) null else d.id to b64
            }.toMap()
        }
        paydaysListener = paydaysCol().addSnapshotListener { snap, _ ->
            if (snap == null) return@addSnapshotListener
            val map = snap.documents.mapNotNull { d ->
                val data = d.data ?: return@mapNotNull null
                val sched = runCatching { PaySchedule.valueOf(data["schedule"] as? String ?: "") }.getOrNull()
                    ?: return@mapNotNull null
                d.id to PaySettings(
                    schedule = sched,
                    day = (data["day"] as? Number)?.toInt()?.coerceIn(1, 28) ?: 15,
                    anchorEpochDay = (data["anchor"] as? Number)?.toLong() ?: 0L
                )
            }.toMap()
            _paydays.value = map
            runCatching { cachePaydaySnapshot(prefs(), map, _memberNames.value) }
        }
        arrivalsListener = arrivalsCol().orderBy("at", Query.Direction.DESCENDING).limit(100)
            .addSnapshotListener { snap, _ ->
            if (snap == null) return@addSnapshotListener
            pruneOldDocs(snap.documents, 7)
            val lastSeen = prefs().getLong(KEY_LAST_ARR, 0L)
            var maxAt = lastSeen
            val me = currentUid()
            val fresh = mutableListOf<Triple<String, String, String>>()
            for (d in snap.documents) {
                val data = d.data ?: continue
                val at = (data["at"] as? Number)?.toLong() ?: 0L
                if (at > maxAt) maxAt = at
                if (lastSeen != 0L && at > lastSeen && (data["uid"] as? String) != me) {
                    fresh.add(
                        Triple(
                            data["name"] as? String ?: "Family",
                            data["place"] as? String ?: "a place",
                            data["kind"] as? String ?: "arrived"
                        )
                    )
                }
            }
            if (maxAt > lastSeen) {
                prefs().edit().putLong(KEY_LAST_ARR, maxAt).apply()
            }
            fresh.take(3).forEach { (name, place, kind) -> showArrivalNotification(name, place, kind) }
        }
        drivesListener = driveEventsCol().orderBy("at", Query.Direction.DESCENDING).limit(100)
            .addSnapshotListener { snap, _ ->
            if (snap == null) return@addSnapshotListener
            pruneOldDocs(snap.documents, 7)
            val lastSeen = prefs().getLong(KEY_LAST_DRIVE, 0L)
            var maxAt = lastSeen
            val me = currentUid()
            val fresh = mutableListOf<Pair<String, String>>()
            for (d in snap.documents) {
                val data = d.data ?: continue
                val at = (data["at"] as? Number)?.toLong() ?: 0L
                if (at > maxAt) maxAt = at
                if (lastSeen != 0L && at > lastSeen && (data["uid"] as? String) != me) {
                    driveNotificationText(data)?.let { fresh.add(it) }
                }
            }
            if (maxAt > lastSeen) {
                prefs().edit().putLong(KEY_LAST_DRIVE, maxAt).apply()
            }
            fresh.take(3).forEach { (title, text) -> showDriveNotification(title, text) }
        }
        sosListener = sosCol().orderBy("at", Query.Direction.DESCENDING).limit(20)
            .addSnapshotListener { snap, _ ->
                if (snap != null) pruneOldDocs(snap.documents, 2)
                val d = snap?.documents?.firstOrNull()
                val data = d?.data
                val at = (data?.get("at") as? Number)?.toLong() ?: 0L
                val freshSos = at > 0L && System.currentTimeMillis() - at < 2 * 3600_000L
                _activeSos.value = if (d != null && data != null && freshSos) {
                    SosAlert(
                        id = d.id,
                        uid = data["uid"] as? String ?: "",
                        name = data["name"] as? String ?: "",
                        lat = (data["lat"] as? Number)?.toDouble() ?: 0.0,
                        lng = (data["lng"] as? Number)?.toDouble() ?: 0.0,
                        battery = (data["battery"] as? Number)?.toInt() ?: -1,
                        at = at,
                        kind = data["kind"] as? String ?: "",
                        maxG = (data["maxG"] as? Number)?.toFloat() ?: 0f
                    )
                } else null
                val lastSeen = prefs().getLong(KEY_LAST_SOS, 0L)
                if (at > lastSeen) {
                    prefs().edit().putLong(KEY_LAST_SOS, at).apply()
                }
                if (lastSeen != 0L && at > lastSeen && freshSos &&
                    (data?.get("uid") as? String) != currentUid()
                ) {
                    showSosNotification(
                        (data?.get("name") as? String)?.takeIf { it.isNotBlank() } ?: "Family",
                        (data?.get("kind") as? String) ?: "",
                        (data?.get("maxG") as? Number)?.toFloat() ?: 0f
                    )
                }
            }
        batteryListener = batteryCol().orderBy("at", Query.Direction.DESCENDING).limit(100)
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                pruneOldDocs(snap.documents, 7)
                val lastSeen = prefs().getLong(KEY_LAST_BATT, 0L)
                var maxAt = lastSeen
                val me = currentUid()
                val freshBatt = mutableListOf<Pair<String, Int>>()
                for (d in snap.documents) {
                    val data = d.data ?: continue
                    val at = (data["at"] as? Number)?.toLong() ?: 0L
                    if (at > maxAt) maxAt = at
                    if (lastSeen != 0L && at > lastSeen && (data["uid"] as? String) != me) {
                        freshBatt.add(
                            ((data["name"] as? String)?.takeIf { it.isNotBlank() } ?: "Family") to
                                ((data["battery"] as? Number)?.toInt() ?: -1)
                        )
                    }
                }
                if (maxAt > lastSeen) {
                    prefs().edit().putLong(KEY_LAST_BATT, maxAt).apply()
                }
                freshBatt.take(3).forEach { (name, batt) -> showBatteryNotification(name, batt) }
            }
        billsListener = billsCol().addSnapshotListener { snap, _ ->
            if (snap == null) return@addSnapshotListener
            val bills = snap.documents.mapNotNull { d ->
                val data = d.data ?: return@mapNotNull null
                Bill(
                    id = d.id,
                    name = data["name"] as? String ?: "",
                    amountCentavos = (data["amountCentavos"] as? Number)?.toLong() ?: 0L,
                    dueDay = (data["dueDay"] as? Number)?.toInt() ?: 1,
                    lastPaidMonth = data["lastPaidMonth"] as? String ?: "",
                    by = data["by"] as? String ?: "",
                    autoPay = data["autoPay"] as? Boolean ?: false,
                    prepaid = data["prepaid"] as? Boolean ?: false
                )
            }
            _bills.value = bills
            checkBillDues(bills)
        }
        savingsListener = metaCol().document("savings").addSnapshotListener { snap, _ ->
            snap?.getLong("amount")?.let { _savings.value = it }
            _savingsLoaded.value = true
        }
        loanableListener = metaCol().document("loanable").addSnapshotListener { snap, _ ->
            snap?.getLong("amount")?.let { _loanable.value = it }
            _loanableLoaded.value = true
        }
        openingListener = metaCol().document("opening").addSnapshotListener { snap, _ ->
            snap?.getLong("amount")?.let { _opening.value = it }
            _openingLoaded.value = true
        }
        loanedListener = metaCol().document("loaned").addSnapshotListener { snap, _ ->
            snap?.getLong("amount")?.let { _loaned.value = it }
            _loanedLoaded.value = true
        }
        scope.launch {
            for (key in getPending().filter { it.startsWith("m:") }) {
                val amt = key.substringAfter("=").substringBefore("@").toLongOrNull()
                val queuedAt = key.substringAfter("@", "").toLongOrNull() ?: 0L
                val pot = listOf("savings", "loanable", "opening", "loaned")
                    .firstOrNull { key.startsWith("m:$it=") }
                var ok = true
                if (pot != null && amt != null) {
                    // Never let a stale offline edit clobber a newer cloud value.
                    val remoteTs = runCatching {
                        metaCol().document(pot).get().await().getLong("updatedAt")
                    }.getOrNull() ?: 0L
                    ok = if (remoteTs > queuedAt) {
                        true
                    } else when (pot) {
                        "savings" -> setSavings(amt)
                        "loanable" -> setLoanable(amt)
                        "opening" -> setOpening(amt)
                        else -> setLoaned(amt)
                    }
                }
                if (ok) removePending(key)
            }
        }
        checkinsListener = checkinsCol().orderBy("at", Query.Direction.DESCENDING).limit(30)
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                val cutoff = System.currentTimeMillis() - 7 * 24 * 3600_000L
                val stale = snap.documents.filter {
                    ((it.data?.get("at") as? Number)?.toLong() ?: 0L) < cutoff
                }
                if (stale.isNotEmpty()) {
                    val batch = Firebase.firestore.batch()
                    stale.take(20).forEach { batch.delete(it.reference) }
                    batch.commit()
                }
                _checkins.value = snap.documents.mapNotNull { d ->
                    val data = d.data ?: return@mapNotNull null
                    Checkin(
                        uid = data["uid"] as? String ?: "",
                        name = data["name"] as? String ?: "",
                        text = data["text"] as? String ?: "",
                        at = (data["at"] as? Number)?.toLong() ?: 0L
                    )
                }
                val lastSeen = prefs().getLong(KEY_LAST_CHECKIN, 0L)
                var maxAt = lastSeen
                val me = currentUid()
                val freshIn = mutableListOf<Pair<String, String>>()
                for (d in snap.documents) {
                    val data = d.data ?: continue
                    val at = (data["at"] as? Number)?.toLong() ?: 0L
                    if (at > maxAt) maxAt = at
                    if (lastSeen != 0L && at > lastSeen && (data["uid"] as? String) != me) {
                        freshIn.add(
                            ((data["name"] as? String)?.takeIf { it.isNotBlank() } ?: "Family") to
                                ((data["text"] as? String ?: "").takeIf { it.isNotBlank() } ?: "checked in")
                        )
                    }
                }
                if (maxAt > lastSeen) {
                    prefs().edit().putLong(KEY_LAST_CHECKIN, maxAt).apply()
                }
                freshIn.take(3).forEach { (name, text) -> showCheckinNotification(name, text) }
            }
        eventsListener = eventsCol().orderBy("epochDay", Query.Direction.ASCENDING).limit(50)
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                val events = snap.documents.mapNotNull { d ->
                    val data = d.data ?: return@mapNotNull null
                    FamilyEvent(
                        id = d.id,
                        title = data["title"] as? String ?: "",
                        epochDay = (data["epochDay"] as? Number)?.toLong() ?: 0L,
                        note = data["note"] as? String ?: "",
                        by = data["by"] as? String ?: ""
                    )
                }
                _events.value = events
                checkEventSoon(events)
            }
        pollsListener = pollsCol().orderBy("at", Query.Direction.DESCENDING).limit(10)
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                _polls.value = snap.documents.mapNotNull { d ->
                    val data = d.data ?: return@mapNotNull null
                    Poll(
                        id = d.id,
                        question = data["question"] as? String ?: "",
                        options = (data["options"] as? List<*>)?.mapNotNull { it as? String }
                            ?: emptyList(),
                        votes = (data["votes"] as? Map<*, *>)?.mapNotNull { (k, v) ->
                            (k as? String)?.let { it to ((v as? Number)?.toInt() ?: 0) }
                        }?.toMap() ?: emptyMap(),
                        by = data["by"] as? String ?: "",
                        open = data["open"] as? Boolean ?: true,
                        at = (data["at"] as? Number)?.toLong() ?: 0L
                    )
                }
                val lastSeen = prefs().getLong(KEY_LAST_POLL, 0L)
                var maxAt = lastSeen
                val me = currentUid()
                val freshPolls = mutableListOf<Pair<String, String>>()
                for (d in snap.documents) {
                    val data = d.data ?: continue
                    val at = (data["at"] as? Number)?.toLong() ?: 0L
                    if (at > maxAt) maxAt = at
                    // Own polls never notify (uid match; name fallback for old polls).
                    val fromMe = (data["byUid"] as? String)?.takeIf { it.isNotBlank() }?.let { it == me }
                        ?: ((data["by"] as? String) == ownerName().takeIf { it.isNotBlank() })
                    if (lastSeen != 0L && at > lastSeen && (data["open"] as? Boolean ?: true) && !fromMe) {
                        freshPolls.add(
                            ((data["by"] as? String)?.takeIf { it.isNotBlank() } ?: "Family") to
                                ((data["question"] as? String ?: "").takeIf { it.isNotBlank() } ?: "New poll")
                        )
                    }
                }
                if (maxAt > lastSeen) {
                    prefs().edit().putLong(KEY_LAST_POLL, maxAt).apply()
                }
                freshPolls.take(2).forEach { (by, q) -> showPollNotification(by, q) }
            }
        val meUid = currentUid()
        alarmsListener = alarmsCol().whereEqualTo("toUid", meUid).limit(50)
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                val now = System.currentTimeMillis()
                // U-H1 (v2.93): the window is unordered, so evict stale docs —
                // alarms >10 min, buzzes >2 min — or dead docs could crowd out
                // a fresh siren. All docs here are to-me; safe to delete.
                // (No orderBy on purpose: it needs a console composite index,
                // and a missing index would silently kill the whole listener.)
                val evict = snap.documents.filter { d ->
                    val at = (d.data?.get("at") as? Number)?.toLong() ?: 0L
                    val age = now - at
                    if ((d.data?.get("sound") as? String) == "buzz") age > 2 * 60_000L
                    else age > 10 * 60_000L
                }
                if (evict.isNotEmpty()) {
                    runCatching {
                        val batch = Firebase.firestore.batch()
                        evict.take(50).forEach { batch.delete(it.reference) }
                        batch.commit()
                    }
                }
                pruneOldDocs(snap.documents, 1)
                // Buzz docs ride the alarms pipe (v2.90) but never blast.
                val buzzDocs = snap.documents.filter { (it.data?.get("sound") as? String) == "buzz" }
                val alarmDocs = snap.documents.filter { (it.data?.get("sound") as? String) != "buzz" }
                handleBuzzDocs(buzzDocs, meUid, now)
                val best = alarmDocs.mapNotNull { d ->
                    val data = d.data ?: return@mapNotNull null
                    val at = (data["at"] as? Number)?.toLong() ?: 0L
                    if (now - at > 10 * 60_000L) return@mapNotNull null
                    AlarmCall(
                        id = d.id,
                        toUid = data["toUid"] as? String ?: "",
                        fromUid = data["fromUid"] as? String ?: "",
                        fromName = data["fromName"] as? String ?: "",
                        sound = data["sound"] as? String ?: "siren",
                        at = at,
                        force = data["force"] as? Boolean ?: false
                    )
                }.maxByOrNull { it.at }
                val doneId = prefs().getString(KEY_ALARM_DONE, null)
                if (best != null && best.id != doneId && best.fromUid != meUid) {
                    // No shield anymore: every alarm blasts, no escape.
                    // No "handled" mark here on purpose: if the process is
                    // force-killed mid-alarm, the restart re-blasts instead
                    // of letting the sleeper escape.
                    _incomingAlarm.value = best
                } else if (best == null) {
                    _incomingAlarm.value = null
                }
            }
        startedFor = _familyId.value
    }

    fun stop() {
        txListener?.remove()
        budgetListener?.remove()
        familyListener?.remove()
        locationsListener?.remove()
        placesListener?.remove()
        photosListener?.remove()
        paydaysListener?.remove()
        arrivalsListener?.remove()
        drivesListener?.remove()
        sosListener?.remove()
        batteryListener?.remove()
        billsListener?.remove()
        savingsListener?.remove()
        loanableListener?.remove()
        loanedListener?.remove()
        openingListener?.remove()
        checkinsListener?.remove()
        eventsListener?.remove()
        pollsListener?.remove()
        alarmsListener?.remove()
        txListener = null
        budgetListener = null
        familyListener = null
        locationsListener = null
        placesListener = null
        photosListener = null
        paydaysListener = null
        arrivalsListener = null
        drivesListener = null
        sosListener = null
        batteryListener = null
        billsListener = null
        savingsListener = null
        loanableListener = null
        loanedListener = null
        openingListener = null
        checkinsListener = null
        eventsListener = null
        pollsListener = null
        alarmsListener = null
        startedFor = null
    }

    // ----- transactions -----

    private suspend fun reconcileTransactions(remote: Map<String, Map<String, Any?>>) {
        val mutable = remote.toMutableMap()
        // 1. Push deletes that were queued while offline.
        for (key in getPending().filter { it.startsWith("tx:") }) {
            val id = key.removePrefix("tx:")
            val ok = runCatching { txCol().document(id).delete().await() }.isSuccess
            if (ok) {
                removePending(key)
                removeKnownTx(id)
                mutable.remove(id)
            }
        }
        // 2. Family deleted these while we were away.
        for (id in getKnownTx() - mutable.keys) {
            dao.deleteByRemoteId(id)
            removeKnownTx(id)
        }
        // 3. Apply remote docs (newer wins).
        for ((id, data) in mutable) applyRemoteTx(id, data)
        // 4. Push only local-newer docs (diff-before-write: a quiet
        // reconnect uploads ~0 rows instead of the whole ledger).
        for (tx in dao.getAllOnce()) {
            if (tx.remoteId.isBlank()) {
                pushTxDoc(tx)
            } else {
                val remoteUpdated = (mutable[tx.remoteId]?.get("updatedAt") as? Number)?.toLong()
                if (remoteUpdated == null || tx.updatedAt > remoteUpdated) pushTxDoc(tx)
            }
        }
    }

    private suspend fun applyRemoteTx(id: String, data: Map<String, Any?>) {
        val remoteUpdated = (data["updatedAt"] as? Number)?.toLong() ?: 0L
        val local = dao.getByRemoteId(id)
        if (local == null || remoteUpdated > local.updatedAt) {
            dao.saveTransaction(
                TransactionEntity(
                    id = local?.id ?: 0,
                    amountCentavos = (data["amountCentavos"] as? Number)?.toLong() ?: 0L,
                    type = data["type"] as? String ?: "EXPENSE",
                    category = data["category"] as? String ?: "Other",
                    epochDay = (data["epochDay"] as? Number)?.toLong() ?: 0L,
                    note = data["note"] as? String ?: "",
                    remoteId = id,
                    updatedAt = remoteUpdated,
                    owner = data["owner"] as? String ?: ""
                )
            )
        }
        addKnownTx(id)
    }

    suspend fun pushTransaction(tx: TransactionEntity) {
        if (!ready()) return
        runCatching { pushTxDoc(tx) }.onFailure { setStatus("Waiting for internet…") }
    }

    private suspend fun pushTxDoc(tx: TransactionEntity) {
        if (tx.remoteId.isBlank()) {
            val ref = txCol().document()
            val stamped = tx.copy(remoteId = ref.id)
            dao.saveTransaction(stamped)
            ref.set(txMap(stamped), SetOptions.merge()).await()
            addKnownTx(ref.id)
        } else {
            txCol().document(tx.remoteId).set(txMap(tx), SetOptions.merge()).await()
            addKnownTx(tx.remoteId)
        }
    }

    suspend fun pushDeleteTransaction(remoteId: String) {
        if (remoteId.isBlank()) return
        removeKnownTx(remoteId)
        if (!ready()) {
            addPending("tx:$remoteId")
            return
        }
        runCatching { txCol().document(remoteId).delete().await() }
            .onFailure {
                addPending("tx:$remoteId")
                setStatus("Waiting for internet…")
            }
    }

    // ----- budgets -----

    private suspend fun reconcileBudgets(remote: Map<String, Map<String, Any?>>) {
        val mutable = remote.toMutableMap()
        for (key in getPending().filter { it.startsWith("b:") }) {
            val month = key.removePrefix("b:")
            val ok = runCatching { budgetCol().document(month).delete().await() }.isSuccess
            if (ok) {
                removePending(key)
                removeKnownBudget(month)
                mutable.remove(month)
            }
        }
        for (month in getKnownBudgets() - mutable.keys) {
            dao.deleteBudget(month)
            dao.deleteCatBudgetsForMonth(month)
            clearCatTombstones(month)
            removeKnownBudget(month)
        }
        for ((month, data) in mutable) applyRemoteBudget(month, data)
        // Deleted caps stay deleted: the snapshot above may have
        // resurrected tombstoned cats — cut them back out locally.
        for ((month, cat) in pendingCatDeletes()) dao.deleteCatBudget(month, cat)
        // Union sweep: cat-only months must upload too, not just months
        // with a monthly row. Diff-guarded: in-sync months skip the write.
        val months = dao.getAllBudgetsOnce().map { it.month }.toMutableSet()
        months += dao.getAllCatBudgetsOnce().map { it.month }
        months += pendingCatDeletes().map { it.first }
        for (m in months) {
            if (needsBudgetPush(m, mutable[m])) pushBudgetDoc(m)
        }
    }

    /** Diff-before-write: true when the cloud lacks our budget state. */
    private suspend fun needsBudgetPush(month: String, remote: Map<String, Any?>?): Boolean {
        if (pendingCatDeletes().any { it.first == month }) return true
        val local = dao.getBudget(month)
        val cats = dao.getCatBudgetsOnce(month)
        if (local == null && cats.isEmpty()) {
            // Nothing local: push only to propagate a whole-month delete.
            return remote != null && getKnownBudgets().contains(month)
        }
        if (remote == null) return true // cloud lacks the doc: create it
        val remoteUpdated = (remote["updatedAt"] as? Number)?.toLong() ?: 0L
        val localMax = maxOf(local?.updatedAt ?: 0L, cats.maxOfOrNull { it.updatedAt } ?: 0L)
        if (localMax > remoteUpdated) return true
        if (localMax < remoteUpdated) return false
        // Same clock but different bytes (e.g. a revert to an older value
        // that kept the stamp): compare content so it still uploads.
        val remoteLimit = (remote["limitCentavos"] as? Number)?.toLong() ?: 0L
        if ((local?.limitCentavos ?: 0L) != remoteLimit) return true
        val remoteCats = (remote["cats"] as? Map<*, *>)
            ?.mapNotNull { (k, v) -> (k as? String)?.let { it to ((v as? Number)?.toLong() ?: 0L) } }
            ?.toMap()?.filterValues { it > 0L } ?: emptyMap()
        return cats.associate { it.category to it.limitCentavos } != remoteCats
    }

    private suspend fun applyRemoteBudget(month: String, data: Map<String, Any?>) {
        val remoteUpdated = (data["updatedAt"] as? Number)?.toLong() ?: 0L
        val local = dao.getBudget(month)
        // LWW spans the whole doc: a cat-only offline edit must beat an
        // older remote snapshot — not just a missing monthly row.
        val localMax = maxOf(
            local?.updatedAt ?: 0L,
            dao.getCatBudgetsOnce(month).maxOfOrNull { it.updatedAt } ?: 0L
        )
        if (remoteUpdated > localMax) {
            val owner = data["owner"] as? String ?: ""
            // Absent limit = cats-only push (untouched), NOT a delete.
            // Only a present zero means "the family cleared the monthly".
            if (data.containsKey("limitCentavos")) {
                val limit = (data["limitCentavos"] as? Number)?.toLong() ?: 0L
                if (limit > 0) {
                    dao.saveBudget(BudgetEntity(month, limit, remoteUpdated, owner))
                } else if (local != null) {
                    dao.deleteBudget(month)
                }
            }
            // Per-category limits ride in the same doc (doc-level last-write-wins).
            val cats = (data["cats"] as? Map<*, *>)?.mapNotNull { (k, v) ->
                (k as? String)?.let { it to ((v as? Number)?.toLong() ?: 0L) }
            }?.toMap() ?: emptyMap()
            dao.deleteCatBudgetsForMonth(month)
            cats.filter { it.value > 0 }.forEach { (cat, lim) ->
                dao.saveCatBudget(
                    com.example.moneytracker.data.CategoryBudgetEntity(
                        month, cat, lim, remoteUpdated, owner
                    )
                )
            }
        }
        addKnownBudget(month)
    }

    suspend fun pushBudget(month: String) {
        if (!ready()) return
        runCatching { pushBudgetDoc(month) }.onFailure { setStatus("Waiting for internet…") }
    }

    /** True once this phone has uploaded or downloaded [month] this family. */
    fun isMonthKnown(month: String): Boolean = getKnownBudgets().contains(month)

    /** Queues a per-category delete; rides the next push. Offline-safe. */
    fun noteCatDeleted(month: String, category: String) {
        addPending("cb:$month:$category")
    }

    /** A re-added cap cancels its pending delete. */
    fun clearCatTombstone(month: String, category: String) {
        removePending("cb:$month:$category")
    }

    /** Deletes one cap everywhere: tombstone now, cloud delete now-or-on-reconnect. */
    suspend fun pushDeleteCatBudget(month: String, category: String) {
        noteCatDeleted(month, category)
        if (!ready()) return
        runCatching { pushBudgetDoc(month) }.onFailure { setStatus("Waiting for internet…") }
    }

    /** Pending (month, category) single-cap tombstones. */
    private fun pendingCatDeletes(): List<Pair<String, String>> =
        getPending().filter { it.startsWith("cb:") }.mapNotNull { key ->
            val rest = key.removePrefix("cb:").split(":", limit = 2)
            if (rest.size == 2 && rest[0].isNotBlank() && rest[1].isNotBlank()) rest[0] to rest[1] else null
        }

    private fun clearCatTombstones(month: String) {
        getPending().filter { it.startsWith("cb:$month:") }.forEach { removePending(it) }
    }

    private suspend fun pushBudgetDoc(month: String) {
        val known = getKnownBudgets().contains(month)
        var local = dao.getBudget(month)
        var catRows = dao.getCatBudgetsOnce(month)
        // Unknown month + partial local state: fetch the cloud doc and
        // union-merge (local wins ties) so a cat-only phone never wipes
        // the family's monthly limit — and vice versa.
        if (!known && (local == null || catRows.isEmpty())) {
            runCatching { budgetCol().document(month).get().await().data }.getOrNull()?.let { data ->
                val remoteUpdated = (data["updatedAt"] as? Number)?.toLong() ?: 0L
                val remoteLimit = (data["limitCentavos"] as? Number)?.toLong() ?: 0L
                val remoteOwner = data["owner"] as? String ?: ""
                val remoteCats = (data["cats"] as? Map<*, *>)
                    ?.mapNotNull { (k, v) -> (k as? String)?.let { it to ((v as? Number)?.toLong() ?: 0L) } }
                    ?.toMap()?.filterValues { it > 0L } ?: emptyMap()
                val tombs = pendingCatDeletes().filter { it.first == month }.map { it.second }.toSet()
                if (local == null && remoteLimit > 0) {
                    local = BudgetEntity(month, remoteLimit, remoteUpdated, remoteOwner)
                    dao.saveBudget(local!!)
                }
                val missing = remoteCats.filter { (cat, _) ->
                    cat !in catRows.map { it.category }.toSet() && cat !in tombs
                }
                missing.forEach { (cat, lim) ->
                    dao.saveCatBudget(
                        com.example.moneytracker.data.CategoryBudgetEntity(
                            month, cat, lim, remoteUpdated, remoteOwner
                        )
                    )
                }
                if (missing.isNotEmpty()) catRows = dao.getCatBudgetsOnce(month)
            }
        }
        val cats = catRows.associate { it.category to it.limitCentavos }
        if (local == null && cats.isEmpty()) {
            // Locally empty: only a KNOWN month may delete the cloud doc
            // (unknown + empty = never synced, hands off the remote).
            if (!known) return
            val ok = runCatching { budgetCol().document(month).delete().await() }.isSuccess
            if (ok) clearCatTombstones(month) else addPending("b:$month")
            removeKnownBudget(month)
            return
        }
        val now = System.currentTimeMillis()
        val fields = mutableMapOf<String, Any?>(
            "month" to month,
            "updatedAt" to now,
            "owner" to (local?.owner?.takeIf { it.isNotBlank() } ?: ownerName())
        )
        // Known-guard: an unknown month omits its missing side so merge()
        // preserves whatever the family already has in the cloud. A known
        // month pushes explicit zeroes/deletes (the user cleared them).
        if (local != null) fields["limitCentavos"] = local.limitCentavos
        else if (known) fields["limitCentavos"] = 0L
        if (cats.isNotEmpty()) fields["cats"] = cats
        else if (known) fields["cats"] = FieldValue.delete()
        budgetCol().document(month).set(fields, SetOptions.merge()).await()
        // set(merge) deep-merges maps: a removed cap survives inside the
        // old cloud map unless deleted key-by-key. Tombstones do that.
        for ((m, cat) in pendingCatDeletes().filter { it.first == month }) {
            runCatching {
                budgetCol().document(m).update("cats.$cat", FieldValue.delete()).await()
            }
            removePending("cb:$m:$cat")
        }
        local?.let { dao.saveBudget(it.copy(updatedAt = now)) }
        addKnownBudget(month)
    }

    // ----- mapping -----

    private fun txMap(tx: TransactionEntity): Map<String, Any?> = mapOf(
        "amountCentavos" to tx.amountCentavos,
        "type" to tx.type,
        "category" to tx.category,
        "epochDay" to tx.epochDay,
        "note" to tx.note,
        "updatedAt" to tx.updatedAt,
        "owner" to tx.owner
    )

    // ----- prefs sets -----

    private fun getKnownTx(): Set<String> =
        prefs().getStringSet(KEY_KNOWN_TX, emptySet())?.toSet() ?: emptySet()

    private fun addKnownTx(id: String) {
        val s = getKnownTx().toMutableSet()
        if (s.add(id)) prefs().edit().putStringSet(KEY_KNOWN_TX, s).apply()
    }

    private fun removeKnownTx(id: String) {
        val s = getKnownTx().toMutableSet()
        if (s.remove(id)) prefs().edit().putStringSet(KEY_KNOWN_TX, s).apply()
    }

    private fun getKnownBudgets(): Set<String> =
        prefs().getStringSet(KEY_KNOWN_BUDGET, emptySet())?.toSet() ?: emptySet()

    private fun addKnownBudget(month: String) {
        val s = getKnownBudgets().toMutableSet()
        if (s.add(month)) prefs().edit().putStringSet(KEY_KNOWN_BUDGET, s).apply()
    }

    private fun removeKnownBudget(month: String) {
        val s = getKnownBudgets().toMutableSet()
        if (s.remove(month)) prefs().edit().putStringSet(KEY_KNOWN_BUDGET, s).apply()
    }

    private fun getPending(): Set<String> =
        prefs().getStringSet(KEY_PENDING, emptySet())?.toSet() ?: emptySet()

    private fun addPending(key: String) {
        val s = getPending().toMutableSet()
        if (s.add(key)) prefs().edit().putStringSet(KEY_PENDING, s).apply()
    }

    private fun removePending(key: String) {
        val s = getPending().toMutableSet()
        if (s.remove(key)) prefs().edit().putStringSet(KEY_PENDING, s).apply()
    }

    private fun generateCode(): String {
        val chars = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
        val rnd = java.util.Random()
        fun part(n: Int) = (1..n).map { chars[rnd.nextInt(chars.length)] }.joinToString("")
        return part(4) + "-" + part(4)
    }
}
