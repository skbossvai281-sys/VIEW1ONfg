package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.Comment
import com.example.data.model.CreatorChannel
import com.example.data.model.EngagementWatchPolicy
import com.example.data.model.Video
import com.example.data.remote.unwrapFirestoreMessage
import com.example.data.repository.ModerationMonetizationRepository
import com.example.data.repository.UserChannelRepository
import com.example.data.repository.VideoRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface WatchUiState {
    data object Loading : WatchUiState
    data class Ready(val video: Video) : WatchUiState
    data class Error(val message: String) : WatchUiState
}

class WatchViewModel(
    private val videoRepository: VideoRepository,
    private val userChannelRepository: UserChannelRepository,
    private val moderationRepository: ModerationMonetizationRepository,
    private val currentUserId: String,
    private val videoId: String
) : ViewModel() {

    private var hasSubmittedVerifiedView = false
    private var observedCreatorUid: String? = null

    val watchState: StateFlow<WatchUiState> = videoRepository.observeVideoById(videoId)
        .map { video ->
            if (video == null) WatchUiState.Error("Video not found or unavailable.")
            else WatchUiState.Ready(video)
        }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing video $videoId", error)
            emit(WatchUiState.Error(error.unwrapFirestoreMessage("Failed to load video.")))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), WatchUiState.Loading)

    val userReaction: StateFlow<String?> = videoRepository.observeUserReaction(videoId)
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing reaction", error)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val comments: StateFlow<List<Comment>> = videoRepository.observeComments(videoId)
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing comments", error)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _creatorChannel = MutableStateFlow<CreatorChannel?>(null)
    val creatorChannel: StateFlow<CreatorChannel?> = _creatorChannel.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    fun loadCreatorChannel(ownerUid: String) {
        if (observedCreatorUid == ownerUid || ownerUid.isBlank()) return
        observedCreatorUid = ownerUid
        viewModelScope.launch {
            userChannelRepository.observeCreatorChannel(ownerUid)
                .catch { if (it is CancellationException) throw it }
                .collect { _creatorChannel.value = it }
        }
    }

    /**
     * Evaluates active watch progress and records an authentic view only when:
     * - Viewer is NOT the video creator.
     * - Real active playback meets minimum watch threshold.
     * - Backend dedupes atomically at videos/{videoId}/views/{uid}.
     */
    fun onPlaybackProgress(video: Video, accumulatedActivePlaybackMs: Long, videoDurationMs: Long) {
        if (hasSubmittedVerifiedView) return
        if (!EngagementWatchPolicy.isEligibleForOriginalView(
                viewerUid = currentUserId,
                ownerUid = video.ownerUid,
                accumulatedActivePlaybackMs = accumulatedActivePlaybackMs,
                videoDurationMs = videoDurationMs,
                isShort = video.isShort
            )
        ) {
            return
        }
        hasSubmittedVerifiedView = true
        viewModelScope.launch {
            videoRepository.recordVerifiedView(
                videoId = video.id,
                ownerUid = video.ownerUid,
                watchDurationMs = accumulatedActivePlaybackMs,
                videoDurationMs = videoDurationMs,
                isShort = video.isShort
            )
        }
    }

    fun recordVerifiedShare(videoIdToShare: String = videoId, shareChannel: String = "system_share") {
        if (videoIdToShare.isBlank()) return
        viewModelScope.launch {
            videoRepository.recordVerifiedShare(videoIdToShare, shareChannel)
                .onSuccess { newlyCounted ->
                    if (newlyCounted && videoIdToShare == videoId) {
                        _actionMessage.value = "Video link shared."
                    }
                }
        }
    }

    fun toggleLike(video: Video, actorName: String) {
        viewModelScope.launch {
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
                    _actionMessage.value = e.unwrapFirestoreMessage("Could not update like.")
                }
        }
    }

    fun toggleDislike(video: Video) {
        viewModelScope.launch {
            videoRepository.toggleReaction(video.id, "dislike")
                .onFailure { e ->
                    _actionMessage.value = e.unwrapFirestoreMessage("Could not update reaction.")
                }
        }
    }

    fun addComment(
        video: Video,
        authorName: String,
        authorAvatarUrl: String?,
        text: String,
        parentCommentId: String? = null,
        replyToAuthorUid: String? = null,
        onDone: () -> Unit = {}
    ) {
        viewModelScope.launch {
            videoRepository.addComment(
                videoId = video.id,
                authorName = authorName,
                authorAvatarUrl = authorAvatarUrl,
                text = text,
                parentCommentId = parentCommentId
            ).onSuccess {
                onDone()
                if (parentCommentId != null && replyToAuthorUid != null && replyToAuthorUid != currentUserId) {
                    userChannelRepository.sendNotification(
                        recipientUid = replyToAuthorUid,
                        type = "reply",
                        title = "New Reply",
                        body = "$authorName replied to your comment on \"${video.title}\".",
                        actorName = authorName,
                        targetVideoId = video.id
                    )
                } else if (video.ownerUid != currentUserId) {
                    userChannelRepository.sendNotification(
                        recipientUid = video.ownerUid,
                        type = "comment",
                        title = "New Comment",
                        body = "$authorName commented on \"${video.title}\".",
                        actorName = authorName,
                        targetVideoId = video.id
                    )
                }
            }.onFailure { e ->
                _actionMessage.value = e.unwrapFirestoreMessage("Failed to post comment.")
            }
        }
    }

    fun editComment(
        commentId: String,
        newText: String,
        onDone: () -> Unit = {}
    ) {
        viewModelScope.launch {
            videoRepository.updateComment(videoId, commentId, newText)
                .onSuccess {
                    _actionMessage.value = "Comment updated."
                    onDone()
                }
                .onFailure { e ->
                    _actionMessage.value = e.unwrapFirestoreMessage("Failed to edit comment.")
                }
        }
    }

    fun deleteComment(commentId: String) {
        viewModelScope.launch {
            videoRepository.deleteComment(videoId, commentId)
                .onSuccess { _actionMessage.value = "Comment deleted." }
                .onFailure { e -> _actionMessage.value = e.unwrapFirestoreMessage("Failed to delete comment.") }
        }
    }

    fun reportContent(targetType: String, targetId: String, reason: String, details: String) {
        viewModelScope.launch {
            moderationRepository.submitReport(
                targetType = targetType,
                targetId = targetId,
                parentVideoId = videoId,
                reason = reason,
                details = details
            ).onSuccess {
                _actionMessage.value = "Report submitted."
            }.onFailure { e ->
                _actionMessage.value = e.unwrapFirestoreMessage("Failed to submit report.")
            }
        }
    }

    fun updateVideoDetails(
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
                _actionMessage.value = "Video details updated."
                onComplete()
            }.onFailure { e ->
                _actionMessage.value = e.unwrapFirestoreMessage("Failed to update video details.")
            }
        }
    }

    fun deleteVideo(ownerUid: String, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            videoRepository.deleteVideo(videoId, ownerUid)
                .onSuccess {
                    _actionMessage.value = "Video deleted."
                    onDeleted()
                }
                .onFailure { e ->
                    _actionMessage.value = e.unwrapFirestoreMessage("Failed to delete video.")
                }
        }
    }

    fun clearMessage() {
        _actionMessage.value = null
    }

    private companion object {
        const val TAG = "WatchVM"
    }
}
