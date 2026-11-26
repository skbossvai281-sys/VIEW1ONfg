package com.example.ui.viewmodel

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.Video
import com.example.data.remote.CloudinaryUploader
import com.example.data.remote.FirebaseStorageUploader
import com.example.data.remote.UploadMediaKind
import com.example.data.remote.unwrapFirestoreMessage
import com.example.data.repository.ChannelInteractionRepository
import com.example.data.repository.VideoRepository
import com.example.data.repository.isNetworkAvailable
import com.example.data.security.SecuritySanitizer
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

data class UploadUiState(
    val selectedMediaKind: UploadMediaKind = UploadMediaKind.VIDEO,
    val selectedVideoUri: Uri? = null,
    val selectedThumbnailUri: Uri? = null,
    val directVideoUrl: String = "",
    val fileName: String? = null,
    val fileSizeBytes: Long = 0L,
    val formattedFileSize: String? = null,
    val mimeType: String? = null,
    val title: String = "",
    val description: String = "",
    val hashtagsInput: String = "",
    val thumbnailUrl: String = "",
    val category: String = "Entertainment",
    val tagsInput: String = "",
    val visibility: String = "public",
    val isShort: Boolean = false,
    val musicTitle: String = "",
    val detectedDurationSeconds: Long = 0L,
    val detectedWidth: Long = 0L,
    val detectedHeight: Long = 0L,
    val isUploading: Boolean = false,
    val uploadProgress: Float = 0f,
    val statusLabel: String = "Preparing upload...",
    val errorMessage: String? = null,
    val errorNonce: Int = 0,
    val canRetryLastFailure: Boolean = false,
    val publishedVideoId: String? = null,
    val publishedPostId: String? = null,
    val isCloudinaryConfigured: Boolean = false
)

