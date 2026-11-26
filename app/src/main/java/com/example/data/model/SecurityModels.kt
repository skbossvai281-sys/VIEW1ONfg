package com.example.data.model

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class AdminPermission(
    val key: String,
    val title: String,
    val shortTabLabel: String,
    val description: String
) {
    MONETIZATION(
        key = "MONETIZATION",
        title = "Monetization Admin",
        shortTabLabel = "Monetization",
        description = "Review monetization applications, approvals, rejections, and suspensions."
    ),
    VIDEO(
        key = "VIDEO",
        title = "Video Admin",
        shortTabLabel = "Videos",
        description = "Inspect, moderate, restore, or remove uploaded videos and Shorts."
    ),
    USER(
        key = "USER",
        title = "User Admin",
        shortTabLabel = "Users",
        description = "Search user accounts and suspend or reactivate non-owner accounts."
    ),
    COMMENT(
        key = "COMMENT",
        title = "Comment Admin",
        shortTabLabel = "Comments",
        description = "Review video comments and remove policy-violating comments."
    ),
    REPORT(
        key = "REPORT",
        title = "Report Admin",
        shortTabLabel = "Reports",
        description = "Triage, resolve, or dismiss user-submitted reports."
    ),
    PAYMENT(
        key = "PAYMENT",
        title = "Payment Admin",
        shortTabLabel = "Payments",
        description = "Manage creator payout records, payment statuses, and payout holds."
    ),
    CHANNEL(
        key = "CHANNEL",
        title = "Channel Admin",
        shortTabLabel = "Channels",
        description = "Verify, suspend, or restore Creator Channels."
    ),
    SUPPORT(
        key = "SUPPORT",
        title = "Support Admin",
        shortTabLabel = "Support",
        description = "Respond to creator/user support tickets and update ticket resolution."
    ),
    CONTENT_MODERATION(
        key = "CONTENT_MODERATION",
        title = "Content Moderation Admin",
        shortTabLabel = "Moderation",
        description = "Moderate flagged videos, comments, channels, and urgent reports."
    ),
    NOTIFICATION(
        key = "NOTIFICATION",
        title = "Notification Admin",
        shortTabLabel = "Notify",
        description = "Send official platform announcements and notifications to users."
    ),
    ANALYTICS(
        key = "ANALYTICS",
        title = "Analytics Admin",
        shortTabLabel = "Analytics",
        description = "View aggregated VIEW1ON creator, video, monetization, and payout metrics."
    ),
    SECURITY_MONITORING(
        key = "SECURITY_MONITORING",
        title = "Security Monitoring Admin",
        shortTabLabel = "Security",
        description = "Inspect security alerts, unfamiliar devices, login history, and activity logs."
    );

    companion object {
        fun fromKey(key: String?): AdminPermission? =
            entries.firstOrNull { it.key.equals(key?.trim(), ignoreCase = true) }

        val ALL_KEYS: List<String> = entries.map { it.key }
    }
}

object AdminStatus {
    const val INVITED = "invited"
    const val PENDING = "pending"
    const val ACTIVE = "active"
    const val SUSPENDED = "suspended"
    const val BLOCKED = "blocked"
}

data class AdminAccessStatus(
    val isMainOwner: Boolean = false,
    val isActiveAdmin: Boolean = false,
    val hasPendingInvitation: Boolean = false,
    val adminStatus: String = "none",
    val emailVerified: Boolean = false,
    val permissions: Set<AdminPermission> = emptySet(),
    val activeSessionId: String? = null,
    val roleLabel: String = ""
) {
    val isAdmin: Boolean
        get() = isMainOwner || isActiveAdmin

    val hasAnyPanelAccess: Boolean
        get() = isMainOwner || isActiveAdmin || hasPendingInvitation

    fun hasPermission(permission: AdminPermission): Boolean {
        return isMainOwner || (isActiveAdmin && permissions.contains(permission))
    }

    fun hasAnyPermission(vararg perms: AdminPermission): Boolean {
        return isMainOwner || (isActiveAdmin && perms.any { permissions.contains(it) })
    }
}

@IgnoreExtraProperties
data class OwnerConfig(
    @DocumentId val id: String = "main",
    val ownerUid: String = "",
    val ownerEmail: String = "",
    val locked: Boolean = true,
    val requireEmailVerificationForAdmins: Boolean = true,
    val alertOnUnfamiliarDevice: Boolean = true,
    val maxFailedLoginAttempts: Long = 5L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class AdminRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val email: String = "",
    val profileInfo: String = "",
    val roleLabel: String = "Assigned Admin",
    val permissions: List<String> = emptyList(),
    val status: String = AdminStatus.ACTIVE,
    val assignedByUid: String = "",
    val invitationId: String? = null,
    val invitationAccepted: Boolean = false,
    val emailVerified: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun permissionEnums(): Set<AdminPermission> =
        permissions.mapNotNull { AdminPermission.fromKey(it) }.toSet()
}

