package com.example.data.repository

import com.example.data.model.AdminAccessStatus
import com.example.data.model.AdminLikeEntry
import com.example.data.model.CategoryItem
import com.example.data.model.FaqItem
import com.example.data.model.NotificationCampaign
import com.example.data.model.PlatformSetting
import com.example.data.model.Post
import com.example.data.model.Report
import com.example.data.model.Video
import com.example.data.model.VideoLike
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject

class AdminContentRepository(
    private val db: FirebaseFirestore,
    private val securityRepository: AdminSecurityRepository
) {
    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("User must be signed in.")

    // --- USER MANAGEMENT ---

    suspend fun updateUserAsAdmin(
        targetUid: String,
        displayName: String,
        username: String,
        phone: String?,
        bio: String?,
        accountStatus: String,
        sessionId: String,
        device: DeviceSnapshot?
    ): Result<Unit> = runCatching {
        val actorUid = requireUserId()
        val ref = db.collection("users").document(targetUid)
        val isOwner = targetUid == AdminSecurityRepository.MAIN_OWNER_UID
        val safeStatus = when {
            isOwner -> "active"
            accountStatus in listOf("active", "suspended", "blocked", "deleted") -> accountStatus
            else -> "active"
        }
        val cleanDisplayName = SecuritySanitizer.sanitizePlainText(displayName, 80).ifBlank { "VIEW1ON User" }
        val cleanUsername = SecuritySanitizer.sanitizePlainText(username, 40).ifBlank { "user_${targetUid.take(5)}" }
        val updates = mutableMapOf<String, Any>(
            "displayName" to cleanDisplayName,
            "username" to cleanUsername,
            "accountStatus" to safeStatus,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        phone?.let { SecuritySanitizer.sanitizePlainText(it, 30) }?.takeIf { it.isNotEmpty() }?.let { updates["phone"] = it }
        bio?.let { SecuritySanitizer.sanitizePlainText(it, 300) }?.let { updates["bio"] = it }

        try {
            ref.update(updates).await()
            securityRepository.logAuditAction(actorUid, "ADMIN_EDIT_USER", targetUid, "Updated profile for $targetUid ($safeStatus)")
            device?.let {
                securityRepository.logAdminActivity(sessionId, it, "Users", "EDIT_USER", "USER", "Edited user $targetUid")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            throw e
        }
    }

    suspend fun deleteUserProfileAsAdmin(
        targetUid: String,
        sessionId: String,
        device: DeviceSnapshot?
    ): Result<Unit> = runCatching {
        val actorUid = requireUserId()
        require(targetUid != AdminSecurityRepository.MAIN_OWNER_UID) {
            "Main Owner account is protected and cannot be deleted."
        }
        val ref = db.collection("users").document(targetUid)
        try {
            ref.delete().await()
            securityRepository.logAuditAction(actorUid, "ADMIN_DELETE_USER", targetUid, "Deleted user profile $targetUid")
            device?.let {
                securityRepository.logAdminActivity(sessionId, it, "Users", "DELETE_USER", "USER", "Deleted profile $targetUid")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, ref.path)
            throw e
        }
    }

    suspend fun sendPasswordResetEmail(email: String): Result<Unit> = runCatching {
        val clean = email.trim()
        require(clean.contains("@")) { "Enter a valid user or admin email address." }
        auth.sendPasswordResetEmail(clean).await()
    }

    // --- VIDEO MANAGEMENT ---

    suspend fun createVideoAsAdmin(
        title: String,
        description: String?,
        videoUrl: String,
        thumbnailUrl: String?,
        category: String,
        visibility: String,
        isShort: Boolean,
        featured: Boolean,
        creatorName: String,
        sessionId: String,
        device: DeviceSnapshot?
    ): Result<String> = runCatching {
        val actorUid = requireUserId()
        val cleanTitle = SecuritySanitizer.sanitizePlainText(title, 120)
        val cleanUrl = videoUrl.trim().take(1000)
        val urlCheck = SecuritySanitizer.validateSafeHttpsUrl(cleanUrl)
        require(cleanTitle.isNotEmpty() && urlCheck.isValid) {
            urlCheck.reason ?: "Video title and valid https:// video URL are required."
        }
        val cleanThumb = thumbnailUrl?.trim()?.take(1000)?.ifBlank { null }
        if (cleanThumb != null) {
            val thumbCheck = SecuritySanitizer.validateSafeHttpsUrl(cleanThumb)
            require(thumbCheck.isValid) { thumbCheck.reason ?: "Thumbnail must use a valid HTTPS URL." }
        }
        val safeVisibility = if (visibility in listOf("public", "private", "unlisted")) visibility else "public"
        val docRef = db.collection("videos").document()
        val video = Video(
            id = docRef.id,
            ownerUid = actorUid,
            creatorName = SecuritySanitizer.sanitizePlainText(creatorName, 80).ifBlank { "VIEW1ON Official" },
            title = cleanTitle,
            description = description?.let { SecuritySanitizer.sanitizePlainText(it, 2000).ifBlank { null } },
            videoUrl = cleanUrl,
            thumbnailUrl = cleanThumb,
            category = SecuritySanitizer.sanitizePlainText(category, 40).ifBlank { "General" },
            visibility = safeVisibility,
            isShort = isShort,
            durationSeconds = if (isShort) 30L else 120L,
            featured = featured,
            moderationStatus = "approved",
            status = "active"
        )
        try {
            docRef.set(video.toCreateMap()).await()
            securityRepository.logAuditAction(actorUid, "ADMIN_CREATE_VIDEO", docRef.id, "Created video '$cleanTitle'")
            device?.let {
                securityRepository.logAdminActivity(sessionId, it, "Videos", "CREATE_VIDEO", "VIDEO", "Added video $cleanTitle")
            }
            docRef.id
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            throw e
        }
    }

    suspend fun updateVideoAsAdmin(
        videoId: String,
        title: String,
        description: String?,
        category: String,
        thumbnailUrl: String?,
        videoUrl: String,
        visibility: String,
        featured: Boolean,
        moderationStatus: String,
        status: String,
        sessionId: String,
        device: DeviceSnapshot?
    ): Result<Unit> = runCatching {
        val actorUid = requireUserId()
        val cleanVideoUrl = videoUrl.trim().take(1000)
        val urlCheck = SecuritySanitizer.validateSafeHttpsUrl(cleanVideoUrl)
        require(urlCheck.isValid) { urlCheck.reason ?: "Valid https:// video URL is required." }
        val cleanThumb = thumbnailUrl?.trim()?.take(1000)?.takeIf { it.isNotEmpty() }
        if (cleanThumb != null) {
            val thumbCheck = SecuritySanitizer.validateSafeHttpsUrl(cleanThumb)
            require(thumbCheck.isValid) { thumbCheck.reason ?: "Thumbnail must use a valid HTTPS URL." }
        }
        val safeVisibility = if (visibility in listOf("public", "private", "unlisted")) visibility else "public"
        val safeModStatus = if (moderationStatus in listOf("pending", "approved", "rejected", "blocked")) moderationStatus else "approved"
        val safeStatus = if (status in listOf("active", "removed")) status else "active"
        val ref = db.collection("videos").document(videoId)
        val updates = mutableMapOf<String, Any>(
            "title" to SecuritySanitizer.sanitizePlainText(title, 120).ifBlank { "Untitled Video" },
            "category" to SecuritySanitizer.sanitizePlainText(category, 40).ifBlank { "General" },
            "videoUrl" to cleanVideoUrl,
            "visibility" to safeVisibility,
            "featured" to featured,
            "moderationStatus" to safeModStatus,
            "status" to safeStatus,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        description?.let { SecuritySanitizer.sanitizePlainText(it, 2000) }?.let { updates["description"] = it }
        cleanThumb?.let { updates["thumbnailUrl"] = it }
        try {
            ref.update(updates).await()
            securityRepository.logAuditAction(actorUid, "ADMIN_UPDATE_VIDEO", videoId, "Updated video $videoId ($moderationStatus/$status, featured=$featured)")
            device?.let {
                securityRepository.logAdminActivity(sessionId, it, "Videos", "UPDATE_VIDEO", "VIDEO", "Updated video $videoId")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            throw e
        }
    }

    suspend fun deleteVideoAsAdmin(
        videoId: String,
        sessionId: String,
        device: DeviceSnapshot?
    ): Result<Unit> = runCatching {
        val actorUid = requireUserId()
        val ref = db.collection("videos").document(videoId)
        try {
            ref.delete().await()
            securityRepository.logAuditAction(actorUid, "ADMIN_DELETE_VIDEO", videoId, "Deleted video $videoId")
            device?.let {
                securityRepository.logAdminActivity(sessionId, it, "Videos", "DELETE_VIDEO", "VIDEO", "Deleted video $videoId")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, ref.path)
            throw e
        }
    }

    // --- POST MANAGEMENT ---

    suspend fun fetchPosts(): List<Post> = runCatching {
        db.collection("posts").limit(80).get().await()
            .toObjects(Post::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
    }.getOrDefault(emptyList())

    suspend fun createPost(
        caption: String,
        imageUrl: String?,
        category: String,
        featured: Boolean,
        authorName: String,
        authorAvatarUrl: String?,
        status: String = "active",
        sessionId: String,
        device: DeviceSnapshot?
    ): Result<String> = runCatching {
        val actorUid = requireUserId()
        val cleanCaption = SecuritySanitizer.sanitizePlainText(caption, 2000)
        require(cleanCaption.isNotEmpty()) { "Post caption cannot be empty." }
        val cleanImage = imageUrl?.trim()?.take(1000)?.ifBlank { null }
        if (cleanImage != null) {
            val check = SecuritySanitizer.validateSafeHttpsUrl(cleanImage)
            require(check.isValid) { check.reason ?: "Post image URL must use valid HTTPS." }
        }
        val cleanAvatar = authorAvatarUrl?.trim()?.take(500)?.ifBlank { null }
        if (cleanAvatar != null) {
            val check = SecuritySanitizer.validateSafeHttpsUrl(cleanAvatar)
            require(check.isValid) { check.reason ?: "Author avatar URL must use valid HTTPS." }
        }
        val safeStatus = if (status in listOf("active", "pending", "rejected", "blocked", "removed")) status else "active"
        val ref = db.collection("posts").document()
        val payload = mapOf(
            "ownerUid" to actorUid,
            "authorName" to SecuritySanitizer.sanitizePlainText(authorName, 80).ifBlank { "VIEW1ON Official" },
            "authorAvatarUrl" to cleanAvatar,
            "caption" to cleanCaption,
            "imageUrl" to cleanImage,
            "category" to SecuritySanitizer.sanitizePlainText(category, 40).ifBlank { "General" },
            "likesCount" to 0L,
            "commentsCount" to 0L,
            "sharesCount" to 0L,
            "featured" to featured,
            "status" to safeStatus,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }.mapValues { it.value!! }

        try {
            ref.set(payload).await()
            securityRepository.logAuditAction(actorUid, "CREATE_POST", ref.id, "Created post ${ref.id}")
            device?.let {
                securityRepository.logAdminActivity(sessionId, it, "Posts", "CREATE_POST", "CONTENT_MODERATION", "Created post ${ref.id}")
            }
            ref.id
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            throw e
        }
    }

    suspend fun updatePostAsAdmin(
        postId: String,
        caption: String,
        imageUrl: String?,
        category: String,
        featured: Boolean,
        status: String,
        sessionId: String,
        device: DeviceSnapshot?
    ): Result<Unit> = runCatching {
        val actorUid = requireUserId()
        val cleanImage = imageUrl?.trim()?.take(1000)?.takeIf { it.isNotEmpty() }
        if (cleanImage != null) {
            val check = SecuritySanitizer.validateSafeHttpsUrl(cleanImage)
            require(check.isValid) { check.reason ?: "Post image URL must use valid HTTPS." }
        }
        val safeStatus = if (status in listOf("active", "pending", "rejected", "blocked", "removed")) status else "active"
        val ref = db.collection("posts").document(postId)
        val updates = mutableMapOf<String, Any>(
            "caption" to SecuritySanitizer.sanitizePlainText(caption, 2000).ifBlank { "Post" },
            "category" to SecuritySanitizer.sanitizePlainText(category, 40).ifBlank { "General" },
            "featured" to featured,
            "status" to safeStatus,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        cleanImage?.let { updates["imageUrl"] = it }
        try {
            ref.update(updates).await()
            securityRepository.logAuditAction(actorUid, "UPDATE_POST", postId, "Updated post $postId ($status, featured=$featured)")
            device?.let {
                securityRepository.logAdminActivity(sessionId, it, "Posts", "UPDATE_POST", "CONTENT_MODERATION", "Updated post $postId ($status)")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            throw e
        }
    }

    suspend fun deletePostAsAdmin(
        postId: String,
        sessionId: String,
        device: DeviceSnapshot?
    ): Result<Unit> = runCatching {
        val actorUid = requireUserId()
        val ref = db.collection("posts").document(postId)
        try {
            ref.delete().await()
            securityRepository.logAuditAction(actorUid, "DELETE_POST", postId, "Deleted post $postId")
            device?.let {
                securityRepository.logAdminActivity(sessionId, it, "Posts", "DELETE_POST", "CONTENT_MODERATION", "Deleted post $postId")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, ref.path)
            throw e
        }
    }

    // --- CATEGORY MANAGEMENT ---

    suspend fun fetchCategories(): List<CategoryItem> = runCatching {
        db.collection("categories").limit(80).get().await()
            .toObjects(CategoryItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedBy { it.name.lowercase() }
    }.getOrDefault(emptyList())

    suspend fun upsertCategory(
        categoryId: String?,
        name: String,
        description: String?,
        imageUrl: String?,
        status: String = "active",
        sessionId: String,
        device: DeviceSnapshot?
    ): Result<String> = runCatching {
        val actorUid = requireUserId()
        val cleanName = SecuritySanitizer.sanitizePlainText(name, 60)
        require(cleanName.isNotEmpty()) { "Category name is required." }
        val cleanImage = imageUrl?.trim()?.take(1000)?.takeIf { it.isNotEmpty() }
        if (cleanImage != null) {
            val check = SecuritySanitizer.validateSafeHttpsUrl(cleanImage)
            require(check.isValid) { check.reason ?: "Category image URL must use valid HTTPS." }
        }
        val safeStatus = if (status in listOf("active", "hidden")) status else "active"
        val isCreate = categoryId.isNullOrBlank()
        val ref = if (isCreate) db.collection("categories").document() else db.collection("categories").document(categoryId!!)
        val payload = mutableMapOf<String, Any>(
            "name" to cleanName,
            "status" to safeStatus,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        description?.let { SecuritySanitizer.sanitizePlainText(it, 300) }?.takeIf { it.isNotEmpty() }?.let { payload["description"] = it }
        cleanImage?.let { payload["imageUrl"] = it }
        if (isCreate) {
            payload["createdAt"] = FieldValue.serverTimestamp()
        }
        try {
            if (isCreate) ref.set(payload).await() else ref.update(payload).await()
            securityRepository.logAuditAction(actorUid, "UPSERT_CATEGORY", ref.id, "Saved category '$cleanName'")
            device?.let {
                securityRepository.logAdminActivity(sessionId, it, "Categories", "UPSERT_CATEGORY", "CONTENT_MODERATION", "Saved category $cleanName")
            }
            ref.id
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            throw e
        }
    }

    suspend fun deleteCategory(
        categoryId: String,
        sessionId: String,
        device: DeviceSnapshot?
    ): Result<Unit> = runCatching {
        val actorUid = requireUserId()
        val ref = db.collection("categories").document(categoryId)
        try {
            ref.delete().await()
            securityRepository.logAuditAction(actorUid, "DELETE_CATEGORY", categoryId, "Deleted category $categoryId")
            device?.let {
                securityRepository.logAdminActivity(sessionId, it, "Categories", "DELETE_CATEGORY", "CONTENT_MODERATION", "Deleted category $categoryId")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, ref.path)
            throw e
        }
    }

    // --- FAQ & HELP CENTER MANAGEMENT ---

    suspend fun fetchFaqs(): List<FaqItem> = runCatching {
        db.collection("faqs").limit(80).get().await()
            .toObjects(FaqItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedBy { it.category }
    }.getOrDefault(emptyList())

    suspend fun upsertFaq(
        faqId: String?,
        question: String,
        answer: String,
        category: String,
        status: String = "active",
        sessionId: String,
        device: DeviceSnapshot?
    ): Result<String> = runCatching {
        val actorUid = requireUserId()
        val cleanQ = SecuritySanitizer.sanitizePlainText(question, 200)
        val cleanA = SecuritySanitizer.sanitizePlainText(answer, 1200)
        require(cleanQ.length >= 2 && cleanA.length >= 2) { "Question and answer are required." }
        val safeStatus = if (status in listOf("active", "hidden")) status else "active"
        val isCreate = faqId.isNullOrBlank()
        val ref = if (isCreate) db.collection("faqs").document() else db.collection("faqs").document(faqId!!)
        val payload = mutableMapOf<String, Any>(
            "question" to cleanQ,
            "answer" to cleanA,
            "category" to SecuritySanitizer.sanitizePlainText(category, 60).ifBlank { "General" },
            "status" to safeStatus,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (isCreate) {
            payload["createdAt"] = FieldValue.serverTimestamp()
        }
        try {
            if (isCreate) ref.set(payload).await() else ref.update(payload).await()
            securityRepository.logAuditAction(actorUid, "UPSERT_FAQ", ref.id, "Saved FAQ '${cleanQ.take(40)}'")
            device?.let {
                securityRepository.logAdminActivity(sessionId, it, "Support", "UPSERT_FAQ", "SUPPORT", "Saved FAQ ${ref.id}")
            }
            ref.id
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            throw e
        }
    }

    suspend fun deleteFaq(
        faqId: String,
        sessionId: String,
        device: DeviceSnapshot?
    ): Result<Unit> = runCatching {
        val actorUid = requireUserId()
        val ref = db.collection("faqs").document(faqId)
        try {
            ref.delete().await()
            securityRepository.logAuditAction(actorUid, "DELETE_FAQ", faqId, "Deleted FAQ $faqId")
            device?.let {
                securityRepository.logAdminActivity(sessionId, it, "Support", "DELETE_FAQ", "SUPPORT", "Deleted FAQ $faqId")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, ref.path)
            throw e
        }
    }

    // --- LIKE MODERATION ---

    suspend fun fetchRecentLikes(videos: List<Video>, posts: List<Post>): List<AdminLikeEntry> {
        val collected = mutableListOf<AdminLikeEntry>()
        for (vid in videos.take(15)) {
            val list = runCatching {
                db.collection("videos").document(vid.id).collection("likes").limit(15).get().await()
                    .toObjects(VideoLike::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }.getOrDefault(emptyList())
            list.forEach { like ->
                collected.add(AdminLikeEntry("video", vid.id, vid.title, like))
            }
        }
        for (post in posts.take(10)) {
            val list = runCatching {
                db.collection("posts").document(post.id).collection("likes").limit(15).get().await()
                    .toObjects(VideoLike::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }.getOrDefault(emptyList())
            list.forEach { like ->
                collected.add(AdminLikeEntry("post", post.id, post.caption.take(45), like))
            }
        }
        return collected.sortedByDescending { it.like.createdAt ?: Timestamp(0, 0) }
    }

    suspend fun removeSuspiciousLike(
        targetType: String,
        targetId: String,
        likeUserId: String,
        sessionId: String,
        device: DeviceSnapshot?
    ): Result<Unit> = runCatching {
        val actorUid = requireUserId()
        val parentCol = if (targetType == "post") "posts" else "videos"
        val parentRef = db.collection(parentCol).document(targetId)
        val likeRef = parentRef.collection("likes").document(likeUserId)
        try {
            db.runTransaction { tx ->
                val parentSnap = tx.get(parentRef)
                val likeSnap = tx.get(likeRef)
                if (likeSnap.exists()) {
                    val reaction = likeSnap.getString("reaction") ?: "like"
                    tx.delete(likeRef)
                    if (parentSnap.exists() && reaction == "like") {
                        val currentLikes = parentSnap.getLong("likesCount") ?: 0L
                        tx.update(parentRef, "likesCount", (currentLikes - 1L).coerceAtLeast(0L))
                    }
                }
            }.await()
            securityRepository.logAuditAction(actorUid, "REMOVE_FAKE_LIKE", targetId, "Removed like from $likeUserId on $targetType/$targetId")
            device?.let {
                securityRepository.logAdminActivity(sessionId, it, "Likes", "REMOVE_FAKE_LIKE", "CONTENT_MODERATION", "Removed like by $likeUserId on $targetId")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, likeRef.path)
            throw e
        }
    }

    // --- NOTIFICATION CAMPAIGNS ---

    suspend fun fetchNotificationCampaigns(): List<NotificationCampaign> = runCatching {
        db.collection("notificationCampaigns").limit(50).get().await()
            .toObjects(NotificationCampaign::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
    }.getOrDefault(emptyList())

    suspend fun recordNotificationCampaign(
        actorName: String,
        targetScope: String,
        targetUid: String?,
        type: String,
        title: String,
        body: String,
        recipientCount: Int
    ) {
        val actorUid = auth.currentUser?.uid ?: return
        val ref = db.collection("notificationCampaigns").document()
        val payload = mapOf(
            "actorUid" to actorUid,
            "actorName" to SecuritySanitizer.sanitizePlainText(actorName, 80).ifBlank { "VIEW1ON Admin" },
            "targetScope" to if (targetScope in listOf("all", "specific")) targetScope else "all",
            "targetUid" to targetUid?.trim()?.take(128),
            "type" to if (type in listOf("announcement", "new_video", "new_post", "push", "security")) type else "announcement",
            "title" to SecuritySanitizer.sanitizePlainText(title, 120),
            "body" to SecuritySanitizer.sanitizePlainText(body, 400),
            "recipientCount" to recipientCount.toLong().coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }.mapValues { it.value!! }
        runCatching { ref.set(payload).await() }
    }

    // --- REPORT ACTION ENFORCEMENT ---

    suspend fun executeReportEnforcement(
        report: Report,
        action: String,
        sessionId: String,
        device: DeviceSnapshot?
    ): Result<Unit> = runCatching {
        val actorUid = requireUserId()
        when (action) {
            "remove_content" -> {
                when (report.targetType) {
                    "video" -> db.collection("videos").document(report.targetId)
                        .update(mapOf("status" to "removed", "moderationStatus" to "blocked", "updatedAt" to FieldValue.serverTimestamp())).await()
                    "post" -> db.collection("posts").document(report.targetId)
                        .update(mapOf("status" to "removed", "updatedAt" to FieldValue.serverTimestamp())).await()
                    "comment" -> if (!report.parentVideoId.isNullOrBlank()) {
                        db.collection("videos").document(report.parentVideoId)
                            .collection("comments").document(report.targetId)
                            .update(mapOf("status" to "removed", "updatedAt" to FieldValue.serverTimestamp())).await()
                    }
                    "channel" -> db.collection("creatorChannels").document(report.targetId)
                        .update(mapOf("status" to "suspended", "updatedAt" to FieldValue.serverTimestamp())).await()
                    "user" -> if (report.targetId != AdminSecurityRepository.MAIN_OWNER_UID) {
                        db.collection("users").document(report.targetId)
                            .update(mapOf("accountStatus" to "blocked", "updatedAt" to FieldValue.serverTimestamp())).await()
                    }
                }
            }
            "block_user" -> {
                val resolvedUid = when (report.targetType) {
                    "user", "channel" -> report.targetId
                    "video" -> runCatching {
                        db.collection("videos").document(report.targetId).get().await().getString("ownerUid")
                    }.getOrNull()
                    "post" -> runCatching {
                        db.collection("posts").document(report.targetId).get().await().getString("ownerUid")
                    }.getOrNull()
                    else -> null
                }
                if (!resolvedUid.isNullOrBlank() && resolvedUid != AdminSecurityRepository.MAIN_OWNER_UID) {
                    db.collection("users").document(resolvedUid)
                        .update(mapOf("accountStatus" to "blocked", "updatedAt" to FieldValue.serverTimestamp())).await()
                }
            }
        }
        db.collection("reports").document(report.id)
            .update(mapOf("status" to "action_taken", "updatedAt" to FieldValue.serverTimestamp())).await()
        securityRepository.logAuditAction(actorUid, "REPORT_ENFORCE_$action", report.id, "Executed $action on ${report.targetType}/${report.targetId}")
        device?.let {
            securityRepository.logAdminActivity(sessionId, it, "Reports", "REPORT_$action", "REPORT", "Enforced $action on report ${report.id}")
        }
    }

    // --- DATABASE BACKUP & RESTORE (Cloud Firestore + RTDB JSON Snapshot) ---

    fun buildJsonBackup(snapshot: AdminDashboardSnapshot, settings: PlatformSetting): String {
        val root = JSONObject()
        root.put("platform", "VIEW1ON Android (Cloud Firestore + Realtime Database)")
        root.put("exportedAtEpochMs", System.currentTimeMillis())

        val summaryObj = JSONObject().apply {
            put("totalUsers", snapshot.analyticsSummary.totalUsers)
            put("totalVideos", snapshot.analyticsSummary.totalVideos)
            put("totalPosts", snapshot.analyticsSummary.totalPosts)
            put("totalComments", snapshot.analyticsSummary.totalComments)
            put("totalViews", snapshot.analyticsSummary.totalViews)
            put("totalLikes", snapshot.analyticsSummary.totalLikes)
            put("openReports", snapshot.analyticsSummary.openReports)
        }
        root.put("collectionMetrics", summaryObj)

        val settingsObj = JSONObject().apply {
            put("appName", settings.appName)
            put("appDescription", settings.appDescription)
            put("contactEmail", settings.contactEmail ?: "")
            put("maintenanceMode", settings.maintenanceMode)
            put("registrationEnabled", settings.registrationEnabled)
            put("uploadsEnabled", settings.uploadsEnabled)
            put("monetizationEnabled", settings.monetizationEnabled)
            put("minSubscribersForMonetization", settings.minSubscribersForMonetization)
            put("minViewsForMonetization", settings.minViewsForMonetization)
            put("maxVideoSizeMb", settings.maxVideoSizeMb)
            put("maxVideoDurationSeconds", settings.maxVideoDurationSeconds)
            put("defaultUserRole", settings.defaultUserRole)
            put("adRevenueCents", settings.adRevenueCents)
        }
        root.put("platformSettings", settingsObj)

        val categoriesArr = JSONArray()
        snapshot.categories.forEach { c ->
            categoriesArr.put(JSONObject().apply {
                put("id", c.id)
                put("name", c.name)
                put("description", c.description ?: "")
                put("imageUrl", c.imageUrl ?: "")
                put("status", c.status)
            })
        }
        root.put("categories", categoriesArr)

        val faqsArr = JSONArray()
        snapshot.faqs.forEach { f ->
            faqsArr.put(JSONObject().apply {
                put("id", f.id)
                put("question", f.question)
                put("answer", f.answer)
                put("category", f.category)
                put("status", f.status)
            })
        }
        root.put("faqs", faqsArr)

        val usersArr = JSONArray()
        snapshot.users.forEach { u ->
            usersArr.put(JSONObject().apply {
                put("userId", u.userId)
                put("displayName", u.displayName)
                put("username", u.username)
                put("role", u.role)
                put("accountStatus", u.accountStatus)
            })
        }
        root.put("usersMetadata", usersArr)

        val videosArr = JSONArray()
        snapshot.videos.forEach { v ->
            videosArr.put(JSONObject().apply {
                put("id", v.id)
                put("ownerUid", v.ownerUid)
                put("title", v.title)
                put("category", v.category)
                put("viewsCount", v.viewsCount)
                put("likesCount", v.likesCount)
                put("status", v.status)
            })
        }
        root.put("videosMetadata", videosArr)

        return root.toString(2)
    }

    suspend fun restoreFromBackupJson(
        rawJson: String,
        adminAccess: AdminAccessStatus,
        sessionId: String,
        device: DeviceSnapshot?
    ): Result<String> = runCatching {
        val actorUid = requireUserId()
        val root = JSONObject(rawJson.trim())
        var restoredCategories = 0
        var restoredFaqs = 0

        root.optJSONArray("categories")?.let { arr ->
            for (i in 0 until arr.length().coerceAtMost(30)) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                if (name.isNotEmpty()) {
                    upsertCategory(
                        categoryId = obj.optString("id").takeIf { it.isNotBlank() },
                        name = name,
                        description = obj.optString("description").ifBlank { null },
                        imageUrl = obj.optString("imageUrl").ifBlank { null },
                        status = obj.optString("status", "active"),
                        sessionId = sessionId,
                        device = null
                    )
                    restoredCategories++
                }
            }
        }

        root.optJSONArray("faqs")?.let { arr ->
            for (i in 0 until arr.length().coerceAtMost(30)) {
                val obj = arr.optJSONObject(i) ?: continue
                val q = obj.optString("question").trim()
                val a = obj.optString("answer").trim()
                if (q.length >= 2 && a.length >= 2) {
                    upsertFaq(
                        faqId = obj.optString("id").takeIf { it.isNotBlank() },
                        question = q,
                        answer = a,
                        category = obj.optString("category", "General"),
                        status = obj.optString("status", "active"),
                        sessionId = sessionId,
                        device = null
                    )
                    restoredFaqs++
                }
            }
        }

        if (adminAccess.isMainOwner && root.has("platformSettings")) {
            val s = root.getJSONObject("platformSettings")
            val cleanAppName = SecuritySanitizer.sanitizePlainText(s.optString("appName", "VIEW1ON"), 60)
                .ifBlank { "VIEW1ON" }
            val cleanAppDescription = SecuritySanitizer.sanitizePlainText(
                s.optString("appDescription", "Creator platform"),
                500
            ).ifBlank { "Creator platform" }
            val minSubs = s.optLong("minSubscribersForMonetization", 1L).coerceAtLeast(0L)
            val minViews = s.optLong("minViewsForMonetization", 5L).coerceAtLeast(0L)
            db.collection("settings").document("global").set(
                mapOf(
                    "appName" to cleanAppName,
                    "appDescription" to cleanAppDescription,
                    "maintenanceMode" to s.optBoolean("maintenanceMode", false),
                    "registrationEnabled" to s.optBoolean("registrationEnabled", true),
                    "uploadsEnabled" to s.optBoolean("uploadsEnabled", true),
                    "monetizationEnabled" to s.optBoolean("monetizationEnabled", true),
                    "minSubscribersForMonetization" to minSubs,
                    "minViewsForMonetization" to minViews,
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                com.google.firebase.firestore.SetOptions.merge()
            ).await()
        }

        securityRepository.logAuditAction(actorUid, "RESTORE_BACKUP", "firestore", "Restored $restoredCategories categories, $restoredFaqs FAQs")
        device?.let {
            securityRepository.logAdminActivity(sessionId, it, "Database", "RESTORE_BACKUP", "ANALYTICS", "Restored $restoredCategories categories, $restoredFaqs FAQs")
        }
        "Restored $restoredCategories category(s) and $restoredFaqs FAQ(s)."
    }
}
