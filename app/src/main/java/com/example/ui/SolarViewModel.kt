package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.SolarRepository
import com.example.data.local.SolarDatabase
import com.example.data.preferences.AppPreferences
import com.example.data.remote.AccountStatus
import com.example.data.remote.AuditLogDoc
import com.example.data.remote.AuthAndAdminRepository
import com.example.data.remote.CloudProductionRepository
import com.example.data.remote.GlobalSettingsDoc
import com.example.data.remote.LiveSyncStatus
import com.example.data.remote.LoginRequestDoc
import com.example.data.remote.ManagedUserDoc
import com.example.data.remote.MemberDirectoryDoc
import com.example.data.remote.PortalSession
import com.example.data.remote.ProductionReportCloudDoc
import com.example.data.remote.StationLiveDoc
import com.example.data.remote.UserRole
import com.example.domain.SampleDataProvider
import com.example.domain.SolarCalculator
import com.example.model.HOURS_IN_SHIFT
import com.example.model.JsonBackupCodec
import com.example.model.SavedShiftEntry
import com.example.model.ShiftState
import com.example.model.Station
import com.example.model.StationSummaryMetrics
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class ConfirmDialogState(
    val message: String,
    val confirmLabel: String,
    val isDestructive: Boolean = true,
    val onConfirm: () -> Unit
)

data class SolarUiState(
    val session: PortalSession = PortalSession(),
    val shiftState: ShiftState = ShiftState(),
    val metrics: StationSummaryMetrics = SolarCalculator.computeMetrics(ShiftState()),
    val savedShifts: List<SavedShiftEntry> = emptyList(),
    val productionReports: List<ProductionReportCloudDoc> = emptyList(),
    val allStationsLive: Map<Station, StationLiveDoc> = emptyMap(),
    val memberDirectory: MemberDirectoryDoc = MemberDirectoryDoc(),
    val auditLogs: List<AuditLogDoc> = emptyList(),
    val liveSyncStatus: LiveSyncStatus = LiveSyncStatus.CONNECTING,
    val isDarkTheme: Boolean = true,
    val autoSaveLabel: String = "Auto-save active",
    val feedbackBanner: String = "",
    val confirmDialog: ConfirmDialogState? = null,
    val globalSettings: GlobalSettingsDoc = GlobalSettingsDoc(),
    val loginRequests: List<LoginRequestDoc> = emptyList(),
    val managedUsers: List<ManagedUserDoc> = emptyList()
)

