package com.example.editor

import android.net.Uri
import java.io.File
import java.util.UUID
import kotlin.math.roundToLong

enum class VideoAspectRatio(
    val id: String,
    val label: String,
    val ratio: Float,
    val width720: Int,
    val height720: Int,
    val width1080: Int,
    val height1080: Int
) {
    PORTRAIT_9_16("9:16", "9:16", 9f / 16f, 720, 1280, 1080, 1920),
    LANDSCAPE_16_9("16:9", "16:9", 16f / 9f, 1280, 720, 1920, 1080),
    SQUARE_1_1("1:1", "1:1", 1f, 720, 720, 1080, 1080);

    fun outputDimensions(
        resolution: ExportResolution,
        sourceWidth: Int = 0,
        sourceHeight: Int = 0
    ): Pair<Int, Int> = when (resolution) {
        ExportResolution.HD_720P -> width720 to height720
        ExportResolution.FULL_HD_1080P -> width1080 to height1080
        ExportResolution.ORIGINAL -> computeOriginalDimensions(sourceWidth, sourceHeight)
    }

    private fun computeOriginalDimensions(sourceWidth: Int, sourceHeight: Int): Pair<Int, Int> {
        if (sourceWidth <= 0 || sourceHeight <= 0) return width1080 to height1080
        val shortSide = minOf(sourceWidth, sourceHeight).coerceIn(480, 2160)
        val alignedShort = (shortSide / 2) * 2
        val targetW: Int
        val targetH: Int
        when (this) {
            PORTRAIT_9_16 -> {
                targetW = alignedShort
                targetH = ((alignedShort * 16f / 9f).toInt() / 2) * 2
            }
            LANDSCAPE_16_9 -> {
                targetH = alignedShort
                targetW = ((alignedShort * 16f / 9f).toInt() / 2) * 2
            }
            SQUARE_1_1 -> {
                targetW = alignedShort
                targetH = alignedShort
            }
        }
        return targetW.coerceAtLeast(360) to targetH.coerceAtLeast(360)
    }
}

enum class ExportResolution(val label: String, val badge: String) {
    HD_720P("720p HD", "720p MP4"),
    FULL_HD_1080P("1080p Full HD", "1080p MP4"),
    ORIGINAL("Original", "Original MP4")
}

enum class ExportQuality(
    val label: String,
    val bitrate720p: Int,
    val bitrate1080p: Int,
    val bitrateOriginal: Int
) {
    STANDARD("Standard", 3_000_000, 5_500_000, 6_000_000),
    HIGH("High", 5_000_000, 9_000_000, 10_000_000),
    ULTRA("Ultra", 8_000_000, 14_000_000, 16_000_000);

    fun bitrateFor(resolution: ExportResolution): Int = when (resolution) {
        ExportResolution.HD_720P -> bitrate720p
        ExportResolution.FULL_HD_1080P -> bitrate1080p
        ExportResolution.ORIGINAL -> bitrateOriginal
    }
}

enum class VideoFilterPreset(val label: String, val accentHex: Long) {
    NONE("Original", 0xFF94A3B8),
    CINEMA_GOLD("Cinematic", 0xFFD97706),
    RETRO_VHS("Vintage", 0xFFEC4899),
    WARM_SUNSET("Warm", 0xFFF59E0B),
    COOL_ICE("Cool", 0xFF38BDF8),
    NOIR_BW("Black & White", 0xFFE2E8F0),
    BRIGHT("Bright", 0xFFFDE047),
    CONTRAST("Contrast", 0xFF6366F1),
    CYBER_NEON("Neon", 0xFF7C3AED),
    VIVID("Vivid Pop", 0xFF2563EB)
}

enum class EditorFontStyle(val label: String) {
    SANS_BOLD("Bold Sans"),
    SERIF_CLASSIC("Serif Classic"),
    MONO_TECH("Mono Tech"),
    ITALIC_DISPLAY("Neon Italic")
}

enum class WatermarkPosition(val label: String, val anchorX: Float, val anchorY: Float) {
    TOP_LEFT("Top Left", -0.78f, 0.84f),
    TOP_RIGHT("Top Right", 0.78f, 0.84f),
    BOTTOM_LEFT("Bottom Left", -0.78f, -0.84f),
    BOTTOM_RIGHT("Bottom Right", 0.78f, -0.84f)
}

