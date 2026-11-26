package com.example.ui.components

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.Video
import com.example.ui.theme.View1onCoral
import com.example.ui.theme.View1onCrimson
import com.google.firebase.Timestamp
import java.util.concurrent.TimeUnit

@Composable
fun View1onBrandMark(
    size: Dp = 32.dp,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .background(Color(0xFF11141B))
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(
                        View1onCrimson.copy(alpha = 0.65f),
                        View1onCoral.copy(alpha = 0.25f)
                    )
                ),
                shape = RoundedCornerShape(size * 0.28f)
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize(0.76f)) {
            val w = this.size.width
            val h = this.size.height

            val playPrism = Path().apply {
                moveTo(w * 0.16f, h * 0.14f)
                lineTo(w * 0.66f, h * 0.42f)
                lineTo(w * 0.40f, h * 0.58f)
                lineTo(w * 0.16f, h * 0.72f)
                close()
            }
            drawPath(
                path = playPrism,
                brush = Brush.linearGradient(
                    colors = listOf(View1onCrimson, View1onCoral),
                    start = Offset(0f, 0f),
                    end = Offset(w * 0.7f, h * 0.7f)
                )
            )

            // Signature crisp white slash
            val whiteBeam = Path().apply {
                moveTo(w * 0.57f, h * 0.37f)
                lineTo(w * 0.65f, h * 0.41f)
                lineTo(w * 0.50f, h * 0.63f)
                lineTo(w * 0.43f, h * 0.57f)
                close()
            }
            drawPath(path = whiteBeam, color = Color.White)

            // Studio V stroke
            val vPath = Path().apply {
                moveTo(w * 0.42f, h * 0.60f)
                lineTo(w * 0.52f, h * 0.84f)
                lineTo(w * 0.84f, h * 0.28f)
            }
            drawPath(
                path = vPath,
                brush = Brush.linearGradient(
                    colors = listOf(View1onCrimson, View1onCoral),
                    start = Offset(w * 0.4f, h * 0.85f),
                    end = Offset(w * 0.85f, h * 0.28f)
                ),
                style = Stroke(width = w * 0.135f, cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
fun View1onBrandLogo(
    modifier: Modifier = Modifier,
    large: Boolean = false
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (large) 12.dp else 9.dp)
    ) {
        View1onBrandMark(size = if (large) 44.dp else 32.dp)
        Text(
            text = buildAnnotatedString {
                withStyle(
                    SpanStyle(
                        color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.ExtraBold
                    )
                ) {
                    append("VIEW")
                }
                withStyle(
                    SpanStyle(
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Black
                    )
                ) {
                    append("1ON")
                }
            },
            style = if (large) {
                MaterialTheme.typography.headlineSmall.copy(letterSpacing = (-0.5).sp)
            } else {
                MaterialTheme.typography.titleLarge.copy(letterSpacing = (-0.4).sp)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun View1onHomeTopBar(
    unreadNotifications: Int,
    avatarUrl: String?,
    displayName: String,
    onSearchClick: () -> Unit,
    onNotificationsClick: () -> Unit,
    onProfileClick: () -> Unit
) {
    TopAppBar(
        title = { View1onBrandLogo() },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            titleContentColor = MaterialTheme.colorScheme.onBackground
        ),
        actions = {
            IconButton(
                onClick = onSearchClick,
                modifier = Modifier.testTag("search_button")
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search videos and channels",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            IconButton(
                onClick = onNotificationsClick,
                modifier = Modifier.testTag("notification_button")
            ) {
                BadgedBox(
                    badge = {
                        if (unreadNotifications > 0) {
                            Badge(containerColor = MaterialTheme.colorScheme.primary) {
                                Text(
                                    text = if (unreadNotifications > 9) "9+" else unreadNotifications.toString(),
                                    color = Color.White
                                )
                            }
                        }
                    }
                ) {
                    Icon(
                        imageVector = if (unreadNotifications > 0) Icons.Rounded.Notifications else Icons.Outlined.Notifications,
                        contentDescription = "Notifications"
                    )
                }
            }
            Box(
                modifier = Modifier
                    .padding(end = 12.dp, start = 4.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .border(
                        width = 1.5.dp,
                        brush = Brush.linearGradient(listOf(View1onCrimson, View1onCoral)),
                        shape = CircleShape
                    )
                    .clickable(onClick = onProfileClick)
                    .testTag("profile_top_button"),
                contentAlignment = Alignment.Center
            ) {
                CreatorAvatar(
                    avatarUrl = avatarUrl,
                    name = displayName,
                    size = 32.dp
                )
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun View1onSubTopBar(
    title: String,
    onBack: () -> Unit,
    actions: @Composable () -> Unit = {}
) {
    TopAppBar(
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        navigationIcon = {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Navigate back"
                )
            }
        },
        actions = { actions() },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background
        )
    )
}

@Composable
fun CreatorAvatar(
    avatarUrl: String?,
    name: String,
    size: Dp = 40.dp,
    modifier: Modifier = Modifier
) {
    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "V"
    if (!avatarUrl.isNullOrBlank()) {
        AsyncImage(
            model = avatarUrl,
            contentDescription = "$name avatar",
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentScale = ContentScale.Crop
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initial,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Suppress("UNUSED_PARAMETER")
@Composable
fun VideoCard(
    video: Video,
    onClick: () -> Unit,
    onCreatorClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
    isInlinePlaying: Boolean = false,
    onPlayClick: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(bottom = 16.dp)
            .testTag("video_card_${video.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF14161A))
        ) {
            if (!video.thumbnailUrl.isNullOrBlank()) {
                AsyncImage(
                    model = video.thumbnailUrl,
                    contentDescription = "${video.title} thumbnail",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF20222A), Color(0xFF3A1620))
                            )
                        )
                )
            }

            IconButton(
                onClick = { onPlayClick?.invoke() ?: onClick() },
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(56.dp)
                    .background(Color.Black.copy(alpha = 0.62f), CircleShape)
                    .testTag("video_card_play_button_${video.id}")
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = "Watch ${video.title}",
                    tint = Color.White,
                    modifier = Modifier.size(32.dp)
                )
            }

            if (video.isShort) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp),
                    color = MaterialTheme.colorScheme.primary,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "SHORT",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp)
                    .testTag("video_card_duration_${video.id}"),
                color = Color.Black.copy(alpha = 0.78f),
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(
                    text = formatDuration(video.resolvedDurationSeconds),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clickable(onClick = onCreatorClick),
                contentAlignment = Alignment.TopStart
            ) {
                CreatorAvatar(
                    avatarUrl = video.creatorAvatarUrl,
                    name = video.creatorName,
                    size = 40.dp
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 4.dp)
            ) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${video.creatorName}  •  ${formatCount(video.resolvedViewsCount)} views  •  ${formatRelativeTime(video.createdAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val shortDesc = video.resolvedDescription
                if (!shortDesc.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = shortDesc,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("video_card_description_${video.id}")
                    )
                }
            }

            IconButton(
                onClick = onMoreClick,
                modifier = Modifier.testTag("more_options_button_${video.id}")
            ) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = "More video options",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoOptionsBottomSheet(
    video: Video,
    isSaved: Boolean,
    isOwner: Boolean,
    onDismiss: () -> Unit,
    onSaveClick: () -> Unit,
    onShareClick: () -> Unit,
    onReportClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onEditClick: (() -> Unit)? = null
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(modifier = Modifier.padding(bottom = 24.dp)) {
            Text(
                text = video.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            ListItem(
                headlineContent = { Text(if (isSaved) "Remove from Saved" else "Save to Library") },
                leadingContent = {
                    Icon(
                        imageVector = if (isSaved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                        contentDescription = null
                    )
                },
                modifier = Modifier
                    .clickable {
                        onSaveClick()
                        onDismiss()
                    }
                    .testTag("save_button")
            )
            ListItem(
                headlineContent = { Text("Share Video") },
                leadingContent = { Icon(Icons.Filled.Share, contentDescription = null) },
                modifier = Modifier
                    .clickable {
                        onShareClick()
                        onDismiss()
                    }
                    .testTag("sheet_share_button")
            )
            ListItem(
                headlineContent = { Text("Report Video") },
                leadingContent = { Icon(Icons.Filled.Flag, contentDescription = null) },
                modifier = Modifier
                    .clickable {
                        onDismiss()
                        onReportClick()
                    }
                    .testTag("sheet_report_button")
            )
            if (isOwner) {
                if (onEditClick != null) {
                    ListItem(
                        headlineContent = { Text("Edit Video Details") },
                        leadingContent = {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = null
                            )
                        },
                        modifier = Modifier
                            .clickable {
                                onDismiss()
                                onEditClick()
                            }
                            .testTag("edit_video_button")
                    )
                }
                ListItem(
                    headlineContent = {
                        Text("Delete Video", color = MaterialTheme.colorScheme.error)
                    },
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                    },
                    modifier = Modifier
                        .clickable {
                            onDismiss()
                            onDeleteClick()
                        }
                        .testTag("delete_video_button")
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditVideoDetailsDialog(
    video: Video,
    onDismiss: () -> Unit,
    onSave: (title: String, description: String, category: String, visibility: String) -> Unit
) {
    BasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(
            shape = AlertDialogDefaults.shape,
            color = AlertDialogDefaults.containerColor,
            tonalElevation = AlertDialogDefaults.TonalElevation
        ) {
            EditVideoDetailsForm(
                video = video,
                onDismiss = onDismiss,
                onSave = onSave,
                modifier = Modifier.padding(24.dp)
            )
        }
    }
}

@Composable
fun EditVideoDetailsForm(
    video: Video,
    onDismiss: () -> Unit,
    onSave: (title: String, description: String, category: String, visibility: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val categories = listOf("Entertainment", "Tech", "Gaming", "Music", "Education", "Sports", "Vlogs")
    val visibilities = listOf("public", "unlisted", "private")

    var title by remember(video.id) { mutableStateOf(video.title) }
    var description by remember(video.id) { mutableStateOf(video.resolvedDescription ?: "") }
    var category by remember(video.id) { mutableStateOf(video.category.ifBlank { "Entertainment" }) }
    var visibility by remember(video.id) {
        mutableStateOf(
            if (video.visibility in visibilities) video.visibility else "public"
        )
    }
    var validationError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Edit Video Details",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        OutlinedTextField(
            value = title,
            onValueChange = {
                title = it
                validationError = null
            },
            label = { Text("Title") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("edit_video_title_input")
        )
        OutlinedTextField(
            value = description,
            onValueChange = { description = it },
            label = { Text("Description") },
            maxLines = 4,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("edit_video_description_input")
        )
        Text("Category", style = MaterialTheme.typography.labelMedium)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            categories.forEach { item ->
                FilterChip(
                    selected = category.equals(item, ignoreCase = true),
                    onClick = { category = item },
                    label = { Text(item) }
                )
            }
        }
        Text("Visibility", style = MaterialTheme.typography.labelMedium)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            visibilities.forEach { vis ->
                FilterChip(
                    selected = visibility == vis,
                    onClick = { visibility = vis },
                    label = { Text(vis.replaceFirstChar { it.uppercase() }) }
                )
            }
        }
        if (validationError != null) {
            Text(
                text = validationError.orEmpty(),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = {
                    val trimmed = title.trim()
                    if (trimmed.isEmpty()) {
                        validationError = "Video title cannot be empty."
                    } else {
                        onSave(trimmed, description.trim(), category, visibility)
                    }
                },
                modifier = Modifier.testTag("save_video_details_button")
            ) {
                Text("Save")
            }
        }
    }
}

@Composable
fun ConfirmDeleteVideoDialog(
    videoTitle: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete Video?") },
        text = {
            Text("Are you sure you want to permanently delete \"$videoTitle\"? This cannot be undone.")
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.testTag("confirm_delete_video_button")
            ) {
                Text("Delete")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun ReportDialog(
    targetLabel: String,
    onDismiss: () -> Unit,
    onSubmit: (reason: String, details: String) -> Unit
) {
    val reasons = listOf(
        "Spam or misleading",
        "Harassment or hate speech",
        "Violent or dangerous content",
        "Copyright infringement",
        "Inappropriate content"
    )
    var selectedReason by remember { mutableStateOf(reasons.first()) }
    var details by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Report $targetLabel") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                reasons.forEach { reason ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedReason = reason }
                    ) {
                        RadioButton(
                            selected = selectedReason == reason,
                            onClick = { selectedReason = reason }
                        )
                        Text(reason, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it },
                    label = { Text("Additional details (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(selectedReason, details) },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier.testTag("confirm_report_button")
            ) {
                Text("Submit Report")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

fun createShareVideoIntent(videoId: String, title: String): Intent {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        action = Intent.ACTION_SEND
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TEXT, "Watch \"$title\" on VIEW1ON:\nhttps://view1on.app/watch/$videoId")
        type = "text/plain"
    }
    return Intent.createChooser(sendIntent, "Share via")
}

@Composable
fun rememberShareVideoLauncher(
    onShareLaunched: (videoId: String) -> Unit
): (videoId: String, title: String) -> Unit {
    var pendingVideoId by remember { mutableStateOf<String?>(null) }
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) {
        val vid = pendingVideoId
        pendingVideoId = null
        if (!vid.isNullOrBlank()) {
            onShareLaunched(vid)
        }
    }
    return remember(launcher) {
        { videoId: String, title: String ->
            pendingVideoId = videoId
            runCatching {
                launcher.launch(createShareVideoIntent(videoId, title))
            }.onFailure {
                pendingVideoId = null
            }
        }
    }
}

fun shareVideoLink(
    context: Context,
    videoId: String,
    title: String,
    onLaunched: () -> Unit = {}
) {
    val chooser = createShareVideoIntent(videoId, title)
    runCatching {
        context.startActivity(chooser)
        onLaunched()
    }
}

fun shareChannelLink(context: Context, channelUid: String, channelName: String) {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        action = Intent.ACTION_SEND
        putExtra(Intent.EXTRA_SUBJECT, channelName)
        putExtra(Intent.EXTRA_TEXT, "Check out $channelName on VIEW1ON:\nhttps://view1on.app/channel/$channelUid")
        type = "text/plain"
    }
    val chooser = Intent.createChooser(sendIntent, "Share channel")
    runCatching { context.startActivity(chooser) }
}

fun formatCount(count: Long): String {
    return when {
        count >= 1_000_000 -> String.format("%.1fM", count / 1_000_000.0)
        count >= 1_000 -> String.format("%.1fK", count / 1_000.0)
        else -> count.toString()
    }
}

fun formatDuration(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    val hrs = safe / 3600
    val mins = (safe % 3600) / 60
    val secs = safe % 60
    return if (hrs > 0) {
        String.format("%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format("%d:%02d", mins, secs)
    }
}

fun formatRelativeTime(timestamp: Timestamp?): String {
    if (timestamp == null) return "Just now"
    val diffMs = (System.currentTimeMillis() - timestamp.toDate().time).coerceAtLeast(0L)
    val mins = TimeUnit.MILLISECONDS.toMinutes(diffMs)
    val hours = TimeUnit.MILLISECONDS.toHours(diffMs)
    val days = TimeUnit.MILLISECONDS.toDays(diffMs)
    return when {
        mins < 1 -> "Just now"
        mins < 60 -> "${mins}m ago"
        hours < 24 -> "${hours}h ago"
        days < 30 -> "${days}d ago"
        else -> "${days / 30}mo ago"
    }
}
