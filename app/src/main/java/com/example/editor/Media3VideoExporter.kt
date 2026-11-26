package com.example.editor

import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

data class NativeExportOutput(
    val filePath: String,
    val uriString: String,
    val fileSizeBytes: Long,
    val resolution: ExportResolution,
    val width: Int,
    val height: Int,
    val resolutionLabel: String
)

/**
 * Hardware-accelerated Media3 [Transformer] exporter running on Main Looper (per Media3 threading contract)
 * while Media3 internally encodes H.264/AAC MP4 on dedicated codec/GL threads.
 * Original input files are never modified.
 */
@UnstableApi
class Media3VideoExporter(private val context: Context) {

    private var activeTransformer: Transformer? = null
    private var progressPollingJob: Job? = null
    private var activeOutputFile: File? = null

    suspend fun exportProject(
        state: VideoEditorState,
        scope: CoroutineScope,
        onProgress: (Float, String) -> Unit
    ): Result<NativeExportOutput> = withContext(Dispatchers.Main) {
        if (state.clips.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Select or record a video before exporting."))
        }

        val exportDir = File(context.cacheDir, "nova_exports").apply { mkdirs() }
        // Clean stale exports older than 12 hours to protect storage on large video devices
        exportDir.listFiles()?.forEach { old ->
            if (System.currentTimeMillis() - old.lastModified() > 12L * 3600L * 1000L) {
                runCatching { old.delete() }
            }
        }

        val outFile = File(exportDir, "NOVA_EXPORT_${System.currentTimeMillis()}.mp4")
        if (outFile.exists()) outFile.delete()
        activeOutputFile = outFile

        val firstClip = state.clips.first()
        val (targetWidth, targetHeight) = state.aspectRatio.outputDimensions(
            resolution = state.exportResolution,
            sourceWidth = firstClip.width,
            sourceHeight = firstClip.height
        )
        val resolutionLabel = "${state.exportResolution.label} (${targetWidth}x${targetHeight})"
        val targetBitrate = state.exportQuality.bitrateFor(state.exportResolution)
        val muteOriginal = state.audio.muteOriginal || state.audio.effectiveOriginalVolume <= 0.001f

        var cumulativeTimelineMs = 0L
        var anyClipHasAudio = false
        val editedVideoItems = state.clips.map { clip ->
            val trackProfile = withContext(Dispatchers.IO) {
                Media3VideoNormalizer.inspectVideoCodecs(context, clip.parsedUri())
            }
            val clipHasAudioStream = trackProfile.audioMime != null || !trackProfile.hasTracks
            if (clipHasAudioStream) {
                anyClipHasAudio = true
            }
            val removeClipAudio = muteOriginal || !clipHasAudioStream

            val clipping = MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(clip.trimStartMs.coerceAtLeast(0L))
                .setEndPositionMs(clip.trimEndMs.coerceAtLeast(clip.trimStartMs + 200L))
                .build()

            val mediaItem = MediaItem.Builder()
                .setUri(clip.parsedUri())
                .setClippingConfiguration(clipping)
                .build()

            val built = Media3VideoEffectFactory.buildClipEffects(
                clip = clip,
                state = state,
                targetWidth = targetWidth,
                targetHeight = targetHeight,
                includeGlobalOverlays = true,
                clipTimelineOffsetMs = cumulativeTimelineMs
            )
            cumulativeTimelineMs += clip.effectiveDurationMs

            val builder = EditedMediaItem.Builder(mediaItem)
                .setRemoveAudio(removeClipAudio)
                .setEffects(
                    Effects(
                        if (removeClipAudio) emptyList() else built.audioProcessors,
                        built.videoEffects
                    )
                )
            if (clip.sourceDurationMs > 0L) {
                builder.setDurationUs(clip.sourceDurationMs * 1000L)
            }
            builder.build()
        }

        val videoSequence = EditedMediaItemSequence.Builder(editedVideoItems).build()
        val sequences = mutableListOf(videoSequence)

        val musicUriString = state.audio.musicUri
        if (!musicUriString.isNullOrBlank() && state.audio.musicVolume > 0.01f && (anyClipHasAudio || !muteOriginal || state.clips.isNotEmpty())) {
            val musicMediaItem = MediaItem.fromUri(Uri.parse(musicUriString))
            val musicProcessor = VolumeAudioProcessor(state.audio.musicVolume)
            val musicItem = EditedMediaItem.Builder(musicMediaItem)
                .setRemoveVideo(true)
                .setEffects(Effects(listOf(musicProcessor), emptyList()))
                .build()
            val musicSequence = EditedMediaItemSequence.Builder(listOf(musicItem))
                .setIsLooping(state.audio.loopMusic)
                .build()
            sequences.add(musicSequence)
        }

        val composition = Composition.Builder(sequences).build()
        val encoderFactory = DefaultEncoderFactory.Builder(context)
            .setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder()
                    .setBitrate(targetBitrate)
                    .build()
            )
            .setEnableFallback(true)
            .build()

