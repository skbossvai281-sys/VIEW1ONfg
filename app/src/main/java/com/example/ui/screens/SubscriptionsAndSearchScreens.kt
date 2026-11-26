package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.CreatorChannel
import com.example.data.model.NotificationItem
import com.example.data.model.Subscription
import com.example.data.model.Video
import com.example.ui.components.CreatorAvatar
import com.example.ui.components.VideoCard
import com.example.ui.components.View1onSubTopBar
import com.example.ui.components.formatCount
import com.example.ui.components.formatRelativeTime
import com.example.ui.components.shareVideoLink

@Composable
fun SubscriptionsScreen(
    subscriptions: List<Subscription>,
    allVideos: List<Video>,
    onVideoClick: (String) -> Unit,
    onCreatorClick: (String) -> Unit
) {
    val context = LocalContext.current
    var selectedCreatorUid by remember { mutableStateOf<String?>(null) }

    val subUids = remember(subscriptions) { subscriptions.map { it.creatorUid }.toSet() }
    val subVideos = remember(allVideos, subUids, selectedCreatorUid) {
        allVideos.filter { video ->
            val targetUid = selectedCreatorUid
            if (targetUid != null) video.ownerUid == targetUid else subUids.contains(video.ownerUid)
        }
    }

    if (subscriptions.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Filled.Subscriptions,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(56.dp)
                )
                Spacer(Modifier.height(12.dp))
                Text("No subscriptions yet", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Subscribe to creators on Home or Watch pages to see their latest uploads here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(subscriptions, key = { it.creatorUid }) { sub ->
                val isSelected = selectedCreatorUid == sub.creatorUid
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(72.dp)
                        .clickable {
                            selectedCreatorUid = if (isSelected) null else sub.creatorUid
                        }
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        border = if (isSelected) {
                            androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                        } else null
                    ) {
                        CreatorAvatar(
                            avatarUrl = sub.creatorAvatarUrl,
                            name = sub.creatorName,
                            size = 54.dp,
                            modifier = Modifier.padding(2.dp)
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = sub.creatorName,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

        if (subVideos.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "No videos published by selected channel(s) yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 10.dp)
            ) {
                items(subVideos, key = { it.id }) { video ->
                    VideoCard(
                        video = video,
                        onClick = { onVideoClick(video.id) },
                        onCreatorClick = { onCreatorClick(video.ownerUid) },
                        onMoreClick = { shareVideoLink(context, video.id, video.title) }
                    )
                }
            }
        }
    }
}

@Composable
fun SearchScreen(
    allVideos: List<Video>,
    allChannels: List<CreatorChannel>,
    recentSearches: List<String>,
    onBack: () -> Unit,
    onSearchExecuted: (String) -> Unit,
    onClearHistory: () -> Unit,
    onVideoClick: (String) -> Unit,
    onCreatorClick: (String) -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var submittedQuery by remember { mutableStateOf("") }

    val activeQuery = submittedQuery.ifBlank { query }.trim()

    val matchingChannels = remember(activeQuery, allChannels) {
        if (activeQuery.isEmpty()) emptyList()
        else allChannels.filter {
            it.channelName.contains(activeQuery, ignoreCase = true) ||
                it.handle.contains(activeQuery, ignoreCase = true)
        }
    }

    val matchingVideos = remember(activeQuery, allVideos) {
        if (activeQuery.isEmpty()) emptyList()
        else allVideos.filter { v ->
            v.title.contains(activeQuery, ignoreCase = true) ||
                v.creatorName.contains(activeQuery, ignoreCase = true) ||
                v.category.contains(activeQuery, ignoreCase = true) ||
                v.tags.any { it.contains(activeQuery, ignoreCase = true) }
        }
    }

    val suggestions = remember(query, allVideos, allChannels) {
        if (query.isBlank()) emptyList()
        else (allVideos.map { it.title } + allChannels.map { it.channelName })
            .distinct()
            .filter { it.contains(query, ignoreCase = true) }
            .take(5)
    }

    Scaffold(
        topBar = { View1onSubTopBar("Search VIEW1ON", onBack = onBack) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = {
                        query = it
                        if (it.isBlank()) submittedQuery = ""
                    },
                    placeholder = { Text("Search videos, creators, tags...") },
                    singleLine = true,
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = {
                                query = ""
                                submittedQuery = ""
                            }) {
                                Icon(Icons.Filled.Clear, contentDescription = "Clear search")
                            }
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("search_input")
                )
                IconButton(
                    onClick = {
                        val trimmed = query.trim()
                        if (trimmed.isNotEmpty()) {
                            submittedQuery = trimmed
                            onSearchExecuted(trimmed)
                        }
                    },
                    modifier = Modifier.testTag("execute_search_button")
                ) {
                    Icon(Icons.Filled.Search, contentDescription = "Run search")
                }
            }

            if (activeQuery.isEmpty() && recentSearches.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Recent Searches", style = MaterialTheme.typography.titleSmall)
                    TextButton(
                        onClick = onClearHistory,
                        modifier = Modifier.testTag("clear_search_history_button")
                    ) {
                        Text("Clear History")
                    }
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(recentSearches) { item ->
                        AssistChip(
                            onClick = {
                                query = item
                                submittedQuery = item
                            },
                            label = { Text(item) },
                            leadingIcon = { Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                    }
                }
            }

            if (query.isNotBlank() && submittedQuery.isBlank() && suggestions.isNotEmpty()) {
                Column(modifier = Modifier.padding(horizontal = 12.dp)) {
                    suggestions.forEach { suggestion ->
                        ListItem(
                            headlineContent = { Text(suggestion, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingContent = { Icon(Icons.Filled.Search, contentDescription = null) },
                            modifier = Modifier.clickable {
                                query = suggestion
                                submittedQuery = suggestion
                                onSearchExecuted(suggestion)
                            }
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                if (matchingChannels.isNotEmpty()) {
                    item {
                        Text(
                            text = "Channels",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                    items(matchingChannels, key = { "ch_${it.ownerUid}" }) { ch ->
                        ListItem(
                            headlineContent = { Text(ch.channelName) },
                            supportingContent = {
                                Text("${ch.handle}  •  ${formatCount(ch.subscriberCount)} subscribers")
                            },
                            leadingContent = { CreatorAvatar(ch.avatarUrl, ch.channelName, 44.dp) },
                            modifier = Modifier.clickable { onCreatorClick(ch.ownerUid) }
                        )
                    }
                    item { HorizontalDivider(color = MaterialTheme.colorScheme.outline) }
                }

                if (matchingVideos.isNotEmpty()) {
                    item {
                        Text(
                            text = "Videos (${matchingVideos.size})",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                    items(matchingVideos, key = { "sv_${it.id}" }) { video ->
                        VideoCard(
                            video = video,
                            onClick = { onVideoClick(video.id) },
                            onCreatorClick = { onCreatorClick(video.ownerUid) },
                            onMoreClick = { shareVideoLink(context, video.id, video.title) }
                        )
                    }
                } else if (activeQuery.isNotEmpty() && matchingChannels.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No videos or creator channels match \"$activeQuery\".",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NotificationsScreen(
    notifications: List<NotificationItem>,
    onBack: () -> Unit,
    onNotificationClick: (NotificationItem) -> Unit,
    onDeleteNotification: (String) -> Unit,
    hasNotificationPermission: Boolean = true,
    onRequestNotificationPermission: () -> Unit = {},
    onMarkAllRead: () -> Unit = {}
) {
    val unreadCount = notifications.count { !it.isRead }
    Scaffold(
        topBar = { View1onSubTopBar("Notifications", onBack = onBack) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (!hasNotificationPermission) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("notifications_permission_banner"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Enable push notifications for instant subscriber, reply & security alerts.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onRequestNotificationPermission) {
                            Text("Enable")
                        }
                    }
                }
            }

            if (unreadCount > 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$unreadCount unread alert(s)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    TextButton(
                        onClick = onMarkAllRead,
                        modifier = Modifier.testTag("mark_all_notifications_read")
                    ) {
                        Text("Mark All Read")
                    }
                }
            }

            if (notifications.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Filled.NotificationsNone,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(56.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text("All caught up!", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "New subscribers, comments, replies, likes, and platform alerts appear here.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(notifications, key = { it.id }) { item ->
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (item.isRead) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onNotificationClick(item) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.title, style = MaterialTheme.typography.titleSmall)
                                    Spacer(Modifier.height(2.dp))
                                    Text(item.body, style = MaterialTheme.typography.bodyMedium)
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "${item.type.uppercase()}  •  ${formatRelativeTime(item.createdAt)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onDeleteNotification(item.id) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete notification")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
