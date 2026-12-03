package com.example.ui.screens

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import com.example.model.HOURS_IN_SHIFT
import com.example.model.HOUR_ORDINALS
import com.example.model.JsonBackupCodec
import com.example.model.STRINGS_PER_MODULE
import com.example.model.ShiftState
import com.example.model.Station
import com.example.model.StationSummaryMetrics
import com.example.ui.SolarUiState
import com.example.ui.SolarViewModel
import com.example.ui.components.SectionBox
import com.example.ui.theme.LocalSolarPalette
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StationHeaderCard(
    uiState: SolarUiState,
    viewModel: SolarViewModel
) {
    val palette = LocalSolarPalette.current
    val state = uiState.shiftState
    var stationMenuOpen by remember { mutableStateOf(false) }
    var shiftMenuOpen by remember { mutableStateOf(false) }
    var datePickerOpen by remember { mutableStateOf(false) }

    SectionBox(
        title = "${state.station.displayName} Production Report",
        subtitle = "${state.station.displayName} · 8-Hour Shift · Independent Auto-Save",
        headerAction = {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color.White.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f))
            ) {
                Text(
                    text = uiState.autoSaveLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ExposedDropdownMenuBox(
                expanded = stationMenuOpen,
                onExpandedChange = { stationMenuOpen = it }
            ) {
                OutlinedTextField(
                    value = state.station.displayName,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("STATION") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = stationMenuOpen) },
                    colors = solarFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                        .testTag("station_dropdown")
                )
                ExposedDropdownMenu(
                    expanded = stationMenuOpen,
                    onDismissRequest = { stationMenuOpen = false }
                ) {
                    Station.entries.forEach { stn ->
                        DropdownMenuItem(
                            text = { Text(stn.displayName, fontWeight = FontWeight.Bold) },
                            onClick = {
                                stationMenuOpen = false
                                viewModel.switchStation(stn)
                            }
                        )
                    }
                }
            }

            val canEdit = uiState.session.canEditProduction
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val displayDate = JsonBackupCodec.isoToDmy(state.dateIso).ifBlank { "Select Date" }
                Box(
                    modifier = Modifier
                        .weight(1.3f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = canEdit) { datePickerOpen = true }
                        .testTag("date_picker_field")
                ) {
                    OutlinedTextField(
                        value = displayDate,
                        onValueChange = {},
                        readOnly = true,
                        enabled = false,
                        label = { Text("DATE") },
                        trailingIcon = {
                            Icon(Icons.Filled.CalendarToday, contentDescription = "Pick Date")
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            disabledTextColor = palette.ink,
                            disabledContainerColor = palette.inp,
                            disabledBorderColor = palette.inpBorder,
                            disabledLabelColor = palette.mute,
                            disabledTrailingIconColor = palette.accent
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                ExposedDropdownMenuBox(
                    expanded = canEdit && shiftMenuOpen,
                    onExpandedChange = { if (canEdit) shiftMenuOpen = it },
                    modifier = Modifier.weight(0.9f)
                ) {
                    OutlinedTextField(
                        value = state.shift.ifBlank { "Select" },
                        onValueChange = {},
                        readOnly = true,
                        enabled = canEdit,
                        label = { Text("SHIFT") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = canEdit && shiftMenuOpen) },
                        colors = solarFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .testTag("shift_dropdown")
                    )
                    ExposedDropdownMenu(
                        expanded = canEdit && shiftMenuOpen,
                        onDismissRequest = { shiftMenuOpen = false }
                    ) {
                        listOf("" to "Select", "A" to "A", "B" to "B", "C" to "C").forEach { (code, lbl) ->
                            DropdownMenuItem(
                                text = { Text(lbl, fontWeight = FontWeight.Bold) },
                                onClick = {
                                    shiftMenuOpen = false
                                    viewModel.selectShift(code)
                                }
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = palette.line)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Station.entries.forEach { stn ->
                    val selected = stn == state.station
                    FilterChip(
                        selected = selected,
                        onClick = { viewModel.switchStation(stn) },
                        label = {
                            Text(
                                text = stn.displayName,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodySmall
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = palette.card2,
                            labelColor = palette.mute,
                            selectedContainerColor = palette.accentSoft,
                            selectedLabelColor = palette.accent
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = palette.line,
                            selectedBorderColor = palette.accent
                        ),
                        modifier = Modifier.testTag("station_pill_${stn.name.lowercase()}")
                    )
                }
            }

            // Central Report ID + Metadata & Explicit Submit/Sync Button
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = palette.card2,
                border = BorderStroke(1.dp, palette.line)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 11.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Report ID: ${state.effectiveReportId()}",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.accent,
                            fontWeight = FontWeight.Bold
                        )
                        val creatorInfo = buildString {
                            if (state.createdByName.isNotBlank()) append("Created: ${state.createdByName}")
                            if (state.updatedByName.isNotBlank()) {
                                if (isNotEmpty()) append(" · ")
                                append("Updated: ${state.updatedByName}")
                            }
                        }
                        Text(
                            text = creatorInfo.ifBlank { "Central DB single source of truth · Auto-syncs live" },
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.mute
                        )
                    }
                    if (canEdit) {
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { viewModel.submitCurrentReportToCentral() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.ok,
                                contentColor = Color.White
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.testTag("submit_central_report_button")
                        ) {
                            Icon(Icons.Filled.CloudDone, contentDescription = null, modifier = Modifier.padding(end = 5.dp))
                            Text("Sync Report", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    if (datePickerOpen) {
        val initMillis = runCatching {
            java.time.LocalDate.parse(state.dateIso)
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
                            val iso = Instant.ofEpochMilli(millis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                                .format(DateTimeFormatter.ISO_LOCAL_DATE)
                            viewModel.updateDateIso(iso)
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
fun EntryScreen(
    uiState: SolarUiState,
    viewModel: SolarViewModel
) {
    val state = uiState.shiftState
    val metrics = uiState.metrics
    val canEdit = uiState.session.canEditProduction
    val palette = LocalSolarPalette.current

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (!canEdit) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = palette.warnSoft,
                border = BorderStroke(1.dp, palette.warn),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "READ-ONLY MODE (${uiState.session.role.name}): You can inspect all stations and export reports. Editing is disabled.",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = palette.warn,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                )
            }
        }

        StationHeaderCard(uiState = uiState, viewModel = viewModel)

        HourlyInputSection(
            state = state,
            metrics = metrics,
            viewModel = viewModel,
            canEdit = canEdit,
            showSampleButton = canEdit && uiState.globalSettings.allowSampleLoader
        )

        if (state.station != Station.STRINGER) {
            StationParametersSection(state = state, viewModel = viewModel, canEdit = canEdit)
        }

        if (state.station == Station.STRINGER) {
            StringerSummarySection(metrics = metrics)
            StringerNgCalculatorSection(state = state, metrics = metrics, viewModel = viewModel, canEdit = canEdit)
        }
    }
}

@Composable
private fun HourlyInputSection(
    state: ShiftState,
    metrics: StationSummaryMetrics,
    viewModel: SolarViewModel,
    canEdit: Boolean,
    showSampleButton: Boolean
) {
    val palette = LocalSolarPalette.current
    val stn = state.station
    val subtitle = when (stn) {
        Station.STRINGER -> "Enter Module count and NG strings for M/C-01, M/C-02, M/C-03"
        Station.LAMINATOR -> "Enter hourly production count across Lam 1 to Lam 5"
        Station.AUTO_FRAMING -> "Enter hourly production for M/C: 01 / 02 across 1st hr to 8th hr"
        Station.FG_CREDIT -> "Enter hourly FG Credit production count from 1st hr to 8th hr"
        else -> "Enter hourly production values from 1st hr to 8th hr"
    }

    SectionBox(
        title = "Hourly Input",
        subtitle = subtitle,
        headerAction = {
            if (showSampleButton) {
                Button(
                    onClick = { viewModel.requestLoadSample() },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.warn, contentColor = Color.White),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("load_sample_button")
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.padding(end = 4.dp))
                    Text("Load Sample", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            when (stn) {
                Station.STRINGER -> StringerInputGrid(state, metrics, viewModel, canEdit)
                Station.LAMINATOR -> MultiUnitInputGrid(state, metrics, viewModel, 5, stn.unitNames, canEdit)
                Station.AUTO_FRAMING -> MultiUnitInputGrid(state, metrics, viewModel, 2, listOf("M/C: 01", "M/C: 02"), canEdit)
                else -> SingleUnitInputGrid(state, metrics, viewModel, canEdit)
            }
        }
    }
}

@Composable
private fun StringerInputGrid(
    state: ShiftState,
    metrics: StationSummaryMetrics,
    viewModel: SolarViewModel,
    canEdit: Boolean
) {
    val palette = LocalSolarPalette.current
    Column(modifier = Modifier.border(1.dp, palette.line)) {
        // Header row 1
        Row(modifier = Modifier.background(palette.tot)) {
            TableHeaderCell("Hour", 72.dp)
            TableHeaderCell("M/C-01", 124.dp)
            TableHeaderCell("M/C-02", 124.dp)
            TableHeaderCell("M/C-03", 124.dp)
            TableHeaderCell("Total\nModules", 76.dp)
        }
        // Header row 2
        Row(modifier = Modifier.background(palette.tot)) {
            TableHeaderCell("", 72.dp)
            repeat(3) {
                TableHeaderCell("Mod", 62.dp)
                TableHeaderCell("NG", 62.dp)
            }
            TableHeaderCell("", 76.dp)
        }
        // 8 hour rows
        for (h in 0 until HOURS_IN_SHIFT) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TableLabelCell("${HOUR_ORDINALS[h]} hr", 72.dp)
                for (j in 0 until 3) {
                    val mVal = state.moduleInputs[j][h]
                    val nVal = state.ngInputs[j][h]
                    val mInt = SolarCalculator.parsePositiveInt(mVal)
                    val nInt = SolarCalculator.parsePositiveInt(nVal)
                    val ngExceeds = nInt > mInt * STRINGS_PER_MODULE
                    TableNumericInputCell(
                        value = mVal,
                        onValueChange = { viewModel.updateModuleInput(j, h, it) },
                        width = 62.dp,
                        isWarn = false,
                        readOnly = !canEdit,
                        testTag = "input_mod_${j}_$h"
                    )
                    TableNumericInputCell(
                        value = nVal,
                        onValueChange = { viewModel.updateNgInput(j, h, it) },
                        width = 62.dp,
                        isWarn = ngExceeds,
                        readOnly = !canEdit,
                        testTag = "input_ng_${j}_$h"
                    )
                }
                TableValueCell(
                    text = metrics.hourlyTotals[h].toString(),
                    width = 76.dp,
                    bg = palette.tot,
                    textColor = palette.ink
                )
            }
        }
    }
}

@Composable
private fun MultiUnitInputGrid(
    state: ShiftState,
    metrics: StationSummaryMetrics,
    viewModel: SolarViewModel,
    unitCount: Int,
    headers: List<String>,
    canEdit: Boolean
) {
    val palette = LocalSolarPalette.current
    val colW = if (unitCount == 2) 110.dp else 72.dp
    Column(modifier = Modifier.border(1.dp, palette.line)) {
        Row(modifier = Modifier.background(palette.tot)) {
            TableHeaderCell("Hour", 80.dp)
            headers.forEach { TableHeaderCell(it, colW) }
            TableHeaderCell("Hourly Total", 92.dp)
        }
        for (h in 0 until HOURS_IN_SHIFT) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TableLabelCell("${HOUR_ORDINALS[h]} hr", 80.dp)
                for (j in 0 until unitCount) {
                    TableNumericInputCell(
                        value = state.moduleInputs[j][h],
                        onValueChange = { viewModel.updateModuleInput(j, h, it) },
                        width = colW,
                        isWarn = false,
                        readOnly = !canEdit,
                        testTag = "input_mod_${j}_$h"
                    )
                }
                TableValueCell(
                    text = metrics.hourlyTotals[h].toString(),
                    width = 92.dp,
                    bg = palette.tot,
                    textColor = palette.ink
                )
            }
        }
        Row(modifier = Modifier.background(palette.tot)) {
            TableLabelCell("TOTAL", 80.dp)
            for (j in 0 until unitCount) {
                TableValueCell(
                    text = metrics.unitModuleTotals[j].toString(),
                    width = colW,
                    bg = palette.tot,
                    textColor = palette.ink
                )
            }
            TableValueCell(
                text = if (metrics.hasAnyHour || unitCount == 5) metrics.totalModules.toString() else "",
                width = 92.dp,
                bg = palette.tot,
                textColor = palette.accent
            )
        }
    }
}

@Composable
private fun SingleUnitInputGrid(
    state: ShiftState,
    metrics: StationSummaryMetrics,
    viewModel: SolarViewModel,
    canEdit: Boolean
) {
    val palette = LocalSolarPalette.current
    val stn = state.station
    val colTitle = if (stn == Station.GLASS_LOADING_1) "Production Qty" else "Production"
    Column(modifier = Modifier.border(1.dp, palette.line)) {
        Row(modifier = Modifier.background(palette.tot)) {
            TableHeaderCell("Hour", 120.dp)
            TableHeaderCell(colTitle, 180.dp)
        }
        for (h in 0 until HOURS_IN_SHIFT) {
            val lbl = if (stn == Station.GLASS_LOADING_1) "${HOUR_ORDINALS[h]} Hour" else "${HOUR_ORDINALS[h]} hr"
            Row(verticalAlignment = Alignment.CenterVertically) {
                TableLabelCell(lbl, 120.dp)
                TableNumericInputCell(
                    value = state.moduleInputs[0][h],
                    onValueChange = { viewModel.updateModuleInput(0, h, it) },
                    width = 180.dp,
                    isWarn = false,
                    readOnly = !canEdit,
                    testTag = "input_mod_0_$h"
                )
            }
        }
        Row(modifier = Modifier.background(palette.tot)) {
            TableLabelCell("TOTAL", 120.dp)
            TableValueCell(
                text = if (metrics.hasAnyHour) metrics.totalModules.toString() else "",
                width = 180.dp,
                bg = palette.tot,
                textColor = palette.accent
            )
        }
    }
}

@Composable
private fun TableHeaderCell(text: String, width: Dp) {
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
private fun TableLabelCell(text: String, width: Dp) {
    val palette = LocalSolarPalette.current
    Box(
        modifier = Modifier
            .width(width)
            .height(44.dp)
            .background(palette.tot)
            .border(0.5.dp, palette.line)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = palette.ink
        )
    }
}

@Composable
private fun TableValueCell(text: String, width: Dp, bg: Color, textColor: Color) {
    val palette = LocalSolarPalette.current
    Box(
        modifier = Modifier
            .width(width)
            .height(44.dp)
            .background(bg)
            .border(0.5.dp, palette.line)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = textColor
        )
    }
}

@Composable
private fun TableNumericInputCell(
    value: String,
    onValueChange: (String) -> Unit,
    width: Dp,
    isWarn: Boolean,
    readOnly: Boolean,
    testTag: String
) {
    val palette = LocalSolarPalette.current
    val borderColor = if (isWarn) palette.ng else palette.inpBorder
    Box(
        modifier = Modifier
            .width(width)
            .height(44.dp)
            .border(0.5.dp, palette.line)
            .padding(4.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            readOnly = readOnly,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            cursorBrush = SolidColor(palette.accent),
            textStyle = TextStyle(
                color = palette.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(palette.inp)
                .border(1.dp, borderColor, RoundedCornerShape(6.dp))
                .padding(horizontal = 4.dp, vertical = 6.dp)
                .testTag(testTag)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StationParametersSection(
    state: ShiftState,
    viewModel: SolarViewModel,
    canEdit: Boolean
) {
    val title: String
    val sub: String
    when (state.station) {
        Station.LAMINATOR -> {
            title = "Laminator Shift Details"
            sub = "Reason, Unloading module & Next stage stop"
        }
        Station.GLASS_LOADING_1 -> {
            title = "1 – Glass Loading Details"
            sub = "Downtime & Reason for Downtime (e.g., Buffer Full)"
        }
        Station.GLASS_LOADING_2 -> {
            title = "2nd Glass Loading Details"
            sub = "Reason, Downtime, Next stage stops & Output Buffer"
        }
        Station.VISUAL_INSPECTION -> {
            title = "360° Visual Inspection Details"
            sub = "Reason list, Downtime, Next stage stops, Break & Buffer"
        }
        Station.TESTING -> {
            title = "Testing Station Details"
            sub = "PP.NO., FG total, Reason items, Next stage stops & Curing inside"
        }
        Station.AUTO_FRAMING -> {
            title = "Auto Framing Details"
            sub = "Reason, Downtime & Next stage stop"
        }
        Station.FG_CREDIT -> {
            title = "FG Credit Details"
            sub = "PP No, Reason, Downtime & Next stage stop"
        }
        else -> {
            title = "Station Parameters"
            sub = "Station-specific report fields"
        }
    }

    SectionBox(title = title, subtitle = sub) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (state.station) {
                Station.LAMINATOR -> {
                    OutlinedTextField(
                        value = state.fReason,
                        onValueChange = { viewModel.updateExtraField(fReason = it) },
                        readOnly = !canEdit,
                        label = { Text("REASON") },
                        placeholder = { Text("e.g., low input") },
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = state.fUnload,
                        onValueChange = { viewModel.updateExtraField(fUnload = it) },
                        readOnly = !canEdit,
                        label = { Text("UNLOADING MODULE") },
                        placeholder = { Text("00no's") },
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = state.fNextStop,
                        onValueChange = { viewModel.updateExtraField(fNextStop = it) },
                        readOnly = !canEdit,
                        label = { Text("NEXT STAGE STOP") },
                        placeholder = { Text("Leave blank if none") },
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Station.GLASS_LOADING_1 -> {
                    OutlinedTextField(
                        value = state.fDowntime,
                        onValueChange = { viewModel.updateExtraField(fDowntime = it) },
                        readOnly = !canEdit,
                        label = { Text("DOWNTIME") },
                        placeholder = { Text("e.g., 26.8min") },
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = state.fReason,
                        onValueChange = { viewModel.updateExtraField(fReason = it) },
                        readOnly = !canEdit,
                        label = { Text("REASON FOR DOWNTIME") },
                        placeholder = { Text("e.g., Buffer Full") },
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (canEdit) {
                        QuickChipRow(
                            chips = listOf("Buffer Full" to "Buffer Full", "Low input" to "Low input", "Glass rack change" to "Glass rack change"),
                            onChipClick = { viewModel.setOrAppendReasonChip(it, append = false) }
                        )
                    }
                }

                Station.GLASS_LOADING_2 -> {
                    OutlinedTextField(
                        value = state.fReason,
                        onValueChange = { viewModel.updateExtraField(fReason = it) },
                        readOnly = !canEdit,
                        label = { Text("REASON") },
                        placeholder = { Text("e.g., Auto strip machine vaccum issue OEM observation (low input)") },
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = state.fDowntime,
                        onValueChange = { viewModel.updateExtraField(fDowntime = it) },
                        readOnly = !canEdit,
                        label = { Text("DOWNTIME") },
                        placeholder = { Text("e.g., 50.minutes") },
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = state.fNextStop,
                        onValueChange = { viewModel.updateExtraField(fNextStop = it) },
                        readOnly = !canEdit,
                        label = { Text("NEXT STAGE STOPS") },
                        placeholder = { Text("Leave blank if none") },
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = state.fBuffer,
                        onValueChange = { viewModel.updateExtraField(fBuffer = it) },
                        readOnly = !canEdit,
                        label = { Text("OUTPUT BUFFER") },
                        placeholder = { Text("Enter output buffer status") },
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Station.VISUAL_INSPECTION -> {
                    OutlinedTextField(
                        value = state.fReason,
                        onValueChange = { viewModel.updateExtraField(fReason = it) },
                        readOnly = !canEdit,
                        label = { Text("REASON") },
                        minLines = 3,
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (canEdit) {
                        QuickChipRow(
                            chips = listOf(
                                "+ MES scanner" to "*MES scanner sometime not scanning.",
                                "+ Cleaning issue" to "* More modules cleaning issue",
                                "+ JB rework" to "* Jb rework modules unloading.",
                                "+ Manual label" to "* Manual fixed label",
                                "+ Barcode shift" to "* Barcode shift modules coming after checking unloading.",
                                "+ Low input" to "* Low input"
                            ),
                            onChipClick = { viewModel.setOrAppendReasonChip(it, append = true) }
                        )
                    }
                    OutlinedTextField(
                        value = state.fDowntime,
                        onValueChange = { viewModel.updateExtraField(fDowntime = it) },
                        readOnly = !canEdit,
                        label = { Text("DOWNTIME") },
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = state.fNextStop,
                        onValueChange = { viewModel.updateExtraField(fNextStop = it) },
                        readOnly = !canEdit,
                        label = { Text("NEXT STAGE STOPS") },
                        placeholder = { Text("e.g., 10 minutes") },
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = state.fBreak,
                        onValueChange = { viewModel.updateExtraField(fBreak = it) },
                        readOnly = !canEdit,
                        label = { Text("BREAK") },
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = state.fBuffer,
                        onValueChange = { viewModel.updateExtraField(fBuffer = it) },
                        readOnly = !canEdit,
                        label = { Text("BUFFER") },
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Station.TESTING -> {
                    OutlinedTextField(
                        value = state.fPpNo,
                        onValueChange = { viewModel.updateExtraField(fPpNo = it) },
                        readOnly = !canEdit,
                        label = { Text("PP.NO.") },
                        placeholder = { Text("e.g., 400000280") },
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = state.fFgTotal,
                        onValueChange = { viewModel.updateExtraField(fFgTotal = it) },
                        readOnly = !canEdit,
                        label = { Text("FG TOTAL") },
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = state.fReason,
                        onValueChange = { viewModel.updateExtraField(fReason = it) },
                        readOnly = !canEdit,
                        label = { Text("REASON") },
                        minLines = 3,
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (canEdit) {
                        QuickChipRow(
                            chips = listOf(
                                "+ Auto sorting update" to "* auto sorting system update 15min",
                                "+ MES scanner" to "* MES scanner randomly not scanning",
                                "+ Cleaning issue" to "* all module cleaning issue"
                            ),
                            onChipClick = { viewModel.setOrAppendReasonChip(it, append = true) }
                        )
                    }
                    OutlinedTextField(
                        value = state.fNextStop,
                        onValueChange = { viewModel.updateExtraField(fNextStop = it) },
                        readOnly = !canEdit,
                        label = { Text("NEXT STAGE STOPS") },
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = state.fCuring,
                        onValueChange = { viewModel.updateExtraField(fCuring = it) },
                        readOnly = !canEdit,
                        label = { Text("CURING INSIDE") },
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Station.AUTO_FRAMING -> {
                    OutlinedTextField(
                        value = state.fReason,
                        onValueChange = { viewModel.updateExtraField(fReason = it) },
                        readOnly = !canEdit,
                        label = { Text("REASON") },
                        minLines = 2,
                        placeholder = { Text("* No input") },
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (canEdit) {
                        QuickChipRow(
                            chips = listOf("No input" to "* No input", "Framing full" to "* Framing full"),
                            onChipClick = { viewModel.setOrAppendReasonChip(it, append = false) }
                        )
                    }
                    OutlinedTextField(
                        value = state.fDowntime,
                        onValueChange = { viewModel.updateExtraField(fDowntime = it) },
                        readOnly = !canEdit,
                        label = { Text("DOWNTIME") },
                        placeholder = { Text("e.g., 24 minute") },
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = state.fNextStop,
                        onValueChange = { viewModel.updateExtraField(fNextStop = it) },
                        readOnly = !canEdit,
                        label = { Text("NEXT STAGE STOP") },
                        placeholder = { Text("Leave blank if none") },
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Station.FG_CREDIT -> {
                    OutlinedTextField(
                        value = state.fPpNo,
                        onValueChange = { viewModel.updateExtraField(fPpNo = it) },
                        readOnly = !canEdit,
                        label = { Text("PP.NO.") },
                        placeholder = { Text("e.g., 400000280") },
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth().testTag("fg_credit_pp_no")
                    )
                    OutlinedTextField(
                        value = state.fReason,
                        onValueChange = { viewModel.updateExtraField(fReason = it) },
                        readOnly = !canEdit,
                        label = { Text("REASON") },
                        minLines = 2,
                        placeholder = { Text("e.g., Palletizing / packing note") },
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (canEdit) {
                        QuickChipRow(
                            chips = listOf(
                                "FG Batch Complete" to "FG Batch Complete",
                                "Palletizing delay" to "Palletizing delay",
                                "Packing hold" to "Packing hold"
                            ),
                            onChipClick = { viewModel.setOrAppendReasonChip(it, append = false) }
                        )
                    }
                    OutlinedTextField(
                        value = state.fDowntime,
                        onValueChange = { viewModel.updateExtraField(fDowntime = it) },
                        readOnly = !canEdit,
                        label = { Text("DOWNTIME") },
                        placeholder = { Text("e.g., 15 min") },
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = state.fNextStop,
                        onValueChange = { viewModel.updateExtraField(fNextStop = it) },
                        readOnly = !canEdit,
                        label = { Text("NEXT STAGE STOP") },
                        placeholder = { Text("Leave blank if none") },
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Station.STRINGER -> Unit
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickChipRow(
    chips: List<Pair<String, String>>,
    onChipClick: (String) -> Unit
) {
    val palette = LocalSolarPalette.current
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        chips.forEach { (label, value) ->
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = palette.accentSoft,
                border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.4f)),
                modifier = Modifier.clickable { onChipClick(value) }
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.accent,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun StringerSummarySection(metrics: StationSummaryMetrics) {
    val palette = LocalSolarPalette.current
    val mt = metrics.unitModuleTotals
    val t = metrics.totalModules
    val ts = metrics.totalStrings
    val ng = metrics.totalNgStrings
    val ok = metrics.totalOkStrings

    SectionBox(title = "8-Hour Summary") {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SummaryRow("M/C Total", "01 = ${mt[0]}   02 = ${mt[1]}   03 = ${mt[2]}")
            SummaryRow("Total Modules", "${mt.joinToString(" + ")} = ${SolarCalculator.fmtInt(t)}")
            SummaryRow("Total Strings", "${SolarCalculator.fmtInt(t)} × 12 = ${SolarCalculator.fmtInt(ts)}")
            SummaryRow("Total NG Strings", SolarCalculator.fmtInt(ng), palette.ng)
            SummaryRow("Total OK Strings", "${SolarCalculator.fmtInt(ts)} − ${SolarCalculator.fmtInt(ng)} = ${SolarCalculator.fmtInt(ok)}", palette.ok)
            SummaryRow("Overall NG %", SolarCalculator.fmtPct(metrics.overallNgPercent), palette.ng)
            SummaryRow("Overall OK %", SolarCalculator.fmtPct(metrics.overallOkPercent), palette.ok)
        }
    }
}

@Composable
private fun StringerNgCalculatorSection(
    state: ShiftState,
    metrics: StationSummaryMetrics,
    viewModel: SolarViewModel,
    canEdit: Boolean
) {
    val palette = LocalSolarPalette.current
    val nt = metrics.unitNgTotals

    SectionBox(
        title = "TOTAL NG STRINGS",
        subtitle = "Sum of the 8 hourly NG values · automatic"
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SummaryRow("M/C-01", SolarCalculator.fmtInt(nt[0]))
            SummaryRow("M/C-02", SolarCalculator.fmtInt(nt[1]))
            SummaryRow("M/C-03", SolarCalculator.fmtInt(nt[2]))
            SummaryRow("TOTAL NG", SolarCalculator.fmtInt(metrics.totalNgStrings), palette.ng)

            HorizontalDivider(color = palette.line)

            Text(
                text = "NG COST CALCULATOR",
                style = MaterialTheme.typography.titleSmall,
                color = palette.accent
            )
            SummaryRow("Total NG Strings", SolarCalculator.fmtInt(metrics.totalNgStrings))
            SummaryRow("Cells / String", "6")

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Cell Price (₹)", style = MaterialTheme.typography.bodyMedium, color = palette.mute)
                OutlinedTextField(
                    value = state.cellPrice,
                    onValueChange = { viewModel.updateCellPrice(it) },
                    readOnly = !canEdit,
                    placeholder = { Text("0.00") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = solarFieldColors(),
                    modifier = Modifier
                        .widthIn(min = 110.dp, max = 140.dp)
                        .testTag("cell_price_input")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Total NG Cell Cost", style = MaterialTheme.typography.bodyMedium, color = palette.mute)
                Text(
                    text = "₹ ${SolarCalculator.fmtInr(metrics.totalNgCellCost)}",
                    style = MaterialTheme.typography.headlineSmall,
                    color = palette.ink,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            Text(
                text = "NG Strings × 6 × Cell Price = ${SolarCalculator.fmtInt(metrics.totalNgStrings)} × 6 × ${SolarCalculator.fmt2(metrics.cellPriceValue)} = ₹${SolarCalculator.fmtInr(metrics.totalNgCellCost)}",
                style = MaterialTheme.typography.bodySmall,
                color = palette.mute
            )
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String, valueColor: Color? = null) {
    val palette = LocalSolarPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = palette.mute)
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = valueColor ?: palette.ink
        )
    }
}

@Composable
fun solarFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = LocalSolarPalette.current.ink,
    unfocusedTextColor = LocalSolarPalette.current.ink,
    focusedContainerColor = LocalSolarPalette.current.inp,
    unfocusedContainerColor = LocalSolarPalette.current.inp,
    focusedBorderColor = LocalSolarPalette.current.accent,
    unfocusedBorderColor = LocalSolarPalette.current.inpBorder,
    focusedLabelColor = LocalSolarPalette.current.accent,
    unfocusedLabelColor = LocalSolarPalette.current.mute,
    cursorColor = LocalSolarPalette.current.accent
)
