package com.example.ui.screens.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.AdminAccessStatus
import com.example.data.model.CategoryItem
import com.example.data.model.Post
import com.example.data.model.Video
import com.example.data.repository.AdminDashboardSnapshot
import com.example.ui.components.formatRelativeTime
import com.example.ui.viewmodel.AdminMonetizationViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminVideosTab(
    viewModel: AdminMonetizationViewModel,
    adminAccess: AdminAccessStatus,
    snap: AdminDashboardSnapshot?
) {
    var filterMode by remember { mutableStateOf("all") }
    var query by remember { mutableStateOf("") }
    var showAddForm by remember { mutableStateOf(false) }
    var editingVideo by remember { mutableStateOf<Video?>(null) }

    var newTitle by remember { mutableStateOf("") }
    var newDesc by remember { mutableStateOf("") }
    var newUrl by remember { mutableStateOf("") }
    var newThumb by remember { mutableStateOf("") }
    var newCat by remember { mutableStateOf("Entertainment") }
    var newIsShort by remember { mutableStateOf(false) }
    var newFeatured by remember { mutableStateOf(false) }

    val videos = snap?.videos.orEmpty()
    val filtered = remember(videos, filterMode, query) {
        val base = when (filterMode) {
            "featured" -> videos.filter { it.featured }
            "trending" -> videos.sortedByDescending { it.viewsCount + it.likesCount * 3 }
            "popular" -> videos.sortedByDescending { it.likesCount + it.viewsCount }
            "latest" -> videos.sortedByDescending { it.createdAt?.seconds ?: 0L }
            "pending" -> videos.filter { it.moderationStatus == "pending" }
            "blocked" -> videos.filter { it.status == "removed" || it.moderationStatus == "blocked" || it.moderationStatus == "rejected" }
            else -> videos
        }
        val q = query.trim().lowercase()
        if (q.isEmpty()) base else base.filter {
            it.title.lowercase().contains(q) || it.creatorName.lowercase().contains(q) ||
                it.category.lowercase().contains(q) || it.id.lowercase().contains(q)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_videos_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Video Management (${filtered.size}/${videos.size})", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                Button(onClick = { showAddForm = !showAddForm }, modifier = Modifier.testTag("admin_toggle_add_video")) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (showAddForm) "Close" else "Add Video")
                }
            }
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Search title, creator, category, ID") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("all" to "All", "featured" to "Featured", "trending" to "Trending", "popular" to "Popular", "latest" to "Latest", "pending" to "Pending", "blocked" to "Blocked")
                    .forEach { (key, label) ->
                        FilterChip(selected = filterMode == key, onClick = { filterMode = key }, label = { Text(label) })
                    }
            }
        }

        if (showAddForm) {
            item {
                Card(shape = RoundedCornerShape(14.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Publish Official / Curated Video", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                        OutlinedTextField(value = newTitle, onValueChange = { newTitle = it }, label = { Text("Video Title *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = newUrl, onValueChange = { newUrl = it }, label = { Text("Video HTTPS URL *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = newThumb, onValueChange = { newThumb = it }, label = { Text("Thumbnail HTTPS URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = newCat, onValueChange = { newCat = it }, label = { Text("Category") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = newDesc, onValueChange = { newDesc = it }, label = { Text("Description") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Short Format")
                            Switch(checked = newIsShort, onCheckedChange = { newIsShort = it })
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Mark Featured")
                            Switch(checked = newFeatured, onCheckedChange = { newFeatured = it })
                        }
                        Button(
                            onClick = {
                                viewModel.createVideoAsAdmin(adminAccess, newTitle, newDesc, newUrl, newThumb, newCat, "public", newIsShort, newFeatured, "VIEW1ON Official")
                                newTitle = ""; newUrl = ""; newThumb = ""; newDesc = ""; showAddForm = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Publish Video") }
                    }
                }
            }
        }

        items(filtered, key = { it.id }) { vid ->
            Card(shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (!vid.thumbnailUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = vid.thumbnailUrl,
                                contentDescription = vid.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(width = 88.dp, height = 56.dp).clip(RoundedCornerShape(8.dp))
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(vid.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                            Text("${vid.creatorName} (${vid.ownerUid.take(8)}…) • ${vid.category}", style = MaterialTheme.typography.bodySmall)
                            Text("Uploaded ${formatRelativeTime(vid.createdAt)} • ${vid.visibility} • Mod:${vid.moderationStatus} • Status:${vid.status}", style = MaterialTheme.typography.labelSmall)
                            Text("Views ${vid.viewsCount} • Likes ${vid.likesCount} • Comments ${vid.commentsCount} • Shares ${vid.sharesCount}${if (vid.featured) " • ★ FEATURED" else ""}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(onClick = { editingVideo = vid }) {
                            Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Edit")
                        }
                        OutlinedButton(onClick = {
                            viewModel.updateVideoAsAdmin(adminAccess, vid.id, vid.title, vid.description, vid.category, vid.thumbnailUrl, vid.videoUrl, vid.visibility, vid.featured, "approved", "active")
                        }) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Approve")
                        }
                        OutlinedButton(onClick = {
                            viewModel.updateVideoAsAdmin(adminAccess, vid.id, vid.title, vid.description, vid.category, vid.thumbnailUrl, vid.videoUrl, vid.visibility, !vid.featured, vid.moderationStatus, vid.status)
                        }) {
                            Icon(Icons.Filled.Star, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (vid.featured) "Unfeature" else "Feature")
                        }
                        OutlinedButton(onClick = {
                            val nextStatus = if (vid.status == "active") "removed" else "active"
                            val nextMod = if (nextStatus == "removed") "blocked" else "approved"
                            viewModel.updateVideoAsAdmin(adminAccess, vid.id, vid.title, vid.description, vid.category, vid.thumbnailUrl, vid.videoUrl, vid.visibility, vid.featured, nextMod, nextStatus)
                        }) {
                            Icon(Icons.Filled.Block, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (vid.status == "active") "Block" else "Unblock")
                        }
                        OutlinedButton(
                            onClick = { viewModel.deleteVideoAsAdmin(adminAccess, vid.id) },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) {
                            Icon(Icons.Filled.DeleteForever, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Delete")
                        }
                    }
                }
            }
        }
    }

    editingVideo?.let { v ->
        EditVideoDialog(
            video = v,
            onDismiss = { editingVideo = null },
            onSave = { title, desc, cat, thumb, url, vis, feat, modStatus, stat ->
                viewModel.updateVideoAsAdmin(adminAccess, v.id, title, desc, cat, thumb, url, vis, feat, modStatus, stat)
                editingVideo = null
            }
        )
    }
}

@Composable
private fun EditVideoDialog(
    video: Video,
    onDismiss: () -> Unit,
    onSave: (String, String?, String, String?, String, String, Boolean, String, String) -> Unit
) {
    var title by remember { mutableStateOf(video.title) }
    var desc by remember { mutableStateOf(video.description ?: "") }
    var cat by remember { mutableStateOf(video.category) }
    var thumb by remember { mutableStateOf(video.thumbnailUrl ?: "") }
    var url by remember { mutableStateOf(video.videoUrl) }
    var vis by remember { mutableStateOf(video.visibility) }
    var feat by remember { mutableStateOf(video.featured) }
    var mod by remember { mutableStateOf(video.moderationStatus) }
    var stat by remember { mutableStateOf(video.status) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Video") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") })
                OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") }, maxLines = 3)
                OutlinedTextField(value = cat, onValueChange = { cat = it }, label = { Text("Category") })
                OutlinedTextField(value = thumb, onValueChange = { thumb = it }, label = { Text("Thumbnail URL") })
                OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("Video URL") })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Featured")
                    Switch(checked = feat, onCheckedChange = { feat = it })
                }
                Text("Moderation: $mod • Status: $stat • Vis: $vis", style = MaterialTheme.typography.labelSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = mod == "approved", onClick = { mod = "approved"; stat = "active" }, label = { Text("Approve") })
                    FilterChip(selected = mod == "rejected", onClick = { mod = "rejected"; stat = "removed" }, label = { Text("Reject") })
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(title, desc.ifBlank { null }, cat, thumb.ifBlank { null }, url, vis, feat, mod, stat) }) {
                Text("Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminPostsTab(
    viewModel: AdminMonetizationViewModel,
    adminAccess: AdminAccessStatus,
    snap: AdminDashboardSnapshot?
) {
    var filter by remember { mutableStateOf("all") }
    var showCreate by remember { mutableStateOf(false) }
    var caption by remember { mutableStateOf("") }
    var imageUrl by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("General") }
    var featured by remember { mutableStateOf(false) }
    var editingPost by remember { mutableStateOf<Post?>(null) }

    val posts = snap?.posts.orEmpty()
    val filtered = remember(posts, filter) {
        when (filter) {
            "featured" -> posts.filter { it.featured }
            "pending" -> posts.filter { it.status == "pending" }
            "rejected" -> posts.filter { it.status == "rejected" || it.status == "blocked" || it.status == "removed" }
            else -> posts
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_posts_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Post Management (${filtered.size})", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                Button(onClick = { showCreate = !showCreate }, modifier = Modifier.testTag("admin_toggle_create_post")) {
                    Text(if (showCreate) "Close" else "+ Create Post")
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("all" to "All", "featured" to "Featured", "pending" to "Pending", "rejected" to "Rejected").forEach { (k, l) ->
                    FilterChip(selected = filter == k, onClick = { filter = k }, label = { Text(l) })
                }
            }
        }

        if (showCreate) {
            item {
                Card(shape = RoundedCornerShape(14.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = caption, onValueChange = { caption = it }, label = { Text("Post Caption *") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = imageUrl, onValueChange = { imageUrl = it }, label = { Text("Post Image HTTPS URL (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Featured Post")
                            Switch(checked = featured, onCheckedChange = { featured = it })
                        }
                        Button(
                            onClick = {
                                if (caption.isNotBlank()) {
                                    viewModel.createPost(adminAccess, caption, imageUrl.ifBlank { null }, category, featured, "VIEW1ON Official")
                                    caption = ""; imageUrl = ""; showCreate = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Publish Post") }
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item { Text("No posts found.", style = MaterialTheme.typography.bodySmall) }
        }
        items(filtered, key = { it.id }) { post ->
            Card(shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${post.authorName} • ${post.category} • ${post.status.uppercase()}${if (post.featured) " • ★ FEATURED" else ""}", style = MaterialTheme.typography.labelSmall)
                    if (!post.imageUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = post.imageUrl,
                            contentDescription = "Post image",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(10.dp))
                        )
                    }
                    Text(post.caption, style = MaterialTheme.typography.bodyMedium)
                    Text("Posted ${formatRelativeTime(post.createdAt)} • Likes ${post.likesCount} • Comments ${post.commentsCount} • Shares ${post.sharesCount}", style = MaterialTheme.typography.labelSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { editingPost = post }) { Text("Edit") }
                        OutlinedButton(onClick = { viewModel.updatePost(adminAccess, post.id, post.caption, post.imageUrl, post.category, post.featured, "active") }) { Text("Approve") }
                        OutlinedButton(onClick = { viewModel.updatePost(adminAccess, post.id, post.caption, post.imageUrl, post.category, post.featured, "rejected") }) { Text("Reject") }
                        OutlinedButton(onClick = { viewModel.updatePost(adminAccess, post.id, post.caption, post.imageUrl, post.category, !post.featured, post.status) }) {
                            Text(if (post.featured) "Unfeature" else "Feature")
                        }
                        OutlinedButton(
                            onClick = { viewModel.deletePost(adminAccess, post.id) },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) { Text("Delete") }
                    }
                }
            }
        }
    }

    editingPost?.let { p ->
        var editCap by remember { mutableStateOf(p.caption) }
        var editImg by remember { mutableStateOf(p.imageUrl ?: "") }
        var editCat by remember { mutableStateOf(p.category) }
        AlertDialog(
            onDismissRequest = { editingPost = null },
            title = { Text("Edit Post") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = editCap, onValueChange = { editCap = it }, label = { Text("Caption") }, maxLines = 4)
                    OutlinedTextField(value = editImg, onValueChange = { editImg = it }, label = { Text("Image URL") })
                    OutlinedTextField(value = editCat, onValueChange = { editCat = it }, label = { Text("Category") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.updatePost(adminAccess, p.id, editCap, editImg.ifBlank { null }, editCat, p.featured, p.status)
                    editingPost = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editingPost = null }) { Text("Cancel") } }
        )
    }
}

@Composable
fun AdminCategoriesTab(
    viewModel: AdminMonetizationViewModel,
    adminAccess: AdminAccessStatus,
    snap: AdminDashboardSnapshot?
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var imageUrl by remember { mutableStateOf("") }
    var editingCat by remember { mutableStateOf<CategoryItem?>(null) }

    val categories = snap?.categories.orEmpty()
    val videos = snap?.videos.orEmpty()
    val posts = snap?.posts.orEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_categories_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Create Category", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Category Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = imageUrl, onValueChange = { imageUrl = it }, label = { Text("Category Image URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = {
                            if (name.isNotBlank()) {
                                viewModel.saveCategory(adminAccess, null, name, description.ifBlank { null }, imageUrl.ifBlank { null })
                                name = ""; description = ""; imageUrl = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Create Category") }
                }
            }
        }
        item { Text("All Categories (${categories.size})", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)) }
        items(categories, key = { it.id }) { cat ->
            val vCount = videos.count { it.category.equals(cat.name, ignoreCase = true) }
            val pCount = posts.count { it.category.equals(cat.name, ignoreCase = true) }
            Card {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!cat.imageUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = cat.imageUrl,
                            contentDescription = cat.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp))
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text("${cat.name} (${cat.status})", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                        if (!cat.description.isNullOrBlank()) Text(cat.description, style = MaterialTheme.typography.bodySmall)
                        Text("Videos: $vCount • Posts: $pCount", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    OutlinedButton(onClick = { editingCat = cat }) { Text("Edit") }
                    OutlinedButton(
                        onClick = { viewModel.deleteCategory(adminAccess, cat.id) },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) { Text("Del") }
                }
            }
        }
    }

    editingCat?.let { cat ->
        var editName by remember { mutableStateOf(cat.name) }
        var editDesc by remember { mutableStateOf(cat.description ?: "") }
        var editImg by remember { mutableStateOf(cat.imageUrl ?: "") }
        AlertDialog(
            onDismissRequest = { editingCat = null },
            title = { Text("Edit Category") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = editName, onValueChange = { editName = it }, label = { Text("Name") })
                    OutlinedTextField(value = editDesc, onValueChange = { editDesc = it }, label = { Text("Description") })
                    OutlinedTextField(value = editImg, onValueChange = { editImg = it }, label = { Text("Image URL") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.saveCategory(adminAccess, cat.id, editName, editDesc.ifBlank { null }, editImg.ifBlank { null }, cat.status)
                    editingCat = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editingCat = null }) { Text("Cancel") } }
        )
    }
}