@IgnoreExtraProperties
data class AdminInvitation(
    @DocumentId val id: String = "",
    val targetEmail: String = "",
    val targetUid: String? = null,
    val adminName: String = "",
    val profileInfo: String = "",
    val roleLabel: String = "",
    val permissions: List<String> = emptyList(),
    val status: String = "pending",
    val invitedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class AdminSession(
    @DocumentId val id: String = "",
    val adminUid: String = "",
    val adminEmail: String = "",
    val sessionId: String = "",
    val deviceId: String = "",
    val deviceType: String = "Android Device",
    val deviceName: String = "",
    val ipAddress: String = "Protected Network",
    val networkType: String = "Unknown",
    val active: Boolean = true,
    val revokedByOwner: Boolean = false,
    val isUnfamiliarDevice: Boolean = false,
    @ServerTimestamp val loginAt: Timestamp? = null,
    @ServerTimestamp val lastSeenAt: Timestamp? = null
)

@IgnoreExtraProperties
data class AdminLoginEvent(
    @DocumentId val id: String = "",
    val adminUid: String = "",
    val adminEmail: String = "",
    val sessionId: String = "",
    val deviceId: String = "",
    val deviceType: String = "Android Device",
    val deviceName: String = "",
    val ipAddress: String = "Protected Network",
    val loginStatus: String = "success",
    val failureReason: String? = null,
    val isUnfamiliarDevice: Boolean = false,
    @ServerTimestamp val timestamp: Timestamp? = null
)

@IgnoreExtraProperties
data class AdminActivityLog(
    @DocumentId val id: String = "",
    val adminUid: String = "",
    val adminEmail: String = "",
    val sessionId: String = "",
    val deviceId: String = "",
    val deviceType: String = "Android Device",
    val deviceName: String = "",
    val pageOpened: String = "",
    val actionUsed: String = "",
    val permissionUsed: String = "",
    val details: String = "",
    @ServerTimestamp val timestamp: Timestamp? = null
)

@IgnoreExtraProperties
data class SecurityAlert(
    @DocumentId val id: String = "",
    val alertType: String = "",
    val severity: String = "high",
    val targetUid: String = "",
    val targetEmail: String = "",
    val deviceId: String? = null,
    val deviceType: String? = null,
    val deviceName: String? = null,
    val message: String = "",
    val resolved: Boolean = false,
    val resolvedByUid: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@IgnoreExtraProperties
data class SecurityEventRecord(
    @DocumentId val id: String = "",
    val eventType: String = "",
    val severity: String = "medium",
    val actorUid: String = "",
    val targetUid: String = "",
    val details: Map<String, Any?> = emptyMap(),
    @ServerTimestamp val createdAt: Timestamp? = null
)

@IgnoreExtraProperties
data class AiAuditLogRecord(
    @DocumentId val id: String = "",
    val actorUid: String = "",
    val executionMode: String = "deterministic_guard",
    val injectionDetected: Boolean = false,
    val matchedRules: List<String> = emptyList(),
    val envelopeNoncePrefix: String = "",
    val decision: String = "allow",
    val categories: List<String> = emptyList(),
    val confidence: Double = 0.0,
    val maskedActorEmail: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@IgnoreExtraProperties
data class SecurityBackupRecord(
    @DocumentId val id: String = "",
    val backupId: String = "",
    val createdByUid: String = "",
    val ownerLocked: Boolean = false,
    val counts: Map<String, Long> = emptyMap(),
    val sha256Checksum: String = "",
    val createdAtIso: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@IgnoreExtraProperties
data class SupportTicket(
    @DocumentId val id: String = "",
    val userId: String = "",
    val userName: String = "",
    val ticketCategory: String = "support",
    val subject: String = "",
    val message: String = "",
    val status: String = "open",
    val adminReply: String? = null,
    val handledByUid: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class PaymentRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val channelName: String = "",
    val amountCents: Long = 0L,
    val payoutMethod: String = "",
    val status: String = "pending",
    val processedByUid: String? = null,
    val referenceNote: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class AdminCommentEntry(
    val videoId: String,
    val videoTitle: String,
    val comment: Comment
)

data class AdminLikeEntry(
    val targetType: String, // "video" or "post"
    val targetId: String,
    val targetTitle: String,
    val like: VideoLike
)

data class AnalyticsSummary(
    val totalUsers: Int = 0,
    val activeUsers: Int = 0,
    val suspendedUsers: Int = 0,
    val blockedUsers: Int = 0,
    val newUsersToday: Int = 0,
    val totalAdmins: Int = 0,
    val totalChannels: Int = 0,
    val verifiedChannels: Int = 0,
    val totalVideos: Int = 0,
    val activeVideos: Int = 0,
    val removedVideos: Int = 0,
    val totalPosts: Int = 0,
    val totalViews: Long = 0L,
    val totalLikes: Long = 0L,
    val totalComments: Long = 0L,
    val totalShares: Long = 0L,
    val totalFollowers: Long = 0L,
    val pendingMonetizations: Int = 0,
    val approvedMonetizations: Int = 0,
    val rejectedMonetizations: Int = 0,
    val totalPayoutCents: Long = 0L,
    val pendingPaymentCents: Long = 0L,
    val adRevenueCents: Long = 0L,
    val openReports: Int = 0,
    val openSupportTickets: Int = 0,
    val unresolvedSecurityAlerts: Int = 0,
    val dailyActiveUsers: Int = 0,
    val weeklyActiveUsers: Int = 0,
    val monthlyActiveUsers: Int = 0,
    val dailyVideoUploads: Int = 0,
    val monthlyVideoUploads: Int = 0,
    val dailyViewsEstimate: Long = 0L,
    val monthlyViewsEstimate: Long = 0L
)