class UploadViewModel(
    private val videoRepository: VideoRepository,
    private val cloudinaryUploader: CloudinaryUploader = CloudinaryUploader(),
    private val firebaseStorageUploader: FirebaseStorageUploader = FirebaseStorageUploader(),
    private val channelInteractionRepository: ChannelInteractionRepository? = null
) : ViewModel() {

    private val _state = MutableStateFlow(
        UploadUiState(isCloudinaryConfigured = cloudinaryUploader.isConfigured())
    )
    val state: StateFlow<UploadUiState> = _state.asStateFlow()

    // Atomic duplicate-submission guard in addition to state.isUploading
    private var activeSubmissionLock = false
    private var activeUploadJob: Job? = null
    private var userCancelledUpload = false

    fun cancelUpload() {
        if (!_state.value.isUploading && !activeSubmissionLock) return
        userCancelledUpload = true
        firebaseStorageUploader.cancelActiveUpload()
        cloudinaryUploader.cancelActiveUpload()
        activeUploadJob?.cancel()
        activeUploadJob = null
        activeSubmissionLock = false
        _state.update {
            it.copy(
                isUploading = false,
                uploadProgress = 0f,
                statusLabel = "Upload cancelled.",
                errorMessage = "Upload cancelled by user.",
                errorNonce = it.errorNonce + 1,
                canRetryLastFailure = true
            )
        }
    }

    fun setSelectedMedia(
        context: Context,
        uri: Uri?,
        mediaKind: UploadMediaKind
    ) {
        if (uri == null) return
        val inspected = firebaseStorageUploader.inspectMedia(context, uri, mediaKind)
        if (!inspected.isValid) {
            _state.update {
                it.copy(
                    selectedMediaKind = mediaKind,
                    selectedVideoUri = null,
                    fileName = inspected.fileName,
                    fileSizeBytes = inspected.sizeBytes,
                    formattedFileSize = inspected.formattedSize(),
                    mimeType = inspected.mimeType,
                    errorMessage = inspected.validationError ?: "Unsupported file.",
                    errorNonce = it.errorNonce + 1,
                    canRetryLastFailure = false
                )
            }
            return
        }

        _state.update {
            it.copy(
                selectedMediaKind = mediaKind,
                selectedVideoUri = uri,
                fileName = inspected.fileName,
                fileSizeBytes = inspected.sizeBytes,
                formattedFileSize = inspected.formattedSize(),
                mimeType = inspected.mimeType,
                detectedDurationSeconds = inspected.durationSeconds,
                detectedWidth = inspected.width,
                detectedHeight = inspected.height,
                isShort = mediaKind == UploadMediaKind.VIDEO && inspected.durationSeconds in 1L..60L,
                errorMessage = null,
                canRetryLastFailure = false
            )
        }
    }

    fun setSelectedVideo(context: Context, uri: Uri?) {
        if (uri == null) return
        setSelectedMedia(context, uri, UploadMediaKind.VIDEO)
    }

    fun setSelectedThumbnail(context: Context, uri: Uri?) {
        if (uri == null) return
        val inspected = firebaseStorageUploader.inspectMedia(context, uri, UploadMediaKind.IMAGE)
        if (!inspected.isValid) {
            _state.update {
                it.copy(
                    errorMessage = inspected.validationError ?: "Invalid thumbnail image.",
                    errorNonce = it.errorNonce + 1
                )
            }
            return
        }
        _state.update {
            it.copy(
                selectedThumbnailUri = uri,
                errorMessage = null
            )
        }
    }

    fun clearSelectedMedia() {
        _state.update {
            it.copy(
                selectedVideoUri = null,
                selectedThumbnailUri = null,
                directVideoUrl = "",
                fileName = null,
                fileSizeBytes = 0L,
                formattedFileSize = null,
                mimeType = null,
                detectedDurationSeconds = 0L,
                detectedWidth = 0L,
                detectedHeight = 0L,
                errorMessage = null,
                canRetryLastFailure = false
            )
        }
    }

    fun updateMediaKind(kind: UploadMediaKind) = _state.update {
        it.copy(
            selectedMediaKind = kind,
            selectedThumbnailUri = if (kind == UploadMediaKind.IMAGE) null else it.selectedThumbnailUri,
            errorMessage = null
        )
    }

    fun updateDirectUrl(url: String) = _state.update { it.copy(directVideoUrl = url, errorMessage = null) }
    fun updateTitle(value: String) = _state.update { it.copy(title = value, errorMessage = null) }
    fun updateDescription(value: String) = _state.update { it.copy(description = value, errorMessage = null) }
    fun updateHashtags(value: String) = _state.update { it.copy(hashtagsInput = value, errorMessage = null) }
    fun updateThumbnailUrl(value: String) = _state.update { it.copy(thumbnailUrl = value) }
    fun updateCategory(value: String) = _state.update { it.copy(category = value) }
    fun updateTags(value: String) = _state.update { it.copy(tagsInput = value) }
    fun updateVisibility(value: String) = _state.update { it.copy(visibility = value) }
    fun updateIsShort(value: Boolean) = _state.update { it.copy(isShort = value) }
    fun updateMusicTitle(value: String) = _state.update { it.copy(musicTitle = value) }

    fun resetUpload() {
        activeSubmissionLock = false
        _state.value = UploadUiState(isCloudinaryConfigured = cloudinaryUploader.isConfigured())
    }

    fun publishVideo(
        context: Context,
        ownerUid: String,
        creatorName: String,
        creatorAvatarUrl: String?,
        uploadsEnabled: Boolean,
        publicUserId: String? = null
    ) {
        publishMedia(
            context = context,
            ownerUid = ownerUid,
            publicUserId = publicUserId,
            creatorName = creatorName,
            creatorAvatarUrl = creatorAvatarUrl,
            uploadsEnabled = uploadsEnabled
        )
    }

    fun publishMedia(
        context: Context,
        ownerUid: String,
        publicUserId: String?,
        creatorName: String,
        creatorAvatarUrl: String?,
        uploadsEnabled: Boolean
    ) {
        val current = _state.value
        if (current.isUploading || activeSubmissionLock) return

        val authenticatedUid = Firebase.auth.currentUser?.uid ?: ownerUid
        if (authenticatedUid.isBlank()) {
            triggerError("Sign in required before uploading media.", canRetry = false)
            return
        }
        if (!uploadsEnabled) {
            triggerError("Media uploads are temporarily paused by platform administration.", canRetry = false)
            return
        }
        if (!isNetworkAvailable(context)) {
            triggerError("No internet connection. Connect to Wi-Fi or mobile data and retry.", canRetry = true)
            return
        }

        val uri = current.selectedVideoUri
        val directUrl = current.directVideoUrl.trim()
        if (uri == null) {
            val urlCheck = SecuritySanitizer.validateSafeHttpsUrl(directUrl)
            if (!urlCheck.isValid) {
                triggerError(
                    urlCheck.reason ?: "Choose a photo or video from Camera/Gallery, or provide a valid HTTPS media URL.",
                    canRetry = false
                )
                return
            }
        }
        val rawCustomThumbUrl = current.thumbnailUrl.trim()
        if (rawCustomThumbUrl.isNotEmpty()) {
            val thumbCheck = SecuritySanitizer.validateSafeHttpsUrl(rawCustomThumbUrl)
            if (!thumbCheck.isValid) {
                triggerError(thumbCheck.reason ?: "Thumbnail URL must be a safe HTTPS URL.", canRetry = false)
                return
            }
        }

        val cleanTitle = SecuritySanitizer.sanitizePlainText(current.title, 120)
        val cleanDescription = SecuritySanitizer.sanitizePlainText(current.description, 2000)

        if (current.selectedMediaKind == UploadMediaKind.VIDEO && cleanTitle.isEmpty()) {
            triggerError("Please enter a valid title for your video.", canRetry = false)
            return
        }
        if (current.selectedMediaKind == UploadMediaKind.IMAGE && cleanDescription.isEmpty()) {
            triggerError("Please write a caption for your photo post.", canRetry = false)
            return
        }

        if (uri != null) {
            val inspected = firebaseStorageUploader.inspectMedia(context, uri, current.selectedMediaKind)
            if (!inspected.isValid) {
                triggerError(inspected.validationError ?: "Invalid media file selected.", canRetry = false)
                return
            }
        }

        activeSubmissionLock = true
        userCancelledUpload = false
        activeUploadJob = viewModelScope.launch {
            try {
                _state.update {
                    it.copy(
                        isUploading = true,
                        uploadProgress = 0.04f,
                        statusLabel = if (current.selectedMediaKind == UploadMediaKind.IMAGE) {
                            "Uploading photo to Firebase Storage..."
                        } else {
                            "Uploading video to Firebase Storage..."
                        },
                        errorMessage = null,
                        canRetryLastFailure = false
                    )
                }

                val parsedHashtags = parseHashtags(current.hashtagsInput, current.description)
                val parsedTags = (current.tagsInput.split(",") + parsedHashtags)
                    .map { it.trim().trimStart('#').take(30) }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .take(15)

                val resolvedPublicUserId = publicUserId?.trim()?.ifBlank { null }
                    ?: "@creator"

                if (current.selectedMediaKind == UploadMediaKind.IMAGE) {
                    val finalImageUrl: String
                    val finalSize: Long?
                    val finalMime: String?

                    if (uri != null) {
                        val fbResult = firebaseStorageUploader.uploadImage(context, uri) { progress ->
                            _state.update {
                                it.copy(
                                    uploadProgress = (progress * 0.85f).coerceIn(0.05f, 0.88f),
                                    statusLabel = "Uploading photo..."
                                )
                            }
                        }
                        if (fbResult.isSuccess) {
                            val res = fbResult.getOrThrow()
                            finalImageUrl = res.mediaUrl
                            finalSize = res.fileSizeBytes
                            finalMime = res.mimeType
                        } else if (cloudinaryUploader.isConfigured()) {
                            val cldResult = cloudinaryUploader.uploadImage(context, uri) { progress ->
                                _state.update {
                                    it.copy(
                                        uploadProgress = (progress * 0.85f).coerceIn(0.05f, 0.88f),
                                        statusLabel = "Uploading photo..."
                                    )
                                }
                            }
                            if (cldResult.isFailure) {
                                triggerError(
                                    fbResult.exceptionOrNull()?.message
                                        ?: cldResult.exceptionOrNull()?.message
                                        ?: "Photo upload failed. Please retry.",
                                    canRetry = true
                                )
                                return@launch
                            }
                            finalImageUrl = cldResult.getOrThrow()
                            finalSize = current.fileSizeBytes.takeIf { it > 0L }
                            finalMime = current.mimeType ?: "image/jpeg"
                        } else {
                            triggerError(
                                fbResult.exceptionOrNull()?.message ?: "Photo upload to Firebase Storage failed.",
                                canRetry = true
                            )
                            return@launch
                        }
                    } else {
                        finalImageUrl = directUrl
                        finalSize = null
                        finalMime = "image/jpeg"
                    }

                    _state.update {
                        it.copy(uploadProgress = 0.92f, statusLabel = "Publishing to Cloud Firestore...")
                    }

                    val postRepo = channelInteractionRepository
                    if (postRepo == null) {
                        triggerError("Post publishing service is unavailable.", canRetry = true)
                        return@launch
                    }

                    postRepo.createChannelPost(
                        caption = cleanDescription,
                        imageUrl = finalImageUrl,
                        category = SecuritySanitizer.sanitizePlainText(current.category, 40).ifBlank { "General" },
                        authorName = SecuritySanitizer.sanitizePlainText(creatorName, 80).ifBlank { "VIEW1ON Creator" },
                        authorAvatarUrl = creatorAvatarUrl,
                        publicUserId = resolvedPublicUserId,
                        hashtags = parsedHashtags,
                        mediaType = "image",
                        fileSizeBytes = finalSize,
                        mimeType = finalMime
                    ).onSuccess { postId ->
                        _state.update {
                            it.copy(
                                isUploading = false,
                                uploadProgress = 1f,
                                statusLabel = "Published!",
                                publishedPostId = postId,
                                errorMessage = null,
                                canRetryLastFailure = false
                            )
                        }
                    }.onFailure { e ->
                        triggerError(e.unwrapFirestoreMessage("Failed to save post metadata."), canRetry = true)
                    }
                } else {
                    val finalVideoUrl: String
                    val finalOptimizedVideoUrl: String?
                    val finalHlsUrl: String?
                    val finalThumbUrl: String?
                    val finalDuration: Long
                    val finalWidth: Long?
                    val finalHeight: Long?
                    val finalSize: Long?
                    val finalMime: String?
                    val finalPublicId: String?
                    val finalProvider: String
                    val finalIntentId: String?

                    if (uri != null) {
                        var fbError: Throwable? = null
                        var cldError: Throwable? = null
                        var fbSuccess: com.example.data.remote.FirebaseMediaUploadResult? = null
                        var cldSuccess: com.example.data.remote.CloudinaryUploadResult? = null

                        if (cloudinaryUploader.isConfigured()) {
                            _state.update { it.copy(statusLabel = "Uploading video to Cloudinary...") }
                            val cldResult = cloudinaryUploader.uploadVideo(context, uri) { progress ->
                                _state.update {
                                    it.copy(uploadProgress = (progress * 0.88f).coerceIn(0.05f, 0.90f))
                                }
                            }
                            if (cldResult.isSuccess) {
                                cldSuccess = cldResult.getOrNull()
                            } else {
                                cldError = cldResult.exceptionOrNull()
                            }
                        }

                        if (cldSuccess == null && !userCancelledUpload) {
                            val fbResult = firebaseStorageUploader.uploadVideoWithThumbnail(
                                context = context,
                                videoUri = uri,
                                customThumbnailUri = current.selectedThumbnailUri
                            ) { progress ->
                                _state.update {
                                    it.copy(
                                        uploadProgress = (progress * 0.88f).coerceIn(0.05f, 0.90f),
                                        statusLabel = if (progress > 0.85f) "Uploading video thumbnail..." else "Uploading video..."
                                    )
                                }
                            }
                            if (fbResult.isSuccess) {
                                fbSuccess = fbResult.getOrNull()
                            } else {
                                fbError = fbResult.exceptionOrNull()
                            }
                        }

                        // Last fallback: signed Cloudinary via Cloud Functions even without BuildConfig preset
                        if (cldSuccess == null && fbSuccess == null && !cloudinaryUploader.isConfigured() && !userCancelledUpload) {
                            val cldResult = cloudinaryUploader.uploadVideo(context, uri) { progress ->
                                _state.update {
                                    it.copy(uploadProgress = (progress * 0.88f).coerceIn(0.05f, 0.90f))
                                }
                            }
                            if (cldResult.isSuccess) {
                                cldSuccess = cldResult.getOrNull()
                            } else {
                                cldError = cldResult.exceptionOrNull()
                            }
                        }

                        if (cldSuccess != null) {
                            finalVideoUrl = cldSuccess.secureUrl
                            finalOptimizedVideoUrl = cldSuccess.optimizedVideoUrl
                            finalHlsUrl = cldSuccess.hlsUrl
                            val customThumbUri = current.selectedThumbnailUri
                            finalThumbUrl = when {
                                current.thumbnailUrl.isNotBlank() -> current.thumbnailUrl.trim()
                                customThumbUri != null && !userCancelledUpload -> {
                                    _state.update {
                                        it.copy(
                                            uploadProgress = 0.90f,
                                            statusLabel = "Uploading custom thumbnail..."
                                        )
                                    }
                                    cloudinaryUploader.uploadImage(context, customThumbUri)
                                        .getOrNull()
                                        ?.takeIf { it.isNotBlank() && it != cldSuccess.secureUrl }
                                        ?: firebaseStorageUploader.uploadImage(context, customThumbUri) {}
                                            .getOrNull()
                                            ?.mediaUrl
                                            ?.takeIf { it.isNotBlank() && it != cldSuccess.secureUrl }
                                        ?: cldSuccess.thumbnailUrl
                                }
                                else -> cldSuccess.thumbnailUrl
                            }
                            finalDuration = if (cldSuccess.durationSeconds > 0) cldSuccess.durationSeconds else current.detectedDurationSeconds
                            finalWidth = cldSuccess.width.takeIf { it > 0L } ?: current.detectedWidth.takeIf { it > 0L }
                            finalHeight = cldSuccess.height.takeIf { it > 0L } ?: current.detectedHeight.takeIf { it > 0L }
                            finalSize = current.fileSizeBytes.takeIf { it > 0L }
                            finalMime = current.mimeType ?: "video/mp4"
                            finalPublicId = cldSuccess.publicId.ifBlank { null }
                            finalProvider = "cloudinary"
                            finalIntentId = cldSuccess.uploadIntentId
                        } else if (fbSuccess != null) {
                            finalVideoUrl = fbSuccess.mediaUrl
                            finalOptimizedVideoUrl = null
                            finalHlsUrl = null
                            finalThumbUrl = current.thumbnailUrl.trim().ifBlank { fbSuccess.thumbnailUrl }
                            finalDuration = if (fbSuccess.durationSeconds > 0) fbSuccess.durationSeconds else current.detectedDurationSeconds
                            finalWidth = fbSuccess.width.takeIf { it > 0L } ?: current.detectedWidth.takeIf { it > 0L }
                            finalHeight = fbSuccess.height.takeIf { it > 0L } ?: current.detectedHeight.takeIf { it > 0L }
                            finalSize = fbSuccess.fileSizeBytes
                            finalMime = fbSuccess.mimeType
                            finalPublicId = null
                            finalProvider = "firebase"
                            finalIntentId = "and_${UUID.randomUUID().toString().take(12)}"
                        } else {
                            if (!userCancelledUpload) {
                                val msg = fbError?.message
                                    ?: cldError?.message
                                    ?: "Video upload failed. Please try again."
                                triggerError(msg, canRetry = true)
                            }
                            return@launch
                        }
                    } else {
                        finalVideoUrl = directUrl
                        finalOptimizedVideoUrl = null
                        finalHlsUrl = if (directUrl.contains(".m3u8", ignoreCase = true)) directUrl else null
                        finalThumbUrl = current.thumbnailUrl.trim().ifBlank { null }
                        finalDuration = current.detectedDurationSeconds.coerceAtLeast(15L)
                        finalWidth = null
                        finalHeight = null
                        finalSize = null
                        finalMime = "video/mp4"
                        finalPublicId = null
                        finalProvider = "external"
                        finalIntentId = null
                    }

                    _state.update {
                        it.copy(uploadProgress = 0.94f, statusLabel = "Publishing video metadata...")
                    }

                    val newVideo = Video(
                        userId = authenticatedUid,
                        uid = authenticatedUid,
                        ownerUid = authenticatedUid,
                        publicUserId = resolvedPublicUserId,
                        creatorName = SecuritySanitizer.sanitizePlainText(creatorName, 80).ifBlank { "VIEW1ON Creator" },
                        creatorAvatarUrl = creatorAvatarUrl,
                        title = cleanTitle,
                        description = cleanDescription.ifBlank { null },
                        caption = cleanDescription.ifBlank { null },
                        videoUrl = finalVideoUrl,
                        optimizedVideoUrl = finalOptimizedVideoUrl,
                        hlsUrl = finalHlsUrl,
                        thumbnailUrl = finalThumbUrl,
                        publicId = finalPublicId,
                        uploadProvider = finalProvider,
                        uploadIntentId = finalIntentId,
                        category = SecuritySanitizer.sanitizePlainText(current.category, 40).ifBlank { "Entertainment" },
                        tags = parsedTags,
                        visibility = current.visibility,
                        isShort = current.isShort,
                        duration = finalDuration,
                        durationSeconds = finalDuration,
                        width = finalWidth,
                        height = finalHeight,
                        musicTitle = SecuritySanitizer.sanitizePlainText(current.musicTitle, 100).ifBlank { null },
                        fileSizeBytes = finalSize,
                        mimeType = finalMime,
                        processingStatus = "ready"
                    )

                    videoRepository.publishVideo(newVideo)
                        .onSuccess { videoId ->
                            _state.update {
                                it.copy(
                                    isUploading = false,
                                    uploadProgress = 1f,
                                    statusLabel = "Published!",
                                    publishedVideoId = videoId,
                                    errorMessage = null,
                                    canRetryLastFailure = false
                                )
                            }
                        }
                        .onFailure { e ->
                            if (!userCancelledUpload) {
                                triggerError(e.unwrapFirestoreMessage("Failed to save video metadata."), canRetry = true)
                            }
                        }
                }
            } catch (_: CancellationException) {
                if (!userCancelledUpload) {
                    triggerError("Upload cancelled.", canRetry = true)
                }
            } finally {
                activeSubmissionLock = false
                activeUploadJob = null
            }
        }
    }

    private fun triggerError(message: String, canRetry: Boolean) {
        activeSubmissionLock = false
        _state.update {
            it.copy(
                isUploading = false,
                errorMessage = message,
                errorNonce = it.errorNonce + 1,
                canRetryLastFailure = canRetry
            )
        }
    }

    private fun parseHashtags(hashtagsInput: String, caption: String): List<String> {
        val fromInput = hashtagsInput.split(",", " ", "\n")
            .map { it.trim().trimStart('#').lowercase(Locale.US) }
            .filter { it.isNotEmpty() }
        val fromCaption = Regex("#([a-zA-Z0-9_]{1,30})").findAll(caption)
            .map { it.groupValues[1].lowercase(Locale.US) }
            .toList()
        return (fromInput + fromCaption).distinct().take(20)
    }

    private fun extractDurationSeconds(context: Context, uri: Uri): Long {
        return try {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(context, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            retriever.release()
            (durationMs / 1000L).coerceAtLeast(0L)
        } catch (_: Exception) {
            0L
        }
    }
}
