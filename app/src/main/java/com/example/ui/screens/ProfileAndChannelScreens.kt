package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MonetizationOn
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.control.ThemeMode
import com.example.data.model.AdminAccessStatus
import com.example.ui.components.ThemeModeSelectorCard
import com.example.data.model.CreatorChannel
import com.example.data.model.FaqItem
import com.example.data.model.PlatformSetting
import com.example.data.model.UserProfile
import com.example.data.model.Video
import com.example.ui.components.ConfirmDeleteVideoDialog
import com.example.ui.components.CreatorAvatar
import com.example.ui.components.EditVideoDetailsDialog
import com.example.ui.components.ReportDialog
import com.example.ui.components.VideoCard
import com.example.ui.components.VideoOptionsBottomSheet
import com.example.ui.components.View1onSubTopBar
import com.example.ui.components.shareVideoLink

@Composable
fun ProfileScreen(
    profile: UserProfile?,
    channel: CreatorChannel?,
    myVideos: List<Video>,
    savedVideos: List<Video>,
    adminAccess: AdminAccessStatus,
    onOpenChannel: (String) -> Unit,
    onOpenEditProfile: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMonetization: () -> Unit,
    onOpenAdminPanel: (Int) -> Unit,
    onVideoClick: (String) -> Unit,
    onSignOut: () -> Unit,
    onOpenCreateChannel: () -> Unit = {},
    onOpenEditChannel: () -> Unit = onOpenEditProfile,
    savedVideoIds: List<String> = emptyList(),
    onSaveVideo: ((String) -> Unit)? = null,
    onEditVideoDetails: ((Video, String, String, String, String) -> Unit)? = null,
    onDeleteVideo: ((Video) -> Unit)? = null,
    onReportVideo: ((Video, String, String) -> Unit)? = null
) {
    val context = LocalContext.current
    var activeSheetVideo by remember { mutableStateOf<Video?>(null) }
    var editTargetVideo by remember { mutableStateOf<Video?>(null) }
    var deleteTargetVideo by remember { mutableStateOf<Video?>(null) }
    var reportTargetVideo by remember { mutableStateOf<Video?>(null) }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CreatorAvatar(
                            avatarUrl = channel?.resolvedProfilePhoto ?: profile?.photoUrl,
                            name = channel?.channelName?.ifBlank { null }
                                ?: profile?.displayName
                                ?: "VIEW1ON User",
                            size = 64.dp
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = profile?.displayName ?: "VIEW1ON User",
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = channel?.resolvedUsername ?: "@${profile?.username ?: "creator"}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (channel != null) {
                                Text(
                                    text = "${channel.channelName} • ${channel.category}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (!profile?.bio.isNullOrBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = profile?.bio ?: "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    if (channel == null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onOpenCreateChannel,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("create_channel_button")
                            ) {
                                Icon(Icons.Rounded.AddCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Create Channel")
                            }
                            OutlinedButton(
                                onClick = onOpenEditProfile,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("edit_profile_button")
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Edit Profile")
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { onOpenChannel(channel.resolvedOwnerUid.ifBlank { profile?.userId ?: "" }) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("open_channel_button")
                            ) {
                                Icon(Icons.Rounded.Person, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("View Channel")
                            }
                            OutlinedButton(
                                onClick = onOpenEditChannel,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("edit_channel_button")
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Edit Channel")
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onOpenEditProfile,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("edit_profile_button")
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Edit Profile")
                        }
                    }
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(16.dp)) {
                Column {
                    ListItem(
                        headlineContent = { Text("Creator Partner & Earnings") },
                        supportingContent = { Text("Eligibility, watch views & earnings status") },
                        leadingContent = {
                            Icon(Icons.Rounded.MonetizationOn, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                        },
                        modifier = Modifier
                            .clickable(onClick = onOpenMonetization)
                            .testTag("monetization_button")
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    if (adminAccess.hasAnyPanelAccess) {
                        ListItem(
                            headlineContent = {
                                Text(
                                    when {
                                        adminAccess.isMainOwner -> "Main Owner Control Panel"
                                        adminAccess.hasPendingInvitation -> "Admin Invitation Pending"
                                        else -> "VIEW1ON Admin Panel"
                                    }
                                )
                            },
                            supportingContent = {
                                Text(
                                    when {
                                        adminAccess.isMainOwner -> "Manage admins, permissions, devices & platform security"
                                        adminAccess.hasPendingInvitation -> "Open to review and accept your admin invitation"
                                        else -> "Assigned permissions: ${adminAccess.permissions.size}"
                                    }
                                )
                            },
                            leadingContent = {
                                Icon(Icons.Rounded.AdminPanelSettings, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            },
                            modifier = Modifier
                                .clickable { onOpenAdminPanel(0) }
                                .testTag("admin_button")
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    }

                    ListItem(
                        headlineContent = { Text("Settings") },
                        supportingContent = { Text("Appearance, playback & account deletion") },
                        leadingContent = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                        modifier = Modifier
                            .clickable(onClick = onOpenSettings)
                            .testTag("settings_button")
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    ListItem(
                        headlineContent = { Text("Sign Out", color = MaterialTheme.colorScheme.error) },
                        leadingContent = {
                            Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        },
                        modifier = Modifier
                            .clickable(onClick = onSignOut)
                            .testTag("logout_button")
                    )
                }
            }
        }

        if (savedVideos.isNotEmpty()) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Bookmark, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Saved Videos (${savedVideos.size})", style = MaterialTheme.typography.titleMedium)
                }
            }
            items(savedVideos.take(5), key = { "saved_${it.id}" }) { video ->
                VideoCard(
                    video = video,
                    onClick = { onVideoClick(video.id) },
                    onCreatorClick = { onOpenChannel(video.ownerUid) },
                    onMoreClick = {
                        if (onSaveVideo != null || onDeleteVideo != null) {
                            activeSheetVideo = video
                        } else {
                            shareVideoLink(context, video.id, video.title)
                        }
                    }
                )
            }
        }

        item {
            Text("My Uploaded Videos (${myVideos.size})", style = MaterialTheme.typography.titleMedium)
        }

        if (myVideos.isEmpty()) {
            item {
                Text(
                    "You haven't uploaded any videos yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(myVideos, key = { "mine_${it.id}" }) { video ->
                VideoCard(
                    video = video,
                    onClick = { onVideoClick(video.id) },
                    onCreatorClick = { onOpenChannel(video.ownerUid) },
                    onMoreClick = {
                        if (onEditVideoDetails != null || onDeleteVideo != null || onSaveVideo != null) {
                            activeSheetVideo = video
                        } else {
                            shareVideoLink(context, video.id, video.title)
                        }
                    }
                )
            }
        }
    }

    activeSheetVideo?.let { video ->
        val isOwner = video.ownerUid == (profile?.userId ?: channel?.resolvedOwnerUid)
        VideoOptionsBottomSheet(
            video = video,
            isSaved = savedVideoIds.contains(video.id),
            isOwner = isOwner && onDeleteVideo != null,
            onDismiss = { activeSheetVideo = null },
            onSaveClick = { onSaveVideo?.invoke(video.id) },
            onShareClick = { shareVideoLink(context, video.id, video.title) },
            onReportClick = { reportTargetVideo = video },
            onDeleteClick = { deleteTargetVideo = video },
            onEditClick = if (isOwner && onEditVideoDetails != null) {
                { editTargetVideo = video }
            } else {
                null
            }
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
                onDeleteVideo?.invoke(video)
                deleteTargetVideo = null
            }
        )
    }

    reportTargetVideo?.let { video ->
        ReportDialog(
            targetLabel = "Video",
            onDismiss = { reportTargetVideo = null },
            onSubmit = { reason, details ->
                onReportVideo?.invoke(video, reason, details)
                reportTargetVideo = null
            }
        )
    }
}

@Composable
fun EditProfileScreen(
    profile: UserProfile?,
    channel: CreatorChannel?,
    onBack: () -> Unit,
    onSave: (
        displayName: String,
        username: String,
        bio: String,
        channelName: String,
        handle: String,
        channelDescription: String
    ) -> Unit
) {
    var displayName by remember(profile) { mutableStateOf(profile?.displayName ?: "") }
    var username by remember(profile) { mutableStateOf(profile?.username ?: "") }
    var bio by remember(profile) { mutableStateOf(profile?.bio ?: "") }
    var channelName by remember(channel) { mutableStateOf(channel?.channelName ?: "") }
    var handle by remember(channel) { mutableStateOf(channel?.handle ?: "") }
    var channelDesc by remember(channel) { mutableStateOf(channel?.description ?: "") }
    var validationError by remember { mutableStateOf<String?>(null) }

    val hasChannel = channel != null
    Scaffold(
        topBar = {
            View1onSubTopBar(
                if (hasChannel) "Edit Profile & Channel" else "Edit Profile",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Personal Profile", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = displayName,
                onValueChange = { displayName = it },
                label = { Text("Display Name") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_profile_display_name")
            )
            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text("Username") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_profile_username")
            )
            OutlinedTextField(
                value = bio,
                onValueChange = { bio = it },
                label = { Text("Bio") },
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            if (hasChannel) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Text("Creator Channel (1 per Account)", style = MaterialTheme.typography.titleMedium)

                OutlinedTextField(
                    value = channelName,
                    onValueChange = { channelName = it },
                    label = { Text("Channel Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = handle,
                    onValueChange = { handle = it },
                    label = { Text("Channel Handle") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = channelDesc,
                    onValueChange = { channelDesc = it },
                    label = { Text("Channel Description") },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Text(
                    text = "You can create a Creator Channel anytime from your Profile tab.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (validationError != null) {
                Text(
                    text = validationError ?: "",
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("edit_profile_validation_error")
                )
            }

            Button(
                onClick = {
                    val trimmedName = displayName.trim()
                    val trimmedUsername = username.trim()
                    val trimmedChannelName = channelName.trim()
                    val trimmedHandle = handle.trim()
                    if (trimmedName.isBlank() || trimmedUsername.length < 2) {
                        validationError = "Display name and username (at least 2 characters) are required."
                    } else if (hasChannel && (trimmedChannelName.isBlank() || trimmedHandle.length < 2)) {
                        validationError = "Channel name and handle are required."
                    } else {
                        validationError = null
                        onSave(trimmedName, trimmedUsername, bio.trim(), trimmedChannelName, trimmedHandle, channelDesc.trim())
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("save_profile_button")
            ) {
                Text("Save Changes")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    email: String?,
    darkThemeEnabled: Boolean,
    onToggleDarkTheme: (Boolean) -> Unit,
    onBack: () -> Unit,
    onSignOut: () -> Unit,
    platformSetting: PlatformSetting = PlatformSetting(),
    faqs: List<FaqItem> = emptyList(),
    onSubmitSupportTicket: (subject: String, message: String, onSuccess: () -> Unit) -> Unit = { _, _, _ -> },
    onSubmitCategorizedTicket: ((category: String, subject: String, message: String, onSuccess: () -> Unit) -> Unit)? = null,
    isEmailVerified: Boolean = true,
    enrolledMfaFactors: Int = 0,
    onSendVerificationEmail: (onResult: (String) -> Unit) -> Unit = {},
    onRefreshVerificationStatus: (onResult: (Boolean) -> Unit) -> Unit = {},
    onSendPasswordResetEmail: (onResult: (String) -> Unit) -> Unit = {},
    onRevokeAllSessions: (onResult: (String) -> Unit) -> Unit = {},
    onConfirmDeleteAccount: (onError: (String) -> Unit) -> Unit,
    themeMode: ThemeMode = if (darkThemeEnabled) ThemeMode.DARK else ThemeMode.LIGHT,
    onSelectThemeMode: ((ThemeMode) -> Unit)? = null,
    controlCardContent: (@Composable () -> Unit)? = null
) {
    var showDeleteDialog by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf<String?>(null) }
    var ticketCategory by remember { mutableStateOf("support") }
    var supportSubject by remember { mutableStateOf("") }
    var supportMessage by remember { mutableStateOf("") }
    var supportSentMessage by remember { mutableStateOf<String?>(null) }
    var securityStatusMessage by remember { mutableStateOf<String?>(null) }
    var verifiedState by remember(isEmailVerified) { mutableStateOf(isEmailVerified) }
    var showPolicyDialog by remember { mutableStateOf<Pair<String, String>?>(null) }

    Scaffold(
        topBar = { View1onSubTopBar("Settings", onBack = onBack) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Account", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = email ?: "VIEW1ON Account",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "${platformSetting.appName.ifBlank { "VIEW1ON" }} Android v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE}) • ${BuildConfig.APPLICATION_ID}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Card {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Account Security", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Email Verification: ${if (verifiedState) "Verified" else "Pending"} • MFA Factors: $enrolledMfaFactors enrolled",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (verifiedState) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    )
                    if (!verifiedState) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    onSendVerificationEmail { msg -> securityStatusMessage = msg }
                                },
                                modifier = Modifier.weight(1f).testTag("send_verification_email_button")
                            ) { Text("Verify Email") }
                            OutlinedButton(
                                onClick = {
                                    onRefreshVerificationStatus { refreshed ->
                                        verifiedState = refreshed
                                        securityStatusMessage = if (refreshed) "Email verified!" else "Email still awaiting verification."
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Refresh Status") }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                onSendPasswordResetEmail { msg -> securityStatusMessage = msg }
                            },
                            modifier = Modifier.weight(1f).testTag("settings_password_reset_button")
                        ) { Text("Reset Password") }
                        OutlinedButton(
                            onClick = {
                                onRevokeAllSessions { msg -> securityStatusMessage = msg }
                            },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.weight(1f).testTag("revoke_all_sessions_button")
                        ) { Text("Revoke All Devices") }
                    }
                    if (!securityStatusMessage.isNullOrBlank()) {
                        Text(
                            text = securityStatusMessage ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (onSelectThemeMode != null) {
                ThemeModeSelectorCard(
                    themeMode = themeMode,
                    onSelectThemeMode = onSelectThemeMode
                )
            } else {
                Card {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Dark Appearance", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Switch between YouTube-inspired Light and Dark themes",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = darkThemeEnabled,
                            onCheckedChange = onToggleDarkTheme
                        )
                    }
                }
            }

            controlCardContent?.invoke()

            Card {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Help Center & Legal", style = MaterialTheme.typography.titleMedium)
                    if (!platformSetting.contactEmail.isNullOrBlank()) {
                        Text(
                            "Official Contact: ${platformSetting.contactEmail}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                showPolicyDialog = "Privacy Policy" to (platformSetting.privacyPolicyText
                                    ?: "VIEW1ON processes only authenticated account, video, and real engagement records in Cloud Firestore under zero-trust security rules.")
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Privacy Policy") }
                        OutlinedButton(
                            onClick = {
                                showPolicyDialog = "Terms & Conditions" to (platformSetting.termsConditionsText
                                    ?: "Creators must upload original or licensed content. Artificial views, bots, spam comments, and impersonation are strictly prohibited.")
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Terms") }
                    }
                    if (faqs.isNotEmpty()) {
                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        Text("Frequently Asked Questions (${faqs.size})", style = MaterialTheme.typography.titleSmall)
                        faqs.take(8).forEach { faq ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Q: ${faq.question}", style = MaterialTheme.typography.bodyMedium)
                                Text(faq.answer, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            Card {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Contact VIEW1ON Support", style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(
                            "support" to "Support",
                            "complaint" to "Complaint",
                            "feedback" to "Feedback",
                            "bug_report" to "Bug",
                            "contact" to "Contact"
                        ).forEach { (key, label) ->
                            FilterChip(
                                selected = ticketCategory == key,
                                onClick = { ticketCategory = key },
                                label = { Text(label) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = supportSubject,
                        onValueChange = { supportSubject = it; supportSentMessage = null },
                        label = { Text("Subject") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = supportMessage,
                        onValueChange = { supportMessage = it; supportSentMessage = null },
                        label = { Text("Describe your issue, feedback, or bug") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (supportSentMessage != null) {
                        Text(
                            text = supportSentMessage ?: "",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Button(
                        onClick = {
                            if (supportSubject.trim().length >= 2 && supportMessage.trim().length >= 2) {
                                val done = {
                                    supportSubject = ""
                                    supportMessage = ""
                                    supportSentMessage = "Ticket sent to VIEW1ON Support team ($ticketCategory)."
                                }
                                if (onSubmitCategorizedTicket != null) {
                                    onSubmitCategorizedTicket(ticketCategory, supportSubject, supportMessage, done)
                                } else {
                                    onSubmitSupportTicket(supportSubject, supportMessage, done)
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Submit Support Ticket")
                    }
                }
            }

            if (deleteError != null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = deleteError ?: "",
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            OutlinedButton(
                onClick = onSignOut,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Sign Out")
            }

            Button(
                onClick = { showDeleteDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("delete_account_button")
            ) {
                Icon(Icons.Filled.DeleteForever, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Delete Account")
            }
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete VIEW1ON Account?") },
            text = {
                Text("This permanently deletes your profile, Creator Channel, uploaded videos, subscriptions, notifications, and authentication account.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteDialog = false
                        onConfirmDeleteAccount { err -> deleteError = err }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_delete_account_button")
                ) {
                    Text("Delete Permanently")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    showPolicyDialog?.let { (policyTitle, policyBody) ->
        AlertDialog(
            onDismissRequest = { showPolicyDialog = null },
            title = { Text(policyTitle) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(policyBody, style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = {
                TextButton(onClick = { showPolicyDialog = null }) { Text("Close") }
            }
        )
    }
}
