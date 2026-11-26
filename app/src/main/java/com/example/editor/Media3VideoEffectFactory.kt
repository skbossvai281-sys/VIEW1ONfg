package com.example.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Typeface
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.audio.AudioProcessor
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
import androidx.media3.transformer.Effects
import kotlin.math.abs
import kotlin.math.max

/**
 * Translates [VideoEditorState] and per-clip transforms into real Jetpack Media3
 * OpenGL effects and PCM AudioProcessors for hardware-accelerated export and preview.
 */
@UnstableApi
object Media3VideoEffectFactory {

    data class BuiltClipEffects(
        val audioProcessors: List<AudioProcessor>,
        val videoEffects: List<Effect>,
        val hasAudio: Boolean
    )

    fun buildClipEffects(
        clip: VideoClipSegment,
        state: VideoEditorState,
        targetWidth: Int,
        targetHeight: Int,
        includeGlobalOverlays: Boolean,
        clipTimelineOffsetMs: Long = 0L
    ): BuiltClipEffects {
        val audioProcessors = mutableListOf<AudioProcessor>()
        val videoEffects = mutableListOf<Effect>()

        // 1. Speed (Slow Motion < 1.0x / Fast Motion > 1.0x) via Media3 SpeedProvider (preserves audio pitch/sync)
        val speed = clip.speedMultiplier.coerceIn(0.25f, 4f)
        if (abs(speed - 1f) > 0.02f) {
            val speedPair = Effects.createExperimentalSpeedChangingEffect(
                object : SpeedProvider {
                    override fun getSpeed(timeUs: Long): Float = speed
                    override fun getNextSpeedChangeTimeUs(timeUs: Long): Long = C.TIME_UNSET
                }
            )
            audioProcessors.add(speedPair.first)
            videoEffects.add(speedPair.second)
        }

        // 2. Original Audio Volume / Mute
        val effectiveVolume = (clip.volume * state.audio.effectiveOriginalVolume).coerceIn(0f, 2f)
        if (abs(effectiveVolume - 1f) > 0.01f && effectiveVolume > 0.001f) {
            audioProcessors.add(VolumeAudioProcessor(effectiveVolume))
        }

        // 3. Flip Horizontal / Vertical + Rotation
        val scaleX = if (clip.flipHorizontal) -1f else 1f
        val scaleY = if (clip.flipVertical) -1f else 1f
        if (clip.flipHorizontal || clip.flipVertical) {
            videoEffects.add(
                ScaleAndRotateTransformation.Builder()
                    .setScale(scaleX, scaleY)
                    .build()
            )
        }
        val normalizedRot = ((clip.rotationDegrees % 360) + 360) % 360
        if (normalizedRot != 0) {
            // Media3 rotates counter-clockwise; negate for intuitive clockwise steps
            videoEffects.add(
                ScaleAndRotateTransformation.Builder()
                    .setRotationDegrees((360 - normalizedRot).toFloat())
                    .build()
            )
        }

        // 4. Crop normalized box -> Media3 OpenGL NDC bounds
        if (!state.cropRect.isIdentity) {
            val ndc = state.cropRect.toMedia3Ndc()
            videoEffects.add(Crop(ndc.left, ndc.right, ndc.bottom, ndc.top))
        }

        // 5. Color Filters & Adjustments (Brightness, Contrast, Saturation, Temperature, Hue)
        videoEffects.addAll(buildColorEffects(state.adjustments))

        // 6. Aspect Ratio & Output Resolution (720p / 1080p / Original)
        videoEffects.add(
            Presentation.createForWidthAndHeight(
                targetWidth,
                targetHeight,
                Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
            )
        )

        // 7. Timed Text (with Font Style & Duration Window), Stickers & Watermark rendered via Media3 CanvasOverlay
        if (includeGlobalOverlays &&
            (state.textOverlays.isNotEmpty() || state.stickerOverlays.isNotEmpty() || state.watermark.enabled)
        ) {
            val canvasOverlay = object : CanvasOverlay(/* useInputTexture = */ true) {
                override fun configure(videoSize: Size) {
                    setCanvasSize(targetWidth.coerceAtLeast(2), targetHeight.coerceAtLeast(2))
                }

                override fun onDraw(canvas: Canvas, presentationTimeUs: Long) {
                    canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                    val timelineMs = clipTimelineOffsetMs + (presentationTimeUs / 1000L)
                    val activeTexts = state.textOverlays.filter { it.isVisibleAt(timelineMs) }
                    drawOverlayFrame(
                        canvas = canvas,
                        width = canvas.width.coerceAtLeast(targetWidth),
                        height = canvas.height.coerceAtLeast(targetHeight),
                        textOverlays = activeTexts,
                        stickerOverlays = state.stickerOverlays,
                        watermark = state.watermark
                    )
                }
            }
            videoEffects.add(OverlayEffect(listOf(canvasOverlay)))
        }

        return BuiltClipEffects(
            audioProcessors = audioProcessors,
            videoEffects = videoEffects,
            hasAudio = effectiveVolume > 0.001f
        )
    }

