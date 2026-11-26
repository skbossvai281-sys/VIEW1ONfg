package com.example.data.repository

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.example.data.security.LoginAttemptGuard
import com.example.data.security.SecuritySanitizer
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.OAuthProvider
import com.google.firebase.auth.auth
import com.google.firebase.auth.userProfileChangeRequest
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.database
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

interface AuthService {
    suspend fun signUp(fullName: String, email: String, password: String): Result<Unit>
    suspend fun login(email: String, password: String): Result<Unit>
    suspend fun sendPasswordReset(email: String): Result<Unit>
    suspend fun signInWithGoogle(context: Context): Result<Boolean>
    suspend fun signInWithApple(context: Context): Result<Boolean>
    suspend fun attemptAutoGoogleSignIn(context: Context): Boolean = false
    suspend fun signOutCompletely(context: Context) {
        signOut()
    }
    fun signOut()
}

class FirebaseAuthService(
    private val auth: FirebaseAuth = Firebase.auth,
    private val database: FirebaseDatabase = Firebase.database,
    private val loginAttemptGuard: LoginAttemptGuard = LoginAttemptGuard()
) : AuthService {

    override suspend fun signUp(fullName: String, email: String, password: String): Result<Unit> {
        val trimmedName = fullName.trim()
        val trimmedEmail = email.trim()
        return try {
            val authResult = auth.createUserWithEmailAndPassword(trimmedEmail, password).await()
            val user = authResult.user
                ?: return Result.failure(IllegalStateException("Account created, but user session was unavailable."))

            val profileUpdates = userProfileChangeRequest {
                displayName = trimmedName
            }
            user.updateProfile(profileUpdates).await()

            // Trigger verification email for stronger security (non-blocking if offline)
            runCatching { user.sendEmailVerification().await() }

            // Save user profile in Firebase Realtime Database under users/{uid} (never store plain-text passwords)
            val userProfilePayload = mapOf(
                "uid" to user.uid,
                "fullName" to trimmedName,
                "email" to trimmedEmail,
                "role" to "user",
                "accountStatus" to "active",
                "authProvider" to "password",
                "createdAt" to ServerValue.TIMESTAMP
            )
            database.reference
                .child("users")
                .child(user.uid)
                .setValue(userProfilePayload)
                .await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Email/password sign up failed", e)
            Result.failure(Exception(mapFirebaseAuthError(e, "Unable to create account.")))
        }
    }

    override suspend fun login(email: String, password: String): Result<Unit> {
        val trimmedEmail = email.trim()
        val lockoutSeconds = loginAttemptGuard.checkLockoutRemainingSeconds(trimmedEmail)
        if (lockoutSeconds > 0L) {
            return Result.failure(
                IllegalStateException(
                    "Too many failed login attempts. Try again in ${lockoutSeconds}s or reset your password."
                )
            )
        }

        return try {
            auth.signInWithEmailAndPassword(trimmedEmail, password).await()
            loginAttemptGuard.reset(trimmedEmail)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val lockedNow = loginAttemptGuard.recordFailure(trimmedEmail)
            Log.e(TAG, "Email/password login failed", e)
            val baseMsg = mapFirebaseAuthError(e, "Login failed. Please check your credentials.")
            val message = if (lockedNow) {
                "$baseMsg Security protection temporarily locked login attempts for 60s."
            } else {
                baseMsg
            }
            Result.failure(Exception(message))
        }
    }

    override suspend fun sendPasswordReset(email: String): Result<Unit> {
        val trimmedEmail = email.trim()
        return try {
            auth.sendPasswordResetEmail(trimmedEmail).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Password reset email failed", e)
            Result.failure(Exception(mapFirebaseAuthError(e, "Failed to send password reset email.")))
        }
    }

    override suspend fun signInWithGoogle(context: Context): Result<Boolean> {
        val clientId = try {
            context.getString(R.string.default_web_client_id)
        } catch (_: Exception) {
            return Result.failure(
                IllegalStateException("Google Sign-In configuration missing: default_web_client_id not found.")
            )
        }

        val activityContext = context.findActivity() ?: context
        val credentialManager = CredentialManager.create(activityContext)
        val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()

        return try {
            val response = credentialManager.getCredential(activityContext, request)
            val cred = response.credential
            if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val idToken = GoogleIdTokenCredential.createFrom(cred.data).idToken
                val authResult = auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
                val user = authResult.user
                    ?: return Result.failure(IllegalStateException("Google Sign-In completed, but user session was unavailable."))
                runCatching { syncSocialUserToRtdb(user, providerName = "google") }
                Result.success(true)
            } else {
                Result.failure(IllegalStateException("Unexpected credential type received from Google Sign-In."))
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google Sign-In flow cancelled or dismissed: ${SecuritySanitizer.redactSensitiveLogText(e.message)}")
            Result.success(false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: NoCredentialException) {
            Log.w(TAG, "No Google credential available: ${SecuritySanitizer.redactSensitiveLogText(e.message)}")
            Result.failure(
                Exception("No Google account found on this device. Please add a Google account and try again.")
            )
        } catch (e: GetCredentialException) {
            val safeMsg = SecuritySanitizer.redactSensitiveLogText(e.localizedMessage ?: e.message)
                .ifBlank { "Google Sign-In failed. Please try again." }
            Log.e(TAG, "Credential Manager Google Sign-In failed: $safeMsg")
            Result.failure(Exception(safeMsg))
        } catch (e: Exception) {
            Log.e(TAG, "Google Sign-In with Firebase failed: ${SecuritySanitizer.redactSensitiveLogText(e.message)}")
            Result.failure(Exception(mapFirebaseAuthError(e, "Google Sign-In failed. Please try again.")))
        }
    }

    override suspend fun signInWithApple(context: Context): Result<Boolean> {
        val activity = context.findActivity()
            ?: return Result.failure(IllegalStateException("Unable to open Apple Sign-In outside an Activity context."))

        val provider = OAuthProvider.newBuilder("apple.com")
            .setScopes(listOf("email", "name"))
            .build()

        return try {
            val pendingTask = auth.pendingAuthResult
            val authResult = if (pendingTask != null) {
                pendingTask.await()
            } else {
                auth.startActivityForSignInWithProvider(activity, provider).await()
            }
            val user = authResult.user
                ?: return Result.failure(IllegalStateException("Apple Sign-In completed, but user session was unavailable."))
            runCatching { syncSocialUserToRtdb(user, providerName = "apple") }
            Result.success(true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseAuthException) {
            val code = e.errorCode
            val messageLower = e.localizedMessage?.lowercase().orEmpty()
            if (code == "ERROR_WEB_CONTEXT_CANCELED" ||
                code.contains("CANCELED", ignoreCase = true) ||
                messageLower.contains("canceled") ||
                messageLower.contains("cancelled")
            ) {
                Log.w(TAG, "Apple Sign-In flow cancelled by user: $code", e)
                Result.success(false)
            } else if (code == "ERROR_OPERATION_NOT_ALLOWED") {
                Result.failure(Exception("Apple Sign-In is not enabled in Firebase Authentication Console."))
            } else {
                Log.e(TAG, "Apple Sign-In Firebase error ($code)", e)
                Result.failure(Exception(mapFirebaseAuthError(e, "Apple Sign-In failed. Please try again.")))
            }
        } catch (e: Exception) {
            val messageLower = e.localizedMessage?.lowercase().orEmpty()
            if (messageLower.contains("canceled") || messageLower.contains("cancelled")) {
                Log.w(TAG, "Apple Sign-In dismissed by user", e)
                Result.success(false)
            } else {
                Log.e(TAG, "Apple Sign-In failed", e)
                Result.failure(Exception(mapFirebaseAuthError(e, "Apple Sign-In failed. Please try again.")))
            }
        }
    }

    override suspend fun attemptAutoGoogleSignIn(context: Context): Boolean {
        if (auth.currentUser != null) return true
        val clientId = try {
            context.getString(R.string.default_web_client_id)
        } catch (_: Exception) {
            return false
        }

        val activityContext = context.findActivity() ?: context
        val credentialManager = CredentialManager.create(activityContext)
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(clientId)
            .setAutoSelectEnabled(true)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        return try {
            val response = credentialManager.getCredential(activityContext, request)
            val cred = response.credential
            if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val idToken = GoogleIdTokenCredential.createFrom(cred.data).idToken
                val authResult = auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
                val user = authResult.user ?: return false
                runCatching { syncSocialUserToRtdb(user, providerName = "google") }
                true
            } else {
                false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "Silent Google Sign-In skipped: ${SecuritySanitizer.redactSensitiveLogText(e.message)}")
            false
        }
    }

    override suspend fun signOutCompletely(context: Context) {
        withContext(NonCancellable) {
            try {
                CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(TAG, "Failed to clear credential state: ${SecuritySanitizer.redactSensitiveLogText(e.message)}")
            } finally {
                auth.signOut()
            }
        }
    }

    override fun signOut() {
        auth.signOut()
    }

    private suspend fun syncSocialUserToRtdb(user: FirebaseUser, providerName: String) {
        val userRef = database.reference.child("users").child(user.uid)
        val existing = userRef.get().await()
        val incomingName = user.displayName?.trim().takeIf { !it.isNullOrBlank() }
        val incomingEmail = user.email?.trim().takeIf { !it.isNullOrBlank() }
        val photoUrl = user.photoUrl?.toString()?.takeIf { it.isNotBlank() }

        if (!existing.exists()) {
            val payload = mutableMapOf<String, Any>(
                "uid" to user.uid,
                "fullName" to (incomingName ?: "VIEW1ON Creator"),
                "email" to (incomingEmail ?: ""),
                "role" to "user",
                "accountStatus" to "active",
                "authProvider" to providerName,
                "createdAt" to ServerValue.TIMESTAMP
            )
            if (photoUrl != null) {
                payload["photoUrl"] = photoUrl
            }
            userRef.setValue(payload).await()
        } else {
            val updates = mutableMapOf<String, Any>(
                "lastLoginAt" to ServerValue.TIMESTAMP
            )
            if (incomingName != null) {
                updates["fullName"] = incomingName
            }
            if (incomingEmail != null) {
                updates["email"] = incomingEmail
            }
            if (photoUrl != null) {
                updates["photoUrl"] = photoUrl
            }
            userRef.updateChildren(updates).await()
        }
    }

    private fun mapFirebaseAuthError(error: Exception, fallback: String): String {
        return when (error) {
            is FirebaseAuthWeakPasswordException ->
                "Password is too weak. Please use at least 6 characters."
            is FirebaseAuthInvalidCredentialsException ->
                "Invalid email address or password."
            is FirebaseAuthUserCollisionException ->
                "An account already exists with this email address."
            is FirebaseAuthInvalidUserException ->
                "No VIEW1ON account found for this email address."
            is FirebaseNetworkException ->
                "Network error. Please check your internet connection and try again."
            is FirebaseAuthException ->
                error.localizedMessage ?: fallback
            else ->
                error.localizedMessage ?: fallback
        }
    }

    private companion object {
        const val TAG = "FirebaseAuthService"
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

fun isValidEmailAddress(email: String): Boolean = EMAIL_REGEX.matches(email.trim())

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

fun isNetworkAvailable(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
    val network = cm.activeNetwork ?: return false
    val capabilities = cm.getNetworkCapabilities(network) ?: return false
    return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}
