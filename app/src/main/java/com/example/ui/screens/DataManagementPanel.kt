package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.SolarCalculator
import com.example.model.JsonBackupCodec
import com.example.model.ShiftState
import com.example.model.Station
import com.example.ui.SolarUiState
import com.example.ui.SolarViewModel
import com.example.ui.components.EmptyChartNotice
import com.example.ui.components.SectionBox
import com.example.ui.theme.LocalSolarPalette
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DataManagementPanel(
    uiState: SolarUiState,
    viewModel: SolarViewModel
) {
    val palette = LocalSolarPalette.current
    var deleteReason by rememberSaveable { mutableStateOf("") }

    // 1. Selected Central Report picker state
    var reportMenuOpen by remember { mutableStateOf(false) }
    var selectedReportId by rememberSaveable { mutableStateOf("") }
    val selectedReport = remember(uiState.productionReports, selectedReportId) {
        uiState.productionReports.firstOrNull { it.effectiveReportId() == selectedReportId }
            ?: uiState.productionReports.firstOrNull()
    }

    // 2. Selected Record (Central Report or Saved Shift) picker state
    var recordSourceIsCentral by rememberSaveable { mutableStateOf(false) }
    var recordMenuOpen by remember { mutableStateOf(false) }
    var selectedSavedId by rememberSaveable { mutableStateOf("") }
    val selectedSavedShift = remember(uiState.savedShifts, selectedSavedId) {
        uiState.savedShifts.firstOrNull { it.id == selectedSavedId } ?: uiState.savedShifts.firstOrNull()
    }

    // 3. Date Data picker state
    var targetDateIso by rememberSaveable { mutableStateOf(ShiftState.todayIso()) }
    var datePickerOpen by remember { mutableStateOf(false) }

    // 4. Shift Data picker state
    var targetShift by rememberSaveable { mutableStateOf("A") }
    var shiftMenuOpen by remember { mutableStateOf(false) }
    var restrictShiftToDate by rememberSaveable { mutableStateOf(false) }

    // 5. Station Data picker state
    var targetStation by rememberSaveable { mutableStateOf(Station.STRINGER) }
    var stationMenuOpen by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SectionBox(
            title = "DATA MANAGEMENT",
            subtitle = "Admin-only manual database clear tools · Automatic deletion is permanently disabled"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.warnSoft,
                    border = BorderStroke(1.dp, palette.warn)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = palette.warn, modifier = Modifier.size(20.dp))
                        Text(
                            text = "Production reports never expire or auto-delete. Only Admin actions below can remove central records, and every deletion is recorded in the Audit Log.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.ink
                        )
                    }
                }

                OutlinedTextField(
                    value = deleteReason,
                    onValueChange = { deleteReason = it },
                    label = { Text("DELETION REASON (RECORDED IN AUDIT LOG)") },
                    placeholder = { Text("e.g., Duplicate test entry / wrong shift date") },
                    singleLine = true,
                    colors = solarFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("data_mgmt_reason_input")
                )

                HorizontalDivider(color = palette.line)

                // 1. CLEAR SELECTED REPORT
                Text("1. Clear Selected Report", style = MaterialTheme.typography.titleSmall, color = palette.accent)
                ExposedDropdownMenuBox(
                    expanded = reportMenuOpen,
                    onExpandedChange = { reportMenuOpen = it }
                ) {
                    val label = selectedReport?.let {
                        "${it.stationDisplayName} · ${it.dateDmy.ifBlank { it.dateIso }} · Shift ${it.shift.ifBlank { "-" }} (${SolarCalculator.fmtInt(it.totalOutput)})"
                    } ?: "No central reports available"
                    OutlinedTextField(
                        value = label,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("SELECT REPORT") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = reportMenuOpen) },
                        colors = solarFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = reportMenuOpen,
                        onDismissRequest = { reportMenuOpen = false }
                    ) {
                        uiState.productionReports.forEach { doc ->
                            DropdownMenuItem(
                                text = {
                                    Text("${doc.effectiveReportId()} · ${doc.stationDisplayName} (${doc.totalOutput})")
                                },
                                onClick = {
                                    selectedReportId = doc.effectiveReportId()
                                    reportMenuOpen = false
                                }
                            )
                        }
                    }
                }
                Button(
                    onClick = {
                        selectedReport?.let { doc ->
                            viewModel.requestAdminClearSelectedReport(doc, deleteReason)
                        }
                    },
                    enabled = selectedReport != null,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.ng, contentColor = Color.White),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().testTag("btn_clear_selected_report")
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Clear Selected Report", fontWeight = FontWeight.Bold)
                }

                HorizontalDivider(color = palette.line)

                // 2. DELETE SELECTED RECORD (Central Report or Saved Shift)
                Text("2. Delete Selected Record", style = MaterialTheme.typography.titleSmall, color = palette.accent)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !recordSourceIsCentral,
                        onClick = { recordSourceIsCentral = false },
                        label = { Text("Saved Shift (${uiState.savedShifts.size})", fontWeight = FontWeight.Bold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.accentSoft,
                            selectedLabelColor = palette.accent
                        )
                    )
                    FilterChip(
                        selected = recordSourceIsCentral,
                        onClick = { recordSourceIsCentral = true },
                        label = { Text("Central Report (${uiState.productionReports.size})", fontWeight = FontWeight.Bold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.accentSoft,
                            selectedLabelColor = palette.accent
                        )
                    )
                }
                ExposedDropdownMenuBox(
                    expanded = recordMenuOpen,
                    onExpandedChange = { recordMenuOpen = it }
                ) {
                    val recLabel = if (recordSourceIsCentral) {
                        selectedReport?.let { "${it.effectiveReportId()} · ${it.stationDisplayName}" } ?: "No central reports"
                    } else {
                        selectedSavedShift?.displayLabel() ?: "No saved shifts"
                    }
                    OutlinedTextField(
                        value = recLabel,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("SELECT RECORD") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = recordMenuOpen) },
                        colors = solarFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = recordMenuOpen,
                        onDismissRequest = { recordMenuOpen = false }
                    ) {
                        if (recordSourceIsCentral) {
                            uiState.productionReports.forEach { doc ->
                                DropdownMenuItem(
                                    text = { Text("${doc.effectiveReportId()} · ${doc.stationDisplayName}") },
                                    onClick = {
                                        selectedReportId = doc.effectiveReportId()
                                        recordMenuOpen = false
                                    }
                                )
                            }
                        } else {
                            uiState.savedShifts.forEach { entry ->
                                DropdownMenuItem(
                                    text = { Text(entry.displayLabel()) },
                                    onClick = {
                                        selectedSavedId = entry.id
                                        recordMenuOpen = false
                                    }
                                )
                            }
                        }
                    }
                }
                val canDeleteSelectedRecord = if (recordSourceIsCentral) selectedReport != null else selectedSavedShift != null
                Button(
                    onClick = {
                        if (recordSourceIsCentral) {
                            selectedReport?.let { doc ->
                                viewModel.requestAdminDeleteSelectedRecord(
                                    isCentralReport = true,
                                    docId = doc.effectiveReportId(),
                                    label = "${doc.stationDisplayName} (${doc.effectiveReportId()})",
                                    reason = deleteReason
                                )
                            }
                        } else {
                            selectedSavedShift?.let { entry ->
                                viewModel.requestAdminDeleteSelectedRecord(
                                    isCentralReport = false,
                                    docId = entry.id,
                                    label = entry.displayLabel(),
                                    reason = deleteReason
                                )
                            }
                        }
                    },
                    enabled = canDeleteSelectedRecord,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.ng, contentColor = Color.White),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().testTag("btn_delete_selected_record")
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Delete Selected Record", fontWeight = FontWeight.Bold)
                }

                HorizontalDivider(color = palette.line)

                // 3. CLEAR DATE DATA
                Text("3. Clear Date Data", style = MaterialTheme.typography.titleSmall, color = palette.accent)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { datePickerOpen = true }
                ) {
                    OutlinedTextField(
                        value = "${JsonBackupCodec.isoToDmy(targetDateIso)} ($targetDateIso)",
                        onValueChange = {},
                        readOnly = true,
                        enabled = false,
                        label = { Text("TARGET DATE") },
                        trailingIcon = { Icon(Icons.Filled.CalendarToday, contentDescription = "Pick Date") },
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
                Button(
                    onClick = { viewModel.requestAdminClearDateData(targetDateIso, deleteReason) },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.ng, contentColor = Color.White),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().testTag("btn_clear_date_data")
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Clear Date Data", fontWeight = FontWeight.Bold)
                }

                HorizontalDivider(color = palette.line)

                // 4. CLEAR SHIFT DATA
                Text("4. Clear Shift Data", style = MaterialTheme.typography.titleSmall, color = palette.accent)
                ExposedDropdownMenuBox(
                    expanded = shiftMenuOpen,
                    onExpandedChange = { shiftMenuOpen = it }
                ) {
                    OutlinedTextField(
                        value = "Shift $targetShift",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("SELECT SHIFT") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = shiftMenuOpen) },
                        colors = solarFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = shiftMenuOpen,
                        onDismissRequest = { shiftMenuOpen = false }
                    ) {
                        listOf("A", "B", "C").forEach { code ->
                            DropdownMenuItem(
                                text = { Text("Shift $code", fontWeight = FontWeight.Bold) },
                                onClick = {
                                    targetShift = code
                                    shiftMenuOpen = false
                                }
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (restrictShiftToDate) "Only on ${JsonBackupCodec.isoToDmy(targetDateIso)}" else "Across ALL dates for Shift $targetShift",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.mute,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = restrictShiftToDate, onCheckedChange = { restrictShiftToDate = it })
                }
                Button(
                    onClick = {
                        viewModel.requestAdminClearShiftData(
                            shift = targetShift,
                            dateIsoFilter = if (restrictShiftToDate) targetDateIso else "",
                            reason = deleteReason
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.ng, contentColor = Color.White),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().testTag("btn_clear_shift_data")
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Clear Shift Data", fontWeight = FontWeight.Bold)
                }

                HorizontalDivider(color = palette.line)

                // 5. CLEAR STATION DATA
                Text("5. Clear Station Data", style = MaterialTheme.typography.titleSmall, color = palette.accent)
                ExposedDropdownMenuBox(
                    expanded = stationMenuOpen,
                    onExpandedChange = { stationMenuOpen = it }
                ) {
                    OutlinedTextField(
                        value = targetStation.displayName,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("SELECT STATION (ALL 8 STATIONS)") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = stationMenuOpen) },
                        colors = solarFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = stationMenuOpen,
                        onDismissRequest = { stationMenuOpen = false }
                    ) {
                        Station.entries.forEach { stn ->
                            DropdownMenuItem(
                                text = { Text(stn.displayName, fontWeight = FontWeight.Bold) },
                                onClick = {
                                    targetStation = stn
                                    stationMenuOpen = false
                                }
                            )
                        }
                    }
                }
                Button(
                    onClick = { viewModel.requestAdminClearStationData(targetStation, deleteReason) },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.ng, contentColor = Color.White),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().testTag("btn_clear_station_data")
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Clear Station Data", fontWeight = FontWeight.Bold)
                }

                HorizontalDivider(color = palette.line)

                // 6. CLEAR ALL DATA (DOUBLE CONFIRMATION)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.ngSoft,
                    border = BorderStroke(1.dp, palette.ng)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "6. Clear All Data (Double Confirmation Required)",
                            style = MaterialTheme.typography.titleSmall,
                            color = palette.ng,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Permanently deletes ALL central production reports, saved shifts, and live station boards across the plant.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.ink
                        )
                        Button(
                            onClick = { viewModel.requestAdminClearAllData(deleteReason) },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.ng, contentColor = Color.White),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(vertical = 11.dp),
                            modifier = Modifier.fillMaxWidth().testTag("btn_clear_all_data")
                        ) {
                            Icon(Icons.Filled.DeleteForever, contentDescription = null, modifier = Modifier.size(19.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Clear All Data", fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }
        }

        // DELETION AUDIT LOG
        SectionBox(
            title = "DELETION AUDIT LOG (${uiState.auditLogs.size})",
            subtitle = "Immutable record of who deleted what, when, and why"
        ) {
            if (uiState.auditLogs.isEmpty()) {
                EmptyChartNotice("No manual deletions logged.")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    uiState.auditLogs.forEach { log ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = palette.card2,
                            border = BorderStroke(1.dp, palette.line)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Icon(Icons.Filled.History, contentDescription = null, tint = palette.ng, modifier = Modifier.size(16.dp))
                                        Text(
                                            text = log.action,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = palette.ng,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                    Surface(shape = RoundedCornerShape(999.dp), color = palette.ngSoft) {
                                        Text(
                                            text = "${log.recordCount} deleted",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = palette.ng,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "Record: ${log.deletedRecord}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.ink
                                )
                                Text(
                                    text = "Deleted by: ${log.deletedByName} (@${log.deletedByUsername}) · ${formatAuditTime(log.deletedAtIso)}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                    color = palette.mute
                                )
                                if (log.reason.isNotBlank()) {
                                    Text(
                                        text = "Reason: ${log.reason}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = palette.accent
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (datePickerOpen) {
        val initMillis = runCatching {
            java.time.LocalDate.parse(targetDateIso)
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
                            targetDateIso = Instant.ofEpochMilli(millis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                                .format(DateTimeFormatter.ISO_LOCAL_DATE)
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

private fun formatAuditTime(iso: String): String {
    if (iso.isBlank()) return "–"
    return runCatching {
        Instant.parse(iso)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a"))
    }.getOrDefault(iso.take(19))
}
