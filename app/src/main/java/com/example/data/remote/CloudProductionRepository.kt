package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.model.HOURS_IN_SHIFT
import com.example.model.JsonBackupCodec
import com.example.model.SavedShiftEntry
import com.example.model.ShiftState
import com.example.model.Station
import com.example.model.StationSummaryMetrics
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.time.Instant

class CloudProductionRepository(
    private val db: FirebaseFirestore
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in before accessing cloud production data.")
    }

    private fun scopedQuery(col: CollectionReference, session: PortalSession, uid: String): Query {
        return if (session.role == UserRole.MASTER_ADMIN) {
            col
        } else {
            col.whereArrayContains("memberUids", uid)
        }
    }

    fun observeStationLive(station: Station): Flow<StationLiveDoc?> = flow {
        val uid = requireUserId()
        val docRef = db.collection("station_live").document(station.name)
        emitAll(
            docRef.snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(
                        StationLiveDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (fsErr != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    fun observeAllStationsLive(): Flow<Map<Station, StationLiveDoc>> {
        val perStationFlows = Station.entries.map { station ->
            observeStationLive(station)
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    emit(null)
                }
                .map { doc -> station to doc }
        }
        return combine(perStationFlows) { pairs ->
            buildMap {
                for ((stn, doc) in pairs) {
                    if (doc != null) put(stn, doc)
                }
            }
        }
    }

    suspend fun fetchAllStationsLiveOnce(): Result<Map<Station, StationLiveDoc>> {
        try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        return try {
            val result = mutableMapOf<Station, StationLiveDoc>()
            for (stn in Station.entries) {
                val snap = db.collection("station_live").document(stn.name).get().await()
                if (snap.exists()) {
                    snap.toObject(
                        StationLiveDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )?.let { result[stn] = it }
                }
            }
            Result.success(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveStationLive(state: ShiftState, session: PortalSession): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val docRef = db.collection("station_live").document(state.station.name)
        val actorName = session.employeeName.ifBlank { session.portalUsername }.take(80).ifBlank { "Operator" }

        val mutableFields = mapOf(
            "dateIso" to state.dateIso.take(20),
            "shift" to state.shift.takeIf { it in listOf("", "A", "B", "C") }.orEmpty(),
            "moduleInputsFlat" to flatten5x8(state.moduleInputs),
            "ngInputsFlat" to flatten5x8(state.ngInputs),
            "targets" to List(5) { idx -> state.targets.getOrElse(idx) { "" }.take(20) },
            "selectedPeriodIndex" to state.selectedPeriodIndex.coerceIn(0, HOURS_IN_SHIFT),
            "actualOverridesFlat" to flatten9x5Nullable(state.actualOverrides),
            "hourDowntimeOverrides" to state.hourDowntimeOverrides.toNonNullFlat8(),
            "hourReasonsFlat" to flatten8x5(state.hourReasons),
            "shiftReasons" to List(5) { idx -> state.shiftReasons.getOrElse(idx) { "" }.take(80) },
            "cellPrice" to state.cellPrice.take(20),
            "fReason" to state.fReason.take(1200),
            "fUnload" to state.fUnload.take(120),
            "fNextStop" to state.fNextStop.take(250),
            "fDowntime" to state.fDowntime.take(120),
            "fBuffer" to state.fBuffer.take(120),
            "fBreak" to state.fBreak.take(120),
            "fPpNo" to state.fPpNo.take(120),
            "fFgTotal" to state.fFgTotal.take(120),
            "fCuring" to state.fCuring.take(120),
            "savedAtIso" to state.savedAtIso.take(60),
            "updatedByUid" to uid,
            "updatedByName" to actorName,
            "updatedAt" to FieldValue.serverTimestamp()
        )

        return try {
            val snap = docRef.get().await()
            if (snap.exists()) {
                docRef.update(mutableFields).await()
            } else {
                val createFields = mutableFields + mapOf(
                    "stationKey" to state.station.name,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createFields).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(IllegalStateException(friendlyFirestoreMessage(e, "Failed to sync live station state.")))
        }
    }

    // --- CENTRAL PRODUCTION REPORTS (SINGLE SOURCE OF TRUTH) ---

    fun observeProductionReports(session: PortalSession): Flow<List<ProductionReportCloudDoc>> = flow {
        val uid = requireUserId()
        val col = db.collection("production_reports")
        val query = scopedQuery(col, session, uid)
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(
                        ProductionReportCloudDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareByDescending<ProductionReportCloudDoc> { it.updatedAt?.seconds ?: 0L }
                            .thenByDescending { it.updatedAtIso }
                    )
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (fsErr != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr, OperationType.LIST, col.path)
                    }
                    throw error
                }
        )
    }

    suspend fun fetchProductionReportsOnce(session: PortalSession): Result<List<ProductionReportCloudDoc>> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        return try {
            val col = db.collection("production_reports")
            val snap = scopedQuery(col, session, uid).get().await()
            val list = snap.toObjects(
                ProductionReportCloudDoc::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).sortedWith(
                compareByDescending<ProductionReportCloudDoc> { it.updatedAt?.seconds ?: 0L }
                    .thenByDescending { it.updatedAtIso }
            )
            Result.success(list)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun upsertProductionReport(
        state: ShiftState,
        metrics: StationSummaryMetrics,
        session: PortalSession,
        approvedMemberUids: List<String>,
        editNote: String = ""
    ): Result<ProductionReportCloudDoc> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val reportId = Station.buildReportId(state.station, state.dateIso, state.shift)
        val docRef = db.collection("production_reports").document(reportId)
        val dmy = JsonBackupCodec.isoToDmy(state.dateIso)
        val nowIso = state.savedAtIso.ifBlank { Instant.now().toString() }.take(60)
        val actorName = session.employeeName.ifBlank { session.portalUsername }.take(80).ifBlank { "Operator" }
        val actorUsername = session.portalUsername.ifBlank { "user" }.take(40)
        val members = (listOf(uid) + approvedMemberUids).filter { it.isNotBlank() }.distinct().take(50)
        val machineSummary = state.station.unitNames
            .filterIndexed { idx, _ -> metrics.unitModuleTotals.getOrElse(idx) { 0 } > 0 }
            .joinToString(", ")
            .ifBlank { state.station.unitNames.joinToString(", ") }
            .take(160)
        val activeHoursCount = metrics.hourlyTotals.count { it > 0 }.coerceIn(0, HOURS_IN_SHIFT)
        val noteSuffix = if (editNote.isNotBlank()) " · ${editNote.trim()}" else ""

        return try {
            val snap = docRef.get().await()
            if (snap.exists()) {
                val existingHistory = (snap.get("editHistory") as? List<*>)
                    ?.mapNotNull { it as? String }
                    .orEmpty()
                val existingMembers = (snap.get("memberUids") as? List<*>)
                    ?.mapNotNull { it as? String }
                    .orEmpty()
                val historyEntry = "$nowIso | Updated by $actorName (@$actorUsername) | Out=${metrics.totalModules}$noteSuffix".take(160)
                val nextHistory = (existingHistory + historyEntry).takeLast(40)
                val nextMembers = (existingMembers + members).distinct().take(50)

                val updatePayload = mapOf(
                    "stationDisplayName" to state.station.displayName.take(60),
                    "machineSummary" to machineSummary,
                    "dateDmy" to dmy.take(20),
                    "moduleInputsFlat" to flatten5x8(state.moduleInputs),
                    "ngInputsFlat" to flatten5x8(state.ngInputs),
                    "targets" to List(5) { idx -> state.targets.getOrElse(idx) { "" }.take(20) },
                    "selectedPeriodIndex" to state.selectedPeriodIndex.coerceIn(0, HOURS_IN_SHIFT),
                    "actualOverridesFlat" to flatten9x5Nullable(state.actualOverrides),
                    "hourDowntimeOverrides" to state.hourDowntimeOverrides.toNonNullFlat8(),
                    "hourReasonsFlat" to flatten8x5(state.hourReasons),
                    "shiftReasons" to List(5) { idx -> state.shiftReasons.getOrElse(idx) { "" }.take(80) },
                    "cellPrice" to state.cellPrice.take(20),
                    "fReason" to state.fReason.take(1200),
                    "fUnload" to state.fUnload.take(120),
                    "fNextStop" to state.fNextStop.take(250),
                    "fDowntime" to state.fDowntime.take(120),
                    "fBuffer" to state.fBuffer.take(120),
                    "fBreak" to state.fBreak.take(120),
                    "fPpNo" to state.fPpNo.take(120),
                    "fFgTotal" to state.fFgTotal.take(120),
                    "fCuring" to state.fCuring.take(120),
                    "totalOutput" to metrics.totalModules.coerceAtLeast(0),
                    "totalDowntimeMin" to metrics.overallDowntimeMin.coerceIn(-10000.0, 100000.0),
                    "activeHoursCount" to activeHoursCount,
                    "savedAtIso" to nowIso,
                    "updatedByUid" to uid,
                    "updatedByName" to actorName,
                    "updatedByUsername" to actorUsername,
                    "updatedAtIso" to nowIso,
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "editHistory" to nextHistory,
                    "memberUids" to nextMembers
                )
                docRef.update(updatePayload).await()
                val createdByUid = snap.getString("createdByUid") ?: uid
                val createdByName = snap.getString("createdByName") ?: actorName
                val createdByUsername = snap.getString("createdByUsername") ?: actorUsername
                val createdAtIso = snap.getString("createdAtIso") ?: nowIso
                Result.success(
                    ProductionReportCloudDoc(
                        reportId = reportId,
                        stationKey = state.station.name,
                        stationDisplayName = state.station.displayName,
                        machineSummary = machineSummary,
                        dateDmy = dmy,
                        dateIso = state.dateIso.take(20),
                        shift = state.shift.takeIf { it in listOf("", "A", "B", "C") }.orEmpty(),
                        moduleInputsFlat = flatten5x8(state.moduleInputs),
                        ngInputsFlat = flatten5x8(state.ngInputs),
                        targets = List(5) { idx -> state.targets.getOrElse(idx) { "" }.take(20) },
                        selectedPeriodIndex = state.selectedPeriodIndex.coerceIn(0, HOURS_IN_SHIFT),
                        actualOverridesFlat = flatten9x5Nullable(state.actualOverrides),
                        hourDowntimeOverrides = state.hourDowntimeOverrides.toNonNullFlat8(),
                        hourReasonsFlat = flatten8x5(state.hourReasons),
                        shiftReasons = List(5) { idx -> state.shiftReasons.getOrElse(idx) { "" }.take(80) },
                        cellPrice = state.cellPrice,
                        fReason = state.fReason,
                        fUnload = state.fUnload,
                        fNextStop = state.fNextStop,
                        fDowntime = state.fDowntime,
                        fBuffer = state.fBuffer,
                        fBreak = state.fBreak,
                        fPpNo = state.fPpNo,
                        fFgTotal = state.fFgTotal,
                        fCuring = state.fCuring,
                        totalOutput = metrics.totalModules,
                        totalDowntimeMin = metrics.overallDowntimeMin,
                        activeHoursCount = activeHoursCount,
                        savedAtIso = nowIso,
                        createdByUid = createdByUid,
                        createdByName = createdByName,
                        createdByUsername = createdByUsername,
                        createdAtIso = createdAtIso,
                        updatedByUid = uid,
                        updatedByName = actorName,
                        updatedByUsername = actorUsername,
                        updatedAtIso = nowIso,
                        editHistory = nextHistory,
                        memberUids = nextMembers
                    )
                )
            } else {
                val historyEntry = "$nowIso | Created by $actorName (@$actorUsername) | Out=${metrics.totalModules}$noteSuffix".take(160)
                val historyList = listOf(historyEntry)
                val createPayload = mapOf(
                    "reportId" to reportId,
                    "stationKey" to state.station.name,
                    "stationDisplayName" to state.station.displayName.take(60),
                    "machineSummary" to machineSummary,
                    "dateDmy" to dmy.take(20),
                    "dateIso" to state.dateIso.take(20),
                    "shift" to state.shift.takeIf { it in listOf("", "A", "B", "C") }.orEmpty(),
                    "moduleInputsFlat" to flatten5x8(state.moduleInputs),
                    "ngInputsFlat" to flatten5x8(state.ngInputs),
                    "targets" to List(5) { idx -> state.targets.getOrElse(idx) { "" }.take(20) },
                    "selectedPeriodIndex" to state.selectedPeriodIndex.coerceIn(0, HOURS_IN_SHIFT),
                    "actualOverridesFlat" to flatten9x5Nullable(state.actualOverrides),
                    "hourDowntimeOverrides" to state.hourDowntimeOverrides.toNonNullFlat8(),
                    "hourReasonsFlat" to flatten8x5(state.hourReasons),
                    "shiftReasons" to List(5) { idx -> state.shiftReasons.getOrElse(idx) { "" }.take(80) },
                    "cellPrice" to state.cellPrice.take(20),
                    "fReason" to state.fReason.take(1200),
                    "fUnload" to state.fUnload.take(120),
                    "fNextStop" to state.fNextStop.take(250),
                    "fDowntime" to state.fDowntime.take(120),
                    "fBuffer" to state.fBuffer.take(120),
                    "fBreak" to state.fBreak.take(120),
                    "fPpNo" to state.fPpNo.take(120),
                    "fFgTotal" to state.fFgTotal.take(120),
                    "fCuring" to state.fCuring.take(120),
                    "totalOutput" to metrics.totalModules.coerceAtLeast(0),
                    "totalDowntimeMin" to metrics.overallDowntimeMin.coerceIn(-10000.0, 100000.0),
                    "activeHoursCount" to activeHoursCount,
                    "savedAtIso" to nowIso,
                    "createdByUid" to uid,
                    "createdByName" to actorName,
                    "createdByUsername" to actorUsername,
                    "createdAtIso" to nowIso,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedByUid" to uid,
                    "updatedByName" to actorName,
                    "updatedByUsername" to actorUsername,
                    "updatedAtIso" to nowIso,
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "editHistory" to historyList,
                    "memberUids" to members
                )
                docRef.set(createPayload).await()
                Result.success(
                    ProductionReportCloudDoc(
                        reportId = reportId,
                        stationKey = state.station.name,
                        stationDisplayName = state.station.displayName,
                        machineSummary = machineSummary,
                        dateDmy = dmy,
                        dateIso = state.dateIso.take(20),
                        shift = state.shift.takeIf { it in listOf("", "A", "B", "C") }.orEmpty(),
                        moduleInputsFlat = flatten5x8(state.moduleInputs),
                        ngInputsFlat = flatten5x8(state.ngInputs),
                        targets = List(5) { idx -> state.targets.getOrElse(idx) { "" }.take(20) },
                        selectedPeriodIndex = state.selectedPeriodIndex.coerceIn(0, HOURS_IN_SHIFT),
                        actualOverridesFlat = flatten9x5Nullable(state.actualOverrides),
                        hourDowntimeOverrides = state.hourDowntimeOverrides.toNonNullFlat8(),
                        hourReasonsFlat = flatten8x5(state.hourReasons),
                        shiftReasons = List(5) { idx -> state.shiftReasons.getOrElse(idx) { "" }.take(80) },
                        cellPrice = state.cellPrice,
                        fReason = state.fReason,
                        fUnload = state.fUnload,
                        fNextStop = state.fNextStop,
                        fDowntime = state.fDowntime,
                        fBuffer = state.fBuffer,
                        fBreak = state.fBreak,
                        fPpNo = state.fPpNo,
                        fFgTotal = state.fFgTotal,
                        fCuring = state.fCuring,
                        totalOutput = metrics.totalModules,
                        totalDowntimeMin = metrics.overallDowntimeMin,
                        activeHoursCount = activeHoursCount,
                        savedAtIso = nowIso,
                        createdByUid = uid,
                        createdByName = actorName,
                        createdByUsername = actorUsername,
                        createdAtIso = nowIso,
                        updatedByUid = uid,
                        updatedByName = actorName,
                        updatedByUsername = actorUsername,
                        updatedAtIso = nowIso,
                        editHistory = historyList,
                        memberUids = members
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(IllegalStateException(friendlyFirestoreMessage(e, "Failed to save production report.")))
        }
    }

    // --- SAVED SHIFTS ARCHIVE ---

    fun observeSavedShifts(session: PortalSession): Flow<List<SavedShiftEntry>> = flow {
        val uid = requireUserId()
        val col = db.collection("saved_shifts")
        val query = scopedQuery(col, session, uid)

        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(
                        SavedShiftCloudDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                        .map { it.toSavedShiftEntry() }
                        .sortedByDescending { it.savedAtIso }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (fsErr != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr, OperationType.LIST, col.path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveShiftToCloud(
        state: ShiftState,
        tag: String,
        session: PortalSession,
        approvedMemberUids: List<String>,
        replaceExisting: Boolean
    ): Result<SavedShiftEntry> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val col = db.collection("saved_shifts")
        val dmy = JsonBackupCodec.isoToDmy(state.dateIso)
        val nowIso = state.savedAtIso.ifBlank { Instant.now().toString() }
        val members = (listOf(uid) + approvedMemberUids).distinct().take(50)
        val actorName = session.employeeName.ifBlank { session.portalUsername }.take(80).ifBlank { "Operator" }

        val mutableFields = mapOf(
            "stationKey" to state.station.name,
            "dateDmy" to dmy.take(20),
            "dateIso" to state.dateIso.take(20),
            "shift" to state.shift.takeIf { it in listOf("", "A", "B", "C") }.orEmpty(),
            "tag" to tag.take(40),
            "savedAtIso" to nowIso.take(60),
            "moduleInputsFlat" to flatten5x8(state.moduleInputs),
            "ngInputsFlat" to flatten5x8(state.ngInputs),
            "targets" to List(5) { idx -> state.targets.getOrElse(idx) { "" }.take(20) },
            "selectedPeriodIndex" to state.selectedPeriodIndex.coerceIn(0, HOURS_IN_SHIFT),
            "actualOverridesFlat" to flatten9x5Nullable(state.actualOverrides),
            "hourDowntimeOverrides" to state.hourDowntimeOverrides.toNonNullFlat8(),
            "hourReasonsFlat" to flatten8x5(state.hourReasons),
            "shiftReasons" to List(5) { idx -> state.shiftReasons.getOrElse(idx) { "" }.take(80) },
            "cellPrice" to state.cellPrice.take(20),
            "fReason" to state.fReason.take(1200),
            "fUnload" to state.fUnload.take(120),
            "fNextStop" to state.fNextStop.take(250),
            "fDowntime" to state.fDowntime.take(120),
            "fBuffer" to state.fBuffer.take(120),
            "fBreak" to state.fBreak.take(120),
            "fPpNo" to state.fPpNo.take(120),
            "fFgTotal" to state.fFgTotal.take(120),
            "fCuring" to state.fCuring.take(120),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        return try {
            if (replaceExisting) {
                val existingQuery = scopedQuery(col, session, uid).get().await()
                val match = existingQuery.documents.firstOrNull { doc ->
                    doc.getString("dateDmy") == dmy &&
                        doc.getString("shift") == state.shift &&
                        doc.getString("stationKey") == state.station.name &&
                        doc.getString("tag").orEmpty().isBlank() &&
                        (session.role == UserRole.MASTER_ADMIN || doc.getString("createdByUid") == uid)
                }
                if (match != null) {
                    val updatePayload = if (session.role == UserRole.MASTER_ADMIN) {
                        mutableFields + mapOf("memberUids" to members)
                    } else {
                        mutableFields
                    }
                    match.reference.update(updatePayload).await()
                    return Result.success(
                        SavedShiftEntry(
                            id = match.id,
                            dateDmy = dmy,
                            shift = state.shift,
                            tag = tag,
                            savedAtIso = nowIso,
                            state = state.copy(savedAtIso = nowIso)
                        )
                    )
                }
            }

            val docId = "shift_${System.currentTimeMillis()}_${(100000..999999).random()}"
            val docRef = col.document(docId)
            val payload = mutableFields + mapOf(
                "createdByUid" to uid,
                "createdByName" to actorName,
                "memberUids" to members,
                "createdAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(
                SavedShiftEntry(
                    id = docId,
                    dateDmy = dmy,
                    shift = state.shift,
                    tag = tag,
                    savedAtIso = nowIso,
                    state = state.copy(savedAtIso = nowIso)
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, col.path)
            Result.failure(IllegalStateException(friendlyFirestoreMessage(e, "Failed to save shift to cloud.")))
        }
    }

    // --- ADMIN-ONLY AUDIT LOGS & DATA MANAGEMENT ---

    fun observeAuditLogs(session: PortalSession): Flow<List<AuditLogDoc>> = flow {
        if (!session.canDeleteRecords) {
            emit(emptyList())
            return@flow
        }
        val uid = requireUserId()
        val col = db.collection("audit_logs")
        val query = if (session.role == UserRole.MASTER_ADMIN) {
            col
        } else {
            col.whereArrayContains("adminUids", uid)
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(
                        AuditLogDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareByDescending<AuditLogDoc> { it.deletedAt?.seconds ?: 0L }
                            .thenByDescending { it.deletedAtIso }
                    )
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (fsErr != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr, OperationType.LIST, col.path)
                    }
                    throw error
                }
        )
    }

    private suspend fun writeAuditLog(
        action: String,
        deletedRecord: String,
        reason: String,
        recordCount: Int,
        session: PortalSession,
        adminUids: List<String>
    ) {
        val uid = requireUserId()
        val nowIso = Instant.now().toString().take(60)
        val actorName = session.employeeName.ifBlank { session.portalUsername }.take(80).ifBlank { "Admin" }
        val actorUsername = session.portalUsername.ifBlank { "admin" }.take(40)
        val admins = (listOf(uid) + adminUids).filter { it.isNotBlank() }.distinct().take(20)
        val logId = "log_${System.currentTimeMillis()}_${(1000..9999).random()}"
        val payload = mapOf(
            "action" to action.take(60),
            "deletedByUid" to uid,
            "deletedByName" to actorName,
            "deletedByUsername" to actorUsername,
            "deletedAtIso" to nowIso,
            "deletedAt" to FieldValue.serverTimestamp(),
            "deletedRecord" to deletedRecord.take(500).ifBlank { action },
            "reason" to reason.trim().take(300),
            "recordCount" to recordCount.coerceIn(0, 10000),
            "adminUids" to admins
        )
        db.collection("audit_logs").document(logId).set(payload).await()
    }

    suspend fun clearSelectedReport(
        reportId: String,
        label: String,
        reason: String,
        session: PortalSession,
        adminUids: List<String>
    ): Result<Int> {
        if (!session.canDeleteRecords) {
            return Result.failure(IllegalStateException("Admin permission required to delete production records."))
        }
        return try {
            requireUserId()
            val ref = db.collection("production_reports").document(reportId)
            val snap = ref.get().await()
            val count = if (snap.exists()) {
                ref.delete().await()
                1
            } else 0
            writeAuditLog(
                action = "CLEAR_SELECTED_REPORT",
                deletedRecord = label.ifBlank { reportId },
                reason = reason,
                recordCount = count,
                session = session,
                adminUids = adminUids
            )
            Result.success(count)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "production_reports/$reportId")
            Result.failure(IllegalStateException(friendlyFirestoreMessage(e, "Failed to clear selected report.")))
        }
    }

    suspend fun deleteSelectedRecord(
        isCentralReport: Boolean,
        docId: String,
        label: String,
        reason: String,
        session: PortalSession,
        adminUids: List<String>
    ): Result<Int> {
        if (!session.canDeleteRecords) {
            return Result.failure(IllegalStateException("Admin permission required to delete records."))
        }
        val colName = if (isCentralReport) "production_reports" else "saved_shifts"
        return try {
            requireUserId()
            val ref = db.collection(colName).document(docId)
            val snap = ref.get().await()
            val count = if (snap.exists()) {
                ref.delete().await()
                1
            } else 0
            writeAuditLog(
                action = "DELETE_SELECTED_RECORD",
                deletedRecord = "[$colName] ${label.ifBlank { docId }}",
                reason = reason,
                recordCount = count,
                session = session,
                adminUids = adminUids
            )
            Result.success(count)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "$colName/$docId")
            Result.failure(IllegalStateException(friendlyFirestoreMessage(e, "Failed to delete selected record.")))
        }
    }

    suspend fun clearDateData(
        dateIso: String,
        reason: String,
        session: PortalSession,
        adminUids: List<String>
    ): Result<Int> {
        if (!session.canDeleteRecords) {
            return Result.failure(IllegalStateException("Admin permission required to clear date data."))
        }
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanDate = dateIso.trim()
        val dmy = JsonBackupCodec.isoToDmy(cleanDate)
        return try {
            var count = 0
            val rpts = scopedQuery(db.collection("production_reports"), session, uid).get().await()
            for (doc in rpts.documents) {
                if (doc.getString("dateIso") == cleanDate || (dmy.isNotBlank() && doc.getString("dateDmy") == dmy)) {
                    doc.reference.delete().await()
                    count++
                }
            }
            val shifts = scopedQuery(db.collection("saved_shifts"), session, uid).get().await()
            for (doc in shifts.documents) {
                if (doc.getString("dateIso") == cleanDate || (dmy.isNotBlank() && doc.getString("dateDmy") == dmy)) {
                    doc.reference.delete().await()
                    count++
                }
            }
            for (stn in Station.entries) {
                val liveRef = db.collection("station_live").document(stn.name)
                val snap = liveRef.get().await()
                if (snap.exists() && snap.getString("dateIso") == cleanDate) {
                    liveRef.delete().await()
                    count++
                }
            }
            writeAuditLog(
                action = "CLEAR_DATE_DATA",
                deletedRecord = "All records for date $cleanDate ($dmy)",
                reason = reason,
                recordCount = count,
                session = session,
                adminUids = adminUids
            )
            Result.success(count)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "production_reports")
            Result.failure(IllegalStateException(friendlyFirestoreMessage(e, "Failed to clear date data.")))
        }
    }

    suspend fun clearShiftData(
        shift: String,
        dateIsoFilter: String,
        reason: String,
        session: PortalSession,
        adminUids: List<String>
    ): Result<Int> {
        if (!session.canDeleteRecords) {
            return Result.failure(IllegalStateException("Admin permission required to clear shift data."))
        }
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanShift = shift.trim().uppercase()
        val cleanDate = dateIsoFilter.trim()
        return try {
            var count = 0
            val rpts = scopedQuery(db.collection("production_reports"), session, uid).get().await()
            for (doc in rpts.documents) {
                val matchShift = doc.getString("shift") == cleanShift
                val matchDate = cleanDate.isBlank() || doc.getString("dateIso") == cleanDate
                if (matchShift && matchDate) {
                    doc.reference.delete().await()
                    count++
                }
            }
            val shifts = scopedQuery(db.collection("saved_shifts"), session, uid).get().await()
            for (doc in shifts.documents) {
                val matchShift = doc.getString("shift") == cleanShift
                val matchDate = cleanDate.isBlank() || doc.getString("dateIso") == cleanDate
                if (matchShift && matchDate) {
                    doc.reference.delete().await()
                    count++
                }
            }
            for (stn in Station.entries) {
                val liveRef = db.collection("station_live").document(stn.name)
                val snap = liveRef.get().await()
                if (snap.exists() && snap.getString("shift") == cleanShift &&
                    (cleanDate.isBlank() || snap.getString("dateIso") == cleanDate)
                ) {
                    liveRef.delete().await()
                    count++
                }
            }
            val scopeLabel = if (cleanDate.isNotBlank()) "Shift $cleanShift on $cleanDate" else "All Shift $cleanShift records"
            writeAuditLog(
                action = "CLEAR_SHIFT_DATA",
                deletedRecord = scopeLabel,
                reason = reason,
                recordCount = count,
                session = session,
                adminUids = adminUids
            )
            Result.success(count)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "production_reports")
            Result.failure(IllegalStateException(friendlyFirestoreMessage(e, "Failed to clear shift data.")))
        }
    }

    suspend fun clearStationData(
        station: Station,
        reason: String,
        session: PortalSession,
        adminUids: List<String>
    ): Result<Int> {
        if (!session.canDeleteRecords) {
            return Result.failure(IllegalStateException("Admin permission required to clear station data."))
        }
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        return try {
            var count = 0
            val rpts = scopedQuery(db.collection("production_reports"), session, uid).get().await()
            for (doc in rpts.documents) {
                if (doc.getString("stationKey") == station.name) {
                    doc.reference.delete().await()
                    count++
                }
            }
            val shifts = scopedQuery(db.collection("saved_shifts"), session, uid).get().await()
            for (doc in shifts.documents) {
                if (doc.getString("stationKey") == station.name) {
                    doc.reference.delete().await()
                    count++
                }
            }
            val liveRef = db.collection("station_live").document(station.name)
            if (liveRef.get().await().exists()) {
                liveRef.delete().await()
                count++
            }
            writeAuditLog(
                action = "CLEAR_STATION_DATA",
                deletedRecord = "All records for station ${station.displayName}",
                reason = reason,
                recordCount = count,
                session = session,
                adminUids = adminUids
            )
            Result.success(count)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "station_live/${station.name}")
            Result.failure(IllegalStateException(friendlyFirestoreMessage(e, "Failed to clear station data.")))
        }
    }

    suspend fun clearAllData(
        reason: String,
        session: PortalSession,
        adminUids: List<String>
    ): Result<Int> {
        if (!session.canDeleteRecords) {
            return Result.failure(IllegalStateException("Admin permission required to clear all data."))
        }
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        return try {
            var count = 0
            val rpts = scopedQuery(db.collection("production_reports"), session, uid).get().await()
            for (doc in rpts.documents) {
                doc.reference.delete().await()
                count++
            }
            val shifts = scopedQuery(db.collection("saved_shifts"), session, uid).get().await()
            for (doc in shifts.documents) {
                doc.reference.delete().await()
                count++
            }
            for (stn in Station.entries) {
                val liveRef = db.collection("station_live").document(stn.name)
                if (liveRef.get().await().exists()) {
                    liveRef.delete().await()
                    count++
                }
            }
            writeAuditLog(
                action = "CLEAR_ALL_DATA",
                deletedRecord = "ALL production_reports, saved_shifts, and station_live records",
                reason = reason,
                recordCount = count,
                session = session,
                adminUids = adminUids
            )
            Result.success(count)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "production_reports")
            Result.failure(IllegalStateException(friendlyFirestoreMessage(e, "Failed to clear all production data.")))
        }
    }
}

