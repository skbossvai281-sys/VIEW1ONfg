package com.example.ui.screens.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MonetizationOn
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.PermanentDrawerSheet
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AdminAccessStatus
import com.example.ui.screens.AdminPanelTabKey
import kotlinx.coroutines.launch

private val primaryAdminNavigationOrder = listOf(
    AdminPanelTabKey.OVERVIEW,
    AdminPanelTabKey.USERS,
    AdminPanelTabKey.VIDEOS,
    AdminPanelTabKey.POSTS,
    AdminPanelTabKey.COMMENTS,
    AdminPanelTabKey.REPORTS,
    AdminPanelTabKey.CATEGORIES,
    AdminPanelTabKey.NOTIFICATIONS,
    AdminPanelTabKey.ANALYTICS,
    AdminPanelTabKey.PAYMENTS,
    AdminPanelTabKey.OWNER_SETTINGS
)

private val governanceAdminNavigationOrder = listOf(
    AdminPanelTabKey.ADMIN_MANAGEMENT,
    AdminPanelTabKey.SECURITY_MONITORING,
    AdminPanelTabKey.MONETIZATION,
    AdminPanelTabKey.LIKES,
    AdminPanelTabKey.CHANNELS,
    AdminPanelTabKey.SUPPORT,
    AdminPanelTabKey.DATABASE
)

fun AdminPanelTabKey.adminNavLabel(): String = when (this) {
    AdminPanelTabKey.OVERVIEW -> "Dashboard"
    AdminPanelTabKey.USERS -> "User Management"
    AdminPanelTabKey.VIDEOS -> "Video Management"
    AdminPanelTabKey.POSTS -> "Post Management"
    AdminPanelTabKey.COMMENTS -> "Comment Management"
    AdminPanelTabKey.REPORTS -> "Report Management"
    AdminPanelTabKey.CATEGORIES -> "Category Management"
    AdminPanelTabKey.NOTIFICATIONS -> "Notifications"
    AdminPanelTabKey.ANALYTICS -> "Analytics"
    AdminPanelTabKey.PAYMENTS -> "Payment Management"
    AdminPanelTabKey.OWNER_SETTINGS -> "Admin Settings"
    AdminPanelTabKey.ADMIN_MANAGEMENT -> "Admin Management"
    AdminPanelTabKey.SECURITY_MONITORING -> "Security Management"
    AdminPanelTabKey.MONETIZATION -> "Monetization"
    AdminPanelTabKey.LIKES -> "Like Integrity"
    AdminPanelTabKey.CHANNELS -> "Creator Channels"
    AdminPanelTabKey.SUPPORT -> "Support & FAQs"
    AdminPanelTabKey.DATABASE -> "Database"
}

fun AdminPanelTabKey.adminNavTag(): String = when (this) {
    AdminPanelTabKey.OVERVIEW -> "admin_nav_dashboard"
    AdminPanelTabKey.USERS -> "admin_nav_users"
    AdminPanelTabKey.VIDEOS -> "admin_nav_videos"
    AdminPanelTabKey.POSTS -> "admin_nav_posts"
    AdminPanelTabKey.COMMENTS -> "admin_nav_comments"
    AdminPanelTabKey.REPORTS -> "admin_nav_reports"
    AdminPanelTabKey.CATEGORIES -> "admin_nav_categories"
    AdminPanelTabKey.NOTIFICATIONS -> "admin_nav_notifications"
    AdminPanelTabKey.ANALYTICS -> "admin_nav_analytics"
    AdminPanelTabKey.PAYMENTS -> "admin_nav_payments"
    AdminPanelTabKey.OWNER_SETTINGS -> "admin_nav_settings"
    else -> "admin_nav_${name.lowercase()}"
}

