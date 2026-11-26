package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.control.ConflictStrategy
import com.example.control.OfflineSyncQueueManager
import com.example.control.SyncActionType
import com.example.data.model.AdminAccessStatus
import com.example.data.model.CategoryItem
import com.example.data.model.ChannelFollower
import com.example.data.model.Comment
import com.example.data.model.CreatorChannel
import com.example.data.model.EngagementWatchPolicy
import com.example.data.model.FaqItem
import com.example.data.model.HomeFeedEntry
import com.example.data.model.NotificationItem
import com.example.data.model.PlatformSetting
import com.example.data.model.Post
import com.example.data.model.Subscription
import com.example.data.model.UserProfile
import com.example.data.model.Video
import com.example.data.remote.CloudinaryUploader
import com.example.data.remote.unwrapFirestoreMessage
import com.example.data.repository.ChannelInteractionRepository
import com.example.data.repository.ModerationMonetizationRepository
import com.example.data.repository.UserChannelRepository
import com.example.data.repository.VideoRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface FeedUiState {
    data object Loading : FeedUiState
    data class Success(val videos: List<Video>) : FeedUiState
    data class Error(val message: String) : FeedUiState
}

class MainFeedViewModel(
    private val videoRepository: VideoRepository,
    private val userChannelRepository: UserChannelRepository,
    private val moderationRepository: ModerationMonetizationRepository,
    private val channelInteractionRepository: ChannelInteractionRepository,
    private val currentUserId: String,
    private val cloudinaryUploader: CloudinaryUploader = CloudinaryUploader(),
    private val offlineSyncManager: OfflineSyncQueueManager? = null,
    private val isOnlineProvider: () -> Boolean = { true }
) : ViewModel() {

    private val _selectedCategory = MutableStateFlow("All")
    val selectedCategory: StateFlow<String> = _selectedCategory.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _visibleCount = MutableStateFlow(20)
    val visibleCount: StateFlow<Int> = _visibleCount.asStateFlow()

    private val _queryLimit = MutableStateFlow(100L)

    var homeScrollIndex: Int = 0
        private set
    var homeScrollOffset: Int = 0
        private set

    fun saveHomeScrollPosition(index: Int, offset: Int) {
        homeScrollIndex = index.coerceAtLeast(0)
        homeScrollOffset = offset.coerceAtLeast(0)
    }

    private val _adminAccess = MutableStateFlow(AdminAccessStatus())
    val adminAccess: StateFlow<AdminAccessStatus> = _adminAccess.asStateFlow()

    private val _adminAccessResolved = MutableStateFlow(false)
    val adminAccessResolved: StateFlow<Boolean> = _adminAccessResolved.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _bootstrapError = MutableStateFlow<String?>(null)
    val bootstrapError: StateFlow<String?> = _bootstrapError.asStateFlow()

    private val verifiedViewSubmittedIds = mutableSetOf<String>()

    @OptIn(ExperimentalCoroutinesApi::class)
    val feedState: StateFlow<FeedUiState> = _queryLimit
        .flatMapLatest { limit ->
            videoRepository.observePublicVideos(limit = limit)
                .map<List<Video>, FeedUiState> { FeedUiState.Success(it) }
        }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Failed observing public videos", error)
            emit(FeedUiState.Error(error.unwrapFirestoreMessage("Unable to load VIEW1ON feed.")))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = FeedUiState.Loading
        )

    val filteredFeed: StateFlow<List<Video>> = combine(
        feedState,
        selectedCategory,
        visibleCount
    ) { state, category, limit ->
        val list = (state as? FeedUiState.Success)?.videos.orEmpty()
        val byCat = if (category == "All") list else list.filter {
            it.category.equals(category, ignoreCase = true)
        }
        byCat.take(limit)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val publicPosts: StateFlow<List<Post>> = channelInteractionRepository.observePublicPosts(limit = 50L)
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing public posts", error)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val homeFeedItems: StateFlow<List<HomeFeedEntry>> = combine(
        feedState,
        publicPosts,
        selectedCategory,
        visibleCount
    ) { vState, posts, category, limit ->
        val videos = (vState as? FeedUiState.Success)?.videos.orEmpty()
        val combined = (
            videos.map { HomeFeedEntry.VideoEntry(it) } +
                posts.filter { it.status == "active" }.map { HomeFeedEntry.PostEntry(it) }
            ).filter { entry ->
                category == "All" || entry.category.equals(category, ignoreCase = true)
            }.sortedByDescending { it.createdAtTimestamp }
        combined.take(limit)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val shortsVideos: StateFlow<List<Video>> = feedState
        .map { state ->
            val list = (state as? FeedUiState.Success)?.videos.orEmpty()
            val shorts = list.filter { it.isShort }
            if (shorts.isNotEmpty()) shorts else list
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val myProfile: StateFlow<UserProfile?> = userChannelRepository.observeUserProfile(currentUserId)
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing profile", error)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val myChannel: StateFlow<CreatorChannel?> = userChannelRepository.observeCreatorChannel(currentUserId)
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing channel", error)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val myVideos: StateFlow<List<Video>> = videoRepository.observeChannelVideos(currentUserId)
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing my videos", error)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val activeChannels: StateFlow<List<CreatorChannel>> = userChannelRepository.observeActiveChannels()
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing active channels", error)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val subscriptions: StateFlow<List<Subscription>> = userChannelRepository.observeSubscriptions()
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing subscriptions", error)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val notifications: StateFlow<List<NotificationItem>> = userChannelRepository.observeNotifications()
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing notifications", error)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val platformSettings: StateFlow<PlatformSetting> = moderationRepository.observePlatformSettings()
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing settings", error)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), PlatformSetting())

    val activeCategories: StateFlow<List<CategoryItem>> = moderationRepository.observeActiveCategories()
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing categories", error)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val activeFaqs: StateFlow<List<FaqItem>> = moderationRepository.observeActiveFaqs()
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing FAQs", error)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    init {
        bootstrapSession()
    }

    fun bootstrapSession() {
        viewModelScope.launch {
            _bootstrapError.value = null
            _adminAccess.value = moderationRepository.checkAdminAccess()
            _adminAccessResolved.value = true
            userChannelRepository.ensureUserProfileOnly()
                .onFailure { e ->
                    _bootstrapError.value = e.unwrapFirestoreMessage("Account initialization failed.")
                }
        }
    }

    fun isCloudinaryConfigured(): Boolean = cloudinaryUploader.isConfigured()

    suspend fun uploadChannelImage(
        context: Context,
        imageUri: Uri,
        onProgress: (Float) -> Unit
    ): Result<String> = cloudinaryUploader.uploadImage(context, imageUri, onProgress)

    suspend fun checkHandleAvailability(rawUsername: String): Boolean {
        return userChannelRepository.isChannelUsernameAvailable(rawUsername).getOrDefault(false)
    }

    suspend fun createChannel(
        channelName: String,
        rawUsername: String,
        profilePhotoUrl: String?,
        coverPhotoUrl: String?,
        description: String,
        category: String
    ): Result<CreatorChannel> {
        val result = userChannelRepository.createChannel(
            channelName = channelName,
            rawUsername = rawUsername,
            profilePhotoUrl = profilePhotoUrl,
            coverPhotoUrl = coverPhotoUrl,
            description = description,
            category = category
        )
        result.onSuccess {
            _statusMessage.value = "Channel \"${it.channelName}\" created!"
        }
        return result
    }

    suspend fun updateChannel(
        channelName: String,
        rawUsername: String,
        profilePhotoUrl: String?,
        coverPhotoUrl: String?,
        description: String,
        category: String
    ): Result<CreatorChannel> {
        val result = userChannelRepository.updateChannel(
            channelName = channelName,
            rawUsername = rawUsername,
            profilePhotoUrl = profilePhotoUrl,
            coverPhotoUrl = coverPhotoUrl,
            description = description,
            category = category
        )
        result.onSuccess {
            _statusMessage.value = "Channel details updated."
        }
        return result
    }

    fun observeChannelPosts(channelUid: String): Flow<List<Post>> =
        channelInteractionRepository.observeChannelPosts(channelUid)
            .catch { error ->
                if (error is CancellationException) throw error
                Log.w(TAG, "Error observing posts for $channelUid", error)
            }

    fun observeIsPostLiked(postId: String): Flow<Boolean> =
        channelInteractionRepository.observeIsPostLiked(postId)
            .catch { error ->
                if (error is CancellationException) throw error
                Log.w(TAG, "Error observing post like for $postId", error)
            }

    fun observePostComments(postId: String): Flow<List<Comment>> =
        channelInteractionRepository.observePostComments(postId)
            .catch { error ->
                if (error is CancellationException) throw error
                Log.w(TAG, "Error observing post comments for $postId", error)
            }

    fun createChannelPost(
        caption: String,
        imageUrl: String?,
        category: String,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            val channel = myChannel.value
            val profile = myProfile.value
            val authorName = channel?.channelName?.ifBlank { null }
                ?: profile?.displayName?.ifBlank { null }
                ?: "VIEW1ON Creator"
            val avatar = channel?.resolvedProfilePhoto ?: profile?.photoUrl
            channelInteractionRepository.createChannelPost(
                caption = caption,
                imageUrl = imageUrl,
                category = category,
                authorName = authorName,
                authorAvatarUrl = avatar
            ).onSuccess {
                _statusMessage.value = "Channel post published."
                onSuccess()
            }.onFailure { e ->
                _statusMessage.value = e.unwrapFirestoreMessage("Failed to publish post.")
            }
        }
    }

    fun deleteChannelPost(postId: String) {
        viewModelScope.launch {
            channelInteractionRepository.deleteChannelPost(postId)
                .onSuccess { _statusMessage.value = "Post deleted." }
                .onFailure { e -> _statusMessage.value = e.unwrapFirestoreMessage("Unable to delete post.") }
        }
    }

    fun togglePostLike(post: Post) {
        viewModelScope.launch {
            val actorName = myProfile.value?.displayName ?: "VIEW1ON User"
            channelInteractionRepository.togglePostLike(post.id)
                .onSuccess { liked ->
                    if (liked && post.ownerUid != currentUserId) {
                        userChannelRepository.sendNotification(
                            recipientUid = post.ownerUid,
                            type = "like",
                            title = "Post Liked",
                            body = "$actorName liked your community post.",
                            actorName = actorName,
                            targetChannelUid = post.ownerUid
                        )
                    }
                }
                .onFailure { e ->
                    _statusMessage.value = e.unwrapFirestoreMessage("Unable to update post like.")
                }
        }
    }

    fun addPostComment(post: Post, text: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            val profile = myProfile.value
            val actorName = profile?.displayName ?: "VIEW1ON User"
            channelInteractionRepository.addPostComment(
                postId = post.id,
                authorName = actorName,
                authorAvatarUrl = profile?.photoUrl,
                text = text
            ).onSuccess {
                if (post.ownerUid != currentUserId) {
                    userChannelRepository.sendNotification(
                        recipientUid = post.ownerUid,
                        type = "comment",
                        title = "New Post Comment",
                        body = "$actorName commented on your post.",
                        actorName = actorName,
                        targetChannelUid = post.ownerUid
                    )
                }
                onSuccess()
            }.onFailure { e ->
                _statusMessage.value = e.unwrapFirestoreMessage("Failed to post comment.")
            }
        }
    }

    fun deletePostComment(postId: String, commentId: String) {
        viewModelScope.launch {
            channelInteractionRepository.deletePostComment(postId, commentId)
                .onFailure { e ->
                    _statusMessage.value = e.unwrapFirestoreMessage("Unable to remove comment.")
                }
        }
    }

    fun selectCategory(category: String) {
        _selectedCategory.value = category
    }

    fun loadMore() {
        val next = _visibleCount.value + 20
        _visibleCount.value = next
        if (next.toLong() >= _queryLimit.value) {
            _queryLimit.value += 50L
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _isRefreshing.value = true
            bootstrapSession()
            _isRefreshing.value = false
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun observeChannelFollowers(channelUid: String): Flow<List<ChannelFollower>> =
        userChannelRepository.observeChannelFollowers(channelUid)
            .catch { error ->
                if (error is CancellationException) throw error
                Log.w(TAG, "Error observing followers for $channelUid", error)
            }

    fun observeVideoReaction(videoId: String): Flow<String?> =
        videoRepository.observeUserReaction(videoId)
            .catch { error ->
                if (error is CancellationException) throw error
                Log.w(TAG, "Error observing reaction for $videoId", error)
            }

    fun toggleVideoLike(video: Video) {
        viewModelScope.launch {
            val actorName = myProfile.value?.displayName ?: "VIEW1ON User"
            videoRepository.toggleReaction(video.id, "like")
                .onSuccess { reaction ->
                    if (reaction == "like" && video.ownerUid != currentUserId) {
                        userChannelRepository.sendNotification(
                            recipientUid = video.ownerUid,
                            type = "like",
                            title = "Video Liked",
                            body = "$actorName liked \"${video.title}\".",
                            actorName = actorName,
                            targetVideoId = video.id
                        )
                    }
                }
                .onFailure { e ->
                    _statusMessage.value = e.unwrapFirestoreMessage("Could not update like.")
                }
        }
    }

    fun onShortWatchProgress(video: Video, accumulatedActivePlaybackMs: Long, videoDurationMs: Long) {
        if (verifiedViewSubmittedIds.contains(video.id)) return
        if (!EngagementWatchPolicy.isEligibleForOriginalView(
                viewerUid = currentUserId,
                ownerUid = video.ownerUid,
                accumulatedActivePlaybackMs = accumulatedActivePlaybackMs,
                videoDurationMs = videoDurationMs,
                isShort = true
            )
        ) {
            return
        }
        verifiedViewSubmittedIds.add(video.id)
        viewModelScope.launch {
            videoRepository.recordVerifiedView(
                videoId = video.id,
                ownerUid = video.ownerUid,
                watchDurationMs = accumulatedActivePlaybackMs,
                videoDurationMs = videoDurationMs,
                isShort = true
            )
        }
    }

    fun recordVerifiedShare(videoId: String, shareChannel: String = "system_share") {
        if (videoId.isBlank()) return
        viewModelScope.launch {
            videoRepository.recordVerifiedShare(videoId, shareChannel)
        }
    }

    fun toggleSaveVideo(videoId: String) {
        viewModelScope.launch {
            val saved = myProfile.value?.savedVideoIds.orEmpty()
            val desiredSaved = !saved.contains(videoId)
            if (!isOnlineProvider() && offlineSyncManager != null) {
                offlineSyncManager.enqueueAction(
                    userId = currentUserId,
                    type = SyncActionType.TOGGLE_SAVE_VIDEO,
                    payload = mapOf("videoId" to videoId, "saved" to desiredSaved.toString()),
                    strategy = ConflictStrategy.MERGE_SETS
                )
                _statusMessage.value = "Queued library update — will sync when online."
                return@launch
            }
            userChannelRepository.toggleSaveVideo(videoId, saved)
                .onSuccess { isNowSaved ->
                    _statusMessage.value = if (isNowSaved) "Video saved to your library." else "Removed from saved videos."
                }
                .onFailure { e ->
                    offlineSyncManager?.enqueueAction(
                        userId = currentUserId,
                        type = SyncActionType.TOGGLE_SAVE_VIDEO,
                        payload = mapOf("videoId" to videoId, "saved" to desiredSaved.toString()),
                        strategy = ConflictStrategy.MERGE_SETS
                    )
                    _statusMessage.value = if (offlineSyncManager != null) {
                        "Queued update after transient failure; automatic retry active."
                    } else {
                        e.unwrapFirestoreMessage("Unable to update saved videos.")
                    }
                }
        }
    }

    fun toggleSubscribe(channel: CreatorChannel) {
        viewModelScope.launch {
            val profile = myProfile.value
            val actorName = profile?.displayName ?: "VIEW1ON User"
            userChannelRepository.toggleSubscription(
                creatorUid = channel.resolvedOwnerUid,
                creatorName = channel.channelName,
                creatorAvatarUrl = channel.resolvedProfilePhoto,
                actorName = actorName,
                actorAvatarUrl = profile?.photoUrl
            ).onSuccess { subscribed ->
                _statusMessage.value = if (subscribed) "Subscribed to ${channel.channelName}" else "Unsubscribed"
            }.onFailure { e ->
                _statusMessage.value = e.unwrapFirestoreMessage("Subscription update failed.")
            }
        }
    }

    fun addSearchHistory(query: String) {
        viewModelScope.launch {
            val current = myProfile.value?.recentSearches.orEmpty()
            if (!isOnlineProvider() && offlineSyncManager != null) {
                offlineSyncManager.enqueueAction(
                    userId = currentUserId,
                    type = SyncActionType.ADD_SEARCH_HISTORY,
                    payload = mapOf("query" to query),
                    strategy = ConflictStrategy.MERGE_SETS
                )
                return@launch
            }
            userChannelRepository.addRecentSearch(query, current)
                .onFailure {
                    offlineSyncManager?.enqueueAction(
                        userId = currentUserId,
                        type = SyncActionType.ADD_SEARCH_HISTORY,
                        payload = mapOf("query" to query),
                        strategy = ConflictStrategy.MERGE_SETS
                    )
                }
        }
    }

    fun clearSearchHistory() {
        viewModelScope.launch {
            userChannelRepository.clearSearchHistory()
                .onSuccess { _statusMessage.value = "Search history cleared." }
                .onFailure { e -> _statusMessage.value = e.unwrapFirestoreMessage("Failed to clear history.") }
        }
    }

    fun markNotificationRead(notificationId: String) {
        viewModelScope.launch {
            if (!isOnlineProvider() && offlineSyncManager != null) {
                offlineSyncManager.enqueueAction(
                    userId = currentUserId,
                    type = SyncActionType.MARK_NOTIFICATION_READ,
                    payload = mapOf("notificationId" to notificationId),
                    strategy = ConflictStrategy.SERVER_WINS
                )
                return@launch
            }
            userChannelRepository.markNotificationRead(notificationId)
                .onFailure {
                    offlineSyncManager?.enqueueAction(
                        userId = currentUserId,
                        type = SyncActionType.MARK_NOTIFICATION_READ,
                        payload = mapOf("notificationId" to notificationId),
                        strategy = ConflictStrategy.SERVER_WINS
                    )
                }
        }
    }

    fun markAllNotificationsRead() {
        viewModelScope.launch {
            val unread = notifications.value.filter { !it.isRead }
            if (unread.isEmpty()) return@launch
            if (!isOnlineProvider() && offlineSyncManager != null) {
                unread.forEach { item ->
                    offlineSyncManager.enqueueAction(
                        userId = currentUserId,
                        type = SyncActionType.MARK_NOTIFICATION_READ,
                        payload = mapOf("notificationId" to item.id),
                        strategy = ConflictStrategy.SERVER_WINS
                    )
                }
                _statusMessage.value = "Queued ${unread.size} notification read updates for sync."
                return@launch
            }
            unread.forEach { item ->
                userChannelRepository.markNotificationRead(item.id)
            }
            _statusMessage.value = "Marked ${unread.size} alert(s) as read."
        }
    }

    fun deleteNotification(notificationId: String) {
        viewModelScope.launch {
            userChannelRepository.deleteNotification(notificationId)
        }
    }

    fun updateProfileAndChannel(
        displayName: String,
        username: String,
        bio: String,
        channelName: String,
        handle: String,
        channelDescription: String,
        onComplete: () -> Unit
    ) {
        viewModelScope.launch {
            userChannelRepository.updateProfileAndChannel(
                displayName = displayName,
                username = username,
                bio = bio,
                channelName = channelName,
                handle = handle,
                channelDescription = channelDescription
            ).onSuccess {
                if (myChannel.value != null) {
                    _statusMessage.value = "Profile & Creator Channel updated."
                } else {
                    _statusMessage.value = "Profile updated."
                }
                onComplete()
            }.onFailure { e ->
                _statusMessage.value = e.unwrapFirestoreMessage("Update failed.")
            }
        }
    }

    fun updateVideoDetails(
        videoId: String,
        title: String,
        description: String,
        category: String,
        visibility: String,
        onComplete: () -> Unit = {}
    ) {
        viewModelScope.launch {
            videoRepository.updateVideoDetails(
                videoId = videoId,
                title = title,
                description = description,
                category = category,
                visibility = visibility
            ).onSuccess {
                _statusMessage.value = "Video details updated."
                onComplete()
            }.onFailure { e ->
                _statusMessage.value = e.unwrapFirestoreMessage("Unable to update video details.")
            }
        }
    }

    fun deleteVideo(video: Video) {
        viewModelScope.launch {
            videoRepository.deleteVideo(video.id, video.ownerUid)
                .onSuccess { _statusMessage.value = "Video deleted." }
                .onFailure { e -> _statusMessage.value = e.unwrapFirestoreMessage("Unable to delete video.") }
        }
    }

    fun submitReport(targetType: String, targetId: String, parentVideoId: String?, reason: String, details: String) {
        viewModelScope.launch {
            moderationRepository.submitReport(targetType, targetId, parentVideoId, reason, details)
                .onSuccess { _statusMessage.value = "Report submitted for moderation review." }
                .onFailure { e -> _statusMessage.value = e.unwrapFirestoreMessage("Failed to submit report.") }
        }
    }

    fun deleteAccount(onComplete: () -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch {
            userChannelRepository.deleteAccountAndOwnedData()
                .onSuccess { onComplete() }
                .onFailure { e ->
                    onError(
                        e.unwrapFirestoreMessage(
                            "Account deletion requires a recent sign-in. Sign out and sign back in, then retry."
                        )
                    )
                }
        }
    }

    private companion object {
        const val TAG = "MainFeedVM"
    }
}
