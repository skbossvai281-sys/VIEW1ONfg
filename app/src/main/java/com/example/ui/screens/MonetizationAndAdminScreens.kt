package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AdminAccessStatus
import com.example.data.model.AdminPermission
import com.example.data.model.CreatorChannel
import com.example.data.model.PlatformSetting
import com.example.ui.components.View1onSubTopBar
import com.example.ui.screens.admin.AdminAnalyticsTab
import com.example.ui.screens.admin.AdminCategoriesTab
import com.example.ui.screens.admin.AdminChannelsTab
import com.example.ui.screens.admin.AdminCommentsTab
import com.example.ui.screens.admin.AdminDatabaseTab
import com.example.ui.screens.admin.AdminLikesTab
import com.example.ui.screens.admin.AdminMonetizationTab
import com.example.ui.screens.admin.AdminNavigationShell
import com.example.ui.screens.admin.AdminNotificationsTab
import com.example.ui.screens.admin.AdminOverviewTab
import com.example.ui.screens.admin.AdminOwnerManagementTab
import com.example.ui.screens.admin.AdminOwnerSettingsTab
import com.example.ui.screens.admin.AdminPaymentsTab
import com.example.ui.screens.admin.AdminPostsTab
import com.example.ui.screens.admin.AdminReportsTab
import com.example.ui.screens.admin.AdminSecurityMonitoringTab
import com.example.ui.screens.admin.AdminSupportTab
import com.example.ui.screens.admin.AdminUsersTab
import com.example.ui.screens.admin.AdminVideosTab
import com.example.ui.viewmodel.AdminMonetizationViewModel

enum class AdminPanelTabKey(val title: String, val permissionKey: String) {
    OVERVIEW("Dashboard", "OVERVIEW"),
    ADMIN_MANAGEMENT("Admins", "MAIN_OWNER"),
    SECURITY_MONITORING("Security", "SECURITY_MONITORING"),
    MONETIZATION("Monetization", "MONETIZATION"),
    PAYMENTS("Payments", "PAYMENT"),
    VIDEOS("Videos", "VIDEO"),
    POSTS("Posts", "CONTENT_MODERATION"),
    CATEGORIES("Categories", "CONTENT_MODERATION"),
    LIKES("Likes", "CONTENT_MODERATION"),
    USERS("Users", "USER"),
    COMMENTS("Comments", "COMMENT"),
    REPORTS("Reports", "REPORT"),
    CHANNELS("Channels", "CHANNEL"),
    SUPPORT("Support", "SUPPORT"),
    NOTIFICATIONS("Notifications", "NOTIFICATION"),
    ANALYTICS("Analytics", "ANALYTICS"),
    DATABASE("Database", "ANALYTICS"),
    OWNER_SETTINGS("Admin Settings", "MAIN_OWNER")
}

fun buildPermittedAdminTabs(adminAccess: AdminAccessStatus): List<AdminPanelTabKey> {
    if (!adminAccess.isMainOwner && !adminAccess.isActiveAdmin) return emptyList()
    return buildList {
        add(AdminPanelTabKey.OVERVIEW)
        if (adminAccess.isMainOwner) {
            add(AdminPanelTabKey.ADMIN_MANAGEMENT)
        }
        if (adminAccess.hasPermission(AdminPermission.SECURITY_MONITORING)) {
            add(AdminPanelTabKey.SECURITY_MONITORING)
        }
        if (adminAccess.hasPermission(AdminPermission.MONETIZATION)) {
            add(AdminPanelTabKey.MONETIZATION)
        }
        if (adminAccess.hasPermission(AdminPermission.PAYMENT)) {
            add(AdminPanelTabKey.PAYMENTS)
        }
        if (adminAccess.hasAnyPermission(AdminPermission.VIDEO, AdminPermission.CONTENT_MODERATION)) {
            add(AdminPanelTabKey.VIDEOS)
        }
        if (adminAccess.hasPermission(AdminPermission.CONTENT_MODERATION)) {
            add(AdminPanelTabKey.POSTS)
            add(AdminPanelTabKey.CATEGORIES)
            add(AdminPanelTabKey.LIKES)
        }
        if (adminAccess.hasPermission(AdminPermission.USER)) {
            add(AdminPanelTabKey.USERS)
        }
        if (adminAccess.hasAnyPermission(AdminPermission.COMMENT, AdminPermission.CONTENT_MODERATION)) {
            add(AdminPanelTabKey.COMMENTS)
        }
        if (adminAccess.hasAnyPermission(AdminPermission.REPORT, AdminPermission.CONTENT_MODERATION)) {
            add(AdminPanelTabKey.REPORTS)
        }
        if (adminAccess.hasAnyPermission(AdminPermission.CHANNEL, AdminPermission.CONTENT_MODERATION)) {
            add(AdminPanelTabKey.CHANNELS)
        }
        if (adminAccess.hasPermission(AdminPermission.SUPPORT)) {
            add(AdminPanelTabKey.SUPPORT)
        }
        if (adminAccess.hasPermission(AdminPermission.NOTIFICATION)) {
            add(AdminPanelTabKey.NOTIFICATIONS)
        }
        if (adminAccess.hasPermission(AdminPermission.ANALYTICS)) {
            add(AdminPanelTabKey.ANALYTICS)
            add(AdminPanelTabKey.DATABASE)
        }
        if (adminAccess.isMainOwner) {
            add(AdminPanelTabKey.OWNER_SETTINGS)
        }
    }
}

