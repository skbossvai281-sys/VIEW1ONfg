package com.example

import android.content.Context
import android.media.AudioFormat
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.Crop
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbAdjustment
import androidx.media3.effect.RgbFilter
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.test.core.app.ApplicationProvider
import com.example.data.repository.VideoRepository
import com.example.editor.ColorAdjustments
import com.example.editor.CropRectNormalized
import com.example.editor.EditorDraftStore
import com.example.editor.EditorFontStyle
import com.example.editor.EditorToolTab
import com.example.editor.ExportQuality
import com.example.editor.ExportResolution
import com.example.editor.Media3VideoEffectFactory
import com.example.editor.NovaMusicSynthesizer
import com.example.editor.StickerOverlayItem
import com.example.editor.TextOverlayItem
import com.example.editor.VideoAspectRatio
import com.example.editor.VideoClipSegment
import com.example.editor.VideoEditorState
import com.example.editor.VideoFilterPreset
import com.example.editor.VideoTimelineMath
import com.example.editor.VolumeAudioProcessor
import com.example.editor.WatermarkConfig
import com.example.editor.WatermarkPosition
import com.example.ui.components.VideoEditorTimelineBar
import com.example.ui.screens.VideoEditorScreen
import com.example.ui.theme.View1onTheme
import com.example.ui.viewmodel.VideoEditorViewModel
import kotlinx.coroutines.runBlocking
import java.io.File
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.firestore.FirebaseFirestore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [36], qualifiers = "w411dp-h915dp")
class VideoEditorSystemTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var appContext: Context

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(appContext).isEmpty()) {
            FirebaseApp.initializeApp(
                appContext,
                FirebaseOptions.Builder()
                    .setApplicationId("1:123456:android:test")
                    .setApiKey("test-api-key")
                    .setProjectId("view1on-test")
                    .build()
            )
        }
    }

    @Test
    fun timelineMath_splitAndSpeedCalculation_preservesOriginalClips() {
        val originalClip = VideoClipSegment(
            sourceUri = "content://media/video/101",
            fileName = "nova_raw.mp4",
            sourceDurationMs = 10_000L,
            trimStartMs = 1_000L,
            trimEndMs = 9_000L,
            speedMultiplier = 2.0f
        )
        assertEquals(4_000L, originalClip.effectiveDurationMs)

        // Split at midpoint of timeline (2_000ms -> +4_000ms source offset = 5_000ms)
        val split = VideoTimelineMath.splitClipAtTimelinePosition(listOf(originalClip), timelineMs = 2_000L)
        assertNotNull(split)
        val (segments, nextActiveIdx) = split!!
        assertEquals(2, segments.size)
        assertEquals(1, nextActiveIdx)
        assertEquals(1_000L, segments[0].trimStartMs)
        assertEquals(5_000L, segments[0].trimEndMs)
        assertEquals(5_000L, segments[1].trimStartMs)
        assertEquals(9_000L, segments[1].trimEndMs)
        assertEquals("content://media/video/101", segments[0].sourceUri)
        assertEquals("content://media/video/101", segments[1].sourceUri)

        // Reject unsafe split too close to clip boundary
        assertNull(VideoTimelineMath.splitClipAtTimelinePosition(listOf(originalClip), timelineMs = 50L))
    }

    @Test
    fun aspectRatios_andCropNdc_produceExact720pAnd1080pDimensions() {
        assertEquals(720 to 1280, VideoAspectRatio.PORTRAIT_9_16.outputDimensions(ExportResolution.HD_720P))
        assertEquals(1080 to 1920, VideoAspectRatio.PORTRAIT_9_16.outputDimensions(ExportResolution.FULL_HD_1080P))
        assertEquals(1920 to 1080, VideoAspectRatio.LANDSCAPE_16_9.outputDimensions(ExportResolution.FULL_HD_1080P))
        assertEquals(1080 to 1080, VideoAspectRatio.SQUARE_1_1.outputDimensions(ExportResolution.FULL_HD_1080P))

        val crop = CropRectNormalized(left = 0.25f, top = 0.25f, right = 0.75f, bottom = 0.75f)
        val ndc = crop.toMedia3Ndc()
        assertEquals(-0.5f, ndc.left, 0.01f)
        assertEquals(0.5f, ndc.right, 0.01f)
        assertEquals(-0.5f, ndc.bottom, 0.01f)
        assertEquals(0.5f, ndc.top, 0.01f)
    }

    @Test
    fun media3EffectFactory_buildsFullShaderAndOverlayPipeline() {
        val clip = VideoClipSegment(
            sourceUri = "content://media/video/202",
            fileName = "clip.mp4",
            sourceDurationMs = 8_000L,
            speedMultiplier = 0.5f,
            rotationDegrees = 90,
            flipHorizontal = true
        )
        val state = VideoEditorState(
            clips = listOf(clip),
            aspectRatio = VideoAspectRatio.SQUARE_1_1,
            cropRect = CropRectNormalized(0.1f, 0.1f, 0.9f, 0.9f),
            adjustments = ColorAdjustments(
                brightness = 0.15f,
                contrast = 0.2f,
                saturation = 0.4f,
                hueDegrees = 20f,
                filterPreset = VideoFilterPreset.NOIR_BW
            ),
            textOverlays = listOf(TextOverlayItem(text = "NOVA Edit")),
            stickerOverlays = listOf(StickerOverlayItem(emoji = "⚡", label = "Bolt")),
            watermark = WatermarkConfig(enabled = true, text = "@nova_creator", position = WatermarkPosition.TOP_LEFT)
        )

        val built = Media3VideoEffectFactory.buildClipEffects(
            clip = clip,
            state = state,
            targetWidth = 1080,
            targetHeight = 1080,
            includeGlobalOverlays = true
        )

        assertTrue(built.audioProcessors.isNotEmpty())
        assertTrue(built.videoEffects.any { it is ScaleAndRotateTransformation })
        assertTrue(built.videoEffects.any { it is Crop })
        assertTrue(built.videoEffects.any { it is RgbFilter })
        assertTrue(built.videoEffects.any { it is Brightness })
        assertTrue(built.videoEffects.any { it is Contrast })
        assertTrue(built.videoEffects.any { it is HslAdjustment })
        assertTrue(built.videoEffects.any { it is Presentation })
        assertTrue(built.videoEffects.any { it is OverlayEffect })
    }

    @Test
    fun volumeAudioProcessor_scalesAndMutes16BitPcmSamples() {
        val processor = VolumeAudioProcessor(0.5f)
        val configured = processor.configure(
            AudioProcessor.AudioFormat(44100, 1, C.ENCODING_PCM_16BIT)
        )
        assertEquals(AudioFormat.ENCODING_PCM_16BIT, configured.encoding)
        processor.flush()

        val input = ByteBuffer.allocateDirect(4).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(1000)
            putShort(-2000)
            flip()
        }
        processor.queueInput(input)
        val out = processor.output.order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(500.toShort(), out.short)
        assertEquals((-1000).toShort(), out.short)

        // Muting zeroes out PCM buffer cleanly
        processor.setVolumeGain(0f)
        processor.flush()
        val input2 = ByteBuffer.allocateDirect(4).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(1234)
            putShort(-5678)
            flip()
        }
        processor.queueInput(input2)
        val mutedOut = processor.output.order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0.toShort(), mutedOut.short)
        assertEquals(0.toShort(), mutedOut.short)
    }

    @Test
    fun videoEditorScreen_emptyStateAndToolTabs_renderInteractiveControls() {
        val vm = VideoEditorViewModel(VideoRepository(FirebaseFirestore.getInstance()))

        composeRule.setContent {
            View1onTheme(darkTheme = true) {
                VideoEditorScreen(
                    viewModel = vm,
                    myChannel = null,
                    currentUserId = "uid_editor",
                    publicUserId = "@creator",
                    uploadsEnabled = true,
                    onBack = {},
                    onPublishedWatchVideo = {}
                )
            }
        }

        composeRule.onNodeWithText("NOVA Video Studio").assertIsDisplayed()
        composeRule.onNodeWithTag("editor_empty_gallery_button").assertIsDisplayed()
        composeRule.onNodeWithTag("editor_empty_camera_button").assertIsDisplayed()

        // Switch across editing tool tabs and verify each real panel renders cleanly
        vm.selectToolTab(EditorToolTab.CROP_RATIO)
        composeRule.onNodeWithTag("aspect_chip_9:16").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("aspect_chip_16:9").assertIsDisplayed()
        composeRule.onNodeWithTag("aspect_chip_1:1").performClick()
        assertEquals(VideoAspectRatio.SQUARE_1_1, vm.state.value.aspectRatio)

        vm.selectToolTab(EditorToolTab.FILTERS)
        composeRule.onNodeWithTag("filter_preset_cyber_neon").performScrollTo().performClick()
        assertEquals(VideoFilterPreset.CYBER_NEON, vm.state.value.adjustments.filterPreset)

        vm.selectToolTab(EditorToolTab.TEXT)
        composeRule.onNodeWithTag("editor_text_input").performScrollTo().assertIsDisplayed()
        vm.addTextOverlay("NOVA 4K", 0xFFFFFFFF.toInt(), true, 28f)
        assertEquals(1, vm.state.value.textOverlays.size)

        vm.selectToolTab(EditorToolTab.STICKERS)
        composeRule.onNodeWithTag("sticker_add_Fire").performScrollTo().performClick()
        assertEquals(1, vm.state.value.stickerOverlays.size)

        vm.setExportResolution(ExportResolution.HD_720P)
        assertEquals(ExportResolution.HD_720P, vm.state.value.exportResolution)
        vm.setExportQuality(ExportQuality.ULTRA)
        assertEquals(ExportQuality.ULTRA, vm.state.value.exportQuality)
        assertFalse(vm.state.value.isPublishing)

        // Verify Audio & Adjust panels render licensed tracks and temperature controls
        vm.selectToolTab(EditorToolTab.AUDIO)
        composeRule.onNodeWithTag("licensed_music_nova_midnight_pulse").performScrollTo().assertIsDisplayed()

        vm.selectToolTab(EditorToolTab.TEXT)
        composeRule.onNodeWithTag("font_style_serif_classic").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun novaEditorEnhancements_temperatureShaderOriginalResLicensedWavAndDraftStore_work() = runBlocking {
        // 1. Original resolution scaling aligns to even bounds
        val (origW, origH) = VideoAspectRatio.LANDSCAPE_16_9.outputDimensions(
            ExportResolution.ORIGINAL,
            sourceWidth = 1440,
            sourceHeight = 1440
        )
        assertEquals(0, origW % 2)
        assertEquals(0, origH % 2)
        assertEquals(1440, origH)
        assertTrue(origW > origH)
        assertTrue(ExportQuality.ULTRA.bitrateFor(ExportResolution.ORIGINAL) > ExportQuality.STANDARD.bitrateFor(ExportResolution.ORIGINAL))

        // 2. Temperature + Bright/Contrast filters produce Media3 RgbAdjustment + Brightness/Contrast effects
        val colorEffects = Media3VideoEffectFactory.buildColorEffects(
            ColorAdjustments(
                temperature = 0.65f,
                filterPreset = VideoFilterPreset.BRIGHT
            )
        )
        assertTrue(colorEffects.any { it is RgbAdjustment })
        assertTrue(colorEffects.any { it is Brightness })
        assertTrue(colorEffects.any { it is Contrast })

        // 3. Timed text visibility + font styles
        val timedOverlay = TextOverlayItem(
            text = "Intro Beat",
            fontStyle = EditorFontStyle.MONO_TECH,
            startMs = 1_000L,
            endMs = 3_500L
        )
        assertFalse(timedOverlay.isVisibleAt(500L))
        assertTrue(timedOverlay.isVisibleAt(2_000L))
        assertFalse(timedOverlay.isVisibleAt(4_000L))

        // 4. Licensed NOVA track synthesizer writes valid RIFF/WAVE PCM file
        val trackUri = NovaMusicSynthesizer.getOrCreateTrackUri(
            appContext,
            NovaMusicSynthesizer.LICENSED_TRACKS.first(),
            durationSeconds = 6
        )
        val wavFile = File(trackUri.path!!)
        assertTrue(wavFile.exists())
        assertTrue(wavFile.length() > 44_100L)
        val header = wavFile.inputStream().use { it.readNBytes(12) }
        assertEquals("RIFF", String(header, 0, 4))
        assertEquals("WAVE", String(header, 8, 4))

        // 5. Draft store save/load/clear + ViewModel discard preserves source clip URI
        val savedState = VideoEditorState(
            aspectRatio = VideoAspectRatio.LANDSCAPE_16_9,
            adjustments = ColorAdjustments(temperature = -0.4f, filterPreset = VideoFilterPreset.CONTRAST),
            textOverlays = listOf(timedOverlay),
            exportResolution = ExportResolution.ORIGINAL,
            exportQuality = ExportQuality.ULTRA,
            caption = "Draft Test"
        )
        EditorDraftStore.saveDraft(appContext, savedState)
        assertTrue(EditorDraftStore.hasDraft(appContext))
        val restored = EditorDraftStore.loadDraft(appContext)
        assertNotNull(restored)
        assertEquals(VideoAspectRatio.LANDSCAPE_16_9, restored!!.aspectRatio)
        assertEquals(-0.4f, restored.adjustments.temperature, 0.01f)
        assertEquals(ExportResolution.ORIGINAL, restored.exportResolution)
        assertEquals(ExportQuality.ULTRA, restored.exportQuality)
        assertEquals("Intro Beat", restored.textOverlays.first().text)

        val vm = VideoEditorViewModel(VideoRepository(FirebaseFirestore.getInstance()))
        vm.restoreSavedDraft(appContext)
        assertEquals(VideoFilterPreset.CONTRAST, vm.state.value.adjustments.filterPreset)
        vm.discardEdits(appContext)
        assertFalse(EditorDraftStore.hasDraft(appContext))
        assertEquals(VideoFilterPreset.NONE, vm.state.value.adjustments.filterPreset)
        assertTrue(vm.state.value.textOverlays.isEmpty())
    }

    @Test
    fun timelineLanes_clickableAudioAndTextBlocks_andViewModelNotice_work() {
        val vm = VideoEditorViewModel(VideoRepository(FirebaseFirestore.getInstance()))
        vm.reportNotice("Camera permission is required to record video.")
        assertEquals("Camera permission is required to record video.", vm.state.value.statusNotice)
        vm.clearStatusNotice()
        assertNull(vm.state.value.statusNotice)

        val clip = VideoClipSegment(
            sourceUri = "content://media/video/505",
            fileName = "demo_clip.mp4",
            sourceDurationMs = 10_000L,
            trimStartMs = 0L,
            trimEndMs = 10_000L
        )
        val timedText = TextOverlayItem(
            id = "txt_1",
            text = "Drop Hook",
            startMs = 2_400L,
            endMs = 6_000L
        )
        val editorState = VideoEditorState(
            clips = listOf(clip),
            textOverlays = listOf(timedText),
            activeToolTab = EditorToolTab.MEDIA
        )

        var selectedTab = editorState.activeToolTab
        var scrubbedMs = 0L

        composeRule.setContent {
            View1onTheme(darkTheme = true) {
                VideoEditorTimelineBar(
                    state = editorState,
                    onSelectClip = {},
                    onRemoveClip = {},
                    onAddMergeClip = {},
                    onSplitAtPlayhead = {},
                    onUpdateTrim = { _, _ -> },
                    onScrubPlayhead = { scrubbedMs = it },
                    onAudioLaneClick = { selectedTab = EditorToolTab.AUDIO },
                    onTextBlockClick = { item ->
                        selectedTab = EditorToolTab.TEXT
                        scrubbedMs = item.startMs
                    }
                )
            }
        }

        composeRule.onNodeWithTag("timeline_audio_lane").performClick()
        assertEquals(EditorToolTab.AUDIO, selectedTab)

        composeRule.onNodeWithText("Drop Hook").performClick()
        assertEquals(EditorToolTab.TEXT, selectedTab)
        assertEquals(2_400L, scrubbedMs)
    }

    @Test
    fun publishAndExportGuards_preventInvalidPublishAndEmptyExport() {
        val vm = VideoEditorViewModel(VideoRepository(FirebaseFirestore.getInstance()))

        // Publishing before exporting produces clear actionable error
        vm.publishExportedToFeed(
            context = appContext,
            ownerUid = "uid_123",
            publicUserId = "@creator",
            creatorName = "Creator",
            creatorAvatarUrl = null,
            uploadsEnabled = true
        )
        assertEquals("Export your edited video first before publishing.", vm.state.value.publishError)
        assertFalse(vm.state.value.isPublishing)

        // Exporting with no clips enters Error state cleanly
        vm.startExport(appContext)
        assertTrue(vm.state.value.exportState is com.example.editor.ExportPipelineState.Error)

        // Cancelling resets export state safely
        vm.cancelExport()
        assertTrue(vm.state.value.exportState is com.example.editor.ExportPipelineState.Idle)
        assertEquals("Export cancelled. Original clips preserved.", vm.state.value.statusNotice)
    }
}
