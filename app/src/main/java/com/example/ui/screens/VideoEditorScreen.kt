package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.CreatorChannel
import com.example.editor.ExportPipelineState
import com.example.editor.ExportQuality
import com.example.editor.ExportResolution
import com.example.ui.components.AnimatedErrorShakeBox
import com.example.ui.components.AnimatedUploadProgressCard
import com.example.ui.components.AnimatedUploadSuccessCard
import com.example.ui.components.VideoEditorActiveToolPanel
import com.example.ui.components.VideoEditorPreviewStage
import com.example.ui.components.VideoEditorTimelineBar
import com.example.ui.components.VideoEditorToolToolbar
import com.example.ui.components.View1onVideoPlayer
import com.example.ui.theme.DarkBlackBg
import com.example.ui.theme.DarkGlassElevated
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.DarkSurfaceVariant
import com.example.ui.theme.DeepPurple
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.GlassCard
import com.example.ui.theme.GradientButton
import com.example.ui.theme.MonetizationGreen
import com.example.ui.theme.NeonBadge
import com.example.ui.theme.PremiumDarkBackdrop
import com.example.ui.theme.TextLightGray
import com.example.ui.theme.TextWhite
import com.example.ui.viewmodel.VideoEditorViewModel
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VideoEditorScreen(
    viewModel: VideoEditorViewModel,
    myChannel: CreatorChannel?,
    currentUserId: String,
    publicUserId: String?,
    uploadsEnabled: Boolean,
    initialVideoUri: String? = null,
    onBack: () -> Unit,
    onPublishedWatchVideo: (String) -> Unit
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showExportSheet by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    var showFinalPreviewPlayer by remember { mutableStateOf(false) }
    var replaceModeOnPick by remember { mutableStateOf(true) }
    var pendingRecordUri by remember { mutableStateOf<Uri?>(null) }

    LaunchedEffect(initialVideoUri) {
        viewModel.loadInitialVideoIfNeeded(context, initialVideoUri)
    }

    val pickVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.addOrReplaceVideoClip(context, uri, replaceExisting = replaceModeOnPick)
        }
    }

    val recordVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CaptureVideo()
    ) { success ->
        val uri = pendingRecordUri
        if (success && uri != null) {
            viewModel.addOrReplaceVideoClip(context, uri, replaceExisting = state.clips.isEmpty())
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val outUri = createEditorTempVideoUri(context)
            pendingRecordUri = outUri
            recordVideoLauncher.launch(outUri)
        } else {
            viewModel.reportNotice("Camera permission is required to record video. Allow Camera access or select from Gallery.")
        }
    }

    val launchCameraRecord: () -> Unit = {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            val outUri = createEditorTempVideoUri(context)
            pendingRecordUri = outUri
            recordVideoLauncher.launch(outUri)
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val pickThumbnailLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.setCustomThumbnailUri(uri)
    }

    val pickAudioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.attachMusicTrack(context, uri)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.MovieCreation, contentDescription = null, tint = ElectricCyan)
                        Text("NOVA Video Studio", fontWeight = FontWeight.Bold, color = TextWhite)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextWhite)
                    }
                },
                actions = {
                    if (state.clips.isNotEmpty() || state.textOverlays.isNotEmpty() || !state.adjustments.isDefault) {
                        IconButton(
                            onClick = { showDiscardDialog = true },
                            modifier = Modifier.testTag("editor_discard_button")
                        ) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = "Discard edits", tint = ErrorRed)
                        }
                    }
                    GradientButton(
                        onClick = { showExportSheet = true },
                        enabled = state.clips.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        minHeight = 40.dp,
                        modifier = Modifier
                            .padding(end = 10.dp)
                            .testTag("editor_open_export_button")
                    ) {
                        Text("Export", color = TextWhite, fontWeight = FontWeight.Bold)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBlackBg)
            )
        }
    ) { innerPadding ->
        PremiumDarkBackdrop(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (state.publishedVideoId != null) {
                AnimatedUploadSuccessCard(
                    title = "Edited Video Live on NOVA!",
                    subtitle = "Exported via native Media3 Transformer and published to Cloud Firestore & NOVA Home Feed.",
                    primaryCtaLabel = "Watch Published Video",
                    onPrimaryClick = {
                        val vid = state.publishedVideoId ?: return@AnimatedUploadSuccessCard
                        onPublishedWatchVideo(vid)
                    },
                    onUploadAnother = {
                        showExportSheet = false
                        viewModel.cancelExport()
                    },
                    modifier = Modifier.padding(16.dp)
                )
                return@PremiumDarkBackdrop
            }

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isWideDesktopOrTablet = maxWidth >= 840.dp

                val draftAndNoticeBanner: @Composable () -> Unit = {
                    AnimatedVisibility(visible = !state.statusNotice.isNullOrBlank()) {
                        Surface(
                            color = DarkSurfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = state.statusNotice.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ElectricCyan,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = viewModel::clearStatusNotice, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Filled.Close, contentDescription = "Dismiss", tint = TextLightGray, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (state.hasSavedDraft) {
                                OutlinedButton(
                                    onClick = { viewModel.restoreSavedDraft(context) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.defaultMinSize(minHeight = 36.dp).testTag("editor_restore_draft_button")
                                ) {
                                    Icon(Icons.Filled.Restore, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Restore Draft", style = MaterialTheme.typography.labelSmall, color = ElectricCyan)
                                }
                            }
                            if (state.clips.isNotEmpty() || state.textOverlays.isNotEmpty() || !state.adjustments.isDefault) {
                                OutlinedButton(
                                    onClick = {
                                        viewModel.saveDraftNow(context)
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.defaultMinSize(minHeight = 36.dp).testTag("editor_save_draft_button")
                                ) {
                                    Icon(Icons.Filled.Save, contentDescription = null, tint = TextWhite, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Save Draft", style = MaterialTheme.typography.labelSmall, color = TextWhite)
                                }
                            }
                        }
                    }
                }

                val previewAndTimelineColumn: @Composable () -> Unit = {
                    VideoEditorPreviewStage(
                        state = state,
                        onTogglePlay = viewModel::setPlaying,
                        onPlayheadTick = viewModel::updatePlayhead,
                        onMoveText = viewModel::moveTextOverlay,
                        onMoveSticker = viewModel::moveStickerOverlay,
                        onPickFromGallery = {
                            replaceModeOnPick = true
                            pickVideoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                        },
                        onRecordCamera = launchCameraRecord
                    )

                    if (state.clips.isNotEmpty()) {
                        VideoEditorTimelineBar(
                            state = state,
                            onSelectClip = viewModel::selectActiveClip,
                            onRemoveClip = viewModel::removeClipAt,
                            onAddMergeClip = {
                                replaceModeOnPick = false
                                pickVideoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                            },
                            onSplitAtPlayhead = viewModel::splitAtPlayhead,
                            onUpdateTrim = viewModel::updateActiveClipTrim,
                            onScrubPlayhead = viewModel::updatePlayhead,
                            onZoomChange = viewModel::setTimelineZoom,
                            onAudioLaneClick = { viewModel.selectToolTab(com.example.editor.EditorToolTab.AUDIO) },
                            onTextBlockClick = { item ->
                                viewModel.selectToolTab(com.example.editor.EditorToolTab.TEXT)
                                viewModel.updatePlayhead(item.startMs)
                            }
                        )
                    }
                }

                val toolsAndPanelColumn: @Composable () -> Unit = {
                    VideoEditorToolToolbar(
                        selectedTab = state.activeToolTab,
                        onSelectTab = viewModel::selectToolTab
                    )

                    VideoEditorActiveToolPanel(
                        state = state,
                        onSelectVideoGallery = {
                            replaceModeOnPick = true
                            pickVideoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                        },
                        onRecordVideoCamera = launchCameraRecord,
                        onAddMergeVideoGallery = {
                            replaceModeOnPick = false
                            pickVideoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                        },
                        onSplitAtPlayhead = viewModel::splitAtPlayhead,
                        onMoveClipLeft = viewModel::moveClipLeft,
                        onMoveClipRight = viewModel::moveClipRight,
                        onRemoveClip = viewModel::removeClipAt,
                        onSelectAspectRatio = viewModel::setAspectRatio,
                        onUpdateCrop = viewModel::updateCropRect,
                        onResetCrop = viewModel::resetCrop,
                        onRotate90 = viewModel::rotateActiveClip90,
                        onFlipHorizontal = viewModel::toggleFlipHorizontal,
                        onFlipVertical = viewModel::toggleFlipVertical,
                        onSelectFilter = viewModel::selectFilter,
                        onUpdateColor = { b, c, s, t, h -> viewModel.updateColorAdjustments(b, c, s, t, h) },
                        onResetColor = viewModel::resetColorAdjustments,
                        onSetSpeed = viewModel::setActiveClipSpeed,
                        onAddText = { txt, color, pill, size, style, startMs, endMs ->
                            viewModel.addTextOverlay(txt, color, pill, size, style, startMs, endMs)
                        },
                        onUpdateTextTiming = viewModel::updateTextTiming,
                        onRemoveText = viewModel::removeTextOverlay,
                        onAddSticker = viewModel::addStickerOverlay,
                        onUpdateStickerScale = viewModel::updateStickerScale,
                        onRemoveSticker = viewModel::removeStickerOverlay,
                        onPickMusic = { pickAudioLauncher.launch(arrayOf("audio/*")) },
                        onPickLicensedMusic = { preset -> viewModel.attachLicensedMusic(context, preset) },
                        onClearMusic = viewModel::clearMusicTrack,
                        onSetOriginalVolume = viewModel::setOriginalVolume,
                        onSetMuteOriginal = viewModel::setMuteOriginal,
                        onSetMusicVolume = viewModel::setMusicVolume,
                        onUpdateWatermark = viewModel::updateWatermark,
                        onCapturePlayheadThumb = { viewModel.captureThumbnailAtPlayhead(context) },
                        onPickThumbnailGallery = {
                            pickThumbnailLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                    )
                }

                if (isWideDesktopOrTablet) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1.05f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            draftAndNoticeBanner()
                            previewAndTimelineColumn()
                        }
                        Column(
                            modifier = Modifier
                                .weight(0.95f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            toolsAndPanelColumn()
                            Spacer(Modifier.height(16.dp))
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 760.dp)
                            .align(Alignment.TopCenter)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        draftAndNoticeBanner()
                        previewAndTimelineColumn()
                        toolsAndPanelColumn()
                        Spacer(Modifier.height(16.dp))
                    }
                }
            }
        }
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            containerColor = DarkGlassElevated,
            title = { Text("Discard All Edits?", color = TextWhite, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "All timeline trims, filters, color adjustments, text overlays, and stickers will be cleared. Your original video file will remain untouched.",
                    color = TextLightGray
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.discardEdits(context)
                        showDiscardDialog = false
                    },
                    modifier = Modifier.testTag("confirm_discard_edits_button")
                ) {
                    Text("Discard Edits", color = ErrorRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) {
                    Text("Keep Editing", color = ElectricCyan)
                }
            }
        )
    }

    if (showExportSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = {
                if (state.exportState !is ExportPipelineState.Exporting && !state.isPublishing) {
                    showExportSheet = false
                }
            },
            sheetState = sheetState,
            containerColor = DarkGlassElevated,
            scrimColor = Color.Black.copy(alpha = 0.7f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                NeonBadge(text = "Native Media3 MP4 Export", accentColor = ElectricCyan)
                Text(
                    text = "Export & Publish to NOVA",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = TextWhite
                )

                // Resolution Selector (720p, 1080p, Original MP4)
                Text("Export Resolution", style = MaterialTheme.typography.labelMedium, color = TextLightGray)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ExportResolution.entries.forEach { res ->
                        FilterChip(
                            selected = state.exportResolution == res,
                            onClick = { viewModel.setExportResolution(res) },
                            enabled = state.exportState !is ExportPipelineState.Exporting,
                            label = { Text(res.badge) },
                            modifier = Modifier.testTag("export_res_${res.name.lowercase()}")
                        )
                    }
                }

                // Quality Selector (Standard, High, Ultra)
                Text("Encoding Quality", style = MaterialTheme.typography.labelMedium, color = TextLightGray)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExportQuality.entries.forEach { quality ->
                        FilterChip(
                            selected = state.exportQuality == quality,
                            onClick = { viewModel.setExportQuality(quality) },
                            enabled = state.exportState !is ExportPipelineState.Exporting,
                            label = { Text(quality.label) },
                            modifier = Modifier.testTag("export_quality_${quality.name.lowercase()}")
                        )
                    }
                }

                when (val exportState = state.exportState) {
                    ExportPipelineState.Idle -> {
                        GradientButton(
                            onClick = {
                                showFinalPreviewPlayer = false
                                viewModel.startExport(context)
                            },
                            modifier = Modifier.fillMaxWidth().testTag("export_start_button")
                        ) {
                            Text("Render ${state.exportResolution.label} • ${state.exportQuality.label} MP4", color = TextWhite, fontWeight = FontWeight.Bold)
                        }
                    }

                    is ExportPipelineState.Exporting -> {
                        AnimatedUploadProgressCard(
                            progress = exportState.progress,
                            statusLabel = "${exportState.statusLabel} • ${state.exportResolution.badge}"
                        )
                        OutlinedButton(
                            onClick = viewModel::cancelExport,
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("export_cancel_button")
                        ) {
                            Text("Cancel Export", color = ErrorRed, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    is ExportPipelineState.Error -> {
                        AnimatedErrorShakeBox(
                            errorMessage = exportState.message,
                            errorNonce = exportState.message.hashCode(),
                            canRetry = true,
                            onRetry = { viewModel.startExport(context) }
                        )
                    }

                    is ExportPipelineState.Completed -> {
                        GlassCard(neonAccent = MonetizationGreen) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MonetizationGreen)
                                Text(
                                    text = "MP4 Ready (${exportState.resolutionLabel})",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = TextWhite
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { showFinalPreviewPlayer = !showFinalPreviewPlayer },
                                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("export_preview_final_button")
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (showFinalPreviewPlayer) "Hide Preview" else "Preview Final", color = ElectricCyan)
                                }
                                OutlinedButton(
                                    onClick = { viewModel.saveExportedToGallery(context) },
                                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("export_save_gallery_button")
                                ) {
                                    Icon(Icons.Filled.Download, contentDescription = null, tint = TextWhite, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Save Gallery", color = TextWhite)
                                }
                            }
                            if (state.gallerySavedUri != null) {
                                Spacer(Modifier.height(6.dp))
                                Text("Saved to Device Gallery (Movies/NOVA)", style = MaterialTheme.typography.labelSmall, color = MonetizationGreen)
                            }
                        }

                        if (showFinalPreviewPlayer) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(state.aspectRatio.ratio)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.Black)
                            ) {
                                View1onVideoPlayer(
                                    videoUrl = exportState.outputUriString,
                                    isFullscreen = false,
                                    onToggleFullscreen = {},
                                    autoPlay = true,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }

                        // Publish Edited Video directly to Firebase Storage + Firestore Home Feed
                        GlassCard(neonAccent = DeepPurple) {
                            Text("Publish to NOVA Home Feed", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = TextWhite)
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = state.caption,
                                onValueChange = viewModel::updateCaption,
                                label = { Text("Caption") },
                                placeholder = { Text("Describe your edited NOVA video...") },
                                maxLines = 3,
                                modifier = Modifier.fillMaxWidth().testTag("export_caption_input")
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = state.hashtags,
                                onValueChange = viewModel::updateHashtags,
                                label = { Text("Hashtags") },
                                placeholder = { Text("#nova #edit #cinema") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(10.dp))
                            if (!state.publishError.isNullOrBlank()) {
                                Text(state.publishError.orEmpty(), color = ErrorRed, style = MaterialTheme.typography.bodySmall)
                                Spacer(Modifier.height(6.dp))
                            }
                            if (state.isPublishing) {
                                LinearProgressIndicator(
                                    progress = { state.publishProgress },
                                    color = ElectricCyan,
                                    modifier = Modifier.fillMaxWidth().height(8.dp)
                                )
                                Spacer(Modifier.height(6.dp))
                            }
                            GradientButton(
                                onClick = {
                                    viewModel.publishExportedToFeed(
                                        context = context,
                                        ownerUid = currentUserId,
                                        publicUserId = publicUserId ?: myChannel?.resolvedUsername,
                                        creatorName = myChannel?.channelName?.ifBlank { null } ?: "NOVA Creator",
                                        creatorAvatarUrl = myChannel?.resolvedProfilePhoto,
                                        uploadsEnabled = uploadsEnabled
                                    )
                                },
                                enabled = !state.isPublishing,
                                modifier = Modifier.fillMaxWidth().testTag("export_publish_feed_button")
                            ) {
                                Icon(Icons.Filled.CloudUpload, contentDescription = null, tint = TextWhite, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (state.isPublishing) "Publishing (${(state.publishProgress * 100).toInt()}%)..." else "Publish to Home Feed",
                                    color = TextWhite,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun createEditorTempVideoUri(context: Context): Uri {
    val dir = File(context.cacheDir, "editor_captures").apply { mkdirs() }
    val outFile = File(dir, "capture_${System.currentTimeMillis()}.mp4")
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
}