@Composable
fun MonetizationScreen(
    viewModel: AdminMonetizationViewModel,
    channel: CreatorChannel?,
    platformSetting: PlatformSetting,
    onBack: () -> Unit
) {
    val monetization by viewModel.myMonetization.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var payoutMethod by remember { mutableStateOf("") }

    LaunchedEffect(message) {
        message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    val subs = channel?.subscriberCount ?: 0L
    val views = channel?.totalViews ?: 0L
    val reqSubs = platformSetting.minSubscribersForMonetization.coerceAtLeast(1L)
    val reqViews = platformSetting.minViewsForMonetization.coerceAtLeast(5L)
    val isEligible = subs >= reqSubs && views >= reqViews

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = { View1onSubTopBar("Creator Partner & Earnings", onBack = onBack) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            val statusLabel = monetization?.status?.uppercase() ?: if (isEligible) "ELIGIBLE" else "NOT ELIGIBLE"
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Partner Status", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    Surface(
                        color = when (monetization?.status) {
                            "approved" -> MaterialTheme.colorScheme.tertiaryContainer
                            "pending" -> MaterialTheme.colorScheme.secondaryContainer
                            "rejected", "suspended" -> MaterialTheme.colorScheme.errorContainer
                            else -> MaterialTheme.colorScheme.primaryContainer
                        },
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    val cents = monetization?.estimatedEarningsCents ?: 0L
                    Text(
                        text = String.format("Verified Earnings: $%.2f", cents / 100.0),
                        style = MaterialTheme.typography.headlineSmall
                    )
                    if (!monetization?.reviewNote.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text("Reviewer Note: ${monetization?.reviewNote}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            Card {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Verified Channel Metrics", style = MaterialTheme.typography.titleMedium)
                    Text("Subscribers: $subs / $reqSubs required")
                    Text("Total Views: $views / $reqViews required")
                    Text("Uploaded Videos: ${channel?.videoCount ?: 0L}")
                }
            }

            if (monetization == null) {
                OutlinedTextField(
                    value = payoutMethod,
                    onValueChange = { payoutMethod = it },
                    label = { Text("Payout Method (e.g. Bank Account / Wire)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        viewModel.applyForMonetization(
                            channelName = channel?.channelName ?: "Creator Channel",
                            payoutMethod = payoutMethod
                        )
                    },
                    enabled = isEligible && platformSetting.monetizationEnabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("apply_monetization_button")
                ) {
                    Text(
                        if (!platformSetting.monetizationEnabled) "Monetization Applications Paused"
                        else if (isEligible) "Apply for Monetization"
                        else "Meet Requirements to Apply"
                    )
                }
            }
        }
    }
}

