package com.example

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.control.AppDeepLinkTarget
import com.example.control.AppErrorMapper
import com.example.control.AppLifecycleMonitor
import com.example.control.AppLifecyclePhase
import com.example.control.ConflictStrategy
import com.example.control.DeepLinkParser
import com.example.control.GlobalErrorAndCrashReporter
import com.example.control.NetworkControlState
import com.example.control.NetworkRecoveryManager
import com.example.control.OfflineSyncQueueManager
import com.example.control.SecureSessionVault
import com.example.control.SessionHealthState
import com.example.control.SyncActionType
import com.example.control.SyncStatusSnapshot
import com.example.control.ThemeMode
import com.example.control.UserDeviceSession
import com.example.data.model.NotificationItem
import com.example.data.model.PlatformSetting
import com.example.ui.components.AppControlAndLifecycleCard
import com.example.ui.components.ConnectionAndSyncBanner
import com.example.ui.components.ThemeModeSelectorCard
import com.example.ui.components.View1onAnimatedSplash
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.NotificationsScreen
import com.example.ui.theme.View1onTheme
import com.example.ui.viewmodel.FeedUiState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppLifecycleAndControlSystemTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val app: Application
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun lifecycleMonitor_tracksOpenForegroundPauseBackgroundAndScreenLock() {
        val vault = SecureSessionVault(app)
        var fakeClock = 1_000_000L
        val monitor = AppLifecycleMonitor(app, vault, clockMs = { fakeClock })

        monitor.attach(app)
        assertEquals(AppLifecyclePhase.OPENED, monitor.state.value.currentPhase)
        assertTrue(monitor.state.value.openCount >= 1)

        val activity = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).get()
        monitor.onActivityStarted(activity)
        assertTrue(monitor.state.value.isForeground)
        assertEquals(AppLifecyclePhase.FOREGROUND, monitor.state.value.currentPhase)

        monitor.onActivityResumed(activity)
        assertTrue(monitor.state.value.isResumed)

        monitor.onScreenLockedDetected("Keyguard engaged")
        assertTrue(monitor.state.value.isScreenLocked)
        assertEquals(AppLifecyclePhase.SCREEN_LOCKED, monitor.state.value.currentPhase)

        monitor.onScreenUnlockedDetected("User authenticated unlock")
        assertFalse(monitor.state.value.isScreenLocked)
        assertEquals(AppLifecyclePhase.RESUMED, monitor.state.value.currentPhase)

        monitor.onActivityPaused(activity)
        assertFalse(monitor.state.value.isResumed)

        fakeClock += 5000L
        monitor.onActivityStopped(activity)
        assertFalse(monitor.state.value.isForeground)
        assertEquals(AppLifecyclePhase.BACKGROUND, monitor.state.value.currentPhase)
        assertEquals(fakeClock, vault.preservedState.value.lastBackgroundAtMs)

        monitor.detach(app)
    }

    @Test
    fun secureSessionVault_encryptsAndRestoresStateAndThemeMode() {
        val vault = SecureSessionVault(app)
        val encrypted = vault.encryptText("sensitive_session_payload_123")
        assertNotEquals("sensitive_session_payload_123", encrypted)
        assertEquals("sensitive_session_payload_123", vault.decryptText(encrypted))

        vault.setThemeMode(ThemeMode.LIGHT)
        assertEquals(ThemeMode.LIGHT, vault.themeMode.value)

        vault.savePreservedState {
            it.copy(
                lastRoute = "WatchRoute",
                selectedCategory = "Tech",
                draftTitle = "Demo",
                lastActiveUid = "uid_test_1"
            )
        }
        val reloaded = SecureSessionVault(app)
        assertEquals(ThemeMode.LIGHT, reloaded.themeMode.value)
        assertEquals("WatchRoute", reloaded.preservedState.value.lastRoute)
        assertEquals("Tech", reloaded.preservedState.value.selectedCategory)
        assertEquals("uid_test_1", reloaded.preservedState.value.lastActiveUid)

        reloaded.clearUserSessionSecrets()
        assertEquals("", reloaded.preservedState.value.lastActiveUid)
        reloaded.setThemeMode(ThemeMode.SYSTEM)
    }

    @Test
    fun offlineQueueAndConflictResolution_enqueuesAndAppliesDeterministicStrategy() {
        val vault = SecureSessionVault(app)
        val lifecycle = AppLifecycleMonitor(app, vault)
        val network = NetworkRecoveryManager(app, { null }, { null })
        network.updateNetworkState(forceOffline = true)
        val errorReporter = GlobalErrorAndCrashReporter(vault, lifecycle, { null }, { "user_1" })
        val syncManager = OfflineSyncQueueManager(vault, network, { null }, { "user_1" }, errorReporter)

        val action = syncManager.enqueueAction(
            userId = "user_1",
            type = SyncActionType.TOGGLE_SAVE_VIDEO,
            payload = mapOf("videoId" to "vid_99", "saved" to "true"),
            strategy = ConflictStrategy.MERGE_SETS
        )
        assertNotNull(action)
        assertEquals(1, syncManager.pendingQueue.value.size)

        // Conflict resolution: SERVER_WINS rejects older or concurrent client edit
        val serverWinsResult = syncManager.resolveConflict(
            entityPath = "users/user_1/bio",
            strategy = ConflictStrategy.SERVER_WINS,
            clientTimestampMs = 1000L,
            serverTimestampMs = 2000L
        )
        assertFalse(serverWinsResult)
        assertTrue(syncManager.conflictLogs.value.isNotEmpty())

        // Conflict resolution: CLIENT_LATEST_WINS honors newer client timestamp
        val clientWinsResult = syncManager.resolveConflict(
            entityPath = "users/user_1/bio",
            strategy = ConflictStrategy.CLIENT_LATEST_WINS,
            clientTimestampMs = 5000L,
            serverTimestampMs = 2000L
        )
        assertTrue(clientWinsResult)

        vault.clearUserSessionSecrets()
    }

    @Test
    fun networkRetryAndGlobalErrorReporter_redactSecretsAndRecover() = runTest {
        var attempts = 0
        val res = NetworkRecoveryManager.retryWithExponentialBackoff(
            maxAttempts = 3,
            initialDelayMs = 1L
        ) { attempt ->
            attempts = attempt
            if (attempt < 2) throw IOException("Transient socket blip")
            "recovered_ok"
        }
        assertTrue(res.isSuccess)
        assertEquals("recovered_ok", res.getOrNull())
        assertEquals(2, attempts)

        val vault = SecureSessionVault(app)
        val monitor = AppLifecycleMonitor(app, vault)
        val reporter = GlobalErrorAndCrashReporter(vault, monitor, { null }, { "user_1" })
        reporter.clearHistory()

        val captured = reporter.reportNonFatal(
            source = "UnitTest",
            throwable = RuntimeException("Token fail Bearer secret_token_xyz email testuser@example.com")
        )
        assertTrue(captured.friendlyMessage.contains("[REDACTED]"))
        assertFalse(captured.friendlyMessage.contains("secret_token_xyz"))
        assertFalse(captured.friendlyMessage.contains("testuser@example.com"))
        assertEquals(1, reporter.crashHistory.value.size)

        val friendlyIo = AppErrorMapper.toFriendlyMessage(IOException("timeout"))
        assertTrue(friendlyIo.contains("offline", ignoreCase = true))

        reporter.dismissBanner()
        assertNull(reporter.activeErrorBanner.value)
        assertEquals(1, reporter.recoveryCount.value)
        reporter.clearHistory()
    }

    @Test
    fun deepLinkParser_parsesHttpsAndCustomSchemeAndRejectsInvalidPaths() {
        val watchIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://view1on.app/watch/vid_abc_123"))
        assertEquals(AppDeepLinkTarget.Watch("vid_abc_123"), DeepLinkParser.parse(watchIntent))

        val channelIntent = Intent(Intent.ACTION_VIEW, Uri.parse("view1on://channel/creator_uid_77"))
        assertEquals(AppDeepLinkTarget.Channel("creator_uid_77"), DeepLinkParser.parse(channelIntent))

        val notifIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://view1on.app/notifications"))
        assertEquals(AppDeepLinkTarget.Notifications, DeepLinkParser.parse(notifIntent))

        val maliciousIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://evil.example/watch/vid_1"))
        assertNull(DeepLinkParser.parse(maliciousIntent))

        val unsafePathIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://view1on.app/watch/<script>"))
        assertNull(DeepLinkParser.parse(unsafePathIntent))
    }

    @Test
    fun homeScreen_rendersSkeletonLoaderAndOfflineBanner() {
        composeRule.setContent {
            View1onTheme(darkTheme = true) {
                HomeScreen(
                    feedState = FeedUiState.Loading,
                    filteredVideos = emptyList(),
                    selectedCategory = "All",
                    isRefreshing = false,
                    platformSetting = PlatformSetting(),
                    currentUserId = "uid_1",
                    savedVideoIds = emptyList(),
                    onSelectCategory = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onVideoClick = {},
                    onCreatorClick = {},
                    onUploadClick = {},
                    onSaveVideo = {},
                    onDeleteVideo = {},
                    onReportVideo = { _, _, _ -> },
                    isNetworkOnline = false
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("feed_skeleton_loader").assertIsDisplayed()
        composeRule.onNodeWithTag("skeleton_card_0").assertIsDisplayed()
        composeRule.onNodeWithText("Offline mode: check your internet connection.").assertIsDisplayed()
    }

    @Test
    fun animatedSplash_rendersBrandSplashScreen() {
        composeRule.setContent {
            View1onTheme(darkTheme = true) {
                View1onAnimatedSplash(onFinished = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("animated_splash_screen").assertIsDisplayed()
    }

    @Test
    fun connectionBanner_rendersSessionExpiredAndOfflineSyncStates() {
        composeRule.setContent {
            View1onTheme(darkTheme = true) {
                ConnectionAndSyncBanner(
                    networkState = NetworkControlState(isOnline = false, transportLabel = "Offline"),
                    syncStatus = SyncStatusSnapshot(pendingCount = 2),
                    sessionHealth = SessionHealthState.Expired("Session expired test"),
                    activeErrorBanner = null,
                    onSyncNow = {},
                    onRetryNetwork = {},
                    onDismissError = {},
                    onReauthenticate = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("session_expired_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("network_sync_banner").assertIsDisplayed()
    }

    @Test
    fun themeSelector_switchesThemeModeToLight() {
        var selectedTheme = ThemeMode.SYSTEM
        composeRule.setContent {
            View1onTheme(darkTheme = true) {
                ThemeModeSelectorCard(
                    themeMode = selectedTheme,
                    onSelectThemeMode = { selectedTheme = it }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("theme_mode_light").performClick()
        assertEquals(ThemeMode.LIGHT, selectedTheme)
    }

    @Test
    fun notificationsScreen_showsPermissionPromptAndTriggersMarkAllRead() {
        var markAllReadClicked = false
        composeRule.setContent {
            View1onTheme(darkTheme = true) {
                NotificationsScreen(
                    notifications = listOf(
                        NotificationItem(
                            id = "n1",
                            actorUid = "u2",
                            actorName = "Creator",
                            type = "new_video",
                            title = "New Video Dropped",
                            body = "Check out the premiere",
                            isRead = false
                        )
                    ),
                    onBack = {},
                    onNotificationClick = {},
                    onDeleteNotification = {},
                    hasNotificationPermission = false,
                    onRequestNotificationPermission = {},
                    onMarkAllRead = { markAllReadClicked = true }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("notifications_permission_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("mark_all_notifications_read").performClick()
        assertTrue(markAllReadClicked)
    }

    @Test
    fun appControlCard_rendersLifecycleNetworkAndTriggersSyncNow() {
        var syncClicked = false
        val vault = SecureSessionVault(app)
        val monitor = AppLifecycleMonitor(app, vault)
        composeRule.setContent {
            View1onTheme(darkTheme = true) {
                AppControlAndLifecycleCard(
                    lifecycleSnapshot = monitor.state.value,
                    networkState = NetworkControlState(isOnline = true, transportLabel = "Wi-Fi"),
                    syncStatus = SyncStatusSnapshot(pendingCount = 1),
                    preservedState = vault.preservedState.value,
                    deviceSessions = listOf(
                        UserDeviceSession(
                            id = "dev_1",
                            userId = "u1",
                            deviceId = "dev_1",
                            deviceName = "Pixel 9",
                            networkType = "Wi-Fi",
                            active = true,
                            revoked = false
                        )
                    ),
                    currentDeviceId = "dev_1",
                    crashRecords = emptyList(),
                    conflictLogs = emptyList(),
                    hasNotificationPermission = true,
                    onSyncNow = { syncClicked = true },
                    onRefreshToken = {},
                    onRevokeDevice = {},
                    onRevokeOtherDevices = {},
                    onRequestNotificationPermission = {},
                    onClearCrashHistory = {},
                    onUploadCrashTelemetry = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("app_lifecycle_control_card").assertIsDisplayed()
        composeRule.onNodeWithTag("control_sync_now_button").performClick()
        assertTrue(syncClicked)
    }
}
