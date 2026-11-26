package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.control.AppLifecycleSnapshot
import com.example.control.ConflictResolutionRecord
import com.example.control.NetworkControlState
import com.example.control.PreservedAppState
import com.example.control.RecoverableUiError
import com.example.control.SanitizedCrashRecord
import com.example.control.SessionHealthState
import com.example.control.SyncStatusSnapshot
import com.example.control.ThemeMode
import com.example.control.UserDeviceSession
import com.example.ui.theme.LocalPremiumPalette
import kotlinx.coroutines.delay

@Composable
fun View1onAnimatedSplash(
    onFinished: () -> Unit
) {
    var visible by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (visible) 1f else 0.72f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "splash_scale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 360),
        label = "splash_alpha"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "splash_ring")
    val ringRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring_rotation"
    )

    LaunchedEffect(Unit) {
        visible = true
        delay(780L)
        onFinished()
    }

    val palette = LocalPremiumPalette.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.ambientBackdrop)
            .testTag("animated_splash_screen"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .scale(scale)
                .alpha(alpha)
                .padding(24.dp)
        ) {
            Box(
                modifier = Modifier.size(124.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawArc(
                        brush = palette.primaryGradient,
                        startAngle = ringRotation,
                        sweepAngle = 220f,
                        useCenter = false,
                        style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
                Image(
                    painter = painterResource(id = R.drawable.view1on_luxury_icon_1795458312641),
                    contentDescription = "VIEW1ON Splash Logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(96.dp)
                        .clip(CircleShape)
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = "VIEW1ON",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "NOVA Creator Studio & Stream",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(18.dp))
            LinearProgressIndicator(
                modifier = Modifier
                    .width(148.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = MaterialTheme.colorScheme.secondary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
        }
    }
}

@Composable
fun FeedSkeletonList(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "skeleton_shimmer")
    val shimmerOffset by transition.animateFloat(
        initialValue = -300f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_x"
    )
    val base = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    val highlight = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    val brush = Brush.linearGradient(
        colors = listOf(base, highlight, base),
        start = Offset(shimmerOffset, 0f),
        end = Offset(shimmerOffset + 320f, 180f)
    )

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("feed_skeleton_loader"),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        items(3) { index ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("skeleton_card_$index")
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(brush)
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(brush)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.82f)
                                .height(14.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(brush)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.48f)
                                .height(11.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(brush)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ConnectionAndSyncBanner(
    networkState: NetworkControlState,
    syncStatus: SyncStatusSnapshot,
    sessionHealth: SessionHealthState,
    activeErrorBanner: RecoverableUiError?,
    onSyncNow: () -> Unit,
    onRetryNetwork: () -> Unit,
    onDismissError: () -> Unit,
    onReauthenticate: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        AnimatedVisibility(
            visible = sessionHealth is SessionHealthState.Expired,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            val expiredMsg = (sessionHealth as? SessionHealthState.Expired)?.reason.orEmpty()
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("session_expired_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Text(
                            text = expiredMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                    TextButton(onClick = onReauthenticate) {
                        Text("Sign In")
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = !networkState.isOnline || syncStatus.pendingCount > 0 || syncStatus.isSyncing,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            val bg = if (!networkState.isOnline) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.secondaryContainer
            }
            val fg = if (!networkState.isOnline) {
                MaterialTheme.colorScheme.onErrorContainer
            } else {
                MaterialTheme.colorScheme.onSecondaryContainer
            }
            Surface(
                color = bg,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("network_sync_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (!networkState.isOnline) Icons.Filled.WifiOff else Icons.Filled.CloudSync,
                            contentDescription = null,
                            tint = fg
                        )
                        val label = when {
                            !networkState.isOnline && syncStatus.pendingCount > 0 ->
                                "Offline (${syncStatus.pendingCount} action(s) queued safely)"
                            !networkState.isOnline ->
                                "Offline mode • Showing cached VIEW1ON data"
                            syncStatus.isSyncing ->
                                "Syncing ${syncStatus.pendingCount} queued action(s)..."
                            else ->
                                "${syncStatus.pendingCount} queued update(s) ready to sync"
                        }
                        Text(text = label, style = MaterialTheme.typography.bodySmall, color = fg)
                    }
                    if (!networkState.isOnline) {
                        TextButton(onClick = onRetryNetwork) { Text("Retry") }
                    } else if (syncStatus.pendingCount > 0 && !syncStatus.isSyncing) {
                        TextButton(onClick = onSyncNow) { Text("Sync") }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = activeErrorBanner != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            activeErrorBanner?.let { err ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("global_error_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Text(
                                text = err.friendlyMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = onDismissError) {
                            Text("Recover")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThemeModeSelectorCard(
    themeMode: ThemeMode,
    onSelectThemeMode: (ThemeMode) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Automatic Light / Dark Theme", style = MaterialTheme.typography.titleSmall)
            Text(
                "Follow system appearance automatically or lock VIEW1ON into Dark or Light mode.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = themeMode == mode,
                        onClick = { onSelectThemeMode(mode) },
                        label = { Text(mode.label) },
                        modifier = Modifier.testTag("theme_mode_${mode.name.lowercase()}")
                    )
                }
            }
        }
    }
}

@Composable
fun AppControlAndLifecycleCard(
    lifecycleSnapshot: AppLifecycleSnapshot,
    networkState: NetworkControlState,
    syncStatus: SyncStatusSnapshot,
    preservedState: PreservedAppState,
    deviceSessions: List<UserDeviceSession>,
    currentDeviceId: String,
    crashRecords: List<SanitizedCrashRecord>,
    conflictLogs: List<ConflictResolutionRecord>,
    hasNotificationPermission: Boolean,
    onSyncNow: () -> Unit,
    onRefreshToken: () -> Unit,
    onRevokeDevice: (String) -> Unit,
    onRevokeOtherDevices: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onClearCrashHistory: () -> Unit,
    onUploadCrashTelemetry: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("app_lifecycle_control_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("App Lifecycle & Control Center", style = MaterialTheme.typography.titleMedium)
                Icon(
                    imageVector = if (networkState.isOnline) Icons.Filled.CloudDone else Icons.Filled.WifiOff,
                    contentDescription = "Connection status",
                    tint = if (networkState.isOnline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
            }

            // Lifecycle & State Preservation summary
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Lifecycle: ${lifecycleSnapshot.currentPhase.label} • Screen Lock: ${if (lifecycleSnapshot.isScreenLocked) "Locked" else "Unlocked"} • Launches: #${lifecycleSnapshot.openCount}",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "Network: ${networkState.transportLabel} • Firebase: ${networkState.firestoreRecoveryState} • Reconnects: ${networkState.reconnectCount}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Preserved Route: ${preservedState.lastRoute} (${preservedState.selectedCategory}) • Offline Queue: ${syncStatus.pendingCount}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onSyncNow,
                    modifier = Modifier.weight(1f).testTag("control_sync_now_button")
                ) {
                    Icon(Icons.Filled.CloudSync, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Sync Queue (${syncStatus.pendingCount})")
                }
                OutlinedButton(
                    onClick = onRefreshToken,
                    modifier = Modifier.weight(1f).testTag("control_refresh_token_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Refresh Token")
                }
            }

            HorizontalDivider()

            // Notifications permission status
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("Push & Background Alerts", style = MaterialTheme.typography.titleSmall)
                        Text(
                            if (hasNotificationPermission) "Notifications active on this device" else "Permission needed for background notifications",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (!hasNotificationPermission) {
                    Button(
                        onClick = onRequestNotificationPermission,
                        modifier = Modifier.testTag("enable_notifications_button")
                    ) {
                        Text("Enable")
                    }
                }
            }

            HorizontalDivider()

            // Multi-device session management
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Filled.Devices, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Active Device Sessions (${deviceSessions.size})", style = MaterialTheme.typography.titleSmall)
                    }
                    if (deviceSessions.count { it.deviceId != currentDeviceId && !it.revoked } > 0) {
                        TextButton(onClick = onRevokeOtherDevices) {
                            Text("Revoke Others")
                        }
                    }
                }
                if (deviceSessions.isEmpty()) {
                    Text(
                        "Current device ($currentDeviceId) authenticated & synced.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    deviceSessions.take(5).forEach { dev ->
                        val isThisDevice = dev.deviceId == currentDeviceId
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${dev.deviceName}${if (isThisDevice) " (This Device)" else ""}",
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold)
                                    )
                                    Text(
                                        text = "${dev.networkType} • ${if (dev.revoked) "Revoked" else if (dev.active) "Active" else "Idle"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (dev.revoked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (!dev.revoked && !isThisDevice) {
                                    TextButton(
                                        onClick = { onRevokeDevice(dev.deviceId) },
                                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                                    ) {
                                        Text("Revoke")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider()

            // Crash & Conflict diagnostics
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Filled.BugReport, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Diagnostics (${crashRecords.size} errors • ${conflictLogs.size} conflicts)", style = MaterialTheme.typography.titleSmall)
                    }
                    Row {
                        if (crashRecords.isNotEmpty()) {
                            IconButton(onClick = onClearCrashHistory) {
                                Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear crash logs")
                            }
                        }
                    }
                }
                if (crashRecords.isEmpty()) {
                    Text(
                        "Zero crashes recorded. Global exception recovery is active.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    crashRecords.take(3).forEach { rec ->
                        Text(
                            text = "• [${rec.errorType}] ${rec.sanitizedMessage.take(90)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(onClick = onUploadCrashTelemetry, modifier = Modifier.fillMaxWidth()) {
                        Text("Sync Diagnostic Report")
                    }
                }
            }
        }
    }
}
