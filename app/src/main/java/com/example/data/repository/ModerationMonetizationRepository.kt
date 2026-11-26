package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.AdminAccessStatus
import com.example.data.model.AdminActivityLog
import com.example.data.model.AdminAuditLog
import com.example.data.model.AdminCommentEntry
import com.example.data.model.AdminInvitation
import com.example.data.model.AdminLikeEntry
import com.example.data.model.AdminLoginEvent
import com.example.data.model.AdminPermission
import com.example.data.model.AdminRecord
import com.example.data.model.AdminSession
import com.example.data.model.AnalyticsSummary
import com.example.data.model.CategoryItem
import com.example.data.model.Comment
import com.example.data.model.CreatorChannel
import com.example.data.model.FaqItem
import com.example.data.model.MonetizationRecord
import com.example.data.model.NotificationCampaign
import com.example.data.model.OwnerConfig
import com.example.data.model.AiAuditLogRecord
import com.example.data.model.PaymentRecord
import com.example.data.model.PlatformSetting
import com.example.data.model.Post
import com.example.data.model.Report
import com.example.data.model.SecurityAlert
import com.example.data.model.SecurityBackupRecord
import com.example.data.model.SecurityEventRecord
import com.example.data.model.SupportTicket
import com.example.data.model.UserProfile
import com.example.data.model.Video
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.data.security.DeviceSnapshot
import com.example.data.security.SecuritySanitizer
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class ModerationMonetizationRepository(
    private val db: FirebaseFirestore,
    val securityRepository: AdminSecurityRepository = AdminSecurityRepository(db)
) {
    val contentRepository: AdminContentRepository = AdminContentRepository(db, securityRepository)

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

    suspend fun checkAdminAccess(): AdminAccessStatus = securityRepository.checkAdminAccess()

    suspend fun submitReport(
        targetType: String,
        targetId: String,
        parentVideoId: String?,
        reason: String,
        details: String?
    ): Result<String> = runCatching {
        val uid = requireUserId()
        val safeTargetType = if (targetType in listOf("video", "post", "comment", "channel", "user")) targetType else "video"
        val cleanReason = SecuritySanitizer.sanitizePlainText(reason, 80)
        require(cleanReason.length >= 2) { "Provide a report reason." }
        val reportRef = db.collection("reports").document()
        val payload = mapOf(
            "reporterUid" to uid,
            "targetType" to safeTargetType,
            "targetId" to targetId.trim().take(128),
            "parentVideoId" to parentVideoId?.trim()?.take(128),
            "reason" to cleanReason,
            "details" to details?.let { SecuritySanitizer.sanitizePlainText(it, 500).ifBlank { null } },
            "status" to "open",
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }.mapValues { it.value!! }

        try {
            reportRef.set(payload).await()
            reportRef.id
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, reportRef.path)
            throw e
        }
    }

    suspend fun submitSupportTicket(
        userName: String,
        subject: String,
        message: String,
        ticketCategory: String = "support"
    ): Result<String> = runCatching {
        val uid = requireUserId()
        val ref = db.collection("supportTickets").document()
        val safeCategory = if (ticketCategory in listOf("support", "complaint", "contact", "feedback", "bug_report")) {
            ticketCategory
        } else "support"
        val cleanSubject = SecuritySanitizer.sanitizePlainText(subject, 120)
        val cleanMessage = SecuritySanitizer.sanitizePlainText(message, 1000)
        require(cleanSubject.isNotEmpty() && cleanMessage.isNotEmpty()) { "Subject and message are required." }
        val payload = mapOf(
            "userId" to uid,
            "userName" to SecuritySanitizer.sanitizePlainText(userName, 80).ifBlank { "VIEW1ON User" },
            "ticketCategory" to safeCategory,
            "subject" to cleanSubject,
            "message" to cleanMessage,
            "status" to "open",
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        try {
            ref.set(payload).await()
            ref.id
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            throw e
        }
    }

    fun observeMyMonetization(): Flow<MonetizationRecord?> = flow {
        val uid = requireUserId()
        val docRef = db.collection("monetization").document(uid)
        emitAll(
            docRef.snapshots()
                .map { it.toObject(MonetizationRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    suspend fun applyForMonetization(channelName: String, payoutMethod: String): Result<Unit> = runCatching {
        val uid = requireUserId()
        val docRef = db.collection("monetization").document(uid)
        val payload = mapOf(
            "userId" to uid,
            "channelName" to SecuritySanitizer.sanitizePlainText(channelName, 80).ifBlank { "Creator Channel" },
            "status" to "pending",
            "estimatedEarningsCents" to 0L,
            "payoutMethod" to SecuritySanitizer.sanitizePlainText(payoutMethod, 120).ifBlank { "Bank Transfer (Pending)" },
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        try {
            docRef.set(payload).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            throw e
        }
    }

    fun observePlatformSettings(): Flow<PlatformSetting> = flow {
        val uid = requireUserId()
        val docRef = db.collection("settings").document("global")
        emitAll(
            docRef.snapshots()
                .map { snap ->
                    snap.toObject(PlatformSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?: PlatformSetting(id = "global")
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    fun observeActiveCategories(): Flow<List<CategoryItem>> = flow {
        requireUserId()
        val query = db.collection("categories").limit(50)
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(CategoryItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { it.status == "active" }
                }
                .catch { error ->
                    if (error is CancellationException) throw error
                    emit(emptyList())
                }
        )
    }

    fun observeActiveFaqs(): Flow<List<FaqItem>> = flow {
        requireUserId()
        val query = db.collection("faqs").limit(50)
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(FaqItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { it.status == "active" }
                }
                .catch { error ->
                    if (error is CancellationException) throw error
                    emit(emptyList())
                }
        )
    }

    // --- UNIFIED PERMISSION-GATED ADMIN DASHBOARD ---

    suspend fun fetchAdminDashboardData(access: AdminAccessStatus): Result<AdminDashboardSnapshot> = runCatching {
        requireUserId()
        try {
            val needUsers = access.hasAnyPermission(
                AdminPermission.USER,
                AdminPermission.ANALYTICS,
                AdminPermission.SECURITY_MONITORING,
                AdminPermission.NOTIFICATION
            ) || access.isMainOwner

            val users = if (needUsers) {
                runCatching {
                    db.collection("users").limit(80).get().await()
                        .toObjects(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }.getOrDefault(emptyList())
            } else emptyList()

            val needVideos = access.hasAnyPermission(
                AdminPermission.VIDEO,
                AdminPermission.CONTENT_MODERATION,
                AdminPermission.COMMENT,
                AdminPermission.ANALYTICS
            )
            val videos = if (needVideos) {
                runCatching {
                    db.collection("videos").limit(80).get().await()
                        .toObjects(Video::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }.getOrDefault(emptyList())
            } else emptyList()

            val needChannels = access.hasAnyPermission(
                AdminPermission.CHANNEL,
                AdminPermission.CONTENT_MODERATION,
                AdminPermission.ANALYTICS,
                AdminPermission.NOTIFICATION
            )
            val channels = if (needChannels) {
                runCatching {
                    db.collection("creatorChannels").limit(80).get().await()
                        .toObjects(CreatorChannel::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }.getOrDefault(emptyList())
            } else emptyList()

            val comments = if (access.hasAnyPermission(AdminPermission.COMMENT, AdminPermission.CONTENT_MODERATION)) {
                val collected = mutableListOf<AdminCommentEntry>()
                for (vid in videos.take(15)) {
                    val list = runCatching {
                        db.collection("videos").document(vid.id).collection("comments").limit(15).get().await()
                            .toObjects(Comment::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    }.getOrDefault(emptyList())
                    list.forEach { comment ->
                        collected.add(AdminCommentEntry(vid.id, vid.title, comment))
                    }
                }
                collected.sortedByDescending { it.comment.createdAt ?: Timestamp(0, 0) }
            } else emptyList()

            val reports = if (access.hasAnyPermission(AdminPermission.REPORT, AdminPermission.CONTENT_MODERATION, AdminPermission.ANALYTICS)) {
                runCatching {
                    db.collection("reports").limit(80).get().await()
                        .toObjects(Report::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }.getOrDefault(emptyList())
            } else emptyList()

            val monetizations = if (access.hasAnyPermission(AdminPermission.MONETIZATION, AdminPermission.PAYMENT, AdminPermission.ANALYTICS)) {
                runCatching {
                    db.collection("monetization").limit(80).get().await()
                        .toObjects(MonetizationRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }.getOrDefault(emptyList())
            } else emptyList()

            val payments = if (access.hasAnyPermission(AdminPermission.PAYMENT, AdminPermission.ANALYTICS)) {
                runCatching {
                    db.collection("paymentRecords").limit(80).get().await()
                        .toObjects(PaymentRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }.getOrDefault(emptyList())
            } else emptyList()

            val supportTickets = if (access.hasAnyPermission(AdminPermission.SUPPORT, AdminPermission.ANALYTICS)) {
                runCatching {
                    db.collection("supportTickets").limit(80).get().await()
                        .toObjects(SupportTicket::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }.getOrDefault(emptyList())
            } else emptyList()

            val needPostsAndCats = access.hasAnyPermission(
                AdminPermission.CONTENT_MODERATION,
                AdminPermission.VIDEO,
                AdminPermission.ANALYTICS
            ) || access.isMainOwner
            val posts = if (needPostsAndCats) contentRepository.fetchPosts() else emptyList()
            val categories = if (needPostsAndCats) contentRepository.fetchCategories() else emptyList()

            val likes = if (access.hasAnyPermission(AdminPermission.VIDEO, AdminPermission.CONTENT_MODERATION, AdminPermission.ANALYTICS) || access.isMainOwner) {
                contentRepository.fetchRecentLikes(videos, posts)
            } else emptyList()

            val faqs = if (access.hasPermission(AdminPermission.SUPPORT) || access.isMainOwner) {
                contentRepository.fetchFaqs()
            } else emptyList()

            val campaigns = if (access.hasAnyPermission(AdminPermission.NOTIFICATION, AdminPermission.ANALYTICS) || access.isMainOwner) {
                contentRepository.fetchNotificationCampaigns()
            } else emptyList()

            val globalSetting = runCatching {
                db.collection("settings").document("global").get().await()
                    .toObject(PlatformSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: PlatformSetting(id = "global")
            }.getOrDefault(PlatformSetting(id = "global"))

            val telemetry = if (access.isMainOwner || access.hasPermission(AdminPermission.SECURITY_MONITORING) || access.hasPermission(AdminPermission.ANALYTICS)) {
                securityRepository.fetchSecurityTelemetry(includeAllAdmins = true)
            } else {
                SecurityTelemetrySnapshot()
            }

            val nowMs = System.currentTimeMillis()
            val dayMs = 86_400_000L
            val weekMs = 7L * dayMs
            val monthMs = 30L * dayMs

            val dailyUsers = users.count { u ->
                val ms = (u.updatedAt ?: u.createdAt)?.toDate()?.time ?: 0L
                ms >= nowMs - dayMs
            }
            val weeklyUsers = users.count { u ->
                val ms = (u.updatedAt ?: u.createdAt)?.toDate()?.time ?: 0L
                ms >= nowMs - weekMs
            }
            val monthlyUsers = users.count { u ->
                val ms = (u.updatedAt ?: u.createdAt)?.toDate()?.time ?: 0L
                ms >= nowMs - monthMs
            }
            val newUsersToday = users.count { u ->
                val ms = u.createdAt?.toDate()?.time ?: 0L
                ms >= nowMs - dayMs
            }
            val dailyUploads = videos.count { v -> (v.createdAt?.toDate()?.time ?: 0L) >= nowMs - dayMs }
            val monthlyUploads = videos.count { v -> (v.createdAt?.toDate()?.time ?: 0L) >= nowMs - monthMs }
            val dailyViewsEst = videos.filter { (it.createdAt?.toDate()?.time ?: 0L) >= nowMs - dayMs }.sumOf { it.viewsCount }
            val monthlyViewsEst = videos.filter { (it.createdAt?.toDate()?.time ?: 0L) >= nowMs - monthMs }.sumOf { it.viewsCount }

            val analytics = AnalyticsSummary(
                totalUsers = users.size,
                activeUsers = users.count { it.accountStatus == "active" },
                suspendedUsers = users.count { it.accountStatus == "suspended" },
                blockedUsers = users.count { it.accountStatus == "blocked" },
                newUsersToday = newUsersToday,
                totalAdmins = telemetry.admins.size + 1, // Active Main Owner + assigned admins
                totalChannels = channels.size,
                verifiedChannels = channels.count { it.isVerified },
                totalVideos = videos.size,
                activeVideos = videos.count { it.status == "active" },
                removedVideos = videos.count { it.status == "removed" },
                totalPosts = posts.size,
                totalViews = videos.sumOf { it.viewsCount },
                totalLikes = videos.sumOf { it.likesCount } + posts.sumOf { it.likesCount },
                totalComments = videos.sumOf { it.commentsCount } + posts.sumOf { it.commentsCount },
                totalShares = videos.sumOf { it.sharesCount } + posts.sumOf { it.sharesCount },
                totalFollowers = channels.sumOf { it.subscriberCount },
                pendingMonetizations = monetizations.count { it.status == "pending" },
                approvedMonetizations = monetizations.count { it.status == "approved" },
                rejectedMonetizations = monetizations.count { it.status == "rejected" || it.status == "suspended" },
                totalPayoutCents = payments.filter { it.status == "paid" }.sumOf { it.amountCents },
                pendingPaymentCents = payments.filter { it.status == "pending" || it.status == "processing" }.sumOf { it.amountCents },
                adRevenueCents = globalSetting.adRevenueCents,
                openReports = reports.count { it.status == "open" },
                openSupportTickets = supportTickets.count { it.status == "open" || it.status == "in_progress" },
                unresolvedSecurityAlerts = telemetry.securityAlerts.count { !it.resolved },
                dailyActiveUsers = dailyUsers,
                weeklyActiveUsers = weeklyUsers,
                monthlyActiveUsers = monthlyUsers,
                dailyVideoUploads = dailyUploads,
                monthlyVideoUploads = monthlyUploads,
                dailyViewsEstimate = dailyViewsEst,
                monthlyViewsEstimate = monthlyViewsEst
            )

            AdminDashboardSnapshot(
                users = users,
                videos = videos,
                posts = posts,
                categories = categories,
                channels = channels,
                comments = comments,
                likes = likes,
                reports = reports,
                monetizations = monetizations,
                payments = payments,
                supportTickets = supportTickets,
                faqs = faqs,
                notificationCampaigns = campaigns,
                ownerConfig = telemetry.ownerConfig,
                admins = telemetry.admins,
                invitations = telemetry.invitations,
                sessions = telemetry.sessions,
                loginHistory = telemetry.loginHistory,
                activityLogs = telemetry.activityLogs,
                securityAlerts = telemetry.securityAlerts,
                auditLogs = telemetry.auditLogs,
                securityEvents = telemetry.securityEvents,
                aiAuditLogs = telemetry.aiAuditLogs,
                securityBackups = telemetry.securityBackups,
                analyticsSummary = analytics,
                platformSetting = globalSetting
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "adminDashboard")
            throw e
        }
    }

    suspend fun setUserAccountStatus(
        targetUid: String,
        status: String,
        sessionId: String,
        device: DeviceSnapshot?
    ): Result<Unit> = runCatching {
        val actorUid = requireUserId()
        val ref = db.collection("users").document(targetUid)
        try {
            ref.update(mapOf("accountStatus" to status, "updatedAt" to FieldValue.serverTimestamp())).await()
            securityRepository.logAuditAction(actorUid, "USER_STATUS_${status.uppercase()}", targetUid, "Updated user $targetUid status to $status")
            device?.let {
                securityRepository.logAdminActivity(sessionId, it, "Users", "USER_STATUS_$status", "USER", "Changed account $targetUid to $status")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            throw e
        }
    }

    suspend fun setVideoStatusAsAdmin(
        videoId: String,
        newStatus: String,
        sessionId: String,
        device: DeviceSnapshot?
    ): Result<Unit> = runCatching {
        val actorUid = requireUserId()
        val ref = db.collection("videos").document(videoId)
        try {
            ref.update(mapOf("status" to newStatus, "updatedAt" to FieldValue.serverTimestamp())).await()
            val action = if (newStatus == "removed") "REMOVE_VIDEO" else "RESTORE_VIDEO"
            securityRepository.logAuditAction(actorUid, action, videoId, "Set video $videoId status to $newStatus")
            device?.let {
                securityRepository.logAdminActivity(sessionId, it, "Videos", action, "VIDEO", "Set video $videoId to $newStatus")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            throw e
        }
    }

    suspend fun setCommentStatusAsAdmin(
        videoId: String,
        commentId: String,
        newStatus: String,
        sessionId: String,
        device: DeviceSnapshot?
    ): Result<Unit> = runCatching {
        val actorUid = requireUserId()
        val ref = db.collection("videos").document(videoId).collection("comments").document(commentId)
        try {
            ref.update(mapOf("status" to newStatus, "updatedAt" to FieldValue.serverTimestamp())).await()
            securityRepository.logAuditAction(actorUid, "COMMENT_${newStatus.uppercase()}", commentId, "Set comment $commentId on $videoId to $newStatus")
            device?.let {
                securityRepository.logAdminActivity(sessionId, it, "Comments", "COMMENT_$newStatus", "COMMENT", "Moderated comment $commentId")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            throw e
        }
    }

    suspend fun updateChannelAsAdmin(
        channelUid: String,
        isVerified: Boolean,
        status: String,
        sessionId: String,
        device: DeviceSnapshot?
    ): Result<Unit> = runCatching {
        val actorUid = requireUserId()
        val ref = db.collection("creatorChannels").document(channelUid)
        try {
            ref.update(
                mapOf(
                    "isVerified" to isVerified,
                    "status" to status,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            securityRepository.logAuditAction(actorUid, "CHANNEL_MODERATE", channelUid, "Channel $channelUid verified=$isVerified status=$status")
            device?.let {
                securityRepository.logAdminActivity(sessionId, it, "Channels", "CHANNEL_UPDATE", "CHANNEL", "Channel $channelUid verified=$isVerified status=$status")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            throw e
        }
    }

    suspend fun updateReportStatus(
        reportId: String,
        status: String,
        sessionId: String,
        device: DeviceSnapshot?
    ): Result<Unit> = runCatching {
        val actorUid = requireUserId()
        val ref = db.collection("reports").document(reportId)
        try {
            ref.update(mapOf("status" to status, "updatedAt" to FieldValue.serverTimestamp())).await()
            securityRepository.logAuditAction(actorUid, "REPORT_${status.uppercase()}", reportId, "Updated report $reportId to $status")
            device?.let {
                securityRepository.logAdminActivity(sessionId, it, "Reports", "REPORT_$status", "REPORT", "Updated report $reportId to $status")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            throw e
        }
    }

    suspend fun reviewMonetization(
        userId: String,
        status: String,
        note: String,
        sessionId: String,
        device: DeviceSnapshot?
    ): Result<Unit> = runCatching {
        val actorUid = requireUserId()
        val safeStatus = if (status in listOf("pending", "approved", "rejected", "suspended")) status else "pending"
        val ref = db.collection("monetization").document(userId)
        try {
            ref.update(
                mapOf(
                    "status" to safeStatus,
                    "reviewNote" to SecuritySanitizer.sanitizePlainText(note, 300),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            securityRepository.logAuditAction(actorUid, "MONETIZATION_${status.uppercase()}", userId, "Reviewed monetization for $userId: $status")
            device?.let {
                securityRepository.logAdminActivity(sessionId, it, "Monetization", "MONETIZATION_$status", "MONETIZATION", "Reviewed $userId: $status")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            throw e
        }
    }

    suspend fun createPaymentRecord(
        targetUid: String,
        channelName: String,
        amountCents: Long,
        payoutMethod: String,
        status: String,
        referenceNote: String,
        sessionId: String,
        device: DeviceSnapshot?
    ): Result<String> = runCatching {
        val actorUid = requireUserId()
        require(targetUid.isNotBlank() && amountCents >= 0L)
        val safeStatus = if (status in listOf("pending", "processing", "paid", "failed", "cancelled")) status else "pending"
        val ref = db.collection("paymentRecords").document()
        val payload = mapOf(
            "userId" to targetUid.trim(),
            "channelName" to SecuritySanitizer.sanitizePlainText(channelName, 80).ifBlank { "Creator" },
            "amountCents" to amountCents,
            "payoutMethod" to SecuritySanitizer.sanitizePlainText(payoutMethod, 120).ifBlank { "Bank Transfer" },
            "status" to safeStatus,
            "processedByUid" to actorUid,
            "referenceNote" to SecuritySanitizer.sanitizePlainText(referenceNote, 300),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        try {
            ref.set(payload).await()
            securityRepository.logAuditAction(actorUid, "PAYMENT_CREATE", ref.id, "Created payout ${amountCents}c ($status) for $targetUid")
            device?.let {
                securityRepository.logAdminActivity(sessionId, it, "Payments", "PAYMENT_CREATE", "PAYMENT", "Issued payout ${amountCents}c to $targetUid")
            }
            ref.id
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            throw e
        }
    }

    suspend fun updatePaymentStatus(
        paymentId: String,
        status: String,
        referenceNote: String,
        sessionId: String,
        device: DeviceSnapshot?
    ): Result<Unit> = runCatching {
        val actorUid = requireUserId()
        val safeStatus = if (status in listOf("pending", "processing", "paid", "failed", "cancelled")) status else "processing"
        val ref = db.collection("paymentRecords").document(paymentId)
        try {
            ref.update(
                mapOf(
                    "status" to safeStatus,
                    "processedByUid" to actorUid,
                    "referenceNote" to SecuritySanitizer.sanitizePlainText(referenceNote, 300),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            securityRepository.logAuditAction(actorUid, "PAYMENT_${safeStatus.uppercase()}", paymentId, "Updated payment $paymentId to $safeStatus")
            device?.let {
                securityRepository.logAdminActivity(sessionId, it, "Payments", "PAYMENT_$safeStatus", "PAYMENT", "Marked payment $paymentId as $safeStatus")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            throw e
        }
    }

    suspend fun replyToSupportTicket(
        ticketId: String,
        status: String,
        reply: String,
        sessionId: String,
        device: DeviceSnapshot?
    ): Result<Unit> = runCatching {
        val actorUid = requireUserId()
        val safeStatus = if (status in listOf("open", "in_progress", "resolved", "closed")) status else "resolved"
        val ref = db.collection("supportTickets").document(ticketId)
        try {
            ref.update(
                mapOf(
                    "status" to safeStatus,
                    "adminReply" to SecuritySanitizer.sanitizePlainText(reply, 1000),
                    "handledByUid" to actorUid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            securityRepository.logAuditAction(actorUid, "SUPPORT_REPLY", ticketId, "Replied to ticket $ticketId ($status)")
            device?.let {
                securityRepository.logAdminActivity(sessionId, it, "Support", "SUPPORT_REPLY", "SUPPORT", "Updated ticket $ticketId to $status")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            throw e
        }
    }

    suspend fun broadcastNotification(
        recipientUids: List<String>,
        title: String,
        body: String,
        actorName: String,
        type: String = "announcement",
        targetScope: String = "all",
        targetUid: String? = null,
        sessionId: String,
        device: DeviceSnapshot?
    ): Result<Int> = runCatching {
        val actorUid = requireUserId()
        val cleanTitle = SecuritySanitizer.sanitizePlainText(title, 120)
        val cleanBody = SecuritySanitizer.sanitizePlainText(body, 400)
        val cleanActor = SecuritySanitizer.sanitizePlainText(actorName, 80).ifBlank { "VIEW1ON Official" }
        val safeType = if (type in listOf("announcement", "new_video", "new_post", "push")) type else "announcement"
        val targets = if (targetScope == "specific" && !targetUid.isNullOrBlank()) {
            listOf(targetUid.trim())
        } else {
            recipientUids.distinct().take(50)
        }
        require(cleanTitle.isNotBlank() && cleanBody.isNotBlank()) { "Title and message body are required." }
        var sentCount = 0
        for (uid in targets) {
            val notifRef = db.collection("users").document(uid).collection("notifications").document()
            notifRef.set(
                mapOf(
                    "actorUid" to actorUid,
                    "actorName" to cleanActor,
                    "type" to safeType,
                    "title" to cleanTitle,
                    "body" to cleanBody,
                    "isRead" to false,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            sentCount++
        }
        contentRepository.recordNotificationCampaign(
            actorName = cleanActor,
            targetScope = targetScope,
            targetUid = targetUid,
            type = safeType,
            title = cleanTitle,
            body = cleanBody,
            recipientCount = sentCount
        )
        securityRepository.logAuditAction(actorUid, "BROADCAST_NOTIFICATION", "batch_$sentCount", "Sent $safeType '$cleanTitle' to $sentCount user(s)")
        device?.let {
            securityRepository.logAdminActivity(sessionId, it, "Notifications", "BROADCAST_NOTIFY", "NOTIFICATION", "Broadcast '$cleanTitle' ($safeType) to $sentCount user(s)")
        }
        sentCount
    }

    suspend fun savePlatformSettings(
        setting: PlatformSetting,
        sessionId: String,
        device: DeviceSnapshot?
    ): Result<Unit> = runCatching {
        val actorUid = requireUserId()
        val cleanLogoUrl = setting.appLogoUrl?.trim()?.take(1000)?.ifBlank { null }
        if (cleanLogoUrl != null) {
            val check = SecuritySanitizer.validateSafeHttpsUrl(cleanLogoUrl)
            require(check.isValid) { check.reason ?: "App logo URL must use valid HTTPS." }
        }
        val cleanDefaultAvatar = setting.defaultAvatarUrl?.trim()?.take(1000)?.ifBlank { null }
        if (cleanDefaultAvatar != null) {
            val check = SecuritySanitizer.validateSafeHttpsUrl(cleanDefaultAvatar)
            require(check.isValid) { check.reason ?: "Default avatar URL must use valid HTTPS." }
        }
        val ref = db.collection("settings").document("global")
        val payload = mapOf(
            "appName" to SecuritySanitizer.sanitizePlainText(setting.appName, 60).ifBlank { "VIEW1ON" },
            "appLogoUrl" to cleanLogoUrl,
            "appIconLabel" to SecuritySanitizer.sanitizePlainText(setting.appIconLabel, 80).ifBlank { "VIEW1ON Adaptive Prism" },
            "appDescription" to SecuritySanitizer.sanitizePlainText(setting.appDescription, 500).ifBlank { "VIEW1ON creator platform" },
            "privacyPolicyText" to setting.privacyPolicyText?.let { SecuritySanitizer.sanitizePlainText(it, 3000).ifBlank { null } },
            "termsConditionsText" to setting.termsConditionsText?.let { SecuritySanitizer.sanitizePlainText(it, 3000).ifBlank { null } },
            "contactEmail" to setting.contactEmail?.trim()?.take(160)?.ifBlank { null },
            "maintenanceMode" to setting.maintenanceMode,
            "registrationEnabled" to setting.registrationEnabled,
            "uploadsEnabled" to setting.uploadsEnabled,
            "monetizationEnabled" to setting.monetizationEnabled,
            "minSubscribersForMonetization" to setting.minSubscribersForMonetization.coerceAtLeast(0L),
            "minViewsForMonetization" to setting.minViewsForMonetization.coerceAtLeast(0L),
            "maxVideoSizeMb" to setting.maxVideoSizeMb.coerceIn(1L, 5120L),
            "maxVideoDurationSeconds" to setting.maxVideoDurationSeconds.coerceIn(10L, 43200L),
            "defaultUserRole" to if (setting.defaultUserRole in listOf("user", "creator")) setting.defaultUserRole else "user",
            "defaultAvatarUrl" to cleanDefaultAvatar,
            "adRevenueCents" to setting.adRevenueCents.coerceAtLeast(0L),
            "announcementBanner" to setting.announcementBanner?.let { SecuritySanitizer.sanitizePlainText(it, 300).ifBlank { null } },
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }.mapValues { it.value!! }
        try {
            ref.set(payload).await()
            securityRepository.logAuditAction(actorUid, "UPDATE_SETTINGS", "global", "Updated global platform settings")
            device?.let {
                securityRepository.logAdminActivity(sessionId, it, "Owner Settings", "SAVE_PLATFORM_SETTINGS", "MAIN_OWNER", "Updated global platform & app settings")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            throw e
        }
    }
}

data class AdminDashboardSnapshot(
    val users: List<UserProfile> = emptyList(),
    val videos: List<Video> = emptyList(),
    val posts: List<Post> = emptyList(),
    val categories: List<CategoryItem> = emptyList(),
    val channels: List<CreatorChannel> = emptyList(),
    val comments: List<AdminCommentEntry> = emptyList(),
    val likes: List<AdminLikeEntry> = emptyList(),
    val reports: List<Report> = emptyList(),
    val monetizations: List<MonetizationRecord> = emptyList(),
    val payments: List<PaymentRecord> = emptyList(),
    val supportTickets: List<SupportTicket> = emptyList(),
    val faqs: List<FaqItem> = emptyList(),
    val notificationCampaigns: List<NotificationCampaign> = emptyList(),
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
    val securityBackups: List<SecurityBackupRecord> = emptyList(),
    val analyticsSummary: AnalyticsSummary = AnalyticsSummary(),
    val platformSetting: PlatformSetting = PlatformSetting()
)
