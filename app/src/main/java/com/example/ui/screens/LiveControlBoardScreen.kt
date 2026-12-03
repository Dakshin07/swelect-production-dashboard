package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Factory
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.remote.LiveSyncStatus
import com.example.data.remote.ProductionReportCloudDoc
import com.example.domain.SolarCalculator
import com.example.model.HOURS_IN_SHIFT
import com.example.model.JsonBackupCodec
import com.example.model.ShiftState
import com.example.model.Station
import com.example.ui.SolarUiState
import com.example.ui.SolarViewModel
import com.example.ui.components.ChartLegend
import com.example.ui.components.EmptyChartNotice
import com.example.ui.components.GroupedTargetActualBarChart
import com.example.ui.components.SectionBox
import com.example.ui.theme.ChartSeriesColors
import com.example.ui.theme.LocalSolarPalette
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private enum class BoardDateFilter { TODAY, ALL, CUSTOM }

private data class StationLiveSummary(
    val station: Station,
    val totalOutput: Int,
    val totalTarget8Hr: Int,
    val downtimeMin: Double,
    val activeHoursCount: Int,
    val reportId: String,
    val dateDmy: String,
    val shift: String,
    val updatedByName: String,
    val updatedAtLabel: String,
    val ppNo: String,
    val reportCount: Int,
    val sourceDoc: ProductionReportCloudDoc?,
    val isLiveActive: Boolean
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LiveControlBoardScreen(
    uiState: SolarUiState,
    viewModel: SolarViewModel,
    onNavigateToEntry: () -> Unit,
    onNavigateToReport: () -> Unit
) {
    val palette = LocalSolarPalette.current
    var dateMode by rememberSaveable { mutableStateOf(BoardDateFilter.TODAY) }
    var customDateIso by rememberSaveable { mutableStateOf(ShiftState.todayIso()) }
    var shiftFilter by rememberSaveable { mutableStateOf("ALL") }
    var datePickerOpen by remember { mutableStateOf(false) }

    val todayIso = remember { ShiftState.todayIso() }
    val activeDateIso = when (dateMode) {
        BoardDateFilter.TODAY -> todayIso
        BoardDateFilter.CUSTOM -> customDateIso
        BoardDateFilter.ALL -> ""
    }

    val filteredReports = remember(uiState.productionReports, dateMode, activeDateIso, shiftFilter) {
        uiState.productionReports.filter { doc ->
            val dateOk = dateMode == BoardDateFilter.ALL || doc.dateIso == activeDateIso
            val shiftOk = shiftFilter == "ALL" || doc.shift.equals(shiftFilter, ignoreCase = true)
            dateOk && shiftOk
        }
    }

    // Build exactly one card per Station (no duplicates across all 8 stations)
    val stationSummaries = remember(
        filteredReports,
        uiState.allStationsLive,
        uiState.globalSettings.stationTargets,
        dateMode,
        activeDateIso,
        shiftFilter
    ) {
        Station.entries.map { station ->
            val stnReports = filteredReports.filter { it.stationEnum() == station }
            val liveDoc = uiState.allStationsLive[station]
            val liveMatchesFilter = liveDoc != null &&
                (dateMode == BoardDateFilter.ALL || liveDoc.dateIso == activeDateIso) &&
                (shiftFilter == "ALL" || liveDoc.shift.equals(shiftFilter, ignoreCase = true))

            val defaultTargets = uiState.globalSettings.stationTargets[station.name].orEmpty()
            val defaultTargetSum8Hr = defaultTargets.take(station.unitCount)
                .sumOf { (it.toDoubleOrNull() ?: 0.0) * HOURS_IN_SHIFT }
                .roundToInt()

            if (stnReports.isNotEmpty()) {
                val latest = stnReports.first()
                val latestState = latest.toShiftState()
                val latestMetrics = SolarCalculator.computeMetrics(latestState)
                val sumOut = stnReports.sumOf { it.totalOutput }
                val sumDt = stnReports.sumOf { it.totalDowntimeMin }
                val targetSum = if (latestMetrics.totalTarget8Hr > 0.0) {
                    (latestMetrics.totalTarget8Hr * stnReports.size).roundToInt()
                } else {
                    defaultTargetSum8Hr * stnReports.size
                }
                StationLiveSummary(
                    station = station,
                    totalOutput = sumOut,
                    totalTarget8Hr = targetSum,
                    downtimeMin = sumDt,
                    activeHoursCount = latest.activeHoursCount,
                    reportId = latest.effectiveReportId(),
                    dateDmy = latest.dateDmy.ifBlank { JsonBackupCodec.isoToDmy(latest.dateIso) },
                    shift = latest.shift,
                    updatedByName = latest.updatedByName.ifBlank { latest.createdByName },
                    updatedAtLabel = formatIsoClock(latest.updatedAtIso.ifBlank { latest.savedAtIso }),
                    ppNo = latest.fPpNo,
                    reportCount = stnReports.size,
                    sourceDoc = latest,
                    isLiveActive = true
                )
            } else if (liveMatchesFilter && liveDoc != null) {
                val liveState = liveDoc.toShiftState()
                val liveMetrics = SolarCalculator.computeMetrics(liveState)
                val hasContent = liveState.hasAnyData()
                val targetSum = if (liveMetrics.totalTarget8Hr > 0.0) {
                    liveMetrics.totalTarget8Hr.roundToInt()
                } else {
                    defaultTargetSum8Hr
                }
                StationLiveSummary(
                    station = station,
                    totalOutput = liveMetrics.totalModules,
                    totalTarget8Hr = targetSum,
                    downtimeMin = liveMetrics.overallDowntimeMin,
                    activeHoursCount = liveMetrics.hourlyTotals.count { it > 0 },
                    reportId = liveState.effectiveReportId(),
                    dateDmy = JsonBackupCodec.isoToDmy(liveState.dateIso),
                    shift = liveState.shift,
                    updatedByName = liveDoc.updatedByName,
                    updatedAtLabel = formatIsoClock(liveDoc.savedAtIso),
                    ppNo = liveState.fPpNo,
                    reportCount = if (hasContent) 1 else 0,
                    sourceDoc = null,
                    isLiveActive = hasContent
                )
            } else {
                StationLiveSummary(
                    station = station,
                    totalOutput = 0,
                    totalTarget8Hr = defaultTargetSum8Hr,
                    downtimeMin = 0.0,
                    activeHoursCount = 0,
                    reportId = Station.buildReportId(
                        station = station,
                        dateIso = activeDateIso.ifBlank { todayIso },
                        shift = if (shiftFilter == "ALL") "" else shiftFilter
                    ),
                    dateDmy = activeDateIso.takeIf { it.isNotBlank() }?.let { JsonBackupCodec.isoToDmy(it) } ?: "All Dates",
                    shift = if (shiftFilter == "ALL") "" else shiftFilter,
                    updatedByName = "",
                    updatedAtLabel = "",
                    ppNo = "",
                    reportCount = 0,
                    sourceDoc = null,
                    isLiveActive = false
                )
            }
        }
    }

    val totalPlantOutput = remember(stationSummaries) { stationSummaries.sumOf { it.totalOutput } }
    val totalPlantTarget = remember(stationSummaries) { stationSummaries.sumOf { it.totalTarget8Hr } }
    val totalPlantDowntime = remember(stationSummaries) { stationSummaries.sumOf { it.downtimeMin } }
    val activeStationsCount = remember(stationSummaries) {
        stationSummaries.count { it.isLiveActive && (it.totalOutput > 0 || it.reportCount > 0) }
    }
    val achievementPct = if (totalPlantTarget > 0) {
        (totalPlantOutput.toDouble() / totalPlantTarget.toDouble()) * 100.0
    } else 0.0

    val pulseTransition = rememberInfiniteTransition(label = "live_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 1. HEADER & LIVE FILTERS
        SectionBox(
            title = "SHVP LIVE PRODUCTION CONTROL BOARD",
            subtitle = "${uiState.globalSettings.plantName.ifBlank { "SWELECT SHPV Plant" }} · Single Source of Truth · Permanent Central Storage",
            headerAction = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val statusColor = when (uiState.liveSyncStatus) {
                        LiveSyncStatus.REALTIME -> palette.ok
                        LiveSyncStatus.POLLING_FALLBACK -> palette.warn
                        LiveSyncStatus.CONNECTING -> palette.accent
                        LiveSyncStatus.OFFLINE -> palette.ng
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.White.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .alpha(if (uiState.liveSyncStatus == LiveSyncStatus.REALTIME) pulseAlpha else 1f)
                                    .clip(CircleShape)
                                    .background(statusColor)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = when (uiState.liveSyncStatus) {
                                    LiveSyncStatus.REALTIME -> "LIVE"
                                    LiveSyncStatus.POLLING_FALLBACK -> "POLLING"
                                    LiveSyncStatus.CONNECTING -> "SYNC..."
                                    LiveSyncStatus.OFFLINE -> "RETRY"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                    IconButton(
                        onClick = { viewModel.refreshCentralDataNow() },
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("control_board_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Refresh Central Production Data",
                            tint = Color.White
                        )
                    }
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Status + Retention banner
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            imageVector = Icons.Filled.CloudDone,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = uiState.liveSyncStatus.label,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = palette.ink
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = palette.okSoft,
                        border = BorderStroke(1.dp, palette.ok.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = "No Auto-Delete · Permanent DB",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.ok,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                // Date Filter Row
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = dateMode == BoardDateFilter.TODAY,
                        onClick = { dateMode = BoardDateFilter.TODAY },
                        label = { Text("Today (${JsonBackupCodec.isoToDmy(todayIso)})", fontWeight = FontWeight.Bold) },
                        colors = boardChipColors(),
                        modifier = Modifier.testTag("board_filter_today")
                    )
                    FilterChip(
                        selected = dateMode == BoardDateFilter.ALL,
                        onClick = { dateMode = BoardDateFilter.ALL },
                        label = { Text("All Dates", fontWeight = FontWeight.Bold) },
                        colors = boardChipColors(),
                        modifier = Modifier.testTag("board_filter_all_dates")
                    )
                    FilterChip(
                        selected = dateMode == BoardDateFilter.CUSTOM,
                        onClick = { datePickerOpen = true },
                        leadingIcon = {
                            Icon(Icons.Filled.CalendarToday, contentDescription = null, modifier = Modifier.size(15.dp))
                        },
                        label = {
                            val lbl = if (dateMode == BoardDateFilter.CUSTOM) {
                                JsonBackupCodec.isoToDmy(customDateIso)
                            } else "Pick Date"
                            Text(lbl, fontWeight = FontWeight.Bold)
                        },
                        colors = boardChipColors(),
                        modifier = Modifier.testTag("board_filter_pick_date")
                    )
                }

                // Shift Filter Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("SHIFT:", style = MaterialTheme.typography.labelMedium, color = palette.mute)
                    listOf("ALL" to "All Shifts", "A" to "Shift A", "B" to "Shift B", "C" to "Shift C").forEach { (code, lbl) ->
                        FilterChip(
                            selected = shiftFilter == code,
                            onClick = { shiftFilter = code },
                            label = { Text(lbl, fontWeight = FontWeight.Bold) },
                            colors = boardChipColors(),
                            modifier = Modifier.testTag("board_shift_${code.lowercase()}")
                        )
                    }
                }
            }
        }

        // 2. PLANT-WIDE LIVE KPIs
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BoardKpiCard(
                label = "TOTAL PLANT OUTPUT",
                value = SolarCalculator.fmtInt(totalPlantOutput),
                subtext = "$activeStationsCount / ${Station.entries.size} stations active",
                accentColor = palette.accent,
                modifier = Modifier.weight(1f)
            )
            BoardKpiCard(
                label = "TARGET ACHIEVEMENT",
                value = if (totalPlantTarget > 0) SolarCalculator.fmtPct(achievementPct) else "–",
                subtext = if (totalPlantTarget > 0) "Target ${SolarCalculator.fmtInt(totalPlantTarget)}" else "Set targets in Admin",
                accentColor = if (achievementPct >= 95.0) palette.ok else palette.warn,
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BoardKpiCard(
                label = "TOTAL DOWNTIME",
                value = "${SolarCalculator.fmtMin(totalPlantDowntime)} m",
                subtext = SolarCalculator.hrmin(totalPlantDowntime),
                accentColor = if (totalPlantDowntime > 0.0) palette.ng else palette.ok,
                modifier = Modifier.weight(1f)
            )
            BoardKpiCard(
                label = "CENTRAL REPORTS",
                value = "${filteredReports.size}",
                subtext = filteredReports.firstOrNull()?.let { "Latest: ${it.updatedByName}" } ?: "No reports in filter",
                accentColor = palette.accent,
                modifier = Modifier.weight(1f)
            )
        }

        // 3. ALL 8 STATION LIVE CARDS (Including FG CREDIT, Zero Duplicates)
        SectionBox(
            title = "ALL STATIONS LIVE STATUS (${Station.entries.size} STATIONS)",
            subtitle = "Real-time output, target progress, downtime & last editor across every stage including FG CREDIT"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                stationSummaries.forEachIndexed { idx, item ->
                    val barColor = ChartSeriesColors[idx % ChartSeriesColors.size]
                    StationLiveStatusCard(
                        summary = item,
                        barColor = barColor,
                        onOpenEntry = {
                            if (item.sourceDoc != null) {
                                viewModel.openCentralReport(item.sourceDoc)
                            } else {
                                viewModel.switchStation(item.station)
                            }
                            onNavigateToEntry()
                        },
                        onOpenReport = {
                            if (item.sourceDoc != null) {
                                viewModel.openCentralReport(item.sourceDoc)
                            } else {
                                viewModel.switchStation(item.station)
                            }
                            onNavigateToReport()
                        }
                    )
                }
            }
        }

        // 4. CROSS-STATION OUTPUT VS TARGET CHART
        SectionBox(
            title = "CROSS-STATION OUTPUT vs TARGET",
            subtitle = "Live comparison across all ${Station.entries.size} stations"
        ) {
            val anyChartData = stationSummaries.any { it.totalOutput > 0 || it.totalTarget8Hr > 0 }
            if (!anyChartData) {
                EmptyChartNotice("Enter hourly data or targets on any station to see cross-station analytics.")
            } else {
                val shortAxisLabels = stationSummaries.map { compactStationAxisLabel(it.station) }
                ChartLegend(
                    listOf(
                        "Target (8 hr)" to Color(0xFF64748B),
                        "Actual Output" to palette.accent
                    )
                )
                GroupedTargetActualBarChart(
                    labels = shortAxisLabels,
                    targets = stationSummaries.map { it.totalTarget8Hr },
                    actuals = stationSummaries.map { it.totalOutput },
                    barColors = ChartSeriesColors
                )
            }
        }

        // 5. LIVE CENTRAL REPORTS FEED WITH AUDIT HISTORY
        SectionBox(
            title = "CENTRAL PRODUCTION REPORTS FEED",
            subtitle = "Persisted permanently in central Firestore · Edits update the exact same Report ID"
        ) {
            if (filteredReports.isEmpty()) {
                EmptyChartNotice("No central reports match the current Date & Shift filter.")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    filteredReports.take(25).forEach { doc ->
                        CentralReportFeedCard(
                            doc = doc,
                            onLoad = {
                                viewModel.openCentralReport(doc)
                                onNavigateToEntry()
                            },
                            onViewReport = {
                                viewModel.openCentralReport(doc)
                                onNavigateToReport()
                            }
                        )
                    }
                }
            }
        }
    }

    if (datePickerOpen) {
        val initMillis = runCatching {
            java.time.LocalDate.parse(customDateIso)
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant()
                .toEpochMilli()
        }.getOrNull()
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initMillis)
        DatePickerDialog(
            onDismissRequest = { datePickerOpen = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            customDateIso = Instant.ofEpochMilli(millis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                                .format(DateTimeFormatter.ISO_LOCAL_DATE)
                            dateMode = BoardDateFilter.CUSTOM
                        }
                        datePickerOpen = false
                    }
                ) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { datePickerOpen = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

@Composable
private fun BoardKpiCard(
    label: String,
    value: String,
    subtext: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val palette = LocalSolarPalette.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(palette.card)
            .border(1.dp, palette.line, RoundedCornerShape(12.dp))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(accentColor)
        )
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = palette.mute,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                color = palette.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtext,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = palette.mute,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun StationLiveStatusCard(
    summary: StationLiveSummary,
    barColor: Color,
    onOpenEntry: () -> Unit,
    onOpenReport: () -> Unit
) {
    val palette = LocalSolarPalette.current
    val pct = if (summary.totalTarget8Hr > 0) {
        (summary.totalOutput.toFloat() / summary.totalTarget8Hr.toFloat()).coerceIn(0f, 1.5f)
    } else 0f

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.card2,
        border = BorderStroke(1.dp, if (summary.isLiveActive) barColor.copy(alpha = 0.55f) else palette.line),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("board_station_card_${summary.station.name.lowercase()}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Factory,
                        contentDescription = null,
                        tint = barColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = summary.station.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = palette.ink
                        )
                        Text(
                            text = "${summary.station.unitNames.joinToString(", ")} · ${summary.dateDmy}${if (summary.shift.isNotBlank()) " · Shift ${summary.shift}" else ""}",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.mute,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                val (badgeBg, badgeFg, badgeText) = when {
                    summary.sourceDoc != null -> Triple(palette.okSoft, palette.ok, "CENTRAL")
                    summary.isLiveActive -> Triple(palette.accentSoft, palette.accent, "LIVE")
                    else -> Triple(palette.line.copy(alpha = 0.45f), palette.mute, "IDLE")
                }
                Surface(shape = RoundedCornerShape(999.dp), color = badgeBg) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = badgeFg,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            // Metrics bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text("OUTPUT", style = MaterialTheme.typography.labelSmall, color = palette.mute)
                    Text(
                        text = SolarCalculator.fmtInt(summary.totalOutput),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = palette.ink
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("TARGET", style = MaterialTheme.typography.labelSmall, color = palette.mute)
                    Text(
                        text = if (summary.totalTarget8Hr > 0) SolarCalculator.fmtInt(summary.totalTarget8Hr) else "–",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = palette.ink
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("HOURS", style = MaterialTheme.typography.labelSmall, color = palette.mute)
                    Text(
                        text = "${summary.activeHoursCount}/8",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = palette.accent
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("DOWNTIME", style = MaterialTheme.typography.labelSmall, color = palette.mute)
                    Text(
                        text = "${SolarCalculator.fmtMin(summary.downtimeMin)} m",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (summary.downtimeMin > 0.0) palette.ng else palette.ok
                    )
                }
            }

            if (summary.totalTarget8Hr > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.line)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(pct.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(999.dp))
                            .background(barColor)
                    )
                }
            }

            // Report ID & Updater Metadata
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ID: ${summary.reportId}",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (summary.updatedByName.isNotBlank()) {
                        Text(
                            text = "Updated by ${summary.updatedByName}${if (summary.updatedAtLabel.isNotBlank()) " · ${summary.updatedAtLabel}" else ""}",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            color = palette.mute,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (summary.ppNo.isNotBlank()) {
                        Text(
                            text = "PP.NO: ${summary.ppNo}",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.warn
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = onOpenEntry,
                        border = BorderStroke(1.dp, palette.accent),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Filled.EditNote, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Entry", style = MaterialTheme.typography.labelSmall, color = palette.accent, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = onOpenReport,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7), contentColor = Color.White),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Filled.Description, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Report", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun CentralReportFeedCard(
    doc: ProductionReportCloudDoc,
    onLoad: () -> Unit,
    onViewReport: () -> Unit
) {
    val palette = LocalSolarPalette.current
    var historyExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = palette.card2,
        border = BorderStroke(1.dp, palette.line)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${doc.stationDisplayName} · ${doc.dateDmy.ifBlank { doc.dateIso }} · Shift ${doc.shift.ifBlank { "-" }}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = palette.ink
                    )
                    Text(
                        text = "Report ID: ${doc.effectiveReportId()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.accent
                    )
                }
                Surface(shape = RoundedCornerShape(8.dp), color = palette.accentSoft) {
                    Text(
                        text = "${SolarCalculator.fmtInt(doc.totalOutput)} Out",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = palette.accent,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = "Machine: ${doc.machineSummary.ifBlank { doc.stationDisplayName }} · Downtime: ${SolarCalculator.fmtMin(doc.totalDowntimeMin)} min · Active: ${doc.activeHoursCount}/8 hr",
                style = MaterialTheme.typography.bodySmall,
                color = palette.mute
            )
            Text(
                text = "Created: ${doc.createdByName} (${formatIsoDateTime(doc.createdAtIso)}) · Updated: ${doc.updatedByName} (${formatIsoDateTime(doc.updatedAtIso)})",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = palette.mute
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (doc.editHistory.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { historyExpanded = !historyExpanded }
                            .padding(vertical = 4.dp, horizontal = 4.dp)
                    ) {
                        Icon(Icons.Filled.History, contentDescription = null, tint = palette.accent, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "History (${doc.editHistory.size})",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.accent,
                            fontWeight = FontWeight.Bold
                        )
                        Icon(
                            imageVector = if (historyExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                } else {
                    Spacer(Modifier.width(1.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = onLoad,
                        border = BorderStroke(1.dp, palette.accent),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Open", style = MaterialTheme.typography.labelSmall, color = palette.accent, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = onViewReport,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.ok, contentColor = Color.White),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Report", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }

            AnimatedVisibility(visible = historyExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.card)
                        .border(1.dp, palette.line, RoundedCornerShape(8.dp))
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    doc.editHistory.asReversed().take(8).forEach { entry ->
                        Text(
                            text = "• $entry",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            color = palette.ink
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun boardChipColors() = FilterChipDefaults.filterChipColors(
    containerColor = LocalSolarPalette.current.card2,
    labelColor = LocalSolarPalette.current.mute,
    selectedContainerColor = LocalSolarPalette.current.accentSoft,
    selectedLabelColor = LocalSolarPalette.current.accent
)

private fun compactStationAxisLabel(station: Station): String = when (station) {
    Station.STRINGER -> "Str."
    Station.LAMINATOR -> "Lam."
    Station.GLASS_LOADING_1 -> "1-Gls"
    Station.GLASS_LOADING_2 -> "2-Gls"
    Station.VISUAL_INSPECTION -> "360°"
    Station.TESTING -> "Test"
    Station.AUTO_FRAMING -> "Frame"
    Station.FG_CREDIT -> "FG"
}

private fun formatIsoClock(iso: String): String {
    if (iso.isBlank()) return ""
    return runCatching {
        Instant.parse(iso)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("hh:mm a"))
    }.getOrDefault("")
}

private fun formatIsoDateTime(iso: String): String {
    if (iso.isBlank()) return "–"
    return runCatching {
        Instant.parse(iso)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("dd MMM hh:mm a"))
    }.getOrDefault(iso.take(16))
}
