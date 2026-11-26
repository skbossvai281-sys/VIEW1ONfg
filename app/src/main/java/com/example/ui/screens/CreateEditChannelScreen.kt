package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.CategoryItem
import com.example.data.model.CreatorChannel
import com.example.data.remote.unwrapFirestoreMessage
import com.example.data.repository.UserChannelRepository
import com.example.ui.components.CreatorAvatar
import com.example.ui.components.View1onSubTopBar
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateEditChannelScreen(
    existingChannel: CreatorChannel?,
    isEditMode: Boolean,
    dynamicCategories: List<CategoryItem> = emptyList(),
    isCloudinaryConfigured: Boolean,
    onUploadImage: suspend (Uri, (Float) -> Unit) -> Result<String>,
    onCheckUsernameAvailable: suspend (String) -> Boolean,
    onSubmitChannel: suspend (
        channelName: String,
        username: String,
        profilePhoto: String?,
        coverPhoto: String?,
        description: String,
        category: String
    ) -> Result<CreatorChannel>,
    onBack: () -> Unit,
    onCompleted: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var channelName by remember(existingChannel) {
        mutableStateOf(existingChannel?.channelName ?: "")
    }
    var usernameInput by remember(existingChannel) {
        mutableStateOf(
            existingChannel?.resolvedUsername?.removePrefix("@") ?: ""
        )
    }
    var profilePhotoUrl by remember(existingChannel) {
        mutableStateOf(existingChannel?.resolvedProfilePhoto ?: "")
    }
    var coverPhotoUrl by remember(existingChannel) {
        mutableStateOf(existingChannel?.resolvedCoverPhoto ?: "")
    }
    var description by remember(existingChannel) {
        mutableStateOf(existingChannel?.description ?: "")
    }
    var selectedCategory by remember(existingChannel) {
        mutableStateOf(existingChannel?.category?.ifBlank { "Entertainment" } ?: "Entertainment")
    }

    var isUploadingProfile by remember { mutableStateOf(false) }
    var isUploadingCover by remember { mutableStateOf(false) }
    var uploadProgress by remember { mutableFloatStateOf(0f) }
    var showDirectUrlInputs by remember { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val normalizedHandle = remember(usernameInput) {
        UserChannelRepository.normalizeHandleKey(usernameInput)
    }
    var isCheckingHandle by remember { mutableStateOf(false) }
    var isHandleAvailable by remember { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(normalizedHandle) {
        if (!UserChannelRepository.isValidHandleKey(normalizedHandle)) {
            isHandleAvailable = null
            isCheckingHandle = false
            return@LaunchedEffect
        }
        isCheckingHandle = true
        delay(350L)
        isHandleAvailable = runCatching { onCheckUsernameAvailable(normalizedHandle) }.getOrNull()
        isCheckingHandle = false
    }

    val profilePhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (!isCloudinaryConfigured) {
            errorMessage = "Cloudinary preset not configured. Paste a direct HTTPS photo URL below or configure Secrets."
            showDirectUrlInputs = true
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            isUploadingProfile = true
            uploadProgress = 0f
            errorMessage = null
            onUploadImage(uri) { progress -> uploadProgress = progress }
                .onSuccess { secureUrl -> profilePhotoUrl = secureUrl }
                .onFailure { err -> errorMessage = err.unwrapFirestoreMessage("Profile photo upload failed.") }
            isUploadingProfile = false
        }
    }

    val coverPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (!isCloudinaryConfigured) {
            errorMessage = "Cloudinary preset not configured. Paste a direct HTTPS cover URL below or configure Secrets."
            showDirectUrlInputs = true
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            isUploadingCover = true
            uploadProgress = 0f
            errorMessage = null
            onUploadImage(uri) { progress -> uploadProgress = progress }
                .onSuccess { secureUrl -> coverPhotoUrl = secureUrl }
                .onFailure { err -> errorMessage = err.unwrapFirestoreMessage("Cover banner upload failed.") }
            isUploadingCover = false
        }
    }

    val categoryOptions = remember(dynamicCategories) {
        val defaults = listOf(
            "Entertainment",
            "Tech",
            "Gaming",
            "Music",
            "Education",
            "Sports",
            "News",
            "Lifestyle"
        )
        (defaults + dynamicCategories.map { it.name.trim() })
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
    }

    Scaffold(
        topBar = {
            View1onSubTopBar(
                title = if (isEditMode) "Edit Channel" else "Create Your Channel",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        if (!isEditMode && existingChannel != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "One Channel Per Account",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "Your account already owns \"${existingChannel.channelName}\" (${existingChannel.resolvedUsername}).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = { onCompleted(existingChannel.resolvedOwnerUid) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Open My Channel")
                        }
                    }
                }
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Layered Cover Banner + Overlapping Profile Photo Preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 28.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    if (coverPhotoUrl.isNotBlank()) {
                        AsyncImage(
                            model = coverPhotoUrl,
                            contentDescription = "Channel cover photo preview",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Image(
                            painter = painterResource(id = R.drawable.img_default_banner_1794845255024),
                            contentDescription = "Default channel cover",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Black.copy(alpha = 0.15f),
                                        Color.Black.copy(alpha = 0.65f)
                                    )
                                )
                            )
                    )
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (coverPhotoUrl.isNotBlank()) {
                            Surface(
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.65f)
                            ) {
                                IconButton(
                                    onClick = { coverPhotoUrl = "" },
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Remove cover photo",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color.Black.copy(alpha = 0.72f),
                            onClick = {
                                coverPhotoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier.testTag("pick_cover_photo_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AddPhotoAlternate,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (isUploadingCover) "Uploading..." else "Cover Photo",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }

                // Overlapping Profile Avatar
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 16.dp)
                        .offset(y = 28.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(84.dp)
                            .clip(CircleShape)
                            .border(3.dp, MaterialTheme.colorScheme.background, CircleShape)
                    ) {
                        CreatorAvatar(
                            avatarUrl = profilePhotoUrl.ifBlank { null },
                            name = channelName.ifBlank { "VIEW1ON" },
                            size = 84.dp
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        onClick = {
                            profilePhotoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(34.dp)
                            .border(2.dp, MaterialTheme.colorScheme.background, CircleShape)
                            .testTag("pick_profile_photo_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.PhotoCamera,
                                contentDescription = "Pick profile photo",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            if (isUploadingProfile || isUploadingCover) {
                LinearProgressIndicator(
                    progress = { uploadProgress.coerceIn(0.05f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Channel Identity",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
                TextButton(onClick = { showDirectUrlInputs = !showDirectUrlInputs }) {
                    Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (showDirectUrlInputs) "Hide URL Fields" else "Paste Photo URLs")
                }
            }

            AnimatedVisibility(visible = showDirectUrlInputs) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = profilePhotoUrl,
                        onValueChange = { profilePhotoUrl = it },
                        label = { Text("Profile Photo URL (https://)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("channel_profile_url_input")
                    )
                    OutlinedTextField(
                        value = coverPhotoUrl,
                        onValueChange = { coverPhotoUrl = it },
                        label = { Text("Cover Photo / Banner URL (https://)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("channel_cover_url_input")
                    )
                }
            }

            OutlinedTextField(
                value = channelName,
                onValueChange = { channelName = it; errorMessage = null },
                label = { Text("Channel Name") },
                placeholder = { Text("e.g. Tech Bangla Studio") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("channel_name_input")
            )

            OutlinedTextField(
                value = usernameInput,
                onValueChange = { raw ->
                    usernameInput = raw.trim().removePrefix("@").lowercase()
                    errorMessage = null
                },
                label = { Text("Unique Username (@Username)") },
                prefix = { Text("@", fontWeight = FontWeight.Bold) },
                placeholder = { Text("techbangla") },
                supportingText = {
                    when {
                        usernameInput.isBlank() -> Text("3–30 characters: letters, numbers, or underscores.")
                        !UserChannelRepository.isValidHandleKey(normalizedHandle) ->
                            Text(
                                "Use 3–30 lowercase letters, numbers, or underscores.",
                                color = MaterialTheme.colorScheme.error
                            )
                        isCheckingHandle -> Text("Checking @$normalizedHandle availability...")
                        isHandleAvailable == true ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = Color(0xFF16A34A),
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("@$normalizedHandle is available", color = Color(0xFF16A34A))
                            }
                        isHandleAvailable == false ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("@$normalizedHandle is already taken", color = MaterialTheme.colorScheme.error)
                            }
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("channel_username_input")
            )

            OutlinedTextField(
                value = description,
                onValueChange = { description = it; errorMessage = null },
                label = { Text("Channel Description") },
                placeholder = { Text("Tell viewers what your channel creates...") },
                minLines = 3,
                maxLines = 5,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("channel_description_input")
            )

            Text(
                text = "Channel Category",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                categoryOptions.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory.equals(cat, ignoreCase = true),
                        onClick = { selectedCategory = cat },
                        label = { Text(cat) },
                        modifier = Modifier.testTag("channel_category_${cat.lowercase()}")
                    )
                }
            }

            if (errorMessage != null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorMessage ?: "",
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Button(
                onClick = {
                    val cleanName = channelName.trim()
                    if (cleanName.length < 2) {
                        errorMessage = "Channel Name must be at least 2 characters."
                        return@Button
                    }
                    if (!UserChannelRepository.isValidHandleKey(normalizedHandle)) {
                        errorMessage = "Enter a valid unique username (3–30 letters, numbers, or underscores)."
                        return@Button
                    }
                    if (isHandleAvailable == false) {
                        errorMessage = "@$normalizedHandle is already taken. Choose a unique username."
                        return@Button
                    }
                    scope.launch {
                        isSubmitting = true
                        errorMessage = null
                        onSubmitChannel(
                            cleanName,
                            "@$normalizedHandle",
                            profilePhotoUrl.trim().ifBlank { null },
                            coverPhotoUrl.trim().ifBlank { null },
                            description.trim(),
                            selectedCategory
                        ).onSuccess { savedChannel ->
                            onCompleted(savedChannel.resolvedOwnerUid)
                        }.onFailure { err ->
                            errorMessage = err.unwrapFirestoreMessage("Unable to save channel.")
                        }
                        isSubmitting = false
                    }
                },
                enabled = !isSubmitting && !isUploadingProfile && !isUploadingCover,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("create_channel_submit_button")
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Text(if (isEditMode) "Save Channel Changes" else "Create Channel")
            }
        }
    }
}