@Composable
fun AdminPanelScreen(
    viewModel: AdminMonetizationViewModel,
    adminAccess: AdminAccessStatus,
    platformSetting: PlatformSetting,
    initialTab: Int,
    onRefreshAdminAccess: () -> Unit = {},
    autoLoadDashboard: Boolean = true,
    onLogout: () -> Unit = {},
    onBack: () -> Unit = {}
) {
    val dashboard by viewModel.dashboard.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoadingAdmin.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val adminSearchQuery by viewModel.adminSearchQuery.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val tabs = remember(adminAccess) { buildPermittedAdminTabs(adminAccess) }
    var selectedTab by remember(tabs.size) { mutableIntStateOf(initialTab.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))) }
    val safeTabIdx = selectedTab.coerceIn(0, tabs.lastIndex.coerceAtLeast(0))

    LaunchedEffect(adminAccess, autoLoadDashboard) {
        if (autoLoadDashboard && (adminAccess.isMainOwner || adminAccess.isActiveAdmin)) {
            viewModel.loadAdminDashboard(adminAccess)
        }
    }

    LaunchedEffect(selectedTab, tabs) {
        val currentTab = tabs.getOrNull(selectedTab)
        if (currentTab != null) {
            viewModel.logPageNavigation(currentTab.title, currentTab.permissionKey)
        }
    }

    LaunchedEffect(message) {
        message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    val effectiveLogout: () -> Unit = {
        onLogout()
        onBack()
    }

    AdminNavigationShell(
        adminAccess = adminAccess,
        tabs = tabs,
        selectedTabIndex = safeTabIdx,
        onSelectTabIndex = { selectedTab = it },
        onLogout = effectiveLogout,
        snackbarHostState = snackbarHostState
    ) { contentModifier ->
        Column(modifier = contentModifier) {
            if (!adminAccess.emailVerified) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    shape = RoundedCornerShape(0.dp),
                    modifier = Modifier.fillMaxWidth().testTag("email_verification_banner")
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.MarkEmailUnread, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Verify your email to unlock full server-enforced admin security.",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { viewModel.sendVerificationEmail() }) {
                                Text("Send Verification")
                            }
                            Button(onClick = { viewModel.refreshEmailVerification(onRefreshAdminAccess) }) {
                                Text("I Verified")
                            }
                        }
                    }
                }
            }

            if (adminAccess.hasPendingInvitation && !adminAccess.isActiveAdmin && !adminAccess.isMainOwner) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Card(shape = RoundedCornerShape(16.dp)) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Text("Admin Invitation Pending", style = MaterialTheme.typography.titleMedium)
                            }
                            Text(
                                "You have been invited as an admin on VIEW1ON. Verify your email address and accept the invitation to activate your assigned permissions.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Button(
                                onClick = { viewModel.acceptInvitation(onRefreshAdminAccess) },
                                modifier = Modifier.fillMaxWidth().testTag("accept_admin_invitation_button")
                            ) {
                                Text("Accept Invitation & Activate")
                            }
                        }
                    }
                }
                return@Column
            }

            if (!adminAccess.isMainOwner && !adminAccess.isActiveAdmin) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Access Denied: Active server-verified Main Owner or Admin authorization is required.",
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("admin_access_denied_text")
                    )
                }
                return@Column
            }

            ScrollableTabRow(
                selectedTabIndex = safeTabIdx,
                edgePadding = 12.dp
            ) {
                tabs.forEachIndexed { idx, tab ->
                    Tab(
                        selected = safeTabIdx == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(tab.title, maxLines = 1) },
                        modifier = Modifier.testTag("admin_tab_${tab.name.lowercase()}")
                    )
                }
            }

            if (isLoading && dashboard == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                return@Column
            }

            val snap = dashboard
            when (tabs.getOrNull(safeTabIdx)) {
                AdminPanelTabKey.OVERVIEW -> AdminOverviewTab(adminAccess, snap)
                AdminPanelTabKey.ADMIN_MANAGEMENT -> AdminOwnerManagementTab(
                    viewModel = viewModel,
                    adminAccess = adminAccess,
                    snap = snap,
                    searchQuery = adminSearchQuery,
                    onSearchQueryChange = viewModel::updateAdminSearchQuery
                )
                AdminPanelTabKey.SECURITY_MONITORING -> AdminSecurityMonitoringTab(viewModel, adminAccess, snap)
                AdminPanelTabKey.MONETIZATION -> AdminMonetizationTab(viewModel, adminAccess, snap)
                AdminPanelTabKey.PAYMENTS -> AdminPaymentsTab(viewModel, adminAccess, snap)
                AdminPanelTabKey.VIDEOS -> AdminVideosTab(viewModel, adminAccess, snap)
                AdminPanelTabKey.POSTS -> AdminPostsTab(viewModel, adminAccess, snap)
                AdminPanelTabKey.CATEGORIES -> AdminCategoriesTab(viewModel, adminAccess, snap)
                AdminPanelTabKey.LIKES -> AdminLikesTab(viewModel, adminAccess, snap)
                AdminPanelTabKey.USERS -> AdminUsersTab(viewModel, adminAccess, snap)
                AdminPanelTabKey.COMMENTS -> AdminCommentsTab(viewModel, adminAccess, snap)
                AdminPanelTabKey.REPORTS -> AdminReportsTab(viewModel, adminAccess, snap)
                AdminPanelTabKey.CHANNELS -> AdminChannelsTab(viewModel, adminAccess, snap)
                AdminPanelTabKey.SUPPORT -> AdminSupportTab(viewModel, adminAccess, snap)
                AdminPanelTabKey.NOTIFICATIONS -> AdminNotificationsTab(viewModel, adminAccess, snap)
                AdminPanelTabKey.ANALYTICS -> AdminAnalyticsTab(snap)
                AdminPanelTabKey.DATABASE -> AdminDatabaseTab(viewModel, adminAccess, platformSetting, snap)
                AdminPanelTabKey.OWNER_SETTINGS -> AdminOwnerSettingsTab(viewModel, adminAccess, platformSetting, snap)
                null -> Unit
            }
        }
    }
}
