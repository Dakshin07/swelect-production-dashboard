package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.remote.AuthAndAdminRepository
import com.example.data.remote.PortalSession
import com.example.data.remote.UserRole
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AuthUiState(
    val usernameInput: String = "",
    val passwordInput: String = "",
    val isLoading: Boolean = false,
    val errorMessage: String = "",
    val infoMessage: String = "",
    val showRequestForm: Boolean = false,
    val showForgotPasswordDialog: Boolean = false,
    val forgotUsername: String = "",
    val reqEmployeeName: String = "",
    val reqEmployeeId: String = "",
    val reqDepartment: String = "",
    val reqDesignation: String = "",
    val reqMobileNumber: String = "",
    val reqUsername: String = "",
    val reqPassword: String = "",
    val reqConfirmPassword: String = "",
    val reqRole: UserRole = UserRole.VIEWER,
    val reqReasonMessage: String = ""
)

class AuthViewModel(
    private val authAdminRepo: AuthAndAdminRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    fun updateUsername(v: String) = _uiState.update { it.copy(usernameInput = v, errorMessage = "", infoMessage = "") }
    fun updatePassword(v: String) = _uiState.update { it.copy(passwordInput = v, errorMessage = "", infoMessage = "") }

    fun setShowRequestForm(show: Boolean) = _uiState.update {
        it.copy(showRequestForm = show, errorMessage = "", infoMessage = "")
    }

    fun setShowForgotDialog(show: Boolean) = _uiState.update {
        it.copy(showForgotPasswordDialog = show, forgotUsername = it.usernameInput, errorMessage = "")
    }

    fun updateForgotUsername(v: String) = _uiState.update { it.copy(forgotUsername = v) }

    fun updateRequestField(
        employeeName: String? = null,
        employeeId: String? = null,
        department: String? = null,
        designation: String? = null,
        mobileNumber: String? = null,
        username: String? = null,
        password: String? = null,
        confirmPassword: String? = null,
        role: UserRole? = null,
        reasonMessage: String? = null
    ) {
        _uiState.update { s ->
            s.copy(
                reqEmployeeName = employeeName ?: s.reqEmployeeName,
                reqEmployeeId = employeeId ?: s.reqEmployeeId,
                reqDepartment = department ?: s.reqDepartment,
                reqDesignation = designation ?: s.reqDesignation,
                reqMobileNumber = mobileNumber ?: s.reqMobileNumber,
                reqUsername = username ?: s.reqUsername,
                reqPassword = password ?: s.reqPassword,
                reqConfirmPassword = confirmPassword ?: s.reqConfirmPassword,
                reqRole = role ?: s.reqRole,
                reqReasonMessage = reasonMessage ?: s.reqReasonMessage,
                errorMessage = "",
                infoMessage = ""
            )
        }
    }

    fun setError(msg: String) = _uiState.update { it.copy(isLoading = false, errorMessage = msg) }
    fun setInfo(msg: String) = _uiState.update { it.copy(isLoading = false, infoMessage = msg) }
    fun setLoading(loading: Boolean) = _uiState.update { it.copy(isLoading = loading, errorMessage = "") }

    fun submitLogin(onSessionAuthenticated: (PortalSession) -> Unit) {
        val cur = _uiState.value
        if (cur.isLoading) return
        _uiState.update { it.copy(isLoading = true, errorMessage = "", infoMessage = "") }
        viewModelScope.launch {
            val res = authAdminRepo.loginWithPortalCredentials(cur.usernameInput, cur.passwordInput)
            res.onSuccess { session ->
                _uiState.update { it.copy(isLoading = false, passwordInput = "", errorMessage = "") }
                onSessionAuthenticated(session)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = err.message ?: "Authentication failed."
                    )
                }
            }
        }
    }

    fun submitAccessRequest() {
        val cur = _uiState.value
        if (cur.isLoading) return
        _uiState.update { it.copy(isLoading = true, errorMessage = "", infoMessage = "") }
        viewModelScope.launch {
            val res = authAdminRepo.submitLoginRequest(
                employeeName = cur.reqEmployeeName,
                employeeId = cur.reqEmployeeId,
                department = cur.reqDepartment,
                designation = cur.reqDesignation,
                mobileNumber = cur.reqMobileNumber,
                username = cur.reqUsername,
                password = cur.reqPassword,
                confirmPassword = cur.reqConfirmPassword,
                requestedRole = cur.reqRole,
                reasonMessage = cur.reqReasonMessage
            )
            res.onSuccess {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        showRequestForm = false,
                        reqPassword = "",
                        reqConfirmPassword = "",
                        errorMessage = "",
                        infoMessage = "Login request submitted successfully. Waiting for Master Admin approval."
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = err.message ?: "Could not submit login request."
                    )
                }
            }
        }
    }

    fun submitForgotPassword() {
        val cur = _uiState.value
        if (cur.isLoading) return
        _uiState.update { it.copy(isLoading = true, errorMessage = "", infoMessage = "") }
        viewModelScope.launch {
            val res = authAdminRepo.requestPasswordReset(cur.forgotUsername)
            res.onSuccess { msg ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        showForgotPasswordDialog = false,
                        infoMessage = msg
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        showForgotPasswordDialog = false,
                        errorMessage = err.message ?: "Could not send reset request."
                    )
                }
            }
        }
    }
}