    fun buildColorEffects(adjustments: ColorAdjustments): List<Effect> {
        val effects = mutableListOf<Effect>()
        var extraBrightness = 0f
        var extraContrast = 0f
        var extraSaturation = 0f
        var extraTemperature = 0f
        var extraHue = 0f
        var grayscale = false

        when (adjustments.filterPreset) {
            VideoFilterPreset.NONE -> Unit
            VideoFilterPreset.CYBER_NEON -> {
                extraContrast += 0.20f
                extraSaturation += 38f
                extraHue += 18f
            }
            VideoFilterPreset.VIVID -> {
                extraBrightness += 0.05f
                extraContrast += 0.16f
                extraSaturation += 46f
            }
            VideoFilterPreset.WARM_SUNSET -> {
                extraBrightness += 0.04f
                extraContrast += 0.08f
                extraSaturation += 24f
                extraTemperature += 0.35f
                extraHue -= 10f
            }
            VideoFilterPreset.COOL_ICE -> {
                extraContrast += 0.10f
                extraSaturation -= 12f
                extraTemperature -= 0.35f
                extraHue += 14f
            }
            VideoFilterPreset.NOIR_BW -> {
                grayscale = true
                extraContrast += 0.28f
            }
            VideoFilterPreset.CINEMA_GOLD -> {
                extraBrightness -= 0.03f
                extraContrast += 0.24f
                extraSaturation += 12f
                extraTemperature += 0.18f
                extraHue -= 10f
            }
            VideoFilterPreset.RETRO_VHS -> {
                extraBrightness += 0.06f
                extraContrast -= 0.08f
                extraSaturation -= 22f
                extraTemperature += 0.14f
                extraHue -= 12f
            }
            VideoFilterPreset.BRIGHT -> {
                extraBrightness += 0.22f
                extraContrast += 0.08f
                extraSaturation += 10f
            }
            VideoFilterPreset.CONTRAST -> {
                extraContrast += 0.38f
                extraSaturation += 14f
            }
        }

        if (grayscale) {
            effects.add(RgbFilter.createGrayscaleFilter())
        }

        val totalTemp = (adjustments.temperature + extraTemperature).coerceIn(-1f, 1f)
        if (abs(totalTemp) > 0.02f) {
            val redScale = (1f + totalTemp * 0.28f).coerceIn(0.65f, 1.38f)
            val greenScale = (1f + (if (totalTemp > 0f) totalTemp * 0.06f else 0f)).coerceIn(0.85f, 1.12f)
            val blueScale = (1f - totalTemp * 0.26f).coerceIn(0.65f, 1.38f)
            effects.add(
                RgbAdjustment.Builder()
                    .setRedScale(redScale)
                    .setGreenScale(greenScale)
                    .setBlueScale(blueScale)
                    .build()
            )
        }

        val totalBrightness = (adjustments.brightness + extraBrightness).coerceIn(-0.85f, 0.85f)
        if (abs(totalBrightness) > 0.01f) {
            effects.add(Brightness(totalBrightness))
        }

        val totalContrast = (adjustments.contrast + extraContrast).coerceIn(-0.85f, 0.85f)
        if (abs(totalContrast) > 0.01f) {
            effects.add(Contrast(totalContrast))
        }

        val totalSaturation = (adjustments.saturation * 100f + extraSaturation).coerceIn(-100f, 100f)
        val totalHue = (adjustments.hueDegrees + extraHue).coerceIn(-180f, 180f)
        if (abs(totalSaturation) > 0.5f || abs(totalHue) > 0.5f) {
            val hsl = HslAdjustment.Builder()
            if (abs(totalHue) > 0.5f) hsl.adjustHue(totalHue)
            if (abs(totalSaturation) > 0.5f) hsl.adjustSaturation(totalSaturation)
            effects.add(hsl.build())
        }

        return effects
    }

