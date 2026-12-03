package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.SolarPower
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.remote.PortalSession
import com.example.data.remote.UserRole
import com.example.security.GoogleAuthHelper
import com.example.ui.AuthUiState
import com.example.ui.AuthViewModel
import com.example.ui.theme.LocalSolarPalette
import com.google.firebase.auth.FirebaseUser

@Composable
fun LoginScreen(
    authViewModel: AuthViewModel,
    currentGoogleUser: FirebaseUser?,
    onSessionAuthenticated: (PortalSession) -> Unit
) {
    val state by authViewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalSolarPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var entranceVisible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entranceVisible = true }

    val infiniteTransition = rememberInfiniteTransition(label = "bg_pulse")
    val drift by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "drift"
    )

    val triggerGoogleConnect: (afterSuccess: () -> Unit) -> Unit = { afterSuccess ->
        authViewModel.setLoading(true)
        GoogleAuthHelper.onGoogleSignInClicked(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
                authViewModel.setLoading(false)
                afterSuccess()
            },
            onAuthError = { err -> authViewModel.setError(err) },
            scope = scope,
            onAuthCancelled = { authViewModel.setLoading(false) }
        )
    }

    if (state.showRequestForm) {
        BackHandler { authViewModel.setShowRequestForm(false) }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF060C18), Color(0xFF0B1C34), Color(0xFF071324))
                )
            )
    ) {
        // Subtle animated industrial grid & ambient solar glow
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 48.dp.toPx()
            val gridColor = Color(0xFF22D3EE).copy(alpha = 0.055f)
            var x = 0f
            while (x < size.width) {
                drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                x += step
            }
            var y = 0f
            while (y < size.height) {
                drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                y += step
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF0284C7).copy(alpha = 0.24f), Color.Transparent),
                    center = Offset(size.width * (0.25f + 0.5f * drift), size.height * 0.16f),
                    radius = size.width * 0.65f
                )
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF22D3EE).copy(alpha = 0.15f), Color.Transparent),
                    center = Offset(size.width * (0.85f - 0.3f * drift), size.height * 0.88f),
                    radius = size.width * 0.55f
                )
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            AnimatedVisibility(
                visible = entranceVisible,
                enter = fadeIn(tween(420)) + slideInVertically(tween(420)) { it / 10 }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 540.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // SWELECT / SHPV Enterprise Header Banner Card
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = palette.card.copy(alpha = 0.90f),
                        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.35f)),
                        shadowElevation = 12.dp
                    ) {
                        Column {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(144.dp)
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.shpv_enterprise_banner_1796304022141),
                                    contentDescription = "SWELECT SHPV Manufacturing Facility",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                colors = listOf(
                                                    Color(0x55060C18),
                                                    Color(0xE6091526)
                                                )
                                            )
                                        )
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(16.dp),
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = Color(0xFF0E7490),
                                            border = BorderStroke(1.5.dp, Color(0xFF22D3EE)),
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Filled.SolarPower,
                                                    contentDescription = "SWELECT SHPV Logo",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(28.dp)
                                                )
                                            }
                                        }
                                        Column {
                                            Text(
                                                text = "SWELECT · SHPV",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = Color(0xFF22D3EE),
                                                letterSpacing = 1.6.sp
                                            )
                                            Text(
                                                text = "SHPV Production Dashboard",
                                                style = MaterialTheme.typography.headlineSmall.copy(fontSize = 19.sp),
                                                color = Color.White,
                                                fontWeight = FontWeight.ExtraBold,
                                                maxLines = 2
                                            )
                                            Text(
                                                text = "Enterprise Manufacturing Execution & Shift Analytics",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = Color(0xFFCBD5E1),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }

                            // Verified Google Account Link Strip
                            Surface(
                                color = Color(0xFF0C182D),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = if (currentGoogleUser != null) Icons.Filled.VerifiedUser else Icons.Filled.AccountCircle,
                                            contentDescription = null,
                                            tint = if (currentGoogleUser != null) palette.ok else palette.warn,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Column {
                                            Text(
                                                text = if (currentGoogleUser != null) {
                                                    "Connected: ${currentGoogleUser.email ?: currentGoogleUser.uid.take(10)}"
                                                } else {
                                                    "Google Account Verification Required"
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    TextButton(
                                        onClick = {
                                            if (currentGoogleUser != null) {
                                                GoogleAuthHelper.signOut(credentialManager, scope) {
                                                    triggerGoogleConnect {}
                                                }
                                            } else {
                                                triggerGoogleConnect {}
                                            }
                                        },
                                        modifier = Modifier.testTag("google_connect_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.SwapHoriz,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = if (currentGoogleUser != null) "Switch" else "Sign in with Google",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = palette.accent
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Feedback Banners
                    AnimatedVisibility(visible = state.errorMessage.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = palette.ngSoft,
                            border = BorderStroke(1.dp, palette.ng),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = palette.ng)
                                Text(
                                    text = state.errorMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.testTag("login_error_banner")
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = state.infoMessage.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = palette.okSoft,
                            border = BorderStroke(1.dp, palette.ok),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = palette.ok)
                                Text(
                                    text = state.infoMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.testTag("login_info_banner")
                                )
                            }
                        }
                    }

                    // Animated Switch between Portal Login Card and Request Access Card
                    AnimatedContent(
                        targetState = state.showRequestForm,
                        transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(200)) },
                        label = "auth_mode_switch"
                    ) { isRequestMode ->
                        if (!isRequestMode) {
                            LoginCredentialsCard(
                                state = state,
                                currentGoogleUser = currentGoogleUser,
                                onUsernameChange = authViewModel::updateUsername,
                                onPasswordChange = authViewModel::updatePassword,
                                onLoginClick = {
                                    if (currentGoogleUser == null) {
                                        triggerGoogleConnect {
                                            authViewModel.submitLogin(onSessionAuthenticated)
                                        }
                                    } else {
                                        authViewModel.submitLogin(onSessionAuthenticated)
                                    }
                                },
                                onRequestLoginClick = {
                                    if (currentGoogleUser == null) {
                                        triggerGoogleConnect {
                                            authViewModel.setShowRequestForm(true)
                                        }
                                    } else {
                                        authViewModel.setShowRequestForm(true)
                                    }
                                },
                                onForgotPasswordClick = {
                                    if (currentGoogleUser == null) {
                                        triggerGoogleConnect {
                                            authViewModel.setShowForgotDialog(true)
                                        }
                                    } else {
                                        authViewModel.setShowForgotDialog(true)
                                    }
                                }
                            )
                        } else {
                            RequestLoginCard(
                                state = state,
                                authViewModel = authViewModel,
                                onSubmit = {
                                    if (currentGoogleUser == null) {
                                        triggerGoogleConnect {
                                            authViewModel.submitAccessRequest()
                                        }
                                    } else {
                                        authViewModel.submitAccessRequest()
                                    }
                                }
                            )
                        }
                    }

                    Text(
                        text = "Authorized SWELECT Energy Systems Personnel Only · Protected by Role-Based Access Control",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        color = Color(0xFF64748B),
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }
            }
        }
    }

    if (state.showForgotPasswordDialog) {
        AlertDialog(
            onDismissRequest = { authViewModel.setShowForgotDialog(false) },
            containerColor = palette.card,
            titleContentColor = palette.ink,
            textContentColor = palette.ink,
            title = { Text("Forgot Password", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Enter your approved Username. A password reset request will be sent to the Master Admin.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.mute
                    )
                    OutlinedTextField(
                        value = state.forgotUsername,
                        onValueChange = authViewModel::updateForgotUsername,
                        label = { Text("Username") },
                        singleLine = true,
                        colors = solarFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { authViewModel.submitForgotPassword() },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color(0xFF051322))
                ) {
                    Text("SEND REQUEST", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { authViewModel.setShowForgotDialog(false) }) {
                    Text("CANCEL", color = palette.mute)
                }
            }
        )
    }
}

