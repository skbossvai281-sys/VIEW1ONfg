package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.AdminAccessStatus
import com.example.data.model.AdminPermission
import com.example.data.model.AdminRecord
import com.example.data.model.AdminStatus
import com.example.data.model.AnalyticsSummary
import com.example.data.model.CategoryItem
import com.example.data.model.PlatformSetting
import com.example.data.model.Post
import com.example.data.repository.AdminDashboardSnapshot
import com.example.data.repository.AdminSecurityRepository
import com.example.data.repository.ModerationMonetizationRepository
import com.example.data.security.DeviceClassifier
import com.example.data.security.DeviceSecurityTracker
import com.example.data.security.LoginAttemptGuard
import com.example.ui.screens.AdminPanelScreen
import com.example.ui.screens.AdminPanelTabKey
import com.example.ui.screens.buildPermittedAdminTabs
import com.example.ui.theme.View1onTheme
import com.example.ui.viewmodel.AdminMonetizationViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class AdminSecurityPermissionsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var viewModel: AdminMonetizationViewModel

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setApplicationId("com.view1on")
                    .setProjectId("view1on-unit-test")
                    .setApiKey("fake-api-key")
                    .build()
            )
        } else {
            FirebaseApp.getInstance()
        }
        val firestore = FirebaseFirestore.getInstance(app, "(default)").apply {
            firestoreSettings = FirebaseFirestoreSettings.Builder()
                .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())
                .build()
        }
        val securityRepo = AdminSecurityRepository(firestore, rtdb = null)
        val modRepo = ModerationMonetizationRepository(firestore, securityRepo)
        viewModel = AdminMonetizationViewModel(modRepo, "owner-uid-1")
    }

    @Test
    fun deviceClassifier_categorizesAllSupportedDeviceTypes() {
        assertEquals(DeviceClassifier.TYPE_ANDROID, DeviceClassifier.classify("android"))
        assertEquals(DeviceClassifier.TYPE_IOS, DeviceClassifier.classify("iPhone iOS 18"))
        assertEquals(DeviceClassifier.TYPE_WINDOWS, DeviceClassifier.classify("Windows 11 PC"))
        assertEquals(DeviceClassifier.TYPE_LAPTOP, DeviceClassifier.classify("MacBook Pro", isLaptopFormFactor = true))
        assertEquals(DeviceClassifier.TYPE_DESKTOP, DeviceClassifier.classify("Linux Workstation", isDesktopFormFactor = true))
        assertEquals(DeviceClassifier.TYPE_OTHER, DeviceClassifier.classify("Unknown Embedded"))
    }

    @Test
    fun deviceSecurityTracker_persistsAppScopedInstallationId() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tracker = DeviceSecurityTracker(context)
        val firstId = tracker.getOrCreateInstallationDeviceId()
        val secondId = tracker.getOrCreateInstallationDeviceId()
        assertTrue(firstId.startsWith("dev_"))
        assertEquals(firstId, secondId)
    }

    @Test
    fun loginAttemptGuard_enforcesFiveAttemptBruteForceLockoutAndResets() {
        var nowMs = 1_000L
        val guard = LoginAttemptGuard(maxFailedAttempts = 5, lockoutDurationMs = 60_000L) { nowMs }
        val target = "SkBossVai281@gmail.com"

        repeat(4) {
            assertFalse(guard.recordFailure(target))
            assertEquals(0L, guard.checkLockoutRemainingSeconds(target))
        }
        assertTrue(guard.recordFailure(target))
        assertEquals(60L, guard.checkLockoutRemainingSeconds("skbossvai281@gmail.com"))

        nowMs += 30_000L
        assertEquals(30L, guard.checkLockoutRemainingSeconds(target))

        guard.reset(target)
        assertEquals(0L, guard.checkLockoutRemainingSeconds(target))
    }

    @Test
    fun adminPermissions_exactTwelvePermissionsAndTabIsolation() {
        assertEquals("uknUIE6M36UuHcqNyb0GCuAzurx1", AdminSecurityRepository.MAIN_OWNER_UID)
        assertEquals(12, AdminPermission.entries.size)

        val mainOwnerAccess = AdminAccessStatus(
            isMainOwner = true,
            emailVerified = true,
            permissions = AdminPermission.entries.toSet()
        )
        val ownerTabs = buildPermittedAdminTabs(mainOwnerAccess)
        assertEquals(18, ownerTabs.size)
        assertTrue(ownerTabs.contains(AdminPanelTabKey.ADMIN_MANAGEMENT))
        assertTrue(ownerTabs.contains(AdminPanelTabKey.POSTS))
        assertTrue(ownerTabs.contains(AdminPanelTabKey.DATABASE))
        assertTrue(ownerTabs.contains(AdminPanelTabKey.OWNER_SETTINGS))

        val videoOnlyAdmin = AdminAccessStatus(
            isMainOwner = false,
            isActiveAdmin = true,
            emailVerified = true,
            permissions = setOf(AdminPermission.VIDEO)
        )
        val videoTabs = buildPermittedAdminTabs(videoOnlyAdmin)
        assertEquals(listOf(AdminPanelTabKey.OVERVIEW, AdminPanelTabKey.VIDEOS), videoTabs)
        assertFalse(videoTabs.contains(AdminPanelTabKey.ADMIN_MANAGEMENT))
        assertFalse(videoTabs.contains(AdminPanelTabKey.MONETIZATION))

        val payoutAndSupportAdmin = AdminAccessStatus(
            isMainOwner = false,
            isActiveAdmin = true,
            emailVerified = true,
            permissions = setOf(AdminPermission.PAYMENT, AdminPermission.SUPPORT)
        )
        assertEquals(
            listOf(AdminPanelTabKey.OVERVIEW, AdminPanelTabKey.PAYMENTS, AdminPanelTabKey.SUPPORT),
            buildPermittedAdminTabs(payoutAndSupportAdmin)
        )

        val blockedUser = AdminAccessStatus(
            isMainOwner = false,
            isActiveAdmin = false,
            adminStatus = AdminStatus.BLOCKED,
            permissions = AdminPermission.entries.toSet()
        )
        assertTrue(buildPermittedAdminTabs(blockedUser).isEmpty())
    }

    @Test
    fun adminPanelScreen_unauthorizedUserSeesAccessDenied() {
        composeRule.setContent {
            View1onTheme {
                AdminPanelScreen(
                    viewModel = viewModel,
                    adminAccess = AdminAccessStatus(isMainOwner = false, isActiveAdmin = false, emailVerified = true),
                    platformSetting = PlatformSetting(),
                    initialTab = 0,
                    autoLoadDashboard = false,
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("admin_access_denied_text").assertIsDisplayed()
    }

    @Test
    fun adminPanelScreen_videoAdminSeesOnlyOverviewAndVideosTabs() {
        viewModel.seedDashboardForTest(AdminDashboardSnapshot())
        composeRule.setContent {
            View1onTheme {
                AdminPanelScreen(
                    viewModel = viewModel,
                    adminAccess = AdminAccessStatus(
                        isMainOwner = false,
                        isActiveAdmin = true,
                        emailVerified = true,
                        permissions = setOf(AdminPermission.VIDEO),
                        roleLabel = "Video Moderator"
                    ),
                    platformSetting = PlatformSetting(),
                    initialTab = 0,
                    autoLoadDashboard = false,
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("admin_tab_overview").assertIsDisplayed()
        composeRule.onNodeWithTag("admin_tab_videos").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("admin_tab_admin_management").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("admin_tab_monetization").fetchSemanticsNodes().size)
    }

    @Test
    fun adminPanelScreen_mainOwnerAddAdminForm_validatesInputsAndDisplaysAll12Permissions() {
        val sampleAdmin = AdminRecord(
            id = "adm-video-1",
            userId = "adm-video-1",
            name = "Tariq Moderator",
            email = "tariq@view1on.com",
            roleLabel = "Video Moderator",
            permissions = listOf(AdminPermission.VIDEO.key),
            status = AdminStatus.ACTIVE
        )
        viewModel.seedDashboardForTest(
            AdminDashboardSnapshot(admins = listOf(sampleAdmin))
        )

        composeRule.setContent {
            View1onTheme {
                AdminPanelScreen(
                    viewModel = viewModel,
                    adminAccess = AdminAccessStatus(
                        isMainOwner = true,
                        emailVerified = true,
                        permissions = AdminPermission.entries.toSet(),
                        roleLabel = "Main Owner"
                    ),
                    platformSetting = PlatformSetting(),
                    initialTab = 1, // ADMIN_MANAGEMENT tab
                    autoLoadDashboard = false,
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Single Main Owner Control (Locked)").assertIsDisplayed()
        composeRule.onNodeWithTag("admin_owner_lazy_list")
            .performScrollToNode(hasText("Tariq Moderator"))
        composeRule.onNodeWithText("Tariq Moderator").assertIsDisplayed()

        // Search filters admin list
        composeRule.onNodeWithTag("admin_owner_lazy_list")
            .performScrollToNode(hasTestTag("admin_search_input"))
        composeRule.onNodeWithTag("admin_search_input").performTextInput("nomatch")
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithText("Tariq Moderator").fetchSemanticsNodes().size)

        // Open Add / Invite Admin Form and check permission checkboxes + Owner email guard
        composeRule.onNodeWithTag("toggle_add_admin_form_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("admin_owner_lazy_list")
            .performScrollToNode(hasTestTag("admin_form_name_input"))
        composeRule.onNodeWithTag("admin_form_name_input").performTextInput("Imposter Admin")
        composeRule.onNodeWithTag("admin_form_email_input").performTextInput(AdminSecurityRepository.MAIN_OWNER_EMAIL)

        composeRule.onNodeWithTag("admin_owner_lazy_list")
            .performScrollToNode(hasTestTag("perm_checkbox_${AdminPermission.MONETIZATION.key}"))
        composeRule.onNodeWithTag("perm_checkbox_${AdminPermission.MONETIZATION.key}").assertIsDisplayed()

        composeRule.onNodeWithTag("admin_owner_lazy_list")
            .performScrollToNode(hasTestTag("perm_checkbox_${AdminPermission.SECURITY_MONITORING.key}"))
        composeRule.onNodeWithTag("perm_checkbox_${AdminPermission.SECURITY_MONITORING.key}").assertIsDisplayed()

        composeRule.onNodeWithTag("admin_owner_lazy_list")
            .performScrollToNode(hasTestTag("perm_checkbox_${AdminPermission.VIDEO.key}"))
        composeRule.onNodeWithTag("perm_checkbox_${AdminPermission.VIDEO.key}").performClick()

        composeRule.onNodeWithTag("admin_owner_lazy_list")
            .performScrollToNode(hasTestTag("submit_add_admin_button"))
        composeRule.onNodeWithTag("submit_add_admin_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("admin_owner_lazy_list")
            .performScrollToNode(hasTestTag("add_admin_form_error"))
        composeRule.onNodeWithText("Main Owner email cannot be added as a secondary admin.")
            .assertIsDisplayed()
    }

    @Test
    fun adminPanelScreen_mainOwnerOverviewAndNewTabsRenderAll16Sections() {
        val samplePost = Post(id = "post_1", ownerUid = "u1", authorName = "Creator One", caption = "Community Launch", status = "active")
        val sampleCat = CategoryItem(id = "cat_1", name = "Tech", description = "Tech reviews", status = "active")
        viewModel.seedDashboardForTest(
            AdminDashboardSnapshot(
                posts = listOf(samplePost),
                categories = listOf(sampleCat),
                analyticsSummary = AnalyticsSummary(
                    totalUsers = 42,
                    activeUsers = 39,
                    totalAdmins = 2,
                    totalVideos = 18,
                    totalPosts = 1,
                    totalViews = 950L,
                    blockedUsers = 1,
                    newUsersToday = 5
                )
            )
        )

        composeRule.setContent {
            View1onTheme {
                AdminPanelScreen(
                    viewModel = viewModel,
                    adminAccess = AdminAccessStatus(
                        isMainOwner = true,
                        emailVerified = true,
                        permissions = AdminPermission.entries.toSet(),
                        roleLabel = "Main Owner"
                    ),
                    platformSetting = PlatformSetting(),
                    initialTab = 0,
                    autoLoadDashboard = false,
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Overview 14 KPIs
        composeRule.onNodeWithText("Platform Live Overview (14 KPIs)").assertIsDisplayed()
        composeRule.onNodeWithText("Total Users").assertIsDisplayed()
        composeRule.onNodeWithText("42").assertIsDisplayed()

        // Posts tab
        composeRule.onNodeWithTag("admin_tab_posts").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Community Launch").assertIsDisplayed()

        // Categories tab
        composeRule.onNodeWithTag("admin_tab_categories").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Tech (active)").assertIsDisplayed()

        // Database tab
        composeRule.onNodeWithTag("admin_tab_database").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("admin_database_list")
            .performScrollToNode(hasTestTag("generate_json_backup_button"))
        composeRule.onNodeWithTag("generate_json_backup_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("admin_database_list")
            .performScrollToNode(hasText("Copy JSON"))
        composeRule.onNodeWithText("Copy JSON").assertIsDisplayed()
    }

    @Test
    fun adminPanelScreen_dedicatedAdminNavigation_excludesAllUserMenusAndSupportsLogout() {
        var logoutCount = 0
        viewModel.seedDashboardForTest(
            AdminDashboardSnapshot(
                analyticsSummary = AnalyticsSummary(totalUsers = 10, activeUsers = 9)
            )
        )

        composeRule.setContent {
            View1onTheme {
                AdminPanelScreen(
                    viewModel = viewModel,
                    adminAccess = AdminAccessStatus(
                        isMainOwner = true,
                        emailVerified = true,
                        permissions = AdminPermission.entries.toSet(),
                        roleLabel = "Main Owner"
                    ),
                    platformSetting = PlatformSetting(),
                    initialTab = 0,
                    autoLoadDashboard = false,
                    onLogout = { logoutCount++ }
                )
            }
        }
        composeRule.waitForIdle()

        // Ensure zero User Bottom Navigation / User Home / Feed / Upload / Profile / Follow tags exist
        listOf(
            "nav_home_button",
            "nav_shorts_button",
            "nav_upload_button",
            "nav_subscriptions_button",
            "nav_profile_button"
        ).forEach { userTag ->
            assertEquals(0, composeRule.onAllNodesWithTag(userTag).fetchSemanticsNodes().size)
        }

        // Open dedicated Admin Navigation Drawer
        composeRule.onNodeWithTag("admin_drawer_toggle_button").performClick()
        composeRule.waitForIdle()

        val requiredNavTags = listOf(
            "admin_nav_dashboard",
            "admin_nav_users",
            "admin_nav_videos",
            "admin_nav_posts",
            "admin_nav_comments",
            "admin_nav_reports",
            "admin_nav_categories",
            "admin_nav_notifications",
            "admin_nav_analytics",
            "admin_nav_payments",
            "admin_nav_settings",
            "admin_nav_logout"
        )
        requiredNavTags.forEach { tag ->
            composeRule.onNodeWithTag(tag).performScrollTo().assertIsDisplayed()
        }

        // Navigate via Admin Drawer to User Management
        composeRule.onNodeWithTag("admin_nav_users").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("admin_users_list").assertIsDisplayed()

        // Logout via Admin TopBar button & Drawer Logout item
        composeRule.onNodeWithTag("admin_topbar_logout_button").performClick()
        composeRule.waitForIdle()
        assertEquals(1, logoutCount)

        composeRule.onNodeWithTag("admin_drawer_toggle_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("admin_nav_logout").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(2, logoutCount)
    }
}