        onProgress(0.02f, "Initializing ${state.exportResolution.label} (${state.exportQuality.label}) encoder...")

        suspendCancellableCoroutine { continuation ->
            val progressHolder = ProgressHolder()

            val transformer = Transformer.Builder(context)
                .setLooper(Looper.getMainLooper())
                .setEncoderFactory(encoderFactory)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .addListener(
                    object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            progressPollingJob?.cancel()
                            activeTransformer = null
                            activeOutputFile = null
                            onProgress(1f, "Export complete!")
                            val size = outFile.length().coerceAtLeast(0L)
                            if (continuation.isActive) {
                                continuation.resume(
                                    Result.success(
                                        NativeExportOutput(
                                            filePath = outFile.absolutePath,
                                            uriString = Uri.fromFile(outFile).toString(),
                                            fileSizeBytes = size,
                                            resolution = state.exportResolution,
                                            width = targetWidth,
                                            height = targetHeight,
                                            resolutionLabel = resolutionLabel
                                        )
                                    )
                                )
                            }
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException
                        ) {
                            progressPollingJob?.cancel()
                            activeTransformer = null
                            runCatching { outFile.delete() }
                            activeOutputFile = null
                            val msg = exportException.localizedMessage
                                ?: "Video encoding failed (code ${exportException.errorCode})."
                            if (continuation.isActive) {
                                continuation.resume(Result.failure(IllegalStateException(msg, exportException)))
                            }
                        }
                    }
                )
                .build()

            activeTransformer = transformer
            transformer.start(composition, outFile.absolutePath)

            progressPollingJob?.cancel()
            progressPollingJob = scope.launch(Dispatchers.Main) {
                while (isActive && activeTransformer === transformer) {
                    val progressState = transformer.getProgress(progressHolder)
                    if (progressState == Transformer.PROGRESS_STATE_AVAILABLE) {
                        val frac = (progressHolder.progress / 100f).coerceIn(0.03f, 0.99f)
                        onProgress(
                            frac,
                            "Rendering ${state.exportResolution.label} • ${state.exportQuality.label} MP4 (${progressHolder.progress}%)"
                        )
                    } else if (progressState == Transformer.PROGRESS_STATE_WAITING_FOR_AVAILABILITY) {
                        onProgress(0.04f, "Preparing timeline frames & audio tracks...")
                    }
                    delay(120L)
                }
            }

            continuation.invokeOnCancellation {
                scope.launch(Dispatchers.Main.immediate) {
                    cancelInternal()
                }
            }
        }
    }

    fun cancelExport() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            cancelInternal()
        } else {
            android.os.Handler(Looper.getMainLooper()).post { cancelInternal() }
        }
    }

    private fun cancelInternal() {
        progressPollingJob?.cancel()
        progressPollingJob = null
        runCatching { activeTransformer?.cancel() }
        activeTransformer = null
        activeOutputFile?.let { runCatching { it.delete() } }
        activeOutputFile = null
    }
}
