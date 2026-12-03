package com.example.model

import java.time.LocalDate
import java.time.format.DateTimeFormatter

const val HOURS_IN_SHIFT = 8
const val STRINGS_PER_MODULE = 12
val HOUR_ORDINALS = listOf("1st", "2nd", "3rd", "4th", "5th", "6th", "7th", "8th")

enum class Station(
    val displayName: String,
    val unitCount: Int,
    val unitNames: List<String>,
    val shortLabel: String
) {
    STRINGER(
        displayName = "Stringer & Bussing",
        unitCount = 3,
        unitNames = listOf("M/C-01", "M/C-02", "M/C-03"),
        shortLabel = "Stringer"
    ),
    LAMINATOR(
        displayName = "Laminator",
        unitCount = 5,
        unitNames = listOf("Lam 1", "Lam 2", "Lam 3", "Lam 4", "Lam 5"),
        shortLabel = "Laminator"
    ),
    GLASS_LOADING_1(
        displayName = "1 – Glass Loading",
        unitCount = 1,
        unitNames = listOf("1 – Glass Loading"),
        shortLabel = "1 – Glass"
    ),
    GLASS_LOADING_2(
        displayName = "2nd Glass loading",
        unitCount = 1,
        unitNames = listOf("2nd Glass loading"),
        shortLabel = "2nd Glass"
    ),
    VISUAL_INSPECTION(
        displayName = "360° Visual inspection",
        unitCount = 1,
        unitNames = listOf("360° Visual inspection"),
        shortLabel = "360° Visual"
    ),
    TESTING(
        displayName = "Testing",
        unitCount = 1,
        unitNames = listOf("Testing"),
        shortLabel = "Testing"
    ),
    AUTO_FRAMING(
        displayName = "Auto framing",
        unitCount = 2,
        unitNames = listOf("M/C-01", "M/C-02"),
        shortLabel = "Auto Framing"
    ),
    FG_CREDIT(
        displayName = "FG CREDIT",
        unitCount = 1,
        unitNames = listOf("FG CREDIT"),
        shortLabel = "FG Credit"
    );

    companion object {
        fun fromDisplayName(name: String?): Station {
            return entries.firstOrNull { it.displayName.equals(name, ignoreCase = true) } ?: STRINGER
        }

        fun buildReportId(station: Station, dateIso: String, shift: String): String {
            val dateClean = dateIso.ifBlank { ShiftState.todayIso() }
                .replace(Regex("""[^0-9]"""), "")
                .ifBlank { "NODATE" }
            val shiftClean = shift.trim().uppercase()
                .takeIf { it in listOf("A", "B", "C") }
                ?: "UNASSIGNED"
            return "RPT_${station.name}_${dateClean}_$shiftClean"
        }
    }
}

data class ShiftState(
    val station: Station = Station.STRINGER,
    val dateIso: String = todayIso(),
    val shift: String = "",
    val moduleInputs: List<List<String>> = emptyMatrix(5, HOURS_IN_SHIFT),
    val ngInputs: List<List<String>> = emptyMatrix(5, HOURS_IN_SHIFT),
    val targets: List<String> = List(5) { "" },
    val selectedPeriodIndex: Int = 0,
    val actualOverrides: List<List<String?>> = List(HOURS_IN_SHIFT + 1) { List(5) { null } },
    val hourDowntimeOverrides: List<String?> = List(HOURS_IN_SHIFT) { null },
    val hourReasons: List<List<String>> = List(HOURS_IN_SHIFT) { List(5) { "" } },
    val shiftReasons: List<String> = List(5) { "" },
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
    val reportId: String = "",
    val createdByName: String = "",
    val createdByUsername: String = "",
    val createdAtIso: String = "",
    val updatedByName: String = "",
    val updatedByUsername: String = "",
    val updatedAtIso: String = "",
    val editHistory: List<String> = emptyList()
) {
    fun effectiveReportId(): String =
        reportId.ifBlank { Station.buildReportId(station, dateIso, shift) }

    fun hasAnyData(): Boolean {
        val hasHours = moduleInputs.any { row -> row.any { it.isNotBlank() } } ||
            ngInputs.any { row -> row.any { it.isNotBlank() } }
        val hasExtras = listOf(
            fReason, fUnload, fNextStop, fDowntime, fBuffer,
            fBreak, fPpNo, fFgTotal, fCuring
        ).any { it.isNotBlank() }
        val hasReasons = hourReasons.any { row -> row.any { it.isNotBlank() } } ||
            shiftReasons.any { it.isNotBlank() }
        val hasTargets = targets.any { it.isNotBlank() }
        return hasHours || hasExtras || hasReasons || hasTargets
    }

    companion object {
        fun emptyMatrix(rows: Int, cols: Int): List<List<String>> =
            List(rows) { List(cols) { "" } }

        fun todayIso(): String = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
    }
}