private fun AdminPanelTabKey.adminNavIcon(): ImageVector = when (this) {
    AdminPanelTabKey.OVERVIEW -> Icons.Rounded.Dashboard
    AdminPanelTabKey.USERS -> Icons.Rounded.Group
    AdminPanelTabKey.VIDEOS -> Icons.Rounded.VideoLibrary
    AdminPanelTabKey.POSTS -> Icons.AutoMirrored.Rounded.Article
    AdminPanelTabKey.COMMENTS -> Icons.Rounded.Forum
    AdminPanelTabKey.REPORTS -> Icons.Rounded.Flag
    AdminPanelTabKey.CATEGORIES -> Icons.Rounded.Category
    AdminPanelTabKey.NOTIFICATIONS -> Icons.Rounded.Notifications
    AdminPanelTabKey.ANALYTICS -> Icons.Rounded.BarChart
    AdminPanelTabKey.PAYMENTS -> Icons.Rounded.Payments
    AdminPanelTabKey.OWNER_SETTINGS -> Icons.Rounded.Settings
    AdminPanelTabKey.ADMIN_MANAGEMENT -> Icons.Rounded.AdminPanelSettings
    AdminPanelTabKey.SECURITY_MONITORING -> Icons.Rounded.Security
    AdminPanelTabKey.MONETIZATION -> Icons.Rounded.MonetizationOn
    AdminPanelTabKey.LIKES -> Icons.Rounded.ThumbUp
    AdminPanelTabKey.CHANNELS -> Icons.Rounded.Tv
    AdminPanelTabKey.SUPPORT -> Icons.Rounded.SupportAgent
    AdminPanelTabKey.DATABASE -> Icons.Rounded.Storage
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminNavigationShell(
    adminAccess: AdminAccessStatus,
    tabs: List<AdminPanelTabKey>,
    selectedTabIndex: Int,
    onSelectTabIndex: (Int) -> Unit,
    onLogout: () -> Unit,
    snackbarHostState: SnackbarHostState,
    content: @Composable (Modifier) -> Unit
) {
    val activeTab = tabs.getOrNull(selectedTabIndex)
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val hasNavigationMenu = tabs.isNotEmpty()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .testTag("admin_isolated_shell")
    ) {
        val usePermanentDrawer = maxWidth >= 840.dp && hasNavigationMenu

        val drawerSheetContent: @Composable () -> Unit = {
            AdminNavigationDrawerContent(
                adminAccess = adminAccess,
                tabs = tabs,
                activeTab = activeTab,
                onSelectTab = { tabKey ->
                    val targetIdx = tabs.indexOf(tabKey)
                    if (targetIdx >= 0) onSelectTabIndex(targetIdx)
                    if (!usePermanentDrawer) {
                        scope.launch { drawerState.close() }
                    }
                },
                onLogout = {
                    if (!usePermanentDrawer) {
                        scope.launch { drawerState.close() }
                    }
                    onLogout()
                }
            )
        }

        val adminScaffold: @Composable () -> Unit = {
            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    TopAppBar(
                        modifier = Modifier.testTag("admin_top_app_bar"),
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            titleContentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        navigationIcon = {
                            if (hasNavigationMenu && !usePermanentDrawer) {
                                IconButton(
                                    onClick = { scope.launch { drawerState.open() } },
                                    modifier = Modifier.testTag("admin_drawer_toggle_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Menu,
                                        contentDescription = "Open Admin Navigation"
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = "Admin Console",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 16.dp, end = 4.dp)
                                )
                            }
                        },
                        title = {
                            Column {
                                Text(
                                    text = activeTab?.adminNavLabel()
                                        ?: if (adminAccess.isMainOwner) "Main Owner Console" else "VIEW1ON Admin",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    maxLines = 1
                                )
                                Text(
                                    text = if (adminAccess.isMainOwner) "VIEW1ON Main Owner Console" else "VIEW1ON Admin Panel",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1
                                )
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = onLogout,
                                modifier = Modifier.testTag("admin_topbar_logout_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                                    contentDescription = "Logout",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    )
                },
                bottomBar = {}
            ) { innerPadding ->
                content(
                    Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                )
            }
        }

        when {
            !hasNavigationMenu -> adminScaffold()
            usePermanentDrawer -> {
                PermanentNavigationDrawer(
                    drawerContent = {
                        PermanentDrawerSheet(
                            modifier = Modifier
                                .widthIn(max = 290.dp)
                                .testTag("admin_navigation_drawer")
                        ) {
                            drawerSheetContent()
                        }
                    }
                ) {
                    adminScaffold()
                }
            }
            else -> {
                ModalNavigationDrawer(
                    drawerState = drawerState,
                    drawerContent = {
                        ModalDrawerSheet(
                            modifier = Modifier
                                .widthIn(max = 300.dp)
                                .testTag("admin_navigation_drawer")
                        ) {
                            drawerSheetContent()
                        }
                    }
                ) {
                    adminScaffold()
                }
            }
        }
    }
}

@Composable
private fun AdminNavigationDrawerContent(
    adminAccess: AdminAccessStatus,
    tabs: List<AdminPanelTabKey>,
    activeTab: AdminPanelTabKey?,
    onSelectTab: (AdminPanelTabKey) -> Unit,
    onLogout: () -> Unit
) {
    val primaryItems = primaryAdminNavigationOrder.filter { it in tabs }
    val governanceItems = governanceAdminNavigationOrder.filter { it in tabs }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 12.dp)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.AdminPanelSettings,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "VIEW1ON Admin",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
                Text(
                    text = if (adminAccess.isMainOwner) "Main Owner (Locked)" else adminAccess.roleLabel.ifBlank { "Task Admin" },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Text(
            text = "ADMIN NAVIGATION",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp)
        )

        primaryItems.forEach { tab ->
            NavigationDrawerItem(
                label = { Text(tab.adminNavLabel()) },
                selected = activeTab == tab,
                onClick = { onSelectTab(tab) },
                icon = { Icon(tab.adminNavIcon(), contentDescription = tab.adminNavLabel()) },
                modifier = Modifier
                    .padding(NavigationDrawerItemDefaults.ItemPadding)
                    .testTag(tab.adminNavTag())
            )
        }

        if (governanceItems.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            Spacer(Modifier.height(6.dp))
            Text(
                text = "GOVERNANCE & TOOLS",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp)
            )
            governanceItems.forEach { tab ->
                NavigationDrawerItem(
                    label = { Text(tab.adminNavLabel()) },
                    selected = activeTab == tab,
                    onClick = { onSelectTab(tab) },
                    icon = { Icon(tab.adminNavIcon(), contentDescription = tab.adminNavLabel()) },
                    modifier = Modifier
                        .padding(NavigationDrawerItemDefaults.ItemPadding)
                        .testTag(tab.adminNavTag())
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
        Spacer(Modifier.height(8.dp))

        NavigationDrawerItem(
            label = {
                Text(
                    text = "Logout",
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.SemiBold
                )
            },
            selected = false,
            onClick = onLogout,
            icon = {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                    contentDescription = "Logout",
                    tint = MaterialTheme.colorScheme.error
                )
            },
            modifier = Modifier
                .padding(NavigationDrawerItemDefaults.ItemPadding)
                .testTag("admin_nav_logout")
        )
    }
}
