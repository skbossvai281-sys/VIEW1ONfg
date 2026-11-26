package com.example

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.ActivePlaybackAccumulator
import com.example.data.model.AdminAccessStatus
import com.example.data.model.ChannelFollower
import com.example.data.model.Comment
import com.example.data.model.CreatorChannel
import com.example.data.model.EngagementWatchPolicy
import com.example.data.model.PlatformSetting
import com.example.data.model.UserProfile
import com.example.data.model.Video
import com.example.data.repository.AdminSecurityRepository
import com.example.data.repository.ModerationMonetizationRepository
import com.example.ui.screens.CreatorChannelScreen
import com.example.ui.screens.MonetizationScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.WatchReadyContent
import com.example.ui.theme.View1onTheme
import com.example.ui.viewmodel.AdminMonetizationViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.Timestamp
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
class OriginalEngagementSystemTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var adminViewModel: AdminMonetizationViewModel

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
        adminViewModel = AdminMonetizationViewModel(modRepo, "owner_uid_1")
    }

    @Test
    fun watchPolicy_blocksFeedImpressionSelfViewAndShortWatches() {
        // Feed impression (0ms) -> false
        assertFalse(
            EngagementWatchPolicy.isEligibleForOriginalView(
                viewerUid = "bob_uid",
                ownerUid = "alice_uid",
                accumulatedActivePlaybackMs = 0L,
                videoDurationMs = 60_000L,
                isShort = false
            )
        )
        // Own-video self-view -> false regardless of duration
        assertFalse(
            EngagementWatchPolicy.isEligibleForOriginalView(
                viewerUid = "alice_uid",
                ownerUid = "alice_uid",
                accumulatedActivePlaybackMs = 15_000L,
                videoDurationMs = 60_000L,
                isShort = false
            )
        )
        // Below 5000ms on standard video -> false
        assertFalse(
            EngagementWatchPolicy.isEligibleForOriginalView(
                viewerUid = "bob_uid",
                ownerUid = "alice_uid",
                accumulatedActivePlaybackMs = 4_500L,
                videoDurationMs = 60_000L,
                isShort = false
            )
        )
        // >= 5000ms on standard video -> true
        assertTrue(
            EngagementWatchPolicy.isEligibleForOriginalView(
                viewerUid = "bob_uid",
                ownerUid = "alice_uid",
                accumulatedActivePlaybackMs = 5_000L,
                videoDurationMs = 60_000L,
                isShort = false
            )
        )
        // Short video threshold (3000ms)
        assertFalse(
            EngagementWatchPolicy.isEligibleForOriginalView(
                viewerUid = "bob_uid",
                ownerUid = "alice_uid",
                accumulatedActivePlaybackMs = 2_500L,
                videoDurationMs = 20_000L,
                isShort = true
            )
        )
        assertTrue(
            EngagementWatchPolicy.isEligibleForOriginalView(
                viewerUid = "bob_uid",
                ownerUid = "alice_uid",
                accumulatedActivePlaybackMs = 3_000L,
                videoDurationMs = 20_000L,
                isShort = true
            )
        )
    }

    @Test
    fun activePlaybackAccumulator_triggersOnceAfterMinimumWatchThreshold() {
        val accumulator = ActivePlaybackAccumulator(
            videoId = "vid_1",
            ownerUid = "alice_uid",
            viewerUid = "bob_uid",
            isShort = false
        )

        repeat(4) {
            assertFalse(accumulator.onActivePlayTick(deltaMs = 1_000L, videoDurationMs = 45_000L))
        }
        assertEquals(4_000L, accumulator.accumulatedPlayMs)
        assertFalse(accumulator.hasSubmittedView)

        // Reaching 5000ms triggers view once
        assertTrue(accumulator.onActivePlayTick(deltaMs = 1_000L, videoDurationMs = 45_000L))
        assertTrue(accumulator.hasSubmittedView)

        // Subsequent ticks / replays in same session never re-trigger
        assertFalse(accumulator.onActivePlayTick(deltaMs = 1_000L, videoDurationMs = 45_000L))
        assertFalse(accumulator.onActivePlayTick(deltaMs = 1_000L, videoDurationMs = 45_000L))
    }

    @Test
    fun watchReadyContent_displaysShareCount_andInlineCommentEditAndReplyPermissions() {
        var editedId: String? = null
        var editedText: String? = null

        val sampleVideo = Video(
            id = "vid_100",
            ownerUid = "alice_uid",
            creatorName = "Alice Studio",
            title = "Original Documentary",
            description = "Authentic creator upload",
            videoUrl = "",
            category = "Tech",
            likesCount = 12L,
            dislikesCount = 1L,
            commentsCount = 4L,
            sharesCount = 3L,
            viewsCount = 45L,
            createdAt = Timestamp.now()
        )
        val initialComments = listOf(
            Comment(
                id = "c_bob",
                videoId = "vid_100",
                authorUid = "bob_uid",
                authorName = "Bob Viewer",
                text = "Bob initial comment",
                edited = false,
                createdAt = Timestamp.now()
            ),
            Comment(
                id = "r_bob",
                videoId = "vid_100",
                authorUid = "bob_uid",
                authorName = "Bob Viewer",
                text = "Bob own reply",
                parentCommentId = "c_bob",
                edited = false,
                createdAt = Timestamp.now()
            ),
            Comment(
                id = "r_charlie",
                videoId = "vid_100",
                authorUid = "charlie_uid",
                authorName = "Charlie",
                text = "Charlie reply",
                parentCommentId = "c_bob",
                edited = false,
                createdAt = Timestamp.now()
            ),
            Comment(
                id = "c_alice",
                videoId = "vid_100",
                authorUid = "alice_uid",
                authorName = "Alice Studio",
                text = "Creator pinned note",
                edited = true,
                createdAt = Timestamp.now()
            )
        )

        composeRule.setContent {
            var commentsState by remember { mutableStateOf(initialComments) }
            val snackbarHostState = remember { SnackbarHostState() }
            View1onTheme(darkTheme = false) {
                WatchReadyContent(
                    video = sampleVideo,
                    currentUserId = "bob_uid",
                    actorName = "Bob Viewer",
                    actorAvatarUrl = null,
                    creatorChannel = CreatorChannel(
                        id = "alice_uid",
                        ownerUid = "alice_uid",
                        channelName = "Alice Studio",
                        subscriberCount = 10L
                    ),
                    userReaction = null,
                    comments = commentsState,
                    isSubscribed = false,
                    isSaved = false,
                    relatedVideos = emptyList(),
                    isFullscreen = false,
                    expandDescription = false,
                    commentDraft = "",
                    replyTarget = null,
                    snackbarHostState = snackbarHostState,
                    onBack = {},
                    onToggleFullscreen = {},
                    onToggleExpandDescription = {},
                    onActivePlaybackProgress = { _, _ -> },
                    onCreatorClick = {},
                    onToggleSubscribe = {},
                    onToggleLike = {},
                    onToggleDislike = {},
                    onShareVideo = {},
                    onToggleSave = {},
                    onOpenVideoReport = {},
                    onCommentDraftChange = {},
                    onClearReplyTarget = {},
                    onSubmitComment = {},
                    onReplyComment = {},
                    onEditComment = { id, newText, onDone ->
                        editedId = id
                        editedText = newText.trim()
                        commentsState = commentsState.map {
                            if (it.id == id) it.copy(text = newText.trim(), edited = true) else it
                        }
                        onDone()
                    },
                    onDeleteComment = {},
                    onReportComment = {},
                    onRelatedVideoClick = {},
                    playerSlot = { mod ->
                        Box(
                            modifier = mod.background(Color.Black),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Player", color = Color.White)
                        }
                    }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Share (3)").assertIsDisplayed()

        // Scroll to Bob's top-level comment controls
        composeRule.onNodeWithTag("watch_scroll_list")
            .performScrollToNode(hasTestTag("comment_edit_button_c_bob"))
        composeRule.waitForIdle()

        // Bob can edit & delete his own top-level comment
        composeRule.onNodeWithTag("comment_edit_button_c_bob").assertIsDisplayed()
        composeRule.onNodeWithTag("comment_delete_button_c_bob").assertIsDisplayed()

        composeRule.onNodeWithTag("comment_edit_button_c_bob").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("comment_edit_input_c_bob").performTextReplacement("Bob updated comment")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("comment_save_edit_button_c_bob").performClick()
        composeRule.waitForIdle()

        assertEquals("c_bob", editedId)
        assertEquals("Bob updated comment", editedText)
        composeRule.onNodeWithText("Bob updated comment").assertIsDisplayed()

        // Scroll to Bob's nested reply controls and verify reply permissions
        composeRule.onNodeWithTag("watch_scroll_list")
            .performScrollToNode(hasTestTag("comment_edit_button_r_bob"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("comment_edit_button_r_bob").assertIsDisplayed()
        composeRule.onNodeWithTag("comment_delete_button_r_bob").assertIsDisplayed()

        // Bob cannot edit or delete Charlie's reply or Alice's top-level comment
        assertEquals(0, composeRule.onAllNodesWithTag("comment_edit_button_r_charlie").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("comment_delete_button_r_charlie").fetchSemanticsNodes().size)

        // Verify Alice's comment shows "(edited)" and has no edit/delete buttons for Bob
        composeRule.onNodeWithTag("watch_scroll_list")
            .performScrollToNode(androidx.compose.ui.test.hasText("Creator pinned note"))
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("comment_edit_button_c_alice").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("comment_delete_button_c_alice").fetchSemanticsNodes().size)
    }

    @Test
    fun creatorChannelScreen_togglesAndRendersSubscribersList() {
        val channel = CreatorChannel(
            id = "alice_uid",
            ownerUid = "alice_uid",
            channelName = "Alice Studio",
            handle = "@alicestudio",
            subscriberCount = 2L,
            totalViews = 120L,
            videoCount = 3L
        )
        val followers = listOf(
            ChannelFollower(
                id = "bob_uid",
                creatorUid = "alice_uid",
                followerUid = "bob_uid",
                followerName = "Bob Viewer",
                createdAt = Timestamp.now()
            ),
            ChannelFollower(
                id = "dana_uid",
                creatorUid = "alice_uid",
                followerUid = "dana_uid",
                followerName = "Dana Subscriber",
                createdAt = Timestamp.now()
            )
        )

        composeRule.setContent {
            View1onTheme(darkTheme = false) {
                CreatorChannelScreen(
                    channel = channel,
                    videos = emptyList(),
                    followers = followers,
                    currentUserId = "alice_uid",
                    isSubscribed = false,
                    onBack = {},
                    onToggleSubscribe = {},
                    onEditProfile = {},
                    onVideoClick = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("channel_subscriber_count_text").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("subscribers_list_section").fetchSemanticsNodes().size)

        composeRule.onNodeWithTag("toggle_subscribers_list_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("subscribers_list_section").assertIsDisplayed()
        composeRule.onNodeWithText("Bob Viewer").assertIsDisplayed()
        composeRule.onNodeWithText("Dana Subscriber").assertIsDisplayed()
    }

    @Test
    fun singleAdminDashboard_profileAndMonetizationAvoidDuplicateAdminDashboardNaming() {
        val ownerAccess = AdminAccessStatus(
            isMainOwner = true,
            isActiveAdmin = true,
            emailVerified = true
        )
        val profile = UserProfile(
            id = "owner_uid_1",
            userId = "owner_uid_1",
            displayName = "VIEW1ON Owner",
            username = "view1on_owner",
            role = "admin"
        )
        val channel = CreatorChannel(
            id = "owner_uid_1",
            ownerUid = "owner_uid_1",
            channelName = "VIEW1ON Official",
            handle = "@view1on",
            subscriberCount = 15L,
            totalViews = 250L
        )

        composeRule.setContent {
            View1onTheme(darkTheme = false) {
                ProfileScreen(
                    profile = profile,
                    channel = channel,
                    myVideos = emptyList(),
                    savedVideos = emptyList(),
                    adminAccess = ownerAccess,
                    onOpenChannel = {},
                    onOpenEditProfile = {},
                    onOpenSettings = {},
                    onOpenMonetization = {},
                    onOpenAdminPanel = {},
                    onVideoClick = {},
                    onSignOut = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Creator Partner & Earnings").assertIsDisplayed()
        composeRule.onNodeWithText("Main Owner Control Panel").assertIsDisplayed()
        composeRule.onNodeWithTag("admin_button").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("Monetization Dashboard").fetchSemanticsNodes().size)
    }

    @Test
    fun monetizationScreen_displaysCreatorPartnerAndEarningsTitle() {
        composeRule.setContent {
            View1onTheme(darkTheme = false) {
                MonetizationScreen(
                    viewModel = adminViewModel,
                    channel = CreatorChannel(
                        id = "bob_uid",
                        ownerUid = "bob_uid",
                        channelName = "Bob Studio",
                        subscriberCount = 3L,
                        totalViews = 12L
                    ),
                    platformSetting = PlatformSetting(
                        minSubscribersForMonetization = 1L,
                        minViewsForMonetization = 5L
                    ),
                    onBack = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Creator Partner & Earnings").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("Monetization Dashboard").fetchSemanticsNodes().size)
    }
}
