package com.example.control

import android.content.Context
import android.util.Log
import androidx.annotation.Keep
import com.example.BuildConfig
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.data.security.DeviceSecurityTracker
import com.example.data.security.SecuritySanitizer
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

@Keep
@IgnoreExtraProperties
data class UserDeviceSession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val deviceId: String = "",
    val deviceName: String = "",
    val deviceType: String = "Android Device",
    val osVersion: String = "",
    val networkType: String = "",
    val appVersion: String = "",
    val active: Boolean = true,
    val revoked: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val lastSeenAt: Timestamp? = null
)

sealed interface SessionHealthState {
    data object Unauthenticated : SessionHealthState
    data class Active(
        val uid: String,
        val deviceId: String,
        val lastRefreshedAtMs: Long,
        val expiresAtMs: Long
    ) : SessionHealthState

    data class Expired(val reason: String) : SessionHealthState
}

/**
 * Manages Session Restore, Persistent Login validation, Automatic Firebase ID Token Refresh,
 * Session Expiration Handling, and Multi-device User Session Management.
 */
class SessionControlManager(
    context: Context,
    private val vault: SecureSessionVault,
    private val db: FirebaseFirestore
) {
    private val appContext = context.applicationContext
    private val auth: FirebaseAuth = Firebase.auth
    private val deviceTracker = DeviceSecurityTracker(appContext)

    private val _sessionHealth = MutableStateFlow<SessionHealthState>(SessionHealthState.Unauthenticated)
    val sessionHealth: StateFlow<SessionHealthState> = _sessionHealth.asStateFlow()

    val currentDeviceId: String
        get() = deviceTracker.getOrCreateInstallationDeviceId()

    private var idTokenListener: FirebaseAuth.IdTokenListener? = null

    fun startTokenListener() {
        if (idTokenListener != null) return
        val listener = FirebaseAuth.IdTokenListener { firebaseAuth ->
            val user = firebaseAuth.currentUser
            if (user == null) {
                _sessionHealth.value = SessionHealthState.Unauthenticated
            } else {
                val now = System.currentTimeMillis()
                vault.savePreservedState { it.copy(lastActiveUid = user.uid) }
                if (_sessionHealth.value !is SessionHealthState.Expired) {
                    val savedExpires = vault.preservedState.value.sessionExpiresAtMs
                    val expiresAt = if (savedExpires > now) savedExpires else now + 3_600_000L
                    _sessionHealth.value = SessionHealthState.Active(
                        uid = user.uid,
                        deviceId = currentDeviceId,
                        lastRefreshedAtMs = vault.preservedState.value.sessionIssuedAtMs.takeIf { it > 0L } ?: now,
                        expiresAtMs = expiresAt
                    )
                }
            }
        }
        idTokenListener = listener
        auth.addIdTokenListener(listener)
    }

    fun stopTokenListener() {
        idTokenListener?.let { auth.removeIdTokenListener(it) }
        idTokenListener = null
    }

    /**
     * Refreshes the Firebase ID token automatically if it is older than 45 minutes or expired,
     * and detects revoked/expired server credentials.
     */
    suspend fun refreshTokenIfNeeded(force: Boolean = false): Result<Boolean> = runCatching {
        val user = auth.currentUser ?: run {
            _sessionHealth.value = SessionHealthState.Unauthenticated
            return@runCatching false
        }
        val now = System.currentTimeMillis()
        val preserved = vault.preservedState.value
        val ageMs = now - preserved.sessionIssuedAtMs
        val needsRefresh = force ||
            preserved.sessionIssuedAtMs == 0L ||
            ageMs >= TOKEN_REFRESH_THRESHOLD_MS ||
            (preserved.sessionExpiresAtMs in 1..now)

        if (!needsRefresh) {
            return@runCatching true
        }

        val tokenResult = user.getIdToken(true).await()
        val issuedMs = (tokenResult.issuedAtTimestamp.takeIf { it > 0L }?.times(1000L)) ?: now
        val expiresMs = (tokenResult.expirationTimestamp.takeIf { it > 0L }?.times(1000L)) ?: (now + 3_600_000L)

        vault.savePreservedState {
            it.copy(
                lastActiveUid = user.uid,
                sessionIssuedAtMs = issuedMs,
                sessionExpiresAtMs = expiresMs
            )
        }
        _sessionHealth.value = SessionHealthState.Active(
            uid = user.uid,
            deviceId = currentDeviceId,
            lastRefreshedAtMs = issuedMs,
            expiresAtMs = expiresMs
        )
        true
    }.onFailure { err ->
        Log.w(TAG, "Token refresh check failed: ${SecuritySanitizer.redactSensitiveLogText(err.message)}")
        val msg = err.message.orEmpty().lowercase()
        if (msg.contains("expired") || msg.contains("revoked") || msg.contains("disabled") || msg.contains("user-not-found")) {
            _sessionHealth.value = SessionHealthState.Expired(
                "Your authentication session expired or was revoked from another device. Please sign in again."
            )
        }
    }

    suspend fun registerOrHeartbeatCurrentDevice(): Result<Unit> = runCatching {
        val uid = auth.currentUser?.uid ?: error("Not authenticated")
        val snap = deviceTracker.captureSnapshot()
        val ref = db.collection("users").document(uid)
            .collection("deviceSessions").document(snap.deviceId)
        try {
            val existing = ref.get().await()
            if (!existing.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "deviceId" to snap.deviceId,
                    "deviceName" to snap.deviceName.take(120),
                    "deviceType" to snap.deviceType,
                    "osVersion" to snap.osVersion.take(40),
                    "networkType" to snap.networkType.take(40),
                    "appVersion" to BuildConfig.VERSION_NAME.take(40),
                    "active" to true,
                    "revoked" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "lastSeenAt" to FieldValue.serverTimestamp()
                )
                ref.set(payload).await()
            } else {
                val wasRevoked = existing.getBoolean("revoked") == true
                if (wasRevoked) {
                    _sessionHealth.value = SessionHealthState.Expired(
                        "This device session was revoked from another device."
                    )
                    return@runCatching
                }
                ref.update(
                    mapOf(
                        "deviceName" to snap.deviceName.take(120),
                        "networkType" to snap.networkType.take(40),
                        "appVersion" to BuildConfig.VERSION_NAME.take(40),
                        "active" to true,
                        "revoked" to false,
                        "lastSeenAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            throw e
        }
    }

    suspend fun markCurrentDeviceClosed() {
        val uid = auth.currentUser?.uid ?: return
        val deviceId = currentDeviceId
        val ref = db.collection("users").document(uid)
            .collection("deviceSessions").document(deviceId)
        runCatching {
            ref.update(
                mapOf(
                    "active" to false,
                    "lastSeenAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    fun observeUserDeviceSessions(uid: String): Flow<List<UserDeviceSession>> = flow {
        val currentUid = auth.currentUser?.uid ?: throw IllegalStateException("Not authenticated")
        if (currentUid != uid) throw IllegalStateException("UID mismatch observing device sessions")
        val col = db.collection("users").document(uid).collection("deviceSessions")
        col.snapshots()
            .map { snap ->
                snap.toObjects(UserDeviceSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.lastSeenAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                val fs = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fs == null && error is CancellationException) throw error
                if (fs != null) handleFirestoreError(fs, OperationType.LIST, "users/$uid/deviceSessions")
                throw error
            }
            .collect { emit(it) }
    }

    fun observeCurrentDeviceRevoked(uid: String): Flow<Boolean> = flow {
        val ref = db.collection("users").document(uid)
            .collection("deviceSessions").document(currentDeviceId)
        ref.snapshots()
            .map { snap -> snap.exists() && snap.getBoolean("revoked") == true }
            .catch { error ->
                if (error is CancellationException) throw error
                emit(false)
            }
            .collect { emit(it) }
    }

    suspend fun revokeDeviceSession(uid: String, targetDeviceId: String): Result<Unit> = runCatching {
        val ref = db.collection("users").document(uid)
            .collection("deviceSessions").document(targetDeviceId)
        try {
            ref.update(
                mapOf(
                    "active" to false,
                    "revoked" to true,
                    "lastSeenAt" to FieldValue.serverTimestamp()
                )
            ).await()
            if (targetDeviceId == currentDeviceId) {
                _sessionHealth.value = SessionHealthState.Expired("You ended this device session.")
            }
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            throw e
        }
    }

    suspend fun revokeAllOtherDevices(uid: String): Result<Int> = runCatching {
        val snap = db.collection("users").document(uid)
            .collection("deviceSessions").get().await()
        var revokedCount = 0
        for (doc in snap.documents) {
            if (doc.id != currentDeviceId && doc.getBoolean("revoked") != true) {
                doc.reference.update(
                    mapOf(
                        "active" to false,
                        "revoked" to true,
                        "lastSeenAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                revokedCount++
            }
        }
        revokedCount
    }

    fun markSessionExpired(reason: String) {
        _sessionHealth.value = SessionHealthState.Expired(reason)
    }

    companion object {
        private const val TAG = "SessionControlManager"
        private const val TOKEN_REFRESH_THRESHOLD_MS = 45L * 60L * 1000L
    }
}
