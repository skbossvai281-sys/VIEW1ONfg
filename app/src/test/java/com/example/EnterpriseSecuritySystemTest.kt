package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.AdminAccessStatus
import com.example.data.model.AdminPermission
import com.example.data.model.AiAuditLogRecord
import com.example.data.model.PlatformSetting
import com.example.data.model.SecurityBackupRecord
import com.example.data.model.SecurityEventRecord
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.data.remote.unwrapFirestoreMessage
import com.example.data.repository.AdminDashboardSnapshot
import com.example.data.repository.AdminSecurityRepository
import com.example.data.repository.ModerationMonetizationRepository
import com.example.data.security.SecuritySanitizer
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.admin.AdminDatabaseTab
import com.example.ui.screens.admin.AdminSecurityMonitoringTab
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
class EnterpriseSecuritySystemTest {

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
        val secRepo = AdminSecurityRepository(firestore, rtdb = null)
        viewModel = AdminMonetizationViewModel(ModerationMonetizationRepository(firestore, secRepo), "owner-1")
    }

    @Test
    fun magicByteInspection_blocksSpoofedScriptsExecutablesAndApks_allowsGenuineMediaHeaders() {
        val jpegHeader = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10)
        val pngHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val mp4Header = byteArrayOf(0x00, 0x00, 0x00, 0x20, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(), 'm'.code.toByte(), 'p'.code.toByte(), '4'.code.toByte(), '2'.code.toByte())
        val webmHeader = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 0x9F.toByte(), 0x42)

        assertTrue(SecuritySanitizer.inspectMagicBytes(jpegHeader, expectedIsVideo = false, declaredMime = "image/jpeg").isValid)
        assertTrue(SecuritySanitizer.inspectMagicBytes(pngHeader, expectedIsVideo = false, declaredMime = "image/png").isValid)
        assertTrue(SecuritySanitizer.inspectMagicBytes(mp4Header, expectedIsVideo = true, declaredMime = "video/mp4").isValid)
        assertTrue(SecuritySanitizer.inspectMagicBytes(webmHeader, expectedIsVideo = true, declaredMime = "video/webm").isValid)

        val spoofedSvg = "<svg onload=alert(1)><script>alert(2)</script></svg>".toByteArray()
        val spoofedHtml = "<!DOCTYPE html><html><script>steal()</script></html>".toByteArray()
        val spoofedExe = byteArrayOf(0x4D, 0x5A, 0x90.toByte(), 0x00)
        val spoofedElf = byteArrayOf(0x7F, 0x45, 0x4C, 0x46, 0x02, 0x01)
        val spoofedApk = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00)

        assertFalse(SecuritySanitizer.inspectMagicBytes(spoofedSvg, expectedIsVideo = false, declaredMime = "image/jpeg").isValid)
        assertFalse(SecuritySanitizer.inspectMagicBytes(spoofedHtml, expectedIsVideo = false, declaredMime = "image/png").isValid)
        assertFalse(SecuritySanitizer.inspectMagicBytes(spoofedExe, expectedIsVideo = true, declaredMime = "video/mp4").isValid)
        assertFalse(SecuritySanitizer.inspectMagicBytes(spoofedElf, expectedIsVideo = true, declaredMime = "video/mp4").isValid)
        assertFalse(SecuritySanitizer.inspectMagicBytes(spoofedApk, expectedIsVideo = false, declaredMime = "image/jpeg").isValid)
        assertFalse(SecuritySanitizer.inspectMagicBytes(jpegHeader, expectedIsVideo = true, declaredMime = "video/mp4").isValid)
    }

    @Test
    fun urlAndSsrfValidator_blocksPrivateNetworksMetadataAndJavascriptUrls() {
        val blocked = listOf(
            "http://example.com/video.mp4",
            "javascript:alert(1)",
            "data:text/html,<script>alert(1)</script>",
            "https://localhost/admin",
            "https://127.0.0.1/internal",
            "https://169.254.169.254/latest/meta-data/",
            "https://10.0.0.5/api",
            "https://172.16.0.12/api",
            "https://192.168.1.10/api",
            "https://[::1]/secret",
            "https://[::ffff:100.64.0.1]/media.mp4",
            "https://[::ffff:127.0.0.1]/admin",
            "https://100.64.0.1/cgnat",
            "https://user:pass@cdn.example.com/a.jpg",
            "https://cdn.example.com/<script>.jpg"
        )
        blocked.forEach { badUrl ->
            assertFalse("Expected URL to be blocked: $badUrl", SecuritySanitizer.validateSafeHttpsUrl(badUrl).isValid)
        }

        assertTrue(
            SecuritySanitizer.validateSafeHttpsUrl(
                "https://firebasestorage.googleapis.com/v0/b/view1on.firebasestorage.app/o/sample.mp4?alt=media"
            ).isValid
        )
    }

    @Test
    fun passwordPolicyAndXssSanitizer_rejectWeakInputsAndStripScripts() {
        assertFalse(SecuritySanitizer.validateStrongPassword("short1").isValid)
        assertFalse(SecuritySanitizer.validateStrongPassword("12345678").isValid)
        assertFalse(SecuritySanitizer.validateStrongPassword("password").isValid)
        assertFalse(SecuritySanitizer.validateStrongPassword("onlyletters").isValid)
        assertTrue(SecuritySanitizer.validateStrongPassword("secret123").isValid)
        assertEquals("Good", SecuritySanitizer.passwordStrengthLabel("secret123"))
        assertEquals("Strong", SecuritySanitizer.passwordStrengthLabel("View1on#Sec2026"))

        val dirty = "<script>alert(1)</script><b>Nice</b> video javascript:steal()"
        val sanitized = SecuritySanitizer.sanitizePlainText(dirty, 120)
        assertFalse(sanitized.contains("<script"))
        assertFalse(sanitized.contains("<b>"))
        assertFalse(sanitized.lowercase().contains("javascript:"))
        assertEquals("Nice video steal()", sanitized)
    }

    @Test
    fun firestoreErrorHandler_redactsEmailAndTokenPiiFromLoggedPayload() {
        val leaked = SecurityException(
            "Denied for user skbossvai281@gmail.com with Bearer eyJsecret12345 and key AIzaSySecretExampleKey1234567890"
        )
        val loggedJson = handleFirestoreError(leaked, OperationType.GET, "ownerConfig/main")
        assertFalse(loggedJson.contains("skbossvai281@gmail.com"))
        assertFalse(loggedJson.contains("eyJsecret12345"))
        assertFalse(loggedJson.contains("AIzaSySecretExampleKey1234567890"))
        assertTrue(loggedJson.contains("sk***@gmail.com"))
        assertTrue(loggedJson.contains("[REDACTED]"))
        assertTrue(loggedJson.contains("[REDACTED_KEY]"))

        val ffe = com.google.firebase.firestore.FirebaseFirestoreException(
            "Rejected Bearer secretToken12345 for bob@example.com",
            com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED
        )
        val safeMsg = ffe.unwrapFirestoreMessage("Fallback error")
        assertFalse(safeMsg.contains("secretToken12345"))
        assertFalse(safeMsg.contains("bob@example.com"))
        assertTrue(safeMsg.contains("[REDACTED]"))
        assertTrue(safeMsg.contains("bo***@example.com"))
    }

    @Test
    fun settingsScreen_displaysAccountSecurityControlsAndTriggersSessionRevocation() {
        var revokeCalls = 0
        var resetCalls = 0
        composeRule.setContent {
            View1onTheme {
                SettingsScreen(
                    email = "creator@view1on.com",
                    darkThemeEnabled = false,
                    onToggleDarkTheme = {},
                    onBack = {},
                    onSignOut = {},
                    isEmailVerified = false,
                    enrolledMfaFactors = 1,
                    onSendVerificationEmail = {},
                    onRefreshVerificationStatus = {},
                    onSendPasswordResetEmail = { done ->
                        resetCalls++
                        done("Reset email sent")
                    },
                    onRevokeAllSessions = { done ->
                        revokeCalls++
                        done("All devices revoked")
                    },
                    onConfirmDeleteAccount = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Account Security").assertIsDisplayed()
        composeRule.onNodeWithText("Email Verification: Pending • MFA Factors: 1 enrolled").assertIsDisplayed()
        composeRule.onNodeWithTag("send_verification_email_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_password_reset_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("revoke_all_sessions_button").performScrollTo().performClick()
        assertEquals(1, resetCalls)
        assertEquals(1, revokeCalls)
    }

    @Test
    fun adminDatabaseTab_exposesStepUpServerBackupOnlyForMainOwner() {
        viewModel.seedDashboardForTest(AdminDashboardSnapshot())
        composeRule.setContent {
            View1onTheme {
                AdminDatabaseTab(
                    viewModel = viewModel,
                    adminAccess = AdminAccessStatus(
                        isMainOwner = true,
                        emailVerified = true,
                        permissions = AdminPermission.entries.toSet()
                    ),
                    platformSetting = PlatformSetting(),
                    snap = AdminDashboardSnapshot()
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("admin_database_list")
            .performScrollToNode(hasTestTag("trigger_server_backup_button"))
        composeRule.onNodeWithTag("trigger_server_backup_button").assertIsDisplayed()
    }

    @Test
    fun adminDatabaseTab_hidesMainOwnerBackupButtonFromRegularAdmin() {
        viewModel.seedDashboardForTest(AdminDashboardSnapshot())
        composeRule.setContent {
            View1onTheme {
                AdminDatabaseTab(
                    viewModel = viewModel,
                    adminAccess = AdminAccessStatus(
                        isMainOwner = false,
                        isActiveAdmin = true,
                        emailVerified = true,
                        permissions = setOf(AdminPermission.ANALYTICS)
                    ),
                    platformSetting = PlatformSetting(),
                    snap = AdminDashboardSnapshot()
                )
            }
        }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("trigger_server_backup_button").fetchSemanticsNodes().size)
    }

    @Test
    fun antiHackerSanitizer_blocksEicarPhpShebangMachO_redactsSecrets_andGeneratesUniqueNonces() {
        val eicar = "X5O!P%@AP[4\\PZX54(P^)7CC)7}\$EICAR-STANDARD-ANTIVIRUS-TEST-FILE!\$H+H*".toByteArray()
        val phpPayload = "<?php system(\$_GET['cmd']); ?>".toByteArray()
        val shellPayload = "#!/bin/sh\nrm -rf /".toByteArray()
        val machoPayload = byteArrayOf(0xCF.toByte(), 0xFA.toByte(), 0xED.toByte(), 0xFE.toByte(), 0x07, 0x00)

        assertFalse(SecuritySanitizer.inspectMagicBytes(eicar, expectedIsVideo = false, declaredMime = "image/jpeg").isValid)
        assertFalse(SecuritySanitizer.inspectMagicBytes(phpPayload, expectedIsVideo = false, declaredMime = "image/png").isValid)
        assertFalse(SecuritySanitizer.inspectMagicBytes(shellPayload, expectedIsVideo = true, declaredMime = "video/mp4").isValid)
        assertFalse(SecuritySanitizer.inspectMagicBytes(machoPayload, expectedIsVideo = true, declaredMime = "video/mp4").isValid)

        val rawLog = "Error with key sk-AbCdEfGhIjKlMnOpQrStUvWxYz1234 and ghp_1234567890abcdefghij1234567890"
        val redacted = SecuritySanitizer.redactSensitiveLogText(rawLog)
        assertFalse(redacted.contains("sk-AbCdEf"))
        assertFalse(redacted.contains("ghp_123456"))
        assertTrue(redacted.contains("[REDACTED_SECRET]"))

        val nonceA = SecuritySanitizer.generateReplayNonce()
        val nonceB = SecuritySanitizer.generateReplayNonce()
        assertEquals(32, nonceA.length)
        assertEquals(32, nonceB.length)
        assertTrue(nonceA != nonceB)
    }

    @Test
    fun adminSecurityMonitoringTab_exposesEmergencyLockdownAndTelemetryForMainOwner() {
        val snapshot = AdminDashboardSnapshot(
            securityEvents = listOf(
                SecurityEventRecord(
                    id = "evt_1",
                    eventType = "AI_PROMPT_INJECTION_BLOCKED",
                    severity = "high",
                    actorUid = "user-attacker-1",
                    targetUid = "user-attacker-1"
                )
            ),
            aiAuditLogs = listOf(
                AiAuditLogRecord(
                    id = "ai_1",
                    actorUid = "user-attacker-1",
                    executionMode = "deterministic_guard",
                    injectionDetected = true,
                    decision = "block",
                    maskedActorEmail = "at***@example.com"
                )
            ),
            securityBackups = listOf(
                SecurityBackupRecord(
                    id = "bak_1",
                    backupId = "bak_1",
                    sha256Checksum = "abcdef1234567890",
                    createdAtIso = "2026-11-22T12:00:00Z"
                )
            )
        )
        viewModel.seedDashboardForTest(snapshot)
        composeRule.setContent {
            View1onTheme {
                AdminSecurityMonitoringTab(
                    viewModel = viewModel,
                    adminAccess = AdminAccessStatus(
                        isMainOwner = true,
                        emailVerified = true,
                        permissions = AdminPermission.entries.toSet()
                    ),
                    snap = snapshot
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("admin_security_list")
            .performScrollToNode(hasTestTag("emergency_lockdown_button"))
        composeRule.onNodeWithTag("emergency_lockdown_button").assertIsDisplayed()
        composeRule.onNodeWithTag("admin_security_list")
            .performScrollToNode(androidx.compose.ui.test.hasText("[HIGH] AI_PROMPT_INJECTION_BLOCKED"))
        composeRule.onNodeWithText("[HIGH] AI_PROMPT_INJECTION_BLOCKED").assertIsDisplayed()
        composeRule.onNodeWithTag("admin_security_list")
            .performScrollToNode(androidx.compose.ui.test.hasText("Backup bak_1 • sha256:abcdef123456 • 2026-11-22T12:00:00Z"))
        composeRule.onNodeWithText("Backup bak_1 • sha256:abcdef123456 • 2026-11-22T12:00:00Z").assertIsDisplayed()
    }

    @Test
    fun adminSecurityMonitoringTab_hidesEmergencyLockdownFromSecondarySecurityAdmin() {
        viewModel.seedDashboardForTest(AdminDashboardSnapshot())
        composeRule.setContent {
            View1onTheme {
                AdminSecurityMonitoringTab(
                    viewModel = viewModel,
                    adminAccess = AdminAccessStatus(
                        isMainOwner = false,
                        isActiveAdmin = true,
                        emailVerified = true,
                        permissions = setOf(AdminPermission.SECURITY_MONITORING)
                    ),
                    snap = AdminDashboardSnapshot()
                )
            }
        }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("emergency_lockdown_button").fetchSemanticsNodes().size)
    }
}
