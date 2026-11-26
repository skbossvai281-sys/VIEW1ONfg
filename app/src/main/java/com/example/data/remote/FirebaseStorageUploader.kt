package com.example.data.remote

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.security.SecuritySanitizer
import com.example.editor.Media3VideoNormalizer
import com.example.editor.NormalizedVideoAsset
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.storage.StorageException
import com.google.firebase.storage.UploadTask
import com.google.firebase.storage.storage
import com.google.firebase.storage.storageMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

enum class UploadMediaKind {
    IMAGE,
    VIDEO
}

data class InspectedMediaFile(
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val durationSeconds: Long,
    val mediaKind: UploadMediaKind,
    val isValid: Boolean,
    val validationError: String? = null,
    val width: Long = 0L,
    val height: Long = 0L
) {
    fun formattedSize(): String {
        if (sizeBytes <= 0L) return "Unknown size"
        val kb = sizeBytes / 1024.0
        val mb = kb / 1024.0
        return if (mb >= 1.0) {
            String.format(Locale.US, "%.1f MB", mb)
        } else {
            String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
        }
    }
}

data class FirebaseMediaUploadResult(
    val mediaUrl: String,
    val thumbnailUrl: String?,
    val durationSeconds: Long,
    val fileSizeBytes: Long,
    val mimeType: String,
    val fileName: String,
    val width: Long = 0L,
    val height: Long = 0L
)