@Composable
private fun LoginCredentialsCard(
    state: AuthUiState,
    currentGoogleUser: FirebaseUser?,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onLoginClick: () -> Unit,
    onRequestLoginClick: () -> Unit,
    onForgotPasswordClick: () -> Unit
) {
    val palette = LocalSolarPalette.current
    var passwordVisible by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = palette.card.copy(alpha = 0.90f),
        border = BorderStroke(1.dp, palette.line),
        shadowElevation = 10.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Text(
                        text = "PLANT PORTAL SIGN IN",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.ink,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = if (currentGoogleUser == null) {
                            "Connect Google & sign in with User ID or approved Username"
                        } else {
                            "Enter your Master Admin ID or approved Employee credentials"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.mute
                    )
                }
                Surface(shape = CircleShape, color = palette.accentSoft) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }

            OutlinedTextField(
                value = state.usernameInput,
                onValueChange = onUsernameChange,
                label = { Text("USER ID / USERNAME") },
                placeholder = { Text("e.g., SHPV-001 or employee_username") },
                leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null, tint = palette.accent) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                colors = solarFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("login_username_input")
            )

            OutlinedTextField(
                value = state.passwordInput,
                onValueChange = onPasswordChange,
                label = { Text("PASSWORD") },
                placeholder = { Text("Enter your password") },
                leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null, tint = palette.accent) },
                trailingIcon = {
                    IconButton(
                        onClick = { passwordVisible = !passwordVisible },
                        modifier = Modifier.testTag("toggle_password_visibility")
                    ) {
                        Icon(
                            imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (passwordVisible) "Hide password" else "Show password",
                            tint = palette.mute
                        )
                    }
                },
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onLoginClick() }),
                colors = solarFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("login_password_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onForgotPasswordClick,
                    modifier = Modifier.testTag("forgot_password_button")
                ) {
                    Text(
                        text = "Forgot Password?",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.accent
                    )
                }
            }

            Button(
                onClick = onLoginClick,
                enabled = !state.isLoading,
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.accent,
                    contentColor = Color(0xFF051322)
                ),
                shape = RoundedCornerShape(11.dp),
                contentPadding = PaddingValues(vertical = 14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("login_submit_button")
            ) {
                if (state.isLoading) {
                    CircularProgressIndicator(
                        color = Color(0xFF051322),
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("VERIFYING...", fontWeight = FontWeight.ExtraBold)
                } else {
                    Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("LOGIN", fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp)
                }
            }

            HorizontalDivider(color = palette.line)

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "New operator or engineer? Request access for Master Admin approval.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.mute
                )
                OutlinedButton(
                    onClick = onRequestLoginClick,
                    enabled = !state.isLoading,
                    border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(11.dp),
                    contentPadding = PaddingValues(vertical = 13.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("request_login_button")
                ) {
                    Icon(Icons.Filled.PersonAdd, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("REQUEST LOGIN", fontWeight = FontWeight.ExtraBold, color = palette.accent)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RequestLoginCard(
    state: AuthUiState,
    authViewModel: AuthViewModel,
    onSubmit: () -> Unit
) {
    val palette = LocalSolarPalette.current
    var pwVisible by remember { mutableStateOf(false) }
    var cpwVisible by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = palette.card.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, palette.line),
        shadowElevation = 10.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = { authViewModel.setShowRequestForm(false) },
                    modifier = Modifier.testTag("request_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Login", tint = palette.accent)
                }
                Column {
                    Text(
                        text = "REQUEST PLANT ACCESS",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.ink,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Submitted requests require Master Admin approval before sign-in",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.mute
                    )
                }
            }

            OutlinedTextField(
                value = state.reqEmployeeName,
                onValueChange = { authViewModel.updateRequestField(employeeName = it) },
                label = { Text("EMPLOYEE NAME *") },
                leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null, tint = palette.accent) },
                singleLine = true,
                colors = solarFieldColors(),
                modifier = Modifier.fillMaxWidth().testTag("req_employee_name")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = state.reqEmployeeId,
                    onValueChange = { authViewModel.updateRequestField(employeeId = it) },
                    label = { Text("EMPLOYEE ID *") },
                    leadingIcon = { Icon(Icons.Filled.Badge, contentDescription = null, tint = palette.accent) },
                    singleLine = true,
                    colors = solarFieldColors(),
                    modifier = Modifier.weight(1f).testTag("req_employee_id")
                )
                OutlinedTextField(
                    value = state.reqMobileNumber,
                    onValueChange = { authViewModel.updateRequestField(mobileNumber = it) },
                    label = { Text("MOBILE NO. *") },
                    leadingIcon = { Icon(Icons.Filled.Phone, contentDescription = null, tint = palette.accent) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    colors = solarFieldColors(),
                    modifier = Modifier.weight(1f).testTag("req_mobile")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = state.reqDepartment,
                    onValueChange = { authViewModel.updateRequestField(department = it) },
                    label = { Text("DEPARTMENT *") },
                    leadingIcon = { Icon(Icons.Filled.Business, contentDescription = null, tint = palette.accent) },
                    singleLine = true,
                    colors = solarFieldColors(),
                    modifier = Modifier.weight(1f).testTag("req_department")
                )
                OutlinedTextField(
                    value = state.reqDesignation,
                    onValueChange = { authViewModel.updateRequestField(designation = it) },
                    label = { Text("DESIGNATION *") },
                    leadingIcon = { Icon(Icons.Filled.Work, contentDescription = null, tint = palette.accent) },
                    singleLine = true,
                    colors = solarFieldColors(),
                    modifier = Modifier.weight(1f).testTag("req_designation")
                )
            }

            OutlinedTextField(
                value = state.reqUsername,
                onValueChange = { authViewModel.updateRequestField(username = it) },
                label = { Text("USERNAME *") },
                placeholder = { Text("Choose login username (min 3 chars)") },
                singleLine = true,
                colors = solarFieldColors(),
                modifier = Modifier.fillMaxWidth().testTag("req_username")
            )

            OutlinedTextField(
                value = state.reqPassword,
                onValueChange = { authViewModel.updateRequestField(password = it) },
                label = { Text("PASSWORD *") },
                trailingIcon = {
                    IconButton(onClick = { pwVisible = !pwVisible }) {
                        Icon(if (pwVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = "Toggle password", tint = palette.mute)
                    }
                },
                visualTransformation = if (pwVisible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true,
                colors = solarFieldColors(),
                modifier = Modifier.fillMaxWidth().testTag("req_password")
            )

            OutlinedTextField(
                value = state.reqConfirmPassword,
                onValueChange = { authViewModel.updateRequestField(confirmPassword = it) },
                label = { Text("CONFIRM PASSWORD *") },
                trailingIcon = {
                    IconButton(onClick = { cpwVisible = !cpwVisible }) {
                        Icon(if (cpwVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = "Toggle confirm password", tint = palette.mute)
                    }
                },
                visualTransformation = if (cpwVisible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true,
                colors = solarFieldColors(),
                modifier = Modifier.fillMaxWidth().testTag("req_confirm_password")
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "REQUESTED ROLE",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.mute
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    UserRole.requestableRoles.forEach { role ->
                        val selected = state.reqRole == role
                        FilterChip(
                            selected = selected,
                            onClick = { authViewModel.updateRequestField(role = role) },
                            label = { Text(role.name, fontWeight = FontWeight.Bold) },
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
                            modifier = Modifier.testTag("req_role_${role.name.lowercase()}")
                        )
                    }
                }
            }

            OutlinedTextField(
                value = state.reqReasonMessage,
                onValueChange = { authViewModel.updateRequestField(reasonMessage = it) },
                label = { Text("REASON / REQUEST MESSAGE *") },
                placeholder = { Text("Specify shift, line, or operational need") },
                minLines = 2,
                colors = solarFieldColors(),
                modifier = Modifier.fillMaxWidth().testTag("req_reason")
            )

            Button(
                onClick = onSubmit,
                enabled = !state.isLoading,
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.accent,
                    contentColor = Color(0xFF051322)
                ),
                shape = RoundedCornerShape(11.dp),
                contentPadding = PaddingValues(vertical = 14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("submit_request_button")
            ) {
                if (state.isLoading) {
                    CircularProgressIndicator(
                        color = Color(0xFF051322),
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("SUBMITTING REQUEST...", fontWeight = FontWeight.ExtraBold)
                } else {
                    Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("SUBMIT ACCESS REQUEST", fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}