    fun typefaceForStyle(style: EditorFontStyle): Typeface = when (style) {
        EditorFontStyle.SANS_BOLD -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        EditorFontStyle.SERIF_CLASSIC -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
        EditorFontStyle.MONO_TECH -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        EditorFontStyle.ITALIC_DISPLAY -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC)
    }

    /**
     * Draws text layers, sticker emojis, and the NOVA watermark onto a transparent bitmap
     * aligned with the final exported video aspect ratio and pixel dimensions.
     */
    fun renderOverlayBitmap(
        width: Int,
        height: Int,
        textOverlays: List<TextOverlayItem>,
        stickerOverlays: List<StickerOverlayItem>,
        watermark: WatermarkConfig
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(width.coerceAtLeast(2), height.coerceAtLeast(2), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawOverlayFrame(canvas, width, height, textOverlays, stickerOverlays, watermark)
        return bitmap
    }

    fun drawOverlayFrame(
        canvas: Canvas,
        width: Int,
        height: Int,
        textOverlays: List<TextOverlayItem>,
        stickerOverlays: List<StickerOverlayItem>,
        watermark: WatermarkConfig
    ) {
        val scaleFactor = max(width, height).toFloat() / 1280f

        // 1. Text Overlays
        textOverlays.forEach { item ->
            val x = item.normX.coerceIn(0.08f, 0.92f) * width
            val y = item.normY.coerceIn(0.08f, 0.92f) * height
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = item.colorArgb
                textSize = (item.fontSizeSp * 2.1f * scaleFactor).coerceIn(22f, 140f)
                typeface = typefaceForStyle(item.fontStyle)
                textAlign = Paint.Align.CENTER
                setShadowLayer(8f * scaleFactor, 0f, 3f * scaleFactor, Color.argb(185, 0, 0, 0))
            }
            val textWidth = textPaint.measureText(item.text)
            val fm = textPaint.fontMetrics
            val textHeight = fm.descent - fm.ascent

            if (item.pillBackground) {
                val padH = 26f * scaleFactor
                val padV = 14f * scaleFactor
                val bgRect = RectF(
                    x - textWidth / 2f - padH,
                    y + fm.ascent - padV,
                    x + textWidth / 2f + padH,
                    y + fm.descent + padV
                )
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(175, 16, 17, 34)
                }
                val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2.5f * scaleFactor
                    color = Color.argb(210, 124, 58, 237)
                }
                canvas.drawRoundRect(bgRect, 22f * scaleFactor, 22f * scaleFactor, bgPaint)
                canvas.drawRoundRect(bgRect, 22f * scaleFactor, 22f * scaleFactor, borderPaint)
            }
            val baselineOffset = (textHeight / 2f) - fm.descent
            canvas.drawText(item.text, x, y + baselineOffset - textHeight * 0.1f, textPaint)
        }

        // 2. Sticker Overlays
        stickerOverlays.forEach { sticker ->
            val x = sticker.normX.coerceIn(0.06f, 0.94f) * width
            val y = sticker.normY.coerceIn(0.06f, 0.94f) * height
            val stickerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = (78f * sticker.scale * scaleFactor).coerceIn(36f, 220f)
                textAlign = Paint.Align.CENTER
            }
            val fm = stickerPaint.fontMetrics
            val centerY = y - (fm.ascent + fm.descent) / 2f
            canvas.drawText(sticker.emoji, x, centerY, stickerPaint)
        }

        // 3. Watermark Badge
        if (watermark.enabled && watermark.text.isNotBlank()) {
            val alphaInt = (watermark.opacity.coerceIn(0.15f, 1f) * 255).toInt()
            val wmPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(alphaInt, 248, 250, 252)
                textSize = (24f * scaleFactor).coerceIn(18f, 52f)
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                setShadowLayer(6f * scaleFactor, 0f, 2f * scaleFactor, Color.argb(alphaInt, 124, 58, 237))
            }
            val label = "✦ ${watermark.text.trim()}"
            val tw = wmPaint.measureText(label)
            val fm = wmPaint.fontMetrics
            val th = fm.descent - fm.ascent
            val marginH = 34f * scaleFactor
            val marginV = 42f * scaleFactor
            val padX = 18f * scaleFactor
            val padY = 10f * scaleFactor

            val (boxLeft, boxTop) = when (watermark.position) {
                WatermarkPosition.TOP_LEFT -> marginH to marginV
                WatermarkPosition.TOP_RIGHT -> (width - marginH - tw - padX * 2f) to marginV
                WatermarkPosition.BOTTOM_LEFT -> marginH to (height - marginV - th - padY * 2f)
                WatermarkPosition.BOTTOM_RIGHT -> (width - marginH - tw - padX * 2f) to (height - marginV - th - padY * 2f)
            }
            val rect = RectF(boxLeft, boxTop, boxLeft + tw + padX * 2f, boxTop + th + padY * 2f)
            val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb((alphaInt * 0.55f).toInt(), 10, 11, 20)
            }
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f * scaleFactor
                color = Color.argb((alphaInt * 0.75f).toInt(), 56, 189, 248)
            }
            canvas.drawRoundRect(rect, 999f, 999f, pillPaint)
            canvas.drawRoundRect(rect, 999f, 999f, strokePaint)
            canvas.drawText(label, boxLeft + padX, boxTop + padY - fm.ascent, wmPaint)
        }
    }
}
