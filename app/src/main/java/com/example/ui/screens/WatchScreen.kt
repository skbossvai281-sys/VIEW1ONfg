package com.example.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.imageLoader
import coil.request.ImageRequest
import com.example.data.model.Comment
import com.example.data.model.CreatorChannel
import com.example.data.model.Video
import com.example.data.repository.VideoRepository
import com.example.ui.components.ConfirmDeleteVideoDialog
import com.example.ui.components.CreatorAvatar
import com.example.ui.components.EditVideoDetailsDialog
import com.example.ui.components.ReportDialog
import com.example.ui.components.VideoCard
import com.example.ui.components.View1onSubTopBar
import com.example.ui.components.View1onVideoPlayer
import com.example.ui.components.formatCount
import com.example.ui.components.formatDuration
import com.example.ui.components.formatRelativeTime
import com.example.ui.components.rememberShareVideoLauncher
import com.example.ui.components.rememberView1onExoPlayer
import com.example.ui.viewmodel.WatchUiState
import com.example.ui.viewmodel.WatchViewModel
import java.text.DateFormat
import java.util.Locale

@Composable
fun WatchScreen(
    viewModel: WatchViewModel,
    currentUserId: String,
    actorName: String,
    actorAvatarUrl: String?,
    isSubscribed: Boolean,
    isSaved: Boolean,
    relatedVideos: List<Video>,
    onBack: () -> Unit,
    onCreatorClick: (String) -> Unit,
    onRelatedVideoClick: (String) -> Unit,
    onToggleSubscribe: (CreatorChannel) -> Unit,
    onToggleSave: (String) -> Unit,
    onPreviousVideoClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val watchState by viewModel.watchState.collectAsStateWithLifecycle()
    val userReaction by viewModel.userReaction.collectAsStateWithLifecycle()
    val comments by viewModel.comments.collectAsStateWithLifecycle()
    val creatorChannel by viewModel.creatorChannel.collectAsStateWithLifecycle()
    val actionMessage by viewModel.actionMessage.collectAsStateWithLifecycle()

    var isFullscreen by remember { mutableStateOf(false) }
    var expandDescription by remember { mutableStateOf(false) }
    var commentDraft by remember { mutableStateOf("") }
    var replyTarget by remember { mutableStateOf<Comment?>(null) }
    var showVideoReportDialog by remember { mutableStateOf(false) }
    var showEditVideoDialog by remember { mutableStateOf(false) }
    var showDeleteVideoDialog by remember { mutableStateOf(false) }
    var reportCommentTarget by remember { mutableStateOf<Comment?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    val launchVerifiedShare = rememberShareVideoLauncher { sharedVideoId ->
        viewModel.recordVerifiedShare(sharedVideoId)
    }

    LaunchedEffect(actionMessage) {
        actionMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    DisposableEffect(isFullscreen) {
        if (isFullscreen) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    BackHandler {
        if (isFullscreen) {
            isFullscreen = false
        } else {
            onBack()
        }
    }

    when (val state = watchState) {
        WatchUiState.Loading -> {
            Scaffold(
                topBar = { View1onSubTopBar("Watch", onBack = onBack) }
            ) { padding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        is WatchUiState.Error -> {
            Scaffold(
                topBar = { View1onSubTopBar("Watch", onBack = onBack) }
            ) { padding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(state.message, color = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onBack) { Text("Back to Feed") }
                    }
                }
            }
        }

        is WatchUiState.Ready -> {
            val video = state.video
            LaunchedEffect(video.ownerUid) {
                viewModel.loadCreatorChannel(video.ownerUid)
            }

            WatchReadyContent(
                video = video,
                currentUserId = currentUserId,
                actorName = actorName,
                actorAvatarUrl = actorAvatarUrl,
                creatorChannel = creatorChannel,
                userReaction = userReaction,
                comments = comments,
                isSubscribed = isSubscribed,
                isSaved = isSaved,
                relatedVideos = relatedVideos,
                isFullscreen = isFullscreen,
                expandDescription = expandDescription,
                commentDraft = commentDraft,
                replyTarget = replyTarget,
                snackbarHostState = snackbarHostState,
                onBack = onBack,
                onToggleFullscreen = { isFullscreen = !isFullscreen },
                onToggleExpandDescription = { expandDescription = !expandDescription },
                onActivePlaybackProgress = { activeMs, durationMs ->
                    viewModel.onPlaybackProgress(video, activeMs, durationMs)
                },
                onCreatorClick = onCreatorClick,
                onToggleSubscribe = onToggleSubscribe,
                onToggleLike = { viewModel.toggleLike(video, actorName) },
                onToggleDislike = { viewModel.toggleDislike(video) },
                onShareVideo = { targetVideo -> launchVerifiedShare(targetVideo.id, targetVideo.title) },
                onToggleSave = onToggleSave,
                onOpenVideoReport = { showVideoReportDialog = true },
                onCommentDraftChange = { commentDraft = it },
                onClearReplyTarget = { replyTarget = null },
                onSubmitComment = {
                    val target = replyTarget
                    viewModel.addComment(
                        video = video,
                        authorName = actorName,
                        authorAvatarUrl = actorAvatarUrl,
                        text = commentDraft,
                        parentCommentId = target?.id,
                        replyToAuthorUid = target?.authorUid,
                        onDone = {
                            commentDraft = ""
                            replyTarget = null
                        }
                    )
                },
                onReplyComment = { replyTarget = it },
                onEditComment = { id, newText, onDone ->
                    viewModel.editComment(id, newText, onDone)
                },
                onDeleteComment = { id -> viewModel.deleteComment(id) },
                onReportComment = { target -> reportCommentTarget = target },
                onRelatedVideoClick = onRelatedVideoClick,
                onPreviousVideoClick = onPreviousVideoClick,
                onOpenEditVideo = if (video.ownerUid == currentUserId) {
                    { showEditVideoDialog = true }
                } else {
                    null
                },
                onOpenDeleteVideo = if (video.ownerUid == currentUserId) {
                    { showDeleteVideoDialog = true }
                } else {
                    null
                }
            )

            if (showEditVideoDialog) {
                EditVideoDetailsDialog(
                    video = video,
                    onDismiss = { showEditVideoDialog = false },
                    onSave = { title, description, category, visibility ->
                        viewModel.updateVideoDetails(title, description, category, visibility) {
                            showEditVideoDialog = false
                        }
                    }
                )
            }

            if (showDeleteVideoDialog) {
                ConfirmDeleteVideoDialog(
                    videoTitle = video.title,
                    onDismiss = { showDeleteVideoDialog = false },
                    onConfirm = {
                        showDeleteVideoDialog = false
                        viewModel.deleteVideo(video.ownerUid) {
                            onBack()
                        }
                    }
                )
            }

            if (showVideoReportDialog) {
                ReportDialog(
                    targetLabel = "Video",
                    onDismiss = { showVideoReportDialog = false },
                    onSubmit = { reason, details ->
                        viewModel.reportContent("video", video.id, reason, details)
                        showVideoReportDialog = false
                    }
                )
            }

            reportCommentTarget?.let { targetComment ->
                ReportDialog(
                    targetLabel = "Comment",
                    onDismiss = { reportCommentTarget = null },
                    onSubmit = { reason, details ->
                        viewModel.reportContent("comment", targetComment.id, reason, details)
                        reportCommentTarget = null
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WatchReadyContent(
    video: Video,
    currentUserId: String,
    actorName: String,
    actorAvatarUrl: String?,
    creatorChannel: CreatorChannel?,
    userReaction: String?,
    comments: List<Comment>,
    isSubscribed: Boolean,
    isSaved: Boolean,
    relatedVideos: List<Video>,
    isFullscreen: Boolean,
    expandDescription: Boolean,
    commentDraft: String,
    replyTarget: Comment?,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onToggleExpandDescription: () -> Unit,
    onActivePlaybackProgress: (accumulatedActiveMs: Long, durationMs: Long) -> Unit,
    onCreatorClick: (String) -> Unit,
    onToggleSubscribe: (CreatorChannel) -> Unit,
    onToggleLike: () -> Unit,
    onToggleDislike: () -> Unit,
    onShareVideo: (Video) -> Unit,
    onToggleSave: (String) -> Unit,
    onOpenVideoReport: () -> Unit,
    onCommentDraftChange: (String) -> Unit,
    onClearReplyTarget: () -> Unit,
    onSubmitComment: () -> Unit,
    onReplyComment: (Comment) -> Unit,
    onEditComment: (commentId: String, newText: String, onDone: () -> Unit) -> Unit,
    onDeleteComment: (String) -> Unit,
    onReportComment: (Comment) -> Unit,
    onRelatedVideoClick: (String) -> Unit,
    onPreviousVideoClick: (() -> Unit)? = null,
    onOpenEditVideo: (() -> Unit)? = null,
    onOpenDeleteVideo: (() -> Unit)? = null,
    playerSlot: (@Composable (Modifier) -> Unit)? = null
) {
    val context = LocalContext.current
    val effectiveStreamUrl = video.resolvedPlaybackUrl
    val rankedRelated = remember(video.id, video.category, video.tags, relatedVideos) {
        VideoRepository.rankRelatedVideos(video, relatedVideos, limit = 15)
    }
    val nextVideo = rankedRelated.firstOrNull()
    var autoPlayNextEnabled by rememberSaveable { mutableStateOf(true) }

    val nextAction: (() -> Unit)? = remember(nextVideo?.id, onRelatedVideoClick) {
        if (nextVideo != null) ({ onRelatedVideoClick(nextVideo.id) }) else null
    }
    val previousAction: (() -> Unit)? = remember(onPreviousVideoClick, rankedRelated) {
        onPreviousVideoClick ?: rankedRelated.lastOrNull()?.let { prev ->
            { onRelatedVideoClick(prev.id) }
        }
    }

    // Preload top Up Next thumbnails cleanly so transitioning to the next video feels instant
    LaunchedEffect(rankedRelated) {
        val loader = context.imageLoader
        rankedRelated.take(4).forEach { rel ->
            rel.thumbnailUrl?.takeIf { it.isNotBlank() }?.let { thumb ->
                loader.enqueue(ImageRequest.Builder(context).data(thumb).build())
            }
        }
    }

    val sharedPlayer = if (playerSlot == null && effectiveStreamUrl.isNotBlank()) {
        rememberView1onExoPlayer(videoUrl = effectiveStreamUrl, autoPlay = true)
    } else {
        null
    }

    if (isFullscreen) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            if (playerSlot != null) {
                playerSlot(Modifier.fillMaxSize())
            } else {
                View1onVideoPlayer(
                    videoUrl = effectiveStreamUrl,
                    isFullscreen = true,
                    onToggleFullscreen = onToggleFullscreen,
                    externalPlayer = sharedPlayer,
                    playbackKey = video.resolvedVideoId,
                    originalVideoUrl = video.resolvedOriginalVideoUrl,
                    hlsVideoUrl = video.resolvedHlsUrl,
                    autoPlayNextEnabled = autoPlayNextEnabled,
                    onToggleAutoPlayNext = { autoPlayNextEnabled = !autoPlayNextEnabled },
                    onPreviousVideo = previousAction,
                    onNextVideo = nextAction,
                    onVideoEnded = {
                        if (autoPlayNextEnabled) {
                            nextVideo?.let { onRelatedVideoClick(it.id) }
                        }
                    },
                    onActivePlaybackProgress = onActivePlaybackProgress,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        return
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = { View1onSubTopBar(title = video.title, onBack = onBack) }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isWideTwoPane = maxWidth >= 840.dp
            val formattedUploadDate = remember(video.createdAt) {
                video.createdAt?.toDate()?.let { date ->
                    DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault()).format(date)
                }
            }

            val videoPlayerBlock: @Composable (Modifier) -> Unit = { playerModifier ->
                if (playerSlot != null) {
                    playerSlot(playerModifier)
                } else {
                    View1onVideoPlayer(
                        videoUrl = effectiveStreamUrl,
                        isFullscreen = false,
                        onToggleFullscreen = onToggleFullscreen,
                        externalPlayer = sharedPlayer,
                        playbackKey = video.resolvedVideoId,
                        originalVideoUrl = video.resolvedOriginalVideoUrl,
                        hlsVideoUrl = video.resolvedHlsUrl,
                        autoPlayNextEnabled = autoPlayNextEnabled,
                        onToggleAutoPlayNext = { autoPlayNextEnabled = !autoPlayNextEnabled },
                        onPreviousVideo = previousAction,
                        onNextVideo = nextAction,
                        onVideoEnded = {
                            if (autoPlayNextEnabled) {
                                nextVideo?.let { onRelatedVideoClick(it.id) }
                            }
                        },
                        onActivePlaybackProgress = onActivePlaybackProgress,
                        modifier = playerModifier
                    )
                }
            }

            val videoDetailsAndComments: @Composable (Boolean) -> Unit = { includeRelatedInside ->
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("watch_scroll_list"),
                    contentPadding = PaddingValues(bottom = 28.dp)
                ) {
                    item {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = video.title,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Spacer(Modifier.height(6.dp))
                            val dateSummary = buildString {
                                append(formatCount(video.resolvedViewsCount))
                                append(" views  •  ")
                                append(formatRelativeTime(video.createdAt))
                                if (formattedUploadDate != null) {
                                    append(" (")
                                    append(formattedUploadDate)
                                    append(")")
                                }
                                append("  •  ")
                                append(video.category)
                            }
                            Text(
                                text = dateSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("watch_stats_text")
                            )

                            val fullDescription = video.resolvedDescription
                            if (!fullDescription.isNullOrBlank() || video.tags.isNotEmpty()) {
                                Spacer(Modifier.height(10.dp))
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(onClick = onToggleExpandDescription)
                                        .testTag("watch_description_box")
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        if (!fullDescription.isNullOrBlank()) {
                                            Text(
                                                text = fullDescription,
                                                style = MaterialTheme.typography.bodyMedium,
                                                maxLines = if (expandDescription) 25 else 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (expandDescription && video.tags.isNotEmpty()) {
                                            Spacer(Modifier.height(8.dp))
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                video.tags.take(10).forEach { tag ->
                                                    AssistChip(
                                                        onClick = {},
                                                        label = { Text("#${tag.removePrefix("#")}") }
                                                    )
                                                }
                                            }
                                        }
                                        if (expandDescription) {
                                            Spacer(Modifier.height(6.dp))
                                            val specs = listOfNotNull(
                                                video.resolvedDurationSeconds.takeIf { it > 0 }?.let { "Duration: ${formatDuration(it)}" },
                                                video.resolution?.takeIf { it.isNotBlank() }?.let { "Resolution: $it" }
                                            ).joinToString("  •  ")
                                            if (specs.isNotBlank()) {
                                                Text(
                                                    text = specs,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = if (expandDescription) "Show less" else "Show more",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(14.dp))

                            // Creator Channel Row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { onCreatorClick(video.ownerUid) }
                                        .testTag("watch_creator_row")
                                ) {
                                    CreatorAvatar(
                                        avatarUrl = creatorChannel?.resolvedProfilePhoto ?: video.creatorAvatarUrl,
                                        name = creatorChannel?.channelName ?: video.creatorName,
                                        size = 44.dp
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            text = creatorChannel?.channelName ?: video.creatorName,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${formatCount(creatorChannel?.resolvedSubscribers ?: 0L)} subscribers",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                if (video.ownerUid != currentUserId) {
                                    val channelObj = creatorChannel ?: CreatorChannel(
                                        id = video.ownerUid,
                                        ownerUid = video.ownerUid,
                                        channelName = video.creatorName,
                                        avatarUrl = video.creatorAvatarUrl
                                    )
                                    Button(
                                        onClick = { onToggleSubscribe(channelObj) },
                                        colors = if (isSubscribed) {
                                            ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                                contentColor = MaterialTheme.colorScheme.onBackground
                                            )
                                        } else {
                                            ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.onBackground,
                                                contentColor = MaterialTheme.colorScheme.background
                                            )
                                        },
                                        shape = RoundedCornerShape(24.dp),
                                        modifier = Modifier.testTag("subscribe_button")
                                    ) {
                                        Text(if (isSubscribed) "Subscribed" else "Subscribe")
                                    }
                                }
                            }

                            Spacer(Modifier.height(14.dp))

                            // Action Bar: Like, Dislike, Share, Save, Report
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.testTag("watch_action_bar")
                            ) {
                                item {
                                    FilledTonalButton(
                                        onClick = onToggleLike,
                                        modifier = Modifier.testTag("like_button")
                                    ) {
                                        Icon(
                                            imageVector = if (userReaction == "like") Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                                            contentDescription = "Like video",
                                            tint = if (userReaction == "like") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(formatCount(video.resolvedLikesCount))
                                    }
                                }
                                item {
                                    FilledTonalButton(
                                        onClick = onToggleDislike,
                                        modifier = Modifier.testTag("dislike_button")
                                    ) {
                                        Icon(
                                            imageVector = if (userReaction == "dislike") Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown,
                                            contentDescription = "Dislike video",
                                            tint = if (userReaction == "dislike") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(formatCount(video.dislikesCount))
                                    }
                                }
                                item {
                                    FilledTonalButton(
                                        onClick = { onShareVideo(video) },
                                        modifier = Modifier.testTag("share_button")
                                    ) {
                                        Icon(Icons.Filled.Share, contentDescription = "Share video", modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (video.sharesCount > 0) "Share (${formatCount(video.sharesCount)})" else "Share")
                                    }
                                }
                                item {
                                    FilledTonalButton(
                                        onClick = { onToggleSave(video.id) },
                                        modifier = Modifier.testTag("save_button")
                                    ) {
                                        Icon(
                                            imageVector = if (isSaved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                            contentDescription = "Save video",
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (isSaved) "Saved" else "Save")
                                    }
                                }
                                item {
                                    OutlinedButton(
                                        onClick = onOpenVideoReport,
                                        modifier = Modifier.testTag("report_button")
                                    ) {
                                        Icon(Icons.Filled.Flag, contentDescription = "Report video", modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Report")
                                    }
                                }
                                if (video.ownerUid == currentUserId && onOpenEditVideo != null) {
                                    item {
                                        FilledTonalButton(
                                            onClick = onOpenEditVideo,
                                            modifier = Modifier.testTag("watch_edit_video_button")
                                        ) {
                                            Icon(Icons.Filled.Edit, contentDescription = "Edit video details", modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Edit")
                                        }
                                    }
                                }
                                if (video.ownerUid == currentUserId && onOpenDeleteVideo != null) {
                                    item {
                                        OutlinedButton(
                                            onClick = onOpenDeleteVideo,
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                            modifier = Modifier.testTag("watch_delete_video_button")
                                        ) {
                                            Icon(Icons.Filled.Delete, contentDescription = "Delete video", modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Delete")
                                        }
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    }

                    // Comments Section Header & Input
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        ) {
                            Text(
                                text = "Comments (${video.commentsCount})",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.testTag("comment_button")
                            )
                            Spacer(Modifier.height(10.dp))

                            replyTarget?.let { parent ->
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Replying to ${parent.authorName}",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                        IconButton(
                                            onClick = onClearReplyTarget,
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(Icons.Filled.Close, contentDescription = "Cancel reply", modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = commentDraft,
                                    onValueChange = onCommentDraftChange,
                                    placeholder = { Text(if (replyTarget != null) "Write a reply..." else "Add a comment...") },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("comment_input"),
                                    maxLines = 3
                                )
                                IconButton(
                                    onClick = onSubmitComment,
                                    enabled = commentDraft.isNotBlank(),
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("send_comment_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Send,
                                        contentDescription = "Send comment",
                                        tint = if (commentDraft.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    if (comments.isEmpty()) {
                        item {
                            Text(
                                text = "No comments yet. Start the conversation!",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    } else {
                        val topComments = comments.filter { it.parentCommentId == null }
                        items(topComments, key = { it.id }) { comment ->
                            val replies = comments.filter { it.parentCommentId == comment.id }
                            CommentItemRow(
                                comment = comment,
                                replies = replies,
                                currentUserId = currentUserId,
                                videoOwnerUid = video.ownerUid,
                                onReply = { onReplyComment(comment) },
                                onEdit = onEditComment,
                                onDelete = onDeleteComment,
                                onReport = onReportComment
                            )
                        }
                    }

                    // Related Videos (inline below comments on compact phones)
                    if (includeRelatedInside && rankedRelated.isNotEmpty()) {
                        item {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                            Text(
                                text = "Up Next",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                        items(rankedRelated, key = { "rel_${it.id}" }) { rel ->
                            VideoCard(
                                video = rel,
                                onClick = { onRelatedVideoClick(rel.id) },
                                onCreatorClick = { onCreatorClick(rel.ownerUid) },
                                onMoreClick = { onShareVideo(rel) }
                            )
                        }
                    }
                }
            }

            if (isWideTwoPane) {
                Row(
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(
                        modifier = Modifier
                            .weight(0.62f)
                            .fillMaxHeight()
                    ) {
                        videoPlayerBlock(
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            videoDetailsAndComments(false)
                        }
                    }
                    LazyColumn(
                        modifier = Modifier
                            .weight(0.38f)
                            .fillMaxHeight()
                            .testTag("watch_related_pane"),
                        contentPadding = PaddingValues(bottom = 28.dp, top = 8.dp)
                    ) {
                        item {
                            Text(
                                text = "Up Next",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                        items(rankedRelated, key = { "pane_rel_${it.id}" }) { rel ->
                            VideoCard(
                                video = rel,
                                onClick = { onRelatedVideoClick(rel.id) },
                                onCreatorClick = { onCreatorClick(rel.ownerUid) },
                                onMoreClick = { onShareVideo(rel) }
                            )
                        }
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    val portraitAspect = if (video.resolvedAspectRatio < 1f) 16f / 9f else video.resolvedAspectRatio
                    videoPlayerBlock(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .aspectRatio(portraitAspect)
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        videoDetailsAndComments(true)
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentItemRow(
    comment: Comment,
    replies: List<Comment>,
    currentUserId: String,
    videoOwnerUid: String,
    onReply: () -> Unit,
    onEdit: (commentId: String, newText: String, onDone: () -> Unit) -> Unit,
    onDelete: (String) -> Unit,
    onReport: (Comment) -> Unit
) {
    val canEditComment = comment.authorUid == currentUserId
    val canDeleteComment = comment.authorUid == currentUserId || videoOwnerUid == currentUserId
    var isEditingComment by remember(comment.id) { mutableStateOf(false) }
    var editDraft by remember(comment.id, comment.text) { mutableStateOf(comment.text) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            CreatorAvatar(
                avatarUrl = comment.authorAvatarUrl,
                name = comment.authorName,
                size = 34.dp
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                val editedLabel = if (comment.edited) " (edited)" else ""
                Text(
                    text = "${comment.authorName}  •  ${formatRelativeTime(comment.createdAt)}$editedLabel",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(2.dp))

                if (isEditingComment) {
                    OutlinedTextField(
                        value = editDraft,
                        onValueChange = { editDraft = it },
                        singleLine = false,
                        maxLines = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("comment_edit_input_${comment.id}")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = {
                                onEdit(comment.id, editDraft) {
                                    isEditingComment = false
                                }
                            },
                            enabled = editDraft.isNotBlank() && editDraft.trim() != comment.text.trim(),
                            modifier = Modifier.testTag("comment_save_edit_button_${comment.id}")
                        ) {
                            Text("Save")
                        }
                        TextButton(
                            onClick = {
                                editDraft = comment.text
                                isEditingComment = false
                            }
                        ) {
                            Text("Cancel")
                        }
                    }
                } else {
                    Text(
                        text = comment.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    TextButton(onClick = onReply) {
                        Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reply", style = MaterialTheme.typography.labelMedium)
                    }
                    if (canEditComment && !isEditingComment) {
                        TextButton(
                            onClick = {
                                editDraft = comment.text
                                isEditingComment = true
                            },
                            modifier = Modifier.testTag("comment_edit_button_${comment.id}")
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Edit", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    TextButton(onClick = { onReport(comment) }) {
                        Text("Report", style = MaterialTheme.typography.labelMedium)
                    }
                    if (canDeleteComment) {
                        TextButton(
                            onClick = { onDelete(comment.id) },
                            modifier = Modifier.testTag("comment_delete_button_${comment.id}")
                        ) {
                            Text("Delete", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        if (replies.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .padding(start = 42.dp, top = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                replies.forEach { reply ->
                    val canEditReply = reply.authorUid == currentUserId
                    val canDeleteReply = reply.authorUid == currentUserId || videoOwnerUid == currentUserId
                    var isEditingReply by remember(reply.id) { mutableStateOf(false) }
                    var replyEditDraft by remember(reply.id, reply.text) { mutableStateOf(reply.text) }

                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                val replyEdited = if (reply.edited) " (edited)" else ""
                                Text(
                                    text = "${reply.authorName}  •  ${formatRelativeTime(reply.createdAt)}$replyEdited",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (!isEditingReply) {
                                    Text(
                                        text = reply.text,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                            Row {
                                if (canEditReply && !isEditingReply) {
                                    IconButton(
                                        onClick = {
                                            replyEditDraft = reply.text
                                            isEditingReply = true
                                        },
                                        modifier = Modifier
                                            .size(28.dp)
                                            .testTag("comment_edit_button_${reply.id}")
                                    ) {
                                        Icon(Icons.Filled.Edit, contentDescription = "Edit reply", modifier = Modifier.size(15.dp))
                                    }
                                }
                                if (canDeleteReply) {
                                    IconButton(
                                        onClick = { onDelete(reply.id) },
                                        modifier = Modifier
                                            .size(28.dp)
                                            .testTag("comment_delete_button_${reply.id}")
                                    ) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Delete reply", modifier = Modifier.size(15.dp))
                                    }
                                }
                            }
                        }

                        if (isEditingReply) {
                            Spacer(Modifier.height(4.dp))
                            OutlinedTextField(
                                value = replyEditDraft,
                                onValueChange = { replyEditDraft = it },
                                maxLines = 3,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("comment_edit_input_${reply.id}")
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(
                                    onClick = {
                                        onEdit(reply.id, replyEditDraft) {
                                            isEditingReply = false
                                        }
                                    },
                                    enabled = replyEditDraft.isNotBlank() && replyEditDraft.trim() != reply.text.trim(),
                                    modifier = Modifier.testTag("comment_save_edit_button_${reply.id}")
                                ) {
                                    Text("Save")
                                }
                                TextButton(
                                    onClick = {
                                        replyEditDraft = reply.text
                                        isEditingReply = false
                                    }
                                ) {
                                    Text("Cancel")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
