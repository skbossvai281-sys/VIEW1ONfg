package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.ChannelAnalyticsSummary
import com.example.data.model.ChannelFollower
import com.example.data.model.Comment
import com.example.data.model.CreatorChannel
import com.example.data.model.Post
import com.example.data.model.Video
import com.example.ui.components.CreatorAvatar
import com.example.ui.components.VideoCard
import com.example.ui.components.View1onSubTopBar
import com.example.ui.components.formatCount
import com.example.ui.components.formatRelativeTime
import com.example.ui.components.shareChannelLink
import com.example.ui.components.shareVideoLink
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

enum class ChannelHubTab(val title: String) {
    HOME("Home"),
    VIDEOS("Videos"),
    SHORTS("Shorts"),
    POSTS("Posts"),
    SUBSCRIBERS("Subscribers"),
    ANALYTICS("Analytics")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreatorChannelScreen(
    channel: CreatorChannel?,
    videos: List<Video>,
    followers: List<ChannelFollower> = emptyList(),
    currentUserId: String,
    isSubscribed: Boolean,
    onBack: () -> Unit,
    onToggleSubscribe: (CreatorChannel) -> Unit,
    onEditProfile: () -> Unit,
    onVideoClick: (String) -> Unit,
    posts: List<Post> = emptyList(),
    isCloudinaryConfigured: Boolean = false,
    onUploadPostImage: suspend (Uri, (Float) -> Unit) -> Result<String> = { _, _ -> Result.failure(IllegalStateException("Unavailable")) },
    onCreatePost: (caption: String, imageUrl: String?, category: String, onSuccess: () -> Unit) -> Unit = { _, _, _, _ -> },
    onDeletePost: (String) -> Unit = {},
    observeIsPostLiked: (String) -> Flow<Boolean> = { flowOf(false) },
    onTogglePostLike: (Post) -> Unit = {},
    observePostComments: (String) -> Flow<List<Comment>> = { flowOf(emptyList()) },
    onAddPostComment: (Post, String, () -> Unit) -> Unit = { _, _, _ -> },
    onDeletePostComment: (postId: String, commentId: String) -> Unit = { _, _ -> },
    onToggleVideoLike: (Video) -> Unit = {},
    onUploadClick: () -> Unit = {}
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableStateOf(ChannelHubTab.HOME) }
    var activePostForComments by remember { mutableStateOf<Post?>(null) }

    val longVideos = remember(videos) { videos.filter { !it.isShort } }
    val shortVideos = remember(videos) { videos.filter { it.isShort } }
    val isOwner = channel != null && channel.resolvedOwnerUid == currentUserId

    val analytics = remember(channel, videos, posts) {
        ChannelAnalyticsSummary(
            subscribersCount = channel?.resolvedSubscribers ?: 0L,
            totalViews = maxOf(channel?.totalViews ?: 0L, videos.sumOf { it.viewsCount }),
            totalVideosCount = videos.size,
            longVideosCount = longVideos.size,
            shortsCount = shortVideos.size,
            totalPostsCount = posts.size,
            totalLikes = videos.sumOf { it.likesCount } + posts.sumOf { it.likesCount },
            totalComments = videos.sumOf { it.commentsCount } + posts.sumOf { it.commentsCount },
            totalShares = videos.sumOf { it.sharesCount } + posts.sumOf { it.sharesCount },
            topVideos = videos.sortedByDescending { it.viewsCount }.take(5)
        )
    }

