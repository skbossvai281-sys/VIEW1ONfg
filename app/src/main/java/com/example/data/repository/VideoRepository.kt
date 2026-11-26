package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.Comment
import com.example.data.model.EngagementWatchPolicy
import com.example.data.model.Video
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.data.security.SecuritySanitizer
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.ServerValue
import com.google.firebase.database.database
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class VideoRepository(
    private val db: FirebaseFirestore,
    private val rtdbRoot: DatabaseReference? = null
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        rtdbRoot = defaultRtdb()
    )

    companion object {
        fun defaultRtdb(): DatabaseReference? = try {
            Firebase.database.reference
        } catch (_: Throwable) {
            null
        }

        fun rankRelatedVideos(
            currentVideo: Video,
            candidates: List<Video>,
            limit: Int = 12
        ): List<Video> {
            val currentCategory = currentVideo.category.trim().lowercase()
            val currentTags = currentVideo.tags
                .map { it.trim().removePrefix("#").lowercase() }
                .filter { it.isNotEmpty() }
                .toSet()

            return candidates
                .asSequence()
                .filter { it.id != currentVideo.id && it.isReadyForPublicFeed }
                .distinctBy { it.id }
                .sortedWith(
                    compareByDescending<Video> { candidate ->
                        var score = 0
                        if (currentCategory.isNotEmpty() &&
                            candidate.category.trim().lowercase() == currentCategory
                        ) {
                            score += 50
                        }
                        if (currentTags.isNotEmpty() && candidate.tags.isNotEmpty()) {
                            val candidateTags = candidate.tags
                                .map { it.trim().removePrefix("#").lowercase() }
                                .filter { it.isNotEmpty() }
                                .toSet()
                            score += candidateTags.intersect(currentTags).size * 20
                        }
                        if (candidate.ownerUid.isNotBlank() && candidate.ownerUid == currentVideo.ownerUid) {
                            score += 10
                        }
                        score + (candidate.resolvedViewsCount / 1000L).coerceAtMost(10L).toInt()
                    }.thenByDescending { it.createdAt?.seconds ?: 0L }
                )
                .take(limit.coerceAtLeast(1))
                .toList()
        }
    }

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in before accessing VIEW1ON videos.")
    }

    private fun mirrorRtdb(block: (DatabaseReference) -> Unit) {
        val root = rtdbRoot ?: return
        runCatching { block(root) }
    }

    fun observePublicVideos(limit: Long = 50L): Flow<List<Video>> = flow {
        val uid = requireUserId()
        val path = "videos"
        emitAll(
            db.collection(path)
                .whereEqualTo("visibility", "public")
                .whereEqualTo("status", "active")
                .limit(limit)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Video::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                        .filter { it.isReadyForPublicFeed }
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeShortsFeed(limit: Long = 40L): Flow<List<Video>> =
        observePublicVideos(limit).map { videos ->
            videos.filter { it.isShort }
        }

    fun observeChannelVideos(ownerUid: String): Flow<List<Video>> = flow {
        val uid = requireUserId()
        val path = "videos"
        val baseQuery: Query = if (ownerUid == uid) {
            db.collection(path)
                .whereEqualTo("ownerUid", ownerUid)
                .whereEqualTo("status", "active")
        } else {
            db.collection(path)
                .whereEqualTo("ownerUid", ownerUid)
                .whereEqualTo("visibility", "public")
                .whereEqualTo("status", "active")
        }
        emitAll(
            baseQuery.snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Video::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                        .filter { ownerUid == uid || it.isReadyForPublicFeed }
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeVideoById(videoId: String): Flow<Video?> = flow {
        val uid = requireUserId()
        val docRef = db.collection("videos").document(videoId)
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        Video::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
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

    suspend fun getVideoById(videoId: String): Result<Video?> = runCatching {
        requireUserId()
        val docRef = db.collection("videos").document(videoId)
        try {
            docRef.get().await().toObject(
                Video::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docRef.path)
            throw e
        }
    }

    suspend fun publishVideo(video: Video): Result<String> = runCatching {
        val uid = requireUserId()
        val cleanTitle = SecuritySanitizer.sanitizePlainText(video.title, 120)
        val cleanDescription = video.description?.let { SecuritySanitizer.sanitizePlainText(it, 2000).ifBlank { null } }
        require(cleanTitle.isNotEmpty()) { "Video title is required." }
        val videoUrlCheck = SecuritySanitizer.validateSafeHttpsUrl(video.videoUrl)
        require(videoUrlCheck.isValid) { videoUrlCheck.reason ?: "Valid HTTPS video URL is required." }
        val thumb = video.thumbnailUrl?.trim()?.ifBlank { null }
        if (thumb != null) {
            val thumbCheck = SecuritySanitizer.validateSafeHttpsUrl(thumb)
            require(thumbCheck.isValid) { thumbCheck.reason ?: "Valid HTTPS thumbnail URL is required." }
            require(thumb != video.videoUrl.trim()) { "Video URL must point to a playable video stream, not a thumbnail image." }
        }
        val optUrl = video.optimizedVideoUrl?.trim()?.ifBlank { null }
        if (optUrl != null) {
            val optCheck = SecuritySanitizer.validateSafeHttpsUrl(optUrl)
            require(optCheck.isValid) { optCheck.reason ?: "Optimized video URL must be a valid HTTPS URL." }
        }
        val hls = video.hlsUrl?.trim()?.ifBlank { null }
        if (hls != null) {
            val hlsCheck = SecuritySanitizer.validateSafeHttpsUrl(hls)
            require(hlsCheck.isValid) { hlsCheck.reason ?: "HLS stream URL must be a valid HTTPS URL." }
        }
        val cleanCreatorName = SecuritySanitizer.sanitizePlainText(video.creatorName, 80).ifBlank { "VIEW1ON Creator" }
        val cleanCategory = SecuritySanitizer.sanitizePlainText(video.category, 40).ifBlank { "General" }
        val safeVisibility = if (video.visibility in listOf("public", "private", "unlisted")) video.visibility else "public"
        val docRef = db.collection("videos").document()
        val channelRef = db.collection("creatorChannels").document(uid)
        val sanitizedVideo = video.copy(
            videoId = docRef.id,
            userId = uid,
            uid = uid,
            ownerUid = uid,
            creatorName = cleanCreatorName,
            title = cleanTitle,
            description = cleanDescription,
            caption = video.caption?.let { SecuritySanitizer.sanitizePlainText(it, 2000).ifBlank { null } } ?: cleanDescription,
            videoUrl = video.videoUrl.trim(),
            optimizedVideoUrl = optUrl,
            hlsUrl = hls,
            thumbnailUrl = thumb,
            category = cleanCategory,
            visibility = safeVisibility,
            duration = video.durationSeconds,
            likes = 0L,
            likesCount = 0L,
            dislikesCount = 0L,
            commentsCount = 0L,
            sharesCount = 0L,
            views = 0L,
            viewsCount = 0L,
            processingStatus = video.processingStatus.ifBlank { "ready" },
            status = "active"
        )
        val payload = sanitizedVideo.toCreateMap()

        try {
            ensureOwnerUserDocExists(uid)
            runCatching {
                commitPublishVideoTransaction(docRef, channelRef, payload)
            }.recoverCatching { err ->
                val fex = generateSequence(err) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fex?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    android.util.Log.w(
                        "NOVA-Publish",
                        "Extended video fields denied by server rules; retrying with core schema. Deploy firestore.rules to enable all streaming fields."
                    )
                    commitPublishVideoTransaction(docRef, channelRef, sanitizedVideo.toLegacyCompatibleCreateMap())
                } else {
                    throw err
                }
            }.getOrThrow()

            mirrorRtdb { root ->
                val rtdbPayload = mapOf(
                    "videoId" to docRef.id,
                    "userId" to uid,
                    "ownerUid" to uid,
                    "creatorName" to sanitizedVideo.creatorName,
                    "title" to sanitizedVideo.title,
                    "description" to (sanitizedVideo.description ?: ""),
                    "videoUrl" to sanitizedVideo.videoUrl,
                    "optimizedVideoUrl" to (sanitizedVideo.optimizedVideoUrl ?: sanitizedVideo.videoUrl),
                    "thumbnailUrl" to (sanitizedVideo.thumbnailUrl ?: ""),
                    "category" to sanitizedVideo.category,
                    "visibility" to sanitizedVideo.visibility,
                    "isShort" to sanitizedVideo.isShort,
                    "durationSeconds" to sanitizedVideo.durationSeconds,
                    "likesCount" to 0L,
                    "dislikesCount" to 0L,
                    "commentsCount" to 0L,
                    "sharesCount" to 0L,
                    "viewsCount" to 0L,
                    "status" to "active",
                    "uploadedAt" to ServerValue.TIMESTAMP
                )
                root.child("videos").child(docRef.id).setValue(rtdbPayload)
            }
            docRef.id
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            throw e
        }
    }

    private suspend fun commitPublishVideoTransaction(
        docRef: com.google.firebase.firestore.DocumentReference,
        channelRef: com.google.firebase.firestore.DocumentReference,
        payload: Map<String, Any>
    ) {
        db.runTransaction { tx ->
            val channelSnap = tx.get(channelRef)
            tx.set(docRef, payload)
            if (channelSnap.exists()) {
                tx.update(
                    channelRef,
                    mapOf(
                        "videoCount" to FieldValue.increment(1L),
                        "totalVideos" to FieldValue.increment(1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
        }.await()
    }

    private suspend fun ensureOwnerUserDocExists(uid: String) {
        val currentUser = auth.currentUser ?: return
        val userRef = db.collection("users").document(uid)
        val channelRef = db.collection("creatorChannels").document(uid)
        val userExists = runCatching { userRef.get().await().exists() }.getOrDefault(false)
        if (userExists) return
        val channelExists = runCatching { channelRef.get().await().exists() }.getOrDefault(false)
        if (channelExists) return
        val displayName = currentUser.displayName?.takeIf { it.isNotBlank() } ?: "VIEW1ON Creator"
        val rawHandle = displayName.lowercase().replace(Regex("[^a-z0-9]"), "").ifBlank { "creator" }
        val userPayload = mapOf(
            "userId" to uid,
            "email" to currentUser.email,
            "displayName" to displayName.take(80),
            "username" to rawHandle.take(30).padEnd(3, '1'),
            "photoUrl" to currentUser.photoUrl?.toString(),
            "bio" to "Sharing stories on VIEW1ON.",
            "role" to "user",
            "accountStatus" to "active",
            "recentSearches" to emptyList<String>(),
            "savedVideoIds" to emptyList<String>(),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }.mapValues { it.value!! }
        runCatching { userRef.set(userPayload).await() }
    }

    suspend fun updateVideoDetails(
        videoId: String,
        title: String,
        description: String,
        category: String,
        visibility: String
    ): Result<Unit> = runCatching {
        requireUserId()
        val cleanTitle = SecuritySanitizer.sanitizePlainText(title, 120)
        require(cleanTitle.isNotEmpty()) { "Video title is required." }
        val cleanDescription = SecuritySanitizer.sanitizePlainText(description, 2000)
        val cleanCategory = SecuritySanitizer.sanitizePlainText(category, 40).ifBlank { "General" }
        val safeVisibility = if (visibility in listOf("public", "private", "unlisted")) visibility else "public"
        val docRef = db.collection("videos").document(videoId)
        try {
            docRef.update(
                mapOf(
                    "title" to cleanTitle,
                    "description" to cleanDescription,
                    "category" to cleanCategory,
                    "visibility" to safeVisibility,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            mirrorRtdb { root ->
                root.child("videos").child(videoId).updateChildren(
                    mapOf(
                        "title" to cleanTitle,
                        "description" to cleanDescription,
                        "category" to cleanCategory,
                        "visibility" to safeVisibility,
                        "updatedAt" to ServerValue.TIMESTAMP
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            throw e
        }
    }

    suspend fun deleteVideo(videoId: String, ownerUid: String): Result<Unit> = runCatching {
        requireUserId()
        val docRef = db.collection("videos").document(videoId)
        val channelRef = db.collection("creatorChannels").document(ownerUid)
        try {
            db.runTransaction { tx ->
                val videoSnap = tx.get(docRef)
                val channelSnap = tx.get(channelRef)
                if (!videoSnap.exists()) return@runTransaction
                val currentCount = (channelSnap.getLong("videoCount") ?: 0L).coerceAtLeast(0L)
                val nextCount = (currentCount - 1L).coerceAtLeast(0L)
                tx.delete(docRef)
                if (channelSnap.exists()) {
                    tx.update(
                        channelRef,
                        mapOf(
                            "videoCount" to nextCount,
                            "totalVideos" to nextCount,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }.await()
            mirrorRtdb { root ->
                root.child("videos").child(videoId).removeValue()
                root.child("videoViews").child(videoId).removeValue()
                root.child("videoLikes").child(videoId).removeValue()
                root.child("videoComments").child(videoId).removeValue()
                root.child("videoShares").child(videoId).removeValue()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            throw e
        }
    }

    /**
     * Records a 100% original verified view ONLY if:
     * 1. Viewer is signed in and is NOT the video owner.
     * 2. Active playback watchDurationMs meets EngagementWatchPolicy minimum threshold.
     * 3. This viewer UID has NEVER counted a view on this video before (deduped atomically at videos/{videoId}/views/{uid}).
     * Returns true if a new verified view was recorded, false if ineligible or already counted.
     */
    suspend fun recordVerifiedView(
        videoId: String,
        ownerUid: String,
        watchDurationMs: Long,
        videoDurationMs: Long,
        isShort: Boolean = false
    ): Result<Boolean> = runCatching {
        val uid = requireUserId()
        if (!EngagementWatchPolicy.isEligibleForOriginalView(
                viewerUid = uid,
                ownerUid = ownerUid,
                accumulatedActivePlaybackMs = watchDurationMs,
                videoDurationMs = videoDurationMs,
                isShort = isShort
            )
        ) {
            return@runCatching false
        }

        val videoRef = db.collection("videos").document(videoId)
        val viewRef = videoRef.collection("views").document(uid)
        val channelRef = db.collection("creatorChannels").document(ownerUid)

        try {
            val recorded = db.runTransaction { tx ->
                val existingView = tx.get(viewRef)
                if (existingView.exists()) {
                    return@runTransaction false
                }
                val videoSnap = tx.get(videoRef)
                if (!videoSnap.exists() ||
                    videoSnap.getString("status") != "active" ||
                    videoSnap.getString("ownerUid") == uid
                ) {
                    return@runTransaction false
                }
                val channelSnap = tx.get(channelRef)
                val currentViews = videoSnap.getLong("viewsCount") ?: 0L

                val viewPayload = mapOf(
                    "videoId" to videoId,
                    "viewerUid" to uid,
                    "ownerUid" to (videoSnap.getString("ownerUid") ?: ownerUid),
                    "watchDurationMs" to watchDurationMs,
                    "videoDurationMs" to videoDurationMs.coerceAtLeast(0L),
                    "createdAt" to FieldValue.serverTimestamp()
                )
                tx.set(viewRef, viewPayload)
                tx.update(
                    videoRef,
                    mapOf(
                        "viewsCount" to currentViews + 1L,
                        "views" to currentViews + 1L
                    )
                )
                if (channelSnap.exists()) {
                    val currentTotal = channelSnap.getLong("totalViews") ?: 0L
                    tx.update(channelRef, "totalViews", currentTotal + 1L)
                }
                true
            }.await()

            if (recorded) {
                mirrorRtdb { root ->
                    root.child("videoViews").child(videoId).child(uid).setValue(
                        mapOf(
                            "videoId" to videoId,
                            "viewerUid" to uid,
                            "ownerUid" to ownerUid,
                            "watchDurationMs" to watchDurationMs,
                            "createdAt" to ServerValue.TIMESTAMP
                        )
                    )
                    root.child("videos").child(videoId).child("viewsCount")
                        .setValue(ServerValue.increment(1))
                }
            }
            recorded
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, viewRef.path)
            throw e
        }
    }

    fun observeUserReaction(videoId: String): Flow<String?> = flow {
        val uid = requireUserId()
        val docRef = db.collection("videos").document(videoId)
            .collection("likes").document(uid)
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) snapshot.getString("reaction") else null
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

    suspend fun toggleReaction(videoId: String, targetReaction: String): Result<String?> = runCatching {
        val uid = requireUserId()
        require(targetReaction == "like" || targetReaction == "dislike")
        val videoRef = db.collection("videos").document(videoId)
        val likeRef = videoRef.collection("likes").document(uid)

        try {
            var finalLikesCount = 0L
            var finalDislikesCount = 0L
            val resultReaction = db.runTransaction { tx ->
                val existingLike = tx.get(likeRef)
                val existingReaction = if (existingLike.exists()) existingLike.getString("reaction") else null
                val videoSnap = tx.get(videoRef)
                val currentLikes = videoSnap.getLong("likesCount") ?: 0L
                val currentDislikes = videoSnap.getLong("dislikesCount") ?: 0L

                when (existingReaction) {
                    targetReaction -> {
                        tx.delete(likeRef)
                        if (targetReaction == "like") {
                            finalLikesCount = (currentLikes - 1L).coerceAtLeast(0L)
                            finalDislikesCount = currentDislikes
                            tx.update(
                                videoRef,
                                mapOf(
                                    "likesCount" to finalLikesCount,
                                    "likes" to finalLikesCount
                                )
                            )
                        } else {
                            finalLikesCount = currentLikes
                            finalDislikesCount = (currentDislikes - 1L).coerceAtLeast(0L)
                            tx.update(videoRef, "dislikesCount", finalDislikesCount)
                        }
                        null
                    }
                    null -> {
                        tx.set(
                            likeRef,
                            mapOf(
                                "videoId" to videoId,
                                "userId" to uid,
                                "reaction" to targetReaction,
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                        )
                        if (targetReaction == "like") {
                            finalLikesCount = currentLikes + 1L
                            finalDislikesCount = currentDislikes
                            tx.update(
                                videoRef,
                                mapOf(
                                    "likesCount" to finalLikesCount,
                                    "likes" to finalLikesCount
                                )
                            )
                        } else {
                            finalLikesCount = currentLikes
                            finalDislikesCount = currentDislikes + 1L
                            tx.update(videoRef, "dislikesCount", finalDislikesCount)
                        }
                        targetReaction
                    }
                    else -> {
                        tx.set(
                            likeRef,
                            mapOf(
                                "videoId" to videoId,
                                "userId" to uid,
                                "reaction" to targetReaction,
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                        )
                        if (targetReaction == "like") {
                            finalLikesCount = currentLikes + 1L
                            finalDislikesCount = (currentDislikes - 1L).coerceAtLeast(0L)
                        } else {
                            finalLikesCount = (currentLikes - 1L).coerceAtLeast(0L)
                            finalDislikesCount = currentDislikes + 1L
                        }
                        tx.update(
                            videoRef,
                            mapOf(
                                "likesCount" to finalLikesCount,
                                "likes" to finalLikesCount,
                                "dislikesCount" to finalDislikesCount
                            )
                        )
                        targetReaction
                    }
                }
            }.await()

            mirrorRtdb { root ->
                val likeNode = root.child("videoLikes").child(videoId).child(uid)
                if (resultReaction == null) {
                    likeNode.removeValue()
                } else {
                    likeNode.setValue(
                        mapOf(
                            "videoId" to videoId,
                            "userId" to uid,
                            "reaction" to resultReaction,
                            "createdAt" to ServerValue.TIMESTAMP
                        )
                    )
                }
                root.child("videos").child(videoId).updateChildren(
                    mapOf(
                        "likesCount" to finalLikesCount,
                        "dislikesCount" to finalDislikesCount
                    )
                )
            }
            resultReaction
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, likeRef.path)
            throw e
        }
    }

    /**
     * Records a 100% authentic verified share atomically per (videoId, uid).
     * Repeated taps of the Share button by the same user do NOT inflate sharesCount.
     * Returns true if a unique share was recorded, false if already counted.
     */
    suspend fun recordVerifiedShare(
        videoId: String,
        shareChannel: String = "system_share"
    ): Result<Boolean> = runCatching {
        val uid = requireUserId()
        val videoRef = db.collection("videos").document(videoId)
        val shareRef = videoRef.collection("shares").document(uid)
        val safeChannel = shareChannel.trim().ifBlank { "system_share" }.take(40)

        try {
            val recorded = db.runTransaction { tx ->
                val existingShare = tx.get(shareRef)
                if (existingShare.exists()) {
                    return@runTransaction false
                }
                val videoSnap = tx.get(videoRef)
                if (!videoSnap.exists() || videoSnap.getString("status") != "active") {
                    return@runTransaction false
                }
                val currentShares = videoSnap.getLong("sharesCount") ?: 0L
                tx.set(
                    shareRef,
                    mapOf(
                        "videoId" to videoId,
                        "userId" to uid,
                        "shareChannel" to safeChannel,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.update(videoRef, "sharesCount", currentShares + 1L)
                true
            }.await()

            if (recorded) {
                mirrorRtdb { root ->
                    root.child("videoShares").child(videoId).child(uid).setValue(
                        mapOf(
                            "videoId" to videoId,
                            "userId" to uid,
                            "shareChannel" to safeChannel,
                            "createdAt" to ServerValue.TIMESTAMP
                        )
                    )
                    root.child("videos").child(videoId).child("sharesCount")
                        .setValue(ServerValue.increment(1))
                }
            }
            recorded
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, shareRef.path)
            throw e
        }
    }

    fun observeComments(videoId: String): Flow<List<Comment>> = flow {
        val uid = requireUserId()
        val path = "videos/$videoId/comments"
        emitAll(
            db.collection("videos").document(videoId)
                .collection("comments")
                .whereEqualTo("status", "active")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Comment::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun addComment(
        videoId: String,
        authorName: String,
        authorAvatarUrl: String?,
        text: String,
        parentCommentId: String? = null
    ): Result<String> = runCatching {
        val uid = requireUserId()
        val cleanText = SecuritySanitizer.sanitizePlainText(text, 1000)
        require(cleanText.isNotEmpty()) { "Comment cannot be empty" }
        val cleanAuthorName = SecuritySanitizer.sanitizePlainText(authorName, 80).ifBlank { "VIEW1ON User" }
        val cleanAvatar = authorAvatarUrl?.trim()?.takeIf { it.isNotBlank() }?.take(500)
        if (cleanAvatar != null) {
            val check = SecuritySanitizer.validateSafeHttpsUrl(cleanAvatar)
            require(check.isValid) { check.reason ?: "Invalid HTTPS avatar URL." }
        }
        val videoRef = db.collection("videos").document(videoId)
        val commentRef = videoRef.collection("comments").document()

        val payload = mapOf(
            "videoId" to videoId,
            "authorUid" to uid,
            "authorName" to cleanAuthorName,
            "authorAvatarUrl" to cleanAvatar,
            "text" to cleanText,
            "parentCommentId" to parentCommentId?.trim()?.take(128)?.ifBlank { null },
            "edited" to false,
            "status" to "active",
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }.mapValues { it.value!! }

        try {
            db.runBatch { batch ->
                batch.set(commentRef, payload)
                batch.update(videoRef, "commentsCount", FieldValue.increment(1L))
            }.await()

            mirrorRtdb { root ->
                root.child("videoComments").child(videoId).child(commentRef.id).setValue(
                    mapOf(
                        "commentId" to commentRef.id,
                        "videoId" to videoId,
                        "authorUid" to uid,
                        "authorName" to cleanAuthorName,
                        "authorAvatarUrl" to (cleanAvatar ?: ""),
                        "text" to cleanText,
                        "parentCommentId" to (parentCommentId?.trim()?.take(128) ?: ""),
                        "edited" to false,
                        "status" to "active",
                        "createdAt" to ServerValue.TIMESTAMP,
                        "updatedAt" to ServerValue.TIMESTAMP
                    )
                )
                root.child("videos").child(videoId).child("commentsCount")
                    .setValue(ServerValue.increment(1))
            }
            commentRef.id
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, commentRef.path)
            throw e
        }
    }

    suspend fun updateComment(
        videoId: String,
        commentId: String,
        newText: String
    ): Result<Unit> = runCatching {
        val uid = requireUserId()
        val cleanText = SecuritySanitizer.sanitizePlainText(newText, 1000)
        require(cleanText.isNotEmpty()) { "Edited comment cannot be empty" }
        val commentRef = db.collection("videos").document(videoId)
            .collection("comments").document(commentId)

        try {
            db.runTransaction { tx ->
                val snap = tx.get(commentRef)
                if (!snap.exists()) {
                    throw IllegalStateException("Comment no longer exists.")
                }
                if (snap.getString("authorUid") != uid) {
                    throw SecurityException("You can only edit your own comments.")
                }
                tx.update(
                    commentRef,
                    mapOf(
                        "text" to cleanText,
                        "edited" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()

            mirrorRtdb { root ->
                root.child("videoComments").child(videoId).child(commentId).updateChildren(
                    mapOf(
                        "text" to cleanText,
                        "edited" to true,
                        "updatedAt" to ServerValue.TIMESTAMP
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, commentRef.path)
            throw e
        }
    }

    suspend fun deleteComment(videoId: String, commentId: String): Result<Unit> = runCatching {
        requireUserId()
        val videoRef = db.collection("videos").document(videoId)
        val commentRef = videoRef.collection("comments").document(commentId)
        try {
            db.runTransaction { tx ->
                val commentSnap = tx.get(commentRef)
                if (!commentSnap.exists()) return@runTransaction
                val videoSnap = tx.get(videoRef)
                val currentComments = videoSnap.getLong("commentsCount") ?: 0L
                tx.delete(commentRef)
                if (videoSnap.exists()) {
                    tx.update(videoRef, "commentsCount", (currentComments - 1L).coerceAtLeast(0L))
                }
            }.await()

            mirrorRtdb { root ->
                root.child("videoComments").child(videoId).child(commentId).removeValue()
                root.child("videos").child(videoId).child("commentsCount")
                    .setValue(ServerValue.increment(-1))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, commentRef.path)
            throw e
        }
    }
}
