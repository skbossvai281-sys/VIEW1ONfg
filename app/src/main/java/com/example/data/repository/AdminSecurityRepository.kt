package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.model.AdminAccessStatus
import com.example.data.model.AdminActivityLog
import com.example.data.model.AdminAuditLog
import com.example.data.model.AdminInvitation
import com.example.data.model.AdminLoginEvent
import com.example.data.model.AdminPermission
import com.example.data.model.AdminRecord
import com.example.data.model.AdminSession
import com.example.data.model.AdminStatus
import com.example.data.model.OwnerConfig
import com.example.data.model.AiAuditLogRecord
import com.example.data.model.SecurityAlert
import com.example.data.model.SecurityBackupRecord
import com.example.data.model.SecurityEventRecord
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.data.security.DeviceSnapshot
import com.example.data.security.SecuritySanitizer
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.appcheck.appCheck
import com.google.firebase.auth.auth
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.database
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

sealed interface SessionValidity {
    data object Valid : SessionValidity
    data class Revoked(val reason: String) : SessionValidity
}

class AdminSecurityRepository(
    private val db: FirebaseFirestore,
    private val rtdb: FirebaseDatabase? = runCatching { Firebase.database }.getOrNull()
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in.")
    }

    private fun isCurrentUserMainOwnerSync(): Boolean {
        val user = auth.currentUser ?: return false
        return user.uid == MAIN_OWNER_UID ||
            (user.isEmailVerified && user.email.equals(MAIN_OWNER_EMAIL, ignoreCase = false))
    }

    suspend fun ensureMainOwnerLocked(): OwnerConfig? {
        val user = auth.currentUser ?: return null
        val ownerRef = db.collection("ownerConfig").document("main")
        val existingSnap = runCatching { ownerRef.get().await() }.getOrNull()
        val existingConfig = existingSnap?.toObject(
            OwnerConfig::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        )
        if (existingConfig != null) {
            return existingConfig
        }
        if (isCurrentUserMainOwnerSync()) {
            val resolvedEmail = user.email?.trim()?.takeIf { it.isNotBlank() } ?: MAIN_OWNER_EMAIL
            val payload = mapOf(
                "ownerUid" to user.uid,
                "ownerEmail" to resolvedEmail,
                "locked" to true,
                "requireEmailVerificationForAdmins" to true,
                "alertOnUnfamiliarDevice" to true,
                "maxFailedLoginAttempts" to 5L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            runCatching { ownerRef.set(payload).await() }
            mirrorRtdb("ownerConfig/main", mapOf(
                "ownerUid" to user.uid,
                "ownerEmail" to resolvedEmail,
                "locked" to true,
                "requireEmailVerificationForAdmins" to true,
                "alertOnUnfamiliarDevice" to true,
                "maxFailedLoginAttempts" to 5L,
                "updatedAt" to ServerValue.TIMESTAMP
            ))
            return OwnerConfig(
                id = "main",
                ownerUid = user.uid,
                ownerEmail = resolvedEmail,
                locked = true
            )
        }
        return null
    }

    suspend fun updateOwnerSecuritySettings(
        requireEmailVerificationForAdmins: Boolean,
        alertOnUnfamiliarDevice: Boolean,
        maxFailedLoginAttempts: Long
    ): Result<Unit> = runCatching {
        val uid = requireUserId()
        require(isCurrentUserMainOwnerSync()) { "Only Main Owner can update owner security settings." }
        val resolvedEmail = auth.currentUser?.email?.trim()?.takeIf { it.isNotBlank() } ?: MAIN_OWNER_EMAIL
        val ownerRef = db.collection("ownerConfig").document("main")
        ensureMainOwnerLocked()
        val clampedAttempts = maxFailedLoginAttempts.coerceIn(3L, 20L)
        ownerRef.update(
            mapOf(
                "requireEmailVerificationForAdmins" to requireEmailVerificationForAdmins,
                "alertOnUnfamiliarDevice" to alertOnUnfamiliarDevice,
                "maxFailedLoginAttempts" to clampedAttempts,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        mirrorRtdb("ownerConfig/main", mapOf(
            "ownerUid" to uid,
            "ownerEmail" to resolvedEmail,
            "locked" to true,
            "requireEmailVerificationForAdmins" to requireEmailVerificationForAdmins,
            "alertOnUnfamiliarDevice" to alertOnUnfamiliarDevice,
            "maxFailedLoginAttempts" to clampedAttempts,
            "updatedAt" to ServerValue.TIMESTAMP
        ))
        logAuditAction(uid, "OWNER_SECURITY_SETTINGS", "main", "Updated owner security settings")
    }

    suspend fun checkAdminAccess(): AdminAccessStatus {
        val user = auth.currentUser ?: return AdminAccessStatus()
        val emailVerified = user.isEmailVerified

        if (user.uid == MAIN_OWNER_UID || (emailVerified && user.email == MAIN_OWNER_EMAIL)) {
            val config = ensureMainOwnerLocked()
            if (config == null || config.ownerUid == user.uid || user.uid == MAIN_OWNER_UID) {
                return AdminAccessStatus(
                    isMainOwner = true,
                    isActiveAdmin = false,
                    hasPendingInvitation = false,
                    adminStatus = AdminStatus.ACTIVE,
                    emailVerified = emailVerified || user.uid == MAIN_OWNER_UID,
                    permissions = AdminPermission.entries.toSet(),
                    roleLabel = "Main Owner"
                )
            }
        }

        val adminRecord = runCatching {
            db.collection("admins").document(user.uid).get().await()
                .toObject(AdminRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }.getOrNull()

        if (adminRecord != null) {
            val isActive = adminRecord.status == AdminStatus.ACTIVE
            val isInvited = adminRecord.status == AdminStatus.INVITED || adminRecord.status == AdminStatus.PENDING
            return AdminAccessStatus(
                isMainOwner = false,
                isActiveAdmin = isActive,
                hasPendingInvitation = isInvited,
                adminStatus = adminRecord.status,
                emailVerified = emailVerified,
                permissions = if (isActive) adminRecord.permissionEnums() else emptySet(),
                roleLabel = adminRecord.roleLabel
            )
        }

        // Check email-based invitation if user hasn't been mapped by UID yet
        val userEmail = user.email
        val hasInvite = if (!userEmail.isNullOrBlank()) {
            runCatching {
                !db.collection("adminInvitations")
                    .whereEqualTo("targetEmail", userEmail.lowercase())
                    .whereEqualTo("status", "pending")
                    .limit(1)
                    .get()
                    .await()
                    .isEmpty
            }.getOrDefault(false)
        } else {
            false
        }

        return AdminAccessStatus(
            isMainOwner = false,
            isActiveAdmin = false,
            hasPendingInvitation = hasInvite,
            adminStatus = if (hasInvite) AdminStatus.INVITED else "none",
            emailVerified = emailVerified
        )
    }

    suspend fun sendEmailVerification(): Result<Unit> = runCatching {
        val user = auth.currentUser ?: error("Not authenticated.")
        user.sendEmailVerification().await()
    }

    suspend fun reloadEmailVerificationStatus(): Result<Boolean> = runCatching {
        val user = auth.currentUser ?: error("Not authenticated.")
        user.reload().await()
        user.isEmailVerified
    }

    /**
     * Main Owner ONLY: Adds a direct admin (when targetUid is provided) and/or issues an invitation.
     * Prevents duplicate admin entries for the same UID or email, and prevents adding the Main Owner.
     */
    suspend fun addOrInviteAdmin(
        targetUid: String?,
        name: String,
        email: String,
        profileInfo: String,
        roleLabel: String,
        permissions: List<AdminPermission>,
        initialStatus: String
    ): Result<String> = runCatching {
        val actorUid = requireUserId()
        require(isCurrentUserMainOwnerSync()) { "Only the single Main Owner can add or invite admins." }
        val cleanName = name.trim().take(80)
        val cleanEmail = email.trim().lowercase().take(160)
        val cleanRole = roleLabel.trim().ifBlank { "Task Admin" }.take(60)
        val cleanProfile = profileInfo.trim().take(300)
        val cleanUid = targetUid?.trim()?.takeIf { it.isNotBlank() }

        require(cleanName.length >= 2) { "Admin name is required." }
        require(isValidEmailAddress(cleanEmail)) { "Valid admin email is required." }
        require(!cleanEmail.equals(MAIN_OWNER_EMAIL, ignoreCase = true)) {
            "Main Owner account cannot be added as a secondary admin."
        }
        require(cleanUid != actorUid && cleanUid != MAIN_OWNER_UID) {
            "Main Owner cannot be downgraded to an admin record."
        }
        require(permissions.isNotEmpty()) { "Select at least one admin permission." }
        val normalizedStatus = when (initialStatus) {
            AdminStatus.ACTIVE, AdminStatus.INVITED, AdminStatus.PENDING, AdminStatus.SUSPENDED -> initialStatus
            else -> AdminStatus.INVITED
        }

        // Duplicate prevention check
        val existingAdmins = db.collection("admins").get().await()
            .toObjects(AdminRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        if (existingAdmins.any {
                it.email.equals(cleanEmail, ignoreCase = true) ||
                    (cleanUid != null && it.userId == cleanUid)
            }
        ) {
            throw IllegalStateException("An admin account already exists for this email or UID.")
        }

        val existingInvites = db.collection("adminInvitations")
            .whereEqualTo("targetEmail", cleanEmail)
            .whereEqualTo("status", "pending")
            .get()
            .await()
        if (!existingInvites.isEmpty) {
            throw IllegalStateException("A pending admin invitation already exists for $cleanEmail.")
        }

        val permKeys = permissions.map { it.key }.distinct()

        // Try resolving targetUid from users collection if omitted
        val resolvedUid = cleanUid ?: runCatching {
            db.collection("users")
                .whereEqualTo("email", cleanEmail)
                .limit(1)
                .get()
                .await()
                .documents
                .firstOrNull()
                ?.id
        }.getOrNull()

        val inviteRef = db.collection("adminInvitations").document()
        val invitePayload = mapOf(
            "targetEmail" to cleanEmail,
            "targetUid" to resolvedUid,
            "adminName" to cleanName,
            "profileInfo" to cleanProfile,
            "roleLabel" to cleanRole,
            "permissions" to permKeys,
            "status" to if (normalizedStatus == AdminStatus.ACTIVE && resolvedUid != null) "accepted" else "pending",
            "invitedByUid" to actorUid,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }.mapValues { it.value!! }

        try {
            inviteRef.set(invitePayload).await()
            mirrorRtdb("adminInvitations/${inviteRef.id}", mapOf(
                "targetEmail" to cleanEmail,
                "targetUid" to (resolvedUid ?: ""),
                "adminName" to cleanName,
                "roleLabel" to cleanRole,
                "status" to if (normalizedStatus == AdminStatus.ACTIVE && resolvedUid != null) "accepted" else "pending",
                "invitedByUid" to actorUid
            ))

            if (resolvedUid != null) {
                val adminRef = db.collection("admins").document(resolvedUid)
                val adminPayload = mapOf(
                    "userId" to resolvedUid,
                    "name" to cleanName,
                    "email" to cleanEmail,
                    "profileInfo" to cleanProfile,
                    "roleLabel" to cleanRole,
                    "permissions" to permKeys,
                    "status" to normalizedStatus,
                    "assignedByUid" to actorUid,
                    "invitationId" to inviteRef.id,
                    "invitationAccepted" to (normalizedStatus == AdminStatus.ACTIVE),
                    "emailVerified" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                adminRef.set(adminPayload).await()
                mirrorAdminToRtdb(resolvedUid, cleanName, cleanEmail, cleanRole, permKeys, normalizedStatus, actorUid)
                logAuditAction(actorUid, "ADD_ADMIN", resolvedUid, "Added admin $cleanEmail with ${permKeys.joinToString()}")
                resolvedUid
            } else {
                logAuditAction(actorUid, "INVITE_ADMIN", inviteRef.id, "Invited $cleanEmail with ${permKeys.joinToString()}")
                inviteRef.id
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, inviteRef.path)
            throw e
        }
    }

    /**
     * Main Owner ONLY: Updates admin details and/or permission set.
     */
    suspend fun updateAdminDetailsAndPermissions(
        targetUid: String,
        name: String,
        profileInfo: String,
        roleLabel: String,
        permissions: List<AdminPermission>
    ): Result<Unit> = runCatching {
        val actorUid = requireUserId()
        require(isCurrentUserMainOwnerSync()) { "Only Main Owner can edit admin details or permissions." }
        require(targetUid != actorUid && targetUid != MAIN_OWNER_UID) {
            "Main Owner permissions cannot be edited or downgraded."
        }
        require(permissions.isNotEmpty()) { "Admin must retain at least one permission." }

        val adminRef = db.collection("admins").document(targetUid)
        val snap = adminRef.get().await()
        val existing = snap.toObject(AdminRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?: throw IllegalStateException("Admin record not found.")

        val permKeys = permissions.map { it.key }.distinct()
        val cleanName = name.trim().ifBlank { existing.name }.take(80)
        val cleanProfile = profileInfo.trim().take(300)
        val cleanRole = roleLabel.trim().ifBlank { existing.roleLabel }.take(60)

        try {
            adminRef.update(
                mapOf(
                    "name" to cleanName,
                    "profileInfo" to cleanProfile,
                    "roleLabel" to cleanRole,
                    "permissions" to permKeys,
                    "assignedByUid" to actorUid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            mirrorAdminToRtdb(targetUid, cleanName, existing.email, cleanRole, permKeys, existing.status, actorUid)
            logAuditAction(actorUid, "EDIT_ADMIN_PERMISSIONS", targetUid, "Updated $targetUid permissions: ${permKeys.joinToString()}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, adminRef.path)
            throw e
        }
    }

    /**
     * Main Owner ONLY: Blocks, unblocks, suspends, or activates an admin.
     * Automatically revokes all active sessions if blocked or suspended.
     */
    suspend fun setAdminAccessStatus(targetUid: String, newStatus: String): Result<Unit> = runCatching {
        val actorUid = requireUserId()
        require(isCurrentUserMainOwnerSync()) { "Only Main Owner can change admin status." }
        require(targetUid != actorUid && targetUid != MAIN_OWNER_UID) {
            "Main Owner cannot be blocked or suspended."
        }
        require(newStatus in listOf(AdminStatus.ACTIVE, AdminStatus.SUSPENDED, AdminStatus.BLOCKED))

        val adminRef = db.collection("admins").document(targetUid)
        val snap = adminRef.get().await()
        val existing = snap.toObject(AdminRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?: throw IllegalStateException("Admin record not found.")

        try {
            adminRef.update(
                mapOf(
                    "status" to newStatus,
                    "assignedByUid" to actorUid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            mirrorAdminToRtdb(targetUid, existing.name, existing.email, existing.roleLabel, existing.permissions, newStatus, actorUid)

            if (newStatus == AdminStatus.BLOCKED || newStatus == AdminStatus.SUSPENDED) {
                revokeAllAdminSessionsInternal(actorUid, targetUid, "Admin account $newStatus by Main Owner")
            }
            logAuditAction(actorUid, "ADMIN_STATUS_${newStatus.uppercase()}", targetUid, "Changed admin $targetUid status to $newStatus")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, adminRef.path)
            throw e
        }
    }

    suspend fun deleteAdmin(targetUid: String): Result<Unit> = runCatching {
        val actorUid = requireUserId()
        require(isCurrentUserMainOwnerSync()) { "Only Main Owner can delete admins." }
        require(targetUid != actorUid && targetUid != MAIN_OWNER_UID) {
            "Main Owner cannot be deleted."
        }

        val adminRef = db.collection("admins").document(targetUid)
        try {
            revokeAllAdminSessionsInternal(actorUid, targetUid, "Admin removed by Main Owner")
            adminRef.delete().await()
            runCatching { rtdb?.reference?.child("admins")?.child(targetUid)?.removeValue()?.await() }
            logAuditAction(actorUid, "DELETE_ADMIN", targetUid, "Deleted admin record $targetUid")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, adminRef.path)
            throw e
        }
    }

    /**
     * Allows an invited admin with verified email to accept their invitation and activate access
     * strictly with the exact permissions pre-assigned by the Main Owner.
     */
    suspend fun acceptAdminInvitation(): Result<Unit> = runCatching {
        val user = auth.currentUser ?: error("Not authenticated.")
        user.reload().await()
        require(user.isEmailVerified) { "Please verify your email address before activating admin access." }

        val adminRef = db.collection("admins").document(user.uid)
        val existingSnap = adminRef.get().await()
        if (existingSnap.exists()) {
            val rec = existingSnap.toObject(AdminRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: error("Invalid admin record.")
            require(rec.status in listOf(AdminStatus.INVITED, AdminStatus.PENDING)) {
                "Invitation cannot be accepted in status: ${rec.status}"
            }
            adminRef.update(
                mapOf(
                    "status" to AdminStatus.ACTIVE,
                    "invitationAccepted" to true,
                    "emailVerified" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            if (!rec.invitationId.isNullOrBlank()) {
                runCatching {
                    db.collection("adminInvitations").document(rec.invitationId).update(
                        mapOf(
                            "status" to "accepted",
                            "targetUid" to user.uid,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            return@runCatching
        }

        val email = user.email?.lowercase() ?: error("Account email missing.")
        val invites = db.collection("adminInvitations")
            .whereEqualTo("targetEmail", email)
            .whereEqualTo("status", "pending")
            .limit(1)
            .get()
            .await()
        val inviteDoc = invites.documents.firstOrNull()
            ?: error("No pending invitation found for $email.")
        inviteDoc.reference.update(
            mapOf(
                "status" to "accepted",
                "targetUid" to user.uid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    /**
     * Registers active admin/owner device session, logs login event, checks for unfamiliar device,
     * and generates security alert + Main Owner notification when a new device signs in.
     */
    suspend fun registerAdminSessionAndLogin(
        accessStatus: AdminAccessStatus,
        device: DeviceSnapshot
    ): Result<String> = runCatching {
        val user = auth.currentUser ?: error("Not authenticated")
        val uid = user.uid
        val email = user.email ?: ""
        val sessionId = "sess_${UUID.randomUUID().toString().replace("-", "").take(16)}"

        // Check prior login events for this UID to detect unfamiliar device
        val priorEvents = runCatching {
            db.collection("adminLoginHistory")
                .whereEqualTo("adminUid", uid)
                .limit(30)
                .get()
                .await()
                .toObjects(AdminLoginEvent::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }.getOrDefault(emptyList())

        val knownDeviceIds = priorEvents.filter { it.loginStatus == "success" }.map { it.deviceId }.toSet()
        val isUnfamiliar = knownDeviceIds.isNotEmpty() && !knownDeviceIds.contains(device.deviceId)

        val sessionPayload = mapOf(
            "adminUid" to uid,
            "adminEmail" to email,
            "sessionId" to sessionId,
            "deviceId" to device.deviceId,
            "deviceType" to device.deviceType,
            "deviceName" to device.deviceName,
            "ipAddress" to device.ipAddress,
            "networkType" to device.networkType,
            "active" to true,
            "revokedByOwner" to false,
            "isUnfamiliarDevice" to isUnfamiliar,
            "loginAt" to FieldValue.serverTimestamp(),
            "lastSeenAt" to FieldValue.serverTimestamp()
        )
        db.collection("adminSessions").document(sessionId).set(sessionPayload).await()
        mirrorRtdb("adminSessions/$uid/$sessionId", mapOf(
            "adminUid" to uid,
            "adminEmail" to email,
            "sessionId" to sessionId,
            "deviceId" to device.deviceId,
            "deviceType" to device.deviceType,
            "deviceName" to device.deviceName,
            "ipAddress" to device.ipAddress,
            "networkType" to device.networkType,
            "active" to true,
            "revokedByOwner" to false,
            "isUnfamiliarDevice" to isUnfamiliar,
            "loginAt" to ServerValue.TIMESTAMP
        ))

        val loginId = "login_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val loginStatus = if (!accessStatus.emailVerified && !accessStatus.isMainOwner) "unverified_email" else "success"
        val loginPayload = mapOf(
            "adminUid" to uid,
            "adminEmail" to email,
            "sessionId" to sessionId,
            "deviceId" to device.deviceId,
            "deviceType" to device.deviceType,
            "deviceName" to device.deviceName,
            "ipAddress" to device.ipAddress,
            "loginStatus" to loginStatus,
            "failureReason" to null,
            "isUnfamiliarDevice" to isUnfamiliar,
            "timestamp" to FieldValue.serverTimestamp()
        ).filterValues { it != null }.mapValues { it.value!! }
        db.collection("adminLoginHistory").document(loginId).set(loginPayload).await()
        mirrorRtdb("adminLoginHistory/$uid/$loginId", mapOf(
            "adminUid" to uid,
            "adminEmail" to email,
            "sessionId" to sessionId,
            "deviceId" to device.deviceId,
            "deviceType" to device.deviceType,
            "deviceName" to device.deviceName,
            "ipAddress" to device.ipAddress,
            "loginStatus" to loginStatus,
            "isUnfamiliarDevice" to isUnfamiliar,
            "timestamp" to ServerValue.TIMESTAMP
        ))

        logAdminActivity(
            sessionId = sessionId,
            device = device,
            pageOpened = "Session Start",
            actionUsed = "ADMIN_LOGIN",
            permissionUsed = if (accessStatus.isMainOwner) "MAIN_OWNER" else "ADMIN_SESSION",
            details = "Signed in from ${device.deviceType} (${device.deviceName}) via ${device.networkType}"
        )

        if (isUnfamiliar) {
            createSecurityAlertInternal(
                alertType = "unfamiliar_device",
                severity = "high",
                targetUid = uid,
                targetEmail = email,
                device = device,
                message = "Unfamiliar ${device.deviceType} (${device.deviceName}) logged in for ${email.ifBlank { uid }}."
            )
        }

        sessionId
    }

    /**
     * Real-time observer used by MainActivity to immediately sign out any admin whose session
     * was remotely revoked by the Main Owner or whose admin record was blocked/suspended.
     */
    fun observeActiveSessionValidity(
        sessionId: String,
        adminUid: String,
        isMainOwner: Boolean
    ): Flow<SessionValidity> = flow {
        val sessionFlow = db.collection("adminSessions").document(sessionId)
            .snapshots()
            .catch { error ->
                if (error is CancellationException) throw error
                Log.w(TAG, "Session validity stream issue", error)
            }

        if (isMainOwner) {
            emitAll(
                sessionFlow.combine(flow { emit(Unit) }) { snap, _ ->
                    val sess = snap.toObject(AdminSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    if (sess != null && (!sess.active || sess.revokedByOwner)) {
                        SessionValidity.Revoked("Your session was remotely terminated for security.")
                    } else {
                        SessionValidity.Valid
                    }
                }
            )
        } else {
            val adminFlow = db.collection("admins").document(adminUid)
                .snapshots()
                .catch { error ->
                    if (error is CancellationException) throw error
                    Log.w(TAG, "Admin record listener issue", error)
                }
            emitAll(
                combine(sessionFlow, adminFlow) { sessSnap, adminSnap ->
                    val sess = sessSnap.toObject(AdminSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    val adm = adminSnap.toObject(AdminRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    when {
                        sess != null && (sess.revokedByOwner || !sess.active) ->
                            SessionValidity.Revoked("Your admin session was remotely terminated by the Main Owner.")
                        adm != null && adm.status in listOf(AdminStatus.BLOCKED, AdminStatus.SUSPENDED) ->
                            SessionValidity.Revoked("Your admin access was ${adm.status} by the Main Owner.")
                        !adminSnap.exists() ->
                            SessionValidity.Revoked("Your admin access has been removed by the Main Owner.")
                        else -> SessionValidity.Valid
                    }
                }
            )
        }
    }

    suspend fun revokeAdminSession(targetUid: String, sessionId: String): Result<Unit> = runCatching {
        val actorUid = requireUserId()
        require(isCurrentUserMainOwnerSync()) { "Only Main Owner can revoke admin sessions." }
        val ref = db.collection("adminSessions").document(sessionId)
        ref.update(
            mapOf(
                "active" to false,
                "revokedByOwner" to true,
                "lastSeenAt" to FieldValue.serverTimestamp()
            )
        ).await()
        mirrorRtdb("adminSessions/$targetUid/$sessionId/active", false)
        mirrorRtdb("adminSessions/$targetUid/$sessionId/revokedByOwner", true)
        logAuditAction(actorUid, "REVOKE_SESSION", sessionId, "Remotely revoked session $sessionId for $targetUid")
    }

    suspend fun revokeAllAdminSessions(targetUid: String): Result<Int> = runCatching {
        val actorUid = requireUserId()
        require(isCurrentUserMainOwnerSync()) { "Only Main Owner can revoke admin sessions." }
        require(targetUid != actorUid) { "Cannot bulk revoke Main Owner sessions via admin revocation." }
        runCatching {
            callServerSecurityFunction(
                functionName = "revokeAllAdminSessions",
                data = JSONObject().put("targetUid", targetUid)
            )
        }
        revokeAllAdminSessionsInternal(actorUid, targetUid, "Forced remote logout by Main Owner")
    }

    private suspend fun revokeAllAdminSessionsInternal(actorUid: String, targetUid: String, reason: String): Int {
        val activeSessions = db.collection("adminSessions")
            .whereEqualTo("adminUid", targetUid)
            .whereEqualTo("active", true)
            .get()
            .await()

        var count = 0
        for (doc in activeSessions.documents) {
            doc.reference.update(
                mapOf(
                    "active" to false,
                    "revokedByOwner" to true,
                    "lastSeenAt" to FieldValue.serverTimestamp()
                )
            ).await()
            mirrorRtdb("adminSessions/$targetUid/${doc.id}/active", false)
            mirrorRtdb("adminSessions/$targetUid/${doc.id}/revokedByOwner", true)
            count++
        }
        logAuditAction(actorUid, "REVOKE_ALL_SESSIONS", targetUid, "$reason ($count active session(s) terminated)")
        return count
    }

    suspend fun endCurrentSessionCleanly(sessionId: String?) {
        val uid = auth.currentUser?.uid ?: return
        if (sessionId.isNullOrBlank()) return
        runCatching {
            db.collection("adminSessions").document(sessionId).update(
                mapOf(
                    "active" to false,
                    "lastSeenAt" to FieldValue.serverTimestamp()
                )
            ).await()
            mirrorRtdb("adminSessions/$uid/$sessionId/active", false)
        }
    }

    suspend fun logAdminActivity(
        sessionId: String,
        device: DeviceSnapshot,
        pageOpened: String,
        actionUsed: String,
        permissionUsed: String,
        details: String
    ) {
        val user = auth.currentUser ?: return
        val actId = "act_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val payload = mapOf(
            "adminUid" to user.uid,
            "adminEmail" to (user.email ?: ""),
            "sessionId" to sessionId.take(128),
            "deviceId" to device.deviceId.take(128),
            "deviceType" to device.deviceType,
            "deviceName" to device.deviceName.take(120),
            "pageOpened" to pageOpened.take(80),
            "actionUsed" to actionUsed.take(80),
            "permissionUsed" to permissionUsed.take(60),
            "details" to details.take(300),
            "timestamp" to FieldValue.serverTimestamp()
        )
        runCatching {
            db.collection("adminActivityLogs").document(actId).set(payload).await()
            mirrorRtdb("adminActivityLogs/$actId", payload + ("timestamp" to ServerValue.TIMESTAMP))
        }
    }

    suspend fun resolveSecurityAlert(alertId: String): Result<Unit> = runCatching {
        val actorUid = requireUserId()
        val ref = db.collection("securityAlerts").document(alertId)
        ref.update(
            mapOf(
                "resolved" to true,
                "resolvedByUid" to actorUid
            )
        ).await()
        mirrorRtdb("securityAlerts/$alertId/resolved", true)
        mirrorRtdb("securityAlerts/$alertId/resolvedByUid", actorUid)
        logAuditAction(actorUid, "RESOLVE_SECURITY_ALERT", alertId, "Marked security alert $alertId resolved")
    }

    suspend fun createSecurityAlert(
        alertType: String,
        severity: String,
        targetUid: String,
        targetEmail: String,
        device: DeviceSnapshot?,
        message: String
    ) {
        createSecurityAlertInternal(alertType, severity, targetUid, targetEmail, device, message)
    }

    private suspend fun createSecurityAlertInternal(
        alertType: String,
        severity: String,
        targetUid: String,
        targetEmail: String,
        device: DeviceSnapshot?,
        message: String
    ) {
        val alertId = "alert_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val payload = mapOf(
            "alertType" to alertType.take(60),
            "severity" to severity,
            "targetUid" to targetUid.take(128),
            "targetEmail" to targetEmail.take(160),
            "deviceId" to device?.deviceId?.take(128),
            "deviceType" to device?.deviceType,
            "deviceName" to device?.deviceName?.take(120),
            "message" to message.take(300),
            "resolved" to false,
            "resolvedByUid" to null,
            "createdAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }.mapValues { it.value!! }
        runCatching {
            db.collection("securityAlerts").document(alertId).set(payload).await()
            mirrorRtdb("securityAlerts/$alertId", payload + ("createdAt" to ServerValue.TIMESTAMP))
        }

        // Notify Main Owner (falls back to pinned MAIN_OWNER_UID when non-admin reads restricted ownerConfig)
        val ownerUid = runCatching {
            db.collection("ownerConfig").document("main").get().await().getString("ownerUid")
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: MAIN_OWNER_UID
        if (ownerUid.isNotBlank()) {
            val actorUid = auth.currentUser?.uid ?: targetUid
            val notifRef = db.collection("users").document(ownerUid).collection("notifications").document()
            runCatching {
                notifRef.set(
                    mapOf(
                        "actorUid" to actorUid,
                        "actorName" to "VIEW1ON Security",
                        "type" to "security",
                        "title" to "Security Alert: ${alertType.replace('_', ' ')}",
                        "body" to message.take(400),
                        "isRead" to false,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        }
    }

    suspend fun logAuditAction(actorUid: String, action: String, targetId: String, summary: String) {
        val logId = "aud_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val payload = mapOf(
            "actorUid" to actorUid,
            "action" to action.take(80),
            "targetId" to targetId.take(128),
            "summary" to summary.take(300),
            "createdAt" to FieldValue.serverTimestamp()
        )
        runCatching {
            db.collection("adminAuditLogs").document(logId).set(payload).await()
            mirrorRtdb("auditLogs/$logId", payload + ("createdAt" to ServerValue.TIMESTAMP))
        }
    }

    suspend fun fetchSecurityTelemetry(
        includeAllAdmins: Boolean
    ): SecurityTelemetrySnapshot {
        val admins = if (includeAllAdmins) {
            runCatching {
                db.collection("admins").limit(100).get().await()
                    .toObjects(AdminRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }.getOrDefault(emptyList())
        } else emptyList()

        val invitations = runCatching {
            db.collection("adminInvitations").limit(100).get().await()
                .toObjects(AdminInvitation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }.getOrDefault(emptyList())

        val sessions = runCatching {
            db.collection("adminSessions").limit(100).get().await()
                .toObjects(AdminSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.loginAt ?: Timestamp(0, 0) }
        }.getOrDefault(emptyList())

        val loginHistory = runCatching {
            db.collection("adminLoginHistory").limit(100).get().await()
                .toObjects(AdminLoginEvent::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.timestamp ?: Timestamp(0, 0) }
        }.getOrDefault(emptyList())

        val activityLogs = runCatching {
            db.collection("adminActivityLogs").limit(100).get().await()
                .toObjects(AdminActivityLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.timestamp ?: Timestamp(0, 0) }
        }.getOrDefault(emptyList())

        val alerts = runCatching {
            db.collection("securityAlerts").limit(100).get().await()
                .toObjects(SecurityAlert::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }.getOrDefault(emptyList())

        val auditLogs = runCatching {
            db.collection("adminAuditLogs").limit(100).get().await()
                .toObjects(AdminAuditLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }.getOrDefault(emptyList())

        val ownerConfig = runCatching {
            db.collection("ownerConfig").document("main").get().await()
                .toObject(OwnerConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }.getOrNull()

        val securityEvents = runCatching {
            db.collection("securityEvents").limit(100).get().await()
                .toObjects(SecurityEventRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }.getOrDefault(emptyList())

        val aiAuditLogs = runCatching {
            db.collection("aiAuditLogs").limit(100).get().await()
                .toObjects(AiAuditLogRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }.getOrDefault(emptyList())

        val securityBackups = if (isCurrentUserMainOwnerSync()) {
            runCatching {
                db.collection("securityBackups").limit(50).get().await()
                    .toObjects(SecurityBackupRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }.getOrDefault(emptyList())
        } else emptyList()

        return SecurityTelemetrySnapshot(
            ownerConfig = ownerConfig,
            admins = admins,
            invitations = invitations,
            sessions = sessions,
            loginHistory = loginHistory,
            activityLogs = activityLogs,
            securityAlerts = alerts,
            auditLogs = auditLogs,
            securityEvents = securityEvents,
            aiAuditLogs = aiAuditLogs,
            securityBackups = securityBackups
        )
    }

    private fun mirrorAdminToRtdb(
        uid: String,
        name: String,
        email: String,
        roleLabel: String,
        permissions: List<String>,
        status: String,
        assignedByUid: String
    ) {
        val permMap = permissions.associateWith { true }
        mirrorRtdb(
            "admins/$uid",
            mapOf(
                "userId" to uid,
                "name" to name,
                "email" to email,
                "roleLabel" to roleLabel,
                "permissions" to permMap,
                "status" to status,
                "assignedByUid" to assignedByUid,
                "updatedAt" to ServerValue.TIMESTAMP
            )
        )
    }

    private fun mirrorRtdb(path: String, value: Any) {
        runCatching {
            rtdb?.reference?.child(path)?.setValue(value)
        }
    }

    suspend fun revokeMyRefreshTokensOnServer(): Result<Unit> = runCatching {
        val uid = requireUserId()
        callServerSecurityFunction(
            functionName = "revokeAllUserSessions",
            data = JSONObject().put("targetUid", uid)
        )
        Unit
    }

    suspend fun createVerifiedServerBackup(): Result<String> = runCatching {
        val uid = requireUserId()
        require(isCurrentUserMainOwnerSync()) { "Only verified Main Owner can create server security backups." }
        val result = callServerSecurityFunction(
            functionName = "createVerifiedSecurityBackup",
            data = JSONObject().put("requestedByUid", uid)
        )
        val backupId = result.optString("backupId", "snapshot")
        val checksum = result.optString("sha256Checksum", "").take(12)
        if (checksum.isNotEmpty()) {
            "Verified backup $backupId created (sha256:$checksum...)."
        } else {
            "Verified server backup $backupId created."
        }
    }

    suspend fun triggerEmergencyLockdown(reason: String): Result<String> = runCatching {
        requireUserId()
        require(isCurrentUserMainOwnerSync()) { "Only verified Main Owner can trigger emergency platform lockdown." }
        val safeReason = SecuritySanitizer.sanitizePlainText(reason, 240)
            .ifBlank { "Emergency Main Owner security lockdown triggered from console." }
        val result = callServerSecurityFunction(
            functionName = "emergencySecurityLockdown",
            data = JSONObject().put("reason", safeReason)
        )
        val admins = result.optInt("revokedAdmins", 0)
        val sessions = result.optInt("revokedSessions", 0)
        "Emergency Lockdown Active: maintenance mode enabled, uploads paused, $admins admin(s) suspended, $sessions session(s) revoked."
    }

    suspend fun scanUploadedMediaOnServer(
        objectPath: String,
        expectedKind: String,
        declaredMime: String
    ): Result<Unit> = runCatching {
        requireUserId()
        val result = callServerSecurityFunction(
            functionName = "scanAndVerifyUploadedMedia",
            data = JSONObject()
                .put("objectPath", objectPath)
                .put("expectedKind", expectedKind)
                .put("declaredMime", declaredMime)
        )
        require(result.optBoolean("clean", false)) {
            "Server malware verification rejected uploaded media."
        }
        Unit
    }

    private suspend fun callServerSecurityFunction(
        functionName: String,
        data: JSONObject
    ): JSONObject = withContext(Dispatchers.IO) {
        val user = auth.currentUser ?: error("User authentication is required.")
        val idToken = user.getIdToken(false).await()?.token
            ?: error("Unable to obtain Firebase ID token.")
        val projectId = db.app.options.projectId?.takeIf { it.isNotBlank() } ?: "view1on"
        val appCheckToken = runCatching {
            Firebase.appCheck.getAppCheckToken(false).await().token
        }.getOrNull()

        val enrichedData = JSONObject(data.toString()).apply {
            if (!has("requestNonce")) put("requestNonce", SecuritySanitizer.generateReplayNonce())
            if (!has("requestTimestampMs")) put("requestTimestampMs", System.currentTimeMillis())
        }
        val payload = JSONObject().put("data", enrichedData).toString()
        val body = payload.toRequestBody("application/json; charset=utf-8".toMediaType())
        val reqBuilder = Request.Builder()
            .url("https://us-central1-$projectId.cloudfunctions.net/$functionName")
            .addHeader("Authorization", "Bearer $idToken")
            .addHeader("Content-Type", "application/json; charset=utf-8")
            .post(body)
        if (!appCheckToken.isNullOrBlank()) {
            reqBuilder.addHeader("X-Firebase-AppCheck", appCheckToken)
        }

        FUNCTION_HTTP_CLIENT.newCall(reqBuilder.build()).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            val json = runCatching { JSONObject(raw) }.getOrNull()
            if (!response.isSuccessful) {
                val errObj = json?.optJSONObject("error")
                val errMsg = errObj?.optString("message")?.takeIf { it.isNotBlank() }
                    ?: "Server security endpoint $functionName returned HTTP ${response.code}."
                error(SecuritySanitizer.redactSensitiveLogText(errMsg))
            }
            json?.optJSONObject("result") ?: json ?: JSONObject()
        }
    }

    companion object {
        const val MAIN_OWNER_UID = "uknUIE6M36UuHcqNyb0GCuAzurx1"
        const val MAIN_OWNER_EMAIL = "skbossvai281@gmail.com"
        private const val TAG = "AdminSecurityRepo"
        private val FUNCTION_HTTP_CLIENT: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
        }
    }
}

data class SecurityTelemetrySnapshot(
    val ownerConfig: OwnerConfig? = null,
    val admins: List<AdminRecord> = emptyList(),
    val invitations: List<AdminInvitation> = emptyList(),
    val sessions: List<AdminSession> = emptyList(),
    val loginHistory: List<AdminLoginEvent> = emptyList(),
    val activityLogs: List<AdminActivityLog> = emptyList(),
    val securityAlerts: List<SecurityAlert> = emptyList(),
    val auditLogs: List<AdminAuditLog> = emptyList(),
    val securityEvents: List<SecurityEventRecord> = emptyList(),
    val aiAuditLogs: List<AiAuditLogRecord> = emptyList(),
    val securityBackups: List<SecurityBackupRecord> = emptyList()
)
