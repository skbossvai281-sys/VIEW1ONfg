package com.example.control

import android.util.Log
import com.example.BuildConfig
import com.example.data.remote.unwrapFirestoreMessage
import com.example.data.security.SecuritySanitizer
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.UUID

data class RecoverableUiError(
    val id: String,
    val title: String,
    val friendlyMessage: String,
    val isNetworkRelated: Boolean,
    val isAuthExpired: Boolean,
    val timestampMs: Long
)

object AppErrorMapper {
    fun toFriendlyMessage(throwable: Throwable, fallback: String = "Something went wrong. Please try again."): String {
        val fs = generateSequence(throwable) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fs != null) {
            return when (fs.code) {
                FirebaseFirestoreException.Code.UNAVAILABLE,
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                    "Connection interrupted. Changes are queued safely and will sync automatically when online."
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    "Access restricted for this action. Verify your session or permissions."
                FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                    "Your session expired. Sign in again to continue securely."
                FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED ->
                    "Rate limit reached temporarily. Please pause a moment before retrying."
                else -> fs.unwrapFirestoreMessage(fallback)
            }
        }

        val authEx = generateSequence(throwable) { it.cause }
            .filterIsInstance<FirebaseAuthException>()
            .firstOrNull()
        if (authEx != null) {
            return when (authEx.errorCode) {
                "ERROR_USER_TOKEN_EXPIRED",
                "ERROR_INVALID_USER_TOKEN",
                "ERROR_USER_NOT_FOUND",
                "ERROR_USER_DISABLED" ->
                    "Your login session is no longer valid. Please sign in again."
                "ERROR_NETWORK_REQUEST_FAILED" ->
                    "Network unavailable while verifying account. Check your connection."
                "ERROR_TOO_MANY_REQUESTS" ->
                    "Too many security attempts. Wait a moment and try again."
                else -> SecuritySanitizer.redactSensitiveLogText(authEx.localizedMessage).ifBlank {
                    "Authentication check failed. Please retry."
                }
            }
        }

        return when {
            throwable is UnknownHostException || throwable is SocketTimeoutException || throwable is IOException ->
                "Unable to reach VIEW1ON servers. Working with offline queue until reconnected."
            throwable is FirebaseException ->
                SecuritySanitizer.redactSensitiveLogText(throwable.localizedMessage).ifBlank { fallback }
            else -> SecuritySanitizer.redactSensitiveLogText(throwable.message).ifBlank { fallback }
        }
    }
}

/**
 * Global crash handler, CoroutineExceptionHandler, sanitized telemetry reporter,
 * and automatic non-fatal recovery state holder.
 */
class GlobalErrorAndCrashReporter(
    private val vault: SecureSessionVault,
    private val lifecycleMonitor: AppLifecycleMonitor,
    private val firestoreProvider: () -> FirebaseFirestore?,
    private val currentUidProvider: () -> String?
) {
    private val _crashHistory = MutableStateFlow(vault.getCrashRecords())
    val crashHistory: StateFlow<List<SanitizedCrashRecord>> = _crashHistory.asStateFlow()

    private val _activeErrorBanner = MutableStateFlow<RecoverableUiError?>(null)
    val activeErrorBanner: StateFlow<RecoverableUiError?> = _activeErrorBanner.asStateFlow()

    private val _recoveryCount = MutableStateFlow(0)
    val recoveryCount: StateFlow<Int> = _recoveryCount.asStateFlow()

    private var installed = false
    private var previousHandler: Thread.UncaughtExceptionHandler? = null

    val coroutineExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        reportNonFatal("BackgroundCoroutine", throwable)
    }

    @Synchronized
    fun installUncaughtHandler() {
        if (installed) return
        installed = true
        previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            recordCrashLocally(
                source = "Thread:${thread.name}",
                throwable = throwable,
                isFatal = true
            )
            previousHandler?.uncaughtException(thread, throwable)
        }
    }

    fun reportNonFatal(source: String, throwable: Throwable, showBanner: Boolean = true): RecoverableUiError {
        val record = recordCrashLocally(source = source, throwable = throwable, isFatal = false)
        val friendly = AppErrorMapper.toFriendlyMessage(throwable)
        val isNet = throwable is IOException ||
            generateSequence(throwable) { it.cause }
                .any { it is FirebaseFirestoreException && it.code == FirebaseFirestoreException.Code.UNAVAILABLE }
        val isAuthExpired = generateSequence(throwable) { it.cause }
            .filterIsInstance<FirebaseAuthException>()
            .any {
                it.errorCode in setOf(
                    "ERROR_USER_TOKEN_EXPIRED",
                    "ERROR_INVALID_USER_TOKEN",
                    "ERROR_USER_DISABLED"
                )
            } || generateSequence(throwable) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .any { it.code == FirebaseFirestoreException.Code.UNAUTHENTICATED }

        val uiError = RecoverableUiError(
            id = record.id,
            title = if (isAuthExpired) "Session Expired" else if (isNet) "Connection Issue" else "Recovered Error",
            friendlyMessage = friendly,
            isNetworkRelated = isNet,
            isAuthExpired = isAuthExpired,
            timestampMs = record.timestampMs
        )
        if (showBanner) {
            _activeErrorBanner.value = uiError
        }
        return uiError
    }

    fun dismissBanner() {
        _activeErrorBanner.value = null
        _recoveryCount.value += 1
    }

    fun clearHistory() {
        vault.clearCrashRecords()
        _crashHistory.value = emptyList()
    }

    suspend fun uploadRecentCrashTelemetryIfSignedIn(): Result<Int> = runCatching {
        val uid = currentUidProvider()?.takeIf { it.isNotBlank() } ?: return@runCatching 0
        val db = firestoreProvider() ?: return@runCatching 0
        val recent = vault.getCrashRecords().take(3)
        var uploaded = 0
        for (item in recent) {
            val payload = mapOf(
                "userId" to uid,
                "source" to item.source.take(80),
                "errorType" to item.errorType.take(80),
                "sanitizedMessage" to item.sanitizedMessage.take(500),
                "appVersion" to BuildConfig.VERSION_NAME.take(40),
                "lifecyclePhase" to item.lifecyclePhase.take(40),
                "isFatal" to item.isFatal,
                "createdAt" to FieldValue.serverTimestamp()
            )
            runCatching {
                db.collection("users").document(uid)
                    .collection("crashReports").document(item.id)
                    .set(payload)
                    .await()
                uploaded++
            }
        }
        uploaded
    }

    private fun recordCrashLocally(
        source: String,
        throwable: Throwable,
        isFatal: Boolean
    ): SanitizedCrashRecord {
        val sanitizedMsg = SecuritySanitizer.redactSensitiveLogText(
            throwable.message ?: throwable::class.java.simpleName
        ).ifBlank { throwable::class.java.simpleName }.take(450)
        val record = SanitizedCrashRecord(
            id = "err_${UUID.randomUUID().toString().replace("-", "").take(14)}",
            source = SecuritySanitizer.sanitizePlainText(source, 80).ifBlank { "app" },
            errorType = throwable::class.java.simpleName.take(80),
            sanitizedMessage = sanitizedMsg,
            lifecyclePhase = lifecycleMonitor.state.value.currentPhase.name.take(40),
            isFatal = isFatal,
            timestampMs = System.currentTimeMillis()
        )
        _crashHistory.value = vault.appendCrashRecord(record)
        Log.w(TAG, "Captured ${if (isFatal) "fatal" else "handled"} error [$source]: ${record.errorType}")
        return record
    }

    companion object {
        private const val TAG = "View1onErrorReporter"
    }
}