    Scaffold(
        topBar = {
            View1onSubTopBar(
                title = channel?.channelName ?: "Creator Channel",
                onBack = onBack,
                actions = {
                    if (channel != null) {
                        IconButton(
                            onClick = { shareChannelLink(context, channel.resolvedOwnerUid, channel.channelName) },
                            modifier = Modifier.testTag("share_channel_button")
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share channel")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (channel == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Creator channel unavailable.",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Button(onClick = onEditProfile) {
                        Text("Create Channel")
                    }
                }
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("channel_lazy_list"),
            contentPadding = PaddingValues(bottom = 28.dp)
        ) {
            // YouTube-style Channel Hero Header
            item {
                val coverUrl = channel.resolvedCoverPhoto
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .padding(horizontal = 12.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    if (!coverUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = coverUrl,
                            contentDescription = "Channel banner",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Image(
                            painter = painterResource(id = R.drawable.img_default_banner_1794845255024),
                            contentDescription = "Channel banner",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    }
                    Surface(
                        color = Color.Black.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp)
                    ) {
                        Text(
                            text = channel.category.ifBlank { "Entertainment" },
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                        ) {
                            CreatorAvatar(channel.resolvedProfilePhoto, channel.channelName, 72.dp)
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = channel.channelName,
                                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (channel.isVerified) {
                                    Spacer(Modifier.width(6.dp))
                                    Icon(
                                        imageVector = Icons.Rounded.Verified,
                                        contentDescription = "Verified creator",
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Text(
                                text = "${channel.resolvedUsername}  •  ${formatCount(channel.resolvedSubscribers)} subscribers  •  ${maxOf(channel.resolvedTotalVideos, videos.size.toLong())} videos",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("channel_subscriber_count_text")
                            )
                            Text(
                                text = "${formatCount(analytics.totalViews)} total views",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (!channel.description.isNullOrBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = channel.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Spacer(Modifier.height(14.dp))
                    if (isOwner) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onEditProfile,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("edit_channel_button")
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Edit Channel")
                            }
                            Button(
                                onClick = onUploadClick,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("channel_upload_button")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Upload")
                            }
                        }
                    } else {
                        Button(
                            onClick = { onToggleSubscribe(channel) },
                            colors = if (isSubscribed) {
                                ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onBackground
                                )
                            } else {
                                ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.onBackground)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("channel_subscribe_button")
                        ) {
                            Text(if (isSubscribed) "Subscribed" else "Subscribe")
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                selectedTab = if (selectedTab == ChannelHubTab.SUBSCRIBERS) {
                                    ChannelHubTab.HOME
                                } else {
                                    ChannelHubTab.SUBSCRIBERS
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("toggle_subscribers_list_button")
                        ) {
                            Text(
                                if (selectedTab == ChannelHubTab.SUBSCRIBERS) "Hide Subscribers (${followers.size})"
                                else "Subscribers (${formatCount(channel.resolvedSubscribers)})"
                            )
                        }
                        OutlinedButton(
                            onClick = { shareChannelLink(context, channel.resolvedOwnerUid, channel.channelName) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Share")
                        }
                    }
                }

                // Channel Hub Tabs: Home | Videos | Shorts | Posts | Subscribers | Analytics
                val tabs = remember(isOwner) {
                    if (isOwner) ChannelHubTab.entries
                    else ChannelHubTab.entries.filter { it != ChannelHubTab.ANALYTICS }
                }
                ScrollableTabRow(
                    selectedTabIndex = tabs.indexOf(selectedTab).coerceAtLeast(0),
                    edgePadding = 12.dp
                ) {
                    tabs.forEach { tab ->
                        Tab(
                            selected = selectedTab == tab,
                            onClick = { selectedTab = tab },
                            text = { Text(tab.title) },
                            modifier = Modifier.testTag("channel_tab_${tab.name.lowercase()}")
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            }

            when (selectedTab) {
                ChannelHubTab.HOME -> {
                    item {
                        ChannelHomeSpotlight(
                            analytics = analytics,
                            onOpenAnalytics = { if (isOwner) selectedTab = ChannelHubTab.ANALYTICS },
                            onOpenShorts = { selectedTab = ChannelHubTab.SHORTS },
                            onOpenPosts = { selectedTab = ChannelHubTab.POSTS }
                        )
                    }
                    if (videos.isEmpty() && posts.isEmpty()) {
                        item {
                            EmptyChannelTabMessage("No videos or posts published to this channel yet.")
                        }
                    } else {
                        if (videos.isNotEmpty()) {
                            item {
                                SectionHeaderRow(
                                    title = "Latest Uploads (${videos.size})",
                                    actionLabel = "All Videos",
                                    onAction = { selectedTab = ChannelHubTab.VIDEOS }
                                )
                            }
                            items(videos.take(5), key = { "home_vid_${it.id}" }) { video ->
                                ChannelVideoInteractiveItem(
                                    video = video,
                                    onVideoClick = { onVideoClick(video.id) },
                                    onLikeClick = { onToggleVideoLike(video) },
                                    onShareClick = { shareVideoLink(context, video.id, video.title) }
                                )
                            }
                        }
                        if (posts.isNotEmpty()) {
                            item {
                                SectionHeaderRow(
                                    title = "Latest Community Post",
                                    actionLabel = "All Posts",
                                    onAction = { selectedTab = ChannelHubTab.POSTS }
                                )
                            }
                            item(key = "home_post_${posts.first().id}") {
                                ChannelPostCard(
                                    post = posts.first(),
                                    isOwner = isOwner,
                                    isLikedFlow = observeIsPostLiked(posts.first().id),
                                    onLikeClick = { onTogglePostLike(posts.first()) },
                                    onCommentClick = { activePostForComments = posts.first() },
                                    onDeleteClick = { onDeletePost(posts.first().id) }
                                )
                            }
                        }
                    }
                }

                ChannelHubTab.VIDEOS -> {
                    if (longVideos.isEmpty()) {
                        item { EmptyChannelTabMessage("No long-form videos uploaded yet.") }
                    } else {
                        items(longVideos, key = { "vid_${it.id}" }) { video ->
                            ChannelVideoInteractiveItem(
                                video = video,
                                onVideoClick = { onVideoClick(video.id) },
                                onLikeClick = { onToggleVideoLike(video) },
                                onShareClick = { shareVideoLink(context, video.id, video.title) }
                            )
                        }
                    }
                }

                ChannelHubTab.SHORTS -> {
                    if (shortVideos.isEmpty()) {
                        item { EmptyChannelTabMessage("No Shorts published yet.") }
                    } else {
                        val rows = shortVideos.chunked(2)
                        items(rows.size, key = { idx -> "shorts_row_$idx" }) { idx ->
                            val rowItems = rows[idx]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowItems.forEach { short ->
                                    ShortGridTile(
                                        video = short,
                                        onClick = { onVideoClick(short.id) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (rowItems.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                ChannelHubTab.POSTS -> {
                    if (isOwner) {
                        item {
                            ChannelPostComposerCard(
                                channelCategory = channel.category.ifBlank { "General" },
                                isCloudinaryConfigured = isCloudinaryConfigured,
                                onUploadPostImage = onUploadPostImage,
                                onPublishPost = onCreatePost
                            )
                        }
                    }
                    if (posts.isEmpty()) {
                        item { EmptyChannelTabMessage("No community posts yet.") }
                    } else {
                        items(posts, key = { "post_${it.id}" }) { post ->
                            ChannelPostCard(
                                post = post,
                                isOwner = isOwner,
                                isLikedFlow = observeIsPostLiked(post.id),
                                onLikeClick = { onTogglePostLike(post) },
                                onCommentClick = { activePostForComments = post },
                                onDeleteClick = { onDeletePost(post.id) }
                            )
                        }
                    }
                }

                ChannelHubTab.SUBSCRIBERS -> {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                                .testTag("subscribers_list_section"),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Subscribers (${formatCount(channel.resolvedSubscribers)})",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            if (followers.isEmpty()) {
                                Text(
                                    text = "No subscribers recorded yet.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                followers.forEach { follower ->
                                    Card(
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                        shape = RoundedCornerShape(14.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            CreatorAvatar(
                                                avatarUrl = follower.followerAvatarUrl,
                                                name = follower.followerName,
                                                size = 40.dp
                                            )
                                            Spacer(Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = follower.followerName.ifBlank { "VIEW1ON User" },
                                                    style = MaterialTheme.typography.titleSmall
                                                )
                                                Text(
                                                    text = "Subscribed ${formatRelativeTime(follower.createdAt)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                ChannelHubTab.ANALYTICS -> {
                    item {
                        ChannelAnalyticsSection(
                            analytics = analytics,
                            onVideoClick = onVideoClick
                        )
                    }
                }
            }
        }
    }

    activePostForComments?.let { post ->
        PostCommentsBottomSheet(
            post = post,
            commentsFlow = observePostComments(post.id),
            currentUserId = currentUserId,
            isChannelOwner = isOwner,
            onDismiss = { activePostForComments = null },
            onAddComment = { text, done -> onAddPostComment(post, text, done) },
            onDeleteComment = { commentId -> onDeletePostComment(post.id, commentId) }
        )
    }
}

@Composable
private fun ChannelHomeSpotlight(
    analytics: ChannelAnalyticsSummary,
    onOpenAnalytics: () -> Unit,
    onOpenShorts: () -> Unit,
    onOpenPosts: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AnalyticsMiniPill(
            label = "Views",
            value = formatCount(analytics.totalViews),
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onOpenAnalytics)
        )
        AnalyticsMiniPill(
            label = "Shorts",
            value = analytics.shortsCount.toString(),
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onOpenShorts)
        )
        AnalyticsMiniPill(
            label = "Posts",
            value = analytics.totalPostsCount.toString(),
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onOpenPosts)
        )
        AnalyticsMiniPill(
            label = "Likes",
            value = formatCount(analytics.totalLikes),
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onOpenAnalytics)
        )
    }
}

@Composable
private fun AnalyticsMiniPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SectionHeaderRow(
    title: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
        TextButton(onClick = onAction) {
            Text(actionLabel)
        }
    }
}

@Composable
private fun ChannelVideoInteractiveItem(
    video: Video,
    onVideoClick: () -> Unit,
    onLikeClick: () -> Unit,
    onShareClick: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        VideoCard(
            video = video,
            onClick = onVideoClick,
            onCreatorClick = {},
            onMoreClick = onShareClick
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                onClick = onLikeClick
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Rounded.ThumbUp, contentDescription = "Like video", modifier = Modifier.size(16.dp))
                    Text("${formatCount(video.likesCount)} Likes", style = MaterialTheme.typography.labelMedium)
                }
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                onClick = onVideoClick
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Comment, contentDescription = "View comments", modifier = Modifier.size(16.dp))
                    Text("${formatCount(video.commentsCount)} Comments", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun ShortGridTile(
    video: Video,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .aspectRatio(9f / 15f)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF14161A))
            .clickable(onClick = onClick)
    ) {
        if (!video.thumbnailUrl.isNullOrBlank()) {
            AsyncImage(
                model = video.thumbnailUrl,
                contentDescription = video.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Bolt, contentDescription = null, tint = Color.White, modifier = Modifier.size(36.dp))
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)))
                )
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
        ) {
            Text(
                text = video.title,
                color = Color.White,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${formatCount(video.viewsCount)} views • ${formatCount(video.likesCount)} likes",
                color = Color.White.copy(alpha = 0.8f),
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
private fun ChannelPostComposerCard(
    channelCategory: String,
    isCloudinaryConfigured: Boolean,
    onUploadPostImage: suspend (Uri, (Float) -> Unit) -> Result<String>,
    onPublishPost: (caption: String, imageUrl: String?, category: String, onSuccess: () -> Unit) -> Unit
) {
    val scope = rememberCoroutineScope()
    var caption by remember { mutableStateOf("") }
    var imageUrl by remember { mutableStateOf("") }
    var isUploading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (!isCloudinaryConfigured) {
            errorMsg = "Cloudinary upload preset unavailable. You can still post text or paste an HTTPS URL."
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            isUploading = true
            progress = 0f
            onUploadPostImage(uri) { p -> progress = p }
                .onSuccess { url -> imageUrl = url; errorMsg = null }
                .onFailure { err -> errorMsg = err.message ?: "Image upload failed." }
            isUploading = false
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Create Community Post", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
            OutlinedTextField(
                value = caption,
                onValueChange = { caption = it; errorMsg = null },
                label = { Text("Share an update with subscribers...") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("channel_post_caption_input")
            )
            if (isUploading) {
                LinearProgressIndicator(progress = { progress.coerceIn(0.05f, 1f) }, modifier = Modifier.fillMaxWidth())
            }
            if (imageUrl.isNotBlank()) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = "Post attachment preview",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Crop
                )
            }
            if (errorMsg != null) {
                Text(errorMsg ?: "", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                ) {
                    Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add Image")
                }
                Button(
                    onClick = {
                        if (caption.isBlank()) {
                            errorMsg = "Write something before publishing."
                        } else {
                            onPublishPost(caption.trim(), imageUrl.trim().ifBlank { null }, channelCategory) {
                                caption = ""
                                imageUrl = ""
                            }
                        }
                    },
                    enabled = !isUploading,
                    modifier = Modifier.testTag("publish_channel_post_button")
                ) {
                    Text("Post")
                }
            }
        }
    }
}

@Composable
private fun ChannelPostCard(
    post: Post,
    isOwner: Boolean,
    isLikedFlow: Flow<Boolean>,
    onLikeClick: () -> Unit,
    onCommentClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val isLiked by isLikedFlow.collectAsStateWithLifecycle(initialValue = false)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CreatorAvatar(post.authorAvatarUrl, post.authorName, 36.dp)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(post.authorName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                    Text(
                        "${post.category} • ${formatRelativeTime(post.createdAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (isOwner) {
                    IconButton(onClick = onDeleteClick) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete post", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
            Text(post.caption, style = MaterialTheme.typography.bodyMedium)
            if (!post.imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = post.imageUrl,
                    contentDescription = "Post image",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Crop
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onLikeClick,
                    modifier = Modifier.testTag("post_like_button_${post.id}")
                ) {
                    Icon(
                        imageVector = if (isLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = "Like post",
                        tint = if (isLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("${formatCount(post.likesCount)}")
                }
                OutlinedButton(
                    onClick = onCommentClick,
                    modifier = Modifier.testTag("post_comment_button_${post.id}")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Comment, contentDescription = "Comment on post", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("${formatCount(post.commentsCount)} Comments")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PostCommentsBottomSheet(
    post: Post,
    commentsFlow: Flow<List<Comment>>,
    currentUserId: String,
    isChannelOwner: Boolean,
    onDismiss: () -> Unit,
    onAddComment: (String, () -> Unit) -> Unit,
    onDeleteComment: (String) -> Unit
) {
    val comments by commentsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    var commentDraft by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Post Comments (${comments.size})",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = commentDraft,
                    onValueChange = { commentDraft = it },
                    placeholder = { Text("Write a comment...") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("post_comment_input")
                )
                IconButton(
                    onClick = {
                        val trimmed = commentDraft.trim()
                        if (trimmed.isNotEmpty()) {
                            onAddComment(trimmed) { commentDraft = "" }
                        }
                    },
                    modifier = Modifier.testTag("send_post_comment_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send comment")
                }
            }
            HorizontalDivider()
            if (comments.isEmpty()) {
                Text(
                    "No comments yet. Be the first to comment!",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.height(260.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(comments, key = { it.id }) { comment ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            CreatorAvatar(comment.authorAvatarUrl, comment.authorName, 32.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "${comment.authorName} • ${formatRelativeTime(comment.createdAt)}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                                )
                                Text(comment.text, style = MaterialTheme.typography.bodyMedium)
                            }
                            if (comment.authorUid == currentUserId || isChannelOwner) {
                                IconButton(onClick = { onDeleteComment(comment.id) }) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = "Delete comment",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelAnalyticsSection(
    analytics: ChannelAnalyticsSummary,
    onVideoClick: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .testTag("channel_analytics_section"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Analytics, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Text(
                "Channel Analytics",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AnalyticsMetricCard("Subscribers", formatCount(analytics.subscribersCount), Modifier.weight(1f))
            AnalyticsMetricCard("Total Views", formatCount(analytics.totalViews), Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AnalyticsMetricCard("Videos / Shorts", "${analytics.longVideosCount} / ${analytics.shortsCount}", Modifier.weight(1f))
            AnalyticsMetricCard("Community Posts", analytics.totalPostsCount.toString(), Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AnalyticsMetricCard("Total Likes", formatCount(analytics.totalLikes), Modifier.weight(1f))
            AnalyticsMetricCard("Comments & Shares", "${formatCount(analytics.totalComments)} / ${formatCount(analytics.totalShares)}", Modifier.weight(1f))
        }

        if (analytics.topVideos.isNotEmpty()) {
            Text(
                "Top Performing Videos",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
            )
            val maxViews = analytics.topVideos.maxOf { it.viewsCount }.coerceAtLeast(1L).toFloat()
            analytics.topVideos.forEach { video ->
                Card(
                    onClick = { onVideoClick(video.id) },
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                video.title,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "${formatCount(video.viewsCount)} views",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        LinearProgressIndicator(
                            progress = { (video.viewsCount / maxViews).coerceIn(0.04f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            "${formatCount(video.likesCount)} likes • ${formatCount(video.commentsCount)} comments • ${formatCount(video.sharesCount)} shares",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AnalyticsMetricCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(value, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
        }
    }
}

@Composable
private fun EmptyChannelTabMessage(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.VideoLibrary,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(36.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
