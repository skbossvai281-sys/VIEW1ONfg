package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import com.example.data.model.AdminAccessStatus
import com.example.data.model.ChannelFollower
import com.example.data.model.Comment
import com.example.data.model.CreatorChannel
import com.example.data.model.Post
import com.example.data.model.UserProfile
import com.example.data.model.Video
import com.example.data.repository.UserChannelRepository
import com.example.ui.screens.CreateEditChannelScreen
import com.example.ui.screens.CreatorChannelScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.theme.View1onTheme
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class CreateChannelSystemTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun handleHelpers_normalizeAndValidateConsistently() {
        assertEquals("techbangla", UserChannelRepository.normalizeHandleKey("@@Tech Bangla!!"))
        assertEquals("@tech_bangla", UserChannelRepository.formatChannelUsername("Tech_Bangla"))
        assertTrue(UserChannelRepository.isValidHandleKey("view1on_official"))
        assertFalse(UserChannelRepository.isValidHandleKey("ab"))
    }

    @Test
    fun createChannelScreen_blocksSecondChannelWhenUserAlreadyHasOne() {
        val existing = CreatorChannel(
            id = "uid_1",
            userId = "uid_1",
            ownerUid = "uid_1",
            channelName = "Bangla Tech Lab",
            username = "@banglatech",
            handle = "@banglatech"
        )
        var openedUid: String? = null

        composeRule.setContent {
            View1onTheme(darkTheme = false) {
                CreateEditChannelScreen(
                    existingChannel = existing,
                    isEditMode = false,
                    isCloudinaryConfigured = false,
                    onUploadImage = { _, _ -> Result.failure(IllegalStateException("unused")) },
                    onCheckUsernameAvailable = { true },
                    onSubmitChannel = { _, _, _, _, _, _ -> Result.success(existing) },
                    onBack = {},
                    onCompleted = { uid -> openedUid = uid }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("One Channel Per Account").assertIsDisplayed()
        composeRule.onNodeWithText("Open My Channel").performClick()
        assertEquals("uid_1", openedUid)
    }

    @Test
    fun createChannelScreen_validatesInputsAndSubmitsUniqueChannel() {
        var submittedName = ""
        var submittedUsername = ""
        var submittedCategory = ""
        var submittedDesc = ""
        var completedUid = ""

        composeRule.setContent {
            View1onTheme(darkTheme = false) {
                CreateEditChannelScreen(
                    existingChannel = null,
                    isEditMode = false,
                    isCloudinaryConfigured = false,
                    onUploadImage = { _, _ -> Result.failure(IllegalStateException("unused")) },
                    onCheckUsernameAvailable = { key -> key != "taken_name" },
                    onSubmitChannel = { name, username, _, _, desc, cat ->
                        submittedName = name
                        submittedUsername = username
                        submittedDesc = desc
                        submittedCategory = cat
                        Result.success(
                            CreatorChannel(
                                id = "creator_42",
                                userId = "creator_42",
                                ownerUid = "creator_42",
                                channelName = name,
                                username = username,
                                handle = username,
                                description = desc,
                                category = cat
                            )
                        )
                    },
                    onBack = {},
                    onCompleted = { uid -> completedUid = uid }
                )
            }
        }

        composeRule.onNodeWithTag("channel_name_input").performTextReplacement("Dhaka Builders")
        composeRule.onNodeWithTag("channel_username_input").performTextReplacement("dhaka_builders")
        composeRule.onNodeWithTag("channel_description_input").performTextReplacement("Android & Kotlin tutorials in Bangla")
        composeRule.onNodeWithTag("channel_category_tech").performClick()

        // Wait past debounced username availability check (350ms)
        composeRule.mainClock.advanceTimeBy(600L)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("create_channel_submit_button")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        assertEquals("Dhaka Builders", submittedName)
        assertEquals("@dhaka_builders", submittedUsername)
        assertEquals("Tech", submittedCategory)
        assertEquals("Android & Kotlin tutorials in Bangla", submittedDesc)
        assertEquals("creator_42", completedUid)
    }

    @Test
    fun profileScreen_switchesButtonsBasedOnChannelExistence() {
        val profile = UserProfile(
            id = "u1",
            userId = "u1",
            displayName = "Rafiq Hasan",
            username = "rafiq"
        )
        var createClicked = false

        composeRule.setContent {
            View1onTheme(darkTheme = false) {
                ProfileScreen(
                    profile = profile,
                    channel = null,
                    myVideos = emptyList(),
                    savedVideos = emptyList(),
                    adminAccess = AdminAccessStatus(),
                    onOpenChannel = {},
                    onOpenEditProfile = {},
                    onOpenSettings = {},
                    onOpenMonetization = {},
                    onOpenAdminPanel = {},
                    onVideoClick = {},
                    onSignOut = {},
                    onOpenCreateChannel = { createClicked = true }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("create_channel_button").assertIsDisplayed().performClick()
        assertTrue(createClicked)
    }

    @Test
    fun profileScreen_showsViewAndEditChannelWhenChannelExists() {
        val profile = UserProfile(id = "u1", userId = "u1", displayName = "Rafiq", username = "rafiq")
        val channel = CreatorChannel(
            id = "u1",
            userId = "u1",
            ownerUid = "u1",
            channelName = "Rafiq Code",
            username = "@rafiqcode",
            handle = "@rafiqcode",
            category = "Tech"
        )
        var editChannelClicked = false

        composeRule.setContent {
            View1onTheme(darkTheme = false) {
                ProfileScreen(
                    profile = profile,
                    channel = channel,
                    myVideos = emptyList(),
                    savedVideos = emptyList(),
                    adminAccess = AdminAccessStatus(),
                    onOpenChannel = {},
                    onOpenEditProfile = {},
                    onOpenSettings = {},
                    onOpenMonetization = {},
                    onOpenAdminPanel = {},
                    onVideoClick = {},
                    onSignOut = {},
                    onOpenEditChannel = { editChannelClicked = true }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("open_channel_button").assertIsDisplayed()
        composeRule.onNodeWithTag("edit_channel_button").assertIsDisplayed().performClick()
        assertTrue(editChannelClicked)
    }

    @Test
    fun creatorChannelScreen_switchesAcrossTabsPostsLikesCommentsAndAnalytics() {
        val channel = CreatorChannel(
            id = "owner_1",
            userId = "owner_1",
            ownerUid = "owner_1",
            channelName = "VIEW1ON Studio",
            username = "@view1onstudio",
            handle = "@view1onstudio",
            description = "Official channel updates",
            category = "Tech",
            subscribers = 1500L,
            subscriberCount = 1500L,
            totalVideos = 2L,
            totalViews = 9800L
        )
        val videos = listOf(
            Video(
                id = "v_long",
                ownerUid = "owner_1",
                creatorName = "VIEW1ON Studio",
                title = "Full Android Architecture",
                videoUrl = "https://example.com/long.mp4",
                isShort = false,
                viewsCount = 7000L,
                likesCount = 320L,
                commentsCount = 15L,
                sharesCount = 9L,
                createdAt = Timestamp.now()
            ),
            Video(
                id = "v_short",
                ownerUid = "owner_1",
                creatorName = "VIEW1ON Studio",
                title = "Quick Compose Tip #Shorts",
                videoUrl = "https://example.com/short.mp4",
                isShort = true,
                viewsCount = 2800L,
                likesCount = 190L,
                createdAt = Timestamp.now()
            )
        )
        val posts = listOf(
            Post(
                id = "post_1",
                ownerUid = "owner_1",
                authorName = "VIEW1ON Studio",
                caption = "New series launching Friday!",
                category = "Tech",
                likesCount = 42L,
                commentsCount = 1L,
                createdAt = Timestamp.now()
            )
        )
        val followers = listOf(
            ChannelFollower(
                id = "sub_1",
                creatorUid = "owner_1",
                followerUid = "sub_1",
                followerName = "Tariq Hasan",
                createdAt = Timestamp.now()
            )
        )
        var likedPostId = ""
        var addedCommentText = ""

        composeRule.setContent {
            View1onTheme(darkTheme = false) {
                CreatorChannelScreen(
                    channel = channel,
                    videos = videos,
                    followers = followers,
                    currentUserId = "owner_1",
                    isSubscribed = false,
                    onBack = {},
                    onToggleSubscribe = {},
                    onEditProfile = {},
                    onVideoClick = {},
                    posts = posts,
                    onTogglePostLike = { p -> likedPostId = p.id },
                    observeIsPostLiked = { flowOf(false) },
                    observePostComments = {
                        flowOf(
                            listOf(
                                Comment(
                                    id = "c1",
                                    videoId = "post_1",
                                    authorUid = "viewer_1",
                                    authorName = "Nadia",
                                    text = "Excited for this!",
                                    createdAt = Timestamp.now()
                                )
                            )
                        )
                    },
                    onAddPostComment = { _, text, done ->
                        addedCommentText = text
                        done()
                    }
                )
            }
        }

        composeRule.waitForIdle()
        // Switch to Shorts tab
        composeRule.onNodeWithTag("channel_tab_shorts").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("channel_lazy_list")
            .performScrollToNode(hasText("Quick Compose Tip #Shorts"))
        composeRule.onNodeWithText("Quick Compose Tip #Shorts").assertIsDisplayed()

        // Scroll back to header tabs and switch to Posts tab
        composeRule.onNodeWithTag("channel_lazy_list").performScrollToIndex(0)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("channel_tab_posts").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("channel_lazy_list")
            .performScrollToNode(hasTestTag("post_like_button_post_1"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("post_like_button_post_1").performClick()
        composeRule.waitForIdle()
        assertEquals("post_1", likedPostId)

        composeRule.onNodeWithTag("channel_lazy_list")
            .performScrollToNode(hasTestTag("post_comment_button_post_1"))
        composeRule.onNodeWithTag("post_comment_button_post_1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Excited for this!").assertIsDisplayed()
        composeRule.onNodeWithTag("post_comment_input").performTextReplacement("Can't wait!")
        composeRule.onNodeWithTag("send_post_comment_button").performClick()
        composeRule.waitForIdle()
        assertEquals("Can't wait!", addedCommentText)

        // Scroll back to header tabs and switch to Analytics tab
        composeRule.onNodeWithTag("channel_lazy_list").performScrollToIndex(0)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("channel_tab_analytics").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("channel_lazy_list")
            .performScrollToNode(hasTestTag("channel_analytics_section"))
        composeRule.onNodeWithTag("channel_analytics_section").assertIsDisplayed()
        composeRule.onNodeWithTag("channel_lazy_list")
            .performScrollToNode(hasText("Top Performing Videos"))
        composeRule.onNodeWithText("Top Performing Videos").assertIsDisplayed()
    }
}
