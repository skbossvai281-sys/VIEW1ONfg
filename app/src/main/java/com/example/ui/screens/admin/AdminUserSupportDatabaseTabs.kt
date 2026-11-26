package com.example.ui.screens.admin

import android.content.Intent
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
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AdminAccessStatus
import com.example.data.model.FaqItem
import com.example.data.model.PlatformSetting
import com.example.data.model.UserProfile
import com.example.data.repository.AdminDashboardSnapshot
import com.example.data.repository.AdminSecurityRepository
import com.example.ui.components.CreatorAvatar
import com.example.ui.components.formatRelativeTime
import com.example.ui.viewmodel.AdminMonetizationViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminUsersTab(
    viewModel: AdminMonetizationViewModel,
    adminAccess: AdminAccessStatus,
    snap: AdminDashboardSnapshot?
) {
    val ownerUid = snap?.ownerConfig?.ownerUid
    var search by remember { mutableStateOf("") }
    var editingUser by remember { mutableStateOf<UserProfile?>(null) }
    var inspectingUser by remember { mutableStateOf<UserProfile?>(null) }

    val users = snap?.users.orEmpty()
    val channelsByUid = remember(snap?.channels) { snap?.channels.orEmpty().associateBy { it.ownerUid } }
    val videos = snap?.videos.orEmpty()

    val filtered = remember(users, search) {
        val q = search.trim().lowercase()
        if (q.isEmpty()) users else users.filter { u ->
            u.displayName.lowercase().contains(q) ||
                u.username.lowercase().contains(q) ||
                (u.email?.lowercase()?.contains(q) == true) ||
                (u.phone?.lowercase()?.contains(q) == true) ||
                u.userId.lowercase().contains(q)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_users_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("User Management (${filtered.size}/${users.size})", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text("Search users (name, email, phone, UID)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("admin_user_search_input")
            )
        }

        items(filtered, key = { it.userId }) { user ->
            val isOwnerAccount = user.userId == ownerUid ||
                user.userId == AdminSecurityRepository.MAIN_OWNER_UID ||
                user.email.equals(AdminSecurityRepository.MAIN_OWNER_EMAIL, ignoreCase = true)
            val ch = channelsByUid[user.userId]
            val userVidCount = videos.count { it.ownerUid == user.userId }

            Card(shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CreatorAvatar(user.photoUrl, user.displayName, 44.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${user.displayName} (@${user.username})", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                            Text("Email: ${user.email ?: "N/A"} • Phone: ${user.phone ?: "N/A"}", style = MaterialTheme.typography.bodySmall)
                            Text("ID: ${user.userId} • Role: ${user.role} • Registered: ${formatRelativeTime(user.createdAt)}", style = MaterialTheme.typography.labelSmall)
                            Text("Videos: $userVidCount • Followers: ${ch?.subscriberCount ?: 0L} • Status: ${user.accountStatus.uppercase()}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(onClick = { inspectingUser = user }) {
                            Icon(Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("History & Profile")
                        }
                        if (isOwnerAccount) {
                            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(8.dp)) {
                                Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Owner Protected", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        } else {
                            OutlinedButton(onClick = { editingUser = user }) {
                                Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Edit")
                            }
                            val nextBlock = if (user.accountStatus == "blocked") "active" else "blocked"
                            OutlinedButton(onClick = { viewModel.setUserAccountStatus(adminAccess, user.userId, nextBlock) }) {
                                Icon(Icons.Filled.Block, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (user.accountStatus == "blocked") "Unblock" else "Block")
                            }
                            val nextSusp = if (user.accountStatus == "suspended") "active" else "suspended"
                            OutlinedButton(onClick = { viewModel.setUserAccountStatus(adminAccess, user.userId, nextSusp) }) {
                                Text(if (user.accountStatus == "suspended") "Activate" else "Suspend")
                            }
                            OutlinedButton(
                                onClick = { viewModel.deleteUserAsAdmin(adminAccess, user.userId) },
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
    }

    editingUser?.let { u ->
        var name by remember { mutableStateOf(u.displayName) }
        var handle by remember { mutableStateOf(u.username) }
        var phone by remember { mutableStateOf(u.phone ?: "") }
        var bio by remember { mutableStateOf(u.bio ?: "") }
        var status by remember { mutableStateOf(u.accountStatus) }
        AlertDialog(
            onDismissRequest = { editingUser = null },
            title = { Text("Edit User: ${u.displayName}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Display Name") })
                    OutlinedTextField(value = handle, onValueChange = { handle = it }, label = { Text("Username") })
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone Number") })
                    OutlinedTextField(value = bio, onValueChange = { bio = it }, label = { Text("Bio") }, maxLines = 3)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("active", "suspended", "blocked").forEach { st ->
                            FilterChip(selected = status == st, onClick = { status = st }, label = { Text(st.uppercase()) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.updateUserAsAdmin(adminAccess, u.userId, name, handle, phone.ifBlank { null }, bio.ifBlank { null }, status)
                    editingUser = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editingUser = null }) { Text("Cancel") } }
        )
    }

    inspectingUser?.let { u ->
        val userVideos = snap?.videos.orEmpty().filter { it.ownerUid == u.userId }
        val userComments = snap?.comments.orEmpty().filter { it.comment.authorUid == u.userId }
        val userLikes = snap?.likes.orEmpty().filter { it.like.userId == u.userId }
        val userReports = snap?.reports.orEmpty().filter { it.reporterUid == u.userId }
        val userLogins = snap?.loginHistory.orEmpty().filter { it.adminUid == u.userId }
        val ch = channelsByUid[u.userId]
        AlertDialog(
            onDismissRequest = { inspectingUser = null },
            title = { Text("User Profile & Activity History") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Name: ${u.displayName} (@${u.username})", style = MaterialTheme.typography.titleSmall)
                    Text("UID: ${u.userId}", style = MaterialTheme.typography.bodySmall)
                    Text("Email: ${u.email ?: "N/A"} • Phone: ${u.phone ?: "N/A"}", style = MaterialTheme.typography.bodySmall)
                    Text("Role: ${u.role} • Status: ${u.accountStatus}", style = MaterialTheme.typography.bodySmall)
                    Text("Followers: ${ch?.subscriberCount ?: 0L} • Saved Videos: ${u.savedVideoIds.size} • Total Views: ${ch?.totalViews ?: 0L}", style = MaterialTheme.typography.bodySmall)
                    HorizontalDivider()
                    Text("Activity History (Logins: ${userLogins.size}, Reports Filed: ${userReports.size}, Searches: ${u.recentSearches.size})", style = MaterialTheme.typography.titleSmall)
                    if (u.recentSearches.isNotEmpty()) {
                        Text("Recent searches: ${u.recentSearches.take(5).joinToString()}", style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider()
                    Text("Video History (${userVideos.size})", style = MaterialTheme.typography.titleSmall)
                    userVideos.take(5).forEach { v ->
                        Text("• ${v.title} (${v.viewsCount} views, ${v.likesCount} likes)", style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider()
                    Text("Comment History (${userComments.size})", style = MaterialTheme.typography.titleSmall)
                    userComments.take(5).forEach { c ->
                        Text("• \"${c.comment.text}\" on ${c.videoTitle}", style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider()
                    Text("Like History (${userLikes.size} sampled)", style = MaterialTheme.typography.titleSmall)
                    userLikes.take(5).forEach { l ->
                        Text("• ${l.like.reaction.uppercase()} on ${l.targetTitle}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { inspectingUser = null }) { Text("Close") } }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminSupportTab(
    viewModel: AdminMonetizationViewModel,
    adminAccess: AdminAccessStatus,
    snap: AdminDashboardSnapshot?
) {
    var replyDrafts by remember { mutableStateOf(mapOf<String, String>()) }
    var catFilter by remember { mutableStateOf("all") }

    var faqQ by remember { mutableStateOf("") }
    var faqA by remember { mutableStateOf("") }
    var faqCat by remember { mutableStateOf("General") }
    var editingFaq by remember { mutableStateOf<FaqItem?>(null) }

    val tickets = snap?.supportTickets.orEmpty()
    val filteredTickets = remember(tickets, catFilter) {
        if (catFilter == "all") tickets else tickets.filter { it.ticketCategory == catFilter }
    }
    val faqs = snap?.faqs.orEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_support_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("Support, Complaints & Feedback (${filteredTickets.size})", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("all" to "All", "support" to "Support", "complaint" to "Complaints", "contact" to "Contact", "feedback" to "Feedback", "bug_report" to "Bugs")
                    .forEach { (k, l) ->
                        FilterChip(selected = catFilter == k, onClick = { catFilter = k }, label = { Text(l) })
                    }
            }
        }
        if (filteredTickets.isEmpty()) {
            item { Text("No support messages matching filter.", style = MaterialTheme.typography.bodySmall) }
        }
        items(filteredTickets, key = { it.id }) { ticket ->
            val draft = replyDrafts[ticket.id] ?: ticket.adminReply.orEmpty()
            Card {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("[${ticket.ticketCategory.uppercase()}] ${ticket.subject} (${ticket.status.uppercase()})", style = MaterialTheme.typography.titleSmall)
                    Text("From: ${ticket.userName} (${ticket.userId})", style = MaterialTheme.typography.labelSmall)
                    Text(ticket.message, style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { replyDrafts = replyDrafts + (ticket.id to it) },
                        label = { Text("Admin Reply") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { viewModel.replySupportTicket(adminAccess, ticket.id, "resolved", draft) }) {
                            Text("Resolve")
                        }
                        OutlinedButton(onClick = { viewModel.replySupportTicket(adminAccess, ticket.id, "in_progress", draft) }) {
                            Text("In Progress")
                        }
                        OutlinedButton(onClick = { viewModel.replySupportTicket(adminAccess, ticket.id, "closed", draft) }) {
                            Text("Close")
                        }
                    }
                }
            }
        }

        item {
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            Card(shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Help Center & FAQ Management (${faqs.size})", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    OutlinedTextField(value = faqQ, onValueChange = { faqQ = it }, label = { Text("FAQ Question *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = faqA, onValueChange = { faqA = it }, label = { Text("FAQ Answer *") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = faqCat, onValueChange = { faqCat = it }, label = { Text("Help Category") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = {
                            if (faqQ.trim().length >= 2 && faqA.trim().length >= 2) {
                                viewModel.saveFaq(adminAccess, null, faqQ, faqA, faqCat)
                                faqQ = ""; faqA = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Add FAQ Entry") }
                }
            }
        }

        items(faqs, key = { "faq_${it.id}" }) { faq ->
            Card {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Q: ${faq.question} (${faq.category})", style = MaterialTheme.typography.titleSmall)
                    Text(faq.answer, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { editingFaq = faq }) { Text("Edit") }
                        OutlinedButton(
                            onClick = { viewModel.deleteFaq(adminAccess, faq.id) },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) { Text("Delete") }
                    }
                }
            }
        }
    }

    editingFaq?.let { f ->
        var q by remember { mutableStateOf(f.question) }
        var a by remember { mutableStateOf(f.answer) }
        var c by remember { mutableStateOf(f.category) }
        AlertDialog(
            onDismissRequest = { editingFaq = null },
            title = { Text("Edit FAQ") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = q, onValueChange = { q = it }, label = { Text("Question") })
                    OutlinedTextField(value = a, onValueChange = { a = it }, label = { Text("Answer") }, maxLines = 4)
                    OutlinedTextField(value = c, onValueChange = { c = it }, label = { Text("Category") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.saveFaq(adminAccess, f.id, q, a, c, f.status)
                    editingFaq = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editingFaq = null }) { Text("Cancel") } }
        )
    }
}

@Composable
fun AdminDatabaseTab(
    viewModel: AdminMonetizationViewModel,
    adminAccess: AdminAccessStatus,
    platformSetting: PlatformSetting,
    snap: AdminDashboardSnapshot?
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var exportedJson by remember { mutableStateOf("") }
    var restoreJsonInput by remember { mutableStateOf("") }
    val summary = snap?.analyticsSummary

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_database_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Database Engine: Cloud Firestore + Firebase RTDB", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    Text(
                        "VIEW1ON Android uses Cloud Firestore & Firebase Realtime Database with zero-trust Security Rules (replacing legacy MongoDB clusters) for multi-device synchronization.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Database Statistics (All Collections)", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    Text("• User Database (users): ${summary?.totalUsers ?: 0} documents")
                    Text("• Creator Channel Database (creatorChannels): ${summary?.totalChannels ?: 0} documents")
                    Text("• Video Database (videos): ${summary?.totalVideos ?: 0} documents")
                    Text("• Post Database (posts): ${summary?.totalPosts ?: 0} documents")
                    Text("• Comment Database (comments): ${snap?.comments?.size ?: 0} loaded | aggregate: ${summary?.totalComments ?: 0L}")
                    Text("• Like Database (likes): ${snap?.likes?.size ?: 0} sampled | aggregate: ${summary?.totalLikes ?: 0L}")
                    Text("• Report Database (reports): ${snap?.reports?.size ?: 0} | categories: ${snap?.categories?.size ?: 0}")
                    Text("• Support & FAQ Database: ${snap?.supportTickets?.size ?: 0} tickets | ${snap?.faqs?.size ?: 0} FAQs")
                    Text("• Notification Campaigns: ${snap?.notificationCampaigns?.size ?: 0}")
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("JSON Backup Export", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    Button(
                        onClick = { exportedJson = viewModel.buildBackupJson(platformSetting) },
                        modifier = Modifier.fillMaxWidth().testTag("generate_json_backup_button")
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Generate JSON Backup Snapshot")
                    }
                    if (exportedJson.isNotBlank()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { clipboard.setText(AnnotatedString(exportedJson)) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Copy JSON")
                            }
                            OutlinedButton(
                                onClick = {
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/json"
                                        putExtra(Intent.EXTRA_SUBJECT, "VIEW1ON Firestore Backup")
                                        putExtra(Intent.EXTRA_TEXT, exportedJson)
                                    }
                                    context.startActivity(Intent.createChooser(sendIntent, "Export VIEW1ON Backup"))
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Share JSON")
                            }
                        }
                        OutlinedTextField(
                            value = exportedJson.take(1500),
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Backup Preview (${exportedJson.length} chars)") },
                            maxLines = 6,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (adminAccess.isMainOwner) {
                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        Text("Step-Up Verified Cloud Backup", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                        Text(
                            "Creates an integrity-hashed recovery snapshot in Cloud Firestore (requires Main Owner sign-in within 5 minutes).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = { viewModel.createVerifiedServerBackup(adminAccess) },
                            modifier = Modifier.fillMaxWidth().testTag("trigger_server_backup_button")
                        ) {
                            Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Create Verified Server Snapshot")
                        }
                    }
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Restore Backup from JSON", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    OutlinedTextField(
                        value = restoreJsonInput,
                        onValueChange = { restoreJsonInput = it },
                        label = { Text("Paste VIEW1ON Backup JSON") },
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            if (restoreJsonInput.isNotBlank()) {
                                viewModel.restoreFromBackupJson(adminAccess, restoreJsonInput)
                            }
                        },
                        enabled = restoreJsonInput.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Restore Categories, FAQs & Settings")
                    }
                }
            }
        }
    }
}
