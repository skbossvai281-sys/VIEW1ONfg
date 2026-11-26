package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.CreatorChannel
import com.example.data.model.Video
import com.example.ui.components.CreatorAvatar
import com.example.ui.components.ReportDialog
import com.example.ui.components.ShortVideoPlayer
import com.example.ui.components.formatCount
import com.example.ui.components.rememberShareVideoLauncher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

@Composable
fun ShortsScreen(
    shorts: List<Video>,
    currentUserId: String,
    subscribedChannelIds: Set<String>,
    observeUserReaction: (String) -> Flow<String?> = { flowOf(null) },
    onWatchProgress: (Video, Long, Long) -> Unit = { _, _, _ -> },
    onToggleLike: (Video) -> Unit = {},
    onShareCompleted: (String) -> Unit = {},
    onOpenWatchComments: (String) -> Unit,
    onCreatorClick: (String) -> Unit,
    onToggleSubscribe: (CreatorChannel) -> Unit,
    onReportShort: (Video, String, String) -> Unit,
    onUploadShort: () -> Unit
) {
    var reportTarget by remember { mutableStateOf<Video?>(null) }
    val launchVerifiedShare = rememberShareVideoLauncher { sharedVideoId ->
        onShareCompleted(sharedVideoId)
    }

    if (shorts.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "No Shorts uploaded yet",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Upload a vertical short video to launch the Shorts feed.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.75f)
                )
                Spacer(Modifier.height(16.dp))
                Button(onClick = onUploadShort) {
                    Icon(Icons.Filled.CloudUpload, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Upload Short")
                }
            }
        }
        return
    }

    val pagerState = rememberPagerState(pageCount = { shorts.size })

    VerticalPager(
        state = pagerState,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) { page ->
        val video = shorts[page]
        val isSubscribed = subscribedChannelIds.contains(video.ownerUid)
        val reactionFlow = remember(video.id) { observeUserReaction(video.id) }
        val userReaction by reactionFlow.collectAsStateWithLifecycle(initialValue = null)
        val isLiked = userReaction == "like"

        Box(modifier = Modifier.fillMaxSize()) {
            ShortVideoPlayer(
                videoUrl = video.videoUrl,
                isActivePage = pagerState.currentPage == page,
                onActivePlaybackProgress = { activeMs, durationMs ->
                    onWatchProgress(video, activeMs, durationMs)
                },
                modifier = Modifier.fillMaxSize()
            )

            // Gradient overlay for legibility
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = 0.25f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.75f)
                            )
                        )
                    )
            )

            // Top Shorts Label
            Text(
                text = "Shorts",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(16.dp)
                    .align(Alignment.TopStart)
            )

            // Right Vertical Action Rail
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 12.dp, bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(
                        onClick = { onToggleLike(video) },
                        modifier = Modifier.testTag("shorts_like_button")
                    ) {
                        Icon(
                            imageVector = if (isLiked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                            contentDescription = if (isLiked) "Unlike Short" else "Like Short",
                            tint = if (isLiked) MaterialTheme.colorScheme.primary else Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Text(formatCount(video.likesCount), color = Color.White, style = MaterialTheme.typography.labelSmall)
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(
                        onClick = { onOpenWatchComments(video.id) },
                        modifier = Modifier.testTag("shorts_comment_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Comment, contentDescription = "Comments", tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                    Text(formatCount(video.commentsCount), color = Color.White, style = MaterialTheme.typography.labelSmall)
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(
                        onClick = { launchVerifiedShare(video.id, video.title) },
                        modifier = Modifier.testTag("shorts_share_button")
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = "Share Short", tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                    Text(
                        text = if (video.sharesCount > 0) formatCount(video.sharesCount) else "Share",
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                IconButton(
                    onClick = { reportTarget = video },
                    modifier = Modifier.testTag("shorts_report_button")
                ) {
                    Icon(Icons.Filled.Flag, contentDescription = "Report Short", tint = Color.White, modifier = Modifier.size(24.dp))
                }
            }

            // Bottom Creator Info + Description + Music
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(0.78f)
                    .padding(start = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { onCreatorClick(video.ownerUid) }
                    ) {
                        CreatorAvatar(
                            avatarUrl = video.creatorAvatarUrl,
                            name = video.creatorName,
                            size = 38.dp
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = video.creatorName,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (video.ownerUid != currentUserId) {
                        Surface(
                            color = if (isSubscribed) Color.White.copy(alpha = 0.25f) else MaterialTheme.colorScheme.primary,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .clickable {
                                    onToggleSubscribe(
                                        CreatorChannel(
                                            id = video.ownerUid,
                                            ownerUid = video.ownerUid,
                                            channelName = video.creatorName,
                                            avatarUrl = video.creatorAvatarUrl
                                        )
                                    )
                                }
                                .testTag("shorts_subscribe_button")
                        ) {
                            Text(
                                text = if (isSubscribed) "Subscribed" else "Subscribe",
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                Text(
                    text = video.title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (!video.musicTitle.isNullOrBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.MusicNote, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = video.musicTitle,
                            color = Color.White.copy(alpha = 0.9f),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    reportTarget?.let { target ->
        ReportDialog(
            targetLabel = "Short",
            onDismiss = { reportTarget = null },
            onSubmit = { reason, details ->
                onReportShort(target, reason, details)
                reportTarget = null
            }
        )
    }
}
