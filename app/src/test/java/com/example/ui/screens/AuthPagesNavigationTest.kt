package com.example.ui.screens

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.example.data.repository.AuthService
import com.example.ui.theme.View1onTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuthPagesNavigationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class FakeAuthService(
        var signUpResult: Result<Unit> = Result.success(Unit),
        var loginResult: Result<Unit> = Result.success(Unit),
        var resetResult: Result<Unit> = Result.success(Unit),
        var googleSignInResult: Result<Boolean> = Result.success(true),
        var appleSignInResult: Result<Boolean> = Result.success(true),
        var autoGoogleSignInResult: Boolean = false
    ) : AuthService {
        var lastSignUpFullName: String? = null
        var lastSignUpEmail: String? = null
        var lastLoginEmail: String? = null
        var lastResetEmail: String? = null
        var googleSignInCallCount = 0
        var appleSignInCallCount = 0
        var autoGoogleSignInCallCount = 0
        var signOutCalled = false

        override suspend fun signUp(fullName: String, email: String, password: String): Result<Unit> {
            lastSignUpFullName = fullName
            lastSignUpEmail = email
            return signUpResult
        }

        override suspend fun login(email: String, password: String): Result<Unit> {
            lastLoginEmail = email
            return loginResult
        }

        override suspend fun sendPasswordReset(email: String): Result<Unit> {
            lastResetEmail = email
            return resetResult
        }

        override suspend fun signInWithGoogle(context: Context): Result<Boolean> {
            googleSignInCallCount += 1
            return googleSignInResult
        }

        override suspend fun signInWithApple(context: Context): Result<Boolean> {
            appleSignInCallCount += 1
            return appleSignInResult
        }

        override suspend fun attemptAutoGoogleSignIn(context: Context): Boolean {
            autoGoogleSignInCallCount += 1
            return autoGoogleSignInResult
        }

        override fun signOut() {
            signOutCalled = true
        }
    }

    @Test
    fun navigation_betweenLoginSignUpAndForgotPassword_worksInsideView1on() {
        val fakeAuth = FakeAuthService()

        composeRule.setContent {
            View1onTheme {
                AuthNavHost(
                    authService = fakeAuth,
                    onAuthSuccess = {}
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Starts on Login Page
        composeRule.onNodeWithText("Sign in to VIEW1ON").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("login_email_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("login_password_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("login_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("forgot_password_link").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("go_to_signup_link").performScrollTo().assertIsDisplayed()

        // 2. Navigate to Sign Up Page via Create Account link
        composeRule.onNodeWithTag("go_to_signup_link").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Create VIEW1ON Account").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("signup_fullname_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("signup_email_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("signup_password_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("signup_confirm_password_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("create_account_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("go_to_login_link").performScrollTo().assertIsDisplayed()

        // 3. Navigate back to Login Page via Existing account? Login link
        composeRule.onNodeWithTag("go_to_login_link").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Sign in to VIEW1ON").performScrollTo().assertIsDisplayed()

        // 4. Navigate to Forgot Password Page via Forgot Password link
        composeRule.onNodeWithTag("forgot_password_link").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Reset Your Password").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("forgot_email_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("send_reset_email_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("back_to_login_button").performScrollTo().assertIsDisplayed()

        // 5. Navigate back to Login Page via Back to Login button
        composeRule.onNodeWithTag("back_to_login_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Sign in to VIEW1ON").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun signUpPage_validatesPasswordMismatch_andCreatesAccountOnValidInput() {
        val fakeAuth = FakeAuthService()
        var authSucceeded = false

        composeRule.setContent {
            View1onTheme {
                AuthNavHost(
                    authService = fakeAuth,
                    onAuthSuccess = { authSucceeded = true }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("go_to_signup_link").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("signup_fullname_input").performScrollTo().performTextInput("Tariq Hasan")
        composeRule.onNodeWithTag("signup_email_input").performScrollTo().performTextInput("tariq@view1on.com")
        composeRule.onNodeWithTag("signup_password_input").performScrollTo().performTextInput("secret123")
        composeRule.onNodeWithTag("signup_confirm_password_input").performScrollTo().performTextInput("mismatch")
        composeRule.onNodeWithTag("create_account_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("signup_error_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Passwords do not match.").assertIsDisplayed()
        assertEquals(null, fakeAuth.lastSignUpEmail)

        // Fix confirm password and submit
        composeRule.onNodeWithTag("signup_confirm_password_input").performScrollTo().performTextReplacement("secret123")
        composeRule.onNodeWithTag("create_account_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals("Tariq Hasan", fakeAuth.lastSignUpFullName)
        assertEquals("tariq@view1on.com", fakeAuth.lastSignUpEmail)
        assertTrue(authSucceeded)
    }

    @Test
    fun loginPage_showsErrorOnFailure_andNavigatesOnSuccess() {
        val failingAuth = FakeAuthService(
            loginResult = Result.failure(Exception("Invalid email address or password."))
        )
        var loggedIn = false

        composeRule.setContent {
            View1onTheme {
                LoginScreen(
                    authService = failingAuth,
                    onNavigateToSignUp = {},
                    onNavigateToForgotPassword = {},
                    onLoginSuccess = { loggedIn = true }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("login_email_input").performScrollTo().performTextInput("creator@view1on.com")
        composeRule.onNodeWithTag("login_password_input").performScrollTo().performTextInput("wrongpass")
        composeRule.onNodeWithTag("login_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("login_error_banner").performScrollTo().assertIsDisplayed()
        assertTrue(!loggedIn)

        // Now verify success path
        failingAuth.lastLoginEmail = null
        failingAuth.loginResult = Result.success(Unit)
        composeRule.onNodeWithTag("login_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals("creator@view1on.com", failingAuth.lastLoginEmail)
        assertTrue(loggedIn)
    }

    @Test
    fun forgotPasswordPage_showsSuccessAndErrorMessages() {
        val fakeAuth = FakeAuthService(
            resetResult = Result.success(Unit)
        )

        composeRule.setContent {
            View1onTheme {
                ForgotPasswordScreen(
                    authService = fakeAuth,
                    onBackToLogin = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("forgot_email_input").performScrollTo().performTextInput("user@view1on.com")
        composeRule.onNodeWithTag("send_reset_email_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals("user@view1on.com", fakeAuth.lastResetEmail)
        composeRule.onNodeWithTag("forgot_success_banner").performScrollTo().assertIsDisplayed()

        // Verify error message state
        fakeAuth.resetResult = Result.failure(Exception("No VIEW1ON account found for this email address."))
        composeRule.onNodeWithTag("send_reset_email_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("forgot_error_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("No VIEW1ON account found for this email address.").assertIsDisplayed()
    }

    @Test
    fun loginPage_googleSignInButton_handlesCancelErrorAndSuccess() {
        val fakeAuth = FakeAuthService(
            googleSignInResult = Result.success(false)
        )
        var loggedIn = false

        composeRule.setContent {
            View1onTheme {
                LoginScreen(
                    authService = fakeAuth,
                    onNavigateToSignUp = {},
                    onNavigateToForgotPassword = {},
                    onLoginSuccess = { loggedIn = true }
                )
            }
        }
        composeRule.waitForIdle()

        // 1. User cancels Google Credential Manager sheet -> no error banner, stays logged out
        composeRule.onNodeWithTag("google_signin_button").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(1, fakeAuth.googleSignInCallCount)
        assertFalse(loggedIn)
        composeRule.onNodeWithTag("login_error_banner").assertDoesNotExist()

        // 2. Credential Manager returns failure -> displays error banner cleanly
        fakeAuth.googleSignInResult = Result.failure(
            Exception("No Google account found on this device. Please add a Google account and try again.")
        )
        composeRule.onNodeWithTag("google_signin_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(2, fakeAuth.googleSignInCallCount)
        assertFalse(loggedIn)
        composeRule.onNodeWithTag("login_error_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("No Google account found on this device. Please add a Google account and try again.")
            .assertIsDisplayed()

        // 3. Google Sign-In succeeds -> navigates via onLoginSuccess
        fakeAuth.googleSignInResult = Result.success(true)
        composeRule.onNodeWithTag("google_signin_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(3, fakeAuth.googleSignInCallCount)
        assertTrue(loggedIn)
    }

    @Test
    fun signUpPage_googleSignInButton_triggersGoogleSignInAndHonorsAutoSignInFlag() {
        val fakeAuth = FakeAuthService(
            googleSignInResult = Result.success(true),
            autoGoogleSignInResult = true
        )
        var authSucceeded = false

        composeRule.setContent {
            View1onTheme {
                AuthNavHost(
                    authService = fakeAuth,
                    allowAutoGoogleSignIn = false,
                    onAuthSuccess = { authSucceeded = true }
                )
            }
        }
        composeRule.waitForIdle()

        // Auto sign-in skipped when user explicitly signed out in this session
        assertEquals(0, fakeAuth.autoGoogleSignInCallCount)
        assertFalse(authSucceeded)

        // Navigate to Sign Up Page and tap Google Sign-In button
        composeRule.onNodeWithTag("go_to_signup_link").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("signup_google_signin_button").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(1, fakeAuth.googleSignInCallCount)
        assertTrue(authSucceeded)
    }

    @Test
    fun loginPage_appleSignInButton_handlesCancelErrorAndSuccess() {
        val fakeAuth = FakeAuthService(
            appleSignInResult = Result.success(false)
        )
        var loggedIn = false

        composeRule.setContent {
            View1onTheme {
                LoginScreen(
                    authService = fakeAuth,
                    onNavigateToSignUp = {},
                    onNavigateToForgotPassword = {},
                    onLoginSuccess = { loggedIn = true }
                )
            }
        }
        composeRule.waitForIdle()

        // 1. User cancels Apple Sign-In -> no error banner, stays logged out
        composeRule.onNodeWithTag("apple_signin_button").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(1, fakeAuth.appleSignInCallCount)
        assertFalse(loggedIn)
        composeRule.onNodeWithTag("login_error_banner").assertDoesNotExist()

        // 2. Failure -> error banner displayed
        fakeAuth.appleSignInResult = Result.failure(
            Exception("Apple Sign-In is not enabled in Firebase Authentication Console.")
        )
        composeRule.onNodeWithTag("apple_signin_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(2, fakeAuth.appleSignInCallCount)
        assertFalse(loggedIn)
        composeRule.onNodeWithTag("login_error_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Apple Sign-In is not enabled in Firebase Authentication Console.")
            .assertIsDisplayed()

        // 3. Apple Sign-In succeeds -> navigates via onLoginSuccess
        fakeAuth.appleSignInResult = Result.success(true)
        composeRule.onNodeWithTag("apple_signin_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(3, fakeAuth.appleSignInCallCount)
        assertTrue(loggedIn)
    }

    @Test
    fun signUpPage_appleSignInButton_triggersAppleSignIn() {
        val fakeAuth = FakeAuthService(
            appleSignInResult = Result.success(true)
        )
        var authSucceeded = false

        composeRule.setContent {
            View1onTheme {
                AuthNavHost(
                    authService = fakeAuth,
                    allowAutoGoogleSignIn = false,
                    onAuthSuccess = { authSucceeded = true }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("go_to_signup_link").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("signup_apple_signin_button").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(1, fakeAuth.appleSignInCallCount)
        assertTrue(authSucceeded)
    }
}
