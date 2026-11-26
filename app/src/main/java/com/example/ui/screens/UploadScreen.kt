package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.model.CategoryItem
import com.example.data.model.CreatorChannel
import com.example.data.remote.UploadMediaKind
import com.example.ui.components.AnimatedErrorShakeBox
import com.example.ui.components.AnimatedUploadProgressCard
import com.example.ui.components.AnimatedUploadSuccessCard
import com.example.ui.components.MediaSourceOptionRow
import com.example.ui.components.MediaUploadOptionsBottomSheet
import com.example.ui.components.View1onSubTopBar
import com.example.ui.components.View1onVideoPlayer
import com.example.ui.theme.DeepPurple
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.GlassCard
import com.example.ui.theme.GradientButton
import com.example.ui.theme.NeonBadge
import com.example.ui.theme.PremiumDarkBackdrop
import com.example.ui.theme.TextLightGray
import com.example.ui.theme.TextWhite
import com.example.ui.viewmodel.UploadViewModel
import java.io.File

private enum class PendingCameraAction {
    PHOTO,
    VIDEO
}

@Composable
fun UploadScreen(
    viewModel: UploadViewModel,
    myChannel: CreatorChannel?,
    currentUserId: String,
    publicUserId: String? = null,
    uploadsEnabled: Boolean,
    dynamicCategories: List<CategoryItem> = emptyList(),
    initialMediaUri: String? = null,
    initialMediaKind: UploadMediaKind? = null,
    onBack: () -> Unit,
    onWatchUploadedVideo: (String) -> Unit,
    onPostPublished: () -> Unit = onBack,
    onCreateChannelClick: () -> Unit = {},
    onOpenVideoEditor: (String?) -> Unit = {}
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    var pendingCaptureUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraAction by remember { mutableStateOf<PendingCameraAction?>(null) }
    var permissionMessage by remember { mutableStateOf<String?>(null) }
    var showCategoryMenu by remember { mutableStateOf(false) }
    var showSourceBottomSheet by remember { mutableStateOf(false) }

    LaunchedEffect(initialMediaUri, initialMediaKind) {
        if (!initialMediaUri.isNullOrBlank() && initialMediaKind != null) {
            runCatching { Uri.parse(initialMediaUri) }.getOrNull()?.let { parsed ->
                viewModel.setSelectedMedia(context, parsed, initialMediaKind)
            }
        }
    }

    val takePhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val captured = pendingCaptureUri
        if (success && captured != null) {
            viewModel.setSelectedMedia(context, captured, UploadMediaKind.IMAGE)
            showSourceBottomSheet = false
        }
    }

    val pickImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.setSelectedMedia(context, uri, UploadMediaKind.IMAGE)
            showSourceBottomSheet = false
        }
    }

    val pickVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.setSelectedMedia(context, uri, UploadMediaKind.VIDEO)
            showSourceBottomSheet = false
        }
    }

    val captureVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CaptureVideo()
    ) { success ->
        val recorded = pendingCaptureUri
        if (success && recorded != null) {
            viewModel.setSelectedMedia(context, recorded, UploadMediaKind.VIDEO)
            showSourceBottomSheet = false
        }
    }

    val pickThumbnailLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.setSelectedThumbnail(context, uri)
        }
    }

    val launchCameraCapture: (PendingCameraAction) -> Unit = { action ->
        permissionMessage = null
        val uri = createTempUploadUri(
            context,
            isVideo = action == PendingCameraAction.VIDEO
        )
        pendingCaptureUri = uri
        if (action == PendingCameraAction.PHOTO) {
            takePhotoLauncher.launch(uri)
        } else {
            captureVideoLauncher.launch(uri)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingCameraAction ?: PendingCameraAction.PHOTO
        if (granted) {
            launchCameraCapture(action)
        } else {
            permissionMessage = "Camera permission is required to capture photos or record videos. Grant permission in settings or select from Gallery."
        }
    }

    val requestCameraAction: (PendingCameraAction) -> Unit = { action ->
        pendingCameraAction = action
        val hasCam = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasCam) {
            launchCameraCapture(action)
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val resolvedCreatorName = myChannel?.channelName?.ifBlank { null } ?: "NOVA Creator"
    val resolvedAvatarUrl = myChannel?.resolvedProfilePhoto

    val triggerPublish: () -> Unit = {
        viewModel.publishMedia(
            context = context,
            ownerUid = currentUserId,
            publicUserId = publicUserId ?: myChannel?.resolvedUsername,
            creatorName = resolvedCreatorName,
            creatorAvatarUrl = resolvedAvatarUrl,
            uploadsEnabled = uploadsEnabled
        )
    }

    Scaffold(
        topBar = { View1onSubTopBar(title = "Upload Studio", onBack = onBack) }
    ) { innerPadding ->
        PremiumDarkBackdrop(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (state.publishedVideoId != null) {
                AnimatedUploadSuccessCard(
                    title = "Video Published to NOVA!",
                    subtitle = "Your video is now live in the Home feed and saved to Cloud Firestore.",
                    primaryCtaLabel = "Watch Video",
                    onPrimaryClick = {
                        val vid = state.publishedVideoId ?: return@AnimatedUploadSuccessCard
                        viewModel.resetUpload()
                        onWatchUploadedVideo(vid)
                    },
                    onUploadAnother = { viewModel.resetUpload() }
                )
                return@PremiumDarkBackdrop
            }

            if (state.publishedPostId != null) {
                AnimatedUploadSuccessCard(
                    title = "Photo Post Published!",
                    subtitle = "Your photo, caption, and hashtags are live on the Home feed.",
                    primaryCtaLabel = "View in Feed",
                    onPrimaryClick = {
                        viewModel.resetUpload()
                        onPostPublished()
                    },
                    onUploadAnother = { viewModel.resetUpload() }
                )
                return@PremiumDarkBackdrop
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (myChannel == null) {
                    GlassCard(
                        neonAccent = ElectricBlue,
                        shape = RoundedCornerShape(18.dp),
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Creator Channel Optional",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = TextWhite
                            )
                            Text(
                                text = "You can upload photos and videos immediately, or set up your Creator Channel first for full analytics and monetization.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextLightGray
                            )
                            Button(
                                onClick = onCreateChannelClick,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("upload_create_channel_button")
                            ) {
                                Text("Create Channel")
                            }
                        }
                    }
                }

                // 4-Option Media Selector Panel + Trigger for Bottom Sheet
                GlassCard(
                    neonAccent = DeepPurple,
                    shape = RoundedCornerShape(20.dp),
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                NeonBadge(text = "Step 1 • Select Media", accentColor = DeepPurple)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Photo or Video Source",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = TextWhite
                                )
                            }
                            OutlinedButton(
                                onClick = { showSourceBottomSheet = true },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("open_upload_options_sheet")
                            ) {
                                Text("Options Sheet")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                MediaSourceOptionRow(
                                    title = "Camera",
                                    subtitle = "Capture photo",
                                    icon = Icons.Filled.CameraAlt,
                                    accent = ElectricCyan,
                                    tag = "camera_photo_button",
                                    onClick = { requestCameraAction(PendingCameraAction.PHOTO) }
                                )
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                MediaSourceOptionRow(
                                    title = "Gallery",
                                    subtitle = "Pick photo",
                                    icon = Icons.Filled.PhotoLibrary,
                                    accent = DeepPurple,
                                    tag = "gallery_photo_button",
                                    onClick = {
                                        pickImageLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                MediaSourceOptionRow(
                                    title = "Select Video",
                                    subtitle = "Pick video",
                                    icon = Icons.Filled.VideoLibrary,
                                    accent = ElectricBlue,
                                    tag = "pick_video_button",
                                    onClick = {
                                        pickVideoLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                        )
                                    }
                                )
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                MediaSourceOptionRow(
                                    title = "Record Video",
                                    subtitle = "Camera video",
                                    icon = Icons.Filled.Videocam,
                                    accent = DeepPurple,
                                    tag = "record_video_button",
                                    onClick = { requestCameraAction(PendingCameraAction.VIDEO) }
                                )
                            }
                        }

                        if (!permissionMessage.isNullOrBlank()) {
                            Surface(
                                color = Color(0x33EF4444),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("camera_permission_error_text")
                            ) {
                                Text(
                                    text = permissionMessage.orEmpty(),
                                    color = Color(0xFFFCA5A5),
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }

                // Animated Media Preview Container
                val previewSource = state.selectedVideoUri?.toString()
                    ?: state.directVideoUrl.trim().takeIf { it.startsWith("https://") }

                AnimatedVisibility(
                    visible = previewSource != null,
                    enter = fadeIn(tween(260)) + expandVertically(tween(260)),
                    exit = fadeOut(tween(180))
                ) {
                    GlassCard(
                        neonAccent = ElectricCyan,
                        shape = RoundedCornerShape(20.dp),
                        contentPadding = PaddingValues(14.dp),
                        modifier = Modifier.testTag("media_preview_card")
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (state.selectedMediaKind == UploadMediaKind.IMAGE) {
                                        "Photo Preview"
                                    } else {
                                        "Video Preview"
                                    },
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = TextWhite
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (state.selectedMediaKind == UploadMediaKind.VIDEO) {
                                        GradientButton(
                                            onClick = { onOpenVideoEditor(state.selectedVideoUri?.toString()) },
                                            minHeight = 40.dp,
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            modifier = Modifier.testTag("open_video_editor_from_preview")
                                        ) {
                                            Text("Edit Video", color = TextWhite, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = { showSourceBottomSheet = true },
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("change_media_button")
                                    ) {
                                        Icon(Icons.Filled.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Change")
                                    }
                                    OutlinedButton(
                                        onClick = viewModel::clearSelectedMedia,
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("cancel_media_button")
                                    ) {
                                        Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Cancel")
                                    }
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(if (state.selectedMediaKind == UploadMediaKind.IMAGE) 4f / 3f else 16f / 9f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFF0A0B14))
                            ) {
                                if (state.selectedMediaKind == UploadMediaKind.IMAGE) {
                                    AsyncImage(
                                        model = state.selectedVideoUri ?: previewSource,
                                        contentDescription = "Selected photo preview",
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .testTag("image_preview_view"),
                                        contentScale = ContentScale.Crop
                                    )
                                } else {
                                    View1onVideoPlayer(
                                        videoUrl = previewSource.orEmpty(),
                                        isFullscreen = false,
                                        onToggleFullscreen = {},
                                        autoPlay = false,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .testTag("video_preview_view")
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                state.formattedFileSize?.let { sizeText ->
                                    NeonBadge(
                                        text = "Size: $sizeText",
                                        accentColor = ElectricCyan,
                                        modifier = Modifier.testTag("selected_file_size_badge")
                                    )
                                }
                                state.mimeType?.let { mime ->
                                    NeonBadge(text = mime, accentColor = DeepPurple)
                                }
                            }
                        }
                    }
                }

                // Media Type & Direct HTTPS URL Support
                GlassCard(
                    neonAccent = ElectricBlue,
                    shape = RoundedCornerShape(20.dp),
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "2. Details, Caption & Hashtags",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = TextWhite
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = state.selectedMediaKind == UploadMediaKind.IMAGE,
                                onClick = { viewModel.updateMediaKind(UploadMediaKind.IMAGE) },
                                label = { Text("Photo Post") },
                                modifier = Modifier.testTag("media_type_image_chip")
                            )
                            FilterChip(
                                selected = state.selectedMediaKind == UploadMediaKind.VIDEO,
                                onClick = { viewModel.updateMediaKind(UploadMediaKind.VIDEO) },
                                label = { Text("Video") },
                                modifier = Modifier.testTag("media_type_video_chip")
                            )
                        }

                        OutlinedTextField(
                            value = state.directVideoUrl,
                            onValueChange = viewModel::updateDirectUrl,
                            label = { Text("Direct HTTPS Media URL (optional)") },
                            placeholder = { Text("https://...") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("direct_media_url_input")
                        )

                        if (state.selectedMediaKind == UploadMediaKind.VIDEO) {
                            OutlinedTextField(
                                value = state.title,
                                onValueChange = viewModel::updateTitle,
                                label = { Text("Video Title *") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("upload_title_input")
                            )
                        }

                        OutlinedTextField(
                            value = state.description,
                            onValueChange = viewModel::updateDescription,
                            label = {
                                Text(
                                    if (state.selectedMediaKind == UploadMediaKind.IMAGE) {
                                        "Photo Caption *"
                                    } else {
                                        "Video Caption / Description"
                                    }
                                )
                            },
                            placeholder = { Text("Write what's happening on NOVA...") },
                            minLines = 3,
                            maxLines = 5,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("upload_caption_input")
                        )

                        OutlinedTextField(
                            value = state.hashtagsInput,
                            onValueChange = viewModel::updateHashtags,
                            label = { Text("Hashtags") },
                            placeholder = { Text("#nova #creator #trending") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("upload_hashtags_input")
                        )

                        if (state.selectedMediaKind == UploadMediaKind.VIDEO) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Video Thumbnail",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextWhite
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            pickThumbnailLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("pick_thumbnail_button")
                                    ) {
                                        Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            if (state.selectedThumbnailUri != null) "Change Thumbnail" else "Select Thumbnail"
                                        )
                                    }
                                }

                                if (state.selectedThumbnailUri != null) {
                                    AsyncImage(
                                        model = state.selectedThumbnailUri,
                                        contentDescription = "Selected video thumbnail preview",
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(16f / 9f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .border(1.dp, ElectricBlue.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                            .testTag("selected_thumbnail_preview"),
                                        contentScale = ContentScale.Crop
                                    )
                                } else {
                                    Text(
                                        text = "Auto-thumbnail frame is extracted automatically from your video if not selected.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextLightGray
                                    )
                                }

                                OutlinedTextField(
                                    value = state.thumbnailUrl,
                                    onValueChange = viewModel::updateThumbnailUrl,
                                    label = { Text("Or Custom Thumbnail HTTPS URL (optional)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }

                        Box {
                            OutlinedButton(
                                onClick = { showCategoryMenu = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text("Category: ${state.category}")
                            }
                            val allCategories = remember(dynamicCategories) {
                                (VIEW1ON_CATEGORIES.filter { it != "All" } + dynamicCategories.map { it.name })
                                    .distinct()
                            }
                            DropdownMenu(
                                expanded = showCategoryMenu,
                                onDismissRequest = { showCategoryMenu = false }
                            ) {
                                allCategories.forEach { cat ->
                                    DropdownMenuItem(
                                        text = { Text(cat) },
                                        onClick = {
                                            viewModel.updateCategory(cat)
                                            showCategoryMenu = false
                                        }
                                    )
                                }
                            }
                        }

                        if (state.selectedMediaKind == UploadMediaKind.VIDEO) {
                            Text("Visibility", style = MaterialTheme.typography.labelLarge, color = TextWhite)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("public", "unlisted", "private").forEach { vis ->
                                    FilterChip(
                                        selected = state.visibility == vis,
                                        onClick = { viewModel.updateVisibility(vis) },
                                        label = { Text(vis.replaceFirstChar { it.uppercase() }) }
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Publish as NOVA Short", style = MaterialTheme.typography.titleSmall, color = TextWhite)
                                    Text(
                                        "Vertical full-screen loop feed",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextLightGray
                                    )
                                }
                                Switch(
                                    checked = state.isShort,
                                    onCheckedChange = viewModel::updateIsShort
                                )
                            }
                        }
                    }
                }

                // Animated Error Shake Banner + Retry
                AnimatedErrorShakeBox(
                    errorMessage = state.errorMessage,
                    errorNonce = state.errorNonce,
                    canRetry = state.canRetryLastFailure,
                    onRetry = triggerPublish
                )

                // Real-time Animated Progress + Cancel Upload control
                AnimatedVisibility(visible = state.isUploading) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AnimatedUploadProgressCard(
                            progress = state.uploadProgress,
                            statusLabel = state.statusLabel
                        )
                        OutlinedButton(
                            onClick = viewModel::cancelUpload,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("cancel_active_upload_button")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Cancel Upload")
                        }
                    }
                }

                // Neon Gradient Publish CTA (Duplicate-submit disabled while uploading)
                GradientButton(
                    onClick = triggerPublish,
                    enabled = !state.isUploading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("publish_video_button")
                ) {
                    Icon(Icons.Filled.CloudUpload, contentDescription = null, tint = TextWhite)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (state.isUploading) {
                            "Uploading (${(state.uploadProgress * 100).toInt()}%)..."
                        } else if (state.selectedMediaKind == UploadMediaKind.IMAGE) {
                            "Upload Photo & Publish"
                        } else {
                            "Upload Video & Publish"
                        },
                        color = TextWhite,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(Modifier.height(18.dp))
            }
        }
    }

    if (showSourceBottomSheet) {
        MediaUploadOptionsBottomSheet(
            permissionMessage = permissionMessage,
            onDismiss = { showSourceBottomSheet = false },
            onCameraPhoto = {
                showSourceBottomSheet = false
                requestCameraAction(PendingCameraAction.PHOTO)
            },
            onGalleryImage = {
                showSourceBottomSheet = false
                pickImageLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onSelectVideo = {
                showSourceBottomSheet = false
                pickVideoLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                )
            },
            onRecordVideo = {
                showSourceBottomSheet = false
                requestCameraAction(PendingCameraAction.VIDEO)
            },
            onOpenVideoEditor = {
                showSourceBottomSheet = false
                onOpenVideoEditor(state.selectedVideoUri?.toString())
            }
        )
    }
}

private fun createTempUploadUri(context: Context, isVideo: Boolean): Uri {
    val ext = if (isVideo) "mp4" else "jpg"
    val prefix = if (isVideo) "view1on_video_" else "view1on_photo_"
    val file = File(context.cacheDir, "$prefix${System.currentTimeMillis()}.$ext")
    return FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        file
    )
}
