package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.AdminAccessStatus
import com.example.data.model.AdminPermission
import com.example.data.model.MonetizationRecord
import com.example.data.model.PlatformSetting
import com.example.data.remote.unwrapFirestoreMessage
import com.example.data.repository.AdminDashboardSnapshot
import com.example.data.repository.ModerationMonetizationRepository
import com.example.data.security.DeviceSnapshot
import com.example.data.model.Report
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AdminMonetizationViewModel(
    private val repository: ModerationMonetizationRepository,
    private val currentUserId: String
) : ViewModel() {

    private val securityRepo = repository.securityRepository
    private val contentRepo = repository.contentRepository

    val myMonetization: StateFlow<MonetizationRecord?> = repository.observeMyMonetization()
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing monetization", error)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    private val _dashboard = MutableStateFlow<AdminDashboardSnapshot?>(null)
    val dashboard: StateFlow<AdminDashboardSnapshot?> = _dashboard.asStateFlow()

    private val _isLoadingAdmin = MutableStateFlow(false)
    val isLoadingAdmin: StateFlow<Boolean> = _isLoadingAdmin.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _adminSearchQuery = MutableStateFlow("")
    val adminSearchQuery: StateFlow<String> = _adminSearchQuery.asStateFlow()

    var currentSessionId: String = ""
    var currentDeviceSnapshot: DeviceSnapshot? = null

    fun clearMessage() {
        _message.value = null
    }

    fun updateAdminSearchQuery(query: String) {
        _adminSearchQuery.value = query
    }

    fun applyForMonetization(channelName: String, payoutMethod: String) {
        viewModelScope.launch {
            repository.applyForMonetization(channelName, payoutMethod)
                .onSuccess { _message.value = "Monetization application submitted for review." }
                .onFailure { e ->
                    _message.value = e.unwrapFirestoreMessage(
                        "Eligibility requirements not yet met (requires at least 1 subscriber and 5 total views)."
                    )
                }
        }
    }

    fun submitSupportTicket(
        userName: String,
        subject: String,
        messageText: String,
        ticketCategory: String = "support",
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repository.submitSupportTicket(userName, subject, messageText, ticketCategory)
                .onSuccess {
                    _message.value = "Support ticket submitted."
                    onSuccess()
                }
                .onFailure { e ->
                    _message.value = e.unwrapFirestoreMessage("Unable to submit support ticket.")
                }
        }
    }

    fun loadAdminDashboard(access: AdminAccessStatus) {
        viewModelScope.launch {
            _isLoadingAdmin.value = true
            repository.fetchAdminDashboardData(access)
                .onSuccess { _dashboard.value = it }
                .onFailure { e ->
                    _message.value = e.unwrapFirestoreMessage("Unable to load admin console.")
                }
            _isLoadingAdmin.value = false
        }
    }

    internal fun seedDashboardForTest(snapshot: AdminDashboardSnapshot) {
        _dashboard.value = snapshot
        _isLoadingAdmin.value = false
    }

    fun logPageNavigation(pageTitle: String, permissionKey: String) {
        val device = currentDeviceSnapshot ?: return
        if (currentSessionId.isBlank()) return
        viewModelScope.launch {
            securityRepo.logAdminActivity(
                sessionId = currentSessionId,
                device = device,
                pageOpened = pageTitle,
                actionUsed = "OPEN_PAGE",
                permissionUsed = permissionKey,
                details = "Opened $pageTitle management view"
            )
        }
    }

    // --- MAIN OWNER ADMIN MANAGEMENT ---

    fun addOrInviteAdmin(
        access: AdminAccessStatus,
        targetUid: String?,
        name: String,
        email: String,
        profileInfo: String,
        roleLabel: String,
        permissions: List<AdminPermission>,
        initialStatus: String,
        onComplete: () -> Unit = {}
    ) {
        viewModelScope.launch {
            securityRepo.addOrInviteAdmin(targetUid, name, email, profileInfo, roleLabel, permissions, initialStatus)
                .onSuccess {
                    _message.value = "Admin assignment saved cleanly."
                    loadAdminDashboard(access)
                    onComplete()
                }
                .onFailure { e ->
                    _message.value = e.unwrapFirestoreMessage(e.message ?: "Main Owner authorization required.")
                }
        }
    }

    fun editAdminDetailsAndPermissions(
        access: AdminAccessStatus,
        targetUid: String,
        name: String,
        profileInfo: String,
        roleLabel: String,
        permissions: List<AdminPermission>,
        onComplete: () -> Unit = {}
    ) {
        viewModelScope.launch {
            securityRepo.updateAdminDetailsAndPermissions(targetUid, name, profileInfo, roleLabel, permissions)
                .onSuccess {
                    _message.value = "Admin details & permissions updated."
                    loadAdminDashboard(access)
                    onComplete()
                }
                .onFailure { e ->
                    _message.value = e.unwrapFirestoreMessage(e.message ?: "Main Owner authorization required.")
                }
        }
    }

    fun setAdminAccessStatus(access: AdminAccessStatus, targetUid: String, newStatus: String) {
        viewModelScope.launch {
            securityRepo.setAdminAccessStatus(targetUid, newStatus)
                .onSuccess {
                    _message.value = "Admin status updated to $newStatus."
                    loadAdminDashboard(access)
                }
                .onFailure { e ->
                    _message.value = e.unwrapFirestoreMessage(e.message ?: "Failed to update admin status.")
                }
        }
    }

    fun deleteAdmin(access: AdminAccessStatus, targetUid: String) {
        viewModelScope.launch {
            securityRepo.deleteAdmin(targetUid)
                .onSuccess {
                    _message.value = "Admin removed and active sessions terminated."
                    loadAdminDashboard(access)
                }
                .onFailure { e ->
                    _message.value = e.unwrapFirestoreMessage(e.message ?: "Failed to delete admin.")
                }
        }
    }

    fun revokeSingleSession(access: AdminAccessStatus, targetUid: String, sessionId: String) {
        viewModelScope.launch {
            securityRepo.revokeAdminSession(targetUid, sessionId)
                .onSuccess {
                    _message.value = "Session $sessionId remotely terminated."
                    loadAdminDashboard(access)
                }
                .onFailure { e ->
                    _message.value = e.unwrapFirestoreMessage(e.message ?: "Failed to revoke session.")
                }
        }
    }

    fun revokeAllAdminSessions(access: AdminAccessStatus, targetUid: String) {
        viewModelScope.launch {
            securityRepo.revokeAllAdminSessions(targetUid)
                .onSuccess { count ->
                    _message.value = "Forced remote logout complete ($count session(s) revoked)."
                    loadAdminDashboard(access)
                }
                .onFailure { e ->
                    _message.value = e.unwrapFirestoreMessage(e.message ?: "Failed to force remote logout.")
                }
        }
    }

    fun acceptInvitation(onAccessChanged: () -> Unit) {
        viewModelScope.launch {
            securityRepo.acceptAdminInvitation()
                .onSuccess {
                    _message.value = "Invitation accepted and admin access activated."
                    onAccessChanged()
                }
                .onFailure { e ->
                    _message.value = e.unwrapFirestoreMessage(e.message ?: "Unable to accept invitation.")
                }
        }
    }

    fun sendVerificationEmail() {
        viewModelScope.launch {
            securityRepo.sendEmailVerification()
                .onSuccess { _message.value = "Verification email sent. Check your inbox." }
                .onFailure { e -> _message.value = e.message ?: "Unable to send verification email." }
        }
    }

    fun refreshEmailVerification(onAccessChanged: () -> Unit) {
        viewModelScope.launch {
            securityRepo.reloadEmailVerificationStatus()
                .onSuccess { verified ->
                    _message.value = if (verified) "Email verified!" else "Email still unverified."
                    onAccessChanged()
                }
                .onFailure { e -> _message.value = e.message ?: "Unable to refresh verification." }
        }
    }

    fun resolveSecurityAlert(access: AdminAccessStatus, alertId: String) {
        viewModelScope.launch {
            securityRepo.resolveSecurityAlert(alertId)
                .onSuccess {
                    _message.value = "Security alert marked resolved."
                    loadAdminDashboard(access)
                }
                .onFailure { e -> _message.value = e.unwrapFirestoreMessage("Unable to resolve alert.") }
        }
    }

    // --- PERMISSION-GATED OPERATIONS ---

    fun setUserAccountStatus(access: AdminAccessStatus, targetUid: String, status: String) {
        viewModelScope.launch {
            repository.setUserAccountStatus(targetUid, status, currentSessionId, currentDeviceSnapshot)
                .onSuccess {
                    _message.value = "User status updated to $status."
                    loadAdminDashboard(access)
                }
                .onFailure { e -> _message.value = e.unwrapFirestoreMessage("Permission denied or action failed.") }
        }
    }

    fun setVideoStatus(access: AdminAccessStatus, videoId: String, status: String) {
        viewModelScope.launch {
            repository.setVideoStatusAsAdmin(videoId, status, currentSessionId, currentDeviceSnapshot)
                .onSuccess {
                    _message.value = "Video marked $status."
                    loadAdminDashboard(access)
                }
                .onFailure { e -> _message.value = e.unwrapFirestoreMessage("Failed to update video.") }
        }
    }

    fun setCommentStatus(access: AdminAccessStatus, videoId: String, commentId: String, status: String) {
        viewModelScope.launch {
            repository.setCommentStatusAsAdmin(videoId, commentId, status, currentSessionId, currentDeviceSnapshot)
                .onSuccess {
                    _message.value = "Comment updated to $status."
                    loadAdminDashboard(access)
                }
                .onFailure { e -> _message.value = e.unwrapFirestoreMessage("Failed to update comment.") }
        }
    }

    fun updateChannelModeration(access: AdminAccessStatus, channelUid: String, verified: Boolean, status: String) {
        viewModelScope.launch {
            repository.updateChannelAsAdmin(channelUid, verified, status, currentSessionId, currentDeviceSnapshot)
                .onSuccess {
                    _message.value = "Channel moderation updated."
                    loadAdminDashboard(access)
                }
                .onFailure { e -> _message.value = e.unwrapFirestoreMessage("Failed to update channel.") }
        }
    }

    fun resolveReport(access: AdminAccessStatus, reportId: String, status: String) {
        viewModelScope.launch {
            repository.updateReportStatus(reportId, status, currentSessionId, currentDeviceSnapshot)
                .onSuccess {
                    _message.value = "Report marked $status."
                    loadAdminDashboard(access)
                }
                .onFailure { e -> _message.value = e.unwrapFirestoreMessage("Failed to update report.") }
        }
    }

    fun reviewMonetization(access: AdminAccessStatus, userId: String, status: String, note: String) {
        viewModelScope.launch {
            repository.reviewMonetization(userId, status, note, currentSessionId, currentDeviceSnapshot)
                .onSuccess {
                    _message.value = "Monetization updated to $status."
                    loadAdminDashboard(access)
                }
                .onFailure { e -> _message.value = e.unwrapFirestoreMessage("Monetization review failed.") }
        }
    }

    fun createPayment(
        access: AdminAccessStatus,
        targetUid: String,
        channelName: String,
        amountCents: Long,
        payoutMethod: String,
        status: String,
        note: String
    ) {
        viewModelScope.launch {
            repository.createPaymentRecord(
                targetUid, channelName, amountCents, payoutMethod, status, note, currentSessionId, currentDeviceSnapshot
            ).onSuccess {
                _message.value = "Payout record created."
                loadAdminDashboard(access)
            }.onFailure { e -> _message.value = e.unwrapFirestoreMessage("Payment creation failed.") }
        }
    }

    fun updatePaymentStatus(access: AdminAccessStatus, paymentId: String, status: String, note: String) {
        viewModelScope.launch {
            repository.updatePaymentStatus(paymentId, status, note, currentSessionId, currentDeviceSnapshot)
                .onSuccess {
                    _message.value = "Payout status updated to $status."
                    loadAdminDashboard(access)
                }
                .onFailure { e -> _message.value = e.unwrapFirestoreMessage("Failed to update payout.") }
        }
    }

    fun replySupportTicket(access: AdminAccessStatus, ticketId: String, status: String, reply: String) {
        viewModelScope.launch {
            repository.replyToSupportTicket(ticketId, status, reply, currentSessionId, currentDeviceSnapshot)
                .onSuccess {
                    _message.value = "Support ticket updated ($status)."
                    loadAdminDashboard(access)
                }
                .onFailure { e -> _message.value = e.unwrapFirestoreMessage("Failed to update support ticket.") }
        }
    }

    fun sendNotificationBroadcast(
        recipientUids: List<String>,
        title: String,
        body: String,
        actorName: String,
        type: String = "announcement",
        targetScope: String = "all",
        targetUid: String? = null,
        access: AdminAccessStatus? = null
    ) {
        viewModelScope.launch {
            repository.broadcastNotification(
                recipientUids = recipientUids,
                title = title,
                body = body,
                actorName = actorName,
                type = type,
                targetScope = targetScope,
                targetUid = targetUid,
                sessionId = currentSessionId,
                device = currentDeviceSnapshot
            )
                .onSuccess { count ->
                    _message.value = "Sent notification to $count user(s)."
                    access?.let { loadAdminDashboard(it) }
                }
                .onFailure { e -> _message.value = e.unwrapFirestoreMessage("Failed to send notification.") }
        }
    }

    fun saveSettings(setting: PlatformSetting, access: AdminAccessStatus? = null) {
        viewModelScope.launch {
            repository.savePlatformSettings(setting, currentSessionId, currentDeviceSnapshot)
                .onSuccess {
                    _message.value = "Platform settings saved."
                    access?.let { loadAdminDashboard(it) }
                }
                .onFailure { e -> _message.value = e.unwrapFirestoreMessage("Main Owner authorization required.") }
        }
    }

    fun saveOwnerSecuritySettings(
        access: AdminAccessStatus,
        requireEmailVerification: Boolean,
        alertUnfamiliar: Boolean,
        maxFailedAttempts: Long
    ) {
        viewModelScope.launch {
            securityRepo.updateOwnerSecuritySettings(requireEmailVerification, alertUnfamiliar, maxFailedAttempts)
                .onSuccess {
                    _message.value = "Owner security policies saved."
                    loadAdminDashboard(access)
                }
                .onFailure { e -> _message.value = e.unwrapFirestoreMessage("Main Owner authorization required.") }
        }
    }

    // --- EXPANDED 16-SECTION ADMIN CONTROLS ---

    fun updateUserAsAdmin(
        access: AdminAccessStatus,
        targetUid: String,
        displayName: String,
        username: String,
        phone: String?,
        bio: String?,
        accountStatus: String
    ) {
        viewModelScope.launch {
            contentRepo.updateUserAsAdmin(targetUid, displayName, username, phone, bio, accountStatus, currentSessionId, currentDeviceSnapshot)
                .onSuccess {
                    _message.value = "User profile updated."
                    loadAdminDashboard(access)
                }
                .onFailure { e -> _message.value = e.unwrapFirestoreMessage("Failed to update user.") }
        }
    }

    fun deleteUserAsAdmin(access: AdminAccessStatus, targetUid: String) {
        viewModelScope.launch {
            contentRepo.deleteUserProfileAsAdmin(targetUid, currentSessionId, currentDeviceSnapshot)
                .onSuccess {
                    _message.value = "User profile deleted from Firestore."
                    loadAdminDashboard(access)
                }
                .onFailure { e -> _message.value = e.unwrapFirestoreMessage(e.message ?: "Failed to delete user.") }
        }
    }

    fun sendPasswordReset(email: String) {
        viewModelScope.launch {
            contentRepo.sendPasswordResetEmail(email)
                .onSuccess { _message.value = "Password reset email sent to $email." }
                .onFailure { e -> _message.value = e.message ?: "Failed to send password reset email." }
        }
    }

    fun createVideoAsAdmin(
        access: AdminAccessStatus,
        title: String,
        description: String?,
        videoUrl: String,
        thumbnailUrl: String?,
        category: String,
        visibility: String,
        isShort: Boolean,
        featured: Boolean,
        creatorName: String
    ) {
        viewModelScope.launch {
            contentRepo.createVideoAsAdmin(title, description, videoUrl, thumbnailUrl, category, visibility, isShort, featured, creatorName, currentSessionId, currentDeviceSnapshot)
                .onSuccess {
                    _message.value = "Video added to VIEW1ON."
                    loadAdminDashboard(access)
                }
                .onFailure { e -> _message.value = e.unwrapFirestoreMessage(e.message ?: "Failed to create video.") }
        }
    }

    fun updateVideoAsAdmin(
        access: AdminAccessStatus,
        videoId: String,
        title: String,
        description: String?,
        category: String,
        thumbnailUrl: String?,
        videoUrl: String,
        visibility: String,
        featured: Boolean,
        moderationStatus: String,
        status: String
    ) {
        viewModelScope.launch {
            contentRepo.updateVideoAsAdmin(videoId, title, description, category, thumbnailUrl, videoUrl, visibility, featured, moderationStatus, status, currentSessionId, currentDeviceSnapshot)
                .onSuccess {
                    _message.value = "Video updated ($moderationStatus / $status)."
                    loadAdminDashboard(access)
                }
                .onFailure { e -> _message.value = e.unwrapFirestoreMessage("Failed to update video.") }
        }
    }

    fun deleteVideoAsAdmin(access: AdminAccessStatus, videoId: String) {
        viewModelScope.launch {
            contentRepo.deleteVideoAsAdmin(videoId, currentSessionId, currentDeviceSnapshot)
                .onSuccess {
                    _message.value = "Video deleted."
                    loadAdminDashboard(access)
                }
                .onFailure { e -> _message.value = e.unwrapFirestoreMessage("Failed to delete video.") }
        }
    }

    fun createPost(
        access: AdminAccessStatus,
        caption: String,
        imageUrl: String?,
        category: String,
        featured: Boolean,
        authorName: String
    ) {
        viewModelScope.launch {
            contentRepo.createPost(caption, imageUrl, category, featured, authorName, null, "active", currentSessionId, currentDeviceSnapshot)
                .onSuccess {
                    _message.value = "Post published."
                    loadAdminDashboard(access)
                }
                .onFailure { e -> _message.value = e.unwrapFirestoreMessage(e.message ?: "Failed to create post.") }
        }
    }

    fun updatePost(
        access: AdminAccessStatus,
        postId: String,
        caption: String,
        imageUrl: String?,
        category: String,
        featured: Boolean,
        status: String
    ) {
        viewModelScope.launch {
            contentRepo.updatePostAsAdmin(postId, caption, imageUrl, category, featured, status, currentSessionId, currentDeviceSnapshot)
                .onSuccess {
                    _message.value = "Post updated ($status)."
                    loadAdminDashboard(access)
                }
                .onFailure { e -> _message.value = e.unwrapFirestoreMessage("Failed to update post.") }
        }
    }

    fun deletePost(access: AdminAccessStatus, postId: String) {
        viewModelScope.launch {
            contentRepo.deletePostAsAdmin(postId, currentSessionId, currentDeviceSnapshot)
                .onSuccess {
                    _message.value = "Post deleted."
                    loadAdminDashboard(access)
                }
                .onFailure { e -> _message.value = e.unwrapFirestoreMessage("Failed to delete post.") }
        }
    }

    fun saveCategory(
        access: AdminAccessStatus,
        categoryId: String?,
        name: String,
        description: String?,
        imageUrl: String?,
        status: String = "active"
    ) {
        viewModelScope.launch {
            contentRepo.upsertCategory(categoryId, name, description, imageUrl, status, currentSessionId, currentDeviceSnapshot)
                .onSuccess {
                    _message.value = "Category '$name' saved."
                    loadAdminDashboard(access)
                }
                .onFailure { e -> _message.value = e.unwrapFirestoreMessage(e.message ?: "Failed to save category.") }
        }
    }

    fun deleteCategory(access: AdminAccessStatus, categoryId: String) {
        viewModelScope.launch {
            contentRepo.deleteCategory(categoryId, currentSessionId, currentDeviceSnapshot)
                .onSuccess {
                    _message.value = "Category deleted."
                    loadAdminDashboard(access)
                }
                .onFailure { e -> _message.value = e.unwrapFirestoreMessage("Failed to delete category.") }
        }
    }

    fun saveFaq(
        access: AdminAccessStatus,
        faqId: String?,
        question: String,
        answer: String,
        category: String,
        status: String = "active"
    ) {
        viewModelScope.launch {
            contentRepo.upsertFaq(faqId, question, answer, category, status, currentSessionId, currentDeviceSnapshot)
                .onSuccess {
                    _message.value = "FAQ item saved."
                    loadAdminDashboard(access)
                }
                .onFailure { e -> _message.value = e.unwrapFirestoreMessage(e.message ?: "Failed to save FAQ.") }
        }
    }

    fun deleteFaq(access: AdminAccessStatus, faqId: String) {
        viewModelScope.launch {
            contentRepo.deleteFaq(faqId, currentSessionId, currentDeviceSnapshot)
                .onSuccess {
                    _message.value = "FAQ deleted."
                    loadAdminDashboard(access)
                }
                .onFailure { e -> _message.value = e.unwrapFirestoreMessage("Failed to delete FAQ.") }
        }
    }

    fun removeSuspiciousLike(access: AdminAccessStatus, targetType: String, targetId: String, likeUserId: String) {
        viewModelScope.launch {
            contentRepo.removeSuspiciousLike(targetType, targetId, likeUserId, currentSessionId, currentDeviceSnapshot)
                .onSuccess {
                    _message.value = "Removed suspicious like and adjusted counter."
                    loadAdminDashboard(access)
                }
                .onFailure { e -> _message.value = e.unwrapFirestoreMessage("Failed to remove like.") }
        }
    }

    fun executeReportEnforcement(access: AdminAccessStatus, report: Report, action: String) {
        viewModelScope.launch {
            contentRepo.executeReportEnforcement(report, action, currentSessionId, currentDeviceSnapshot)
                .onSuccess {
                    _message.value = "Enforcement ($action) executed cleanly."
                    loadAdminDashboard(access)
                }
                .onFailure { e -> _message.value = e.unwrapFirestoreMessage("Report enforcement failed.") }
        }
    }

    fun buildBackupJson(setting: PlatformSetting): String {
        val snap = _dashboard.value ?: AdminDashboardSnapshot()
        return contentRepo.buildJsonBackup(snap, setting)
    }

    fun restoreFromBackupJson(access: AdminAccessStatus, rawJson: String) {
        viewModelScope.launch {
            contentRepo.restoreFromBackupJson(rawJson, access, currentSessionId, currentDeviceSnapshot)
                .onSuccess { summary ->
                    _message.value = summary
                    loadAdminDashboard(access)
                }
                .onFailure { e -> _message.value = "Restore failed: ${e.message}" }
        }
    }

    fun createVerifiedServerBackup(access: AdminAccessStatus) {
        viewModelScope.launch {
            if (!access.isMainOwner) {
                _message.value = "Only verified Main Owner can run server backups."
                return@launch
            }
            securityRepo.createVerifiedServerBackup()
                .onSuccess { msg ->
                    _message.value = msg
                    loadAdminDashboard(access)
                }
                .onFailure { e ->
                    _message.value = e.message ?: "Server backup requires a fresh step-up sign-in (last 5 min)."
                }
        }
    }

    fun triggerEmergencyLockdown(access: AdminAccessStatus, reason: String) {
        viewModelScope.launch {
            if (!access.isMainOwner) {
                _message.value = "Only verified Main Owner can activate Emergency Platform Lockdown."
                return@launch
            }
            securityRepo.triggerEmergencyLockdown(reason)
                .onSuccess { msg ->
                    _message.value = msg
                    loadAdminDashboard(access)
                }
                .onFailure { e ->
                    _message.value = e.message ?: "Emergency lockdown requires fresh step-up authentication (last 5 min)."
                }
        }
    }

    private companion object {
        const val TAG = "AdminMonetizationVM"
    }
}
