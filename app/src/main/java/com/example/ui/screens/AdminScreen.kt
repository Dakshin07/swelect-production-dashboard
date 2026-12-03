package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.remote.AccountStatus
import com.example.data.remote.LoginRequestDoc
import com.example.data.remote.MASTER_ADMIN_USER_ID
import com.example.data.remote.ManagedUserDoc
import com.example.data.remote.RequestStatus
import com.example.data.remote.UserRole
import com.example.model.Station
import com.example.ui.SolarUiState
import com.example.ui.SolarViewModel
import com.example.ui.components.EmptyChartNotice
import com.example.ui.components.SectionBox
import com.example.ui.theme.LocalSolarPalette
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminScreen(
    uiState: SolarUiState,
    viewModel: SolarViewModel
) {
    val palette = LocalSolarPalette.current
    val session = uiState.session
    val isMaster = session.canManageUsers
    val pendingCount = uiState.loginRequests.count { it.status == RequestStatus.PENDING.name }

    val subTabs = remember(isMaster) {
        if (isMaster) {
            listOf("Login Requests", "User Directory", "Data Management", "Station Targets", "App Settings")
        } else {
            listOf("Data Management", "Station Targets", "App Settings")
        }
    }
    var selectedSubTab by rememberSaveable { mutableIntStateOf(0) }
    val clampedTab = selectedSubTab.coerceIn(0, subTabs.lastIndex)

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SectionBox(
            title = if (isMaster) "USER & DATA MANAGEMENT" else "DATA MANAGEMENT, TARGETS & SETTINGS",
            subtitle = if (isMaster) {
                "Master Admin ($MASTER_ADMIN_USER_ID) · Login Requests, Users, Data Management, Targets & Settings"
            } else {
                "Admin · Data Management, Station Targets & Plant Configuration"
            },
            headerAction = {
                if (isMaster && pendingCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = palette.warn,
                        modifier = Modifier.testTag("pending_requests_badge")
                    ) {
                        Text(
                            text = "$pendingCount Pending",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                subTabs.forEachIndexed { idx, label ->
                    val selected = clampedTab == idx
                    val displayLabel = if (label == "Login Requests" && pendingCount > 0) {
                        "$label ($pendingCount)"
                    } else label
                    FilterChip(
                        selected = selected,
                        onClick = { selectedSubTab = idx },
                        label = { Text(displayLabel, fontWeight = FontWeight.Bold) },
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
                        modifier = Modifier.testTag("admin_subtab_${idx}")
                    )
                }
            }
        }

        if (isMaster) {
            when (clampedTab) {
                0 -> LoginRequestsPanel(uiState, viewModel)
                1 -> UserDirectoryPanel(uiState, viewModel)
                2 -> DataManagementPanel(uiState, viewModel)
                3 -> StationTargetsPanel(uiState, viewModel)
                else -> AppSettingsPanel(uiState, viewModel)
            }
        } else {
            when (clampedTab) {
                0 -> DataManagementPanel(uiState, viewModel)
                1 -> StationTargetsPanel(uiState, viewModel)
                else -> AppSettingsPanel(uiState, viewModel)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LoginRequestsPanel(
    uiState: SolarUiState,
    viewModel: SolarViewModel
) {
    val palette = LocalSolarPalette.current
    var filterStatus by rememberSaveable { mutableStateOf("ALL") }
    var editingRequest by remember { mutableStateOf<LoginRequestDoc?>(null) }
    var rejectTarget by remember { mutableStateOf<LoginRequestDoc?>(null) }

    val filtered = remember(uiState.loginRequests, filterStatus) {
        if (filterStatus == "ALL") uiState.loginRequests
        else uiState.loginRequests.filter { it.status == filterStatus }
    }

    SectionBox(
        title = "LOGIN REQUESTS",
        subtitle = "Review employee access requests before granting dashboard access"
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("ALL" to "All", "PENDING" to "Pending", "APPROVED" to "Approved", "REJECTED" to "Rejected")
                    .forEach { (code, label) ->
                        val selected = filterStatus == code
                        FilterChip(
                            selected = selected,
                            onClick = { filterStatus = code },
                            label = { Text(label, fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = palette.card2,
                                labelColor = palette.mute,
                                selectedContainerColor = palette.accentSoft,
                                selectedLabelColor = palette.accent
                            )
                        )
                    }
            }

            if (filtered.isEmpty()) {
                EmptyChartNotice("No login requests matching '$filterStatus'.")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    filtered.forEach { req ->
                        LoginRequestCard(
                            req = req,
                            onApprove = { role -> viewModel.approveLoginRequest(req, role) },
                            onReject = { rejectTarget = req },
                            onEdit = { editingRequest = req }
                        )
                    }
                }
            }
        }
    }

    editingRequest?.let { req ->
        EditRequestDialog(
            req = req,
            onDismiss = { editingRequest = null },
            onSave = { name, empId, dept, desig, mobile, username, role, note ->
                viewModel.editLoginRequest(req.requesterUid, name, empId, dept, desig, mobile, username, role, note)
                editingRequest = null
            }
        )
    }

    rejectTarget?.let { req ->
        var note by remember { mutableStateOf(req.adminNote) }
        AlertDialog(
            onDismissRequest = { rejectTarget = null },
            containerColor = palette.card,
            titleContentColor = palette.ink,
            textContentColor = palette.ink,
            title = { Text("Reject Access Request", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Reject login request for ${req.employeeName} (${req.username})?", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("Rejection Note (Optional)") },
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.rejectLoginRequest(req, note)
                        rejectTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.ng, contentColor = Color.White)
                ) {
                    Text("REJECT", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { rejectTarget = null }) {
                    Text("CANCEL", color = palette.mute)
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LoginRequestCard(
    req: LoginRequestDoc,
    onApprove: (UserRole) -> Unit,
    onReject: () -> Unit,
    onEdit: () -> Unit
) {
    val palette = LocalSolarPalette.current
    var selectedRole by remember(req.requesterUid, req.requestedRole) {
        mutableStateOf(UserRole.fromRaw(req.requestedRole))
    }

    val (statusBg, statusFg) = when (RequestStatus.fromRaw(req.status)) {
        RequestStatus.PENDING -> palette.warnSoft to palette.warn
        RequestStatus.APPROVED -> palette.okSoft to palette.ok
        RequestStatus.REJECTED -> palette.ngSoft to palette.ng
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.card2,
        border = BorderStroke(1.dp, palette.line)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = req.employeeName,
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.ink,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "${req.employeeId} · @${req.username}",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.accent,
                        fontWeight = FontWeight.Bold
                    )
                }
                Surface(shape = RoundedCornerShape(999.dp), color = statusBg) {
                    Text(
                        text = req.status,
                        style = MaterialTheme.typography.labelMedium,
                        color = statusFg,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            if (req.passwordResetRequested) {
                Surface(shape = RoundedCornerShape(8.dp), color = palette.warnSoft) {
                    Text(
                        text = "PASSWORD RESET REQUESTED",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.warn,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = "Dept: ${req.department} · Designation: ${req.designation} · Mobile: ${req.mobileNumber}",
                style = MaterialTheme.typography.bodySmall,
                color = palette.mute
            )
            Text(
                text = "Requested Role: ${req.requestedRole} · Requested: ${formatTimestamp(req.requestedAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = palette.ink
            )
            Text(
                text = "Reason: ${req.reasonMessage}",
                style = MaterialTheme.typography.bodySmall,
                color = palette.mute
            )
            if (req.adminNote.isNotBlank()) {
                Text(
                    text = "Admin Note: ${req.adminNote}",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.accent
                )
            }

            HorizontalDivider(color = palette.line)

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Assign Role:", style = MaterialTheme.typography.labelMedium, color = palette.mute)
                UserRole.requestableRoles.forEach { r ->
                    val sel = selectedRole == r
                    FilterChip(
                        selected = sel,
                        onClick = { selectedRole = r },
                        label = { Text(r.name, style = MaterialTheme.typography.labelMedium) }
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onApprove(selectedRole) },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.ok, contentColor = Color.White),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                    modifier = Modifier.testTag("approve_req_${req.requesterUid}")
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("APPROVE", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onReject,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.ng, contentColor = Color.White),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                    modifier = Modifier.testTag("reject_req_${req.requesterUid}")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("REJECT", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onEdit,
                    border = BorderStroke(1.dp, palette.accent),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                    modifier = Modifier.testTag("edit_req_${req.requesterUid}")
                ) {
                    Icon(Icons.Filled.Edit, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("EDIT", style = MaterialTheme.typography.labelMedium, color = palette.accent)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UserDirectoryPanel(
    uiState: SolarUiState,
    viewModel: SolarViewModel
) {
    val palette = LocalSolarPalette.current
    var editingUser by remember { mutableStateOf<ManagedUserDoc?>(null) }
    var resetPwUser by remember { mutableStateOf<ManagedUserDoc?>(null) }

    SectionBox(
        title = "USER DIRECTORY",
        subtitle = "Manage approved users, roles, account status, and password resets"
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Protected Master Admin Card
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = palette.accentSoft,
                border = BorderStroke(1.dp, palette.accent)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Filled.Shield, contentDescription = null, tint = palette.accent, modifier = Modifier.size(26.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "$MASTER_ADMIN_USER_ID · Master Admin",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.ink,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Single Protected Master Admin Account · Cannot be modified or deleted by normal users",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.mute
                        )
                    }
                }
            }

            if (uiState.managedUsers.isEmpty()) {
                EmptyChartNotice("No approved employee accounts yet. Approve a pending request to activate a user.")
            } else {
                uiState.managedUsers.forEach { user ->
                    val statusColor = if (user.enabled && user.status == AccountStatus.APPROVED.name) palette.ok else palette.ng
                    val statusSoft = if (user.enabled && user.status == AccountStatus.APPROVED.name) palette.okSoft else palette.ngSoft

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.card2,
                        border = BorderStroke(1.dp, palette.line)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = user.employeeName,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = palette.ink,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Text(
                                        text = "${user.employeeId} · @${user.username} · Role: ${user.role}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = palette.accent,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Surface(shape = RoundedCornerShape(999.dp), color = statusSoft) {
                                    Text(
                                        text = if (user.enabled) "ACTIVE" else "DISABLED",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = statusColor,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            if (user.passwordResetRequested) {
                                Surface(shape = RoundedCornerShape(8.dp), color = palette.warnSoft) {
                                    Text(
                                        text = "PASSWORD RESET REQUESTED BY USER",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = palette.warn,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            Text(
                                text = "Dept: ${user.department} · Designation: ${user.designation} · Mobile: ${user.mobileNumber}",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.mute
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { editingUser = user },
                                    border = BorderStroke(1.dp, palette.accent),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Filled.Edit, contentDescription = null, tint = palette.accent, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("EDIT / ROLE", style = MaterialTheme.typography.labelMedium, color = palette.accent)
                                }
                                Button(
                                    onClick = { viewModel.toggleUserEnabled(user, !user.enabled) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (user.enabled) palette.warn else palette.ok,
                                        contentColor = Color.White
                                    ),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = if (user.enabled) Icons.Filled.Block else Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = if (user.enabled) "DISABLE" else "ENABLE",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                OutlinedButton(
                                    onClick = { resetPwUser = user },
                                    border = BorderStroke(1.dp, palette.warn),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Filled.Key, contentDescription = null, tint = palette.warn, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("RESET PW", style = MaterialTheme.typography.labelMedium, color = palette.warn)
                                }
                                Button(
                                    onClick = { viewModel.requestDeleteUser(user) },
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.ng, contentColor = Color.White),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("DELETE", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingUser?.let { user ->
        EditManagedUserDialog(
            user = user,
            onDismiss = { editingUser = null },
            onSave = { name, empId, dept, desig, mobile, username, role, enabled ->
                viewModel.updateManagedUser(user.uid, name, empId, dept, desig, mobile, username, role, enabled)
                editingUser = null
            }
        )
    }

    resetPwUser?.let { user ->
        var newPw by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { resetPwUser = null },
            containerColor = palette.card,
            titleContentColor = palette.ink,
            textContentColor = palette.ink,
            title = { Text("Reset Password for @${user.username}", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newPw,
                    onValueChange = { newPw = it },
                    label = { Text("New Password (min 6 chars)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    colors = solarFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.resetManagedUserPassword(user.uid, newPw)
                        resetPwUser = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color(0xFF051322))
                ) {
                    Text("UPDATE PASSWORD", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { resetPwUser = null }) {
                    Text("CANCEL", color = palette.mute)
                }
            }
        )
    }
}

@Composable
private fun StationTargetsPanel(
    uiState: SolarUiState,
    viewModel: SolarViewModel
) {
    val palette = LocalSolarPalette.current
    val settings = uiState.globalSettings
    val targetEdits = remember { mutableStateMapOf<String, List<String>>() }

    LaunchedEffect(settings.stationTargets) {
        Station.entries.forEach { stn ->
            val current = settings.stationTargets[stn.name].orEmpty()
            targetEdits[stn.name] = List(stn.unitCount) { idx -> current.getOrElse(idx) { "" } }
        }
    }

    SectionBox(
        title = "STATION TARGETS",
        subtitle = "Configure default hourly targets per unit across all ${Station.entries.size} stations (including FG CREDIT)"
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Station.entries.forEach { stn ->
                val list = targetEdits[stn.name] ?: List(stn.unitCount) { "" }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.card2,
                    border = BorderStroke(1.dp, palette.line)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stn.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            color = palette.accent
                        )
                        stn.unitNames.forEachIndexed { idx, unitName ->
                            OutlinedTextField(
                                value = list.getOrElse(idx) { "" },
                                onValueChange = { next ->
                                    val filtered = next.filter { it.isDigit() || it == '.' }
                                    val updated = List(stn.unitCount) { i ->
                                        if (i == idx) filtered else list.getOrElse(i) { "" }
                                    }
                                    targetEdits[stn.name] = updated
                                },
                                label = { Text("$unitName Default Target / hr") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                colors = solarFieldColors(),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            Button(
                onClick = {
                    viewModel.saveStationTargets(targetEdits.toMap())
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color(0xFF051322)),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().testTag("save_station_targets_button")
            ) {
                Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("SAVE STATION TARGETS", fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

@Composable
private fun AppSettingsPanel(
    uiState: SolarUiState,
    viewModel: SolarViewModel
) {
    val palette = LocalSolarPalette.current
    val settings = uiState.globalSettings

    var plantName by remember(settings.plantName) { mutableStateOf(settings.plantName) }
    var defaultCellPrice by remember(settings.defaultCellPrice) { mutableStateOf(settings.defaultCellPrice) }
    var allowSample by remember(settings.allowSampleLoader) { mutableStateOf(settings.allowSampleLoader) }

    var curAdminPw by remember { mutableStateOf("") }
    var newAdminPw by remember { mutableStateOf("") }
    var confirmAdminPw by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SectionBox(
            title = "APPLICATION SETTINGS",
            subtitle = "Plant metadata and shift operation preferences"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = plantName,
                    onValueChange = { plantName = it },
                    label = { Text("PLANT / FACILITY NAME") },
                    singleLine = true,
                    colors = solarFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = defaultCellPrice,
                    onValueChange = { defaultCellPrice = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text("DEFAULT CELL PRICE (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    colors = solarFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Allow 'Load Sample' Data Button", style = MaterialTheme.typography.bodyMedium, color = palette.ink, fontWeight = FontWeight.Bold)
                        Text("Enable or hide sample shift population in Entry screen", style = MaterialTheme.typography.bodySmall, color = palette.mute)
                    }
                    Switch(checked = allowSample, onCheckedChange = { allowSample = it })
                }
                Button(
                    onClick = {
                        viewModel.saveAppSettings(plantName, defaultCellPrice, allowSample)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color(0xFF051322)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().testTag("save_app_settings_button")
                ) {
                    Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("SAVE APPLICATION SETTINGS", fontWeight = FontWeight.ExtraBold)
                }
            }
        }

        if (uiState.session.canManageUsers) {
            SectionBox(
                title = "MASTER ADMIN SECURITY",
                subtitle = "Rotate Master Admin ($MASTER_ADMIN_USER_ID) portal password"
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = curAdminPw,
                        onValueChange = { curAdminPw = it },
                        label = { Text("Current Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newAdminPw,
                        onValueChange = { newAdminPw = it },
                        label = { Text("New Password (min 6 chars)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmAdminPw,
                        onValueChange = { confirmAdminPw = it },
                        label = { Text("Confirm New Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            if (newAdminPw != confirmAdminPw) {
                                viewModel.showFeedback("New passwords do not match.")
                            } else {
                                viewModel.updateMasterAdminPassword(curAdminPw, newAdminPw)
                                curAdminPw = ""
                                newAdminPw = ""
                                confirmAdminPw = ""
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.warn, contentColor = Color.White),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("UPDATE MASTER ADMIN PASSWORD", fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditRequestDialog(
    req: LoginRequestDoc,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, String, UserRole, String) -> Unit
) {
    val palette = LocalSolarPalette.current
    var name by remember { mutableStateOf(req.employeeName) }
    var empId by remember { mutableStateOf(req.employeeId) }
    var dept by remember { mutableStateOf(req.department) }
    var desig by remember { mutableStateOf(req.designation) }
    var mobile by remember { mutableStateOf(req.mobileNumber) }
    var username by remember { mutableStateOf(req.username) }
    var role by remember { mutableStateOf(UserRole.fromRaw(req.requestedRole)) }
    var note by remember { mutableStateOf(req.adminNote) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.card,
        titleContentColor = palette.ink,
        textContentColor = palette.ink,
        title = { Text("Edit Request Details", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Employee Name") }, singleLine = true, colors = solarFieldColors())
                OutlinedTextField(value = empId, onValueChange = { empId = it }, label = { Text("Employee ID") }, singleLine = true, colors = solarFieldColors())
                OutlinedTextField(value = dept, onValueChange = { dept = it }, label = { Text("Department") }, singleLine = true, colors = solarFieldColors())
                OutlinedTextField(value = desig, onValueChange = { desig = it }, label = { Text("Designation") }, singleLine = true, colors = solarFieldColors())
                OutlinedTextField(value = mobile, onValueChange = { mobile = it }, label = { Text("Mobile") }, singleLine = true, colors = solarFieldColors())
                OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("Username") }, singleLine = true, colors = solarFieldColors())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    UserRole.requestableRoles.forEach { r ->
                        FilterChip(
                            selected = role == r,
                            onClick = { role = r },
                            label = { Text(r.name) }
                        )
                    }
                }
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Admin Note") }, singleLine = true, colors = solarFieldColors())
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, empId, dept, desig, mobile, username, role, note) },
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color(0xFF051322))
            ) {
                Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("SAVE", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("CANCEL", color = palette.mute) }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditManagedUserDialog(
    user: ManagedUserDoc,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, String, UserRole, Boolean) -> Unit
) {
    val palette = LocalSolarPalette.current
    var name by remember { mutableStateOf(user.employeeName) }
    var empId by remember { mutableStateOf(user.employeeId) }
    var dept by remember { mutableStateOf(user.department) }
    var desig by remember { mutableStateOf(user.designation) }
    var mobile by remember { mutableStateOf(user.mobileNumber) }
    var username by remember { mutableStateOf(user.username) }
    var role by remember { mutableStateOf(UserRole.fromRaw(user.role)) }
    var enabled by remember { mutableStateOf(user.enabled) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.card,
        titleContentColor = palette.ink,
        textContentColor = palette.ink,
        title = { Text("Edit User Account", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Employee Name") }, singleLine = true, colors = solarFieldColors())
                OutlinedTextField(value = empId, onValueChange = { empId = it }, label = { Text("Employee ID") }, singleLine = true, colors = solarFieldColors())
                OutlinedTextField(value = dept, onValueChange = { dept = it }, label = { Text("Department") }, singleLine = true, colors = solarFieldColors())
                OutlinedTextField(value = desig, onValueChange = { desig = it }, label = { Text("Designation") }, singleLine = true, colors = solarFieldColors())
                OutlinedTextField(value = mobile, onValueChange = { mobile = it }, label = { Text("Mobile") }, singleLine = true, colors = solarFieldColors())
                OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("Username") }, singleLine = true, colors = solarFieldColors())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    UserRole.requestableRoles.forEach { r ->
                        FilterChip(
                            selected = role == r,
                            onClick = { role = r },
                            label = { Text(r.name) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Account Enabled", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, empId, dept, desig, mobile, username, role, enabled) },
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color(0xFF051322))
            ) {
                Text("SAVE USER", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("CANCEL", color = palette.mute) }
        }
    )
}

private fun formatTimestamp(ts: Timestamp?): String {
    if (ts == null) return "Just now"
    return runCatching {
        SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(ts.toDate())
    }.getOrDefault("Recently")
}