@Composable
fun AdminLikesTab(
    viewModel: AdminMonetizationViewModel,
    adminAccess: AdminAccessStatus,
    snap: AdminDashboardSnapshot?
) {
    var search by remember { mutableStateOf("") }
    var scopeFilter by remember { mutableStateOf("all") }

    val allLikes = snap?.likes.orEmpty()
    val videoLikeSum = snap?.videos.orEmpty().sumOf { it.likesCount }
    val postLikeSum = snap?.posts.orEmpty().sumOf { it.likesCount }
    val filtered = remember(allLikes, search, scopeFilter) {
        val byScope = when (scopeFilter) {
            "video" -> allLikes.filter { it.targetType == "video" }
            "post" -> allLikes.filter { it.targetType == "post" }
            else -> allLikes
        }
        val q = search.trim().lowercase()
        if (q.isEmpty()) byScope else byScope.filter {
            it.like.userId.lowercase().contains(q) || it.targetTitle.lowercase().contains(q) || it.targetId.lowercase().contains(q)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_likes_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Like Integrity & Anti-Fake Moderation", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    Text("Total Likes: ${videoLikeSum + postLikeSum} • Video Likes: $videoLikeSum • Post Likes: $postLikeSum")
                    Text("Recent Verified Reactions Inspected: ${allLikes.size}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text("Filter User Like History (UID / Video / Post Title)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("all" to "All Likes", "video" to "Video Likes", "post" to "Post Likes").forEach { (k, l) ->
                    FilterChip(selected = scopeFilter == k, onClick = { scopeFilter = k }, label = { Text(l) })
                }
            }
        }
        if (filtered.isEmpty()) {
            item { Text("No individual like records match filter.", style = MaterialTheme.typography.bodySmall) }
        }
        items(filtered, key = { "${it.targetType}_${it.targetId}_${it.like.userId}" }) { entry ->
            Card {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${entry.targetType.uppercase()}: ${entry.targetTitle}", style = MaterialTheme.typography.titleSmall)
                        Text("User UID: ${entry.like.userId} • ${entry.like.reaction.uppercase()} • ${formatRelativeTime(entry.like.createdAt)}", style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedButton(
                        onClick = { viewModel.removeSuspiciousLike(adminAccess, entry.targetType, entry.targetId, entry.like.userId) },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) { Text("Remove Fake Like") }
                }
            }
        }
    }
}
