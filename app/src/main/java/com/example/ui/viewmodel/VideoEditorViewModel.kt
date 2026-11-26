package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.example.data.model.Video
import com.example.data.remote.CloudinaryUploader
import com.example.data.remote.FirebaseStorageUploader
import com.example.data.remote.UploadMediaKind
import com.example.data.remote.unwrapFirestoreMessage
import com.example.data.repository.VideoRepository
import com.example.data.repository.isNetworkAvailable
import com.example.editor.AudioTrackConfig
import com.example.editor.ColorAdjustments
import com.example.editor.CropRectNormalized
import com.example.editor.EditorDraftStore
import com.example.editor.EditorFontStyle
import com.example.editor.EditorToolTab
import com.example.editor.ExportPipelineState
import com.example.editor.ExportQuality
import com.example.editor.ExportResolution
import com.example.editor.GalleryMediaSaver
import com.example.editor.LicensedMusicPreset
import com.example.editor.Media3VideoExporter
import com.example.editor.NovaMusicSynthesizer
import com.example.editor.StickerOverlayItem
import com.example.editor.TextOverlayItem
import com.example.editor.VideoAspectRatio
import com.example.editor.VideoClipSegment
import com.example.editor.VideoEditorState
import com.example.editor.VideoFilterPreset
import com.example.editor.VideoTimelineExtractor
import com.example.editor.VideoTimelineMath
import com.example.editor.WatermarkConfig
import com.example.editor.WatermarkPosition
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

