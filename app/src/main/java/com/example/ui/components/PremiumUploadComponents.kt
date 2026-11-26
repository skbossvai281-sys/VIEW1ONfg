package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.rounded.ModeComment
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.Post
import com.example.ui.theme.DarkGlassElevated
import com.example.ui.theme.DeepPurple
import com.example.ui.theme.DeepPurpleGlow
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueGlow
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.GlassCard
import com.example.ui.theme.GradientButton
import com.example.ui.theme.MonetizationGreen
import com.example.ui.theme.NeonBadge
import com.example.ui.theme.PremiumBrushes
import com.example.ui.theme.TextLightGray
import com.example.ui.theme.TextWhite
import kotlin.math.roundToInt

/**
 * Floating neon purple-blue gradient Upload button with infinite pulse halo,
 * glassmorphism outer border, and tactile press spring animation.
 */
@Composable
fun FloatingNeonUploadButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = "Upload"
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.91f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "upload_fab_press_scale"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "upload_fab_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "upload_fab_pulse_scale"
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.48f,
        targetValue = 0.14f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "upload_fab_pulse_alpha"
    )

    Box(
        modifier = modifier.scale(pressScale),
        contentAlignment = Alignment.Center
    ) {
        // Outer neon pulse aura
        Box(
            modifier = Modifier
                .size(64.dp)
                .scale(pulseScale)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(
                            DeepPurple.copy(alpha = pulseAlpha),
                            ElectricBlue.copy(alpha = pulseAlpha * 0.7f),
                            Color.Transparent
                        )
                    )
                )
        )

        // Main glassmorphism + neon gradient pill/button
        Row(
            modifier = Modifier
                .defaultMinSize(minWidth = 56.dp, minHeight = 52.dp)
                .shadow(
                    elevation = 16.dp,
                    shape = CircleShape,
                    ambientColor = DeepPurpleGlow,
                    spotColor = ElectricBlueGlow
                )
                .clip(CircleShape)
                .background(PremiumBrushes.purpleBlueGradient)
                .border(
                    width = 1.5.dp,
                    color = Color.White.copy(alpha = 0.34f),
                    shape = CircleShape
                )
                .clickable(
                    interactionSource = interactionSource,
                    indication = androidx.compose.material3.ripple(color = Color.White.copy(alpha = 0.35f)),
                    role = Role.Button,
                    onClick = onClick
                )
                .padding(horizontal = 18.dp, vertical = 12.dp)
                .semantics { contentDescription = "Upload photo or video" }
                .testTag("floating_upload_button"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = null,
                tint = TextWhite,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = TextWhite
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaUploadOptionsBottomSheet(
    permissionMessage: String? = null,
    onDismiss: () -> Unit,
    onCameraPhoto: () -> Unit,
    onGalleryImage: () -> Unit,
    onSelectVideo: () -> Unit,
    onRecordVideo: () -> Unit,
    onOpenVideoEditor: (() -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = DarkGlassElevated,
        scrimColor = Color.Black.copy(alpha = 0.65f)
    ) {
        AnimatedVisibility(
            visible = true,
            enter = fadeIn(tween(220)) + slideInVertically(
                initialOffsetY = { it / 3 },
                animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy)
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        NeonBadge(text = "NOVA Studio Upload", accentColor = ElectricBlue)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Choose Media Source",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = TextWhite
                        )
                    }
                }

                if (!permissionMessage.isNullOrBlank()) {
                    Surface(
                        color = ErrorRed.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("camera_permission_denied_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = ErrorRed)
                            Text(
                                text = permissionMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextWhite
                            )
                        }
                    }
                }

                MediaSourceOptionRow(
                    title = "Camera",
                    subtitle = "Open device camera to capture a photo",
                    icon = Icons.Filled.CameraAlt,
                    accent = ElectricCyan,
                    tag = "option_camera_photo",
                    onClick = onCameraPhoto
                )
                MediaSourceOptionRow(
                    title = "Gallery",
                    subtitle = "Open photo picker to select images",
                    icon = Icons.Filled.PhotoLibrary,
                    accent = DeepPurple,
                    tag = "option_gallery_image",
                    onClick = onGalleryImage
                )
                MediaSourceOptionRow(
                    title = "Select Video",
                    subtitle = "Open video picker to select MP4/MOV/WebM clips",
                    icon = Icons.Filled.VideoLibrary,
                    accent = ElectricBlue,
                    tag = "option_select_video",
                    onClick = onSelectVideo
                )
                MediaSourceOptionRow(
                    title = "Record Video",
                    subtitle = "Open camera in video recording mode",
                    icon = Icons.Filled.Videocam,
                    accent = DeepPurple,
                    tag = "option_record_video",
                    onClick = onRecordVideo
                )
                if (onOpenVideoEditor != null) {
                    MediaSourceOptionRow(
                        title = "NOVA Video Editor",
                        subtitle = "Trim, split, merge, crop, filters, text, music & 1080p MP4 export",
                        icon = Icons.Filled.MovieCreation,
                        accent = ElectricCyan,
                        tag = "option_video_editor",
                        onClick = onOpenVideoEditor
                    )
                }
            }
        }
    }
}

