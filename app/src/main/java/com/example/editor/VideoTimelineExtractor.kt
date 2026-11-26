package com.example.editor

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class InspectedClipMetadata(
    val fileName: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val sizeBytes: Long
)

object VideoTimelineExtractor {

    suspend fun inspectVideoClip(
        context: Context,
        uri: Uri
    ): Result<InspectedClipMetadata> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "clip_${System.currentTimeMillis()}.mp4"
            var fileSize = 0L
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) c.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                    if (sizeIdx >= 0) fileSize = c.getLong(sizeIdx).coerceAtLeast(0L)
                }
            }
            if (fileSize <= 0L && uri.scheme == "file") {
                uri.path?.let { fileSize = File(it).length().coerceAtLeast(0L) }
            }

            val retriever = MediaMetadataRetriever()
            var durationMs = 0L
            var width = 1080
            var height = 1920
            try {
                retriever.setDataSource(context, uri)
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()?.coerceAtLeast(500L) ?: 5_000L
                width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    ?.toIntOrNull()?.coerceAtLeast(1) ?: 1080
                height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    ?.toIntOrNull()?.coerceAtLeast(1) ?: 1920
            } finally {
                runCatching { retriever.release() }
            }

            InspectedClipMetadata(
                fileName = displayName,
                durationMs = durationMs,
                width = width,
                height = height,
                sizeBytes = fileSize
            )
        }
    }

    /**
     * Extracts downsampled JPEG filmstrip thumbnails into cacheDir so even large 4K/100MB videos
     * use minimal heap memory.
     */
    suspend fun extractTimelineFrames(
        context: Context,
        clip: VideoClipSegment,
        frameCount: Int = 8
    ): List<EditorTimelineFrame> = withContext(Dispatchers.IO) {
        val framesDir = File(context.cacheDir, "nova_timeline_frames").apply { mkdirs() }
        val result = mutableListOf<EditorTimelineFrame>()
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, clip.parsedUri())
            val startUs = clip.trimStartMs.coerceAtLeast(0L) * 1000L
            val spanMs = clip.trimmedSourceDurationMs.coerceAtLeast(250L)
            val safeCount = frameCount.coerceIn(3, 14)

            for (i in 0 until safeCount) {
                val frac = if (safeCount == 1) 0f else i.toFloat() / (safeCount - 1).toFloat()
                val timeUs = startUs + (spanMs * 1000f * frac).toLong()
                val frameBitmap = fetchScaledFrame(retriever, timeUs, 144, 144)
                if (frameBitmap != null) {
                    val outFile = File(framesDir, "frame_${clip.id.take(8)}_${i}_${UUID.randomUUID().toString().take(4)}.jpg")
                    FileOutputStream(outFile).use { fos ->
                        frameBitmap.compress(Bitmap.CompressFormat.JPEG, 70, fos)
                    }
                    frameBitmap.recycle()
                    result.add(
                        EditorTimelineFrame(
                            clipId = clip.id,
                            timestampMs = timeUs / 1000L,
                            filePath = outFile.absolutePath
                        )
                    )
                }
            }
        } catch (_: Throwable) {
            // Leave graceful empty list if codec cannot seek frames on a particular test/device
        } finally {
            runCatching { retriever.release() }
        }
        result
    }

    suspend fun captureThumbnailFrame(
        context: Context,
        clip: VideoClipSegment,
        sourceTimeMs: Long
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val thumbDir = File(context.cacheDir, "nova_thumbnails").apply { mkdirs() }
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, clip.parsedUri())
                val clampedMs = sourceTimeMs.coerceIn(0L, clip.sourceDurationMs.coerceAtLeast(1L))
                val bitmap = fetchScaledFrame(retriever, clampedMs * 1000L, 720, 720)
                    ?: error("Unable to capture video frame at ${clampedMs}ms.")
                val outFile = File(thumbDir, "thumb_${System.currentTimeMillis()}.jpg")
                FileOutputStream(outFile).use { fos ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 90, fos)
                }
                bitmap.recycle()
                outFile.absolutePath
            } finally {
                runCatching { retriever.release() }
            }
        }
    }

    suspend fun queryAudioDisplayName(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "Music Track"
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) c.getString(idx)?.takeIf { it.isNotBlank() }?.let { name = it }
            }
        }
        name
    }

    private fun fetchScaledFrame(
        retriever: MediaMetadataRetriever,
        timeUs: Long,
        targetWidth: Int,
        targetHeight: Int
    ): Bitmap? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            runCatching {
                retriever.getScaledFrameAtTime(
                    timeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    targetWidth,
                    targetHeight
                )
            }.getOrNull()
        } else {
            val raw = runCatching {
                retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }.getOrNull() ?: return null
            val scaled = Bitmap.createScaledBitmap(raw, targetWidth, targetHeight, true)
            if (scaled != raw) raw.recycle()
            scaled
        }
    }
}
