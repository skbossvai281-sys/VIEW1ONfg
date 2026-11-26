package com.example.data.repository

import com.example.data.model.Comment
import com.example.data.model.Post
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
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

class ChannelInteractionRepository(
    private val db: FirebaseFirestore
) {
    private val auth = Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in.")
    }

    fun observePublicPosts(limit: Long = 50L): Flow<List<Post>> = flow {
        val currentUid = requireUserId()
        val path = "posts"
        emitAll(
            db.collection(path)
                .whereEqualTo("status", "active")
                .limit(limit)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Post::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == currentUid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeChannelPosts(channelUid: String): Flow<List<Post>> = flow {
        val currentUid = requireUserId()
        val path = "posts"
        emitAll(
            db.collection(path)
                .whereEqualTo("ownerUid", channelUid)
                .whereEqualTo("status", "active")
                .limit(80)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Post::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == currentUid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createChannelPost(
        caption: String,
        imageUrl: String?,
        category: String,
        authorName: String,
        authorAvatarUrl: String?,
        publicUserId: String? = null,
        hashtags: List<String> = emptyList(),
        mediaType: String = if (imageUrl.isNullOrBlank()) "text" else "image",
        fileSizeBytes: Long? = null,
        mimeType: String? = null
    ): Result<String> = runCatching {
        val uid = requireUserId()
        val cleanCaption = SecuritySanitizer.sanitizePlainText(caption, 2000)
        require(cleanCaption.isNotEmpty()) { "Post caption cannot be empty." }
        val cleanImage = imageUrl?.trim()?.takeIf { it.isNotEmpty() }?.take(1000)
        if (cleanImage != null) {
            val imgCheck = SecuritySanitizer.validateSafeHttpsUrl(cleanImage)
            require(imgCheck.isValid) { imgCheck.reason ?: "Invalid HTTPS post image URL." }
        }
        val cleanAvatar = authorAvatarUrl?.trim()?.takeIf { it.isNotEmpty() }?.take(500)
        if (cleanAvatar != null) {
            val avatarCheck = SecuritySanitizer.validateSafeHttpsUrl(cleanAvatar)
            require(avatarCheck.isValid) { avatarCheck.reason ?: "Invalid HTTPS avatar URL." }
        }
        val cleanHashtags = hashtags.map { SecuritySanitizer.sanitizePlainText(it, 30).trimStart('#') }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(20)
        val docRef = db.collection("posts").document()
        val payload = mapOf(
            "ownerUid" to uid,
            "publicUserId" to publicUserId?.let { SecuritySanitizer.sanitizePlainText(it, 60).ifBlank { null } },
            "authorName" to SecuritySanitizer.sanitizePlainText(authorName, 80).ifBlank { "VIEW1ON Creator" },
            "authorAvatarUrl" to cleanAvatar,
            "caption" to cleanCaption,
            "imageUrl" to cleanImage,
            "hashtags" to cleanHashtags,
            "mediaType" to mediaType,
            "fileSizeBytes" to fileSizeBytes,
            "mimeType" to mimeType?.trim()?.take(100)?.ifBlank { null },
            "category" to SecuritySanitizer.sanitizePlainText(category, 40).ifBlank { "General" },
            "likesCount" to 0L,
            "commentsCount" to 0L,
            "sharesCount" to 0L,
            "featured" to false,
            "status" to "active",
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }.mapValues { it.value!! }

        try {
            docRef.set(payload).await()
            docRef.id
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            throw e
        }
    }

    suspend fun deleteChannelPost(postId: String): Result<Unit> = runCatching {
        requireUserId()
        val docRef = db.collection("posts").document(postId)
        try {
            docRef.delete().await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            throw e
        }
    }

    fun observeIsPostLiked(postId: String): Flow<Boolean> = flow {
        val uid = requireUserId()
        val likeRef = db.collection("posts").document(postId).collection("likes").document(uid)
        emitAll(
            likeRef.snapshots()
                .map { it.exists() && it.getString("reaction") == "like" }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, likeRef.path)
                    }
                    throw error
                }
        )
    }

    suspend fun togglePostLike(postId: String): Result<Boolean> = runCatching {
        val uid = requireUserId()
        val postRef = db.collection("posts").document(postId)
        val likeRef = postRef.collection("likes").document(uid)
        try {
            db.runTransaction { tx ->
                val postSnap = tx.get(postRef)
                val likeSnap = tx.get(likeRef)
                check(postSnap.exists()) { "Post is no longer available." }
                val currentLikes = (postSnap.getLong("likesCount") ?: 0L).coerceAtLeast(0L)
                if (likeSnap.exists() && likeSnap.getString("reaction") == "like") {
                    tx.delete(likeRef)
                    tx.update(postRef, "likesCount", (currentLikes - 1L).coerceAtLeast(0L))
                    false
                } else {
                    tx.set(
                        likeRef,
                        mapOf(
                            "videoId" to postId,
                            "userId" to uid,
                            "reaction" to "like",
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                    tx.update(postRef, "likesCount", currentLikes + 1L)
                    true
                }
            }.await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, likeRef.path)
            throw e
        }
    }

    fun observePostComments(postId: String): Flow<List<Comment>> = flow {
        val uid = requireUserId()
        val path = "posts/$postId/comments"
        emitAll(
            db.collection("posts").document(postId).collection("comments")
                .whereEqualTo("status", "active")
                .limit(80)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Comment::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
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

    suspend fun addPostComment(
        postId: String,
        authorName: String,
        authorAvatarUrl: String?,
        text: String
    ): Result<String> = runCatching {
        val uid = requireUserId()
        val cleanText = SecuritySanitizer.sanitizePlainText(text, 1000)
        require(cleanText.isNotEmpty()) { "Comment cannot be empty." }
        val cleanAuthorName = SecuritySanitizer.sanitizePlainText(authorName, 80).ifBlank { "VIEW1ON User" }
        val cleanAvatar = authorAvatarUrl?.trim()?.takeIf { it.isNotEmpty() }?.take(500)
        if (cleanAvatar != null) {
            val avatarCheck = SecuritySanitizer.validateSafeHttpsUrl(cleanAvatar)
            require(avatarCheck.isValid) { avatarCheck.reason ?: "Invalid HTTPS avatar URL." }
        }
        val postRef = db.collection("posts").document(postId)
        val commentRef = postRef.collection("comments").document()
        try {
            db.runTransaction { tx ->
                val postSnap = tx.get(postRef)
                check(postSnap.exists()) { "Post is no longer available." }
                val currentComments = (postSnap.getLong("commentsCount") ?: 0L).coerceAtLeast(0L)
                val payload = mapOf(
                    "videoId" to postId,
                    "authorUid" to uid,
                    "authorName" to cleanAuthorName,
                    "authorAvatarUrl" to cleanAvatar,
                    "text" to cleanText,
                    "edited" to false,
                    "status" to "active",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }.mapValues { it.value!! }
                tx.set(commentRef, payload)
                tx.update(postRef, "commentsCount", currentComments + 1L)
                commentRef.id
            }.await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, commentRef.path)
            throw e
        }
    }

    suspend fun deletePostComment(postId: String, commentId: String): Result<Unit> = runCatching {
        requireUserId()
        val postRef = db.collection("posts").document(postId)
        val commentRef = postRef.collection("comments").document(commentId)
        try {
            db.runTransaction { tx ->
                val commentSnap = tx.get(commentRef)
                if (!commentSnap.exists()) return@runTransaction
                val postSnap = tx.get(postRef)
                val currentComments = (postSnap.getLong("commentsCount") ?: 0L).coerceAtLeast(0L)
                tx.delete(commentRef)
                if (postSnap.exists()) {
                    tx.update(postRef, "commentsCount", (currentComments - 1L).coerceAtLeast(0L))
                }
            }.await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, commentRef.path)
            throw e
        }
    }
}