@Composable
fun MediaSourceOptionRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    tag: String,
    onClick: () -> Unit
) {
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag),
        neonAccent = accent,
        shape = RoundedCornerShape(18.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.2f))
                    .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(imageVector = icon, contentDescription = title, tint = TextWhite, modifier = Modifier.size(22.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = TextWhite
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextLightGray,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun AnimatedUploadProgressCard(
    progress: Float,
    statusLabel: String,
    modifier: Modifier = Modifier
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(250, easing = LinearEasing),
        label = "upload_progress_anim"
    )
    GlassCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("upload_progress_card"),
        neonAccent = ElectricBlue,
        shape = RoundedCornerShape(18.dp),
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = TextWhite
            )
            Text(
                text = "${(animatedProgress * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = ElectricCyan
            )
        }
        Spacer(Modifier.height(10.dp))
        LinearProgressIndicator(
            progress = { animatedProgress },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(CircleShape),
            color = ElectricCyan,
            trackColor = Color.White.copy(alpha = 0.14f)
        )
    }
}

@Composable
fun AnimatedErrorShakeBox(
    errorMessage: String?,
    errorNonce: Int,
    canRetry: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shakeOffset = remember { Animatable(0f) }

    LaunchedEffect(errorMessage, errorNonce) {
        if (!errorMessage.isNullOrBlank()) {
            shakeOffset.snapTo(0f)
            shakeOffset.animateTo(
                targetValue = 0f,
                animationSpec = keyframes {
                    durationMillis = 420
                    -18f at 60
                    18f at 120
                    -14f at 180
                    14f at 240
                    -8f at 300
                    6f at 360
                    0f at 420
                }
            )
        }
    }

    AnimatedVisibility(
        visible = !errorMessage.isNullOrBlank(),
        enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.96f),
        exit = fadeOut(tween(150))
    ) {
        Surface(
            color = ErrorRed.copy(alpha = 0.18f),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.65f)),
            modifier = modifier
                .fillMaxWidth()
                .offset { IntOffset(shakeOffset.value.roundToInt(), 0) }
                .testTag("upload_error_banner")
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.ErrorOutline,
                        contentDescription = "Upload Error",
                        tint = ErrorRed
                    )
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextWhite,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (canRetry) {
                    OutlinedButton(
                        onClick = onRetry,
                        border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.7f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextWhite),
                        modifier = Modifier
                            .align(Alignment.End)
                            .testTag("retry_upload_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Retry Upload")
                    }
                }
            }
        }
    }
}