enum class EditorToolTab(val label: String) {
    MEDIA("Media"),
    TRIM_SPLIT("Trim/Split"),
    CROP_RATIO("Crop/Ratio"),
    FILTERS("Filters"),
    ADJUST("Color"),
    SPEED("Speed"),
    TEXT("Text"),
    STICKERS("Stickers"),
    AUDIO("Music"),
    WATERMARK("Watermark"),
    THUMBNAIL("Thumbnail")
}

data class VideoClipSegment(
    val id: String = UUID.randomUUID().toString(),
    val sourceUri: String,
    val fileName: String,
    val sourceDurationMs: Long,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = sourceDurationMs,
    val speedMultiplier: Float = 1f,
    val rotationDegrees: Int = 0,
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val volume: Float = 1f,
    val width: Int = 0,
    val height: Int = 0,
    val sizeBytes: Long = 0L
) {
    val trimmedSourceDurationMs: Long
        get() = (trimEndMs - trimStartMs).coerceAtLeast(200L)

    val effectiveDurationMs: Long
        get() = (trimmedSourceDurationMs.toDouble() / speedMultiplier.coerceIn(0.25f, 4f).toDouble())
            .roundToLong()
            .coerceAtLeast(150L)

    fun parsedUri(): Uri = Uri.parse(sourceUri)
}

data class CropRectNormalized(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f
) {
    val isIdentity: Boolean
        get() = left <= 0.005f && top <= 0.005f && right >= 0.995f && bottom >= 0.995f

    /**
     * Converts [0..1] normalized image coordinates (origin top-left)
     * to Media3 Crop OpenGL NDC coordinates ([-1..1], origin bottom-left).
     */
    fun toMedia3Ndc(): NdcBounds {
        val safeLeft = left.coerceIn(0f, 0.85f)
        val safeRight = right.coerceIn((safeLeft + 0.12f).coerceAtMost(1f), 1f)
        val safeTop = top.coerceIn(0f, 0.85f)
        val safeBottom = bottom.coerceIn((safeTop + 0.12f).coerceAtMost(1f), 1f)

        val ndcLeft = safeLeft * 2f - 1f
        val ndcRight = safeRight * 2f - 1f
        val ndcTop = 1f - safeTop * 2f
        val ndcBottom = 1f - safeBottom * 2f
        return NdcBounds(
            left = ndcLeft,
            right = ndcRight,
            bottom = ndcBottom,
            top = ndcTop
        )
    }
}

data class NdcBounds(
    val left: Float,
    val right: Float,
    val bottom: Float,
    val top: Float
)

data class ColorAdjustments(
    val brightness: Float = 0f,    // -0.4f..0.4f
    val contrast: Float = 0f,      // -0.4f..0.6f
    val saturation: Float = 0f,    // -1f..1f (0f = normal)
    val temperature: Float = 0f,   // -1f (cool blue) .. +1f (warm amber)
    val hueDegrees: Float = 0f,    // -180f..180f
    val filterPreset: VideoFilterPreset = VideoFilterPreset.NONE
) {
    val isDefault: Boolean
        get() = brightness == 0f &&
            contrast == 0f &&
            saturation == 0f &&
            temperature == 0f &&
            hueDegrees == 0f &&
            filterPreset == VideoFilterPreset.NONE
}

data class TextOverlayItem(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val colorArgb: Int = 0xFFFFFFFF.toInt(),
    val pillBackground: Boolean = true,
    val fontSizeSp: Float = 26f,
    val fontStyle: EditorFontStyle = EditorFontStyle.SANS_BOLD,
    val startMs: Long = 0L,
    val endMs: Long? = null,
    val normX: Float = 0.5f,
    val normY: Float = 0.75f
) {
    fun isVisibleAt(timelineMs: Long): Boolean {
        val end = endMs ?: Long.MAX_VALUE
        return timelineMs in startMs..end
    }
}

data class StickerOverlayItem(
    val id: String = UUID.randomUUID().toString(),
    val emoji: String,
    val label: String,
    val scale: Float = 1f,
    val normX: Float = 0.5f,
    val normY: Float = 0.35f
)

data class WatermarkConfig(
    val enabled: Boolean = true,
    val text: String = "NOVA Studio",
    val opacity: Float = 0.72f,
    val position: WatermarkPosition = WatermarkPosition.BOTTOM_RIGHT
)

data class AudioTrackConfig(
    val originalVolume: Float = 1f,
    val muteOriginal: Boolean = false,
    val musicUri: String? = null,
    val musicTitle: String? = null,
    val musicVolume: Float = 0.65f,
    val loopMusic: Boolean = true
) {
    val effectiveOriginalVolume: Float
        get() = if (muteOriginal) 0f else originalVolume.coerceIn(0f, 2f)
}

