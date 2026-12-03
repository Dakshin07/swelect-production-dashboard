package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.SolarCalculator
import com.example.model.HOUR_ORDINALS
import com.example.ui.SolarUiState
import com.example.ui.SolarViewModel
import com.example.ui.components.SectionBox
import com.example.ui.theme.LocalSolarPalette

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DowntimeScreen(
    uiState: SolarUiState,
    viewModel: SolarViewModel
) {
    val palette = LocalSolarPalette.current
    val state = uiState.shiftState
    val metrics = uiState.metrics
    val periodIdx = state.selectedPeriodIndex
    val periodResult = metrics.selectedPeriodResult
    val c = state.station.unitCount
    val unitNames = state.station.unitNames

    val periodLabels = listOf("Shift (all hours)") + HOUR_ORDINALS.map { "$it Hr" }
    var periodMenuOpen by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SectionBox(
            title = "DOWNTIME",
            subtitle = "Cycle = 3600 ÷ Target · Any Reason entered below syncs directly into the WhatsApp Report"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ExposedDropdownMenuBox(
                    expanded = periodMenuOpen,
                    onExpandedChange = { periodMenuOpen = it }
                ) {
                    OutlinedTextField(
                        value = periodLabels[periodIdx],
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("PERIOD") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = periodMenuOpen) },
                        colors = solarFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .testTag("downtime_period_dropdown")
                    )
                    ExposedDropdownMenu(
                        expanded = periodMenuOpen,
                        onDismissRequest = { periodMenuOpen = false }
                    ) {
                        periodLabels.forEachIndexed { idx, label ->
                            DropdownMenuItem(
                                text = { Text(label, fontWeight = FontWeight.Bold) },
                                onClick = {
                                    periodMenuOpen = false
                                    viewModel.updatePeriodIndex(idx)
                                }
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    Column(modifier = Modifier.border(1.dp, palette.line)) {
                        Row(modifier = Modifier.background(palette.tot)) {
                            DtHeader("Unit", 120.dp)
                            DtHeader("Target / hr", 90.dp)
                            DtHeader("Actual", 90.dp)
                            DtHeader("Cycle Time", 90.dp)
                            DtHeader("Prod. Time", 96.dp)
                            DtHeader("Downtime\n(min)", 96.dp)
                            DtHeader("Reason (Syncs to Report)", 190.dp)
                        }

                        val canEdit = uiState.session.canEditProduction
                        for (j in 0 until c) {
                            val ao = state.actualOverrides[periodIdx][j]
                            val reasonVal = if (periodIdx == 0) state.shiftReasons[j] else state.hourReasons[periodIdx - 1][j]
                            val isUnitOk = periodResult.unitOk[j]
                            val dm = periodResult.downtimeMin[j]
                            val isNeg = isUnitOk && dm < 0.0

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                DtLabel(unitNames[j], 120.dp)
                                DtInputCell(
                                    value = state.targets[j],
                                    onValueChange = { viewModel.updateTarget(j, it) },
                                    placeholder = "Target",
                                    width = 90.dp,
                                    keyboardType = KeyboardType.Decimal,
                                    isOverridden = false,
                                    isWarn = false,
                                    alignEnd = true,
                                    readOnly = !canEdit,
                                    testTag = "dt_target_$j"
                                )
                                DtInputCell(
                                    value = ao ?: SolarCalculator.fmtMin(periodResult.actuals[j]),
                                    onValueChange = { viewModel.updateActualOverride(j, it) },
                                    placeholder = "",
                                    width = 90.dp,
                                    keyboardType = KeyboardType.Decimal,
                                    isOverridden = ao != null,
                                    isWarn = false,
                                    alignEnd = true,
                                    readOnly = !canEdit,
                                    testTag = "dt_actual_$j"
                                )
                                DtReadonlyCell(
                                    text = if (periodResult.targets[j] > 0) "${SolarCalculator.fmt2(periodResult.cycleTimesSec[j])} sec" else "–",
                                    width = 90.dp,
                                    textColor = palette.ink
                                )
                                DtReadonlyCell(
                                    text = if (periodResult.targets[j] > 0) "${SolarCalculator.fmt2(periodResult.prodTimesSec[j])} sec" else "–",
                                    width = 96.dp,
                                    textColor = palette.ink
                                )
                                DtReadonlyCell(
                                    text = if (isUnitOk) "${SolarCalculator.fmt2(dm)} min" else "–",
                                    width = 96.dp,
                                    textColor = if (isNeg) palette.ng else palette.ink
                                )
                                DtInputCell(
                                    value = reasonVal,
                                    onValueChange = { viewModel.updateDowntimeReason(j, it) },
                                    placeholder = if (periodIdx == 0) "Shift Reason" else "Hour Reason",
                                    width = 190.dp,
                                    keyboardType = KeyboardType.Text,
                                    isOverridden = false,
                                    isWarn = false,
                                    alignEnd = false,
                                    readOnly = !canEdit,
                                    testTag = "dt_reason_$j"
                                )
                            }
                        }

                        // OVERALL ROW
                        val overallDtEditable = periodIdx > 0
                        val hourOvrVal = if (overallDtEditable) state.hourDowntimeOverrides[periodIdx - 1] else null
                        val overallBad = overallDtEditable && hourOvrVal == null && periodResult.anyValid && periodResult.overallDowntimeMin < 0.0

                        Row(
                            modifier = Modifier.background(palette.tot),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            DtLabel("OVERALL", 120.dp)
                            DtReadonlyCell(
                                text = SolarCalculator.fmtMin(periodResult.overallTarget),
                                width = 90.dp,
                                textColor = palette.ink
                            )
                            DtReadonlyCell(
                                text = SolarCalculator.fmtMin(periodResult.overallActual),
                                width = 90.dp,
                                textColor = palette.ink
                            )
                            DtReadonlyCell(
                                text = if (periodResult.overallTarget > 0) "${SolarCalculator.fmt2(periodResult.overallCycleSec)} sec" else "–",
                                width = 90.dp,
                                textColor = palette.ink
                            )
                            DtReadonlyCell(
                                text = if (periodResult.overallTarget > 0) "${SolarCalculator.fmt2(periodResult.overallProdSec)} sec" else "–",
                                width = 96.dp,
                                textColor = palette.ink
                            )
                            if (overallDtEditable) {
                                val shown = hourOvrVal ?: if (periodResult.anyValid) {
                                    SolarCalculator.fmtMin(SolarCalculator.round2(periodResult.overallDowntimeMin))
                                } else {
                                    ""
                                }
                                DtInputCell(
                                    value = shown,
                                    onValueChange = { viewModel.updateHourOverallDowntimeOverride(it) },
                                    placeholder = "min",
                                    width = 96.dp,
                                    keyboardType = KeyboardType.Decimal,
                                    isOverridden = hourOvrVal != null,
                                    isWarn = overallBad,
                                    alignEnd = true,
                                    readOnly = !canEdit,
                                    testTag = "dt_overall_override"
                                )
                            } else {
                                DtReadonlyCell(
                                    text = SolarCalculator.fmtMin(metrics.overallDowntimeMin),
                                    width = 96.dp,
                                    textColor = palette.accent
                                )
                            }
                            DtReadonlyCell(text = "", width = 190.dp, textColor = palette.mute)
                        }
                    }
                }

                Text(
                    text = if (metrics.hasAnyNegativeDowntime) {
                        "Negative downtime means Actual production exceeded Target."
                    } else {
                        "Type a Reason in any row above (e.g., framing full or Buffer Full) and it automatically appears in the WhatsApp Report."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (metrics.hasAnyNegativeDowntime) palette.ng else palette.mute
                )
            }
        }

        SectionBox(
            title = "OVERALL DOWNTIME",
            subtitle = "Sum of the 8 hourly downtime values"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "${SolarCalculator.fmtMin(metrics.overallDowntimeMin)} min",
                    style = MaterialTheme.typography.headlineSmall.copy(fontSize = 28.sp),
                    color = palette.accent,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = SolarCalculator.hrmin(metrics.overallDowntimeMin),
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.ink
                )
            }
        }
    }
}

