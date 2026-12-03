package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableView
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.SolarCalculator
import com.example.model.JsonBackupCodec
import com.example.ui.SolarUiState
import com.example.ui.SolarViewModel
import com.example.ui.components.EmptyChartNotice
import com.example.ui.components.SectionBox
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSolarPalette
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportScreen(
    uiState: SolarUiState,
    viewModel: SolarViewModel,
    onCopyReport: () -> Unit,
    onShareWhatsApp: () -> Unit,
    onExportExcel: () -> Unit,
    onExportPdf: () -> Unit,
    onPrint: () -> Unit
) {
    val palette = LocalSolarPalette.current
    val state = uiState.shiftState
    var showEditHistory by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Unique Report Metadata & Audit Info Card
        SectionBox(
            title = "CENTRAL REPORT IDENTITY & AUDIT TRAIL",
            subtitle = "Report stays intact permanently in Central DB until manually cleared by Admin"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Report ID: ${state.effectiveReportId()}",
                    style = MaterialTheme.typography.titleSmall,
                    color = palette.accent,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "Station: ${state.station.displayName} · Date: ${JsonBackupCodec.isoToDmy(state.dateIso).ifBlank { "-" }} · Shift: ${state.shift.ifBlank { "Unassigned" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.ink,
                    fontWeight = FontWeight.SemiBold
                )
                if (state.createdByName.isNotBlank() || state.updatedByName.isNotBlank()) {
                    Text(
                        text = "Created by: ${state.createdByName.ifBlank { "-" }} (${formatReportTimestamp(state.createdAtIso)})",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.mute
                    )
                    Text(
                        text = "Last updated by: ${state.updatedByName.ifBlank { "-" }} (${formatReportTimestamp(state.updatedAtIso)})",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.mute
                    )
                }
                if (state.editHistory.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { showEditHistory = !showEditHistory }
                            .padding(vertical = 4.dp)
                    ) {
                        Icon(Icons.Filled.History, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Edit History (${state.editHistory.size} revisions)",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.accent,
                            fontWeight = FontWeight.Bold
                        )
                        Icon(
                            imageVector = if (showEditHistory) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    AnimatedVisibility(visible = showEditHistory) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.card2)
                                .border(1.dp, palette.line, RoundedCornerShape(8.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            state.editHistory.asReversed().forEach { rev ->
                                Text(
                                    text = "• $rev",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                                    color = palette.ink
                                )
                            }
                        }
                    }
                }
            }
        }

        SectionBox(
            title = "WhatsApp Production Report Preview",
            subtitle = "Formatted for direct WhatsApp sharing · Downtime reasons automatically synced"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(9.dp))
                        .background(palette.card2)
                        .border(1.dp, palette.line, RoundedCornerShape(9.dp))
                ) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .background(palette.accent)
                            .align(Alignment.CenterVertically)
                    )
                    Text(
                        text = uiState.metrics.fullReportText,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        lineHeight = 19.sp,
                        color = palette.ink,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                            .testTag("whatsapp_report_preview")
                    )
                }

                val canEdit = uiState.session.canEditProduction
                val canDelete = uiState.session.canDeleteRecords
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ActionBtn(
                        label = "Copy Report",
                        icon = Icons.Filled.ContentCopy,
                        bg = palette.accent,
                        fg = Color(0xFF051322),
                        testTag = "copy_report_button",
                        onClick = onCopyReport
                    )
                    ActionBtn(
                        label = "Share WhatsApp",
                        icon = Icons.Filled.Share,
                        bg = Color(0xFF0284C7),
                        fg = Color.White,
                        testTag = "share_report_button",
                        onClick = onShareWhatsApp
                    )
                    if (canEdit) {
                        ActionBtn(
                            label = "Sync Central",
                            icon = Icons.Filled.CloudDone,
                            bg = palette.ok,
                            fg = Color.White,
                            testTag = "sync_central_report_button",
                            onClick = { viewModel.submitCurrentReportToCentral() }
                        )
                        ActionBtn(
                            label = "Save Shift",
                            icon = Icons.Filled.Save,
                            bg = Color(0xFF0F766E),
                            fg = Color.White,
                            testTag = "save_shift_button",
                            onClick = { viewModel.requestSaveShift() }
                        )
                        ActionBtn(
                            label = "New Shift",
                            icon = Icons.Filled.Add,
                            bg = Color(0xFF0284C7),
                            fg = Color.White,
                            testTag = "new_shift_button",
                            onClick = { viewModel.requestNewShift() }
                        )
                    }
                    ActionBtn(
                        label = "Excel (.xlsx)",
                        icon = Icons.Filled.TableView,
                        bg = Color(0xFF334155),
                        fg = Color.White,
                        testTag = "export_excel_button",
                        onClick = onExportExcel
                    )
                    ActionBtn(
                        label = "PDF Report",
                        icon = Icons.Filled.PictureAsPdf,
                        bg = Color(0xFF334155),
                        fg = Color.White,
                        testTag = "export_pdf_button",
                        onClick = onExportPdf
                    )
                    ActionBtn(
                        label = "Print",
                        icon = Icons.Filled.Print,
                        bg = Color(0xFF334155),
                        fg = Color.White,
                        testTag = "print_report_button",
                        onClick = onPrint
                    )
                    if (canDelete) {
                        ActionBtn(
                            label = "Admin Clear",
                            icon = Icons.Filled.Delete,
                            bg = palette.ng,
                            fg = Color.White,
                            testTag = "clear_shift_button",
                            onClick = { viewModel.requestAdminClearActiveReport() }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArchiveScreen(
    uiState: SolarUiState,
    viewModel: SolarViewModel,
    onExportBackupJson: () -> Unit,
    onImportBackupJson: () -> Unit,
    onExportExcel: () -> Unit,
    onExportPdf: () -> Unit
) {
    val palette = LocalSolarPalette.current
    val canDelete = uiState.session.canDeleteRecords
    val canEdit = uiState.session.canEditProduction

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SectionBox(
            title = "Backup & Export",
            subtitle = "Central database is single source of truth; export or restore JSON backups anytime"
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActionBtn(
                    label = "Save Backup (.json)",
                    icon = Icons.Filled.Download,
                    bg = palette.ok,
                    fg = Color.White,
                    testTag = "save_backup_json_button",
                    onClick = onExportBackupJson
                )
                if (canEdit) {
                    ActionBtn(
                        label = "Load Backup (.json)",
                        icon = Icons.Filled.UploadFile,
                        bg = Color(0xFF334155),
                        fg = Color.White,
                        testTag = "load_backup_json_button",
                        onClick = onImportBackupJson
                    )
                }
                ActionBtn(
                    label = "Excel (.xlsx)",
                    icon = Icons.Filled.TableView,
                    bg = Color(0xFF0284C7),
                    fg = Color.White,
                    testTag = "archive_excel_button",
                    onClick = onExportExcel
                )
                ActionBtn(
                    label = "PDF Report",
                    icon = Icons.Filled.PictureAsPdf,
                    bg = Color(0xFF334155),
                    fg = Color.White,
                    testTag = "archive_pdf_button",
                    onClick = onExportPdf
                )
            }
        }

        // Central Production Reports (Permanent Database Archive)
        SectionBox(
            title = "Central Production Reports (${uiState.productionReports.size})",
            subtitle = "Permanent database records across all dates & shifts · Manual Admin deletion only"
        ) {
            if (uiState.productionReports.isEmpty()) {
                EmptyChartNotice("No central production reports saved yet. Enter data on any station to create one.")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    uiState.productionReports.forEach { doc ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = palette.card2,
                            border = BorderStroke(1.dp, palette.line)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${doc.stationDisplayName} · ${doc.dateDmy.ifBlank { doc.dateIso }} · Shift ${doc.shift.ifBlank { "-" }}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.ink
                                    )
                                    Text(
                                        text = "${doc.effectiveReportId()} · Out: ${SolarCalculator.fmtInt(doc.totalOutput)} · By ${doc.updatedByName.ifBlank { doc.createdByName }}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = palette.mute
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Button(
                                        onClick = { viewModel.openCentralReport(doc) },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.testTag("load_central_report_${doc.effectiveReportId()}")
                                    ) {
                                        Icon(Icons.Filled.Restore, contentDescription = "Open", modifier = Modifier.padding(end = 4.dp))
                                        Text("Open", style = MaterialTheme.typography.labelMedium)
                                    }
                                    if (canDelete) {
                                        Button(
                                            onClick = { viewModel.requestAdminDeleteCentralReport(doc) },
                                            colors = ButtonDefaults.buttonColors(containerColor = palette.ng),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.testTag("delete_central_report_${doc.effectiveReportId()}")
                                        ) {
                                            Icon(Icons.Filled.Delete, contentDescription = "Delete Report")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        SectionBox(
            title = "Saved Shifts (${uiState.savedShifts.size})",
            subtitle = "Manual shift snapshots synced across authorized accounts"
        ) {
            if (uiState.savedShifts.isEmpty()) {
                EmptyChartNotice("No saved shift snapshots yet. Tap Save Shift or New Shift to store one.")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    uiState.savedShifts.forEach { entry ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = palette.card2,
                            border = BorderStroke(1.dp, palette.line)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = entry.displayLabel(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.ink,
                                    modifier = Modifier.weight(1f)
                                )
                                if (canEdit || canDelete) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (canEdit) {
                                            Button(
                                                onClick = { viewModel.requestLoadSavedShift(entry) },
                                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier.testTag("load_shift_${entry.id}")
                                            ) {
                                                Icon(Icons.Filled.Restore, contentDescription = "Load", modifier = Modifier.padding(end = 4.dp))
                                                Text("Load", style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                        if (canDelete) {
                                            Button(
                                                onClick = { viewModel.requestDeleteSavedShift(entry) },
                                                colors = ButtonDefaults.buttonColors(containerColor = palette.ng),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier.testTag("delete_shift_${entry.id}")
                                            ) {
                                                Icon(Icons.Filled.Delete, contentDescription = "Delete")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionBtn(
    label: String,
    icon: ImageVector,
    bg: Color,
    fg: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = bg, contentColor = fg),
        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 9.dp),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.testTag(testTag)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
    }
}

private fun formatReportTimestamp(iso: String): String {
    if (iso.isBlank()) return "–"
    return runCatching {
        Instant.parse(iso)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a"))
    }.getOrDefault(iso.take(19))
}

