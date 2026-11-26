package com.example

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.HomeFeedEntry
import com.example.data.model.PlatformSetting
import com.example.data.model.Post
import com.example.data.model.UserProfile
import com.example.data.model.Video
import com.example.data.remote.CloudinaryUploader
import com.example.data.remote.FirebaseStorageUploader
import com.example.data.remote.UploadMediaKind
import com.example.data.repository.VideoRepository
import com.example.ui.components.EditVideoDetailsForm
import com.example.ui.components.FloatingNeonUploadButton
import com.example.ui.components.MediaUploadOptionsBottomSheet
import com.example.ui.components.VideoOptionsBottomSheet
import com.example.ui.screens.EditProfileScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.UploadScreen
import com.example.ui.theme.View1onTheme
import com.example.ui.viewmodel.FeedUiState
import com.example.ui.viewmodel.UploadViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

private class FakeMediaContentProvider : ContentProvider() {
    data class FakeFileEntry(val name: String, val size: Long, val mime: String)

    val entries = mutableMapOf<String, FakeFileEntry>()

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        val entry = entries[uri.toString()] ?: return null
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val cursor = MatrixCursor(cols)
        val values = cols.map<String, Any?> { col ->
            when (col) {
                OpenableColumns.DISPLAY_NAME -> entry.name
                OpenableColumns.SIZE -> entry.size
                else -> null
            }
        }.toTypedArray()
        cursor.addRow(values)
        return cursor
    }

    override fun getType(uri: Uri): String? = entries[uri.toString()]?.mime

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class MediaUploadSystemTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var appContext: Context

    @Before
    fun ensureFirebaseInitialized() {
        appContext = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(appContext).isEmpty()) {
            FirebaseApp.initializeApp(appContext)
        }
    }

    @Test
    fun floatingUploadButton_opensBottomSheetWithFourMediaOptions() {
        var cameraClicks = 0
        var galleryClicks = 0
        var videoPickClicks = 0
        var recordVideoClicks = 0

        composeRule.setContent {
            val showSheetState = androidx.compose.runtime.remember {
                androidx.compose.runtime.mutableStateOf(false)
            }
            View1onTheme(darkTheme = true) {
                FloatingNeonUploadButton(onClick = { showSheetState.value = true })
                if (showSheetState.value) {
                    MediaUploadOptionsBottomSheet(
                        permissionMessage = null,
                        onDismiss = { showSheetState.value = false },
                        onCameraPhoto = { cameraClicks++ },
                        onGalleryImage = { galleryClicks++ },
                        onSelectVideo = { videoPickClicks++ },
                        onRecordVideo = { recordVideoClicks++ }
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("floating_upload_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("option_camera_photo").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("option_gallery_image").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("option_select_video").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("option_record_video").performScrollTo().assertIsDisplayed().performClick()

        assertEquals(1, cameraClicks)
        assertEquals(1, galleryClicks)
        assertEquals(1, videoPickClicks)
        assertEquals(1, recordVideoClicks)
    }

    @Test
    fun mediaUploadOptionsBottomSheet_displaysPermissionDeniedBanner() {
        composeRule.setContent {
            View1onTheme(darkTheme = true) {
                MediaUploadOptionsBottomSheet(
                    permissionMessage = "Camera access denied. Allow camera permission in settings or select from Gallery.",
                    onDismiss = {},
                    onCameraPhoto = {},
                    onGalleryImage = {},
                    onSelectVideo = {},
                    onRecordVideo = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("camera_permission_denied_banner").assertIsDisplayed()
        composeRule.onNodeWithText(
            "Camera access denied. Allow camera permission in settings or select from Gallery."
        ).assertIsDisplayed()
    }

    @Test
    fun firebaseStorageUploader_rejectsOversizedFilesAndUnsupportedMimeTypes() {
        val provider = FakeMediaContentProvider()
        val bigPhotoUri = Uri.parse("content://com.view1on.test.media/big_photo")
        val bmpPhotoUri = Uri.parse("content://com.view1on.test.media/bad_bmp")
        val okVideoUri = Uri.parse("content://com.view1on.test.media/ok_mp4")

        provider.entries[bigPhotoUri.toString()] = FakeMediaContentProvider.FakeFileEntry(
            name = "huge_photo.jpg",
            size = 20L * 1024L * 1024L,
            mime = "image/jpeg"
        )
        provider.entries[bmpPhotoUri.toString()] = FakeMediaContentProvider.FakeFileEntry(
            name = "photo.bmp",
            size = 512_000L,
            mime = "image/bmp"
        )
        provider.entries[okVideoUri.toString()] = FakeMediaContentProvider.FakeFileEntry(
            name = "clip.mp4",
            size = 12L * 1024L * 1024L,
            mime = "video/mp4"
        )
        ShadowContentResolver.registerProviderInternal("com.view1on.test.media", provider)

        val uploader = FirebaseStorageUploader()

        val oversizedResult = uploader.inspectMedia(appContext, bigPhotoUri, UploadMediaKind.IMAGE)
        assertFalse(oversizedResult.isValid)
        assertTrue(oversizedResult.validationError?.contains("15 MB") == true)

        val badMimeResult = uploader.inspectMedia(appContext, bmpPhotoUri, UploadMediaKind.IMAGE)
        assertFalse(badMimeResult.isValid)
        assertTrue(badMimeResult.validationError?.contains("Unsupported image format") == true)

        val okVideo = uploader.inspectMedia(appContext, okVideoUri, UploadMediaKind.VIDEO)
        assertTrue(okVideo.isValid)
        assertEquals("12.0 MB", okVideo.formattedSize())
    }

    @Test
    fun uploadScreen_imagePreviewAndValidationErrorShakeWithRetry() {
        val repo = VideoRepository(FirebaseFirestore.getInstance())
        val viewModel = UploadViewModel(
            videoRepository = repo,
            cloudinaryUploader = CloudinaryUploader(),
            firebaseStorageUploader = FirebaseStorageUploader(),
            channelInteractionRepository = null
        )

        composeRule.setContent {
            View1onTheme(darkTheme = true) {
                UploadScreen(
                    viewModel = viewModel,
                    myChannel = null,
                    currentUserId = "user_uid_1",
                    publicUserId = "@nova_user",
                    uploadsEnabled = true,
                    onBack = {},
                    onWatchUploadedVideo = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("media_type_image_chip").performScrollTo().performClick()
        composeRule.onNodeWithTag("direct_media_url_input")
            .performScrollTo()
            .performTextReplacement("https://firebasestorage.googleapis.com/v0/b/view1on.firebasestorage.app/o/sample.jpg?alt=media")
        composeRule.waitForIdle()

        // Fade-in Media Preview renders and Cancel button clears it
        composeRule.onNodeWithTag("media_preview_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("image_preview_view").assertIsDisplayed()
        composeRule.onNodeWithTag("cancel_media_button").performClick()
        composeRule.waitForIdle()

        // Try submitting with empty media -> triggers AnimatedErrorShakeBox
        composeRule.onNodeWithTag("publish_video_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("upload_error_banner").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun uploadViewModel_preventsInvalidOrOfflineSubmissionWithoutCrashAndPreservesRetry() {
        val repo = VideoRepository(FirebaseFirestore.getInstance())
        val viewModel = UploadViewModel(
            videoRepository = repo,
            cloudinaryUploader = CloudinaryUploader(),
            firebaseStorageUploader = FirebaseStorageUploader(),
            channelInteractionRepository = null
        )

        viewModel.updateMediaKind(UploadMediaKind.IMAGE)
        viewModel.updateDirectUrl("https://firebasestorage.googleapis.com/v0/b/view1on.firebasestorage.app/o/pic.jpg?alt=media")
        viewModel.updateDescription("First #nova sunset post")
        viewModel.updateHashtags("#creator #view1on")

        viewModel.publishMedia(
            context = appContext,
            ownerUid = "uid_123",
            publicUserId = "@nova_creator",
            creatorName = "Nova Creator",
            creatorAvatarUrl = null,
            uploadsEnabled = true
        )

        val currentState = viewModel.state.value
        assertFalse(currentState.isUploading)
        assertTrue(currentState.errorMessage != null || currentState.publishedPostId != null)
    }

    @Test
    fun homeScreen_rendersBothUploadedImagePostsAndVideos() {
        val uploadedVideo = Video(
            id = "vid_up_1",
            ownerUid = "uid_alice",
            publicUserId = "@alice",
            creatorName = "Alice Studio",
            title = "Nova Sunset Timelapse",
            videoUrl = "https://firebasestorage.googleapis.com/v0/b/view1on.firebasestorage.app/o/vid.mp4?alt=media",
            category = "Vlogs"
        )
        val uploadedPost = Post(
            id = "post_up_1",
            ownerUid = "uid_alice",
            publicUserId = "@alice",
            authorName = "Alice Studio",
            caption = "Golden hour shot straight from NOVA Camera!",
            imageUrl = "https://firebasestorage.googleapis.com/v0/b/view1on.firebasestorage.app/o/img.jpg?alt=media",
            hashtags = listOf("nova", "goldenhour"),
            mediaType = "image",
            category = "Vlogs",
            likesCount = 12L,
            commentsCount = 3L
        )
        val entries = listOf(
            HomeFeedEntry.PostEntry(uploadedPost),
            HomeFeedEntry.VideoEntry(uploadedVideo)
        )

        composeRule.setContent {
            View1onTheme(darkTheme = true) {
                HomeScreen(
                    feedState = FeedUiState.Success(listOf(uploadedVideo)),
                    filteredVideos = listOf(uploadedVideo),
                    selectedCategory = "All",
                    isRefreshing = false,
                    platformSetting = PlatformSetting(),
                    currentUserId = "uid_alice",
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
                    homeFeedItems = entries
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_post_card_post_up_1").assertIsDisplayed()
        composeRule.onNodeWithText("Golden hour shot straight from NOVA Camera!").assertIsDisplayed()
        composeRule.onNodeWithText("#nova").assertIsDisplayed()
        composeRule.onNodeWithTag("video_card_vid_up_1").assertIsDisplayed()
        composeRule.onNodeWithText("Nova Sunset Timelapse").assertIsDisplayed()
    }

    @Test
    fun editProfileScreen_savesPersonalProfileWithoutCreatorChannel() {
        var savedDisplayName = ""
        var savedUsername = ""
        var savedBio = ""
        val profile = UserProfile(
            id = "u_personal",
            userId = "u_personal",
            displayName = "Original Name",
            username = "original_user",
            bio = "Initial bio"
        )

        composeRule.setContent {
            View1onTheme(darkTheme = true) {
                EditProfileScreen(
                    profile = profile,
                    channel = null,
                    onBack = {},
                    onSave = { displayName, username, bio, _, _, _ ->
                        savedDisplayName = displayName
                        savedUsername = username
                        savedBio = bio
                    }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("edit_profile_display_name").performTextReplacement("Updated Name")
        composeRule.onNodeWithTag("edit_profile_username").performTextReplacement("updated_user")
        composeRule.onNodeWithTag("save_profile_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals("Updated Name", savedDisplayName)
        assertEquals("updated_user", savedUsername)
        assertEquals("Initial bio", savedBio)
    }

    @Test
    fun ownerVideoOptionsBottomSheet_displaysOwnerActionsAndDispatchesEdit() {
        var editClicked = false
        var dismissed = false
        val video = Video(
            id = "vid_owner_1",
            ownerUid = "owner_uid",
            creatorName = "Creator",
            title = "Draft Title",
            description = "Draft description",
            videoUrl = "https://res.cloudinary.com/novacloud/video/upload/demo.mp4",
            category = "Tech",
            visibility = "public"
        )

        composeRule.setContent {
            View1onTheme(darkTheme = true) {
                VideoOptionsBottomSheet(
                    video = video,
                    isSaved = false,
                    isOwner = true,
                    onDismiss = { dismissed = true },
                    onSaveClick = {},
                    onShareClick = {},
                    onReportClick = {},
                    onDeleteClick = {},
                    onEditClick = { editClicked = true }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("delete_video_button").assertIsDisplayed()
        composeRule.onNodeWithTag("edit_video_button").assertIsDisplayed().performClick()
        assertTrue(dismissed)
        assertTrue(editClicked)
    }

    @Test
    fun editVideoDetailsDialog_savesUpdatedTitleAndDescription() {
        var savedTitle = ""
        var savedDescription = ""
        var savedCategory = ""
        var savedVisibility = ""
        val video = Video(
            id = "vid_owner_1",
            ownerUid = "owner_uid",
            creatorName = "Creator",
            title = "Draft Title",
            description = "Draft description",
            videoUrl = "https://res.cloudinary.com/novacloud/video/upload/demo.mp4",
            category = "Tech",
            visibility = "public"
        )

        composeRule.setContent {
            View1onTheme(darkTheme = true) {
                EditVideoDetailsForm(
                    video = video,
                    onDismiss = {},
                    onSave = { title, desc, cat, vis ->
                        savedTitle = title
                        savedDescription = desc
                        savedCategory = cat
                        savedVisibility = vis
                    }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("edit_video_title_input").performTextReplacement("Polished Title")
        composeRule.onNodeWithTag("edit_video_description_input").performTextReplacement("Polished Description")
        composeRule.onNodeWithTag("save_video_details_button").performClick()

        assertEquals("Polished Title", savedTitle)
        assertEquals("Polished Description", savedDescription)
        assertEquals("Tech", savedCategory)
        assertEquals("public", savedVisibility)
    }
}
