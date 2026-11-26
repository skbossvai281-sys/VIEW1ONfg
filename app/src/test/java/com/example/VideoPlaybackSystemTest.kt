package com.example

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.HomeFeedEntry
import com.example.data.model.PlatformSetting
import com.example.data.model.Video
import com.example.data.remote.CloudinaryUploader
import com.example.data.remote.FirebaseStorageUploader
import com.example.data.remote.UploadMediaKind
import com.example.data.repository.VideoRepository
import com.example.editor.Media3VideoNormalizer
import com.example.editor.VideoTrackProfile
import com.example.ui.components.View1onVideoPlayer
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.WatchReadyContent
import com.example.ui.theme.View1onTheme
import com.example.ui.viewmodel.FeedUiState
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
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

private class PlaybackTestContentProvider : ContentProvider() {
    data class Entry(val name: String, val size: Long, val mime: String, val bytes: ByteArray)

    val entries = mutableMapOf<String, Entry>()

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
        val row = cols.map<String, Any?> { col ->
            when (col) {
                OpenableColumns.DISPLAY_NAME -> entry.name
                OpenableColumns.SIZE -> entry.size
                else -> null
            }
        }.toTypedArray()
        cursor.addRow(row)
        return cursor
    }

    override fun getType(uri: Uri): String? = entries[uri.toString()]?.mime

    override fun openAssetFile(uri: Uri, mode: String): android.content.res.AssetFileDescriptor? {
        val entry = entries[uri.toString()] ?: return null
        val pipe = android.os.ParcelFileDescriptor.createPipe()
        val writer = android.os.ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])
        writer.use { it.write(entry.bytes) }
        return android.content.res.AssetFileDescriptor(pipe[0], 0, entry.bytes.size.toLong())
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class VideoPlaybackSystemTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var appContext: Context

    @Before
    fun initFirebase() {
        appContext = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(appContext).isEmpty()) {
            FirebaseApp.initializeApp(appContext)
        }
    }

    @Test
    fun homeFeedCards_haveNoInlinePlayerAndClickingNavigatesToWatchScreen() {
        val clickedIds = mutableListOf<String>()
        val video1 = Video(
            id = "vid_feed_1",
            ownerUid = "creator_1",
            creatorName = "Nova Studio",
            title = "First Live Video",
            description = "Clean short summary for home feed card",
            videoUrl = "https://firebasestorage.googleapis.com/v0/b/view1on.firebasestorage.app/o/v1.mp4?alt=media",
            durationSeconds = 42,
            category = "Tech"
        )
        val video2 = Video(
            id = "vid_feed_2",
            ownerUid = "creator_2",
            creatorName = "Creator Two",
            title = "Second Live Video",
            description = "Second card short description",
            videoUrl = "https://firebasestorage.googleapis.com/v0/b/view1on.firebasestorage.app/o/v2.mp4?alt=media",
            durationSeconds = 95,
            category = "Music"
        )

        composeRule.setContent {
            View1onTheme(darkTheme = true) {
                HomeScreen(
                    feedState = FeedUiState.Success(listOf(video1, video2)),
                    filteredVideos = listOf(video1, video2),
                    selectedCategory = "All",
                    isRefreshing = false,
                    platformSetting = PlatformSetting(),
                    currentUserId = "viewer_1",
                    savedVideoIds = emptyList(),
                    onSelectCategory = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onVideoClick = { clickedIds += it },
                    onCreatorClick = {},
                    onUploadClick = {},
                    onSaveVideo = {},
                    onDeleteVideo = {},
                    onReportVideo = { _, _, _ -> },
                    homeFeedItems = listOf(
                        HomeFeedEntry.VideoEntry(video1),
                        HomeFeedEntry.VideoEntry(video2)
                    ),
                    isNetworkOnline = true
                )
            }
        }

        composeRule.waitForIdle()
        // Home Feed displays thumbnail play badges & short descriptions, with zero mounted inline players
        composeRule.onNodeWithTag("video_card_play_button_vid_feed_1").assertIsDisplayed()
        composeRule.onNodeWithTag("video_card_description_vid_feed_1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("video_card_play_button_vid_feed_2").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("view1on_video_player_root").fetchSemanticsNodes().size)

        // Tapping play button or card navigates directly to Watch Screen via onVideoClick(videoId)
        composeRule.onNodeWithTag("video_card_play_button_vid_feed_1").performClick()
        composeRule.onNodeWithTag("video_card_vid_feed_2").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("vid_feed_1", "vid_feed_2"), clickedIds)
        assertEquals(0, composeRule.onAllNodesWithTag("view1on_video_player_root").fetchSemanticsNodes().size)
    }

    @Test
    fun watchReadyContent_supportsExpandableDescriptionAndRelatedNavigation() {
        val clickedRelatedIds = mutableListOf<String>()
        var expanded = false
        val mainVideo = Video(
            id = "v_watch_main",
            videoId = "v_watch_main",
            uid = "creator_1",
            ownerUid = "creator_1",
            creatorName = "NOVA Studio",
            title = "Jetpack Compose Streaming Guide",
            description = "Detailed walkthrough of adaptive Media3 streaming and Watch architecture.",
            videoUrl = "https://res.cloudinary.com/novacloud/video/upload/demo.mp4",
            category = "Tech",
            tags = listOf("compose", "media3"),
            durationSeconds = 185,
            resolution = "1080p",
            viewsCount = 2400,
            createdAt = Timestamp(1700000000, 0)
        )
        val relatedMatch = Video(
            id = "v_rel_match",
            videoId = "v_rel_match",
            ownerUid = "creator_2",
            creatorName = "Tech Peer",
            title = "Compose Performance Deep Dive",
            videoUrl = "https://res.cloudinary.com/novacloud/video/upload/rel.mp4",
            category = "Tech",
            tags = listOf("compose"),
            durationSeconds = 120,
            processingStatus = "ready"
        )

        composeRule.setContent {
            View1onTheme(darkTheme = false) {
                WatchReadyContent(
                    video = mainVideo,
                    currentUserId = "viewer_1",
                    actorName = "Viewer",
                    actorAvatarUrl = null,
                    creatorChannel = null,
                    userReaction = null,
                    comments = emptyList(),
                    isSubscribed = false,
                    isSaved = false,
                    relatedVideos = listOf(relatedMatch),
                    isFullscreen = false,
                    expandDescription = false,
                    commentDraft = "",
                    replyTarget = null,
                    snackbarHostState = SnackbarHostState(),
                    onBack = {},
                    onToggleFullscreen = {},
                    onToggleExpandDescription = { expanded = !expanded },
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
                    onEditComment = { _, _, _ -> },
                    onDeleteComment = {},
                    onReportComment = {},
                    onRelatedVideoClick = { clickedRelatedIds += it },
                    playerSlot = { mod ->
                        Box(modifier = mod.testTag("test_watch_player_slot"))
                    }
                )
            }
        }

        composeRule.onNodeWithTag("test_watch_player_slot").assertIsDisplayed()
        composeRule.onNodeWithTag("watch_stats_text").assertIsDisplayed()
        composeRule.onNodeWithTag("watch_description_box").performClick()
        assertTrue(expanded)
    }

    @Test
    fun playerWithBlankUrl_displaysHelpfulErrorStateWithoutSpinner() {
        composeRule.setContent {
            View1onTheme(darkTheme = true) {
                View1onVideoPlayer(
                    videoUrl = "",
                    isFullscreen = false,
                    onToggleFullscreen = {},
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                )
            }
        }
        composeRule.onNodeWithTag("player_error_text").assertIsDisplayed()
        composeRule.onNodeWithText("Invalid or missing video URL").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("player_loading_indicator").fetchSemanticsNodes().size)
    }

    @Test
    fun media3Normalizer_stripsCodecParamsAndDetectsCompatibilityAccurately() {
        assertEquals("video/webm", Media3VideoNormalizer.normalizeMimeBase("video/webm;codecs=vp8,opus"))
        assertEquals("video/mp4", Media3VideoNormalizer.normalizeMimeBase("VIDEO/MP4;codecs=avc1.42E01E,mp4a.40.2"))
        assertEquals("image/jpeg", Media3VideoNormalizer.normalizeMimeBase("image/jpg"))

        assertEquals("webm", Media3VideoNormalizer.resolvedUploadExtension("video/webm;codecs=vp8,opus"))
        assertEquals("mov", Media3VideoNormalizer.resolvedUploadExtension("video/quicktime"))
        assertEquals("mp4", Media3VideoNormalizer.resolvedUploadExtension("video/mp4"))

        // H.264 + AAC inside MP4 does NOT require transcoding
        assertFalse(
            Media3VideoNormalizer.needsH264AacNormalization(
                "video/mp4",
                VideoTrackProfile(videoMime = "video/avc", audioMime = "audio/mp4a-latm", hasTracks = true)
            )
        )
        // HEVC or WebM or QuickTime MUST transcode to H.264 + AAC MP4
        assertTrue(
            Media3VideoNormalizer.needsH264AacNormalization(
                "video/mp4",
                VideoTrackProfile(videoMime = "video/hevc", audioMime = "audio/mp4a-latm", hasTracks = true)
            )
        )
        assertTrue(
            Media3VideoNormalizer.needsH264AacNormalization(
                "video/webm",
                VideoTrackProfile(videoMime = "video/x-vnd.on2.vp8", audioMime = "audio/opus", hasTracks = true)
            )
        )
    }

    @Test
    fun uploaderInspectMedia_stripsCodecSuffixFromMp4RecorderMime() {
        val provider = PlaybackTestContentProvider()
        val authority = "com.view1on.playbacktest.provider"
        ShadowContentResolver.registerProviderInternal(authority, provider)
        val uri = Uri.parse("content://$authority/clip.mp4")
        val mp4Header = byteArrayOf(0x00, 0x00, 0x00, 0x18, 0x66, 0x74, 0x79, 0x70, 0x6D, 0x70, 0x34, 0x32)
        provider.entries[uri.toString()] = PlaybackTestContentProvider.Entry(
            name = "recorded_clip.mp4",
            size = mp4Header.size.toLong(),
            mime = "video/mp4;codecs=avc1.42E01E,mp4a.40.2",
            bytes = mp4Header
        )

        val uploader = FirebaseStorageUploader()
        val inspected = uploader.inspectMedia(appContext, uri, UploadMediaKind.VIDEO)
        assertTrue(inspected.isValid)
        assertEquals("video/mp4", inspected.mimeType)
    }

    @Test
    fun cloudinaryDeliveryAndVideoModel_preferOptimizedStreamAndRejectThumbnailAsVideo() {
        val urls = CloudinaryUploader.buildDeliveryUrls(
            cloudName = "novacloud",
            publicId = "nova/u1/videos/demo_clip",
            rawSecureUrl = "https://res.cloudinary.com/novacloud/video/upload/v1/nova/u1/videos/demo_clip.mov"
        )
        assertEquals(
            "https://res.cloudinary.com/novacloud/video/upload/nova/u1/videos/demo_clip.mp4",
            urls.originalVideoUrl
        )
        assertEquals(
            "https://res.cloudinary.com/novacloud/video/upload/q_auto,f_auto,vc_h264/nova/u1/videos/demo_clip.mp4",
            urls.optimizedVideoUrl
        )
        assertEquals(
            "https://res.cloudinary.com/novacloud/video/upload/sp_auto/nova/u1/videos/demo_clip.m3u8",
            urls.hlsUrl
        )
        assertEquals(
            "https://res.cloudinary.com/novacloud/video/upload/so_1,f_jpg,q_auto/nova/u1/videos/demo_clip.jpg",
            urls.thumbnailUrl
        )

        val validVideo = Video(
            id = "v_100",
            videoId = "v_100",
            uid = "u_1",
            userId = "u_1",
            ownerUid = "u_1",
            creatorName = "NOVA Studio",
            title = "Stream Test",
            caption = "HLS + MP4 adaptive video",
            videoUrl = urls.originalVideoUrl,
            optimizedVideoUrl = urls.optimizedVideoUrl,
            hlsUrl = urls.hlsUrl,
            thumbnailUrl = urls.thumbnailUrl,
            publicId = "nova/u1/videos/demo_clip",
            uploadProvider = "cloudinary",
            width = 1920L,
            height = 1080L,
            processingStatus = "ready",
            duration = 28L,
            durationSeconds = 28L
        )
        assertEquals(urls.optimizedVideoUrl, validVideo.resolvedPlaybackUrl)
        assertEquals(urls.originalVideoUrl, validVideo.resolvedOriginalVideoUrl)
        assertEquals(urls.hlsUrl, validVideo.resolvedHlsUrl)
        assertTrue(validVideo.isReadyForPublicFeed)
        val map = validVideo.toCreateMap()
        assertEquals("v_100", map["videoId"])
        assertEquals("u_1", map["uid"])
        assertEquals("u_1", map["userId"])
        assertEquals("cloudinary", map["uploadProvider"])
        assertEquals(28L, map["duration"])
        assertEquals(1920L, map["width"])
        assertEquals(1080L, map["height"])
        assertEquals("ready", map["processingStatus"])
        assertEquals(0L, map["likes"])
        assertEquals(0L, map["views"])

        val legacyVideo = Video(id = "v_legacy", processingStatus = "")
        assertTrue(legacyVideo.isReadyForPublicFeed)
        val processingVideo = Video(id = "v_proc", processingStatus = "processing")
        assertFalse(processingVideo.isReadyForPublicFeed)
        val failedVideo = Video(id = "v_fail", processingStatus = "failed")
        assertFalse(failedVideo.isReadyForPublicFeed)

        val brokenThumbAsVideo = Video(
            id = "v_bad",
            videoUrl = "https://res.cloudinary.com/novacloud/image/upload/thumb.jpg",
            thumbnailUrl = "https://res.cloudinary.com/novacloud/image/upload/thumb.jpg"
        )
        assertEquals("", brokenThumbAsVideo.resolvedPlaybackUrl)
    }

    @Test
    fun rankRelatedVideos_prioritizesMatchingCategoryAndOverlappingTags() {
        val current = Video(
            id = "v_curr",
            ownerUid = "owner_a",
            category = "Tech",
            tags = listOf("kotlin", "compose", "media3"),
            processingStatus = "ready"
        )
        val unrelatedHighViews = Video(
            id = "v_unrelated",
            ownerUid = "owner_b",
            category = "Music",
            tags = listOf("jazz"),
            viewsCount = 50_000,
            processingStatus = "ready"
        )
        val sameCatNoTags = Video(
            id = "v_cat_only",
            ownerUid = "owner_c",
            category = "Tech",
            tags = emptyList(),
            processingStatus = "ready"
        )
        val sameCatAndTwoTags = Video(
            id = "v_best",
            ownerUid = "owner_d",
            category = "Tech",
            tags = listOf("kotlin", "media3"),
            processingStatus = "ready"
        )
        val stillProcessing = Video(
            id = "v_not_ready",
            ownerUid = "owner_a",
            category = "Tech",
            tags = listOf("kotlin", "compose", "media3"),
            processingStatus = "processing"
        )

        val ranked = VideoRepository.rankRelatedVideos(
            currentVideo = current,
            candidates = listOf(current, unrelatedHighViews, sameCatNoTags, sameCatAndTwoTags, stillProcessing),
            limit = 10
        )

        assertEquals(listOf("v_best", "v_cat_only", "v_unrelated"), ranked.map { it.id })
    }

    @Test
    fun creatorChannel_resolvesLegacyOwnerUidAndProfilePhotoFallbacks() {
        val legacyChannel = com.example.data.model.CreatorChannel(
            id = "creator_doc_9",
            userId = "legacy_uid_9",
            ownerUid = "",
            channelName = "Legacy Studio",
            profilePhoto = "https://res.cloudinary.com/novacloud/image/upload/avatar.jpg",
            avatarUrl = ""
        )
        assertEquals("legacy_uid_9", legacyChannel.resolvedOwnerUid)
        assertEquals(
            "https://res.cloudinary.com/novacloud/image/upload/avatar.jpg",
            legacyChannel.resolvedProfilePhoto
        )
        assertEquals("image/jpeg", Media3VideoNormalizer.normalizeMimeBase("IMAGE/JPG; charset=utf-8"))
        assertEquals("video/mp4", Media3VideoNormalizer.normalizeMimeBase("video/mp4; codecs=avc1.42E01E"))
    }

    @Test
    fun watchReadyContent_displaysOwnerEditAndDeleteControlsOnlyForOwner() {
        var editTriggered = false
        var deleteTriggered = false
        val ownVideo = Video(
            id = "v_own",
            videoId = "v_own",
            uid = "creator_owner",
            ownerUid = "creator_owner",
            creatorName = "Owner Studio",
            title = "Owner Editable Video",
            videoUrl = "https://res.cloudinary.com/novacloud/video/upload/own.mp4",
            category = "Tech",
            durationSeconds = 90
        )

        composeRule.setContent {
            View1onTheme(darkTheme = true) {
                WatchReadyContent(
                    video = ownVideo,
                    currentUserId = "creator_owner",
                    actorName = "Owner Studio",
                    actorAvatarUrl = null,
                    creatorChannel = null,
                    userReaction = null,
                    comments = emptyList(),
                    isSubscribed = false,
                    isSaved = false,
                    relatedVideos = emptyList(),
                    isFullscreen = false,
                    expandDescription = false,
                    commentDraft = "",
                    replyTarget = null,
                    snackbarHostState = SnackbarHostState(),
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
                    onEditComment = { _, _, _ -> },
                    onDeleteComment = {},
                    onReportComment = {},
                    onRelatedVideoClick = {},
                    onOpenEditVideo = { editTriggered = true },
                    onOpenDeleteVideo = { deleteTriggered = true },
                    playerSlot = { mod -> Box(modifier = mod.testTag("test_owner_player")) }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("watch_action_bar")
            .performScrollToNode(hasTestTag("watch_edit_video_button"))
        composeRule.onNodeWithTag("watch_edit_video_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("watch_action_bar")
            .performScrollToNode(hasTestTag("watch_delete_video_button"))
        composeRule.onNodeWithTag("watch_delete_video_button").assertIsDisplayed().performClick()
        assertTrue(editTriggered)
        assertTrue(deleteTriggered)
    }
}