data class SavedShiftEntry(
    val id: String,
    val dateDmy: String,
    val shift: String,
    val tag: String,
    val savedAtIso: String,
    val state: ShiftState
) {
    fun displayLabel(): String {
        val base = "[${state.station.displayName}] ${dateDmy.ifBlank { "No date" }} - Shift ${shift.ifBlank { "?" }}"
        val tagPart = if (tag.isNotBlank()) " ($tag)" else ""
        val timePart = formatTimeShort(savedAtIso)
        return if (timePart.isNotBlank()) "$base$tagPart · $timePart" else "$base$tagPart"
    }

    private fun formatTimeShort(iso: String): String {
        return try {
            val instant = java.time.Instant.parse(iso)
            val zdt = instant.atZone(java.time.ZoneId.systemDefault())
            zdt.format(DateTimeFormatter.ofPattern("hh:mm a"))
        } catch (_: Exception) {
            ""
        }
    }
}

data class DowntimePeriodResult(
    val targets: List<Double>,
    val actuals: List<Double>,
    val activeHoursPerUnit: List<Int>,
    val cycleTimesSec: List<Double>,
    val prodTimesSec: List<Double>,
    val downtimeMin: List<Double>,
    val unitOk: List<Boolean>,
    val overallTarget: Double,
    val overallActual: Double,
    val activeHoursAny: Int,
    val overallCycleSec: Double,
    val overallProdSec: Double,
    val anyValid: Boolean,
    val overallDowntimeMin: Double
)

data class KpiCardData(
    val label: String,
    val value: String,
    val subtext: String,
    val tone: KpiTone = KpiTone.ACCENT
)

enum class KpiTone { ACCENT, OK, WARN, DANGER }

data class TrendSummary(
    val hasEnoughData: Boolean,
    val message: String,
    val direction: Int, // 1 up, -1 down, 0 stable
    val delta: Int,
    val latestHourNum: Int,
    val latestValue: Int,
    val previousHourNum: Int,
    val previousValue: Int
)

data class StationSummaryMetrics(
    val unitModuleTotals: List<Int>,
    val unitNgTotals: List<Int>,
    val hourlyTotals: List<Int>,
    val totalModules: Int,
    val totalStrings: Int,
    val totalNgStrings: Int,
    val totalOkStrings: Int,
    val overallNgPercent: Double,
    val overallOkPercent: Double,
    val cellPriceValue: Double,
    val totalNgCellCost: Double,
    val unitTargets8Hr: List<Double>,
    val totalTarget8Hr: Double,
    val unitAchievementPct: List<Double>,
    val overallAchievementPct: Double,
    val overallDowntimeMin: Double,
    val shiftPeriodResult: DowntimePeriodResult,
    val selectedPeriodResult: DowntimePeriodResult,
    val hourlyDowntimesMin: List<Double>,
    val anyDowntimeConfigured: Boolean,
    val hasAnyNegativeDowntime: Boolean,
    val hasAnyHour: Boolean,
    val hasAnyNg: Boolean,
    val ngMatrix: List<List<Int>>,
    val moduleMatrix: List<List<Int>>,
    val moduleEntered: List<List<Boolean>>,
    val kpis: List<KpiCardData>,
    val trend: TrendSummary,
    val fullReportText: String,
    val copyReportText: String
)
