package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.ChannelFollower
import com.example.data.model.CreatorChannel
import com.example.data.model.NotificationItem
import com.example.data.model.Subscription
import com.example.data.model.UserProfile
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
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class UserChannelRepository(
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

        fun normalizeHandleKey(rawUsername: String): String {
            return rawUsername.trim()
                .removePrefix("@")
                .lowercase()
                .replace(Regex("[^a-z0-9_]"), "")
                .take(30)
        }

        fun formatChannelUsername(rawUsername: String): String {
            val key = normalizeHandleKey(rawUsername)
            return if (key.isEmpty()) "@" else "@$key"
        }

        fun isValidHandleKey(key: String): Boolean {
            return key.length in 3..30 && key.matches(Regex("^[a-z0-9_]{3,30}$"))
        }
    }

    private val auth = Firebase.auth

    private fun mirrorRtdb(block: (DatabaseReference) -> Unit) {
        val root = rtdbRoot ?: return
        runCatching { block(root) }
    }

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in before accessing profile or channel data.")
    }

    suspend fun ensureUserProfileOnly(): Result<UserProfile> = runCatching {
        val currentUser = auth.currentUser ?: error("Not authenticated")
        val uid = currentUser.uid
        val displayName = currentUser.displayName?.takeIf { it.isNotBlank() } ?: "VIEW1ON Creator"
        val rawHandle = displayName.lowercase().replace(Regex("[^a-z0-9]"), "").ifBlank { "creator" }
        val userRef = db.collection("users").document(uid)
        val channelRef = db.collection("creatorChannels").document(uid)

        try {
            val userSnap = userRef.get().await()
            val hasChannel = runCatching { channelRef.get().await().exists() }.getOrDefault(false)
            if (!userSnap.exists()) {
                val userPayload = mapOf(
                    "userId" to uid,
                    "email" to currentUser.email,
                    "displayName" to displayName.take(80),
                    "username" to rawHandle.take(30).padEnd(3, '1'),
                    "photoUrl" to currentUser.photoUrl?.toString(),
                    "bio" to "Sharing stories on VIEW1ON.",
                    "channelId" to if (hasChannel) uid else null,
                    "role" to "user",
                    "accountStatus" to "active",
                    "recentSearches" to emptyList<String>(),
                    "savedVideoIds" to emptyList<String>(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }.mapValues { it.value!! }
                userRef.set(userPayload).await()
            } else if (hasChannel && userSnap.getString("channelId").isNullOrBlank()) {
                runCatching {
                    userRef.update(
                        mapOf(
                            "channelId" to uid,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }

            userRef.get().await().toObject(
                UserProfile::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: UserProfile(id = uid, userId = uid, displayName = displayName, username = rawHandle)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$uid")
            throw e
        }
    }

    suspend fun ensureUserAndSingleChannel(): Result<Pair<UserProfile, CreatorChannel>> = runCatching {
        val currentUser = auth.currentUser ?: error("Not authenticated")
        val uid = currentUser.uid
        val displayName = currentUser.displayName?.takeIf { it.isNotBlank() } ?: "VIEW1ON Creator"
        val rawHandle = displayName.lowercase().replace(Regex("[^a-z0-9]"), "").ifBlank { "creator" }
        val handleKey = "${rawHandle.take(16)}${uid.take(6).lowercase()}".take(30)
        val handle = "@$handleKey"

        val userRef = db.collection("users").document(uid)
        val channelRef = db.collection("creatorChannels").document(uid)

        try {
            val userSnap = userRef.get().await()
            if (!userSnap.exists()) {
                val userPayload = mapOf(
                    "userId" to uid,
                    "email" to currentUser.email,
                    "displayName" to displayName.take(80),
                    "username" to rawHandle.take(30).padEnd(3, '1'),
                    "photoUrl" to currentUser.photoUrl?.toString(),
                    "bio" to "Sharing stories on VIEW1ON.",
                    "channelId" to uid,
                    "role" to "user",
                    "accountStatus" to "active",
                    "recentSearches" to emptyList<String>(),
                    "savedVideoIds" to emptyList<String>(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }.mapValues { it.value!! }
                userRef.set(userPayload).await()
            }

            // Strictly ONE Creator Channel per UID (document ID == auth.uid)
            val channelSnap = channelRef.get().await()
            if (!channelSnap.exists()) {
                val channelPayload = mapOf(
                    "userId" to uid,
                    "ownerUid" to uid,
                    "channelName" to displayName.take(80),
                    "username" to handle.take(40),
                    "handle" to handle.take(40),
                    "description" to "Official VIEW1ON Creator Channel",
                    "profilePhoto" to currentUser.photoUrl?.toString(),
                    "avatarUrl" to currentUser.photoUrl?.toString(),
                    "category" to "Entertainment",
                    "subscribers" to 0L,
                    "subscriberCount" to 0L,
                    "totalViews" to 0L,
                    "totalVideos" to 0L,
                    "videoCount" to 0L,
                    "isVerified" to false,
                    "status" to "active",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }.mapValues { it.value!! }
                channelRef.set(channelPayload).await()
            }

            val profile = userRef.get().await().toObject(
                UserProfile::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: UserProfile(id = uid, userId = uid, displayName = displayName, username = rawHandle, channelId = uid)

            val channel = channelRef.get().await().toObject(
                CreatorChannel::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: CreatorChannel(id = uid, userId = uid, ownerUid = uid, channelName = displayName, username = handle, handle = handle)

            profile to channel
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$uid")
            throw e
        }
    }

    suspend fun isChannelUsernameAvailable(rawUsername: String): Result<Boolean> = runCatching {
        val uid = requireUserId()
        val key = normalizeHandleKey(rawUsername)
        if (!isValidHandleKey(key)) return@runCatching false
        val handleSnap = db.collection("channelHandles").document(key).get().await()
        if (!handleSnap.exists()) {
            true
        } else {
            handleSnap.getString("ownerUid") == uid
        }
    }

    suspend fun createChannel(
        channelName: String,
        rawUsername: String,
        profilePhotoUrl: String?,
        coverPhotoUrl: String?,
        description: String,
        category: String
    ): Result<CreatorChannel> = runCatching {
        val uid = requireUserId()
        val cleanName = SecuritySanitizer.sanitizePlainText(channelName, 80)
        val handleKey = normalizeHandleKey(rawUsername)
        val cleanHandle = "@$handleKey"
        val cleanDesc = SecuritySanitizer.sanitizePlainText(description, 500)
        val cleanCategory = SecuritySanitizer.sanitizePlainText(category, 40).ifBlank { "Entertainment" }
        val cleanProfile = profilePhotoUrl?.trim()?.takeIf { it.isNotBlank() }?.take(1000)
        val cleanCover = coverPhotoUrl?.trim()?.takeIf { it.isNotBlank() }?.take(1000)

        require(cleanName.length >= 2) { "Channel Name must be at least 2 characters." }
        require(isValidHandleKey(handleKey)) {
            "Username must be 3–30 characters (letters, numbers, or underscores only)."
        }
        if (cleanProfile != null) {
            val check = SecuritySanitizer.validateSafeHttpsUrl(cleanProfile)
            require(check.isValid) { check.reason ?: "Profile photo must use a valid HTTPS URL." }
        }
        if (cleanCover != null) {
            val check = SecuritySanitizer.validateSafeHttpsUrl(cleanCover)
            require(check.isValid) { check.reason ?: "Cover photo must use a valid HTTPS URL." }
        }

        val userRef = db.collection("users").document(uid)
        val channelRef = db.collection("creatorChannels").document(uid)
        val handleRef = db.collection("channelHandles").document(handleKey)

        try {
            ensureUserProfileOnly().getOrThrow()

            db.runTransaction { tx ->
                val existingChannel = tx.get(channelRef)
                if (existingChannel.exists()) {
                    throw IllegalStateException("You already have a channel on this account. Only one channel per user is allowed.")
                }
                val existingHandle = tx.get(handleRef)
                if (existingHandle.exists() && existingHandle.getString("ownerUid") != uid) {
                    throw IllegalStateException("Username $cleanHandle is already taken. Choose a different unique username.")
                }

                val channelPayload = mapOf(
                    "userId" to uid,
                    "ownerUid" to uid,
                    "channelName" to cleanName,
                    "username" to cleanHandle,
                    "handle" to cleanHandle,
                    "description" to cleanDesc.ifBlank { null },
                    "profilePhoto" to cleanProfile,
                    "avatarUrl" to cleanProfile,
                    "coverPhoto" to cleanCover,
                    "bannerUrl" to cleanCover,
                    "category" to cleanCategory,
                    "subscribers" to 0L,
                    "subscriberCount" to 0L,
                    "totalViews" to 0L,
                    "totalVideos" to 0L,
                    "videoCount" to 0L,
                    "isVerified" to false,
                    "status" to "active",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }.mapValues { it.value!! }

                val handlePayload = mapOf(
                    "channelId" to uid,
                    "ownerUid" to uid,
                    "username" to cleanHandle,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )

                tx.set(channelRef, channelPayload)
                if (!existingHandle.exists()) {
                    tx.set(handleRef, handlePayload)
                }
                val userUpdate = mutableMapOf<String, Any>(
                    "channelId" to uid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (cleanProfile != null) {
                    userUpdate["photoUrl"] = cleanProfile.take(500)
                }
                tx.update(userRef, userUpdate)
            }.await()

            mirrorRtdb { root ->
                val rtdbMap = mapOf(
                    "channelId" to uid,
                    "userId" to uid,
                    "channelName" to cleanName,
                    "username" to cleanHandle,
                    "profilePhoto" to (cleanProfile ?: ""),
                    "coverPhoto" to (cleanCover ?: ""),
                    "description" to cleanDesc,
                    "category" to cleanCategory,
                    "subscribers" to 0L,
                    "totalVideos" to 0L,
                    "createdAt" to ServerValue.TIMESTAMP
                )
                root.child("channels").child(uid).setValue(rtdbMap)
                root.child("creatorChannels").child(uid).setValue(rtdbMap)
            }

            channelRef.get().await().toObject(
                CreatorChannel::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: CreatorChannel(
                id = uid,
                userId = uid,
                ownerUid = uid,
                channelName = cleanName,
                username = cleanHandle,
                handle = cleanHandle,
                description = cleanDesc.ifBlank { null },
                profilePhoto = cleanProfile,
                avatarUrl = cleanProfile,
                coverPhoto = cleanCover,
                bannerUrl = cleanCover,
                category = cleanCategory
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, channelRef.path)
            throw e
        }
    }

    suspend fun updateChannel(
        channelName: String,
        rawUsername: String,
        profilePhotoUrl: String?,
        coverPhotoUrl: String?,
        description: String,
        category: String
    ): Result<CreatorChannel> = runCatching {
        val uid = requireUserId()
        val cleanName = SecuritySanitizer.sanitizePlainText(channelName, 80)
        val newHandleKey = normalizeHandleKey(rawUsername)
        val cleanHandle = "@$newHandleKey"
        val cleanDesc = SecuritySanitizer.sanitizePlainText(description, 500)
        val cleanCategory = SecuritySanitizer.sanitizePlainText(category, 40).ifBlank { "Entertainment" }
        val cleanProfile = profilePhotoUrl?.trim()?.takeIf { it.isNotBlank() }?.take(1000)
        val cleanCover = coverPhotoUrl?.trim()?.takeIf { it.isNotBlank() }?.take(1000)

        require(cleanName.length >= 2) { "Channel Name must be at least 2 characters." }
        require(isValidHandleKey(newHandleKey)) {
            "Username must be 3–30 characters (letters, numbers, or underscores only)."
        }
        if (cleanProfile != null) {
            val check = SecuritySanitizer.validateSafeHttpsUrl(cleanProfile)
            require(check.isValid) { check.reason ?: "Profile photo must use a valid HTTPS URL." }
        }
        if (cleanCover != null) {
            val check = SecuritySanitizer.validateSafeHttpsUrl(cleanCover)
            require(check.isValid) { check.reason ?: "Cover photo must use a valid HTTPS URL." }
        }

        val userRef = db.collection("users").document(uid)
        val channelRef = db.collection("creatorChannels").document(uid)
        val newHandleRef = db.collection("channelHandles").document(newHandleKey)

        try {
            db.runTransaction { tx ->
                val channelSnap = tx.get(channelRef)
                if (!channelSnap.exists()) {
                    throw IllegalStateException("Channel not found. Please create your channel first.")
                }
                val oldRawHandle = channelSnap.getString("username")
                    ?.takeIf { it.isNotBlank() }
                    ?: channelSnap.getString("handle").orEmpty()
                val oldHandleKey = normalizeHandleKey(oldRawHandle)
                val oldHandleRef = if (oldHandleKey.isNotEmpty() && oldHandleKey != newHandleKey) {
                    db.collection("channelHandles").document(oldHandleKey)
                } else null

                val newHandleSnap = tx.get(newHandleRef)
                if (newHandleSnap.exists() && newHandleSnap.getString("ownerUid") != uid) {
                    throw IllegalStateException("Username $cleanHandle is already taken by another channel.")
                }

                val oldHandleSnap = oldHandleRef?.let { tx.get(it) }

                val updates = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "channelName" to cleanName,
                    "username" to cleanHandle,
                    "handle" to cleanHandle,
                    "category" to cleanCategory,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                updates["description"] = if (cleanDesc.isNotEmpty()) cleanDesc else FieldValue.delete()
                if (cleanProfile != null) {
                    updates["profilePhoto"] = cleanProfile
                    updates["avatarUrl"] = cleanProfile
                } else {
                    updates["profilePhoto"] = FieldValue.delete()
                    updates["avatarUrl"] = FieldValue.delete()
                }
                if (cleanCover != null) {
                    updates["coverPhoto"] = cleanCover
                    updates["bannerUrl"] = cleanCover
                } else {
                    updates["coverPhoto"] = FieldValue.delete()
                    updates["bannerUrl"] = FieldValue.delete()
                }

                tx.update(channelRef, updates)

                if (oldHandleRef != null && oldHandleSnap != null && oldHandleSnap.exists() &&
                    oldHandleSnap.getString("ownerUid") == uid
                ) {
                    tx.delete(oldHandleRef)
                }
                if (!newHandleSnap.exists()) {
                    tx.set(
                        newHandleRef,
                        mapOf(
                            "channelId" to uid,
                            "ownerUid" to uid,
                            "username" to cleanHandle,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                val userUpdate = mutableMapOf<String, Any>(
                    "channelId" to uid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (cleanProfile != null) {
                    userUpdate["photoUrl"] = cleanProfile.take(500)
                }
                tx.update(userRef, userUpdate)
            }.await()

            mirrorRtdb { root ->
                val updates = mapOf(
                    "channelName" to cleanName,
                    "username" to cleanHandle,
                    "profilePhoto" to (cleanProfile ?: ""),
                    "coverPhoto" to (cleanCover ?: ""),
                    "description" to cleanDesc,
                    "category" to cleanCategory
                )
                root.child("channels").child(uid).updateChildren(updates)
                root.child("creatorChannels").child(uid).updateChildren(updates)
            }

            channelRef.get().await().toObject(
                CreatorChannel::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: error("Updated channel unavailable.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, channelRef.path)
            throw e
        }
    }

    fun observeUserProfile(uid: String): Flow<UserProfile?> = flow {
        val currentUid = requireUserId()
        val docRef = db.collection("users").document(uid)
        emitAll(
            docRef.snapshots()
                .map { it.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == currentUid) {
                        handleFirestoreError(toLog, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    fun observeCreatorChannel(channelUid: String): Flow<CreatorChannel?> = flow {
        val currentUid = requireUserId()
        val docRef = db.collection("creatorChannels").document(channelUid)
        emitAll(
            docRef.snapshots()
                .map { it.toObject(CreatorChannel::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == currentUid) {
                        handleFirestoreError(toLog, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    fun observeActiveChannels(): Flow<List<CreatorChannel>> = flow {
        val currentUid = requireUserId()
        val path = "creatorChannels"
        emitAll(
            db.collection(path)
                .whereEqualTo("status", "active")
                .limit(120)
                .snapshots()
                .map { snap ->
                    snap.toObjects(CreatorChannel::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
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

    suspend fun updateProfileAndChannel(
        displayName: String,
        username: String,
        bio: String,
        channelName: String,
        handle: String,
        channelDescription: String
    ): Result<Unit> = runCatching {
        val uid = requireUserId()
        val cleanDisplayName = SecuritySanitizer.sanitizePlainText(displayName, 80)
        val cleanUsername = SecuritySanitizer.sanitizePlainText(username, 40)
        val cleanBio = SecuritySanitizer.sanitizePlainText(bio, 300)
        require(cleanDisplayName.isNotEmpty() && cleanUsername.length >= 2) {
            "Display name and username (at least 2 characters) are required."
        }
        val cleanChannelName = SecuritySanitizer.sanitizePlainText(channelName, 80)
        val rawHandle = handle.trim()
        val formattedHandle = when {
            rawHandle.isEmpty() -> ""
            rawHandle.startsWith("@") -> rawHandle.take(40)
            else -> formatChannelUsername(rawHandle).take(40)
        }
        val cleanChannelDesc = SecuritySanitizer.sanitizePlainText(channelDescription, 500)

        val userRef = db.collection("users").document(uid)
        val channelRef = db.collection("creatorChannels").document(uid)
        try {
            db.runTransaction { tx ->
                val userSnap = tx.get(userRef)
                val channelSnap = tx.get(channelRef)
                check(userSnap.exists()) { "User profile not found." }
                tx.update(
                    userRef,
                    mapOf(
                        "displayName" to cleanDisplayName,
                        "username" to cleanUsername,
                        "bio" to cleanBio,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                if (channelSnap.exists() && cleanChannelName.isNotEmpty() && formattedHandle.length >= 2) {
                    tx.update(
                        channelRef,
                        mapOf(
                            "channelName" to cleanChannelName,
                            "handle" to formattedHandle,
                            "description" to cleanChannelDesc,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }.await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, userRef.path)
            throw e
        }
    }

    suspend fun toggleSaveVideo(videoId: String, currentSaved: List<String>): Result<Boolean> = runCatching {
        val uid = requireUserId()
        val userRef = db.collection("users").document(uid)
        val isSaved = currentSaved.contains(videoId)
        val updated = if (isSaved) {
            currentSaved.filterNot { it == videoId }
        } else {
            (listOf(videoId) + currentSaved).distinct().take(100)
        }
        try {
            userRef.update(
                mapOf(
                    "savedVideoIds" to updated,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            !isSaved
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, userRef.path)
            throw e
        }
    }

    suspend fun addRecentSearch(query: String, currentHistory: List<String>): Result<Unit> = runCatching {
        val uid = requireUserId()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@runCatching
        val updated = (listOf(trimmed) + currentHistory.filterNot { it.equals(trimmed, ignoreCase = true) }).take(15)
        val userRef = db.collection("users").document(uid)
        try {
            userRef.update(
                mapOf(
                    "recentSearches" to updated,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, userRef.path)
            throw e
        }
    }

    suspend fun clearSearchHistory(): Result<Unit> = runCatching {
        val uid = requireUserId()
        val userRef = db.collection("users").document(uid)
        try {
            userRef.update(
                mapOf(
                    "recentSearches" to emptyList<String>(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, userRef.path)
            throw e
        }
    }

    fun observeSubscriptions(): Flow<List<Subscription>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/subscriptions"
        emitAll(
            db.collection("users").document(uid).collection("subscriptions")
                .limit(100)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Subscription::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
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

    fun observeChannelFollowers(creatorUid: String): Flow<List<ChannelFollower>> = flow {
        val currentUid = requireUserId()
        val path = "creatorChannels/$creatorUid/followers"
        emitAll(
            db.collection("creatorChannels").document(creatorUid).collection("followers")
                .limit(100)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChannelFollower::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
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

    suspend fun toggleSubscription(
        creatorUid: String,
        creatorName: String,
        creatorAvatarUrl: String?,
        actorName: String,
        actorAvatarUrl: String? = null
    ): Result<Boolean> = runCatching {
        val uid = requireUserId()
        require(creatorUid != uid) { "You cannot subscribe to your own Creator Channel." }
        val cleanCreatorName = SecuritySanitizer.sanitizePlainText(creatorName, 80).ifBlank { "Creator" }
        val cleanActorName = SecuritySanitizer.sanitizePlainText(actorName, 80).ifBlank { "VIEW1ON User" }
        val cleanCreatorAvatar = creatorAvatarUrl?.trim()?.takeIf { it.isNotBlank() }?.take(500)
        if (cleanCreatorAvatar != null) {
            val check = SecuritySanitizer.validateSafeHttpsUrl(cleanCreatorAvatar)
            require(check.isValid) { check.reason ?: "Creator avatar must be a valid HTTPS URL." }
        }
        val cleanActorAvatar = actorAvatarUrl?.trim()?.takeIf { it.isNotBlank() }?.take(500)
        if (cleanActorAvatar != null) {
            val check = SecuritySanitizer.validateSafeHttpsUrl(cleanActorAvatar)
            require(check.isValid) { check.reason ?: "Follower avatar must be a valid HTTPS URL." }
        }

        val subRef = db.collection("users").document(uid).collection("subscriptions").document(creatorUid)
        val followerRef = db.collection("creatorChannels").document(creatorUid).collection("followers").document(uid)
        val channelRef = db.collection("creatorChannels").document(creatorUid)

        try {
            var updatedSubsCount = 0L
            val nowSubscribed = db.runTransaction { tx ->
                val subSnap = tx.get(subRef)
                val channelSnap = tx.get(channelRef)
                if (!channelSnap.exists()) {
                    throw IllegalStateException("Creator has not activated their channel profile yet.")
                }
                val currentSubs = channelSnap.getLong("subscriberCount") ?: 0L
                val isCurrentlySubscribed = subSnap.exists()

                if (isCurrentlySubscribed) {
                    updatedSubsCount = (currentSubs - 1L).coerceAtLeast(0L)
                    tx.delete(subRef)
                    tx.delete(followerRef)
                    tx.update(
                        channelRef,
                        mapOf(
                            "subscriberCount" to updatedSubsCount,
                            "subscribers" to updatedSubsCount
                        )
                    )
                    false
                } else {
                    updatedSubsCount = currentSubs + 1L
                    val subPayload = mapOf(
                        "subscriberUid" to uid,
                        "creatorUid" to creatorUid,
                        "creatorName" to cleanCreatorName,
                        "creatorAvatarUrl" to cleanCreatorAvatar,
                        "notificationsEnabled" to true,
                        "createdAt" to FieldValue.serverTimestamp()
                    ).filterValues { it != null }.mapValues { it.value!! }

                    val followerPayload = mapOf(
                        "creatorUid" to creatorUid,
                        "followerUid" to uid,
                        "followerName" to cleanActorName,
                        "followerAvatarUrl" to cleanActorAvatar,
                        "createdAt" to FieldValue.serverTimestamp()
                    ).filterValues { it != null }.mapValues { it.value!! }

                    tx.set(subRef, subPayload)
                    tx.set(followerRef, followerPayload)
                    tx.update(
                        channelRef,
                        mapOf(
                            "subscriberCount" to updatedSubsCount,
                            "subscribers" to updatedSubsCount
                        )
                    )
                    true
                }
            }.await()

            mirrorRtdb { root ->
                val rtdbFollowerRef = root.child("followers").child(creatorUid).child(uid)
                if (nowSubscribed) {
                    rtdbFollowerRef.setValue(
                        mapOf(
                            "creatorUid" to creatorUid,
                            "followerUid" to uid,
                            "followerName" to cleanActorName,
                            "followerAvatarUrl" to (cleanActorAvatar ?: ""),
                            "createdAt" to ServerValue.TIMESTAMP
                        )
                    )
                } else {
                    rtdbFollowerRef.removeValue()
                }
                root.child("creatorChannels").child(creatorUid).child("subscriberCount")
                    .setValue(updatedSubsCount)
                root.child("channels").child(creatorUid).child("subscribers")
                    .setValue(updatedSubsCount)
            }

            if (nowSubscribed) {
                sendNotification(
                    recipientUid = creatorUid,
                    type = "subscriber",
                    title = "New Subscriber",
                    body = "$cleanActorName subscribed to your channel.",
                    actorName = cleanActorName,
                    targetChannelUid = creatorUid
                )
            }
            nowSubscribed
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, subRef.path)
            throw e
        }
    }

    fun observeNotifications(): Flow<List<NotificationItem>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/notifications"
        emitAll(
            db.collection("users").document(uid).collection("notifications")
                .limit(80)
                .snapshots()
                .map { snap ->
                    snap.toObjects(NotificationItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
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

    suspend fun sendNotification(
        recipientUid: String,
        type: String,
        title: String,
        body: String,
        actorName: String,
        targetVideoId: String? = null,
        targetChannelUid: String? = null
    ): Result<Unit> = runCatching {
        val uid = requireUserId()
        val safeType = if (type in listOf("subscriber", "comment", "reply", "like", "announcement", "security", "new_video", "new_post", "push")) type else "announcement"
        val cleanActor = SecuritySanitizer.sanitizePlainText(actorName, 80).ifBlank { "VIEW1ON" }
        val cleanTitle = SecuritySanitizer.sanitizePlainText(title, 120)
        val cleanBody = SecuritySanitizer.sanitizePlainText(body, 400)
        require(cleanTitle.isNotEmpty() && cleanBody.isNotEmpty()) { "Notification title and body are required." }
        val notifRef = db.collection("users").document(recipientUid).collection("notifications").document()
        val payload = mapOf(
            "actorUid" to uid,
            "actorName" to cleanActor,
            "type" to safeType,
            "title" to cleanTitle,
            "body" to cleanBody,
            "targetVideoId" to targetVideoId?.trim()?.take(128)?.ifBlank { null },
            "targetChannelUid" to targetChannelUid?.trim()?.take(128)?.ifBlank { null },
            "isRead" to false,
            "createdAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }.mapValues { it.value!! }
        try {
            notifRef.set(payload).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, notifRef.path)
            throw e
        }
    }

    suspend fun markNotificationRead(notificationId: String): Result<Unit> = runCatching {
        val uid = requireUserId()
        val notifRef = db.collection("users").document(uid).collection("notifications").document(notificationId)
        try {
            notifRef.update("isRead", true).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, notifRef.path)
            throw e
        }
    }

    suspend fun deleteNotification(notificationId: String): Result<Unit> = runCatching {
        val uid = requireUserId()
        val notifRef = db.collection("users").document(uid).collection("notifications").document(notificationId)
        try {
            notifRef.delete().await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, notifRef.path)
            throw e
        }
    }

    suspend fun deleteAccountAndOwnedData(): Result<Unit> = runCatching {
        val currentUser = auth.currentUser ?: error("Not authenticated")
        val uid = currentUser.uid
        try {
            // 1. Delete user-owned videos
            val ownVideos = db.collection("videos").whereEqualTo("ownerUid", uid).get().await()
            for (doc in ownVideos.documents) {
                doc.reference.delete().await()
            }
            // 2. Delete subscriptions
            val subs = db.collection("users").document(uid).collection("subscriptions").get().await()
            for (doc in subs.documents) {
                doc.reference.delete().await()
            }
            // 3. Delete notifications
            val notifs = db.collection("users").document(uid).collection("notifications").get().await()
            for (doc in notifs.documents) {
                doc.reference.delete().await()
            }
            // 4. Delete monetization doc if exists
            val monRef = db.collection("monetization").document(uid)
            if (monRef.get().await().exists()) {
                monRef.delete().await()
            }
            // 5. Delete single Creator Channel
            val channelRef = db.collection("creatorChannels").document(uid)
            if (channelRef.get().await().exists()) {
                channelRef.delete().await()
            }
            // 6. Delete User profile in Firestore & Realtime Database
            db.collection("users").document(uid).delete().await()
            runCatching {
                Firebase.database.reference.child("users").child(uid).removeValue().await()
            }
            // 7. Delete Firebase Auth account only after database cleanup succeeds
            currentUser.delete().await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$uid")
            throw e
        }
    }
}
