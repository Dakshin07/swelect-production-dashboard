package com.example

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.preferences.AppPreferences
import com.example.data.remote.AuthAndAdminRepository
import com.example.data.remote.CloudProductionRepository
import com.example.data.remote.PortalSession
import com.example.data.remote.RequestStatus
import com.example.export.SolarExportManager
import com.example.security.GoogleAuthHelper
import com.example.ui.AuthViewModel
import com.example.ui.SolarViewModel
import com.example.ui.screens.AdminScreen
import com.example.ui.screens.AnalyticsScreen
import com.example.ui.screens.ArchiveScreen
import com.example.ui.screens.DowntimeScreen
import com.example.ui.screens.EntryScreen
import com.example.ui.screens.LiveControlBoardScreen
import com.example.ui.screens.LoginScreen
import com.example.ui.screens.ReportScreen
import com.example.ui.theme.LocalSolarPalette
import com.example.ui.theme.SolarReportTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

private data class NavTab(
    val label: String,
    val icon: ImageVector,
    val testTag: String,
    val badgeCount: Int = 0
)

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val app = context.applicationContext as Application
            val db = remember {
                FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
            }
            val authAdminRepo = remember { AuthAndAdminRepository(db) }
            val cloudProdRepo = remember { CloudProductionRepository(db) }
            val appPrefs = remember { AppPreferences(app) }
            val isDarkTheme by appPrefs.isDarkThemeFlow.collectAsStateWithLifecycle(initialValue = true)

            var currentGoogleUser by remember { mutableStateOf(Firebase.auth.currentUser) }
            var activeSession by remember { mutableStateOf<PortalSession?>(null) }

            DisposableEffect(Unit) {
                val listener = FirebaseAuth.AuthStateListener { auth ->
                    currentGoogleUser = auth.currentUser
                    if (auth.currentUser == null) {
                        activeSession = null
                    }
                }
                Firebase.auth.addAuthStateListener(listener)
                onDispose { Firebase.auth.removeAuthStateListener(listener) }
            }

            val scope = rememberCoroutineScope()
            val credentialManager = remember(context) { CredentialManager.create(context) }

            // Silently check authorized Google credentials on launch without skipping LoginScreen
            LaunchedEffect(Unit) {
                GoogleAuthHelper.attemptAutoSignIn(
                    context = context,
                    credentialManager = credentialManager,
                    onAuthSuccess = { currentGoogleUser = Firebase.auth.currentUser },
                    onUnauthenticated = { currentGoogleUser = Firebase.auth.currentUser },
                    scope = scope
                )
            }

            SolarReportTheme(darkTheme = isDarkTheme) {
                val session = activeSession
                val googleUser = currentGoogleUser

                if (googleUser == null || session == null) {
                    val authViewModel: AuthViewModel = viewModel(
                        key = "login_auth_vm",
                        factory = viewModelFactory {
                            initializer { AuthViewModel(authAdminRepo) }
                        }
                    )
                    LoginScreen(
                        authViewModel = authViewModel,
                        currentGoogleUser = googleUser,
                        onSessionAuthenticated = { authenticatedSession ->
                            activeSession = authenticatedSession
                        }
                    )
                } else {
                    val sessionKey = "${googleUser.uid}_${session.portalUsername}"
                    key(sessionKey) {
                        val viewModel: SolarViewModel = viewModel(
                            key = sessionKey,
                            factory = viewModelFactory {
                                initializer {
                                    SolarViewModel(
                                        application = app,
                                        session = session,
                                        authAdminRepo = authAdminRepo,
                                        cloudProdRepo = cloudProdRepo
                                    )
                                }
                            }
                        )
                        SolarAppShell(
                            viewModel = viewModel,
                            onLogout = {
                                activeSession = null
                                GoogleAuthHelper.signOut(credentialManager, scope) {
                                    currentGoogleUser = null
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SolarAppShell(
    viewModel: SolarViewModel,
    onLogout: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalSolarPalette.current
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    val createJsonBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val json = viewModel.buildBackupJson()
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                viewModel.showFeedback("Full backup JSON across all stations saved.")
            }.onFailure {
                viewModel.showFeedback("Could not write backup JSON file.")
            }
        }
    }

    val openJsonBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
        }.onSuccess { raw ->
            if (raw.isNotBlank()) viewModel.importBackupJson(raw)
        }.onFailure {
            viewModel.showFeedback("Could not read selected backup file.")
        }
    }

    val createExcelLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val ui = viewModel.uiState.value
        runCatching {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                SolarExportManager.writeExcelToStream(out, ui.shiftState, ui.metrics)
            }
        }.onSuccess {
            viewModel.showFeedback("Excel file (.xlsx) with charts saved.")
        }.onFailure {
            viewModel.showFeedback("Could not create Excel file.")
        }
    }

    val createPdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val ui = viewModel.uiState.value
        runCatching {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                SolarExportManager.writePdfToStream(out, ui.shiftState, ui.metrics)
            }
        }.onSuccess {
            viewModel.showFeedback("Single-page PDF with graphs saved.")
        }.onFailure {
            viewModel.showFeedback("Could not create PDF file.")
        }
    }

    val pendingCount = uiState.loginRequests.count { it.status == RequestStatus.PENDING.name }
    val showAdminTab = uiState.session.canManageSettings
    val tabs = remember(showAdminTab, pendingCount) {
        buildList {
            add(NavTab("Board", Icons.Filled.Dashboard, "nav_board"))
            add(NavTab("Entry", Icons.Filled.EditNote, "nav_entry"))
            add(NavTab("Report", Icons.Filled.Description, "nav_report"))
            add(NavTab("Time", Icons.Filled.Timer, "nav_downtime"))
            add(NavTab("Charts", Icons.Filled.Analytics, "nav_analytics"))
            add(NavTab("Saved", Icons.Filled.History, "nav_saved"))
            if (showAdminTab) {
                add(NavTab("Admin", Icons.Filled.AdminPanelSettings, "nav_admin", badgeCount = pendingCount))
            }
        }
    }
    val safeTab = selectedTab.coerceIn(0, tabs.lastIndex)

    LaunchedEffect(uiState.feedbackBanner) {
        val msg = uiState.feedbackBanner
        if (msg.isNotBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissFeedback()
        }
    }

    val copyAction: () -> Unit = {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Solar Report", uiState.metrics.copyReportText))
        scope.launch {
            snackbarHostState.showSnackbar("WhatsApp report copied to clipboard.")
        }
    }

    val shareAction: () -> Unit = {
        SolarExportManager.shareText(context, uiState.metrics.copyReportText)
    }

    val printAction: () -> Unit = {
        SolarExportManager.printReport(context, uiState.shiftState, uiState.metrics)
    }

    val exportBackupJson: () -> Unit = {
        val datePart = uiState.shiftState.dateIso.ifBlank { "data" }
        createJsonBackupLauncher.launch("Solar_All_Stations_Backup_$datePart.json")
    }

    val importBackupJson: () -> Unit = {
        openJsonBackupLauncher.launch(arrayOf("application/json", "*/*"))
    }

    val exportExcel: () -> Unit = {
        val base = SolarExportManager.fileBaseName(uiState.shiftState)
        createExcelLauncher.launch("$base.xlsx")
    }

    val exportPdf: () -> Unit = {
        val base = SolarExportManager.fileBaseName(uiState.shiftState)
        createPdfLauncher.launch("$base.pdf")
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(palette.bgTop, palette.bgBottom)))
    ) {
        val isWide = maxWidth >= 600.dp

        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = palette.card.copy(alpha = 0.94f),
                        titleContentColor = palette.ink
                    ),
                    title = {
                        Column {
                            Text(
                                text = uiState.globalSettings.plantName.ifBlank { "Solar Report" },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${uiState.shiftState.station.shortLabel} · ${uiState.session.portalUsername} (${uiState.session.role.name})",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    actions = {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = palette.accentSoft,
                            modifier = Modifier.padding(end = 2.dp)
                        ) {
                            Text(
                                text = "${uiState.metrics.totalModules} mod",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.accent,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                        }
                        IconButton(
                            onClick = { viewModel.toggleTheme() },
                            modifier = Modifier.testTag("theme_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (uiState.isDarkTheme) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                                contentDescription = if (uiState.isDarkTheme) "Switch to Light Mode" else "Switch to Dark Mode",
                                tint = palette.ink
                            )
                        }
                        IconButton(
                            onClick = onLogout,
                            modifier = Modifier.testTag("logout_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Logout,
                                contentDescription = "Logout",
                                tint = palette.ng
                            )
                        }
                    }
                )
            },
            bottomBar = {
                if (!isWide) {
                    NavigationBar(containerColor = palette.card) {
                        tabs.forEachIndexed { idx, tab ->
                            NavigationBarItem(
                                selected = safeTab == idx,
                                onClick = { selectedTab = idx },
                                icon = {
                                    if (tab.badgeCount > 0) {
                                        BadgedBox(badge = { Badge { Text("${tab.badgeCount}") } }) {
                                            Icon(tab.icon, contentDescription = tab.label)
                                        }
                                    } else {
                                        Icon(tab.icon, contentDescription = tab.label)
                                    }
                                },
                                label = {
                                    Text(
                                        text = tab.label,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Clip
                                    )
                                },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isWide) {
                    NavigationRail(
                        containerColor = palette.card,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Column(
                            modifier = Modifier.verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            tabs.forEachIndexed { idx, tab ->
                                NavigationRailItem(
                                    selected = safeTab == idx,
                                    onClick = { selectedTab = idx },
                                    icon = {
                                        if (tab.badgeCount > 0) {
                                            BadgedBox(badge = { Badge { Text("${tab.badgeCount}") } }) {
                                                Icon(tab.icon, contentDescription = tab.label)
                                            }
                                        } else {
                                            Icon(tab.icon, contentDescription = tab.label)
                                        }
                                    },
                                    label = { Text(tab.label, maxLines = 1) },
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 840.dp)
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        when (safeTab) {
                            0 -> LiveControlBoardScreen(
                                uiState = uiState,
                                viewModel = viewModel,
                                onNavigateToEntry = { selectedTab = 1 },
                                onNavigateToReport = { selectedTab = 2 }
                            )
                            1 -> EntryScreen(uiState = uiState, viewModel = viewModel)
                            2 -> ReportScreen(
                                uiState = uiState,
                                viewModel = viewModel,
                                onCopyReport = copyAction,
                                onShareWhatsApp = shareAction,
                                onExportExcel = exportExcel,
                                onExportPdf = exportPdf,
                                onPrint = printAction
                            )
                            3 -> DowntimeScreen(uiState = uiState, viewModel = viewModel)
                            4 -> AnalyticsScreen(uiState = uiState)
                            5 -> ArchiveScreen(
                                uiState = uiState,
                                viewModel = viewModel,
                                onExportBackupJson = exportBackupJson,
                                onImportBackupJson = importBackupJson,
                                onExportExcel = exportExcel,
                                onExportPdf = exportPdf
                            )
                            6 -> AdminScreen(uiState = uiState, viewModel = viewModel)
                        }
                        Spacer(modifier = Modifier.padding(bottom = 16.dp))
                    }
                }
            }
        }
    }

    val confirm = uiState.confirmDialog
    AnimatedVisibility(visible = confirm != null) {
        if (confirm != null) {
            AlertDialog(
                onDismissRequest = { viewModel.dismissDialog() },
                containerColor = palette.card,
                titleContentColor = palette.ink,
                textContentColor = palette.ink,
                text = {
                    Text(
                        text = confirm.message,
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val action = confirm.onConfirm
                            viewModel.dismissDialog()
                            action()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (confirm.isDestructive) palette.ng else palette.accent,
                            contentColor = if (confirm.isDestructive) Color.White else Color(0xFF051322)
                        ),
                        modifier = Modifier.testTag("confirm_dialog_ok")
                    ) {
                        Text(confirm.confirmLabel, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { viewModel.dismissDialog() },
                        modifier = Modifier.testTag("confirm_dialog_cancel")
                    ) {
                        Text("CANCEL", color = palette.mute)
                    }
                }
            )
        }
    }
}