@Composable
private fun DtHeader(text: String, width: Dp) {
    val palette = LocalSolarPalette.current
    Box(
        modifier = Modifier
            .width(width)
            .border(0.5.dp, palette.line)
            .padding(horizontal = 4.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = palette.ink,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun DtLabel(text: String, width: Dp) {
    val palette = LocalSolarPalette.current
    Box(
        modifier = Modifier
            .width(width)
            .height(46.dp)
            .background(palette.tot)
            .border(0.5.dp, palette.line)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(text = text, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = palette.ink)
    }
}

@Composable
private fun DtReadonlyCell(text: String, width: Dp, textColor: Color) {
    val palette = LocalSolarPalette.current
    Box(
        modifier = Modifier
            .width(width)
            .height(46.dp)
            .background(palette.tot)
            .border(0.5.dp, palette.line)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.CenterEnd
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = textColor,
            textAlign = TextAlign.End
        )
    }
}

@Composable
private fun DtInputCell(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    width: Dp,
    keyboardType: KeyboardType,
    isOverridden: Boolean,
    isWarn: Boolean,
    alignEnd: Boolean,
    readOnly: Boolean,
    testTag: String
) {
    val palette = LocalSolarPalette.current
    val borderColor = when {
        isWarn -> palette.ng
        isOverridden -> palette.accent
        else -> palette.inpBorder
    }
    val borderWidth = if (isOverridden || isWarn) 2.dp else 1.dp

    Box(
        modifier = Modifier
            .width(width)
            .height(46.dp)
            .border(0.5.dp, palette.line)
            .padding(4.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            readOnly = readOnly,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            cursorBrush = SolidColor(palette.accent),
            textStyle = TextStyle(
                color = palette.ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                textAlign = if (alignEnd) TextAlign.End else TextAlign.Start
            ),
            decorationBox = { inner ->
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = if (alignEnd) Alignment.CenterEnd else Alignment.CenterStart
                ) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) {
                        Text(
                            text = placeholder,
                            style = TextStyle(
                                color = palette.mute,
                                fontSize = 12.sp,
                                textAlign = if (alignEnd) TextAlign.End else TextAlign.Start
                            )
                        )
                    }
                    inner()
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(palette.inp)
                .border(borderWidth, borderColor, RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .testTag(testTag)
        )
    }
}
