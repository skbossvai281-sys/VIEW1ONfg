package com.view1on.plugins

import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Typeface
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.activity.result.ActivityResult
import androidx.annotation.OptIn
import androidx.core.content.FileProvider
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Brightness
import androidx.media3.effect.CanvasOverlay
import androidx.media3.effect.Contrast
import androidx.media3.effect.Crop
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbAdjustment
import androidx.media3.effect.RgbFilter
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.getcapacitor.JSArray
import com.getcapacitor.JSObject
import com.getcapacitor.PermissionState
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.ActivityCallback
import com.getcapacitor.annotation.CapacitorPlugin
import com.getcapacitor.annotation.Permission
import com.getcapacitor.annotation.PermissionCallback
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Native Android Capacitor plugin powered by Jetpack Media3 Transformer.
 * Handles Gallery picking, Camera video capture, multi-clip hardware MP4 rendering,
 * live export progress events, cancellation, and scoped MediaStore Gallery saving.
 */
@CapacitorPlugin(
    name = "NovaVideoEditor",
    permissions = [
        Permission(strings = [Manifest.permission.CAMERA], alias = "camera")
    ]
)
class NovaVideoEditorPlugin : Plugin() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeTransformer: Transformer? = null
    private var activeOutputFile: File? = null
    private var progressRunnable: Runnable? = null
    private var pendingCameraUri: Uri? = null

    @PluginMethod
    fun pickVideoFromGallery(call: PluginCall) {
        val intent = Intent(MediaStore.ACTION_PICK_IMAGES).apply {
            type = "video/*"
        }
        val fallbackIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "video/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        val targetIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            intent.resolveActivity(context.packageManager) != null
        ) {
            intent
        } else {
            fallbackIntent
        }
        startActivityForResult(call, targetIntent, "handleGalleryVideoResult")
    }

    @ActivityCallback
    private fun handleGalleryVideoResult(call: PluginCall?, result: ActivityResult) {
        if (call == null) return
        if (result.resultCode != Activity.RESULT_OK) {
            call.reject("Video selection cancelled.")
            return
        }
        val uri = result.data?.data
        if (uri == null) {
            call.reject("No video returned from gallery.")
            return
        }
        runCatching {
            val cached = copyUriToCache(uri, "gallery")
            call.resolve(buildPickedResponse(cached.uri, cached.name, cached.mimeType, cached.sizeBytes))
        }.onFailure { err ->
            call.reject(err.localizedMessage ?: "Unable to read gallery video.")
        }
    }

    @PluginMethod
    fun recordVideoWithCamera(call: PluginCall) {
        if (getPermissionState("camera") != PermissionState.GRANTED) {
            requestPermissionForAlias("camera", call, "handleCameraPermissionResult")
            return
        }
        launchCameraCapture(call)
    }

    @PermissionCallback
    private fun handleCameraPermissionResult(call: PluginCall) {
        if (getPermissionState("camera") == PermissionState.GRANTED) {
            launchCameraCapture(call)
        } else {
            call.reject("Camera permission is required to record video.")
        }
    }

    private fun launchCameraCapture(call: PluginCall) {
        runCatching {
            val captureDir = File(context.cacheDir, "nova_captures").apply { mkdirs() }
            val outFile = File(captureDir, "NOVA_CAM_${System.currentTimeMillis()}.mp4")
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile
            )
            pendingCameraUri = contentUri
            val intent = Intent(MediaStore.ACTION_VIDEO_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, contentUri)
                putExtra(MediaStore.EXTRA_VIDEO_QUALITY, 1)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
            startActivityForResult(call, intent, "handleCameraVideoResult")
        }.onFailure { err ->
            call.reject(err.localizedMessage ?: "Camera unavailable.")
        }
    }

    @ActivityCallback
    private fun handleCameraVideoResult(call: PluginCall?, result: ActivityResult) {
        if (call == null) return
        val uri = result.data?.data ?: pendingCameraUri
        pendingCameraUri = null
        if (result.resultCode != Activity.RESULT_OK || uri == null) {
            call.reject("Camera recording cancelled.")
            return
        }
        runCatching {
            val cached = copyUriToCache(uri, "camera")
            call.resolve(buildPickedResponse(cached.uri, cached.name, cached.mimeType, cached.sizeBytes))
        }.onFailure { err ->
            call.reject(err.localizedMessage ?: "Failed to read recorded camera video.")
        }
    }

    @OptIn(UnstableApi::class)
    @PluginMethod
    fun exportVideoComposition(call: PluginCall) {
        val clipsArray = call.getArray("clips") ?: JSArray()
        if (clipsArray.length() == 0) {
            call.reject("Select or record at least one video clip before exporting.")
            return
        }

        val aspectRatio = call.getString("aspectRatio") ?: "9:16"
        val resolution = call.getString("resolution") ?: "1080p"
        val quality = call.getString("quality") ?: "high"
        val cropInset = (call.getDouble("cropInset") ?: 0.0).toFloat().coerceIn(0f, 0.35f)
        val filterPreset = call.getString("filterPreset") ?: "none"
        val brightness = (call.getDouble("brightness") ?: 0.0).toFloat()
        val contrast = (call.getDouble("contrast") ?: 0.0).toFloat()
        val saturation = (call.getDouble("saturation") ?: 0.0).toFloat()
        val temperature = (call.getDouble("temperature") ?: 0.0).toFloat()
        val hueDeg = (call.getDouble("hueDeg") ?: 0.0).toFloat()
        val originalVolume = (call.getDouble("originalVolume") ?: 1.0).toFloat().coerceIn(0f, 2f)
        val muteOriginal = call.getBoolean("muteOriginal") == true || originalVolume <= 0.01f
        val musicUri = call.getString("musicUri")
        val musicBase64 = call.getString("musicBase64")
        val musicVolume = (call.getDouble("musicVolume") ?: 0.65).toFloat().coerceIn(0f, 2f)
        val watermarkEnabled = call.getBoolean("watermarkEnabled") != false
        val watermarkText = (call.getString("watermarkText") ?: "NOVA Studio").take(60)
        val watermarkOpacity = (call.getDouble("watermarkOpacity") ?: 0.75).toFloat().coerceIn(0.15f, 1f)
        val watermarkCorner = call.getString("watermarkCorner") ?: "bottom_right"
        val textOverlays = parseTextOverlays(call.getArray("textOverlays"))
        val stickerOverlays = parseStickerOverlays(call.getArray("stickerOverlays"))

        val firstClipUriStr = clipsArray.optJSONObject(0)?.optString("uri")
        val (targetW, targetH) = resolveDimensions(aspectRatio, resolution, firstClipUriStr)
        val resolutionLabel = "${resolution.uppercase()} (${targetW}x${targetH})"
        val targetBitrate = resolveBitrate(resolution, quality)

        val exportDir = File(context.cacheDir, "nova_exports").apply { mkdirs() }
        val outFile = File(exportDir, "NOVA_EXPORT_${System.currentTimeMillis()}.mp4")
        if (outFile.exists()) outFile.delete()
        activeOutputFile = outFile

        mainHandler.post {
            runCatching {
                var cumulativeMs = 0L
                val editedItems = mutableListOf<EditedMediaItem>()

                for (i in 0 until clipsArray.length()) {
                    val obj = clipsArray.getJSONObject(i)
                    val uriStr = obj.optString("uri")
                    require(uriStr.isNotBlank()) { "Clip URI missing at index $i" }
                    val trimStartMs = obj.optLong("trimStartMs", 0L).coerceAtLeast(0L)
                    val trimEndMs = obj.optLong("trimEndMs", 4000L).coerceAtLeast(trimStartMs + 200L)
                    val speed = obj.optDouble("speed", 1.0).toFloat().coerceIn(0.25f, 3f)
                    val rotationDeg = ((obj.optInt("rotationDeg", 0) % 360) + 360) % 360
                    val flipH = obj.optBoolean("flipH", false)
                    val flipV = obj.optBoolean("flipV", false)

                    val mediaItem = MediaItem.Builder()
                        .setUri(Uri.parse(uriStr))
                        .setClippingConfiguration(
                            MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionMs(trimStartMs)
                                .setEndPositionMs(trimEndMs)
                                .build()
                        )
                        .build()

                    val clipAudio = mutableListOf<AudioProcessor>()
                    val clipVideo = mutableListOf<Effect>()

                    if (abs(speed - 1f) > 0.02f) {
                        val pair = Effects.createExperimentalSpeedChangingEffect(
                            object : SpeedProvider {
                                override fun getSpeed(timeUs: Long): Float = speed
                                override fun getNextSpeedChangeTimeUs(timeUs: Long): Long = C.TIME_UNSET
                            }
                        )
                        clipAudio.add(pair.first)
                        clipVideo.add(pair.second)
                    }

                    if (!muteOriginal && abs(originalVolume - 1f) > 0.02f) {
                        clipAudio.add(GainAudioProcessor(originalVolume))
                    }

                    if (flipH || flipV) {
                        clipVideo.add(
                            ScaleAndRotateTransformation.Builder()
                                .setScale(if (flipH) -1f else 1f, if (flipV) -1f else 1f)
                                .build()
                        )
                    }
                    if (rotationDeg != 0) {
                        clipVideo.add(
                            ScaleAndRotateTransformation.Builder()
                                .setRotationDegrees((360 - rotationDeg).toFloat())
                                .build()
                        )
                    }

                    if (cropInset > 0.005f) {
                        val minX = -1f + cropInset * 2f
                        val maxX = 1f - cropInset * 2f
                        clipVideo.add(Crop(minX, maxX, minX, maxX))
                    }

                    clipVideo.addAll(
                        buildColorEffects(filterPreset, brightness, contrast, saturation, temperature, hueDeg)
                    )

                    clipVideo.add(
                        Presentation.createForWidthAndHeight(
                            targetW,
                            targetH,
                            Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
                        )
                    )

                    if (textOverlays.isNotEmpty() || stickerOverlays.isNotEmpty() || (watermarkEnabled && watermarkText.isNotBlank())) {
                        val offsetMs = cumulativeMs
                        val overlay = object : CanvasOverlay(true) {
                            override fun configure(videoSize: Size) {
                                setCanvasSize(targetW, targetH)
                            }

                            override fun onDraw(canvas: Canvas, presentationTimeUs: Long) {
                                canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                                val timelineSec = (offsetMs + presentationTimeUs / 1000L) / 1000.0
                                drawOverlays(
                                    canvas = canvas,
                                    width = canvas.width.coerceAtLeast(targetW),
                                    height = canvas.height.coerceAtLeast(targetH),
                                    timelineSec = timelineSec,
                                    textOverlays = textOverlays,
                                    stickerOverlays = stickerOverlays,
                                    watermarkEnabled = watermarkEnabled,
                                    watermarkText = watermarkText,
                                    watermarkOpacity = watermarkOpacity,
                                    watermarkCorner = watermarkCorner
                                )
                            }
                        }
                        clipVideo.add(OverlayEffect(listOf(overlay)))
                    }

                    cumulativeMs += (((trimEndMs - trimStartMs) / speed).toLong()).coerceAtLeast(250L)
                    editedItems.add(
                        EditedMediaItem.Builder(mediaItem)
                            .setRemoveAudio(muteOriginal)
                            .setEffects(Effects(clipAudio, clipVideo))
                            .build()
                    )
                }

                val sequences = mutableListOf(EditedMediaItemSequence.Builder(editedItems).build())
                val resolvedMusicUri: Uri? = when {
                    !musicBase64.isNullOrBlank() -> {
                        val audioFile = File(exportDir, "nova_bgm_${System.currentTimeMillis()}.wav")
                        val bytes = android.util.Base64.decode(musicBase64, android.util.Base64.DEFAULT)
                        FileOutputStream(audioFile).use { it.write(bytes) }
                        Uri.fromFile(audioFile)
                    }
                    !musicUri.isNullOrBlank() && !musicUri.startsWith("blob:") -> Uri.parse(musicUri)
                    else -> null
                }
                if (resolvedMusicUri != null && musicVolume > 0.01f) {
                    val mItem = MediaItem.fromUri(resolvedMusicUri)
                    val mEdited = EditedMediaItem.Builder(mItem)
                        .setRemoveVideo(true)
                        .setEffects(Effects(listOf(GainAudioProcessor(musicVolume)), emptyList()))
                        .build()
                    sequences.add(
                        EditedMediaItemSequence.Builder(listOf(mEdited))
                            .setIsLooping(true)
                            .build()
                    )
                }

                val composition = Composition.Builder(sequences).build()
                val encoderFactory = DefaultEncoderFactory.Builder(context)
                    .setRequestedVideoEncoderSettings(
                        VideoEncoderSettings.Builder().setBitrate(targetBitrate).build()
                    )
                    .setEnableFallback(true)
                    .build()

                val progressHolder = ProgressHolder()
                val totalDurationSec = max(1, (cumulativeMs / 1000L).toInt())

                val transformer = Transformer.Builder(context)
                    .setLooper(Looper.getMainLooper())
                    .setEncoderFactory(encoderFactory)
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .addListener(
                        object : Transformer.Listener {
                            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                stopProgressPolling()
                                activeTransformer = null
                                activeOutputFile = null
                                val res = JSObject().apply {
                                    put("fileUri", Uri.fromFile(outFile).toString())
                                    put("mimeType", "video/mp4")
                                    put("sizeBytes", outFile.length())
                                    put("durationSeconds", totalDurationSec)
                                    put("resolutionLabel", resolutionLabel)
                                }
                                call.resolve(res)
                            }

                            override fun onError(
                                composition: Composition,
                                exportResult: ExportResult,
                                exportException: ExportException
                            ) {
                                stopProgressPolling()
                                activeTransformer = null
                                runCatching { outFile.delete() }
                                activeOutputFile = null
                                call.reject(
                                    exportException.localizedMessage
                                        ?: "Native Media3 encoding error (${exportException.errorCode})."
                                )
                            }
                        }
                    )
                    .build()

                activeTransformer = transformer
                transformer.start(composition, outFile.absolutePath)

                val pollTask = object : Runnable {
                    override fun run() {
                        val active = activeTransformer ?: return
                        val state = active.getProgress(progressHolder)
                        if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                            val ev = JSObject().apply {
                                put("fraction", (progressHolder.progress / 100.0).coerceIn(0.05, 0.99))
                                put("label", "Media3 Rendering ${resolution.uppercase()} (${progressHolder.progress}%)")
                            }
                            notifyListeners("exportProgress", ev)
                        }
                        mainHandler.postDelayed(this, 120L)
                    }
                }
                progressRunnable = pollTask
                mainHandler.postDelayed(pollTask, 120L)
            }.onFailure { err ->
                stopProgressPolling()
                activeTransformer = null
                runCatching { outFile.delete() }
                activeOutputFile = null
                call.reject(err.localizedMessage ?: "Failed to initialize Media3 export.")
            }
        }
    }

    @OptIn(UnstableApi::class)
    @PluginMethod
    fun cancelExport(call: PluginCall) {
        mainHandler.post {
            stopProgressPolling()
            runCatching { activeTransformer?.cancel() }
            activeTransformer = null
            activeOutputFile?.let { runCatching { it.delete() } }
            activeOutputFile = null
            call.resolve()
        }
    }

    @PluginMethod
    fun saveToGallery(call: PluginCall) {
        val fileUriStr = call.getString("fileUri")
        val album = (call.getString("album") ?: "NOVA").replace(Regex("[^A-Za-z0-9_-]"), "")
            .ifBlank { "NOVA" }
        if (fileUriStr.isNullOrBlank()) {
            call.reject("Missing exported file URI.")
            return
        }
        val sourcePath = Uri.parse(fileUriStr).path ?: fileUriStr
        val sourceFile = File(sourcePath)
        if (!sourceFile.exists() || sourceFile.length() == 0L) {
            call.reject("Exported video file not found.")
            return
        }

        runCatching {
            val fileName = "NOVA_Edit_${System.currentTimeMillis()}.mp4"
            val savedUri: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/$album")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val itemUri = resolver.insert(collection, values) ?: error("Unable to insert MediaStore entry.")
                resolver.openOutputStream(itemUri)?.use { out ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(out, 64 * 1024)
                    }
                } ?: error("Unable to write video stream to gallery.")
                resolver.update(itemUri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
                itemUri
            } else {
                val targetDir = File(
                    context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir,
                    album
                ).apply { mkdirs() }
                val destFile = File(targetDir, fileName)
                FileInputStream(sourceFile).use { input ->
                    FileOutputStream(destFile).use { out -> input.copyTo(out, 64 * 1024) }
                }
                MediaScannerConnection.scanFile(context, arrayOf(destFile.absolutePath), arrayOf("video/mp4"), null)
                Uri.fromFile(destFile)
            }
            call.resolve(JSObject().put("savedUri", savedUri.toString()))
        }.onFailure { err ->
            call.reject(err.localizedMessage ?: "Failed to save video to Gallery.")
        }
    }

    private fun stopProgressPolling() {
        progressRunnable?.let { mainHandler.removeCallbacks(it) }
        progressRunnable = null
    }

    private data class CachedMedia(val uri: Uri, val name: String, val mimeType: String, val sizeBytes: Long)

    private fun copyUriToCache(sourceUri: Uri, prefix: String): CachedMedia {
        val resolver = context.contentResolver
        val mime = resolver.getType(sourceUri) ?: "video/mp4"
        var displayName = "nova_${prefix}_${System.currentTimeMillis()}.mp4"
        resolver.query(sourceUri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) displayName = cursor.getString(idx) ?: displayName
            }
        }
        val cacheDir = File(context.cacheDir, "nova_imports").apply { mkdirs() }
        val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val destFile = File(cacheDir, "${System.currentTimeMillis()}_$safeName")
        resolver.openInputStream(sourceUri)?.use { input ->
            FileOutputStream(destFile).use { out -> input.copyTo(out, 64 * 1024) }
        } ?: error("Unable to open video stream.")
        return CachedMedia(
            uri = Uri.fromFile(destFile),
            name = safeName,
            mimeType = mime,
            sizeBytes = destFile.length()
        )
    }

    private fun buildPickedResponse(uri: Uri, name: String, mimeType: String, sizeBytes: Long): JSObject {
        val uriStr = uri.toString()
        val filePath = uri.path ?: uriStr
        val webPath = Uri.fromFile(File(filePath)).toString()
        return JSObject().apply {
            put("uri", uriStr)
            put("webPath", webPath)
            put("name", name)
            put("mimeType", mimeType)
            put("sizeBytes", sizeBytes)
        }
    }

    private fun resolveDimensions(aspect: String, resolution: String, firstClipUriStr: String? = null): Pair<Int, Int> {
        if (resolution == "original" && !firstClipUriStr.isNullOrBlank()) {
            val dims = runCatching {
                val retriever = android.media.MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, Uri.parse(firstClipUriStr))
                    val sw = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    val sh = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    sw to sh
                } finally {
                    runCatching { retriever.release() }
                }
            }.getOrNull()
            if (dims != null && dims.first > 0 && dims.second > 0) {
                val shortSide = minOf(dims.first, dims.second).coerceIn(480, 2160)
                val alignedShort = (shortSide / 2) * 2
                val alignedLong = (((alignedShort * 16f / 9f).toInt()) / 2) * 2
                return when (aspect) {
                    "16:9" -> alignedLong to alignedShort
                    "1:1" -> alignedShort to alignedShort
                    else -> alignedShort to alignedLong
                }
            }
        }
        val shortEdge = if (resolution == "720p") 720 else 1080
        val longEdge = if (resolution == "720p") 1280 else 1920
        return when (aspect) {
            "16:9" -> longEdge to shortEdge
            "1:1" -> shortEdge to shortEdge
            else -> shortEdge to longEdge
        }
    }

    private fun resolveBitrate(resolution: String, quality: String): Int {
        return when (quality) {
            "standard" -> when (resolution) {
                "720p" -> 3_000_000
                "original" -> 6_000_000
                else -> 5_500_000
            }
            "ultra" -> when (resolution) {
                "720p" -> 8_000_000
                "original" -> 16_000_000
                else -> 14_000_000
            }
            else -> when (resolution) {
                "720p" -> 5_000_000
                "original" -> 10_000_000
                else -> 9_000_000
            }
        }
    }

    @OptIn(UnstableApi::class)
    private fun buildColorEffects(
        preset: String,
        brightness: Float,
        contrast: Float,
        saturation: Float,
        temperature: Float,
        hueDeg: Float
    ): List<Effect> {
        val effects = mutableListOf<Effect>()
        var extraB = 0f
        var extraC = 0f
        var extraS = 0f
        var extraT = 0f
        var extraH = 0f
        var grayscale = false

        when (preset) {
            "cyber_neon" -> { extraC += 0.2f; extraS += 38f; extraH += 18f }
            "vivid" -> { extraB += 0.05f; extraC += 0.16f; extraS += 46f }
            "warm_sunset" -> { extraB += 0.04f; extraS += 24f; extraT += 0.35f; extraH -= 10f }
            "cool_ice" -> { extraC += 0.1f; extraS -= 12f; extraT -= 0.35f; extraH += 14f }
            "noir_bw" -> { grayscale = true; extraC += 0.28f }
            "cinema_gold" -> { extraB -= 0.03f; extraC += 0.24f; extraS += 12f; extraT += 0.18f; extraH -= 10f }
            "retro_vhs" -> { extraB += 0.06f; extraC -= 0.08f; extraS -= 22f; extraT += 0.14f; extraH -= 12f }
            "bright" -> { extraB += 0.22f; extraC += 0.08f; extraS += 10f }
            "contrast" -> { extraC += 0.36f; extraS += 14f }
        }

        if (grayscale) effects.add(RgbFilter.createGrayscaleFilter())

        val totalT = (temperature + extraT).coerceIn(-1f, 1f)
        if (abs(totalT) > 0.02f) {
            effects.add(
                RgbAdjustment.Builder()
                    .setRedScale((1f + totalT * 0.28f).coerceIn(0.65f, 1.38f))
                    .setGreenScale((1f + (if (totalT > 0f) totalT * 0.06f else 0f)).coerceIn(0.85f, 1.12f))
                    .setBlueScale((1f - totalT * 0.26f).coerceIn(0.65f, 1.38f))
                    .build()
            )
        }

        val totalB = (brightness + extraB).coerceIn(-0.85f, 0.85f)
        if (abs(totalB) > 0.01f) effects.add(Brightness(totalB))

        val totalC = (contrast + extraC).coerceIn(-0.85f, 0.85f)
        if (abs(totalC) > 0.01f) effects.add(Contrast(totalC))

        val totalS = (saturation * 100f + extraS).coerceIn(-100f, 100f)
        val totalH = (hueDeg + extraH).coerceIn(-180f, 180f)
        if (abs(totalS) > 0.5f || abs(totalH) > 0.5f) {
            val hsl = HslAdjustment.Builder()
            if (abs(totalH) > 0.5f) hsl.adjustHue(totalH)
            if (abs(totalS) > 0.5f) hsl.adjustSaturation(totalS)
            effects.add(hsl.build())
        }
        return effects
    }

    private data class TextOverlaySpec(
        val text: String,
        val colorArgb: Int,
        val pillBg: Boolean,
        val fontSize: Float,
        val fontStyle: String,
        val startSec: Double,
        val endSec: Double,
        val x: Float,
        val y: Float
    )

    private data class StickerOverlaySpec(
        val emoji: String,
        val scale: Float,
        val x: Float,
        val y: Float
    )

    private fun parseTextOverlays(arr: JSArray?): List<TextOverlaySpec> {
        if (arr == null) return emptyList()
        val list = mutableListOf<TextOverlaySpec>()
        for (i in 0 until arr.length()) {
            val o: JSONObject = arr.optJSONObject(i) ?: continue
            val text = o.optString("text").trim()
            if (text.isEmpty()) continue
            val colorInt = runCatching { Color.parseColor(o.optString("color", "#FFFFFF")) }
                .getOrDefault(Color.WHITE)
            list.add(
                TextOverlaySpec(
                    text = text,
                    colorArgb = colorInt,
                    pillBg = o.optBoolean("pillBg", true),
                    fontSize = o.optDouble("fontSize", 26.0).toFloat(),
                    fontStyle = o.optString("fontStyle", "sans"),
                    startSec = o.optDouble("startSec", 0.0),
                    endSec = o.optDouble("endSec", 9999.0),
                    x = o.optDouble("x", 0.5).toFloat().coerceIn(0.08f, 0.92f),
                    y = o.optDouble("y", 0.72).toFloat().coerceIn(0.08f, 0.92f)
                )
            )
        }
        return list
    }

    private fun parseStickerOverlays(arr: JSArray?): List<StickerOverlaySpec> {
        if (arr == null) return emptyList()
        val list = mutableListOf<StickerOverlaySpec>()
        for (i in 0 until arr.length()) {
            val o: JSONObject = arr.optJSONObject(i) ?: continue
            val emoji = o.optString("emoji").trim()
            if (emoji.isEmpty()) continue
            list.add(
                StickerOverlaySpec(
                    emoji = emoji,
                    scale = o.optDouble("scale", 1.0).toFloat().coerceIn(0.4f, 3f),
                    x = o.optDouble("x", 0.5).toFloat().coerceIn(0.08f, 0.92f),
                    y = o.optDouble("y", 0.35).toFloat().coerceIn(0.08f, 0.92f)
                )
            )
        }
        return list
    }

    private fun drawOverlays(
        canvas: Canvas,
        width: Int,
        height: Int,
        timelineSec: Double,
        textOverlays: List<TextOverlaySpec>,
        stickerOverlays: List<StickerOverlaySpec>,
        watermarkEnabled: Boolean,
        watermarkText: String,
        watermarkOpacity: Float,
        watermarkCorner: String
    ) {
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(180, 16, 17, 34) }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(220, 124, 58, 237)
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }

        textOverlays.forEach { item ->
            if (timelineSec < item.startSec || timelineSec > item.endSec) return@forEach
            textPaint.typeface = when (item.fontStyle) {
                "serif" -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
                "mono" -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                "italic" -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC)
                else -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val textSizePx = item.fontSize * (width / 420f)
            textPaint.textSize = textSizePx
            textPaint.color = item.colorArgb
            val cx = item.x * width
            val cy = item.y * height
            val tw = textPaint.measureText(item.text)
            if (item.pillBg) {
                val fm = textPaint.fontMetrics
                val rect = RectF(
                    cx - tw / 2f - 24f,
                    cy + fm.ascent - 14f,
                    cx + tw / 2f + 24f,
                    cy + fm.descent + 14f
                )
                canvas.drawRoundRect(rect, 18f, 18f, bgPaint)
                canvas.drawRoundRect(rect, 18f, 18f, borderPaint)
            }
            canvas.drawText(item.text, cx, cy, textPaint)
        }

        val stickerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        stickerOverlays.forEach { st ->
            stickerPaint.textSize = 54f * st.scale * (width / 720f)
            canvas.drawText(st.emoji, st.x * width, st.y * height, stickerPaint)
        }

        if (watermarkEnabled && watermarkText.isNotBlank()) {
            val wmPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb((watermarkOpacity * 255).roundToInt().coerceIn(40, 255), 248, 250, 252)
                textSize = width * 0.028f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val label = "✦ $watermarkText"
            val tw = wmPaint.measureText(label)
            val pad = width * 0.036f
            val x = if (watermarkCorner.contains("right")) width - pad - tw else pad
            val y = if (watermarkCorner.contains("bottom")) height - pad else pad + wmPaint.textSize
            canvas.drawText(label, x, y, wmPaint)
        }
    }

    @OptIn(UnstableApi::class)
    private class GainAudioProcessor(private val gain: Float) : BaseAudioProcessor() {
        private val clampedGain = gain.coerceIn(0f, 2f)

        override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
            if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
                return AudioProcessor.AudioFormat.NOT_SET
            }
            return inputAudioFormat
        }

        override fun queueInput(inputBuffer: ByteBuffer) {
            val remaining = inputBuffer.remaining()
            if (remaining == 0) return
            val out = replaceOutputBuffer(remaining)
            if (clampedGain <= 0.001f) {
                for (i in 0 until remaining) out.put(0.toByte())
                inputBuffer.position(inputBuffer.limit())
                out.flip()
                return
            }
            while (inputBuffer.remaining() >= 2) {
                val s = inputBuffer.short.toInt()
                val scaled = (s * clampedGain).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                out.putShort(scaled.toShort())
            }
            if (inputBuffer.hasRemaining()) out.put(inputBuffer.get())
            out.flip()
        }
    }
}