@OptIn(UnstableApi::class)
class VideoEditorViewModel(
    private val videoRepository: VideoRepository,
    private val firebaseStorageUploader: FirebaseStorageUploader = FirebaseStorageUploader(),
    private val cloudinaryUploader: CloudinaryUploader = CloudinaryUploader()
) : ViewModel() {

    private val _state = MutableStateFlow(VideoEditorState())
    val state: StateFlow<VideoEditorState> = _state.asStateFlow()

    private var activeExporter: Media3VideoExporter? = null
    private var publishLock = false
    private var initialSeedUri: String? = null

    fun refreshDraftAvailability(context: Context) {
        val available = EditorDraftStore.hasDraft(context)
        _state.update { it.copy(hasSavedDraft = available) }
    }

    fun saveDraftNow(context: Context) {
        EditorDraftStore.saveDraft(context, _state.value)
        _state.update { it.copy(hasSavedDraft = true) }
    }

    fun restoreSavedDraft(context: Context) {
        val draft = EditorDraftStore.loadDraft(context) ?: run {
            _state.update { it.copy(hasSavedDraft = false, statusNotice = "No saved draft available.") }
            return
        }
        _state.update { curr ->
            curr.copy(
                aspectRatio = draft.aspectRatio,
                cropRect = draft.cropRect,
                adjustments = draft.adjustments,
                textOverlays = draft.textOverlays,
                stickerOverlays = draft.stickerOverlays,
                watermark = draft.watermark,
                exportResolution = draft.exportResolution,
                exportQuality = draft.exportQuality,
                caption = draft.caption,
                hashtags = draft.hashtags,
                audio = curr.audio.copy(
                    muteOriginal = draft.muteOriginal,
                    originalVolume = draft.originalVolume,
                    musicVolume = draft.musicVolume
                ),
                exportState = ExportPipelineState.Idle,
                statusNotice = "Restored saved studio editing state."
            )
        }
    }

    fun discardEdits(context: Context) {
        activeExporter?.cancelExport()
        EditorDraftStore.clearDraft(context)
        _state.update { curr ->
            // Keep original source clip URI(s) untouched while resetting every edit to original defaults
            val resetClips = curr.clips
                .distinctBy { it.sourceUri }
                .map { c ->
                    c.copy(
                        trimStartMs = 0L,
                        trimEndMs = c.sourceDurationMs,
                        speedMultiplier = 1f,
                        rotationDegrees = 0,
                        flipHorizontal = false,
                        flipVertical = false,
                        volume = 1f
                    )
                }
            curr.copy(
                clips = resetClips,
                activeClipIndex = 0,
                playheadMs = 0L,
                isPlaying = false,
                timelineZoom = 1f,
                aspectRatio = VideoAspectRatio.PORTRAIT_9_16,
                cropRect = CropRectNormalized(),
                adjustments = ColorAdjustments(),
                textOverlays = emptyList(),
                stickerOverlays = emptyList(),
                watermark = WatermarkConfig(),
                audio = AudioTrackConfig(),
                exportResolution = ExportResolution.FULL_HD_1080P,
                exportQuality = ExportQuality.HIGH,
                exportState = ExportPipelineState.Idle,
                gallerySavedUri = null,
                publishError = null,
                publishedVideoId = null,
                hasSavedDraft = false,
                statusNotice = "All edits discarded. Original video kept intact."
            )
        }
    }

    fun loadInitialVideoIfNeeded(context: Context, uriString: String?) {
        refreshDraftAvailability(context)
        if (uriString.isNullOrBlank() || uriString == initialSeedUri) return
        initialSeedUri = uriString
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return
        addOrReplaceVideoClip(context, uri, replaceExisting = true)
    }

    fun addOrReplaceVideoClip(
        context: Context,
        uri: Uri,
        replaceExisting: Boolean
    ) {
        viewModelScope.launch {
            val inspected = firebaseStorageUploader.inspectMedia(context, uri, UploadMediaKind.VIDEO)
            if (!inspected.isValid) {
                _state.update {
                    it.copy(statusNotice = inspected.validationError ?: "Unsupported video format or file size.")
                }
                return@launch
            }

            val meta = VideoTimelineExtractor.inspectVideoClip(context, uri).getOrElse {
                _state.update { s -> s.copy(statusNotice = it.message ?: "Unable to read selected video.") }
                return@launch
            }

            val clip = VideoClipSegment(
                sourceUri = uri.toString(),
                fileName = meta.fileName,
                sourceDurationMs = meta.durationMs,
                trimStartMs = 0L,
                trimEndMs = meta.durationMs,
                width = meta.width,
                height = meta.height,
                sizeBytes = meta.sizeBytes
            )

            val nextClips = if (replaceExisting) listOf(clip) else _state.value.clips + clip
            val newIndex = if (replaceExisting) 0 else nextClips.lastIndex
            _state.update {
                it.copy(
                    clips = nextClips,
                    activeClipIndex = newIndex,
                    playheadMs = if (replaceExisting) 0L else it.playheadMs,
                    isExtractingFrames = true,
                    exportState = ExportPipelineState.Idle,
                    gallerySavedUri = null,
                    publishedVideoId = null,
                    statusNotice = if (replaceExisting) "Video loaded into NOVA Studio" else "Clip merged onto timeline (${nextClips.size} clips)"
                )
            }

            val extracted = VideoTimelineExtractor.extractTimelineFrames(context, clip, frameCount = 8)
            _state.update { curr ->
                val filteredOld = if (replaceExisting) emptyList() else curr.timelineFrames
                curr.copy(
                    timelineFrames = filteredOld + extracted,
                    isExtractingFrames = false
                )
            }

            if (_state.value.capturedThumbnailPath == null && _state.value.customThumbnailUri == null) {
                VideoTimelineExtractor.captureThumbnailFrame(context, clip, (clip.sourceDurationMs * 0.15).toLong())
                    .onSuccess { thumbPath ->
                        _state.update { curr ->
                            if (curr.capturedThumbnailPath == null) curr.copy(capturedThumbnailPath = thumbPath) else curr
                        }
                    }
            }
        }
    }

    fun selectToolTab(tab: EditorToolTab) = _state.update { it.copy(activeToolTab = tab) }

    fun setTimelineZoom(zoom: Float) = _state.update {
        it.copy(timelineZoom = zoom.coerceIn(1f, 4f))
    }

    fun selectActiveClip(index: Int) = _state.update { curr ->
        if (index in curr.clips.indices) curr.copy(activeClipIndex = index) else curr
    }

    fun removeClipAt(index: Int) = _state.update { curr ->
        if (index !in curr.clips.indices) return@update curr
        val removed = curr.clips[index]
        val next = curr.clips.toMutableList().apply { removeAt(index) }
        val nextActive = next.indices.last.coerceAtLeast(0).coerceAtMost(curr.activeClipIndex)
        curr.copy(
            clips = next,
            activeClipIndex = if (next.isEmpty()) 0 else nextActive,
            timelineFrames = curr.timelineFrames.filterNot { it.clipId == removed.id },
            playheadMs = curr.playheadMs.coerceAtMost(VideoTimelineMath.totalDurationMs(next)),
            exportState = ExportPipelineState.Idle
        )
    }

    fun moveClipLeft(index: Int) = swapClips(index, index - 1)
    fun moveClipRight(index: Int) = swapClips(index, index + 1)

    private fun swapClips(a: Int, b: Int) = _state.update { curr ->
        if (a !in curr.clips.indices || b !in curr.clips.indices) return@update curr
        val list = curr.clips.toMutableList()
        val tmp = list[a]
        list[a] = list[b]
        list[b] = tmp
        curr.copy(clips = list, activeClipIndex = b, exportState = ExportPipelineState.Idle)
    }

    fun updatePlayhead(ms: Long) = _state.update { curr ->
        val maxMs = curr.totalDurationMs.coerceAtLeast(0L)
        curr.copy(playheadMs = ms.coerceIn(0L, maxMs))
    }

    fun setPlaying(playing: Boolean) = _state.update { it.copy(isPlaying = playing) }

    fun updateActiveClipTrim(startMs: Long, endMs: Long) = _state.update { curr ->
        val idx = curr.activeClipIndex
        val clip = curr.clips.getOrNull(idx) ?: return@update curr
        val safeStart = startMs.coerceIn(0L, (clip.sourceDurationMs - 350L).coerceAtLeast(0L))
        val safeEnd = endMs.coerceIn((safeStart + 350L).coerceAtMost(clip.sourceDurationMs), clip.sourceDurationMs)
        val updated = curr.clips.toMutableList().apply {
            this[idx] = clip.copy(trimStartMs = safeStart, trimEndMs = safeEnd)
        }
        curr.copy(
            clips = updated,
            playheadMs = curr.playheadMs.coerceAtMost(VideoTimelineMath.totalDurationMs(updated)),
            exportState = ExportPipelineState.Idle
        )
    }

    fun splitAtPlayhead() = _state.update { curr ->
        val splitResult = VideoTimelineMath.splitClipAtTimelinePosition(
            clips = curr.clips,
            timelineMs = curr.playheadMs
        )
        if (splitResult == null) {
            curr.copy(statusNotice = "Move the playhead inside a clip (at least 0.35s from edges) to split.")
        } else {
            val (nextClips, nextActive) = splitResult
            curr.copy(
                clips = nextClips,
                activeClipIndex = nextActive,
                exportState = ExportPipelineState.Idle,
                statusNotice = "Split clip cleanly into ${nextClips.size} timeline segments."
            )
        }
    }

    fun setAspectRatio(ratio: VideoAspectRatio) = _state.update {
        it.copy(aspectRatio = ratio, exportState = ExportPipelineState.Idle)
    }

    fun updateCropRect(crop: CropRectNormalized) = _state.update {
        it.copy(cropRect = crop, exportState = ExportPipelineState.Idle)
    }

    fun resetCrop() = updateCropRect(CropRectNormalized())

    fun rotateActiveClip90() = _state.update { curr ->
        val idx = curr.activeClipIndex
        val clip = curr.clips.getOrNull(idx) ?: return@update curr
        val next = curr.clips.toMutableList().apply {
            this[idx] = clip.copy(rotationDegrees = (clip.rotationDegrees + 90) % 360)
        }
        curr.copy(clips = next, exportState = ExportPipelineState.Idle)
    }

    fun toggleFlipHorizontal() = _state.update { curr ->
        val idx = curr.activeClipIndex
        val clip = curr.clips.getOrNull(idx) ?: return@update curr
        val next = curr.clips.toMutableList().apply {
            this[idx] = clip.copy(flipHorizontal = !clip.flipHorizontal)
        }
        curr.copy(clips = next, exportState = ExportPipelineState.Idle)
    }

    fun toggleFlipVertical() = _state.update { curr ->
        val idx = curr.activeClipIndex
        val clip = curr.clips.getOrNull(idx) ?: return@update curr
        val next = curr.clips.toMutableList().apply {
            this[idx] = clip.copy(flipVertical = !clip.flipVertical)
        }
        curr.copy(clips = next, exportState = ExportPipelineState.Idle)
    }

    fun selectFilter(preset: VideoFilterPreset) = _state.update {
        it.copy(adjustments = it.adjustments.copy(filterPreset = preset), exportState = ExportPipelineState.Idle)
    }

    fun updateColorAdjustments(
        brightness: Float = _state.value.adjustments.brightness,
        contrast: Float = _state.value.adjustments.contrast,
        saturation: Float = _state.value.adjustments.saturation,
        temperature: Float = _state.value.adjustments.temperature,
        hueDegrees: Float = _state.value.adjustments.hueDegrees
    ) = _state.update {
        it.copy(
            adjustments = it.adjustments.copy(
                brightness = brightness.coerceIn(-0.4f, 0.4f),
                contrast = contrast.coerceIn(-0.4f, 0.6f),
                saturation = saturation.coerceIn(-1f, 1f),
                temperature = temperature.coerceIn(-1f, 1f),
                hueDegrees = hueDegrees.coerceIn(-180f, 180f)
            ),
            exportState = ExportPipelineState.Idle
        )
    }

    fun resetColorAdjustments() = _state.update {
        it.copy(adjustments = ColorAdjustments(), exportState = ExportPipelineState.Idle)
    }

    fun setActiveClipSpeed(speed: Float) = _state.update { curr ->
        val idx = curr.activeClipIndex
        val clip = curr.clips.getOrNull(idx) ?: return@update curr
        val clamped = speed.coerceIn(0.25f, 3f)
        val next = curr.clips.toMutableList().apply {
            this[idx] = clip.copy(speedMultiplier = clamped)
        }
        curr.copy(clips = next, exportState = ExportPipelineState.Idle)
    }

    fun addTextOverlay(
        text: String,
        colorArgb: Int,
        pillBackground: Boolean,
        fontSizeSp: Float,
        fontStyle: EditorFontStyle = EditorFontStyle.SANS_BOLD,
        startMs: Long = 0L,
        endMs: Long? = null
    ) {
        val clean = text.trim()
        if (clean.isBlank()) return
        val maxDur = _state.value.totalDurationMs.takeIf { it > 0L }
        val safeStart = startMs.coerceAtLeast(0L)
        val safeEnd = endMs?.coerceAtLeast(safeStart + 250L)?.let { endVal ->
            if (maxDur != null) endVal.coerceAtMost(maxDur) else endVal
        }
        val item = TextOverlayItem(
            text = clean.take(60),
            colorArgb = colorArgb,
            pillBackground = pillBackground,
            fontSizeSp = fontSizeSp.coerceIn(16f, 44f),
            fontStyle = fontStyle,
            startMs = safeStart,
            endMs = safeEnd
        )
        _state.update {
            it.copy(textOverlays = it.textOverlays + item, exportState = ExportPipelineState.Idle)
        }
    }

    fun updateTextTiming(id: String, startMs: Long, endMs: Long) = _state.update { curr ->
        val safeStart = startMs.coerceAtLeast(0L)
        val safeEnd = endMs.coerceAtLeast(safeStart + 250L)
        curr.copy(
            textOverlays = curr.textOverlays.map {
                if (it.id == id) it.copy(startMs = safeStart, endMs = safeEnd) else it
            },
            exportState = ExportPipelineState.Idle
        )
    }

    fun moveTextOverlay(id: String, deltaNormX: Float, deltaNormY: Float) = _state.update { curr ->
        curr.copy(
            textOverlays = curr.textOverlays.map {
                if (it.id == id) it.copy(
                    normX = (it.normX + deltaNormX).coerceIn(0.1f, 0.9f),
                    normY = (it.normY + deltaNormY).coerceIn(0.1f, 0.9f)
                ) else it
            },
            exportState = ExportPipelineState.Idle
        )
    }

    fun removeTextOverlay(id: String) = _state.update { curr ->
        curr.copy(textOverlays = curr.textOverlays.filterNot { it.id == id }, exportState = ExportPipelineState.Idle)
    }

    fun addStickerOverlay(emoji: String, label: String) = _state.update { curr ->
        val item = StickerOverlayItem(emoji = emoji, label = label)
        curr.copy(stickerOverlays = curr.stickerOverlays + item, exportState = ExportPipelineState.Idle)
    }

    fun moveStickerOverlay(id: String, deltaNormX: Float, deltaNormY: Float) = _state.update { curr ->
        curr.copy(
            stickerOverlays = curr.stickerOverlays.map {
                if (it.id == id) it.copy(
                    normX = (it.normX + deltaNormX).coerceIn(0.08f, 0.92f),
                    normY = (it.normY + deltaNormY).coerceIn(0.08f, 0.92f)
                ) else it
            },
            exportState = ExportPipelineState.Idle
        )
    }

    fun updateStickerScale(id: String, scale: Float) = _state.update { curr ->
        curr.copy(
            stickerOverlays = curr.stickerOverlays.map {
                if (it.id == id) it.copy(scale = scale.coerceIn(0.6f, 2.2f)) else it
            },
            exportState = ExportPipelineState.Idle
        )
    }

    fun removeStickerOverlay(id: String) = _state.update { curr ->
        curr.copy(stickerOverlays = curr.stickerOverlays.filterNot { it.id == id }, exportState = ExportPipelineState.Idle)
    }

    fun attachMusicTrack(context: Context, uri: Uri) {
        viewModelScope.launch {
            val title = VideoTimelineExtractor.queryAudioDisplayName(context, uri)
            _state.update {
                it.copy(
                    audio = it.audio.copy(musicUri = uri.toString(), musicTitle = title),
                    exportState = ExportPipelineState.Idle,
                    statusNotice = "Attached music: $title"
                )
            }
        }
    }

    fun attachLicensedMusic(context: Context, preset: LicensedMusicPreset) {
        viewModelScope.launch {
            runCatching {
                NovaMusicSynthesizer.getOrCreateTrackUri(context, preset)
            }.onSuccess { uri ->
                _state.update {
                    it.copy(
                        audio = it.audio.copy(musicUri = uri.toString(), musicTitle = "${preset.title} (Licensed)"),
                        exportState = ExportPipelineState.Idle,
                        statusNotice = "Attached licensed track: ${preset.title}"
                    )
                }
            }.onFailure { err ->
                _state.update { it.copy(statusNotice = err.message ?: "Unable to prepare licensed music.") }
            }
        }
    }

    fun clearMusicTrack() = _state.update {
        it.copy(
            audio = it.audio.copy(musicUri = null, musicTitle = null),
            exportState = ExportPipelineState.Idle
        )
    }

    fun setOriginalVolume(volume: Float) = _state.update {
        it.copy(audio = it.audio.copy(originalVolume = volume.coerceIn(0f, 2f)), exportState = ExportPipelineState.Idle)
    }

    fun setMuteOriginal(mute: Boolean) = _state.update {
        it.copy(audio = it.audio.copy(muteOriginal = mute), exportState = ExportPipelineState.Idle)
    }

    fun setMusicVolume(volume: Float) = _state.update {
        it.copy(audio = it.audio.copy(musicVolume = volume.coerceIn(0f, 2f)), exportState = ExportPipelineState.Idle)
    }

    fun updateWatermark(
        enabled: Boolean = _state.value.watermark.enabled,
        text: String = _state.value.watermark.text,
        opacity: Float = _state.value.watermark.opacity,
        position: WatermarkPosition = _state.value.watermark.position
    ) = _state.update {
        it.copy(
            watermark = it.watermark.copy(
                enabled = enabled,
                text = text.take(36),
                opacity = opacity.coerceIn(0.15f, 1f),
                position = position
            ),
            exportState = ExportPipelineState.Idle
        )
    }

    fun captureThumbnailAtPlayhead(context: Context) {
        val clip = _state.value.activeClip ?: return
        val localOffset = (_state.value.playheadMs * clip.speedMultiplier).toLong() + clip.trimStartMs
        viewModelScope.launch {
            VideoTimelineExtractor.captureThumbnailFrame(context, clip, localOffset)
                .onSuccess { path ->
                    _state.update {
                        it.copy(
                            capturedThumbnailPath = path,
                            customThumbnailUri = Uri.fromFile(File(path)).toString(),
                            statusNotice = "Thumbnail captured from playhead frame."
                        )
                    }
                }
                .onFailure { e ->
                    _state.update { it.copy(statusNotice = e.message ?: "Could not capture frame.") }
                }
        }
    }

    fun setCustomThumbnailUri(uri: Uri?) {
        if (uri == null) return
        _state.update {
            it.copy(
                customThumbnailUri = uri.toString(),
                statusNotice = "Custom cover thumbnail selected."
            )
        }
    }

    fun setExportResolution(resolution: ExportResolution) = _state.update {
        it.copy(exportResolution = resolution, exportState = ExportPipelineState.Idle)
    }

    fun setExportQuality(quality: ExportQuality) = _state.update {
        it.copy(exportQuality = quality, exportState = ExportPipelineState.Idle)
    }

    fun startExport(context: Context) {
        val current = _state.value
        if (current.clips.isEmpty()) {
            _state.update { it.copy(exportState = ExportPipelineState.Error("Add or record a video first.")) }
            return
        }
        if (current.exportState is ExportPipelineState.Exporting) return

        EditorDraftStore.saveDraft(context, current)

        val exporter = activeExporter ?: Media3VideoExporter(context.applicationContext).also {
            activeExporter = it
        }
        _state.update {
            it.copy(
                isPlaying = false,
                gallerySavedUri = null,
                publishedVideoId = null,
                hasSavedDraft = true,
                exportState = ExportPipelineState.Exporting(0.02f, "Starting native Media3 pipeline...")
            )
        }

        viewModelScope.launch {
            val result = exporter.exportProject(
                state = _state.value,
                scope = viewModelScope
            ) { progress, label ->
                _state.update { curr ->
                    if (curr.exportState is ExportPipelineState.Exporting) {
                        curr.copy(exportState = ExportPipelineState.Exporting(progress, label))
                    } else {
                        curr
                    }
                }
            }
            result.onSuccess { out ->
                _state.update {
                    it.copy(
                        exportState = ExportPipelineState.Completed(
                            outputFilePath = out.filePath,
                            outputUriString = out.uriString,
                            fileSizeBytes = out.fileSizeBytes,
                            resolution = out.resolution,
                            outputWidth = out.width,
                            outputHeight = out.height,
                            resolutionLabel = out.resolutionLabel
                        ),
                        statusNotice = "Exported ${out.resolutionLabel} (${formatFileSize(out.fileSizeBytes)})"
                    )
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(exportState = ExportPipelineState.Error(err.message ?: "Video export failed."))
                }
            }
        }
    }

    fun cancelExport() {
        activeExporter?.cancelExport()
        _state.update {
            it.copy(
                exportState = ExportPipelineState.Idle,
                statusNotice = "Export cancelled. Original clips preserved."
            )
        }
    }

    fun saveExportedToGallery(context: Context) {
        val completed = _state.value.exportState as? ExportPipelineState.Completed ?: return
        viewModelScope.launch {
            GalleryMediaSaver.saveVideoToGallery(context, completed.outputFilePath)
                .onSuccess { uri ->
                    _state.update {
                        it.copy(
                            gallerySavedUri = uri.toString(),
                            statusNotice = "Saved MP4 to Device Gallery (Movies/NOVA)."
                        )
                    }
                }
                .onFailure { err ->
                    _state.update {
                        it.copy(statusNotice = err.message ?: "Failed to save video to Gallery.")
                    }
                }
        }
    }

    fun updateCaption(caption: String) = _state.update { it.copy(caption = caption, publishError = null) }
    fun updateHashtags(hashtags: String) = _state.update { it.copy(hashtags = hashtags, publishError = null) }
    fun updateCategory(category: String) = _state.update { it.copy(category = category) }
    fun clearStatusNotice() = _state.update { it.copy(statusNotice = null) }

    fun reportNotice(message: String) {
        val clean = message.trim()
        if (clean.isNotEmpty()) {
            _state.update { it.copy(statusNotice = clean) }
        }
    }

    fun publishExportedToFeed(
        context: Context,
        ownerUid: String,
        publicUserId: String?,
        creatorName: String,
        creatorAvatarUrl: String?,
        uploadsEnabled: Boolean
    ) {
        val completed = _state.value.exportState as? ExportPipelineState.Completed
        if (completed == null) {
            _state.update { it.copy(publishError = "Export your edited video first before publishing.") }
            return
        }
        if (publishLock || _state.value.isPublishing || _state.value.publishedVideoId != null) return
        if (!uploadsEnabled) {
            _state.update { it.copy(publishError = "Uploads are currently paused by platform admin.") }
            return
        }
        if (!isNetworkAvailable(context)) {
            _state.update { it.copy(publishError = "You appear offline. Reconnect to publish to NOVA.") }
            return
        }
        val authenticatedUid = Firebase.auth.currentUser?.uid ?: ownerUid.takeIf { it.isNotBlank() }
        if (authenticatedUid.isNullOrBlank()) {
            _state.update { it.copy(publishError = "Sign in to publish to NOVA Home Feed.") }
            return
        }

        val current = _state.value
        val exportedUri = Uri.fromFile(File(completed.outputFilePath))
        val thumbUri = current.customThumbnailUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
            ?: current.capturedThumbnailPath?.let { Uri.fromFile(File(it)) }

        val parsedTags = "${current.hashtags} ${current.caption}"
            .split(Regex("[\\s,]+"))
            .map { it.trim().removePrefix("#").lowercase(Locale.US) }
            .filter { it.matches(Regex("[a-z0-9_]{1,30}")) }
            .distinct()
            .take(15)

        val effectiveCaption = current.caption.trim().ifBlank { "Created with NOVA Video Studio" }
        val resolvedPublicUserId = publicUserId?.trim()?.takeIf { it.isNotBlank() }

        publishLock = true
        _state.update { it.copy(isPublishing = true, publishProgress = 0.05f, publishError = null) }

        viewModelScope.launch {
            try {
                var videoDownloadUrl: String? = null
                var optimizedDownloadUrl: String? = null
                var hlsDownloadUrl: String? = null
                var thumbDownloadUrl: String? = null
                var cloudinaryPublicId: String? = null
                var uploadProviderName = "firebase"
                var uploadIntentId: String? = null
                var uploadedDurationSec = (current.totalDurationMs / 1000L).coerceAtLeast(1L)
                var uploadedWidth = current.clips.firstOrNull()?.width?.takeIf { it > 0 }?.toLong()
                var uploadedHeight = current.clips.firstOrNull()?.height?.takeIf { it > 0 }?.toLong()
                var uploadedSize = completed.fileSizeBytes
                var uploadedMime = "video/mp4"
                var fbErr: Throwable? = null
                var cldErr: Throwable? = null

                if (cloudinaryUploader.isConfigured()) {
                    val cld = cloudinaryUploader.uploadVideo(context, exportedUri) { prog ->
                        _state.update { it.copy(publishProgress = (prog * 0.88f).coerceIn(0.05f, 0.88f)) }
                    }
                    if (cld.isSuccess) {
                        val res = cld.getOrThrow()
                        videoDownloadUrl = res.secureUrl
                        optimizedDownloadUrl = res.optimizedVideoUrl
                        hlsDownloadUrl = res.hlsUrl
                        thumbDownloadUrl = res.thumbnailUrl
                        if (res.width > 0L) uploadedWidth = res.width
                        if (res.height > 0L) uploadedHeight = res.height
                        cloudinaryPublicId = res.publicId.ifBlank { null }
                        uploadProviderName = "cloudinary"
                        uploadIntentId = res.uploadIntentId
                        if (res.durationSeconds > 0L) uploadedDurationSec = res.durationSeconds
                        if (thumbUri != null) {
                            val customThumbUrl = cloudinaryUploader.uploadImage(context, thumbUri).getOrNull()
                                ?: firebaseStorageUploader.uploadImage(context, thumbUri) {}.getOrNull()?.mediaUrl
                            if (!customThumbUrl.isNullOrBlank() && customThumbUrl != videoDownloadUrl) {
                                thumbDownloadUrl = customThumbUrl
                            }
                        }
                    } else {
                        cldErr = cld.exceptionOrNull()
                    }
                }

                if (videoDownloadUrl == null) {
                    val fbResult = firebaseStorageUploader.uploadVideoWithThumbnail(
                        context = context,
                        videoUri = exportedUri,
                        customThumbnailUri = thumbUri
                    ) { prog ->
                        _state.update { it.copy(publishProgress = (prog * 0.88f).coerceIn(0.05f, 0.88f)) }
                    }
                    if (fbResult.isSuccess) {
                        val res = fbResult.getOrThrow()
                        videoDownloadUrl = res.mediaUrl
                        thumbDownloadUrl = res.thumbnailUrl
                        if (res.durationSeconds > 0L) uploadedDurationSec = res.durationSeconds
                        if (res.width > 0L) uploadedWidth = res.width
                        if (res.height > 0L) uploadedHeight = res.height
                        uploadedSize = res.fileSizeBytes
                        uploadedMime = res.mimeType
                        uploadProviderName = "firebase"
                    } else {
                        fbErr = fbResult.exceptionOrNull()
                    }
                }

                if (videoDownloadUrl == null && !cloudinaryUploader.isConfigured()) {
                    val cld = cloudinaryUploader.uploadVideo(context, exportedUri) { prog ->
                        _state.update { it.copy(publishProgress = (prog * 0.88f).coerceIn(0.05f, 0.88f)) }
                    }
                    if (cld.isSuccess) {
                        val res = cld.getOrThrow()
                        videoDownloadUrl = res.secureUrl
                        optimizedDownloadUrl = res.optimizedVideoUrl
                        hlsDownloadUrl = res.hlsUrl
                        thumbDownloadUrl = res.thumbnailUrl
                        if (res.width > 0L) uploadedWidth = res.width
                        if (res.height > 0L) uploadedHeight = res.height
                        cloudinaryPublicId = res.publicId.ifBlank { null }
                        uploadProviderName = "cloudinary"
                        uploadIntentId = res.uploadIntentId
                        if (res.durationSeconds > 0L) uploadedDurationSec = res.durationSeconds
                        if (thumbUri != null) {
                            val customThumbUrl = cloudinaryUploader.uploadImage(context, thumbUri).getOrNull()
                                ?: firebaseStorageUploader.uploadImage(context, thumbUri) {}.getOrNull()?.mediaUrl
                            if (!customThumbUrl.isNullOrBlank() && customThumbUrl != videoDownloadUrl) {
                                thumbDownloadUrl = customThumbUrl
                            }
                        }
                    } else {
                        cldErr = cld.exceptionOrNull()
                    }
                }

                if (videoDownloadUrl == null) {
                    throw IllegalStateException(
                        fbErr?.message ?: cldErr?.message ?: "Video upload failed."
                    )
                }

                _state.update { it.copy(publishProgress = 0.94f) }

                val videoRecord = Video(
                    userId = authenticatedUid,
                    uid = authenticatedUid,
                    ownerUid = authenticatedUid,
                    publicUserId = resolvedPublicUserId,
                    creatorName = creatorName.ifBlank { "NOVA Creator" },
                    creatorAvatarUrl = creatorAvatarUrl,
                    title = effectiveCaption.take(120),
                    description = effectiveCaption.take(2000),
                    caption = effectiveCaption.take(2000),
                    videoUrl = videoDownloadUrl,
                    optimizedVideoUrl = optimizedDownloadUrl,
                    hlsUrl = hlsDownloadUrl,
                    thumbnailUrl = thumbDownloadUrl,
                    publicId = cloudinaryPublicId,
                    uploadProvider = uploadProviderName,
                    uploadIntentId = uploadIntentId,
                    category = current.category,
                    tags = parsedTags,
                    visibility = "public",
                    isShort = current.aspectRatio == VideoAspectRatio.PORTRAIT_9_16 && uploadedDurationSec <= 60L,
                    duration = uploadedDurationSec,
                    durationSeconds = uploadedDurationSec,
                    width = uploadedWidth,
                    height = uploadedHeight,
                    resolution = completed.resolutionLabel,
                    musicTitle = current.audio.musicTitle,
                    fileSizeBytes = uploadedSize,
                    mimeType = uploadedMime,
                    processingStatus = "ready"
                )

                videoRepository.publishVideo(videoRecord)
                    .onSuccess { vidId ->
                        EditorDraftStore.clearDraft(context)
                        _state.update {
                            it.copy(
                                isPublishing = false,
                                publishProgress = 1f,
                                publishedVideoId = vidId,
                                publishError = null,
                                hasSavedDraft = false,
                                statusNotice = "Published edited video to NOVA Home Feed!"
                            )
                        }
                    }
                    .onFailure { e ->
                        _state.update {
                            it.copy(
                                isPublishing = false,
                                publishError = e.unwrapFirestoreMessage("Failed to publish video to Firestore.")
                            )
                        }
                    }
            } catch (e: Throwable) {
                _state.update {
                    it.copy(
                        isPublishing = false,
                        publishError = e.message ?: "Failed to upload edited video."
                    )
                }
            } finally {
                publishLock = false
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        activeExporter?.cancelExport()
    }

    private fun formatFileSize(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) String.format(Locale.US, "%.1f MB", mb)
        else "${(bytes / 1024L).coerceAtLeast(1L)} KB"
    }
}