@Composable
fun AnimatedUploadSuccessCard(
    title: String,
    subtitle: String,
    primaryCtaLabel: String,
    onPrimaryClick: () -> Unit,
    onUploadAnother: () -> Unit,
    modifier: Modifier = Modifier
) {
    val checkScale = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        checkScale.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessLow
            )
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        GlassCard(
            neonAccent = MonetizationGreen,
            shape = RoundedCornerShape(26.dp),
            contentPadding = PaddingValues(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("upload_success_card")
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .scale(checkScale.value)
                        .clip(CircleShape)
                        .background(MonetizationGreen.copy(alpha = 0.18f))
                        .border(2.dp, MonetizationGreen.copy(alpha = 0.7f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "Upload complete",
                        tint = MonetizationGreen,
                        modifier = Modifier.size(48.dp)
                    )
                }

                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = TextWhite,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextLightGray,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                GradientButton(
                    onClick = onPrimaryClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("success_primary_cta")
                ) {
                    Text(primaryCtaLabel, color = TextWhite, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onUploadAnother,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("upload_another_button")
                ) {
                    Text("Upload Another Media")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomePostCard(
    post: Post,
    isLiked: Boolean,
    isOwner: Boolean,
    onCreatorClick: () -> Unit,
    onLikeClick: () -> Unit,
    onCommentClick: () -> Unit,
    onShareClick: () -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("home_post_card_${post.id}"),
        neonAccent = DeepPurple,
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clickable(onClick = onCreatorClick),
                contentAlignment = Alignment.Center
            ) {
                CreatorAvatar(
                    avatarUrl = post.authorAvatarUrl,
                    name = post.authorName,
                    size = 40.dp
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onCreatorClick)
            ) {
                Text(
                    text = post.authorName,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = TextWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val handleLabel = post.publicUserId?.takeIf { it.isNotBlank() }?.let {
                    if (it.startsWith("@")) "$it • " else "@$it • "
                }.orEmpty()
                Text(
                    text = "$handleLabel${formatRelativeTime(post.createdAt)} • ${post.category}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextLightGray,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isOwner) {
                IconButton(
                    onClick = onDeleteClick,
                    modifier = Modifier.testTag("delete_post_button_${post.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = "Delete post",
                        tint = ErrorRed.copy(alpha = 0.85f)
                    )
                }
            }
        }

        if (!post.imageUrl.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            AsyncImage(
                model = post.imageUrl,
                contentDescription = post.caption,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f)
                    .clip(RoundedCornerShape(14.dp)),
                contentScale = ContentScale.Crop
            )
        }

        Spacer(Modifier.height(10.dp))
        Text(
            text = post.caption,
            style = MaterialTheme.typography.bodyMedium,
            color = TextWhite
        )

        if (post.hashtags.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                post.hashtags.take(8).forEach { tag ->
                    val displayTag = if (tag.startsWith("#")) tag else "#$tag"
                    Surface(
                        color = ElectricBlue.copy(alpha = 0.16f),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = displayTag,
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricCyan,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onLikeClick,
                    modifier = Modifier.testTag("like_post_button_${post.id}")
                ) {
                    Icon(
                        imageVector = if (isLiked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = if (isLiked) "Unlike post" else "Like post",
                        tint = if (isLiked) Color(0xFFF43F5E) else TextLightGray
                    )
                }
                Text(
                    text = formatCount(post.likesCount),
                    style = MaterialTheme.typography.labelMedium,
                    color = TextLightGray
                )
                Spacer(Modifier.width(12.dp))
                IconButton(
                    onClick = onCommentClick,
                    modifier = Modifier.testTag("comment_post_button_${post.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ModeComment,
                        contentDescription = "Post comments",
                        tint = TextLightGray
                    )
                }
                Text(
                    text = formatCount(post.commentsCount),
                    style = MaterialTheme.typography.labelMedium,
                    color = TextLightGray
                )
            }
            IconButton(
                onClick = onShareClick,
                modifier = Modifier.testTag("share_post_button_${post.id}")
            ) {
                Icon(
                    imageVector = Icons.Filled.Share,
                    contentDescription = "Share post",
                    tint = TextLightGray
                )
            }
        }
    }
}
