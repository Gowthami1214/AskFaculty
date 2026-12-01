package com.example.askfaculty.presentation.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AuthErrorMappingTest {

    @Test
    fun disabledProviderError_isNotReportedAsDeactivatedAccount() {
        val mapped = AuthViewModel.friendlyError(
            errorCode = "ERROR_OPERATION_NOT_ALLOWED",
            rawMessage = "This operation is not allowed. This may be because the given sign-in provider is disabled for this Firebase project.",
        )
        assertNotEquals("Your account has been deactivated. Please contact academic IT.", mapped)
        assertEquals(
            "Email/password sign-in is currently disabled for this project. Please contact support.",
            mapped,
        )
    }

    @Test
    fun userDisabledError_isReportedAsDeactivatedAccount() {
        val mapped = AuthViewModel.friendlyError(
            errorCode = "ERROR_USER_DISABLED",
            rawMessage = "The user account has been disabled by an administrator.",
        )
        assertEquals(
            "Your account has been deactivated. Please contact academic IT.",
            mapped,
        )
    }

    @Test
    fun invalidCredentialAndEmailInUse_mapToClearMessages() {
        assertEquals(
            "Incorrect credentials. Please verify your ID/email and password.",
            AuthViewModel.friendlyError(
                errorCode = "ERROR_INVALID_CREDENTIAL",
                rawMessage = "The supplied auth credential is incorrect, malformed or has expired.",
            ),
        )

        assertEquals(
            "This email is already registered. Please sign in or use forgot password.",
            AuthViewModel.friendlyError(
                errorCode = "ERROR_EMAIL_ALREADY_IN_USE",
                rawMessage = "The email address is already in use by another account.",
            ),
        )
    }

    @Test
    fun genericExceptionWithDisabledProviderMessage_doesNotSayAccountDeactivated() {
        val error = Exception("Sign-in provider is disabled for this project (PASSWORD_LOGIN_DISABLED).")
        val mapped = AuthViewModel.friendlyError(error)
        assertEquals(
            "Email/password sign-in is currently disabled for this project. Please contact support.",
            mapped,
        )
    }
}