class FirebaseStorageUploader(
    private val videoNormalizer: suspend (Context, Uri, String) -> NormalizedVideoAsset =
        { ctx, uri, mime -> Media3VideoNormalizer.normalizeToH264AacMp4IfNeeded(ctx, uri, mime) }
) {
    private val activeTaskRef = AtomicReference<UploadTask?>(null)

    fun cancelActiveUpload() {
        activeTaskRef.getAndSet(null)?.cancel()
    }

    companion object {
        const val MAX_IMAGE_BYTES: Long = 15L * 1024L * 1024L
        const val MAX_VIDEO_BYTES: Long = 100L * 1024L * 1024L

        val SUPPORTED_IMAGE_MIMES = setOf(
            "image/jpeg",
            "image/jpg",
            "image/png",
            "image/webp",
            "image/heic",
            "image/gif"
        )

        val SUPPORTED_VIDEO_MIMES = setOf(
            "video/mp4",
            "video/quicktime",
            "video/webm",
            "video/3gpp",
            "video/x-matroska"
        )
    }

    fun inspectMedia(
        context: Context,
        uri: Uri,
        expectedKind: UploadMediaKind
    ): InspectedMediaFile {
        val resolver = context.contentResolver
        val rawName = queryFileName(context, uri)
            ?: uri.lastPathSegment?.substringAfterLast('/')
            ?: if (expectedKind == UploadMediaKind.VIDEO) "upload.mp4" else "upload.jpg"
        val rawSize = queryFileSize(context, uri).coerceAtLeast(0L)
        val rawDetectedMime = resolver.getType(uri) ?: inferMimeFromExtension(rawName, expectedKind)
        val detectedMime = Media3VideoNormalizer.normalizeMimeBase(rawDetectedMime)

        var validationError = when (expectedKind) {
            UploadMediaKind.IMAGE -> when {
                rawSize <= 0L ->
                    "Selected image is empty or could not be captured. Please try again."
                detectedMime !in SUPPORTED_IMAGE_MIMES ->
                    "Unsupported image format ($detectedMime). Use JPG, PNG, WebP, HEIC, or GIF."
                rawSize > MAX_IMAGE_BYTES ->
                    "Image is too large (${formatBytes(rawSize)}). Maximum allowed is 15 MB."
                else -> null
            }
            UploadMediaKind.VIDEO -> when {
                rawSize <= 0L ->
                    "Selected video is empty or recording failed. Please record again or pick a video from Gallery."
                detectedMime !in SUPPORTED_VIDEO_MIMES ->
                    "Unsupported video format ($detectedMime). Use MP4, MOV, WebM, or 3GP."
                rawSize > MAX_VIDEO_BYTES ->
                    "Video is too large (${formatBytes(rawSize)}). Maximum allowed is 100 MB."
                else -> null
            }
        }

        if (validationError == null) {
            val magicResult = SecuritySanitizer.inspectUriHeader(
                context = context,
                uri = uri,
                declaredMime = detectedMime,
                expectedIsVideo = expectedKind == UploadMediaKind.VIDEO
            )
            if (!magicResult.isValid) {
                validationError = magicResult.reason ?: "File content failed binary signature verification."
            }
        }

        val videoMeta = if (expectedKind == UploadMediaKind.VIDEO && validationError == null) {
            extractVideoMetadata(context, uri)
        } else {
            Triple(0L, 0L, 0L)
        }

        return InspectedMediaFile(
            fileName = rawName,
            mimeType = detectedMime,
            sizeBytes = rawSize,
            durationSeconds = videoMeta.first,
            mediaKind = expectedKind,
            isValid = validationError == null,
            validationError = validationError,
            width = videoMeta.second,
            height = videoMeta.third
        )
    }

    suspend fun uploadImage(
        context: Context,
        imageUri: Uri,
        onProgress: (Float) -> Unit
    ): Result<FirebaseMediaUploadResult> = withContext(Dispatchers.IO) {
        runCatching {
            val uid = Firebase.auth.currentUser?.uid
                ?: error("Authentication required before uploading media.")
            val inspected = inspectMedia(context, imageUri, UploadMediaKind.IMAGE)
            require(inspected.isValid) { inspected.validationError ?: "Invalid image file." }

            val ext = extensionForMime(inspected.mimeType, "jpg")
            val objectPath = "uploads/$uid/images/${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.$ext"
            val ref = Firebase.storage.reference.child(objectPath)
            val metadata = storageMetadata { contentType = inspected.mimeType }

            val uploadTask = ref.putFile(imageUri, metadata)
            activeTaskRef.set(uploadTask)
            uploadTask.addOnProgressListener { snap ->
                val total = snap.totalByteCount
                if (total > 0L) {
                    val progress = (snap.bytesTransferred.toFloat() / total.toFloat()).coerceIn(0.05f, 0.95f)
                    onProgress(progress)
                }
            }
            try {
                uploadTask.await()
            } catch (e: Exception) {
                throw mapStorageFailure(e)
            } finally {
                activeTaskRef.compareAndSet(uploadTask, null)
            }
            val downloadUrl = ref.downloadUrl.await().toString()
            require(SecuritySanitizer.validateSafeHttpsUrl(downloadUrl).isValid) {
                "Uploaded image URL failed safety verification."
            }
            onProgress(1f)

            FirebaseMediaUploadResult(
                mediaUrl = downloadUrl,
                thumbnailUrl = null,
                durationSeconds = 0L,
                fileSizeBytes = inspected.sizeBytes,
                mimeType = inspected.mimeType,
                fileName = inspected.fileName
            )
        }
    }

    suspend fun uploadVideoWithThumbnail(
        context: Context,
        videoUri: Uri,
        customThumbnailUri: Uri? = null,
        onProgress: (Float) -> Unit
    ): Result<FirebaseMediaUploadResult> = withContext(Dispatchers.IO) {
        runCatching {
            val uid = Firebase.auth.currentUser?.uid
                ?: error("Authentication required before uploading media.")
            val inspected = inspectMedia(context, videoUri, UploadMediaKind.VIDEO)
            require(inspected.isValid) { inspected.validationError ?: "Invalid video file." }

            onProgress(0.03f)
            val normalizedAsset = videoNormalizer(context, videoUri, inspected.mimeType)
            val effectiveUri = normalizedAsset.uri
            val effectiveMime = Media3VideoNormalizer.normalizeMimeBase(normalizedAsset.mimeType)
                .ifBlank { inspected.mimeType }
            val effectiveSize = if (normalizedAsset.wasTranscoded) {
                normalizedAsset.tempFileToDelete?.length()?.takeIf { it > 0L } ?: inspected.sizeBytes
            } else {
                inspected.sizeBytes
            }
            val normalizedMeta = extractVideoMetadata(context, effectiveUri)
            val effectiveDuration = if (inspected.durationSeconds > 0L) {
                inspected.durationSeconds
            } else {
                normalizedMeta.first
            }
            val effectiveWidth = if (normalizedMeta.second > 0L) normalizedMeta.second else inspected.width
            val effectiveHeight = if (normalizedMeta.third > 0L) normalizedMeta.third else inspected.height

            try {
                val ext = Media3VideoNormalizer.resolvedUploadExtension(effectiveMime, "mp4")
                val batchId = "${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}"
                val videoRef = Firebase.storage.reference.child("uploads/$uid/videos/$batchId.$ext")
                val videoMetadata = storageMetadata { contentType = effectiveMime }

                val uploadTask = videoRef.putFile(effectiveUri, videoMetadata)
                activeTaskRef.set(uploadTask)
                uploadTask.addOnProgressListener { snap ->
                    val total = snap.totalByteCount
                    if (total > 0L) {
                        val progress = (snap.bytesTransferred.toFloat() / total.toFloat()) * 0.85f
                        onProgress(progress.coerceIn(0.04f, 0.85f))
                    }
                }
                try {
                    uploadTask.await()
                } catch (e: Exception) {
                    throw mapStorageFailure(e)
                } finally {
                    activeTaskRef.compareAndSet(uploadTask, null)
                }
                val videoDownloadUrl = videoRef.downloadUrl.await().toString()
                require(SecuritySanitizer.validateSafeHttpsUrl(videoDownloadUrl).isValid) {
                    "Uploaded video URL failed safety verification."
                }
                onProgress(0.88f)

                val thumbnailDownloadUrl = if (customThumbnailUri != null) {
                    val thumbInspect = inspectMedia(context, customThumbnailUri, UploadMediaKind.IMAGE)
                    require(thumbInspect.isValid) { thumbInspect.validationError ?: "Invalid thumbnail image." }
                    val thumbExt = extensionForMime(thumbInspect.mimeType, "jpg")
                    val thumbRef = Firebase.storage.reference.child("uploads/$uid/thumbnails/${batchId}_thumb.$thumbExt")
                    val thumbMeta = storageMetadata { contentType = thumbInspect.mimeType }
                    thumbRef.putFile(customThumbnailUri, thumbMeta).await()
                    thumbRef.downloadUrl.await().toString()
                } else {
                    extractAndUploadAutoThumbnail(context, uid, batchId, effectiveUri)
                }

                onProgress(1f)

                FirebaseMediaUploadResult(
                    mediaUrl = videoDownloadUrl,
                    thumbnailUrl = thumbnailDownloadUrl,
                    durationSeconds = effectiveDuration,
                    fileSizeBytes = effectiveSize,
                    mimeType = effectiveMime,
                    fileName = if (normalizedAsset.wasTranscoded) {
                        "${inspected.fileName.substringBeforeLast('.')}.mp4"
                    } else {
                        inspected.fileName
                    },
                    width = effectiveWidth,
                    height = effectiveHeight
                )
            } finally {
                normalizedAsset.tempFileToDelete?.let { tempFile: File ->
                    runCatching { tempFile.delete() }
                }
            }
        }
    }

    private suspend fun extractAndUploadAutoThumbnail(
        context: Context,
        uid: String,
        batchId: String,
        videoUri: Uri
    ): String? = runCatching {
        val retriever = MediaMetadataRetriever()
        val bitmap: Bitmap? = try {
            retriever.setDataSource(context, videoUri)
            retriever.getFrameAtTime(1_000_000L) ?: retriever.getFrameAtTime(0L)
        } finally {
            runCatching { retriever.release() }
        }
        if (bitmap == null) return@runCatching null

        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 85, baos)
        val bytes = baos.toByteArray()
        bitmap.recycle()

        val thumbRef = Firebase.storage.reference.child("uploads/$uid/thumbnails/${batchId}_auto.jpg")
        val thumbMeta = storageMetadata { contentType = "image/jpeg" }
        thumbRef.putBytes(bytes, thumbMeta).await()
        thumbRef.downloadUrl.await().toString()
    }.getOrNull()

    private fun extractVideoMetadata(context: Context, uri: Uri): Triple<Long, Long, Long> {
        return runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                val rawWidth = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    ?.toLongOrNull() ?: 0L
                val rawHeight = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    ?.toLongOrNull() ?: 0L
                val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                    ?.toIntOrNull() ?: 0
                val isSwapped = rotation == 90 || rotation == 270
                val width = if (isSwapped) rawHeight else rawWidth
                val height = if (isSwapped) rawWidth else rawHeight
                Triple((durationMs / 1000L).coerceAtLeast(0L), width.coerceAtLeast(0L), height.coerceAtLeast(0L))
            } finally {
                runCatching { retriever.release() }
            }
        }.getOrDefault(Triple(0L, 0L, 0L))
    }

    private fun queryFileName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        }.getOrNull()
    }

    private fun queryFileSize(context: Context, uri: Uri): Long {
        val fromProvider = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else -1L }
                ?: -1L
        }.getOrDefault(-1L)
        if (fromProvider > 0L) return fromProvider
        return runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
        }.getOrDefault(0L)
    }

    private fun inferMimeFromExtension(fileName: String, expectedKind: UploadMediaKind): String {
        val lower = fileName.lowercase(Locale.US)
        return when {
            lower.endsWith(".png") -> "image/png"
            lower.endsWith(".webp") -> "image/webp"
            lower.endsWith(".heic") -> "image/heic"
            lower.endsWith(".gif") -> "image/gif"
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg"
            lower.endsWith(".mov") -> "video/quicktime"
            lower.endsWith(".webm") -> "video/webm"
            lower.endsWith(".3gp") -> "video/3gpp"
            lower.endsWith(".mkv") -> "video/x-matroska"
            lower.endsWith(".mp4") -> "video/mp4"
            expectedKind == UploadMediaKind.VIDEO -> "video/mp4"
            else -> "image/jpeg"
        }
    }

    private fun extensionForMime(mime: String, fallback: String): String {
        return when (mime.lowercase(Locale.US)) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/heic" -> "heic"
            "image/gif" -> "gif"
            "image/jpeg", "image/jpg" -> "jpg"
            "video/quicktime" -> "mov"
            "video/webm" -> "webm"
            "video/3gpp" -> "3gp"
            "video/x-matroska" -> "mkv"
            "video/mp4" -> "mp4"
            else -> fallback
        }
    }

    private fun formatBytes(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f MB", mb)
    }

    private fun mapStorageFailure(error: Exception): Exception {
        val storageEx = generateSequence(error as Throwable) { it.cause }
            .filterIsInstance<StorageException>()
            .firstOrNull()
        val is404 = storageEx != null && (
            storageEx.httpResultCode == 404 ||
                storageEx.errorCode == StorageException.ERROR_OBJECT_NOT_FOUND ||
                storageEx.errorCode == StorageException.ERROR_BUCKET_NOT_FOUND
            )
        return if (is404) {
            IllegalStateException(
                "Firebase Storage bucket is not initialized (HTTP 404). Enable Storage in Firebase Console or configure Cloudinary."
            )
        } else {
            error
        }
    }
}
