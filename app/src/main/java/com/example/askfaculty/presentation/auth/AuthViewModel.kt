package com.example.askfaculty.presentation.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.askfaculty.core.util.Constants
import com.example.askfaculty.domain.model.OfficeHour
import com.example.askfaculty.domain.model.User
import com.example.askfaculty.domain.repository.AuthRepository
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AuthUiState(
    val isLoading: Boolean = false,
    val user: User? = null,
    val error: String? = null,
    val isRegistrationSuccess: Boolean = false,
    val passwordResetSent: Boolean = false,
    val selectedRoleTab: String = Constants.ROLE_STUDENT, // STUDENT or FACULTY
)

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            authRepository.currentUser.collect { user ->
                _uiState.update { it.copy(user = user) }
            }
        }
    }

    fun setRoleTab(role: String) {
        _uiState.update { it.copy(selectedRoleTab = role, error = null) }
    }

    fun loginWithStudentId(studentId: String, password: String) {
        val trimmedId = studentId.trim()
        if (trimmedId.isBlank()) {
            _uiState.update { it.copy(error = "Please enter your Student ID or Roll Number") }
            return
        }
        if (password.isBlank()) {
            _uiState.update { it.copy(error = "Password is required") }
            return
        }
        if (password.length < 6) {
            _uiState.update { it.copy(error = "Password must be at least 6 characters") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            authRepository.loginWithStudentId(trimmedId, password).fold(
                onSuccess = { user ->
                    _uiState.update { it.copy(isLoading = false, user = user) }
                },
                onFailure = { e ->
                    _uiState.update { it.copy(isLoading = false, error = friendlyError(e)) }
                }
            )
        }
    }

    fun loginWithFacultyId(facultyId: String, password: String) {
        val trimmedId = facultyId.trim()
        val isEmail = trimmedId.contains("@")
        val isValidFiveDigit = trimmedId.length == 5 && trimmedId.all { it.isDigit() }
        if (!isEmail && !isValidFiveDigit) {
            _uiState.update { it.copy(error = "Enter a 5-digit Faculty ID (e.g. 30456) or your registered email") }
            return
        }
        if (password.isBlank()) {
            _uiState.update { it.copy(error = "Password is required") }
            return
        }
        if (password.length < 6) {
            _uiState.update { it.copy(error = "Password must be at least 6 characters") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            authRepository.loginWithFacultyId(trimmedId, password).fold(
                onSuccess = { user ->
                    _uiState.update { it.copy(isLoading = false, user = user) }
                },
                onFailure = { e ->
                    _uiState.update { it.copy(isLoading = false, error = friendlyError(e)) }
                }
            )
        }
    }

    fun registerStudent(
        name: String,
        studentId: String,
        email: String,
        department: String,
        academicYear: String,
        password: String,
        confirmPassword: String,
    ) {
        val trimmedName = name.trim()
        val trimmedId = studentId.trim()
        val trimmedEmail = email.trim()

        when {
            trimmedName.isBlank() -> { _uiState.update { it.copy(error = "Full Name is required") }; return }
            trimmedId.isBlank() -> { _uiState.update { it.copy(error = "Student ID / College Roll No is required") }; return }
            trimmedEmail.isBlank() || !trimmedEmail.contains("@") -> { _uiState.update { it.copy(error = "Valid college email is required") }; return }
            department.isBlank() -> { _uiState.update { it.copy(error = "Please select or enter your department") }; return }
            password.length < 6 -> { _uiState.update { it.copy(error = "Password must be at least 6 characters") }; return }
            password != confirmPassword -> { _uiState.update { it.copy(error = "Passwords do not match") }; return }
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            authRepository.registerStudent(
                name = trimmedName,
                studentId = trimmedId,
                email = trimmedEmail,
                department = department,
                academicYear = academicYear,
                password = password,
            ).fold(
                onSuccess = { user ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            user = user,
                            isRegistrationSuccess = true,
                        )
                    }
                },
                onFailure = { e ->
                    _uiState.update { it.copy(isLoading = false, error = friendlyError(e)) }
                }
            )
        }
    }

    fun registerFaculty(
        name: String,
        facultyId: String,
        email: String,
        department: String,
        designation: String,
        subjects: List<String>,
        officeHours: List<OfficeHour>,
        password: String,
        confirmPassword: String,
    ) {
        val trimmedName = name.trim()
        val trimmedId = facultyId.trim()
        val trimmedEmail = email.trim()

        when {
            trimmedName.isBlank() -> { _uiState.update { it.copy(error = "Full Name is required") }; return }
            trimmedId.length != 5 || !trimmedId.all { it.isDigit() } -> {
                _uiState.update { it.copy(error = "Faculty ID must be exactly 5 numeric digits (e.g. 10245)") }
                return
            }
            trimmedEmail.isBlank() || !trimmedEmail.contains("@") -> { _uiState.update { it.copy(error = "Valid institutional email is required") }; return }
            department.isBlank() -> { _uiState.update { it.copy(error = "Please enter your department") }; return }
            subjects.isEmpty() -> { _uiState.update { it.copy(error = "Please select at least one subject you teach") }; return }
            password.length < 6 -> { _uiState.update { it.copy(error = "Password must be at least 6 characters") }; return }
            password != confirmPassword -> { _uiState.update { it.copy(error = "Passwords do not match") }; return }
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            authRepository.registerFaculty(
                name = trimmedName,
                facultyId = trimmedId,
                email = trimmedEmail,
                department = department,
                designation = designation,
                subjects = subjects,
                officeHours = officeHours,
                password = password,
            ).fold(
                onSuccess = { user ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            user = user,
                            isRegistrationSuccess = true,
                        )
                    }
                },
                onFailure = { e ->
                    _uiState.update { it.copy(isLoading = false, error = friendlyError(e)) }
                }
            )
        }
    }

    fun login(email: String, password: String) {
        if (!validate(email, password)) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            authRepository.login(email.trim(), password).fold(
                onSuccess = { user ->
                    _uiState.update { it.copy(isLoading = false, user = user) }
                },
                onFailure = { e ->
                    _uiState.update { it.copy(isLoading = false, error = friendlyError(e)) }
                }
            )
        }
    }

    fun sendPasswordResetForFacultyId(facultyId: String) {
        val trimmed = facultyId.trim()
        if (trimmed.length != 5 || !trimmed.all { it.isDigit() }) {
            _uiState.update { it.copy(error = "Please enter your 5-digit Faculty ID (e.g. 10245)") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            authRepository.sendPasswordResetForFacultyId(trimmed).fold(
                onSuccess = {
                    _uiState.update { it.copy(isLoading = false, passwordResetSent = true) }
                },
                onFailure = { e ->
                    _uiState.update { it.copy(isLoading = false, error = friendlyError(e)) }
                }
            )
        }
    }

    fun sendPasswordResetForStudentId(studentId: String) {
        val trimmed = studentId.trim()
        if (trimmed.isBlank()) {
            _uiState.update { it.copy(error = "Please enter your Student ID") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            authRepository.sendPasswordResetForStudentId(trimmed).fold(
                onSuccess = {
                    _uiState.update { it.copy(isLoading = false, passwordResetSent = true) }
                },
                onFailure = { e ->
                    _uiState.update { it.copy(isLoading = false, error = friendlyError(e)) }
                }
            )
        }
    }

    fun sendPasswordReset(email: String) {
        if (email.isBlank()) {
            _uiState.update { it.copy(error = "Please enter your email address") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            authRepository.sendPasswordReset(email.trim()).fold(
                onSuccess = {
                    _uiState.update { it.copy(isLoading = false, passwordResetSent = true) }
                },
                onFailure = { e ->
                    _uiState.update { it.copy(isLoading = false, error = friendlyError(e)) }
                }
            )
        }
    }

    fun logout() {
        viewModelScope.launch { authRepository.logout() }
    }

    fun clearError() = _uiState.update { it.copy(error = null) }

    fun clearRegistrationSuccess() = _uiState.update { it.copy(isRegistrationSuccess = false) }

    fun clearPasswordResetFlag() = _uiState.update { it.copy(passwordResetSent = false) }

    private fun validate(email: String, password: String): Boolean {
        return when {
            email.isBlank() -> { _uiState.update { it.copy(error = "Email is required") }; false }
            password.isBlank() -> { _uiState.update { it.copy(error = "Password is required") }; false }
            password.length < 6 -> { _uiState.update { it.copy(error = "Password must be at least 6 characters") }; false }
            else -> true
        }
    }

    companion object {
        internal fun friendlyError(error: Throwable): String = friendlyError(
            errorCode = (error as? FirebaseAuthException)?.errorCode,
            rawMessage = error.message,
            isNetworkError = error is FirebaseNetworkException,
        )

        internal fun friendlyError(
            errorCode: String?,
            rawMessage: String?,
            isNetworkError: Boolean = false,
        ): String {
            if (isNetworkError) {
                return "Unable to connect. Please check your internet connection."
            }
            when (errorCode) {
                "ERROR_USER_DISABLED" ->
                    return "Your account has been deactivated. Please contact academic IT."
                "ERROR_OPERATION_NOT_ALLOWED" ->
                    return "Email/password sign-in is currently disabled for this project. Please contact support."
                "ERROR_INVALID_CREDENTIAL",
                "ERROR_USER_NOT_FOUND",
                "ERROR_WRONG_PASSWORD", ->
                    return "Incorrect credentials. Please verify your ID/email and password."
                "ERROR_EMAIL_ALREADY_IN_USE" ->
                    return "This email is already registered. Please sign in or use forgot password."
                "ERROR_INVALID_EMAIL" ->
                    return "Please enter a valid email address."
                "ERROR_WEAK_PASSWORD" ->
                    return "Password is too weak. Please use at least 6 characters."
                "ERROR_TOO_MANY_REQUESTS" ->
                    return "Too many failed attempts. Please wait a few minutes before trying again."
                "ERROR_NETWORK_REQUEST_FAILED" ->
                    return "Unable to connect. Please check your internet connection."
            }

            return when {
                rawMessage == null -> "Unable to authenticate. Please check your credentials and try again."
                rawMessage.contains("PASSWORD_LOGIN_DISABLED") ||
                    rawMessage.contains("OPERATION_NOT_ALLOWED") ||
                    rawMessage.contains("provider is disabled", ignoreCase = true) ->
                    "Email/password sign-in is currently disabled for this project. Please contact support."
                rawMessage.contains("USER_DISABLED") ||
                    rawMessage.contains("account has been disabled", ignoreCase = true) ->
                    "Your account has been deactivated. Please contact academic IT."
                rawMessage.contains("INVALID_LOGIN_CREDENTIALS") ||
                    rawMessage.contains("invalid-credential") ||
                    rawMessage.contains("user-not-found") ||
                    rawMessage.contains("wrong-password") ||
                    rawMessage.contains("no user record", ignoreCase = true) ||
                    rawMessage.contains("password is invalid", ignoreCase = true) ||
                    rawMessage.contains("incorrect, malformed or has expired", ignoreCase = true) ->
                    "Incorrect credentials. Please verify your ID/email and password."
                rawMessage.contains("email-already-in-use") ||
                    rawMessage.contains("already in use", ignoreCase = true) ||
                    rawMessage.contains("EMAIL_EXISTS") ->
                    "This email is already registered. Please sign in or use forgot password."
                rawMessage.contains("network", ignoreCase = true) ->
                    "Unable to connect. Please check your internet connection."
                rawMessage.contains("exclusively", ignoreCase = true) ||
                    rawMessage.contains("faculty", ignoreCase = true) ||
                    rawMessage.contains("restricted", ignoreCase = true) -> rawMessage
                rawMessage.contains("too-many-requests") ||
                    rawMessage.contains("TOO_MANY_ATTEMPTS") ||
                    rawMessage.contains("blocked all requests", ignoreCase = true) ->
                    "Too many failed attempts. Please wait a few minutes before trying again."
                else -> rawMessage
            }
        }
    }
}
