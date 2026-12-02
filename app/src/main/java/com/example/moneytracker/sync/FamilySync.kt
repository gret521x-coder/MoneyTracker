package com.example.moneytracker.sync

import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.moneytracker.data.BudgetEntity
import com.example.moneytracker.data.MoneyDatabase
import com.example.moneytracker.data.MoneyDao
import com.example.moneytracker.data.TransactionEntity
import com.example.moneytracker.tracking.ActivityReceiver
import com.example.moneytracker.tracking.LocationShareService
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import com.google.android.gms.location.ActivityRecognition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

data class MemberLocation(
    val uid: String = "",
    val name: String = "",
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    val updatedAt: Long = 0L,
    val activity: String = "",
    val battery: Int = -1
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
    private const val KEY_KNOWN_TX = "known_tx_ids"
    private const val KEY_KNOWN_BUDGET = "known_budget_ids"
    private const val KEY_PENDING = "pending_deletes"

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

    private var txListener: ListenerRegistration? = null
    private var budgetListener: ListenerRegistration? = null
    private var familyListener: ListenerRegistration? = null
    private var locationsListener: ListenerRegistration? = null
    private var firstTxSnapshot = true
    private var firstBudgetSnapshot = true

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
    fun ownerName(): String = prefs().getString(KEY_OWNER, "") ?: ""
    fun setOwner(name: String) {
        prefs().edit().putString(KEY_OWNER, name).apply()
    }

    private fun prefs() = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun setStatus(s: String) {
        _status.value = s
    }

    private fun currentUid(): String? = runCatching {
        if (!configured) null else Firebase.auth.currentUser?.uid
    }.getOrNull()

    private fun familyDoc() = Firebase.firestore.collection("families")
        .document(_familyId.value!!)

    private fun txCol() = familyDoc().collection("transactions")

    private fun budgetCol() = familyDoc().collection("budgets")

    private fun locationsCol() = familyDoc().collection("locations")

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
            val doc = ref.get().await()
            if (!doc.exists()) {
                ref.set(
                    mapOf(
                        "code" to code,
                        "members" to listOf(uid),
                        "memberNames" to mapOf(uid to ownerName()),
                        "createdAt" to System.currentTimeMillis(),
                        "createdBy" to uid
                    )
                ).await()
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
        saveFamily(normalized)
        start()
        return normalized
    }

    private fun saveFamily(code: String) {
        prefs().edit().putString(KEY_FAMILY, code).apply()
        _familyId.value = code
    }

    fun leaveFamily() {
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
            runCatching {
                ActivityRecognition.getClient(appContext)
                    .requestActivityUpdates(30_000L, activityPendingIntent(appContext))
            }
        } else {
            LocationShareService.stop(appContext)
            runCatching {
                ActivityRecognition.getClient(appContext)
                    .removeActivityUpdates(activityPendingIntent(appContext))
            }
        }
    }

    private val _moving = MutableStateFlow(false)
    val moving: StateFlow<Boolean> = _moving.asStateFlow()

    /** Called when motion state changes; switches the tracking profile. */
    fun setMoving(context: Context, moving: Boolean) {
        if (_moving.value == moving) return
        _moving.value = moving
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

    /** Battery % of this phone. No permission needed. -1 when unknown. */
    fun deviceBattery(context: Context): Int = runCatching {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as android.os.BatteryManager
        bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
    }.getOrNull()?.takeIf { it in 0..100 } ?: -1

    suspend fun publishLocation(lat: Double, lng: Double, battery: Int = -1) {
        if (!ready()) return
        val uid = currentUid() ?: return
        runCatching {
            locationsCol().document(uid).set(
                mapOf(
                    "name" to ownerName(),
                    "lat" to lat,
                    "lng" to lng,
                    "battery" to battery,
                    "updatedAt" to System.currentTimeMillis()
                ),
                SetOptions.merge()
            ).await()
        }
    }

    suspend fun publishActivity(activity: String, battery: Int = -1) {
        if (!ready()) return
        val uid = currentUid() ?: return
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

    // ---------- sync engine ----------

    fun start() {
        if (!ready()) return
        setStatus("Syncing…")
        firstTxSnapshot = true
        firstBudgetSnapshot = true
        txListener?.remove()
        budgetListener?.remove()
        familyListener?.remove()
        locationsListener?.remove()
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
                    battery = (data["battery"] as? Number)?.toInt() ?: -1
                )
            }
        }
    }

    fun stop() {
        txListener?.remove()
        budgetListener?.remove()
        familyListener?.remove()
        locationsListener?.remove()
        txListener = null
        budgetListener = null
        familyListener = null
        locationsListener = null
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
        // 4. Push all local docs (local now includes remote-newer data).
        for (tx in dao.getAllOnce()) pushTxDoc(tx)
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
            if (!ok) addPending("b:$month")
            removeKnownBudget(month)
        }
        for (month in getKnownBudgets() - mutable.keys) {
            dao.deleteBudget(month)
            removeKnownBudget(month)
        }
        for ((month, data) in mutable) applyRemoteBudget(month, data)
        for (b in dao.getAllBudgetsOnce()) pushBudgetDoc(b.month)
    }

    private suspend fun applyRemoteBudget(month: String, data: Map<String, Any?>) {
        val remoteUpdated = (data["updatedAt"] as? Number)?.toLong() ?: 0L
        val local = dao.getBudget(month)
        if (local == null || remoteUpdated > local.updatedAt) {
            dao.saveBudget(
                BudgetEntity(
                    month = month,
                    limitCentavos = (data["limitCentavos"] as? Number)?.toLong() ?: 0L,
                    updatedAt = remoteUpdated,
                    owner = data["owner"] as? String ?: ""
                )
            )
        }
        addKnownBudget(month)
    }

    suspend fun pushBudget(month: String) {
        if (!ready()) return
        runCatching { pushBudgetDoc(month) }.onFailure { setStatus("Waiting for internet…") }
    }

    private suspend fun pushBudgetDoc(month: String) {
        val local = dao.getBudget(month)
        if (local == null) {
            val ok = runCatching { budgetCol().document(month).delete().await() }.isSuccess
            if (!ok) addPending("b:$month")
            removeKnownBudget(month)
        } else {
            budgetCol().document(month).set(budgetMap(local), SetOptions.merge()).await()
            addKnownBudget(month)
        }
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

    private fun budgetMap(b: BudgetEntity): Map<String, Any?> = mapOf(
        "month" to b.month,
        "limitCentavos" to b.limitCentavos,
        "updatedAt" to b.updatedAt,
        "owner" to b.owner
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