class SolarViewModel(
    application: Application,
    private val session: PortalSession,
    private val authAdminRepo: AuthAndAdminRepository,
    private val cloudProdRepo: CloudProductionRepository
) : AndroidViewModel(application) {

    private val repository: SolarRepository
    private val _uiState = MutableStateFlow(SolarUiState(session = session))
    val uiState: StateFlow<SolarUiState> = _uiState.asStateFlow()

    private var stationObserverJob: Job? = null
    private var cloudSyncDebounceJob: Job? = null
    private var lastSyncedIsoSent: String = ""

    init {
        val db = SolarDatabase.getInstance(application)
        val prefs = AppPreferences(application)
        repository = SolarRepository(db.solarDao(), prefs)

        viewModelScope.launch {
            repository.isDarkThemeFlow.collect { dark ->
                _uiState.update { it.copy(isDarkTheme = dark) }
            }
        }

        // Observe non-PII approved member/admin directory for multi-user central sync
        viewModelScope.launch {
            authAdminRepo.observeMemberDirectory()
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                }
                .collect { directory ->
                    _uiState.update { it.copy(memberDirectory = directory) }
                }
        }

        // Observe global settings & default station targets (all 8 stations)
        viewModelScope.launch {
            authAdminRepo.observeGlobalSettings()
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                }
                .collect { settings ->
                    _uiState.update { it.copy(globalSettings = settings) }
                }
        }

        // Observe all 8 stations live board state in realtime
        viewModelScope.launch {
            cloudProdRepo.observeAllStationsLive()
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                }
                .collect { liveMap ->
                    _uiState.update { it.copy(allStationsLive = liveMap) }
                }
        }

        // Observe central production_reports in realtime with automatic polling fallback
        startProductionReportsRealtimeWithFallback()

        // Observe cloud saved shifts (with local Room fallback)
        viewModelScope.launch {
            cloudProdRepo.observeSavedShifts(session)
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    repository.savedShiftsFlow.collect { localList ->
                        _uiState.update { it.copy(savedShifts = localList) }
                    }
                }
                .collect { cloudList ->
                    _uiState.update { it.copy(savedShifts = cloudList) }
                }
        }

        // Master Admin: observe login requests & managed user directory
        if (session.canManageUsers) {
            viewModelScope.launch {
                authAdminRepo.observeLoginRequests()
                    .catch { error ->
                        val fsErr = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (fsErr == null && error is CancellationException) throw error
                    }
                    .collect { requests ->
                        _uiState.update { it.copy(loginRequests = requests) }
                    }
            }
            viewModelScope.launch {
                authAdminRepo.observeManagedUsers()
                    .catch { error ->
                        val fsErr = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (fsErr == null && error is CancellationException) throw error
                    }
                    .collect { users ->
                        _uiState.update { it.copy(managedUsers = users) }
                    }
            }
        }

        // Admin & Master Admin: observe immutable deletion audit logs
        if (session.canDeleteRecords) {
            viewModelScope.launch {
                cloudProdRepo.observeAuditLogs(session)
                    .catch { error ->
                        val fsErr = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (fsErr == null && error is CancellationException) throw error
                    }
                    .collect { logs ->
                        _uiState.update { it.copy(auditLogs = logs) }
                    }
            }
        }

        // Load initial active station & attach live listener
        viewModelScope.launch {
            val activeStation = repository.getActiveStation()
            val draft = repository.loadStationDraft(activeStation)
            val initial = applyDefaultTargetsIfEmpty(draft ?: ShiftState(station = activeStation))
            val metrics = SolarCalculator.computeMetrics(initial)
            _uiState.update {
                it.copy(
                    shiftState = initial,
                    metrics = metrics,
                    autoSaveLabel = if (draft != null) "Synced · Central DB" else "Live Cloud Sync"
                )
            }
            attachStationLiveObserver(activeStation)
        }
    }

    private fun startProductionReportsRealtimeWithFallback() {
        viewModelScope.launch {
            while (true) {
                var needsPollingFallback = false
                try {
                    cloudProdRepo.observeProductionReports(session).collect { reports ->
                        onCentralReportsReceived(reports, LiveSyncStatus.REALTIME)
                    }
                    delay(5_000L)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    needsPollingFallback = true
                }

                if (needsPollingFallback) {
                    _uiState.update { it.copy(liveSyncStatus = LiveSyncStatus.POLLING_FALLBACK) }
                    repeat(3) {
                        performOneShotCentralRefresh(LiveSyncStatus.POLLING_FALLBACK)
                        delay(12_000L)
                    }
                }
            }
        }
    }

    private suspend fun onCentralReportsReceived(
        reports: List<ProductionReportCloudDoc>,
        status: LiveSyncStatus
    ) {
        _uiState.update { it.copy(productionReports = reports, liveSyncStatus = status) }

        val cur = _uiState.value.shiftState
        val activeReportId = cur.effectiveReportId()
        val remoteDoc = reports.firstOrNull {
            it.effectiveReportId() == activeReportId ||
                (it.stationEnum() == cur.station && it.dateIso == cur.dateIso && it.shift == cur.shift)
        } ?: return

        if (cloudSyncDebounceJob?.isActive == true) return

        val remoteUpdatedIso = remoteDoc.updatedAtIso.ifBlank { remoteDoc.savedAtIso }
        if (remoteUpdatedIso.isNotBlank() &&
            remoteUpdatedIso != lastSyncedIsoSent &&
            remoteUpdatedIso != cur.updatedAtIso
        ) {
            val incomingState = remoteDoc.toShiftState()
            val metrics = SolarCalculator.computeMetrics(incomingState)
            repository.saveStationDraft(incomingState, metrics.hourlyDowntimesMin)
            _uiState.update { latest ->
                val curNow = latest.shiftState
                if (curNow.effectiveReportId() == remoteDoc.effectiveReportId()) {
                    latest.copy(
                        shiftState = incomingState,
                        metrics = metrics,
                        autoSaveLabel = "Live · ${remoteDoc.updatedByName.ifBlank { "Central DB" }}"
                    )
                } else {
                    latest
                }
            }
        } else if (
            cur.reportId != remoteDoc.effectiveReportId() ||
            cur.createdByName != remoteDoc.createdByName ||
            cur.editHistory.size != remoteDoc.editHistory.size
        ) {
            // Merge audit metadata cleanly without overwriting user input fields
            _uiState.update { latest ->
                val curNow = latest.shiftState
                if (curNow.effectiveReportId() == remoteDoc.effectiveReportId()) {
                    val merged = curNow.copy(
                        reportId = remoteDoc.effectiveReportId(),
                        createdByName = remoteDoc.createdByName.ifBlank { curNow.createdByName },
                        createdByUsername = remoteDoc.createdByUsername.ifBlank { curNow.createdByUsername },
                        createdAtIso = remoteDoc.createdAtIso.ifBlank { curNow.createdAtIso },
                        updatedByName = remoteDoc.updatedByName.ifBlank { curNow.updatedByName },
                        updatedByUsername = remoteDoc.updatedByUsername.ifBlank { curNow.updatedByUsername },
                        updatedAtIso = remoteDoc.updatedAtIso.ifBlank { curNow.updatedAtIso },
                        editHistory = remoteDoc.editHistory
                    )
                    latest.copy(shiftState = merged)
                } else {
                    latest
                }
            }
        }
    }

    private suspend fun performOneShotCentralRefresh(
        successStatus: LiveSyncStatus,
        showToast: Boolean = false
    ) {
        val reportsRes = cloudProdRepo.fetchProductionReportsOnce(session)
        val liveRes = cloudProdRepo.fetchAllStationsLiveOnce()

        reportsRes.onSuccess { list ->
            onCentralReportsReceived(list, successStatus)
        }
        liveRes.onSuccess { liveMap ->
            _uiState.update { it.copy(allStationsLive = liveMap) }
        }

        if (reportsRes.isFailure && liveRes.isFailure) {
            _uiState.update { it.copy(liveSyncStatus = LiveSyncStatus.OFFLINE) }
            if (showToast) {
                showFeedback("Could not reach central DB. Showing cached data.")
            }
        } else if (showToast) {
            showFeedback("Central production data refreshed.")
        }
    }

    fun refreshCentralDataNow() {
        viewModelScope.launch {
            val targetStatus = if (_uiState.value.liveSyncStatus == LiveSyncStatus.REALTIME) {
                LiveSyncStatus.REALTIME
            } else {
                LiveSyncStatus.POLLING_FALLBACK
            }
            performOneShotCentralRefresh(targetStatus, showToast = true)
        }
    }

    private fun attachStationLiveObserver(station: Station) {
        stationObserverJob?.cancel()
        stationObserverJob = viewModelScope.launch {
            cloudProdRepo.observeStationLive(station)
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                }
                .collectLatest { cloudDoc ->
                    if (cloudDoc == null || cloudDoc.savedAtIso == lastSyncedIsoSent) return@collectLatest
                    if (cloudSyncDebounceJob?.isActive == true) return@collectLatest

                    val cur = _uiState.value.shiftState
                    val sameScope = cur.station == station &&
                        ((cloudDoc.dateIso == cur.dateIso && cloudDoc.shift == cur.shift) ||
                            (cur.shift.isBlank() && !cur.hasAnyData()))
                    if (!sameScope) return@collectLatest

                    val incomingState = cloudDoc.toShiftState()
                    val metrics = SolarCalculator.computeMetrics(incomingState)
                    repository.saveStationDraft(incomingState, metrics.hourlyDowntimesMin)
                    _uiState.update { latest ->
                        if (latest.shiftState.station == station) {
                            latest.copy(
                                shiftState = incomingState,
                                metrics = metrics,
                                autoSaveLabel = "Live synced · ${cloudDoc.updatedByName.ifBlank { "Cloud" }}"
                            )
                        } else {
                            latest
                        }
                    }
                }
        }
    }

    private fun applyDefaultTargetsIfEmpty(state: ShiftState): ShiftState {
        val settings = _uiState.value.globalSettings
        val defaultTargets = settings.stationTargets[state.station.name].orEmpty()
        val shouldApplyTargets = state.targets.all { it.isBlank() } && defaultTargets.any { it.isNotBlank() }
        val nextTargets = if (shouldApplyTargets) {
            List(5) { idx -> defaultTargets.getOrElse(idx) { "" } }
        } else {
            state.targets
        }
        val nextPrice = if (state.cellPrice.isBlank() && settings.defaultCellPrice.isNotBlank() && state.station == Station.STRINGER) {
            settings.defaultCellPrice
        } else {
            state.cellPrice
        }
        return state.copy(targets = nextTargets, cellPrice = nextPrice)
    }

    fun toggleTheme() {
        val next = !_uiState.value.isDarkTheme
        viewModelScope.launch { repository.setDarkTheme(next) }
    }

    fun dismissFeedback() {
        _uiState.update { it.copy(feedbackBanner = "") }
    }

    fun dismissDialog() {
        _uiState.update { it.copy(confirmDialog = null) }
    }

    fun showFeedback(message: String) {
        _uiState.update { it.copy(feedbackBanner = message) }
    }

    private suspend fun flushStateToCentral(
        state: ShiftState,
        metrics: StationSummaryMetrics,
        editNote: String
    ) {
        if (!session.canEditProduction || !state.hasAnyData()) return
        cloudSyncDebounceJob?.cancel()
        repository.saveStationDraft(state, metrics.hourlyDowntimesMin)
        cloudProdRepo.saveStationLive(state, session)
        cloudProdRepo.upsertProductionReport(
            state = state,
            metrics = metrics,
            session = session,
            approvedMemberUids = approvedMemberUids(),
            editNote = editNote
        )
    }

    fun switchStation(station: Station) {
        if (station == _uiState.value.shiftState.station) return
        viewModelScope.launch {
            val current = _uiState.value.shiftState
            val currentMetrics = _uiState.value.metrics
            flushStateToCentral(current, currentMetrics, "Auto-save before station switch")
            repository.setActiveStation(station)

            val centralMatch = _uiState.value.productionReports.firstOrNull {
                it.stationEnum() == station && it.dateIso == current.dateIso && it.shift == current.shift
            }
            val liveMatch = _uiState.value.allStationsLive[station]?.takeIf {
                (it.dateIso == current.dateIso && it.shift == current.shift) ||
                    (current.shift.isBlank() && it.dateIso == current.dateIso)
            }
            val draftMatch = repository.loadStationDraft(station)?.takeIf {
                it.hasAnyData() && it.dateIso == current.dateIso &&
                    (it.shift == current.shift || current.shift.isBlank())
            }

            val loaded = when {
                centralMatch != null -> centralMatch.toShiftState()
                liveMatch != null -> liveMatch.toShiftState()
                draftMatch != null -> applyDefaultTargetsIfEmpty(draftMatch)
                else -> applyDefaultTargetsIfEmpty(
                    ShiftState(
                        station = station,
                        dateIso = current.dateIso.ifBlank { ShiftState.todayIso() },
                        shift = current.shift
                    )
                )
            }
            val metrics = SolarCalculator.computeMetrics(loaded)
            repository.saveStationDraft(loaded, metrics.hourlyDowntimesMin)
            _uiState.update {
                it.copy(
                    shiftState = loaded,
                    metrics = metrics,
                    feedbackBanner = "Station: ${station.displayName}",
                    autoSaveLabel = if (session.canEditProduction) "Live Sync Active" else "View-Only (${session.role.name})"
                )
            }
            attachStationLiveObserver(station)
        }
    }

    fun updateDateIso(newDateIso: String) {
        if (!requireEditPermission()) return
        val cur = _uiState.value.shiftState
        if (newDateIso == cur.dateIso) return

        viewModelScope.launch {
            val curMetrics = _uiState.value.metrics
            val hadData = cur.hasAnyData()
            flushStateToCentral(cur, curMetrics, "Preserved before date switch")

            val existing = _uiState.value.productionReports.firstOrNull {
                it.stationEnum() == cur.station && it.dateIso == newDateIso && it.shift == cur.shift
            }
            val nowIso = Instant.now().toString()
            val nextState = if (existing != null) {
                existing.toShiftState()
            } else {
                applyDefaultTargetsIfEmpty(
                    ShiftState(
                        station = cur.station,
                        dateIso = newDateIso,
                        shift = cur.shift,
                        savedAtIso = nowIso
                    )
                )
            }
            val nextMetrics = SolarCalculator.computeMetrics(nextState)
            repository.saveStationDraft(nextState, nextMetrics.hourlyDowntimesMin)
            lastSyncedIsoSent = nextState.updatedAtIso.ifBlank { nextState.savedAtIso }
            val dmy = JsonBackupCodec.isoToDmy(newDateIso)
            _uiState.update {
                it.copy(
                    shiftState = nextState,
                    metrics = nextMetrics,
                    autoSaveLabel = if (existing != null) "Loaded Central Report" else "Ready · $dmy",
                    feedbackBanner = when {
                        existing != null -> "Loaded existing central report for $dmy."
                        hadData -> "Date set to $dmy. Previous report preserved in Central DB."
                        else -> "Date set to $dmy."
                    }
                )
            }
        }
    }

    fun selectShift(newShift: String) {
        if (!requireEditPermission()) return
        val cur = _uiState.value.shiftState
        val prev = cur.shift
        if (newShift == prev) return

        viewModelScope.launch {
            val curMetrics = _uiState.value.metrics
            val hadData = cur.hasAnyData()

            if (prev.isNotBlank() && hadData) {
                flushStateToCentral(cur, curMetrics, "Preserved before shift switch")
                repository.archiveShift(cur)
            }

            val existing = _uiState.value.productionReports.firstOrNull {
                it.stationEnum() == cur.station && it.dateIso == cur.dateIso && it.shift == newShift
            }

            val nowIso = Instant.now().toString()
            val nextState: ShiftState
            val banner: String
            when {
                existing != null -> {
                    nextState = existing.toShiftState()
                    banner = "Loaded central report for Shift $newShift (prior data preserved)."
                }
                prev.isBlank() && hadData -> {
                    nextState = cur.copy(shift = newShift, savedAtIso = nowIso)
                    lastSyncedIsoSent = nowIso
                    cloudProdRepo.saveStationLive(nextState, session)
                    cloudProdRepo.upsertProductionReport(
                        state = nextState,
                        metrics = SolarCalculator.computeMetrics(nextState),
                        session = session,
                        approvedMemberUids = approvedMemberUids(),
                        editNote = "Assigned Shift $newShift"
                    )
                    banner = "Shift $newShift assigned and synced to Central DB."
                }
                else -> {
                    nextState = applyDefaultTargetsIfEmpty(
                        ShiftState(
                            station = cur.station,
                            dateIso = cur.dateIso,
                            shift = newShift,
                            savedAtIso = nowIso
                        )
                    )
                    lastSyncedIsoSent = nowIso
                    banner = (if (hadData) "Previous Shift $prev preserved in Central DB. " else "") +
                        "Started Shift $newShift."
                }
            }

            val nextMetrics = SolarCalculator.computeMetrics(nextState)
            repository.saveStationDraft(nextState, nextMetrics.hourlyDowntimesMin)
            _uiState.update {
                it.copy(
                    shiftState = nextState,
                    metrics = nextMetrics,
                    feedbackBanner = banner
                )
            }
        }
    }

    fun submitCurrentReportToCentral(editNote: String = "Manual Submit") {
        if (!requireEditPermission()) return
        viewModelScope.launch {
            val nowIso = Instant.now().toString()
            val cur = _uiState.value.shiftState.copy(savedAtIso = nowIso)
            val metrics = SolarCalculator.computeMetrics(cur)
            lastSyncedIsoSent = nowIso
            repository.saveStationDraft(cur, metrics.hourlyDowntimesMin)
            cloudProdRepo.saveStationLive(cur, session)
            val res = cloudProdRepo.upsertProductionReport(
                state = cur,
                metrics = metrics,
                session = session,
                approvedMemberUids = approvedMemberUids(),
                editNote = editNote
            )
            res.onSuccess { savedDoc ->
                val updatedState = cur.copy(
                    reportId = savedDoc.effectiveReportId(),
                    createdByName = savedDoc.createdByName,
                    createdByUsername = savedDoc.createdByUsername,
                    createdAtIso = savedDoc.createdAtIso,
                    updatedByName = savedDoc.updatedByName,
                    updatedByUsername = savedDoc.updatedByUsername,
                    updatedAtIso = savedDoc.updatedAtIso,
                    editHistory = savedDoc.editHistory
                )
                lastSyncedIsoSent = savedDoc.updatedAtIso.ifBlank { nowIso }
                _uiState.update {
                    it.copy(
                        shiftState = updatedState,
                        metrics = metrics,
                        autoSaveLabel = "Synced · ${savedDoc.effectiveReportId()}",
                        feedbackBanner = "Synced ${savedDoc.effectiveReportId()} to Central DB."
                    )
                }
            }.onFailure { err ->
                showFeedback(err.message ?: "Failed to sync report to Central DB.")
            }
        }
    }

    fun openCentralReport(doc: ProductionReportCloudDoc) {
        viewModelScope.launch {
            val cur = _uiState.value.shiftState
            val curMetrics = _uiState.value.metrics
            if (cur.effectiveReportId() != doc.effectiveReportId()) {
                flushStateToCentral(cur, curMetrics, "Auto-save before opening ${doc.effectiveReportId()}")
            }
            val loaded = doc.toShiftState()
            val metrics = SolarCalculator.computeMetrics(loaded)
            repository.setActiveStation(loaded.station)
            repository.saveStationDraft(loaded, metrics.hourlyDowntimesMin)
            lastSyncedIsoSent = loaded.updatedAtIso.ifBlank { loaded.savedAtIso }
            _uiState.update {
                it.copy(
                    shiftState = loaded,
                    metrics = metrics,
                    autoSaveLabel = "Central · ${doc.effectiveReportId()}",
                    feedbackBanner = "Opened ${doc.stationDisplayName} (${doc.effectiveReportId()})."
                )
            }
            attachStationLiveObserver(loaded.station)
        }
    }

    fun updateModuleInput(unitIndex: Int, hourIndex: Int, value: String) {
        if (!requireEditPermission()) return
        val sanitized = filterDigitsOnly(value)
        applyStateChange { state ->
            val updated = state.moduleInputs.mapIndexed { j, row ->
                if (j == unitIndex) row.mapIndexed { h, cell -> if (h == hourIndex) sanitized else cell } else row
            }
            state.copy(moduleInputs = updated)
        }
    }

    fun updateNgInput(unitIndex: Int, hourIndex: Int, value: String) {
        if (!requireEditPermission()) return
        val sanitized = filterDigitsOnly(value)
        applyStateChange { state ->
            val updated = state.ngInputs.mapIndexed { j, row ->
                if (j == unitIndex) row.mapIndexed { h, cell -> if (h == hourIndex) sanitized else cell } else row
            }
            state.copy(ngInputs = updated)
        }
    }

    fun updateCellPrice(value: String) {
        if (!requireEditPermission()) return
        applyStateChange { it.copy(cellPrice = filterDecimal(value)) }
    }

    fun updateExtraField(
        fReason: String? = null,
        fUnload: String? = null,
        fNextStop: String? = null,
        fDowntime: String? = null,
        fBuffer: String? = null,
        fBreak: String? = null,
        fPpNo: String? = null,
        fFgTotal: String? = null,
        fCuring: String? = null
    ) {
        if (!requireEditPermission()) return
        applyStateChange { state ->
            state.copy(
                fReason = fReason ?: state.fReason,
                fUnload = fUnload ?: state.fUnload,
                fNextStop = fNextStop ?: state.fNextStop,
                fDowntime = fDowntime ?: state.fDowntime,
                fBuffer = fBuffer ?: state.fBuffer,
                fBreak = fBreak ?: state.fBreak,
                fPpNo = fPpNo ?: state.fPpNo,
                fFgTotal = fFgTotal ?: state.fFgTotal,
                fCuring = fCuring ?: state.fCuring
            )
        }
    }

    fun setOrAppendReasonChip(chipText: String, append: Boolean) {
        if (!requireEditPermission()) return
        applyStateChange { state ->
            val next = if (!append) {
                chipText
            } else {
                val cur = state.fReason.trim()
                if (cur.isEmpty()) chipText else "$cur\n$chipText"
            }
            state.copy(fReason = next)
        }
    }

    fun updatePeriodIndex(periodIndex: Int) {
        if (!session.canEditProduction) {
            _uiState.update { cur ->
                val next = cur.shiftState.copy(selectedPeriodIndex = periodIndex.coerceIn(0, HOURS_IN_SHIFT))
                cur.copy(shiftState = next, metrics = SolarCalculator.computeMetrics(next))
            }
            return
        }
        applyStateChange { it.copy(selectedPeriodIndex = periodIndex.coerceIn(0, HOURS_IN_SHIFT)) }
    }

    fun updateTarget(unitIndex: Int, value: String) {
        if (!requireEditPermission()) return
        val sanitized = filterDecimal(value)
        applyStateChange { state ->
            val updated = state.targets.mapIndexed { j, v -> if (j == unitIndex) sanitized else v }
            state.copy(targets = updated)
        }
    }

    fun updateActualOverride(unitIndex: Int, value: String) {
        if (!requireEditPermission()) return
        val period = _uiState.value.shiftState.selectedPeriodIndex
        val nextVal: String? = if (value.isEmpty()) null else filterDecimal(value)
        applyStateChange { state ->
            val updated = state.actualOverrides.mapIndexed { r, row ->
                if (r == period) row.mapIndexed { j, v -> if (j == unitIndex) nextVal else v } else row
            }
            state.copy(actualOverrides = updated)
        }
    }

    fun updateDowntimeReason(unitIndex: Int, value: String) {
        if (!requireEditPermission()) return
        val clipped = value.take(80)
        val period = _uiState.value.shiftState.selectedPeriodIndex
        applyStateChange { state ->
            if (period == 0) {
                val updated = state.shiftReasons.mapIndexed { j, v -> if (j == unitIndex) clipped else v }
                state.copy(shiftReasons = updated)
            } else {
                val h = period - 1
                val updated = state.hourReasons.mapIndexed { idx, row ->
                    if (idx == h) row.mapIndexed { j, v -> if (j == unitIndex) clipped else v } else row
                }
                state.copy(hourReasons = updated)
            }
        }
    }

    fun updateHourOverallDowntimeOverride(value: String) {
        if (!requireEditPermission()) return
        val period = _uiState.value.shiftState.selectedPeriodIndex
        if (period == 0) return
        val h = period - 1
        val nextVal: String? = if (value.isEmpty()) null else filterDecimal(value)
        applyStateChange { state ->
            val updated = state.hourDowntimeOverrides.mapIndexed { idx, v -> if (idx == h) nextVal else v }
            state.copy(hourDowntimeOverrides = updated)
        }
    }

    fun requestLoadSample() {
        if (!requireEditPermission()) return
        if (!_uiState.value.globalSettings.allowSampleLoader) {
            showFeedback("Sample loader is disabled in App Settings.")
            return
        }
        val s = _uiState.value.shiftState.station
        _uiState.update {
            it.copy(
                confirmDialog = ConfirmDialogState(
                    message = "Load sample data for ${s.displayName}?",
                    confirmLabel = "LOAD SAMPLE",
                    isDestructive = false
                ) {
                    val sample = SampleDataProvider.sampleForStation(s)
                    applyStateChange { sample }
                    showFeedback("Sample data loaded and synced for ${s.displayName}.")
                }
            )
        }
    }

    fun requestSaveShift() {
        if (!requireEditPermission()) return
        val cur = _uiState.value.shiftState
        if (cur.dateIso.isBlank() || cur.shift.isBlank()) {
            showFeedback("Select Date and Shift before saving to Saved Shifts.")
            return
        }
        val dmy = JsonBackupCodec.isoToDmy(cur.dateIso)
        val dup = _uiState.value.savedShifts.any {
            it.dateDmy == dmy && it.shift == cur.shift && it.state.station == cur.station && it.tag.isBlank()
        }
        if (dup) {
            val label = "[${cur.station.displayName}] $dmy - Shift ${cur.shift}"
            _uiState.update {
                it.copy(
                    confirmDialog = ConfirmDialogState(
                        message = "A saved shift for $label already exists. Replace it?",
                        confirmLabel = "REPLACE",
                        isDestructive = false
                    ) {
                        performExplicitSave(replace = true)
                    }
                )
            }
        } else {
            performExplicitSave(replace = false)
        }
    }

    private fun performExplicitSave(replace: Boolean) {
        viewModelScope.launch {
            val state = _uiState.value.shiftState
            val metrics = SolarCalculator.computeMetrics(state)
            repository.saveExplicitShift(state, replace)
            cloudProdRepo.upsertProductionReport(
                state = state,
                metrics = metrics,
                session = session,
                approvedMemberUids = approvedMemberUids(),
                editNote = "Save Shift"
            )
            val cloudRes = cloudProdRepo.saveShiftToCloud(
                state = state,
                tag = "",
                session = session,
                approvedMemberUids = approvedMemberUids(),
                replaceExisting = replace
            )
            cloudRes.onSuccess { entry ->
                showFeedback("Saved ${entry.displayLabel()} to Central DB.")
            }.onFailure { err ->
                showFeedback(err.message ?: "Saved locally; cloud sync error.")
            }
        }
    }

    fun requestNewShift() {
        if (!requireEditPermission()) return
        val s = _uiState.value.shiftState.station
        _uiState.update {
            it.copy(
                confirmDialog = ConfirmDialogState(
                    message = "Start a new blank sheet for ${s.displayName}?\nYour current report remains saved in Central DB and 'Saved Shifts'.",
                    confirmLabel = "NEW SHIFT",
                    isDestructive = false
                ) {
                    archiveAndStartNewBlank("Backup")
                }
            )
        }
    }

    fun requestClearShift() {
        requestAdminClearActiveReport()
    }

    private fun archiveAndStartNewBlank(tag: String) {
        viewModelScope.launch {
            val cur = _uiState.value.shiftState
            val curMetrics = _uiState.value.metrics
            val hadData = cur.hasAnyData()
            if (hadData) {
                flushStateToCentral(cur, curMetrics, "Preserved ($tag)")
                repository.archiveShift(cur, tag)
                cloudProdRepo.saveShiftToCloud(
                    state = cur,
                    tag = tag,
                    session = session,
                    approvedMemberUids = approvedMemberUids(),
                    replaceExisting = false
                )
            }
            repository.deleteStationDraft(cur.station)
            val blank = applyDefaultTargetsIfEmpty(ShiftState(station = cur.station))
            val nowIso = Instant.now().toString()
            val blankWithTs = blank.copy(savedAtIso = nowIso)
            val metrics = SolarCalculator.computeMetrics(blankWithTs)
            repository.saveStationDraft(blankWithTs, metrics.hourlyDowntimesMin)
            lastSyncedIsoSent = nowIso
            cloudProdRepo.saveStationLive(blankWithTs, session)
            _uiState.update {
                it.copy(
                    shiftState = blankWithTs,
                    metrics = metrics,
                    autoSaveLabel = "Blank sheet (ready)",
                    feedbackBanner = if (hadData) {
                        "Previous ${cur.station.displayName} report preserved in Central DB."
                    } else {
                        "Started blank ${cur.station.displayName} sheet."
                    }
                )
            }
        }
    }

    fun requestLoadSavedShift(entry: SavedShiftEntry) {
        if (!requireEditPermission()) return
        _uiState.update {
            it.copy(
                confirmDialog = ConfirmDialogState(
                    message = "Load ${entry.displayLabel()}?",
                    confirmLabel = "LOAD",
                    isDestructive = false
                ) {
                    viewModelScope.launch {
                        val cur = _uiState.value.shiftState
                        val curMetrics = _uiState.value.metrics
                        if (cur.hasAnyData() &&
                            JsonBackupCodec.signature(cur) != JsonBackupCodec.signature(entry.state)
                        ) {
                            flushStateToCentral(cur, curMetrics, "Auto-backup before load")
                            repository.archiveShift(cur, "Auto-backup")
                            cloudProdRepo.saveShiftToCloud(
                                state = cur,
                                tag = "Auto-backup",
                                session = session,
                                approvedMemberUids = approvedMemberUids(),
                                replaceExisting = false
                            )
                        }
                        repository.setActiveStation(entry.state.station)
                        val nowIso = Instant.now().toString()
                        val loaded = entry.state.copy(savedAtIso = nowIso)
                        val metrics = SolarCalculator.computeMetrics(loaded)
                        repository.saveStationDraft(loaded, metrics.hourlyDowntimesMin)
                        lastSyncedIsoSent = nowIso
                        cloudProdRepo.saveStationLive(loaded, session)
                        _uiState.update {
                            it.copy(
                                shiftState = loaded,
                                metrics = metrics,
                                feedbackBanner = "Loaded ${entry.displayLabel()}."
                            )
                        }
                        attachStationLiveObserver(loaded.station)
                    }
                }
            )
        }
    }

    fun requestDeleteSavedShift(entry: SavedShiftEntry) {
        if (!requireDeletePermission()) return
        _uiState.update {
            it.copy(
                confirmDialog = ConfirmDialogState(
                    message = "Are you sure you want to permanently delete this data?\nSaved shift: ${entry.displayLabel()}",
                    confirmLabel = "DELETE",
                    isDestructive = true
                ) {
                    viewModelScope.launch {
                        val res = cloudProdRepo.deleteSelectedRecord(
                            isCentralReport = false,
                            docId = entry.id,
                            label = entry.displayLabel(),
                            reason = "Manual Saved Shift deletion",
                            session = session,
                            adminUids = adminUids()
                        )
                        res.onSuccess {
                            repository.deleteSavedShift(entry.id)
                            showFeedback("Saved shift permanently deleted (audit logged).")
                        }.onFailure { err ->
                            showFeedback(err.message ?: "Could not delete saved shift.")
                        }
                    }
                }
            )
        }
    }

    // --- ADMIN-ONLY DATA MANAGEMENT (MANUAL CLEAR ONLY + AUDIT LOG) ---

    fun requestAdminClearActiveReport() {
        if (!requireDeletePermission()) return
        val cur = _uiState.value.shiftState
        val reportId = cur.effectiveReportId()
        _uiState.update {
            it.copy(
                confirmDialog = ConfirmDialogState(
                    message = "Are you sure you want to permanently delete this data?\nReport: $reportId (${cur.station.displayName})",
                    confirmLabel = "DELETE DATA",
                    isDestructive = true
                ) {
                    viewModelScope.launch {
                        cloudProdRepo.clearSelectedReport(
                            reportId = reportId,
                            label = "${cur.station.displayName} · $reportId",
                            reason = "Admin cleared active report",
                            session = session,
                            adminUids = adminUids()
                        ).onSuccess {
                            resetStationWorkspaceIfMatching(station = cur.station, deletedReportId = reportId)
                            showFeedback("Report $reportId deleted and logged.")
                        }.onFailure { err ->
                            showFeedback(err.message ?: "Failed to clear active report.")
                        }
                    }
                }
            )
        }
    }

    fun requestAdminDeleteCentralReport(
        doc: ProductionReportCloudDoc,
        reason: String = "Manual deletion from Archive"
    ) {
        requestAdminClearSelectedReport(doc, reason)
    }

    fun requestAdminClearSelectedReport(doc: ProductionReportCloudDoc, reason: String) {
        if (!requireDeletePermission()) return
        val reportId = doc.effectiveReportId()
        val label = "${doc.stationDisplayName} · $reportId"
        _uiState.update {
            it.copy(
                confirmDialog = ConfirmDialogState(
                    message = "Are you sure you want to permanently delete this data?\nReport: $label",
                    confirmLabel = "DELETE REPORT",
                    isDestructive = true
                ) {
                    viewModelScope.launch {
                        cloudProdRepo.clearSelectedReport(
                            reportId = reportId,
                            label = label,
                            reason = reason.ifBlank { "Manual Clear Selected Report" },
                            session = session,
                            adminUids = adminUids()
                        ).onSuccess { count ->
                            resetStationWorkspaceIfMatching(
                                station = doc.stationEnum(),
                                deletedReportId = reportId
                            )
                            showFeedback("Cleared report ($count removed, audit logged).")
                        }.onFailure { err ->
                            showFeedback(err.message ?: "Failed to clear selected report.")
                        }
                    }
                }
            )
        }
    }

    fun requestAdminDeleteSelectedRecord(
        isCentralReport: Boolean,
        docId: String,
        label: String,
        reason: String
    ) {
        if (!requireDeletePermission()) return
        _uiState.update {
            it.copy(
                confirmDialog = ConfirmDialogState(
                    message = "Are you sure you want to permanently delete this data?\nRecord: $label",
                    confirmLabel = "DELETE RECORD",
                    isDestructive = true
                ) {
                    viewModelScope.launch {
                        cloudProdRepo.deleteSelectedRecord(
                            isCentralReport = isCentralReport,
                            docId = docId,
                            label = label,
                            reason = reason.ifBlank { "Manual Delete Selected Record" },
                            session = session,
                            adminUids = adminUids()
                        ).onSuccess { count ->
                            if (!isCentralReport) {
                                repository.deleteSavedShift(docId)
                            } else if (_uiState.value.shiftState.effectiveReportId() == docId) {
                                val stn = _uiState.value.shiftState.station
                                resetStationWorkspaceIfMatching(station = stn, deletedReportId = docId)
                            }
                            showFeedback("Deleted selected record ($count removed, audit logged).")
                        }.onFailure { err ->
                            showFeedback(err.message ?: "Failed to delete selected record.")
                        }
                    }
                }
            )
        }
    }

    fun requestAdminClearDateData(dateIso: String, reason: String) {
        if (!requireDeletePermission()) return
        val dmy = JsonBackupCodec.isoToDmy(dateIso)
        _uiState.update {
            it.copy(
                confirmDialog = ConfirmDialogState(
                    message = "Are you sure you want to permanently delete this data?\nAll stations and shifts on $dmy ($dateIso) will be deleted.",
                    confirmLabel = "CLEAR DATE",
                    isDestructive = true
                ) {
                    viewModelScope.launch {
                        cloudProdRepo.clearDateData(
                            dateIso = dateIso,
                            reason = reason.ifBlank { "Manual Clear Date Data ($dateIso)" },
                            session = session,
                            adminUids = adminUids()
                        ).onSuccess { count ->
                            if (_uiState.value.shiftState.dateIso == dateIso) {
                                resetWorkspaceToBlank(_uiState.value.shiftState.station)
                            }
                            showFeedback("Cleared $count record(s) for $dmy (audit logged).")
                        }.onFailure { err ->
                            showFeedback(err.message ?: "Failed to clear date data.")
                        }
                    }
                }
            )
        }
    }

    fun requestAdminClearShiftData(shift: String, dateIsoFilter: String, reason: String) {
        if (!requireDeletePermission()) return
        val scopeDesc = if (dateIsoFilter.isNotBlank()) {
            "Shift $shift on ${JsonBackupCodec.isoToDmy(dateIsoFilter)}"
        } else {
            "ALL dates for Shift $shift"
        }
        _uiState.update {
            it.copy(
                confirmDialog = ConfirmDialogState(
                    message = "Are you sure you want to permanently delete this data?\nScope: $scopeDesc",
                    confirmLabel = "CLEAR SHIFT",
                    isDestructive = true
                ) {
                    viewModelScope.launch {
                        cloudProdRepo.clearShiftData(
                            shift = shift,
                            dateIsoFilter = dateIsoFilter,
                            reason = reason.ifBlank { "Manual Clear Shift Data ($scopeDesc)" },
                            session = session,
                            adminUids = adminUids()
                        ).onSuccess { count ->
                            val cur = _uiState.value.shiftState
                            if (cur.shift.equals(shift, ignoreCase = true) &&
                                (dateIsoFilter.isBlank() || cur.dateIso == dateIsoFilter)
                            ) {
                                resetWorkspaceToBlank(cur.station)
                            }
                            showFeedback("Cleared $count record(s) for $scopeDesc (audit logged).")
                        }.onFailure { err ->
                            showFeedback(err.message ?: "Failed to clear shift data.")
                        }
                    }
                }
            )
        }
    }

    fun requestAdminClearStationData(station: Station, reason: String) {
        if (!requireDeletePermission()) return
        _uiState.update {
            it.copy(
                confirmDialog = ConfirmDialogState(
                    message = "Are you sure you want to permanently delete this data?\nAll reports and live boards for ${station.displayName} will be deleted.",
                    confirmLabel = "CLEAR STATION",
                    isDestructive = true
                ) {
                    viewModelScope.launch {
                        cloudProdRepo.clearStationData(
                            station = station,
                            reason = reason.ifBlank { "Manual Clear Station Data (${station.displayName})" },
                            session = session,
                            adminUids = adminUids()
                        ).onSuccess { count ->
                            repository.deleteStationDraft(station)
                            if (_uiState.value.shiftState.station == station) {
                                resetWorkspaceToBlank(station)
                            }
                            showFeedback("Cleared $count record(s) for ${station.displayName} (audit logged).")
                        }.onFailure { err ->
                            showFeedback(err.message ?: "Failed to clear station data.")
                        }
                    }
                }
            )
        }
    }

    fun requestAdminClearAllData(reason: String) {
        if (!requireDeletePermission()) return
        _uiState.update {
            it.copy(
                confirmDialog = ConfirmDialogState(
                    message = "Are you sure you want to permanently delete this data?\nThis will permanently remove ALL central reports, saved shifts, and live boards across all ${Station.entries.size} stations.",
                    confirmLabel = "CONTINUE",
                    isDestructive = true
                ) {
                    // Second mandatory confirmation for Clear All Data
                    _uiState.update { latest ->
                        latest.copy(
                            confirmDialog = ConfirmDialogState(
                                message = "SECOND CONFIRMATION REQUIRED:\nPermanently wipe ALL central production data in the database? This cannot be undone.",
                                confirmLabel = "PERMANENTLY DELETE ALL",
                                isDestructive = true
                            ) {
                                viewModelScope.launch {
                                    cloudProdRepo.clearAllData(
                                        reason = reason.ifBlank { "Manual Clear All Data" },
                                        session = session,
                                        adminUids = adminUids()
                                    ).onSuccess { count ->
                                        Station.entries.forEach { repository.deleteStationDraft(it) }
                                        resetWorkspaceToBlank(_uiState.value.shiftState.station)
                                        showFeedback("Cleared ALL $count central record(s) (audit logged).")
                                    }.onFailure { err ->
                                        showFeedback(err.message ?: "Failed to clear all data.")
                                    }
                                }
                            }
                        )
                    }
                }
            )
        }
    }

    private suspend fun resetStationWorkspaceIfMatching(station: Station, deletedReportId: String) {
        val cur = _uiState.value.shiftState
        if (cur.station == station && cur.effectiveReportId() == deletedReportId) {
            resetWorkspaceToBlank(station)
        }
    }

    private suspend fun resetWorkspaceToBlank(station: Station) {
        repository.deleteStationDraft(station)
        val blank = applyDefaultTargetsIfEmpty(ShiftState(station = station))
        val metrics = SolarCalculator.computeMetrics(blank)
        lastSyncedIsoSent = blank.savedAtIso
        repository.saveStationDraft(blank, metrics.hourlyDowntimesMin)
        _uiState.update {
            it.copy(
                shiftState = blank,
                metrics = metrics,
                autoSaveLabel = "Cleared by Admin"
            )
        }
    }

    suspend fun buildBackupJson(): String {
        return repository.buildFullBackupJson(_uiState.value.shiftState.station)
    }

    fun importBackupJson(raw: String) {
        if (!requireEditPermission()) return
        viewModelScope.launch {
            val result = repository.importFullBackupJson(raw)
            if (result.isSuccess) {
                val curStation = _uiState.value.shiftState.station
                val restored = repository.loadStationDraft(curStation) ?: _uiState.value.shiftState
                val metrics = SolarCalculator.computeMetrics(restored)
                cloudProdRepo.saveStationLive(restored, session)
                if (restored.hasAnyData()) {
                    cloudProdRepo.upsertProductionReport(
                        state = restored,
                        metrics = metrics,
                        session = session,
                        approvedMemberUids = approvedMemberUids(),
                        editNote = "JSON Backup Restore"
                    )
                }
                _uiState.update {
                    it.copy(
                        shiftState = restored,
                        metrics = metrics,
                        feedbackBanner = "Backup JSON restored and synced!"
                    )
                }
            } else {
                showFeedback("Invalid backup JSON file.")
            }
        }
    }

    // --- MASTER ADMIN & ADMIN MANAGEMENT ACTIONS ---

    fun approveLoginRequest(req: LoginRequestDoc, role: UserRole) {
        if (!session.canManageUsers) return
        viewModelScope.launch {
            authAdminRepo.approveLoginRequest(req, role, req.adminNote)
                .onSuccess { showFeedback("Approved ${req.employeeName} as ${role.name}.") }
                .onFailure { err -> showFeedback(err.message ?: "Failed to approve request.") }
        }
    }

    fun rejectLoginRequest(req: LoginRequestDoc, note: String) {
        if (!session.canManageUsers) return
        viewModelScope.launch {
            authAdminRepo.rejectLoginRequest(req, note)
                .onSuccess { showFeedback("Rejected request for ${req.employeeName}.") }
                .onFailure { err -> showFeedback(err.message ?: "Failed to reject request.") }
        }
    }

    fun editLoginRequest(
        requesterUid: String,
        employeeName: String,
        employeeId: String,
        department: String,
        designation: String,
        mobileNumber: String,
        username: String,
        role: UserRole,
        adminNote: String
    ) {
        if (!session.canManageUsers) return
        viewModelScope.launch {
            authAdminRepo.editLoginRequest(
                requesterUid, employeeName, employeeId, department, designation, mobileNumber, username, role, adminNote
            ).onSuccess { showFeedback("Request details updated.") }
                .onFailure { err -> showFeedback(err.message ?: "Failed to update request.") }
        }
    }

    fun updateManagedUser(
        uid: String,
        employeeName: String,
        employeeId: String,
        department: String,
        designation: String,
        mobileNumber: String,
        username: String,
        role: UserRole,
        enabled: Boolean
    ) {
        if (!session.canManageUsers) return
        viewModelScope.launch {
            authAdminRepo.updateManagedUser(uid, employeeName, employeeId, department, designation, mobileNumber, username, role, enabled)
                .onSuccess { showFeedback("Updated user @$username (${role.name}).") }
                .onFailure { err -> showFeedback(err.message ?: "Failed to update user.") }
        }
    }

    fun toggleUserEnabled(user: ManagedUserDoc, enabled: Boolean) {
        if (!session.canManageUsers) return
        viewModelScope.launch {
            authAdminRepo.updateManagedUser(
                uid = user.uid,
                employeeName = user.employeeName,
                employeeId = user.employeeId,
                department = user.department,
                designation = user.designation,
                mobileNumber = user.mobileNumber,
                username = user.username,
                role = UserRole.fromRaw(user.role),
                enabled = enabled
            ).onSuccess {
                showFeedback(if (enabled) "Enabled @${user.username}." else "Disabled @${user.username}.")
            }.onFailure { err ->
                showFeedback(err.message ?: "Failed to change user status.")
            }
        }
    }

    fun resetManagedUserPassword(uid: String, newPassword: String) {
        if (!session.canManageUsers) return
        viewModelScope.launch {
            authAdminRepo.resetManagedUserPassword(uid, newPassword)
                .onSuccess { showFeedback("User password updated successfully.") }
                .onFailure { err -> showFeedback(err.message ?: "Failed to update password.") }
        }
    }

    fun requestDeleteUser(user: ManagedUserDoc) {
        if (!session.canManageUsers) return
        _uiState.update {
            it.copy(
                confirmDialog = ConfirmDialogState(
                    message = "Permanently delete user ${user.employeeName} (@${user.username})?",
                    confirmLabel = "DELETE USER",
                    isDestructive = true
                ) {
                    viewModelScope.launch {
                        authAdminRepo.deleteManagedUser(user.uid)
                            .onSuccess { showFeedback("Deleted user @${user.username}.") }
                            .onFailure { err -> showFeedback(err.message ?: "Failed to delete user.") }
                    }
                }
            )
        }
    }

    fun saveStationTargets(stationTargets: Map<String, List<String>>) {
        if (!session.canManageSettings) return
        val curSettings = _uiState.value.globalSettings
        viewModelScope.launch {
            authAdminRepo.saveGlobalSettings(
                plantName = curSettings.plantName,
                defaultCellPrice = curSettings.defaultCellPrice,
                allowSampleLoader = curSettings.allowSampleLoader,
                stationTargets = stationTargets
            ).onSuccess {
                val curStation = _uiState.value.shiftState.station
                val newStationTargets = stationTargets[curStation.name].orEmpty()
                if (newStationTargets.isNotEmpty() && _uiState.value.shiftState.targets.all { it.isBlank() }) {
                    applyStateChange { st ->
                        st.copy(targets = List(5) { idx -> newStationTargets.getOrElse(idx) { "" } })
                    }
                }
                showFeedback("Station targets saved.")
            }.onFailure { err ->
                showFeedback(err.message ?: "Failed to save station targets.")
            }
        }
    }

    fun saveAppSettings(plantName: String, defaultCellPrice: String, allowSampleLoader: Boolean) {
        if (!session.canManageSettings) return
        val curSettings = _uiState.value.globalSettings
        viewModelScope.launch {
            authAdminRepo.saveGlobalSettings(
                plantName = plantName,
                defaultCellPrice = defaultCellPrice,
                allowSampleLoader = allowSampleLoader,
                stationTargets = curSettings.stationTargets
            ).onSuccess { showFeedback("Application settings saved.") }
                .onFailure { err -> showFeedback(err.message ?: "Failed to save settings.") }
        }
    }

    fun updateMasterAdminPassword(currentPassword: String, newPassword: String) {
        if (!session.canManageUsers) return
        viewModelScope.launch {
            authAdminRepo.updateMasterAdminPassword(currentPassword, newPassword)
                .onSuccess { showFeedback("Master Admin password updated.") }
                .onFailure { err -> showFeedback(err.message ?: "Failed to update password.") }
        }
    }

    private fun approvedMemberUids(): List<String> =
        (_uiState.value.memberDirectory.memberUids +
            _uiState.value.managedUsers
                .filter { it.enabled && it.status == AccountStatus.APPROVED.name }
                .map { it.uid } +
            session.firebaseUid)
            .filter { it.isNotBlank() }
            .distinct()
            .take(50)

    private fun adminUids(): List<String> =
        (_uiState.value.memberDirectory.adminUids +
            _uiState.value.managedUsers
                .filter { it.enabled && (it.role == UserRole.ADMIN.name || it.role == UserRole.MASTER_ADMIN.name) }
                .map { it.uid } +
            session.firebaseUid)
            .filter { it.isNotBlank() }
            .distinct()
            .take(20)

    private fun requireEditPermission(): Boolean {
        if (session.canEditProduction) return true
        showFeedback("Read-only access (${session.role.name} role). Contact Admin to edit.")
        return false
    }

    private fun requireDeletePermission(): Boolean {
        if (session.canDeleteRecords) return true
        showFeedback("Admin permission required to delete database records.")
        return false
    }

    private fun applyStateChange(transform: (ShiftState) -> ShiftState) {
        val nowIso = Instant.now().toString()
        val nextState = transform(_uiState.value.shiftState).copy(
            savedAtIso = nowIso,
            updatedByName = session.employeeName.ifBlank { session.portalUsername },
            updatedByUsername = session.portalUsername,
            updatedAtIso = nowIso
        )
        val nextMetrics = SolarCalculator.computeMetrics(nextState)
        val timeLabel = DateTimeFormatter.ofPattern("hh:mm:ss a")
            .format(Instant.now().atZone(ZoneId.systemDefault()))
        lastSyncedIsoSent = nowIso
        _uiState.update {
            it.copy(
                shiftState = nextState,
                metrics = nextMetrics,
                autoSaveLabel = "Synced · $timeLabel"
            )
        }
        viewModelScope.launch {
            repository.saveStationDraft(nextState, nextMetrics.hourlyDowntimesMin)
        }
        cloudSyncDebounceJob?.cancel()
        cloudSyncDebounceJob = viewModelScope.launch {
            delay(450L)
            cloudProdRepo.saveStationLive(nextState, session)
            if (nextState.hasAnyData()) {
                val res = cloudProdRepo.upsertProductionReport(
                    state = nextState,
                    metrics = nextMetrics,
                    session = session,
                    approvedMemberUids = approvedMemberUids(),
                    editNote = "Live auto-sync"
                )
                res.onSuccess { savedDoc ->
                    lastSyncedIsoSent = savedDoc.updatedAtIso.ifBlank { nowIso }
                    _uiState.update { cur ->
                        if (cur.shiftState.effectiveReportId() == savedDoc.effectiveReportId()) {
                            cur.copy(
                                shiftState = cur.shiftState.copy(
                                    reportId = savedDoc.effectiveReportId(),
                                    createdByName = savedDoc.createdByName,
                                    createdByUsername = savedDoc.createdByUsername,
                                    createdAtIso = savedDoc.createdAtIso,
                                    updatedByName = savedDoc.updatedByName,
                                    updatedByUsername = savedDoc.updatedByUsername,
                                    updatedAtIso = savedDoc.updatedAtIso,
                                    editHistory = savedDoc.editHistory
                                )
                            )
                        } else {
                            cur
                        }
                    }
                }
            }
        }
    }

    private fun filterDigitsOnly(raw: String): String =
        raw.filter { it.isDigit() }

    private fun filterDecimal(raw: String): String {
        var dotSeen = false
        val sb = StringBuilder()
        for (ch in raw) {
            if (ch.isDigit()) {
                sb.append(ch)
            } else if (ch == '.' && !dotSeen) {
                dotSeen = true
                sb.append(ch)
            }
        }
        return sb.toString()
    }
}