sealed interface ExportPipelineState {
    data object Idle : ExportPipelineState
    data class Exporting(
        val progress: Float,
        val statusLabel: String
    ) : ExportPipelineState
    data class Completed(
        val outputFilePath: String,
        val outputUriString: String,
        val fileSizeBytes: Long,
        val resolution: ExportResolution,
        val outputWidth: Int = 1080,
        val outputHeight: Int = 1920,
        val resolutionLabel: String = resolution.badge
    ) : ExportPipelineState
    data class Error(val message: String) : ExportPipelineState
}

data class EditorTimelineFrame(
    val clipId: String,
    val timestampMs: Long,
    val filePath: String
)

data class VideoEditorState(
    val clips: List<VideoClipSegment> = emptyList(),
    val activeClipIndex: Int = 0,
    val playheadMs: Long = 0L,
    val isPlaying: Boolean = false,
    val timelineZoom: Float = 1f,
    val activeToolTab: EditorToolTab = EditorToolTab.MEDIA,
    val aspectRatio: VideoAspectRatio = VideoAspectRatio.PORTRAIT_9_16,
    val cropRect: CropRectNormalized = CropRectNormalized(),
    val adjustments: ColorAdjustments = ColorAdjustments(),
    val textOverlays: List<TextOverlayItem> = emptyList(),
    val stickerOverlays: List<StickerOverlayItem> = emptyList(),
    val watermark: WatermarkConfig = WatermarkConfig(),
    val audio: AudioTrackConfig = AudioTrackConfig(),
    val timelineFrames: List<EditorTimelineFrame> = emptyList(),
    val isExtractingFrames: Boolean = false,
    val customThumbnailUri: String? = null,
    val capturedThumbnailPath: String? = null,
    val exportResolution: ExportResolution = ExportResolution.FULL_HD_1080P,
    val exportQuality: ExportQuality = ExportQuality.HIGH,
    val exportState: ExportPipelineState = ExportPipelineState.Idle,
    val gallerySavedUri: String? = null,
    val caption: String = "",
    val hashtags: String = "",
    val category: String = "Entertainment",
    val isPublishing: Boolean = false,
    val publishProgress: Float = 0f,
    val publishError: String? = null,
    val publishedVideoId: String? = null,
    val hasSavedDraft: Boolean = false,
    val statusNotice: String? = null
) {
    val activeClip: VideoClipSegment?
        get() = clips.getOrNull(activeClipIndex)

    val totalDurationMs: Long
        get() = VideoTimelineMath.totalDurationMs(clips)
}

object VideoTimelineMath {

    fun totalDurationMs(clips: List<VideoClipSegment>): Long =
        clips.sumOf { it.effectiveDurationMs }

    /**
     * Splits the clip under [timelineMs] into two independent segments while
     * leaving the underlying original file untouched.
     */
    fun splitClipAtTimelinePosition(
        clips: List<VideoClipSegment>,
        timelineMs: Long,
        minSegmentMs: Long = 350L
    ): Pair<List<VideoClipSegment>, Int>? {
        if (clips.isEmpty()) return null
        var elapsed = 0L
        clips.forEachIndexed { index, clip ->
            val segDuration = clip.effectiveDurationMs
            val segEnd = elapsed + segDuration
            if (timelineMs in elapsed..segEnd) {
                val localTimelineOffset = timelineMs - elapsed
                val sourceDeltaMs = (localTimelineOffset * clip.speedMultiplier).roundToLong()
                val splitSourceMs = (clip.trimStartMs + sourceDeltaMs)
                    .coerceIn(clip.trimStartMs, clip.trimEndMs)

                if (splitSourceMs - clip.trimStartMs < minSegmentMs ||
                    clip.trimEndMs - splitSourceMs < minSegmentMs
                ) {
                    return null
                }

                val firstHalf = clip.copy(
                    id = UUID.randomUUID().toString(),
                    trimEndMs = splitSourceMs
                )
                val secondHalf = clip.copy(
                    id = UUID.randomUUID().toString(),
                    trimStartMs = splitSourceMs
                )
                val updated = clips.toMutableList().apply {
                    removeAt(index)
                    add(index, secondHalf)
                    add(index, firstHalf)
                }
                return updated to (index + 1)
            }
            elapsed = segEnd
        }
        return null
    }
}
