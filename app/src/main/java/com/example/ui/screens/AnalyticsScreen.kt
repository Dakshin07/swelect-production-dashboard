package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.SolarCalculator
import com.example.model.HOURS_IN_SHIFT
import com.example.model.JsonBackupCodec
import com.example.model.KpiCardData
import com.example.model.KpiTone
import com.example.model.STRINGS_PER_MODULE
import com.example.model.Station
import com.example.ui.SolarUiState
import com.example.ui.components.ChartLegend
import com.example.ui.components.ChartSeriesData
import com.example.ui.components.EmptyChartNotice
import com.example.ui.components.GroupedTargetActualBarChart
import com.example.ui.components.MultiLineChart
import com.example.ui.components.SectionBox
import com.example.ui.components.SimpleBarChart
import com.example.ui.theme.ChartSeriesColors
import com.example.ui.theme.LocalSolarPalette
import kotlin.math.max
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnalyticsScreen(uiState: SolarUiState) {
    val palette = LocalSolarPalette.current
    val state = uiState.shiftState
    val metrics = uiState.metrics
    val stn = state.station
    val c = stn.unitCount
    val unitNames = stn.unitNames
    val hourLabels = (1..HOURS_IN_SHIFT).map { "H$it" }
    val dmy = JsonBackupCodec.isoToDmy(state.dateIso).ifBlank { "No date" }
    val sh = state.shift.ifBlank { "–" }

    SectionBox(
        title = "${stn.displayName.uppercase()} — LIVE ANALYTICS DASHBOARD",
        subtitle = "${stn.displayName} · $dmy · Shift $sh"
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            // 2-column KPI grid
            val kpis = metrics.kpis
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                for (i in kpis.indices step 2) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        KpiCard(kpis[i], Modifier.weight(1f))
                        if (i + 1 < kpis.size) {
                            KpiCard(kpis[i + 1], Modifier.weight(1f))
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            // CURRENT TREND
            DashboardSection(title = "CURRENT TREND") {
                val tr = metrics.trend
                if (!tr.hasEnoughData) {
                    EmptyChartNotice(tr.message)
                } else {
                    val (bg, fg) = when {
                        tr.direction > 0 -> palette.okSoft to palette.ok
                        tr.direction < 0 -> palette.ngSoft to palette.ng
                        else -> palette.accentSoft to palette.accent
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = bg
                    ) {
                        Text(
                            text = tr.message,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = fg,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Latest Hour (Hour ${tr.latestHourNum}) : ${tr.latestValue}\n" +
                            "Previous Hour (Hour ${tr.previousHourNum}) : ${tr.previousValue}\n" +
                            "Hour-over-Hour Delta : ${if (tr.delta > 0) "+" else ""}${tr.delta}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.ink,
                        lineHeight = 22.sp
                    )
                }
            }

            // HOURLY PRODUCTION TREND
            val prodSeries = unitNames.mapIndexed { i, nm ->
                ChartSeriesData(
                    name = nm,
                    color = ChartSeriesColors[i % ChartSeriesColors.size],
                    values = metrics.moduleMatrix[i]
                )
            }
            DashboardSection(title = "HOURLY PRODUCTION TREND") {
                if (metrics.hasAnyHour) {
                    ChartLegend(prodSeries.map { it.name to it.color })
                    MultiLineChart(labels = hourLabels, series = prodSeries)
                } else {
                    EmptyChartNotice()
                }
            }

            // TOTAL HOURLY SHIFT OUTPUT
            DashboardSection(title = "TOTAL HOURLY SHIFT OUTPUT") {
                if (metrics.hasAnyHour) {
                    SimpleBarChart(
                        labels = hourLabels,
                        values = metrics.hourlyTotals,
                        colors = listOf(palette.accent)
                    )
                } else {
                    EmptyChartNotice()
                }
            }

            // HOURLY NG STRING TREND (Stringer)
            if (stn == Station.STRINGER) {
                val ngSeries = unitNames.mapIndexed { i, nm ->
                    ChartSeriesData(
                        name = "$nm NG",
                        color = ChartSeriesColors[i % ChartSeriesColors.size],
                        values = metrics.ngMatrix[i]
                    )
                }
                DashboardSection(title = "HOURLY NG STRING TREND") {
                    if (metrics.hasAnyNg) {
                        ChartLegend(ngSeries.map { it.name to it.color })
                        MultiLineChart(labels = hourLabels, series = ngSeries)
                    } else {
                        EmptyChartNotice("No NG data available")
                    }
                }
            }

            // UNIT PRODUCTION COMPARISON
            if (c > 1) {
                DashboardSection(title = "UNIT PRODUCTION COMPARISON") {
                    if (metrics.hasAnyHour) {
                        SimpleBarChart(
                            labels = unitNames,
                            values = metrics.unitModuleTotals,
                            colors = ChartSeriesColors
                        )
                    } else {
                        EmptyChartNotice()
                    }
                }
            }

            // M/C NG STRING COMPARISON (Stringer)
            if (stn == Station.STRINGER) {
                DashboardSection(title = "M/C NG STRING COMPARISON") {
                    if (metrics.hasAnyNg) {
                        SimpleBarChart(
                            labels = unitNames,
                            values = metrics.unitNgTotals,
                            colors = ChartSeriesColors
                        )
                    } else {
                        EmptyChartNotice("No NG data available")
                    }
                }
            }

            // TARGET vs ACTUAL
            DashboardSection(title = "TARGET vs ACTUAL") {
                if (metrics.hasAnyHour || metrics.totalTarget8Hr > 0.0) {
                    ChartLegend(
                        listOf(
                            "Target (hourly target × 8)" to Color(0xFF64748B),
                            "Actual Output" to palette.accent
                        )
                    )
                    GroupedTargetActualBarChart(
                        labels = unitNames,
                        targets = metrics.unitTargets8Hr.map { it.roundToInt() },
                        actuals = metrics.unitModuleTotals,
                        barColors = ChartSeriesColors
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        unitNames.forEachIndexed { i, nm ->
                            AchievementBadge("$nm: ${SolarCalculator.fmtPct(metrics.unitAchievementPct[i])}")
                        }
                        AchievementBadge("TARGET ACHIEVEMENT: ${SolarCalculator.fmtPct(metrics.overallAchievementPct)}")
                    }
                } else {
                    EmptyChartNotice()
                }
            }

            // CALCULATED DOWNTIME
            DashboardSection(title = "CALCULATED DOWNTIME") {
                if (!metrics.anyDowntimeConfigured) {
                    EmptyChartNotice("Enter Target/hr in the DOWNTIME calculator to view calculated downtime bars.")
                } else {
                    val dmax = max(
                        1.0,
                        maxOf(
                            metrics.overallDowntimeMin,
                            metrics.shiftPeriodResult.downtimeMin.maxOrNull() ?: 0.0
                        )
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        unitNames.forEachIndexed { i, nm ->
                            val ok = metrics.shiftPeriodResult.unitOk[i]
                            val dm = metrics.shiftPeriodResult.downtimeMin[i]
                            HorizontalDowntimeBar(
                                label = nm,
                                fraction = if (ok) (dm / dmax).toFloat().coerceIn(0f, 1f) else 0f,
                                color = ChartSeriesColors[i % ChartSeriesColors.size],
                                valueLabel = if (ok) "${SolarCalculator.fmtMin(dm)} min" else "–"
                            )
                        }
                        HorizontalDowntimeBar(
                            label = "OVERALL",
                            fraction = (metrics.overallDowntimeMin / dmax).toFloat().coerceIn(0f, 1f),
                            color = palette.ng,
                            valueLabel = "${SolarCalculator.fmtMin(metrics.overallDowntimeMin)} min"
                        )
                        Text(
                            text = "OVERALL = sum of the 8 hourly downtime values = ${SolarCalculator.hrmin(metrics.overallDowntimeMin)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.mute
                        )
                    }
                }
            }

            // NG STRING SUMMARY (Stringer)
            if (stn == Station.STRINGER) {
                DashboardSection(title = "NG STRING SUMMARY") {
                    Column(modifier = Modifier.border(1.dp, palette.line)) {
                        NgSummaryTableRow("Machine", "Total NG", "Total Strings", "NG %", isHeader = true)
                        unitNames.forEachIndexed { i, nm ->
                            val st = metrics.unitModuleTotals[i] * STRINGS_PER_MODULE
                            val ng = metrics.unitNgTotals[i]
                            val pctVal = if (st > 0) ng.toDouble() / st * 100.0 else 0.0
                            NgSummaryTableRow(
                                c1 = nm,
                                c2 = SolarCalculator.fmtInt(ng),
                                c3 = SolarCalculator.fmtInt(st),
                                c4 = SolarCalculator.fmtPct(pctVal),
                                isHeader = false
                            )
                        }
                        NgSummaryTableRow(
                            c1 = "TOTAL",
                            c2 = SolarCalculator.fmtInt(metrics.totalNgStrings),
                            c3 = SolarCalculator.fmtInt(metrics.totalStrings),
                            c4 = SolarCalculator.fmtPct(metrics.overallNgPercent),
                            isHeader = true
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KpiCard(kpi: KpiCardData, modifier: Modifier = Modifier) {
    val palette = LocalSolarPalette.current
    val topColor = when (kpi.tone) {
        KpiTone.ACCENT -> palette.accent
        KpiTone.OK -> palette.ok
        KpiTone.WARN -> palette.warn
        KpiTone.DANGER -> palette.ng
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .background(palette.card2)
            .border(1.dp, palette.line, RoundedCornerShape(11.dp))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(topColor)
        )
        Column(modifier = Modifier.padding(11.dp)) {
            Text(
                text = kpi.label,
                style = MaterialTheme.typography.labelMedium,
                color = palette.mute,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = kpi.value,
                style = MaterialTheme.typography.headlineSmall,
                color = palette.ink,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = kpi.subtext,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.5.sp),
                color = palette.mute,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DashboardSection(
    title: String,
    content: @Composable () -> Unit
) {
    val palette = LocalSolarPalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(color = palette.line)
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = palette.accent
        )
        Spacer(modifier = Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun AchievementBadge(text: String) {
    val palette = LocalSolarPalette.current
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = palette.tot,
        border = BorderStroke(1.dp, palette.line)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = palette.ink,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun HorizontalDowntimeBar(
    label: String,
    fraction: Float,
    color: Color,
    valueLabel: String
) {
    val palette = LocalSolarPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = palette.ink,
            modifier = Modifier.width(84.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(12.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(palette.line)
        ) {
            if (fraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(999.dp))
                        .background(color)
                )
            }
        }
        Text(
            text = valueLabel,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = palette.ink,
            textAlign = TextAlign.End,
            modifier = Modifier.width(80.dp)
        )
    }
}

@Composable
private fun NgSummaryTableRow(
    c1: String,
    c2: String,
    c3: String,
    c4: String,
    isHeader: Boolean
) {
    val palette = LocalSolarPalette.current
    val bg = if (isHeader) palette.tot else palette.card
    val fw = if (isHeader) FontWeight.Bold else FontWeight.Normal
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bg)
            .border(0.5.dp, palette.line)
            .padding(horizontal = 8.dp, vertical = 8.dp)
    ) {
        Text(c1, modifier = Modifier.weight(1.2f), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = palette.ink)
        Text(c2, modifier = Modifier.weight(0.9f), style = MaterialTheme.typography.bodySmall, fontWeight = fw, color = palette.ink, textAlign = TextAlign.End)
        Text(c3, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, fontWeight = fw, color = palette.ink, textAlign = TextAlign.End)
        Text(c4, modifier = Modifier.weight(0.9f), style = MaterialTheme.typography.bodySmall, fontWeight = fw, color = palette.ink, textAlign = TextAlign.End)
    }
}
