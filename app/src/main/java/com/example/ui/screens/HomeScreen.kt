package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.imageLoader
import coil.request.ImageRequest
import com.example.R
import com.example.data.model.Comment
import com.example.data.model.HomeFeedEntry
import com.example.data.model.PlatformSetting
import com.example.data.model.Post
import com.example.data.model.Video
import com.example.data.repository.isNetworkAvailable
import com.example.ui.components.ConfirmDeleteVideoDialog
import com.example.ui.components.CreatorAvatar
import com.example.ui.components.EditVideoDetailsDialog
import com.example.ui.components.FeedSkeletonList
import com.example.ui.components.HomePostCard
import com.example.ui.components.ReportDialog
import com.example.ui.components.VideoCard
import com.example.ui.components.VideoOptionsBottomSheet
import com.example.ui.components.formatRelativeTime
import com.example.ui.components.shareVideoLink
import com.example.ui.viewmodel.FeedUiState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf

val VIEW1ON_CATEGORIES = listOf(
    "All", "Entertainment", "Tech", "Gaming", "Music", "Education", "Sports", "Vlogs"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    feedState: FeedUiState,
    filteredVideos: List<Video>,
    selectedCategory: String,
    isRefreshing: Boolean,
    platformSetting: PlatformSetting,
    currentUserId: String,
    savedVideoIds: List<String>,
    onSelectCategory: (String) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onVideoClick: (String) -> Unit,
    onCreatorClick: (String) -> Unit,
    onUploadClick: () -> Unit,
    onSaveVideo: (String) -> Unit,
    onDeleteVideo: (Video) -> Unit,
    onReportVideo: (Video, String, String) -> Unit,
    homeFeedItems: List<HomeFeedEntry> = filteredVideos.map { HomeFeedEntry.VideoEntry(it) },
    observeIsPostLiked: (String) -> Flow<Boolean> = { flowOf(false) },
    onTogglePostLike: (Post) -> Unit = {},
    observePostComments: (String) -> Flow<List<Comment>> = { flowOf(emptyList()) },
    onAddPostComment: (Post, String, () -> Unit) -> Unit = { _, _, _ -> },
    onDeletePostComment: (String, String) -> Unit = { _, _ -> },
    onDeletePost: (String) -> Unit = {},
    isNetworkOnline: Boolean? = null,
    initialScrollIndex: Int = 0,
    initialScrollOffset: Int = 0,
    onSaveScrollPosition: (Int, Int) -> Unit = { _, _ -> },
    onEditVideoDetails: ((Video, String, String, String, String) -> Unit)? = null
) {
    val context = LocalContext.current
    var activeSheetVideo by remember { mutableStateOf<Video?>(null) }
    var editTargetVideo by remember { mutableStateOf<Video?>(null) }
    var deleteTargetVideo by remember { mutableStateOf<Video?>(null) }
    var reportTargetVideo by remember { mutableStateOf<Video?>(null) }
    var activeCommentsPost by remember { mutableStateOf<Post?>(null) }
    val networkOnline = isNetworkOnline ?: isNetworkAvailable(context)
    val listState: LazyListState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialScrollIndex,
        initialFirstVisibleItemScrollOffset = initialScrollOffset
    )

    // Save Home Feed scroll index & offset continuously so returning from Watch restores position
    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .distinctUntilChanged()
            .collect { (index, offset) ->
                onSaveScrollPosition(index, offset)
            }
    }

    // Preload upcoming thumbnails cleanly and auto-load more when scrolling near the end
    LaunchedEffect(listState, homeFeedItems) {
        snapshotFlow { listState.firstVisibleItemIndex to (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) }
            .distinctUntilChanged()
            .collect { (firstIdx, lastVisibleIdx) ->
                val loader = context.imageLoader
                val startPreload = (firstIdx + 1).coerceAtLeast(0)
                val endPreload = (firstIdx + 8).coerceAtMost(homeFeedItems.size)
                for (idx in startPreload until endPreload) {
                    val entry = homeFeedItems[idx]
                    val url = when (entry) {
                        is HomeFeedEntry.VideoEntry -> entry.video.thumbnailUrl
                        is HomeFeedEntry.PostEntry -> entry.post.imageUrl
                    }?.takeIf { it.isNotBlank() }
                    if (url != null) {
                        loader.enqueue(ImageRequest.Builder(context).data(url).build())
                    }
                }
                if (homeFeedItems.isNotEmpty() && lastVisibleIdx >= homeFeedItems.size - 3) {
                    onLoadMore()
                }
            }
    }

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(VIEW1ON_CATEGORIES) { category ->
                    val isSelected = category == selectedCategory
                    FilterChip(
                        selected = isSelected,
                        onClick = { onSelectCategory(category) },
                        label = { Text(category) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.onBackground,
                            selectedLabelColor = MaterialTheme.colorScheme.background,
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            labelColor = MaterialTheme.colorScheme.onBackground
                        ),
                        border = null,
                        modifier = Modifier.testTag("category_chip_$category")
                    )
                }
            }

            if (!platformSetting.announcementBanner.isNullOrBlank()) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Campaign,
                            contentDescription = "Announcement",
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = platformSetting.announcementBanner,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            if (!networkOnline) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.WifiOff, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Text("Offline mode: check your internet connection.", style = MaterialTheme.typography.bodySmall)
                        }
                        OutlinedButton(onClick = onRefresh) { Text("Retry") }
                    }
                }
            }

            when (feedState) {
                FeedUiState.Loading -> {
                    FeedSkeletonList(modifier = Modifier.fillMaxSize())
                }

                is FeedUiState.Error -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = feedState.message,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(14.dp))
                            Button(onClick = onRefresh, modifier = Modifier.testTag("feed_retry_button")) {
                                Icon(Icons.Filled.Refresh, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Retry")
                            }
                        }
                    }
                }

                is FeedUiState.Success -> {
                    if (homeFeedItems.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                modifier = Modifier.widthIn(max = 420.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_empty_videos_1794845272689),
                                    contentDescription = "No posts or videos available yet",
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(4f / 3f)
                                        .clip(RoundedCornerShape(18.dp)),
                                    contentScale = ContentScale.Crop
                                )
                                Spacer(Modifier.height(18.dp))
                                Text(
                                    text = if (selectedCategory == "All") {
                                        "No media published yet"
                                    } else {
                                        "No media in $selectedCategory yet"
                                    },
                                    style = MaterialTheme.typography.titleLarge,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Tap the glowing Upload button to share your first photo or video.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(16.dp))
                                Button(
                                    onClick = onUploadClick,
                                    modifier = Modifier.testTag("empty_upload_button")
                                ) {
                                    Icon(Icons.Filled.CloudUpload, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Upload Media")
                                }
                            }
                        }
                    } else {
                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val isTabletGrid = maxWidth >= 840.dp
                            val rows = remember(homeFeedItems, isTabletGrid) {
                                if (isTabletGrid) homeFeedItems.chunked(2) else homeFeedItems.map { listOf(it) }
                            }
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("home_feed_list"),
                                contentPadding = PaddingValues(top = 4.dp, bottom = 92.dp)
                            ) {
                                items(
                                    items = rows,
                                    key = { row -> row.joinToString("_") { it.id } }
                                ) { rowEntries ->
                                    if (rowEntries.size == 1 && !isTabletGrid) {
                                        HomeFeedEntryCard(
                                            entry = rowEntries.first(),
                                            currentUserId = currentUserId,
                                            onVideoClick = onVideoClick,
                                            onCreatorClick = onCreatorClick,
                                            onMoreVideoClick = { activeSheetVideo = it },
                                            observeIsPostLiked = observeIsPostLiked,
                                            onTogglePostLike = onTogglePostLike,
                                            onOpenPostComments = { activeCommentsPost = it },
                                            onDeletePost = onDeletePost
                                        )
                                    } else {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 8.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            rowEntries.forEach { entry ->
                                                Box(modifier = Modifier.weight(1f)) {
                                                    HomeFeedEntryCard(
                                                        entry = entry,
                                                        currentUserId = currentUserId,
                                                        onVideoClick = onVideoClick,
                                                        onCreatorClick = onCreatorClick,
                                                        onMoreVideoClick = { activeSheetVideo = it },
                                                        observeIsPostLiked = observeIsPostLiked,
                                                        onTogglePostLike = onTogglePostLike,
                                                        onOpenPostComments = { activeCommentsPost = it },
                                                        onDeletePost = onDeletePost
                                                    )
                                                }
                                            }
                                            if (rowEntries.size == 1) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                                if (feedState.videos.size > filteredVideos.size) {
                                    item {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(16.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            OutlinedButton(
                                                onClick = onLoadMore,
                                                modifier = Modifier.testTag("load_more_button")
                                            ) {
                                                Text("Load More Feed")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    activeSheetVideo?.let { video ->
        VideoOptionsBottomSheet(
            video = video,
            isSaved = savedVideoIds.contains(video.id),
            isOwner = video.ownerUid == currentUserId,
            onDismiss = { activeSheetVideo = null },
            onSaveClick = { onSaveVideo(video.id) },
            onShareClick = { shareVideoLink(context, video.id, video.title) },
            onReportClick = { reportTargetVideo = video },
            onDeleteClick = { deleteTargetVideo = video },
            onEditClick = onEditVideoDetails?.let { { editTargetVideo = video } }
        )
    }

    editTargetVideo?.let { video ->
        EditVideoDetailsDialog(
            video = video,
            onDismiss = { editTargetVideo = null },
            onSave = { title, description, category, visibility ->
                onEditVideoDetails?.invoke(video, title, description, category, visibility)
                editTargetVideo = null
            }
        )
    }

    deleteTargetVideo?.let { video ->
        ConfirmDeleteVideoDialog(
            videoTitle = video.title,
            onDismiss = { deleteTargetVideo = null },
            onConfirm = {
                onDeleteVideo(video)
                deleteTargetVideo = null
            }
        )
    }

    reportTargetVideo?.let { video ->
        ReportDialog(
            targetLabel = "Video",
            onDismiss = { reportTargetVideo = null },
            onSubmit = { reason, details ->
                onReportVideo(video, reason, details)
                reportTargetVideo = null
            }
        )
    }

    activeCommentsPost?.let { post ->
        val commentsFlow = remember(post.id) { observePostComments(post.id) }
        val comments by commentsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
        var commentText by remember { mutableStateOf("") }

        ModalBottomSheet(
            onDismissRequest = { activeCommentsPost = null },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Comments (${post.commentsCount})",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = commentText,
                        onValueChange = { commentText = it },
                        label = { Text("Add a comment") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            if (commentText.trim().isNotEmpty()) {
                                val textToPost = commentText
                                commentText = ""
                                onAddPostComment(post, textToPost) {}
                            }
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Post comment")
                    }
                }
                HorizontalDivider()
                if (comments.isEmpty()) {
                    Text(
                        text = "No comments yet. Start the conversation!",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    comments.take(20).forEach { c ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CreatorAvatar(avatarUrl = c.authorAvatarUrl, name = c.authorName, size = 32.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${c.authorName} • ${formatRelativeTime(c.createdAt)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(text = c.text, style = MaterialTheme.typography.bodyMedium)
                            }
                            if (c.authorUid == currentUserId || post.ownerUid == currentUserId) {
                                IconButton(onClick = { onDeletePostComment(post.id, c.id) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete comment")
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
private fun HomeFeedEntryCard(
    entry: HomeFeedEntry,
    currentUserId: String,
    onVideoClick: (String) -> Unit,
    onCreatorClick: (String) -> Unit,
    onMoreVideoClick: (Video) -> Unit,
    observeIsPostLiked: (String) -> Flow<Boolean>,
    onTogglePostLike: (Post) -> Unit,
    onOpenPostComments: (Post) -> Unit,
    onDeletePost: (String) -> Unit
) {
    val context = LocalContext.current
    when (entry) {
        is HomeFeedEntry.VideoEntry -> {
            val video = entry.video
            VideoCard(
                video = video,
                isInlinePlaying = false,
                onPlayClick = { onVideoClick(video.id) },
                onClick = { onVideoClick(video.id) },
                onCreatorClick = { onCreatorClick(video.ownerUid) },
                onMoreClick = { onMoreVideoClick(video) }
            )
        }

        is HomeFeedEntry.PostEntry -> {
            val post = entry.post
            val likeFlow = remember(post.id) { observeIsPostLiked(post.id) }
            val isLiked by likeFlow.collectAsStateWithLifecycle(initialValue = false)
            HomePostCard(
                post = post,
                isLiked = isLiked,
                isOwner = post.ownerUid == currentUserId,
                onCreatorClick = { onCreatorClick(post.ownerUid) },
                onLikeClick = { onTogglePostLike(post) },
                onCommentClick = { onOpenPostComments(post) },
                onShareClick = {
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        putExtra(Intent.EXTRA_TEXT, "${post.caption}\nhttps://view1on.app/post/${post.id}")
                        type = "text/plain"
                    }
                    runCatching {
                        context.startActivity(Intent.createChooser(sendIntent, "Share post"))
                    }
                },
                onDeleteClick = { onDeletePost(post.id) }
            )
        }
    }
}
