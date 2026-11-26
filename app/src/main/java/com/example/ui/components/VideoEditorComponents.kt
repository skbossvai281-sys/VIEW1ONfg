package com.example.ui.components

import android.media.MediaPlayer
import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.BrandingWatermark
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import com.example.editor.ColorAdjustments
import com.example.editor.EditorFontStyle
import com.example.editor.EditorToolTab
import com.example.editor.VideoClipSegment
import com.example.editor.VideoEditorState
import com.example.editor.VideoFilterPreset
import com.example.editor.WatermarkPosition
import com.example.ui.theme.DarkBlackBg
import com.example.ui.theme.DarkGlassElevated
import com.example.ui.theme.DarkOutline
import com.example.ui.theme.DarkSurfaceVariant
import com.example.ui.theme.DeepPurple
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.GlassCard
import com.example.ui.theme.GradientButton
import com.example.ui.theme.PremiumBrushes
import com.example.ui.theme.TextLightGray
import com.example.ui.theme.TextWhite
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
@Composable
fun VideoEditorPreviewStage(
    state: VideoEditorState,
    onTogglePlay: (Boolean) -> Unit,
    onPlayheadTick: (Long) -> Unit,
    onMoveText: (String, Float, Float) -> Unit,
    onMoveSticker: (String, Float, Float) -> Unit,
    onPickFromGallery: () -> Unit,
    onRecordCamera: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activeClip = state.activeClip

    if (activeClip == null) {
        GlassCard(
            modifier = modifier
                .fillMaxWidth()
                .height(250.dp),
            neonAccent = DeepPurple
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.VideoLibrary,
                    contentDescription = "Select video",
                    tint = ElectricCyan,
                    modifier = Modifier.size(44.dp)
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "NOVA Studio Video Timeline",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = TextWhite
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Select a video from Gallery or record directly with Camera",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextLightGray
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GradientButton(
                        onClick = onPickFromGallery,
                        modifier = Modifier.testTag("editor_empty_gallery_button")
                    ) {
                        Text("Gallery", color = TextWhite, fontWeight = FontWeight.SemiBold)
                    }
                    Surface(
                        shape = CircleShape,
                        color = DarkSurfaceVariant,
                        border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onRecordCamera)
                            .testTag("editor_empty_camera_button")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Record Video", color = ElectricCyan, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
        return
    }

    val player = remember(activeClip.id, activeClip.sourceUri, activeClip.trimStartMs, activeClip.trimEndMs) {
        ExoPlayer.Builder(context).build().apply {
            val item = MediaItem.Builder()
                .setUri(activeClip.parsedUri())
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(activeClip.trimStartMs.coerceAtLeast(0L))
                        .setEndPositionMs(activeClip.trimEndMs.coerceAtLeast(activeClip.trimStartMs + 250L))
                        .build()
                )
                .build()
            setMediaItem(item)
            repeatMode = Player.REPEAT_MODE_ALL
            prepare()
        }
    }

    val musicPlayer = remember(state.audio.musicUri) {
        state.audio.musicUri?.let { uriStr ->
            runCatching {
                MediaPlayer().apply {
                    setDataSource(context, Uri.parse(uriStr))
                    isLooping = state.audio.loopMusic
                    prepare()
                }
            }.getOrNull()
        }
    }

    DisposableEffect(player) {
        onDispose {
            runCatching { player.release() }
        }
    }

    DisposableEffect(musicPlayer) {
        onDispose {
            runCatching {
                if (musicPlayer?.isPlaying == true) musicPlayer.stop()
                musicPlayer?.release()
            }
        }
    }

    LaunchedEffect(activeClip.speedMultiplier, state.audio.effectiveOriginalVolume, state.audio.musicVolume, state.isPlaying) {
        // pitch = 1f preserves natural voice/audio pitch during Slow Motion (0.5x/0.75x) and Fast Motion (1.5x/2x)
        player.playbackParameters = PlaybackParameters(activeClip.speedMultiplier.coerceIn(0.25f, 3f), 1f)
        player.volume = state.audio.effectiveOriginalVolume.coerceIn(0f, 1f)
        musicPlayer?.setVolume(
            state.audio.musicVolume.coerceIn(0f, 1f),
            state.audio.musicVolume.coerceIn(0f, 1f)
        )
        if (state.isPlaying) {
            player.play()
            runCatching {
                if (musicPlayer != null && !musicPlayer.isPlaying) musicPlayer.start()
            }
        } else {
            player.pause()
            runCatching {
                if (musicPlayer?.isPlaying == true) musicPlayer.pause()
            }
        }
    }

    // Track real ExoPlayer progress while playing
    LaunchedEffect(player, state.isPlaying) {
        while (state.isPlaying) {
            val pos = player.currentPosition.coerceAtLeast(0L)
            val scaledTimelineMs = (pos / activeClip.speedMultiplier.coerceIn(0.25f, 3f)).toLong()
            val clipStartOffset = computeClipStartTimelineMs(state.clips, state.activeClipIndex)
            onPlayheadTick(clipStartOffset + scaledTimelineMs)
            delay(80L)
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Aspect Ratio Bounded Preview Canvas
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(265.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(DarkBlackBg)
                .border(1.dp, DarkOutline, RoundedCornerShape(22.dp)),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(8.dp)
                    .aspectRatio(state.aspectRatio.ratio, matchHeightConstraintsFirst = true)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black)
                    .border(1.5.dp, Brush.linearGradient(listOf(DeepPurple, ElectricCyan)), RoundedCornerShape(16.dp))
            ) {
                val stageWidthPx = with(LocalDensity.current) { maxWidth.toPx() }.coerceAtLeast(1f)
                val stageHeightPx = with(LocalDensity.current) { maxHeight.toPx() }.coerceAtLeast(1f)

                // Video Player Texture surface supporting compose rotation / flip / color filter preview
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            rotationZ = activeClip.rotationDegrees.toFloat()
                            scaleX = (if (activeClip.flipHorizontal) -1f else 1f) *
                                (1f / (state.cropRect.right - state.cropRect.left).coerceIn(0.25f, 1f))
                            scaleY = (if (activeClip.flipVertical) -1f else 1f) *
                                (1f / (state.cropRect.bottom - state.cropRect.top).coerceIn(0.25f, 1f))
                        }
                ) {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                useController = false
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                this.player = player
                            }
                        },
                        update = { view ->
                            if (view.player !== player) {
                                view.player = player
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    // Visual color grading tint overlay approximating Media3 GL filter/adjustments in real time
                    PreviewColorFilterTintOverlay(adjustments = state.adjustments)
                }

                // Crop frame dashed border indicator when custom crop active
                if (!state.cropRect.isIdentity) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .border(1.5.dp, ElectricCyan.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                    )
                }

                // Draggable & Timed Text Overlays (visible during [startMs..endMs])
                state.textOverlays
                    .filter { it.isVisibleAt(state.playheadMs) }
                    .forEach { textItem ->
                        val offsetX = ((textItem.normX - 0.5f) * stageWidthPx).roundToInt()
                        val offsetY = ((textItem.normY - 0.5f) * stageHeightPx).roundToInt()
                        val composeFamily = when (textItem.fontStyle) {
                            EditorFontStyle.SANS_BOLD, EditorFontStyle.ITALIC_DISPLAY -> FontFamily.SansSerif
                            EditorFontStyle.SERIF_CLASSIC -> FontFamily.Serif
                            EditorFontStyle.MONO_TECH -> FontFamily.Monospace
                        }
                        val composeFontStyle = if (textItem.fontStyle == EditorFontStyle.ITALIC_DISPLAY) {
                            FontStyle.Italic
                        } else {
                            FontStyle.Normal
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .offset { IntOffset(offsetX, offsetY) }
                                .pointerInput(textItem.id, stageWidthPx, stageHeightPx) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        onMoveText(
                                            textItem.id,
                                            dragAmount.x / stageWidthPx,
                                            dragAmount.y / stageHeightPx
                                        )
                                    }
                                }
                                .then(
                                    if (textItem.pillBackground) {
                                        Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0xB0101122))
                                            .border(1.dp, DeepPurple.copy(alpha = 0.85f), RoundedCornerShape(10.dp))
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                    } else {
                                        Modifier.padding(4.dp)
                                    }
                                )
                        ) {
                            Text(
                                text = textItem.text,
                                color = Color(textItem.colorArgb),
                                fontSize = (textItem.fontSizeSp * 0.58f).sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = composeFamily,
                                fontStyle = composeFontStyle
                            )
                        }
                    }

                // Draggable Sticker Overlays
                state.stickerOverlays.forEach { sticker ->
                    val offsetX = ((sticker.normX - 0.5f) * stageWidthPx).roundToInt()
                    val offsetY = ((sticker.normY - 0.5f) * stageHeightPx).roundToInt()
                    Text(
                        text = sticker.emoji,
                        fontSize = (28f * sticker.scale).sp,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .offset { IntOffset(offsetX, offsetY) }
                            .pointerInput(sticker.id, stageWidthPx, stageHeightPx) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    onMoveSticker(
                                        sticker.id,
                                        dragAmount.x / stageWidthPx,
                                        dragAmount.y / stageHeightPx
                                    )
                                }
                            }
                    )
                }

                // Live Watermark Preview
                if (state.watermark.enabled && state.watermark.text.isNotBlank()) {
                    val wmAlign = when (state.watermark.position) {
                        WatermarkPosition.TOP_LEFT -> Alignment.TopStart
                        WatermarkPosition.TOP_RIGHT -> Alignment.TopEnd
                        WatermarkPosition.BOTTOM_LEFT -> Alignment.BottomStart
                        WatermarkPosition.BOTTOM_RIGHT -> Alignment.BottomEnd
                    }
                    Surface(
                        color = Color(0x880A0B14),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, ElectricCyan.copy(alpha = state.watermark.opacity)),
                        modifier = Modifier
                            .align(wmAlign)
                            .padding(8.dp)
                    ) {
                        Text(
                            text = "✦ ${state.watermark.text}",
                            color = TextWhite.copy(alpha = state.watermark.opacity),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }

        // Transport Controls: Rewind / Play-Pause / Timecode / Filter & Speed Chips
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        player.seekTo(0L)
                        onPlayheadTick(computeClipStartTimelineMs(state.clips, state.activeClipIndex))
                    },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.Filled.SkipPrevious, contentDescription = "Jump to clip start", tint = TextWhite)
                }
                Surface(
                    shape = CircleShape,
                    color = Color.Transparent,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(PremiumBrushes.purpleBlueGradient)
                        .clickable { onTogglePlay(!state.isPlaying) }
                        .testTag("editor_play_pause_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (state.isPlaying) "Pause preview" else "Play preview",
                            tint = TextWhite
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "${formatDurationMs(state.playheadMs)} / ${formatDurationMs(state.totalDurationMs)}",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = TextWhite
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    color = DarkSurfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, DarkOutline)
                ) {
                    Text(
                        text = "${activeClip.speedMultiplier}x",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Surface(
                    color = DarkSurfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, DarkOutline)
                ) {
                    Text(
                        text = state.aspectRatio.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextWhite,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewColorFilterTintOverlay(adjustments: ColorAdjustments) {
    val presetTint: Brush? = when (adjustments.filterPreset) {
        VideoFilterPreset.NONE -> null
        VideoFilterPreset.CYBER_NEON -> Brush.linearGradient(
            listOf(DeepPurple.copy(alpha = 0.24f), ElectricCyan.copy(alpha = 0.16f))
        )
        VideoFilterPreset.VIVID -> Brush.linearGradient(
            listOf(ElectricBlue.copy(alpha = 0.15f), DeepPurple.copy(alpha = 0.10f))
        )
        VideoFilterPreset.WARM_SUNSET -> Brush.linearGradient(
            listOf(Color(0xFFF59E0B).copy(alpha = 0.22f), Color(0xFFEA580C).copy(alpha = 0.12f))
        )
        VideoFilterPreset.COOL_ICE -> Brush.linearGradient(
            listOf(ElectricCyan.copy(alpha = 0.22f), ElectricBlue.copy(alpha = 0.14f))
        )
        VideoFilterPreset.NOIR_BW -> Brush.linearGradient(
            listOf(Color(0xFF0F172A).copy(alpha = 0.42f), Color(0xFF334155).copy(alpha = 0.34f))
        )
        VideoFilterPreset.CINEMA_GOLD -> Brush.linearGradient(
            listOf(Color(0xFFD97706).copy(alpha = 0.20f), Color(0xFF0F172A).copy(alpha = 0.18f))
        )
        VideoFilterPreset.RETRO_VHS -> Brush.linearGradient(
            listOf(Color(0xFFEC4899).copy(alpha = 0.18f), Color(0xFFF59E0B).copy(alpha = 0.14f))
        )
        VideoFilterPreset.BRIGHT -> Brush.linearGradient(
            listOf(Color.White.copy(alpha = 0.20f), Color(0xFFFEF08A).copy(alpha = 0.10f))
        )
        VideoFilterPreset.CONTRAST -> Brush.linearGradient(
            listOf(DeepPurple.copy(alpha = 0.14f), Color.Black.copy(alpha = 0.18f))
        )
    }
    val temperatureTint = when {
        adjustments.temperature > 0.02f -> Color(0xFFF59E0B).copy(alpha = (adjustments.temperature * 0.26f).coerceIn(0f, 0.28f))
        adjustments.temperature < -0.02f -> Color(0xFF38BDF8).copy(alpha = (-adjustments.temperature * 0.26f).coerceIn(0f, 0.28f))
        else -> Color.Transparent
    }
    val brightnessTint = when {
        adjustments.brightness > 0.02f -> Color.White.copy(alpha = (adjustments.brightness * 0.48f).coerceIn(0f, 0.28f))
        adjustments.brightness < -0.02f -> Color.Black.copy(alpha = (-adjustments.brightness * 0.65f).coerceIn(0f, 0.38f))
        else -> Color.Transparent
    }
    if (presetTint != null) {
        Box(modifier = Modifier.fillMaxSize().background(presetTint))
    }
    if (temperatureTint != Color.Transparent) {
        Box(modifier = Modifier.fillMaxSize().background(temperatureTint))
    }
    if (brightnessTint != Color.Transparent) {
        Box(modifier = Modifier.fillMaxSize().background(brightnessTint))
    }
}

@Composable
fun VideoEditorTimelineBar(
    state: VideoEditorState,
    onSelectClip: (Int) -> Unit,
    onRemoveClip: (Int) -> Unit,
    onAddMergeClip: () -> Unit,
    onSplitAtPlayhead: () -> Unit,
    onUpdateTrim: (Long, Long) -> Unit,
    onScrubPlayhead: (Long) -> Unit,
    onZoomChange: (Float) -> Unit = {},
    onAudioLaneClick: () -> Unit = {},
    onTextBlockClick: (com.example.editor.TextOverlayItem) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val activeClip = state.activeClip ?: return
    val totalMs = state.totalDurationMs.coerceAtLeast(100L)
    val zoom = state.timelineZoom.coerceIn(1f, 4f)
    val trackScrollState = rememberScrollState()

    GlassCard(
        modifier = modifier.fillMaxWidth(),
        neonAccent = ElectricBlue,
        contentPadding = PaddingValues(12.dp)
    ) {
        // Header row: Multi-clip tabs + Merge + Split
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                state.clips.forEachIndexed { idx, clip ->
                    val selected = idx == state.activeClipIndex
                    Surface(
                        color = if (selected) DeepPurple.copy(alpha = 0.32f) else DarkSurfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (selected) ElectricCyan else DarkOutline),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelectClip(idx) }
                            .testTag("timeline_clip_$idx")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Clip ${idx + 1} (${formatDurationMs(clip.effectiveDurationMs)})",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) TextWhite else TextLightGray
                            )
                            if (state.clips.size > 1) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Remove clip ${idx + 1}",
                                    tint = ErrorRed,
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clickable { onRemoveClip(idx) }
                                )
                            }
                        }
                    }
                }
                Surface(
                    color = ElectricBlue.copy(alpha = 0.22f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onAddMergeClip)
                        .testTag("timeline_merge_clip_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(14.dp))
                        Text("Merge", style = MaterialTheme.typography.labelSmall, color = ElectricCyan)
                    }
                }
            }

            Spacer(Modifier.width(6.dp))
            TextButton(
                onClick = onSplitAtPlayhead,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = ElectricCyan),
                modifier = Modifier.testTag("timeline_split_button")
            ) {
                Icon(Icons.Filled.ContentCut, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Split", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
            }
        }

        Spacer(Modifier.height(6.dp))

        // Timeline Zoom Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Timeline Tracks (${String.format(Locale.US, "%.1fx", zoom)} Zoom)",
                style = MaterialTheme.typography.labelSmall,
                color = TextLightGray
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(
                    onClick = { onZoomChange((zoom - 0.5f).coerceAtLeast(1f)) },
                    enabled = zoom > 1.01f,
                    modifier = Modifier.size(32.dp).testTag("timeline_zoom_out")
                ) {
                    Icon(Icons.Filled.ZoomOut, contentDescription = "Zoom out timeline", tint = if (zoom > 1.01f) ElectricCyan else TextLightGray, modifier = Modifier.size(16.dp))
                }
                Text(
                    text = "${String.format(Locale.US, "%.1f", zoom)}x",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = ElectricCyan
                )
                IconButton(
                    onClick = { onZoomChange((zoom + 0.5f).coerceAtMost(4f)) },
                    enabled = zoom < 3.99f,
                    modifier = Modifier.size(32.dp).testTag("timeline_zoom_in")
                ) {
                    Icon(Icons.Filled.ZoomIn, contentDescription = "Zoom in timeline", tint = if (zoom < 3.99f) ElectricCyan else TextLightGray, modifier = Modifier.size(16.dp))
                }
            }
        }

        // Synchronized Zoomable Multi-Lane Timeline (Video Filmstrip + Audio Lane + Text Overlay Lane)
        val clipFrames = remember(state.timelineFrames, activeClip.id) {
            state.timelineFrames.filter { it.clipId == activeClip.id }
        }
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val zoomedWidth = maxWidth * zoom
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(trackScrollState),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // 1. Video Frame Filmstrip Lane
                Box(
                    modifier = Modifier
                        .width(zoomedWidth)
                        .height(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(DarkBlackBg)
                        .border(1.5.dp, PremiumBrushes.purpleBlueGradient, RoundedCornerShape(10.dp))
                ) {
                    if (clipFrames.isNotEmpty()) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            clipFrames.forEach { frame ->
                                AsyncImage(
                                    model = File(frame.filePath),
                                    contentDescription = "Timeline frame",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            }
                        }
                    } else {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = if (state.isExtractingFrames) "Extracting timeline frames..." else activeClip.fileName,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextLightGray,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    val clipSrcDur = activeClip.sourceDurationMs.coerceAtLeast(100L).toFloat()
                    val trimStartFrac = (activeClip.trimStartMs.toFloat() / clipSrcDur).coerceIn(0f, 0.96f)
                    val trimEndFrac = (activeClip.trimEndMs.toFloat() / clipSrcDur).coerceIn(trimStartFrac + 0.04f, 1f)
                    if (trimStartFrac > 0.005f) {
                        Box(
                            modifier = Modifier
                                .width(zoomedWidth * trimStartFrac)
                                .fillMaxHeight()
                                .background(Color.Black.copy(alpha = 0.65f))
                        )
                    }
                    if (trimEndFrac < 0.995f) {
                        Box(
                            modifier = Modifier
                                .offset(x = zoomedWidth * trimEndFrac)
                                .width(zoomedWidth * (1f - trimEndFrac))
                                .fillMaxHeight()
                                .background(Color.Black.copy(alpha = 0.65f))
                        )
                    }
                    Box(
                        modifier = Modifier
                            .offset(x = zoomedWidth * trimStartFrac)
                            .width((zoomedWidth * (trimEndFrac - trimStartFrac)).coerceAtLeast(12.dp))
                            .fillMaxHeight()
                            .border(1.5.dp, ElectricCyan, RoundedCornerShape(8.dp))
                    )

                    val fraction = (state.playheadMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
                    val indicatorOffset = zoomedWidth * fraction
                    Box(
                        modifier = Modifier
                            .offset(x = (indicatorOffset - 1.dp).coerceAtLeast(0.dp))
                            .width(2.5.dp)
                            .fillMaxHeight()
                            .background(Color.White)
                    )
                }

                // 2. Audio Timeline Lane (Clip Original Audio + Music Track)
                Row(
                    modifier = Modifier
                        .width(zoomedWidth)
                        .height(24.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            if (state.audio.musicUri != null) DeepPurple.copy(alpha = 0.25f)
                            else if (state.audio.muteOriginal) DarkSurfaceVariant
                            else ElectricBlue.copy(alpha = 0.18f)
                        )
                        .border(1.dp, DarkOutline, RoundedCornerShape(6.dp))
                        .clickable(onClick = onAudioLaneClick)
                        .padding(horizontal = 8.dp)
                        .testTag("timeline_audio_lane"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = buildString {
                            append("Audio: ")
                            append(if (state.audio.muteOriginal) "Original Muted" else "Clip ${(state.audio.originalVolume * 100).toInt()}%")
                            if (state.audio.musicTitle != null) {
                                append(" + ♫ ${state.audio.musicTitle} (${(state.audio.musicVolume * 100).toInt()}%)")
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.audio.musicUri != null) ElectricCyan else TextLightGray,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // 3. Text Overlay Timeline Lane (Timed [startMs..endMs] blocks)
                Box(
                    modifier = Modifier
                        .width(zoomedWidth)
                        .height(24.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(DarkSurfaceVariant.copy(alpha = 0.7f))
                        .border(1.dp, DarkOutline, RoundedCornerShape(6.dp))
                        .testTag("timeline_text_lane"),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (state.textOverlays.isEmpty()) {
                        Text(
                            text = "Text Lane: No timed text overlays",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextLightGray.copy(alpha = 0.75f),
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                    } else {
                        state.textOverlays.forEach { item ->
                            val startFrac = (item.startMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 0.95f)
                            val endTarget = (item.endMs ?: totalMs).coerceAtMost(totalMs)
                            val endFrac = (endTarget.toFloat() / totalMs.toFloat()).coerceIn(startFrac + 0.06f, 1f)
                            val segOffset = zoomedWidth * startFrac
                            val segWidth = (zoomedWidth * (endFrac - startFrac)).coerceAtLeast(36.dp)
                            Box(
                                modifier = Modifier
                                    .offset(x = segOffset)
                                    .width(segWidth)
                                    .fillMaxHeight()
                                    .padding(vertical = 2.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(DeepPurple.copy(alpha = 0.7f))
                                    .border(1.dp, ElectricCyan.copy(alpha = 0.85f), RoundedCornerShape(4.dp))
                                    .clickable { onTextBlockClick(item) }
                                    .padding(horizontal = 4.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Text(
                                    text = item.text,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextWhite,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Playhead Scrubber
        Slider(
            value = state.playheadMs.toFloat().coerceIn(0f, totalMs.toFloat()),
            onValueChange = { onScrubPlayhead(it.toLong()) },
            valueRange = 0f..totalMs.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = TextWhite,
                activeTrackColor = ElectricCyan,
                inactiveTrackColor = DarkOutline
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .testTag("timeline_playhead_slider")
        )

        // Trim Handles (Start & End for active clip)
        val maxSrc = activeClip.sourceDurationMs.coerceAtLeast(500L).toFloat()
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Trim: ${formatDurationMs(activeClip.trimStartMs)} – ${formatDurationMs(activeClip.trimEndMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = ElectricCyan
            )
            if (state.audio.musicTitle != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Filled.MusicNote, contentDescription = null, tint = DeepPurple, modifier = Modifier.size(13.dp))
                    Text(
                        text = state.audio.musicTitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextLightGray,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(120.dp)
                    )
                }
            }
        }
        RangeSlider(
            value = activeClip.trimStartMs.toFloat()..activeClip.trimEndMs.toFloat().coerceAtLeast(activeClip.trimStartMs.toFloat() + 100f),
            onValueChange = { range ->
                onUpdateTrim(range.start.toLong(), range.endInclusive.toLong())
            },
            valueRange = 0f..maxSrc,
            colors = SliderDefaults.colors(
                thumbColor = DeepPurple,
                activeTrackColor = DeepPurple,
                inactiveTrackColor = DarkOutline
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .testTag("timeline_trim_range_slider")
        )
    }
}

@Composable
fun VideoEditorToolToolbar(
    selectedTab: EditorToolTab,
    onSelectTab: (EditorToolTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val entries: List<Pair<EditorToolTab, ImageVector>> = remember {
        listOf(
            EditorToolTab.MEDIA to Icons.Filled.VideoLibrary,
            EditorToolTab.TRIM_SPLIT to Icons.Filled.ContentCut,
            EditorToolTab.CROP_RATIO to Icons.Filled.Crop,
            EditorToolTab.FILTERS to Icons.Filled.AutoAwesome,
            EditorToolTab.ADJUST to Icons.Filled.Tune,
            EditorToolTab.SPEED to Icons.Filled.Speed,
            EditorToolTab.TEXT to Icons.Filled.TextFields,
            EditorToolTab.STICKERS to Icons.Filled.EmojiEmotions,
            EditorToolTab.AUDIO to Icons.Filled.MusicNote,
            EditorToolTab.WATERMARK to Icons.AutoMirrored.Filled.BrandingWatermark,
            EditorToolTab.THUMBNAIL to Icons.Filled.Image
        )
    }

    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 2.dp)
    ) {
        itemsIndexed(entries) { _, (tab, icon) ->
            val selected = tab == selectedTab
            val bgColor by animateColorAsState(
                targetValue = if (selected) DeepPurple.copy(alpha = 0.28f) else DarkGlassElevated,
                animationSpec = spring(stiffness = Spring.StiffnessMedium),
                label = "tool_tab_bg"
            )
            Surface(
                color = bgColor,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, if (selected) ElectricCyan else DarkOutline),
                modifier = Modifier
                    .defaultMinSize(minWidth = 68.dp, minHeight = 52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onSelectTab(tab) }
                    .testTag("editor_tool_tab_${tab.name.lowercase(Locale.US)}")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = tab.label,
                        tint = if (selected) ElectricCyan else TextLightGray,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (selected) TextWhite else TextLightGray,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    val tenths = ((ms % 1000L) / 100L).coerceIn(0L, 9L)
    return String.format(Locale.US, "%d:%02d.%d", mins, secs, tenths)
}

private fun computeClipStartTimelineMs(clips: List<VideoClipSegment>, targetIndex: Int): Long {
    var acc = 0L
    for (i in 0 until targetIndex.coerceAtMost(clips.size)) {
        acc += clips[i].effectiveDurationMs
    }
    return acc
}
