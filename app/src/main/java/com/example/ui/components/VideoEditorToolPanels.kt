package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.editor.CropRectNormalized
import com.example.editor.EditorFontStyle
import com.example.editor.EditorToolTab
import com.example.editor.LicensedMusicPreset
import com.example.editor.NovaMusicSynthesizer
import com.example.editor.VideoAspectRatio
import com.example.editor.VideoEditorState
import com.example.editor.VideoFilterPreset
import com.example.editor.WatermarkPosition
import com.example.ui.theme.DarkOutline
import com.example.ui.theme.DarkSurfaceVariant
import com.example.ui.theme.DeepPurple
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.GlassCard
import com.example.ui.theme.GradientButton
import com.example.ui.theme.TextLightGray
import com.example.ui.theme.TextWhite
import java.util.Locale

private val EDITOR_TEXT_PALETTE = listOf(
    0xFFFFFFFF.toInt(),
    0xFF38BDF8.toInt(),
    0xFFA855F7.toInt(),
    0xFFF59E0B.toInt(),
    0xFFEC4899.toInt(),
    0xFF22C55E.toInt()
)

private val EDITOR_STICKERS = listOf(
    "🔥" to "Fire",
    "✨" to "Sparkle",
    "💜" to "NOVA",
    "⚡" to "Bolt",
    "🎬" to "Cinema",
    "🚀" to "Rocket",
    "💯" to "100",
    "🎵" to "Beat",
    "❤️" to "Love",
    "🌟" to "Star",
    "😂" to "Fun",
    "👑" to "Crown"
)

