package com.example.editor

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume

data class VideoTrackProfile(
    val videoMime: String? = null,
    val audioMime: String? = null,
    val hasTracks: Boolean = false
)

data class NormalizedVideoAsset(
    val uri: Uri,
    val mimeType: String,
    val tempFileToDelete: File? = null,
    val wasTranscoded: Boolean = false
)

/**
 * Inspects uploaded video containers/codecs and uses Media3 [Transformer] to transcode
 * non-MP4 or non-H.264/AAC streams into real H.264 + AAC `.mp4` assets for universal
 * Android ExoPlayer & Web HTML5 playback compatibility.
 */
@UnstableApi
object Media3VideoNormalizer {

    fun normalizeMimeBase(rawMime: String?): String {
        val base = rawMime.orEmpty()
            .substringBefore(';')
            .trim()
            .lowercase(Locale.US)
        return when (base) {
            "image/jpg" -> "image/jpeg"
            "video/m4v" -> "video/mp4"
            else -> base
        }
    }

    fun resolvedUploadExtension(baseMime: String, fallback: String = "mp4"): String {
        return when (normalizeMimeBase(baseMime)) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/heic" -> "heic"
            "image/gif" -> "gif"
            "image/jpeg" -> "jpg"
            "video/quicktime" -> "mov"
            "video/webm" -> "webm"
            "video/3gpp" -> "3gp"
            "video/x-matroska" -> "mkv"
            "video/mp4" -> "mp4"
            else -> fallback
        }
    }

    fun inspectVideoCodecs(context: Context, uri: Uri): VideoTrackProfile {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            var videoMime: String? = null
            var audioMime: String? = null
            val trackCount = extractor.trackCount
            for (i in 0 until trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME)?.lowercase(Locale.US) ?: continue
                if (mime.startsWith("video/") && videoMime == null) {
                    videoMime = mime
                } else if (mime.startsWith("audio/") && audioMime == null) {
                    audioMime = mime
                }
            }
            VideoTrackProfile(
                videoMime = videoMime,
                audioMime = audioMime,
                hasTracks = trackCount > 0
            )
        } catch (_: Throwable) {
            VideoTrackProfile()
        } finally {
            runCatching { extractor.release() }
        }
    }

    fun needsH264AacNormalization(
        baseMime: String,
        tracks: VideoTrackProfile
    ): Boolean {
        val normalizedContainer = normalizeMimeBase(baseMime)
        if (normalizedContainer != "video/mp4") {
            return true
        }
        if (!tracks.hasTracks) {
            return false
        }
        val videoOk = tracks.videoMime == null ||
            tracks.videoMime == MimeTypes.VIDEO_H264 ||
            tracks.videoMime == "video/avc"
        val audioOk = tracks.audioMime == null ||
            tracks.audioMime == MimeTypes.AUDIO_AAC ||
            tracks.audioMime == "audio/mp4a-latm"
        return !videoOk || !audioOk
    }

    suspend fun normalizeToH264AacMp4IfNeeded(
        context: Context,
        sourceUri: Uri,
        declaredMime: String
    ): NormalizedVideoAsset {
        val baseMime = normalizeMimeBase(declaredMime).ifBlank { "video/mp4" }
        val trackProfile = withContext(Dispatchers.IO) {
            inspectVideoCodecs(context, sourceUri)
        }
        if (!needsH264AacNormalization(baseMime, trackProfile)) {
            return NormalizedVideoAsset(
                uri = sourceUri,
                mimeType = baseMime,
                tempFileToDelete = null,
                wasTranscoded = false
            )
        }

        return withContext(Dispatchers.Main) {
            val outDir = File(context.cacheDir, "nova_normalized").apply { mkdirs() }
            outDir.listFiles()?.forEach { stale ->
                if (System.currentTimeMillis() - stale.lastModified() > 6L * 3600L * 1000L) {
                    runCatching { stale.delete() }
                }
            }
            val outFile = File(outDir, "NOVA_NORM_${System.currentTimeMillis()}.mp4")
            if (outFile.exists()) outFile.delete()

            val editedItem = EditedMediaItem.Builder(MediaItem.fromUri(sourceUri)).build()
            val sequence = EditedMediaItemSequence.Builder(listOf(editedItem)).build()
            val composition = Composition.Builder(listOf(sequence)).build()
            val encoderFactory = DefaultEncoderFactory.Builder(context)
                .setEnableFallback(true)
                .build()

            suspendCancellableCoroutine { continuation ->
                var activeTransformer: Transformer? = null
                val transformer = Transformer.Builder(context)
                    .setLooper(Looper.getMainLooper())
                    .setEncoderFactory(encoderFactory)
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            activeTransformer = null
                            if (continuation.isActive) {
                                if (outFile.exists() && outFile.length() > 0L) {
                                    continuation.resume(
                                        NormalizedVideoAsset(
                                            uri = Uri.fromFile(outFile),
                                            mimeType = MimeTypes.VIDEO_MP4,
                                            tempFileToDelete = outFile,
                                            wasTranscoded = true
                                        )
                                    )
                                } else {
                                    runCatching { outFile.delete() }
                                    continuation.resume(
                                        NormalizedVideoAsset(
                                            uri = sourceUri,
                                            mimeType = baseMime,
                                            tempFileToDelete = null,
                                            wasTranscoded = false
                                        )
                                    )
                                }
                            }
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException
                        ) {
                            activeTransformer = null
                            runCatching { outFile.delete() }
                            if (continuation.isActive) {
                                continuation.resume(
                                    NormalizedVideoAsset(
                                        uri = sourceUri,
                                        mimeType = baseMime,
                                        tempFileToDelete = null,
                                        wasTranscoded = false
                                    )
                                )
                            }
                        }
                    })
                    .build()

                activeTransformer = transformer
                runCatching {
                    transformer.start(composition, outFile.absolutePath)
                }.onFailure {
                    runCatching { outFile.delete() }
                    if (continuation.isActive) {
                        continuation.resume(
                            NormalizedVideoAsset(
                                uri = sourceUri,
                                mimeType = baseMime,
                                tempFileToDelete = null,
                                wasTranscoded = false
                            )
                        )
                    }
                }

                continuation.invokeOnCancellation {
                    runCatching { activeTransformer?.cancel() }
                    runCatching { outFile.delete() }
                }
            }
        }
    }
}
