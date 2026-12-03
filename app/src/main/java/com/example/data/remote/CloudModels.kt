package com.example.data.remote

import androidx.annotation.Keep
import com.example.model.HOURS_IN_SHIFT
import com.example.model.SavedShiftEntry
import com.example.model.ShiftState
import com.example.model.Station
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

const val MASTER_ADMIN_USER_ID = "SHPV-001"
const val BOOTSTRAP_MASTER_EMAIL = "rohitjayam1@gmail.com"

enum class UserRole(val label: String) {
    MASTER_ADMIN("Master Admin"),
    ADMIN("Admin"),
    EDITOR("Editor"),
    VIEWER("Viewer");

    companion object {
        fun fromRaw(raw: String?): UserRole =
            entries.firstOrNull { it.name == raw } ?: VIEWER

        val requestableRoles = listOf(VIEWER, EDITOR, ADMIN)
    }
}

enum class RequestStatus(val label: String) {
    PENDING("Pending"),
    APPROVED("Approved"),
    REJECTED("Rejected");

    companion object {
        fun fromRaw(raw: String?): RequestStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

enum class AccountStatus(val label: String) {
    APPROVED("Approved"),
    DISABLED("Disabled"),
    REJECTED("Rejected");

    companion object {
        fun fromRaw(raw: String?): AccountStatus =
            entries.firstOrNull { it.name == raw } ?: DISABLED
    }
}

@Keep
data class PortalSession(
    val firebaseUid: String = "",
    val firebaseEmail: String = "",
    val portalUsername: String = "",
    val employeeName: String = "",
    val employeeId: String = "",
    val department: String = "",
    val designation: String = "",
    val role: UserRole = UserRole.VIEWER
) {
    val canEditProduction: Boolean
        get() = role == UserRole.MASTER_ADMIN || role == UserRole.ADMIN || role == UserRole.EDITOR

    val canManageSettings: Boolean
        get() = role == UserRole.MASTER_ADMIN || role == UserRole.ADMIN

    val canManageUsers: Boolean
        get() = role == UserRole.MASTER_ADMIN

    val canDeleteRecords: Boolean
        get() = role == UserRole.MASTER_ADMIN || role == UserRole.ADMIN

    val canDeleteAnyShift: Boolean
        get() = canDeleteRecords
}

enum class LiveSyncStatus(val label: String) {
    CONNECTING("Connecting live sync..."),
    REALTIME("Live Realtime Sync"),
    POLLING_FALLBACK("Auto-Refresh Fallback"),
    OFFLINE("Offline (Cached)")
}

@Keep
@IgnoreExtraProperties
data class MemberDirectoryDoc(
    val memberUids: List<String> = emptyList(),
    val adminUids: List<String> = emptyList(),
    val updatedByUid: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MasterAdminConfigDoc(
    val userId: String = MASTER_ADMIN_USER_ID,
    val passwordHash: String = "",
    val passwordSalt: String = "",
    val ownerUid: String = "",
    val ownerEmail: String = "",
    @ServerTimestamp val claimedAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class GlobalSettingsDoc(
    val plantName: String = "SWELECT SHPV Plant",
    val defaultCellPrice: String = "",
    val allowSampleLoader: Boolean = true,
    val stationTargets: Map<String, List<String>> = emptyMap(),
    val updatedByUid: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class LoginRequestDoc(
    val requesterUid: String = "",
    val requesterEmail: String = "",
    val employeeName: String = "",
    val employeeId: String = "",
    val department: String = "",
    val designation: String = "",
    val mobileNumber: String = "",
    val username: String = "",
    val passwordHash: String = "",
    val passwordSalt: String = "",
    val requestedRole: String = UserRole.VIEWER.name,
    val reasonMessage: String = "",
    val status: String = RequestStatus.PENDING.name,
    val adminNote: String = "",
    val passwordResetRequested: Boolean = false,
    @ServerTimestamp val requestedAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ManagedUserDoc(
    val uid: String = "",
    val employeeName: String = "",
    val employeeId: String = "",
    val department: String = "",
    val designation: String = "",
    val mobileNumber: String = "",
    val username: String = "",
    val email: String = "",
    val passwordHash: String = "",
    val passwordSalt: String = "",
    val role: String = UserRole.VIEWER.name,
    val status: String = AccountStatus.APPROVED.name,
    val enabled: Boolean = true,
    val masterAdmin: Boolean = false,
    val passwordResetRequested: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StationLiveDoc(
    val stationKey: String = Station.STRINGER.name,
    val dateIso: String = "",
    val shift: String = "",
    val moduleInputsFlat: List<String> = emptyList(),
    val ngInputsFlat: List<String> = emptyList(),
    val targets: List<String> = emptyList(),
    val selectedPeriodIndex: Int = 0,
    val actualOverridesFlat: List<String> = emptyList(),
    val hourDowntimeOverrides: List<String> = emptyList(),
    val hourReasonsFlat: List<String> = emptyList(),
    val shiftReasons: List<String> = emptyList(),
    val cellPrice: String = "",
    val fReason: String = "",
    val fUnload: String = "",
    val fNextStop: String = "",
    val fDowntime: String = "",
    val fBuffer: String = "",
    val fBreak: String = "",
    val fPpNo: String = "",
    val fFgTotal: String = "",
    val fCuring: String = "",
    val savedAtIso: String = "",
    val updatedByUid: String = "",
    val updatedByName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun stationEnum(): Station = Station.entries.firstOrNull { it.name == stationKey } ?: Station.STRINGER

    fun toShiftState(): ShiftState {
        val stn = stationEnum()
        return ShiftState(
            station = stn,
            dateIso = dateIso.ifBlank { ShiftState.todayIso() },
            shift = shift,
            moduleInputs = unflatten5x8(moduleInputsFlat),
            ngInputs = unflatten5x8(ngInputsFlat),
            targets = List(5) { idx -> targets.getOrElse(idx) { "" } },
            selectedPeriodIndex = selectedPeriodIndex.coerceIn(0, HOURS_IN_SHIFT),
            actualOverrides = unflatten9x5Nullable(actualOverridesFlat),
            hourDowntimeOverrides = List(HOURS_IN_SHIFT) { idx ->
                hourDowntimeOverrides.getOrNull(idx)?.takeIf { it.isNotEmpty() }
            },
            hourReasons = unflatten8x5(hourReasonsFlat),
            shiftReasons = List(5) { idx -> shiftReasons.getOrElse(idx) { "" } },
            cellPrice = cellPrice,
            fReason = fReason,
            fUnload = fUnload,
            fNextStop = fNextStop,
            fDowntime = fDowntime,
            fBuffer = fBuffer,
            fBreak = fBreak,
            fPpNo = fPpNo,
            fFgTotal = fFgTotal,
            fCuring = fCuring,
            savedAtIso = savedAtIso,
            reportId = Station.buildReportId(stn, dateIso, shift),
            updatedByName = updatedByName,
            updatedAtIso = savedAtIso
        )
    }
}

@Keep
@IgnoreExtraProperties
data class ProductionReportCloudDoc(
    val reportId: String = "",
    val stationKey: String = Station.STRINGER.name,
    val stationDisplayName: String = Station.STRINGER.displayName,
    val machineSummary: String = "",
    val dateDmy: String = "",
    val dateIso: String = "",
    val shift: String = "",
    val moduleInputsFlat: List<String> = emptyList(),
    val ngInputsFlat: List<String> = emptyList(),
    val targets: List<String> = emptyList(),
    val selectedPeriodIndex: Int = 0,
    val actualOverridesFlat: List<String> = emptyList(),
    val hourDowntimeOverrides: List<String> = emptyList(),
    val hourReasonsFlat: List<String> = emptyList(),
    val shiftReasons: List<String> = emptyList(),
    val cellPrice: String = "",
    val fReason: String = "",
    val fUnload: String = "",
    val fNextStop: String = "",
    val fDowntime: String = "",
    val fBuffer: String = "",
    val fBreak: String = "",
    val fPpNo: String = "",
    val fFgTotal: String = "",
    val fCuring: String = "",
    val totalOutput: Int = 0,
    val totalDowntimeMin: Double = 0.0,
    val activeHoursCount: Int = 0,
    val savedAtIso: String = "",
    val createdByUid: String = "",
    val createdByName: String = "",
    val createdByUsername: String = "",
    val createdAtIso: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    val updatedByUid: String = "",
    val updatedByName: String = "",
    val updatedByUsername: String = "",
    val updatedAtIso: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null,
    val editHistory: List<String> = emptyList(),
    val memberUids: List<String> = emptyList()
) {
    fun stationEnum(): Station = Station.entries.firstOrNull { it.name == stationKey } ?: Station.STRINGER

    fun effectiveReportId(): String =
        reportId.ifBlank { Station.buildReportId(stationEnum(), dateIso, shift) }

    fun toShiftState(): ShiftState {
        val stn = stationEnum()
        return ShiftState(
            station = stn,
            dateIso = dateIso.ifBlank { ShiftState.todayIso() },
            shift = shift,
            moduleInputs = unflatten5x8(moduleInputsFlat),
            ngInputs = unflatten5x8(ngInputsFlat),
            targets = List(5) { idx -> targets.getOrElse(idx) { "" } },
            selectedPeriodIndex = selectedPeriodIndex.coerceIn(0, HOURS_IN_SHIFT),
            actualOverrides = unflatten9x5Nullable(actualOverridesFlat),
            hourDowntimeOverrides = List(HOURS_IN_SHIFT) { idx ->
                hourDowntimeOverrides.getOrNull(idx)?.takeIf { it.isNotEmpty() }
            },
            hourReasons = unflatten8x5(hourReasonsFlat),
            shiftReasons = List(5) { idx -> shiftReasons.getOrElse(idx) { "" } },
            cellPrice = cellPrice,
            fReason = fReason,
            fUnload = fUnload,
            fNextStop = fNextStop,
            fDowntime = fDowntime,
            fBuffer = fBuffer,
            fBreak = fBreak,
            fPpNo = fPpNo,
            fFgTotal = fFgTotal,
            fCuring = fCuring,
            savedAtIso = savedAtIso.ifBlank { updatedAtIso },
            reportId = effectiveReportId(),
            createdByName = createdByName,
            createdByUsername = createdByUsername,
            createdAtIso = createdAtIso,
            updatedByName = updatedByName,
            updatedByUsername = updatedByUsername,
            updatedAtIso = updatedAtIso,
            editHistory = editHistory
        )
    }
}

@Keep
@IgnoreExtraProperties
data class AuditLogDoc(
    @DocumentId val id: String = "",
    val action: String = "",
    val deletedByUid: String = "",
    val deletedByName: String = "",
    val deletedByUsername: String = "",
    val deletedAtIso: String = "",
    @ServerTimestamp val deletedAt: Timestamp? = null,
    val deletedRecord: String = "",
    val reason: String = "",
    val recordCount: Int = 0,
    val adminUids: List<String> = emptyList()
)

@Keep
@IgnoreExtraProperties
data class SavedShiftCloudDoc(
    @DocumentId val id: String = "",
    val stationKey: String = Station.STRINGER.name,
    val dateDmy: String = "",
    val dateIso: String = "",
    val shift: String = "",
    val tag: String = "",
    val savedAtIso: String = "",
    val moduleInputsFlat: List<String> = emptyList(),
    val ngInputsFlat: List<String> = emptyList(),
    val targets: List<String> = emptyList(),
    val selectedPeriodIndex: Int = 0,
    val actualOverridesFlat: List<String> = emptyList(),
    val hourDowntimeOverrides: List<String> = emptyList(),
    val hourReasonsFlat: List<String> = emptyList(),
    val shiftReasons: List<String> = emptyList(),
    val cellPrice: String = "",
    val fReason: String = "",
    val fUnload: String = "",
    val fNextStop: String = "",
    val fDowntime: String = "",
    val fBuffer: String = "",
    val fBreak: String = "",
    val fPpNo: String = "",
    val fFgTotal: String = "",
    val fCuring: String = "",
    val createdByUid: String = "",
    val createdByName: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toSavedShiftEntry(): SavedShiftEntry {
        val stn = Station.entries.firstOrNull { it.name == stationKey } ?: Station.STRINGER
        val state = ShiftState(
            station = stn,
            dateIso = dateIso.ifBlank { ShiftState.todayIso() },
            shift = shift,
            moduleInputs = unflatten5x8(moduleInputsFlat),
            ngInputs = unflatten5x8(ngInputsFlat),
            targets = List(5) { idx -> targets.getOrElse(idx) { "" } },
            selectedPeriodIndex = selectedPeriodIndex.coerceIn(0, HOURS_IN_SHIFT),
            actualOverrides = unflatten9x5Nullable(actualOverridesFlat),
            hourDowntimeOverrides = List(HOURS_IN_SHIFT) { idx ->
                hourDowntimeOverrides.getOrNull(idx)?.takeIf { it.isNotEmpty() }
            },
            hourReasons = unflatten8x5(hourReasonsFlat),
            shiftReasons = List(5) { idx -> shiftReasons.getOrElse(idx) { "" } },
            cellPrice = cellPrice,
            fReason = fReason,
            fUnload = fUnload,
            fNextStop = fNextStop,
            fDowntime = fDowntime,
            fBuffer = fBuffer,
            fBreak = fBreak,
            fPpNo = fPpNo,
            fFgTotal = fFgTotal,
            fCuring = fCuring,
            savedAtIso = savedAtIso,
            reportId = Station.buildReportId(stn, dateIso, shift),
            createdByName = createdByName
        )
        return SavedShiftEntry(
            id = id,
            dateDmy = dateDmy,
            shift = shift,
            tag = tag,
            savedAtIso = savedAtIso,
            state = state
        )
    }
}

fun flatten5x8(matrix: List<List<String>>): List<String> =
    List(40) { flatIdx ->
        val r = flatIdx / HOURS_IN_SHIFT
        val c = flatIdx % HOURS_IN_SHIFT
        matrix.getOrNull(r)?.getOrNull(c) ?: ""
    }

fun unflatten5x8(flat: List<String>): List<List<String>> =
    List(5) { r ->
        List(HOURS_IN_SHIFT) { c ->
            flat.getOrElse(r * HOURS_IN_SHIFT + c) { "" }
        }
    }

fun flatten9x5Nullable(matrix: List<List<String?>>): List<String> =
    List(45) { flatIdx ->
        val r = flatIdx / 5
        val c = flatIdx % 5
        matrix.getOrNull(r)?.getOrNull(c) ?: ""
    }

fun unflatten9x5Nullable(flat: List<String>): List<List<String?>> =
    List(HOURS_IN_SHIFT + 1) { r ->
        List(5) { c ->
            flat.getOrNull(r * 5 + c)?.takeIf { it.isNotEmpty() }
        }
    }

fun flatten8x5(matrix: List<List<String>>): List<String> =
    List(40) { flatIdx ->
        val r = flatIdx / 5
        val c = flatIdx % 5
        matrix.getOrNull(r)?.getOrNull(c) ?: ""
    }

fun unflatten8x5(flat: List<String>): List<List<String>> =
    List(HOURS_IN_SHIFT) { r ->
        List(5) { c ->
            flat.getOrElse(r * 5 + c) { "" }
        }
    }

fun List<String?>.toNonNullFlat8(): List<String> =
    List(HOURS_IN_SHIFT) { idx -> this.getOrNull(idx) ?: "" }