private val SPEED_PRESETS = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.5f, 2.0f, 3.0f)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoEditorActiveToolPanel(
    state: VideoEditorState,
    onSelectVideoGallery: () -> Unit,
    onRecordVideoCamera: () -> Unit,
    onAddMergeVideoGallery: () -> Unit,
    onSplitAtPlayhead: () -> Unit,
    onMoveClipLeft: (Int) -> Unit,
    onMoveClipRight: (Int) -> Unit,
    onRemoveClip: (Int) -> Unit,
    onSelectAspectRatio: (VideoAspectRatio) -> Unit,
    onUpdateCrop: (CropRectNormalized) -> Unit,
    onResetCrop: () -> Unit,
    onRotate90: () -> Unit,
    onFlipHorizontal: () -> Unit,
    onFlipVertical: () -> Unit,
    onSelectFilter: (VideoFilterPreset) -> Unit,
    onUpdateColor: (Float, Float, Float, Float, Float) -> Unit,
    onResetColor: () -> Unit,
    onSetSpeed: (Float) -> Unit,
    onAddText: (String, Int, Boolean, Float, EditorFontStyle, Long, Long?) -> Unit,
    onUpdateTextTiming: (String, Long, Long) -> Unit = { _, _, _ -> },
    onRemoveText: (String) -> Unit,
    onAddSticker: (String, String) -> Unit,
    onUpdateStickerScale: (String, Float) -> Unit,
    onRemoveSticker: (String) -> Unit,
    onPickMusic: () -> Unit,
    onPickLicensedMusic: (LicensedMusicPreset) -> Unit = {},
    onClearMusic: () -> Unit,
    onSetOriginalVolume: (Float) -> Unit,
    onSetMuteOriginal: (Boolean) -> Unit,
    onSetMusicVolume: (Float) -> Unit,
    onUpdateWatermark: (Boolean, String, Float, WatermarkPosition) -> Unit,
    onCapturePlayheadThumb: () -> Unit,
    onPickThumbnailGallery: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        neonAccent = DeepPurple,
        contentPadding = PaddingValues(14.dp)
    ) {
        when (state.activeToolTab) {
            EditorToolTab.MEDIA -> {
                Text("Source & Multi-Clip Merge", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = TextWhite)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    GradientButton(onClick = onSelectVideoGallery, modifier = Modifier.testTag("tool_select_gallery_video")) {
                        Icon(Icons.Filled.VideoLibrary, contentDescription = null, tint = TextWhite, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Select Video", color = TextWhite)
                    }
                    OutlinedButton(onClick = onRecordVideoCamera, modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("tool_record_camera_video")) {
                        Icon(Icons.Filled.Videocam, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Record Camera", color = ElectricCyan)
                    }
                    OutlinedButton(onClick = onAddMergeVideoGallery, modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("tool_merge_video")) {
                        Icon(Icons.Filled.Add, contentDescription = null, tint = TextWhite, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Merge Clip", color = TextWhite)
                    }
                }
                if (state.clips.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    state.clips.forEachIndexed { index, clip ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(DarkSurfaceVariant)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${index + 1}. ${clip.fileName}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextWhite,
                                    maxLines = 1
                                )
                                Text(
                                    text = "${formatDurationMs(clip.effectiveDurationMs)} • ${clip.width}x${clip.height}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextLightGray
                                )
                            }
                            Row {
                                IconButton(onClick = { onMoveClipLeft(index) }, enabled = index > 0) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Move clip earlier", tint = TextWhite)
                                }
                                IconButton(onClick = { onMoveClipRight(index) }, enabled = index < state.clips.lastIndex) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Move clip later", tint = TextWhite)
                                }
                                if (state.clips.size > 1) {
                                    IconButton(onClick = { onRemoveClip(index) }) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Remove clip", tint = ErrorRed)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            EditorToolTab.TRIM_SPLIT -> {
                val clip = state.activeClip
                Text("Trim, Split & Reorder Timeline", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = TextWhite)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (clip != null) {
                        "Active Clip: ${formatDurationMs(clip.trimStartMs)} -> ${formatDurationMs(clip.trimEndMs)} (Playhead: ${formatDurationMs(state.playheadMs)})"
                    } else "Load a clip to trim or split at the playhead.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextLightGray
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GradientButton(onClick = onSplitAtPlayhead, enabled = clip != null, modifier = Modifier.testTag("panel_split_button")) {
                        Icon(Icons.Filled.ContentCut, contentDescription = null, tint = TextWhite, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Split at Playhead", color = TextWhite)
                    }
                    OutlinedButton(onClick = onAddMergeVideoGallery, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                        Icon(Icons.Filled.Add, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add Clip", color = ElectricCyan)
                    }
                }
            }

            EditorToolTab.CROP_RATIO -> {
                val clip = state.activeClip
                Text("Aspect Ratio, Crop, Rotate & Flip", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = TextWhite)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VideoAspectRatio.entries.forEach { ratio ->
                        FilterChip(
                            selected = state.aspectRatio == ratio,
                            onClick = { onSelectAspectRatio(ratio) },
                            label = { Text(ratio.label) },
                            modifier = Modifier.testTag("aspect_chip_${ratio.id}")
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    OutlinedButton(onClick = onRotate90, enabled = clip != null, modifier = Modifier.testTag("tool_rotate_90")) {
                        Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Rotate ${clip?.rotationDegrees ?: 0}°", color = TextWhite)
                    }
                    OutlinedButton(onClick = onFlipHorizontal, enabled = clip != null, modifier = Modifier.testTag("tool_flip_h")) {
                        Icon(Icons.Filled.Flip, contentDescription = null, tint = if (clip?.flipHorizontal == true) ElectricCyan else TextWhite, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Flip H", color = TextWhite)
                    }
                    OutlinedButton(onClick = onFlipVertical, enabled = clip != null, modifier = Modifier.testTag("tool_flip_v")) {
                        Icon(Icons.Filled.Flip, contentDescription = null, tint = if (clip?.flipVertical == true) ElectricCyan else TextWhite, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Flip V", color = TextWhite)
                    }
                    TextButton(onClick = onResetCrop) {
                        Text("Reset Crop", color = ElectricCyan)
                    }
                }
                Spacer(Modifier.height(6.dp))
                val zoomInset = state.cropRect.left
                Text("Crop Zoom Inset: ${(zoomInset * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = TextLightGray)
                Slider(
                    value = zoomInset,
                    onValueChange = { inset ->
                        val c = inset.coerceIn(0f, 0.35f)
                        onUpdateCrop(CropRectNormalized(left = c, top = c, right = 1f - c, bottom = 1f - c))
                    },
                    valueRange = 0f..0.35f,
                    colors = SliderDefaults.colors(thumbColor = ElectricCyan, activeTrackColor = DeepPurple)
                )
            }

            EditorToolTab.FILTERS -> {
                Text("Visual Filters", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = TextWhite)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VideoFilterPreset.entries.forEach { preset ->
                        val selected = state.adjustments.filterPreset == preset
                        Surface(
                            color = if (selected) Color(preset.accentHex).copy(alpha = 0.25f) else DarkSurfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.5.dp, if (selected) Color(preset.accentHex) else DarkOutline),
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectFilter(preset) }
                                .testTag("filter_preset_${preset.name.lowercase(Locale.US)}")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(Color(preset.accentHex))
                                )
                                Spacer(Modifier.height(5.dp))
                                Text(preset.label, style = MaterialTheme.typography.labelSmall, color = TextWhite)
                            }
                        }
                    }
                }
            }

            EditorToolTab.ADJUST -> {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Brightness, Contrast, Saturation & Temperature", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = TextWhite)
                    TextButton(onClick = onResetColor) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reset")
                    }
                }
                LabeledSliderRow("Brightness", state.adjustments.brightness, -0.4f..0.4f) { v ->
                    onUpdateColor(v, state.adjustments.contrast, state.adjustments.saturation, state.adjustments.temperature, state.adjustments.hueDegrees)
                }
                LabeledSliderRow("Contrast", state.adjustments.contrast, -0.4f..0.6f) { v ->
                    onUpdateColor(state.adjustments.brightness, v, state.adjustments.saturation, state.adjustments.temperature, state.adjustments.hueDegrees)
                }
                LabeledSliderRow("Saturation", state.adjustments.saturation, -1f..1f) { v ->
                    onUpdateColor(state.adjustments.brightness, state.adjustments.contrast, v, state.adjustments.temperature, state.adjustments.hueDegrees)
                }
                LabeledSliderRow("Temperature (Cool <-> Warm)", state.adjustments.temperature, -1f..1f) { v ->
                    onUpdateColor(state.adjustments.brightness, state.adjustments.contrast, state.adjustments.saturation, v, state.adjustments.hueDegrees)
                }
                LabeledSliderRow("Color Hue", state.adjustments.hueDegrees, -180f..180f) { v ->
                    onUpdateColor(state.adjustments.brightness, state.adjustments.contrast, state.adjustments.saturation, state.adjustments.temperature, v)
                }
            }

            EditorToolTab.SPEED -> {
                val currSpeed = state.activeClip?.speedMultiplier ?: 1f
                Text("Playback Speed (Slow Motion & Fast Motion)", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = TextWhite)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = when {
                        currSpeed < 1f -> "Slow Motion Active (${currSpeed}x) • Pitch Preserved"
                        currSpeed > 1f -> "Fast Motion Active (${currSpeed}x) • Pitch Preserved"
                        else -> "Standard Speed (1.0x)"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = ElectricCyan
                )
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SPEED_PRESETS.forEach { sp ->
                        FilterChip(
                            selected = kotlin.math.abs(currSpeed - sp) < 0.03f,
                            onClick = { onSetSpeed(sp) },
                            label = { Text("${sp}x") },
                            modifier = Modifier.testTag("speed_chip_${sp}")
                        )
                    }
                }
            }

            EditorToolTab.TEXT -> {
                var draftText by remember { mutableStateOf("") }
                var selectedColor by remember { mutableIntStateOf(EDITOR_TEXT_PALETTE.first()) }
                var pillBg by remember { mutableStateOf(true) }
                var fontSize by remember { mutableFloatStateOf(26f) }
                var fontStyle by remember { mutableStateOf(EditorFontStyle.SANS_BOLD) }
                val totalDurationMs = state.totalDurationMs.coerceAtLeast(3_000L)
                var textStartMs by remember(totalDurationMs) { mutableFloatStateOf(0f) }
                var textEndMs by remember(totalDurationMs) { mutableFloatStateOf(totalDurationMs.toFloat()) }

                Text("Add Styled & Timed Text Overlay (Drag on Preview)", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = TextWhite)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = draftText,
                        onValueChange = { draftText = it },
                        placeholder = { Text("Type title or caption...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("editor_text_input")
                    )
                    GradientButton(
                        onClick = {
                            if (draftText.isNotBlank()) {
                                val effectiveEnd = if (textEndMs >= totalDurationMs.toFloat() - 50f && state.totalDurationMs <= 0L) null else textEndMs.toLong()
                                onAddText(draftText, selectedColor, pillBg, fontSize, fontStyle, textStartMs.toLong(), effectiveEnd)
                                draftText = ""
                            }
                        },
                        enabled = draftText.isNotBlank(),
                        modifier = Modifier.testTag("editor_add_text_button")
                    ) {
                        Text("Add", color = TextWhite)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EDITOR_TEXT_PALETTE.forEach { argb ->
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(2.dp, if (selectedColor == argb) ElectricCyan else DarkOutline, CircleShape)
                                .clickable { selectedColor = argb }
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Checkbox(checked = pillBg, onCheckedChange = { pillBg = it })
                    Text("Glass Pill", style = MaterialTheme.typography.labelSmall, color = TextLightGray)
                }
                Spacer(Modifier.height(6.dp))
                Text("Font Style", style = MaterialTheme.typography.labelSmall, color = TextLightGray)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EditorFontStyle.entries.forEach { style ->
                        FilterChip(
                            selected = fontStyle == style,
                            onClick = { fontStyle = style },
                            label = { Text(style.label) },
                            modifier = Modifier.testTag("font_style_${style.name.lowercase(Locale.US)}")
                        )
                    }
                }
                LabeledSliderRow("Font Size", fontSize, 16f..42f) { fontSize = it }
                Text(
                    text = "Display Window: ${formatDurationMs(textStartMs.toLong())} – ${formatDurationMs(textEndMs.toLong())}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ElectricCyan
                )
                RangeSlider(
                    value = textStartMs.coerceIn(0f, totalDurationMs.toFloat())..textEndMs.coerceIn(textStartMs + 250f, totalDurationMs.toFloat().coerceAtLeast(300f)),
                    onValueChange = { range ->
                        textStartMs = range.start
                        textEndMs = range.endInclusive.coerceAtLeast(range.start + 250f)
                    },
                    valueRange = 0f..totalDurationMs.toFloat().coerceAtLeast(500f),
                    colors = SliderDefaults.colors(
                        thumbColor = ElectricCyan,
                        activeTrackColor = DeepPurple,
                        inactiveTrackColor = DarkOutline
                    ),
                    modifier = Modifier.fillMaxWidth().height(28.dp).testTag("editor_text_duration_slider")
                )
                if (state.textOverlays.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    state.textOverlays.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            FilterChip(
                                selected = true,
                                onClick = { onRemoveText(item.id) },
                                label = {
                                    Text("${item.text} (${item.fontStyle.label} • ${formatDurationMs(item.startMs)}-${formatDurationMs(item.endMs ?: totalDurationMs)}) ×")
                                }
                            )
                            TextButton(onClick = { onUpdateTextTiming(item.id, state.playheadMs, (item.endMs ?: totalDurationMs).coerceAtLeast(state.playheadMs + 500L)) }) {
                                Text("Set Start", style = MaterialTheme.typography.labelSmall, color = ElectricCyan)
                            }
                        }
                    }
                }
            }

            EditorToolTab.STICKERS -> {
                Text("Stickers (Tap to Add, Drag on Preview)", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = TextWhite)
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EDITOR_STICKERS.forEach { (emoji, label) ->
                        Surface(
                            color = DarkSurfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, DarkOutline),
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onAddSticker(emoji, label) }
                                .testTag("sticker_add_$label")
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(emoji, fontSize = 22.sp)
                                Text(label, style = MaterialTheme.typography.labelSmall, color = TextLightGray)
                            }
                        }
                    }
                }
                state.stickerOverlays.forEach { sticker ->
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(sticker.emoji, fontSize = 20.sp)
                        Slider(
                            value = sticker.scale,
                            onValueChange = { onUpdateStickerScale(sticker.id, it) },
                            valueRange = 0.6f..2.2f,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { onRemoveSticker(sticker.id) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Remove sticker", tint = ErrorRed)
                        }
                    }
                }
            }

            EditorToolTab.AUDIO -> {
                Text("Licensed Music & Audio Mixer", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = TextWhite)
                Spacer(Modifier.height(8.dp))
                Text("Licensed NOVA Soundtracks (Royalty-Free)", style = MaterialTheme.typography.labelSmall, color = ElectricCyan)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NovaMusicSynthesizer.LICENSED_TRACKS.forEach { preset ->
                        val active = state.audio.musicTitle?.contains(preset.title) == true
                        FilterChip(
                            selected = active,
                            onClick = { onPickLicensedMusic(preset) },
                            label = { Text("${preset.title} (${preset.bpm} BPM)") },
                            modifier = Modifier.testTag("licensed_music_${preset.id}")
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GradientButton(onClick = onPickMusic, modifier = Modifier.testTag("tool_pick_music_button")) {
                        Icon(Icons.Filled.MusicNote, contentDescription = null, tint = TextWhite, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.audio.musicTitle != null) "Device Audio File" else "Add Music File", color = TextWhite)
                    }
                    if (state.audio.musicUri != null) {
                        OutlinedButton(onClick = onClearMusic) {
                            Text("Remove Track", color = ErrorRed)
                        }
                    }
                }
                if (state.audio.musicTitle != null) {
                    Spacer(Modifier.height(6.dp))
                    Text("Track: ${state.audio.musicTitle}", style = MaterialTheme.typography.labelMedium, color = ElectricCyan)
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("Mute Original Video Audio", style = MaterialTheme.typography.bodySmall, color = TextWhite)
                    Switch(checked = state.audio.muteOriginal, onCheckedChange = onSetMuteOriginal)
                }
                LabeledSliderRow("Original Video Volume", state.audio.originalVolume, 0f..2f, enabled = !state.audio.muteOriginal) {
                    onSetOriginalVolume(it)
                }
                LabeledSliderRow("Background Music Volume", state.audio.musicVolume, 0f..2f, enabled = state.audio.musicUri != null) {
                    onSetMusicVolume(it)
                }
            }

            EditorToolTab.WATERMARK -> {
                Text("NOVA Studio Watermark", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = TextWhite)
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Show Watermark Overlay", style = MaterialTheme.typography.bodySmall, color = TextWhite)
                    Switch(
                        checked = state.watermark.enabled,
                        onCheckedChange = {
                            onUpdateWatermark(it, state.watermark.text, state.watermark.opacity, state.watermark.position)
                        }
                    )
                }
                OutlinedTextField(
                    value = state.watermark.text,
                    onValueChange = {
                        onUpdateWatermark(state.watermark.enabled, it, state.watermark.opacity, state.watermark.position)
                    },
                    label = { Text("Watermark Text") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LabeledSliderRow("Watermark Opacity", state.watermark.opacity, 0.2f..1f) { op ->
                    onUpdateWatermark(state.watermark.enabled, state.watermark.text, op, state.watermark.position)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    WatermarkPosition.entries.forEach { pos ->
                        FilterChip(
                            selected = state.watermark.position == pos,
                            onClick = { onUpdateWatermark(state.watermark.enabled, state.watermark.text, state.watermark.opacity, pos) },
                            label = { Text(pos.label) }
                        )
                    }
                }
            }

            EditorToolTab.THUMBNAIL -> {
                Text("Video Cover Thumbnail", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = TextWhite)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    val thumbPreview = state.customThumbnailUri ?: state.capturedThumbnailPath
                    if (!thumbPreview.isNullOrBlank()) {
                        AsyncImage(
                            model = thumbPreview,
                            contentDescription = "Selected video thumbnail",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(76.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .border(1.dp, ElectricCyan, RoundedCornerShape(12.dp))
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        GradientButton(onClick = onCapturePlayheadThumb, enabled = state.activeClip != null, modifier = Modifier.testTag("tool_capture_thumb_frame")) {
                            Icon(Icons.Filled.CameraAlt, contentDescription = null, tint = TextWhite, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Capture Current Frame", color = TextWhite)
                        }
                        OutlinedButton(onClick = onPickThumbnailGallery, modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("tool_pick_gallery_thumb")) {
                            Icon(Icons.Filled.PhotoLibrary, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Pick Cover from Gallery", color = ElectricCyan)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LabeledSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    enabled: Boolean = true,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = TextLightGray)
            Text(String.format(Locale.US, "%.2f", value), style = MaterialTheme.typography.labelSmall, color = ElectricCyan)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            enabled = enabled,
            colors = SliderDefaults.colors(
                thumbColor = ElectricCyan,
                activeTrackColor = DeepPurple,
                inactiveTrackColor = DarkOutline
            ),
            modifier = Modifier.height(28.dp)
        )
    }
}
