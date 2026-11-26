package com.example.editor

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class EditorDraftPayload(
    val aspectRatio: VideoAspectRatio,
    val cropRect: CropRectNormalized,
    val adjustments: ColorAdjustments,
    val textOverlays: List<TextOverlayItem>,
    val stickerOverlays: List<StickerOverlayItem>,
    val watermark: WatermarkConfig,
    val exportResolution: ExportResolution,
    val exportQuality: ExportQuality,
    val caption: String,
    val hashtags: String,
    val muteOriginal: Boolean,
    val originalVolume: Float,
    val musicVolume: Float
)

/**
 * Lightweight local draft persistence in SharedPreferences for non-sensitive editing settings
 * (crop, aspect ratio, color filters, overlays, watermark, export presets, caption).
 */
object EditorDraftStore {

    private const val PREFS_NAME = "nova_video_editor_draft_prefs"
    private const val KEY_DRAFT_JSON = "editor_draft_v1"

    fun hasDraft(context: Context): Boolean {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_DRAFT_JSON, null)
        return !raw.isNullOrBlank()
    }

    fun saveDraft(context: Context, state: VideoEditorState) {
        val json = JSONObject().apply {
            put("aspectRatio", state.aspectRatio.name)
            put("cropLeft", state.cropRect.left.toDouble())
            put("cropTop", state.cropRect.top.toDouble())
            put("cropRight", state.cropRect.right.toDouble())
            put("cropBottom", state.cropRect.bottom.toDouble())
            put("brightness", state.adjustments.brightness.toDouble())
            put("contrast", state.adjustments.contrast.toDouble())
            put("saturation", state.adjustments.saturation.toDouble())
            put("temperature", state.adjustments.temperature.toDouble())
            put("hueDegrees", state.adjustments.hueDegrees.toDouble())
            put("filterPreset", state.adjustments.filterPreset.name)
            put("watermarkEnabled", state.watermark.enabled)
            put("watermarkText", state.watermark.text)
            put("watermarkOpacity", state.watermark.opacity.toDouble())
            put("watermarkPosition", state.watermark.position.name)
            put("exportResolution", state.exportResolution.name)
            put("exportQuality", state.exportQuality.name)
            put("caption", state.caption)
            put("hashtags", state.hashtags)
            put("muteOriginal", state.audio.muteOriginal)
            put("originalVolume", state.audio.originalVolume.toDouble())
            put("musicVolume", state.audio.musicVolume.toDouble())

            val textsArr = JSONArray()
            state.textOverlays.forEach { t ->
                textsArr.put(
                    JSONObject().apply {
                        put("id", t.id)
                        put("text", t.text)
                        put("colorArgb", t.colorArgb)
                        put("pillBackground", t.pillBackground)
                        put("fontSizeSp", t.fontSizeSp.toDouble())
                        put("fontStyle", t.fontStyle.name)
                        put("startMs", t.startMs)
                        put("endMs", t.endMs ?: -1L)
                        put("normX", t.normX.toDouble())
                        put("normY", t.normY.toDouble())
                    }
                )
            }
            put("textOverlays", textsArr)

            val stickersArr = JSONArray()
            state.stickerOverlays.forEach { s ->
                stickersArr.put(
                    JSONObject().apply {
                        put("id", s.id)
                        put("emoji", s.emoji)
                        put("label", s.label)
                        put("scale", s.scale.toDouble())
                        put("normX", s.normX.toDouble())
                        put("normY", s.normY.toDouble())
                    }
                )
            }
            put("stickerOverlays", stickersArr)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DRAFT_JSON, json.toString())
            .apply()
    }

    fun loadDraft(context: Context): EditorDraftPayload? {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_DRAFT_JSON, null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val ratio = runCatching { VideoAspectRatio.valueOf(obj.optString("aspectRatio")) }
                .getOrDefault(VideoAspectRatio.PORTRAIT_9_16)
            val crop = CropRectNormalized(
                left = obj.optDouble("cropLeft", 0.0).toFloat().coerceIn(0f, 0.4f),
                top = obj.optDouble("cropTop", 0.0).toFloat().coerceIn(0f, 0.4f),
                right = obj.optDouble("cropRight", 1.0).toFloat().coerceIn(0.6f, 1f),
                bottom = obj.optDouble("cropBottom", 1.0).toFloat().coerceIn(0.6f, 1f)
            )
            val preset = runCatching { VideoFilterPreset.valueOf(obj.optString("filterPreset")) }
                .getOrDefault(VideoFilterPreset.NONE)
            val adj = ColorAdjustments(
                brightness = obj.optDouble("brightness", 0.0).toFloat(),
                contrast = obj.optDouble("contrast", 0.0).toFloat(),
                saturation = obj.optDouble("saturation", 0.0).toFloat(),
                temperature = obj.optDouble("temperature", 0.0).toFloat(),
                hueDegrees = obj.optDouble("hueDegrees", 0.0).toFloat(),
                filterPreset = preset
            )
            val wmPos = runCatching { WatermarkPosition.valueOf(obj.optString("watermarkPosition")) }
                .getOrDefault(WatermarkPosition.BOTTOM_RIGHT)
            val watermark = WatermarkConfig(
                enabled = obj.optBoolean("watermarkEnabled", true),
                text = obj.optString("watermarkText", "NOVA Studio"),
                opacity = obj.optDouble("watermarkOpacity", 0.72).toFloat(),
                position = wmPos
            )
            val res = runCatching { ExportResolution.valueOf(obj.optString("exportResolution")) }
                .getOrDefault(ExportResolution.FULL_HD_1080P)
            val qual = runCatching { ExportQuality.valueOf(obj.optString("exportQuality")) }
                .getOrDefault(ExportQuality.HIGH)

            val texts = mutableListOf<TextOverlayItem>()
            val textsArr = obj.optJSONArray("textOverlays") ?: JSONArray()
            for (i in 0 until textsArr.length()) {
                val item = textsArr.getJSONObject(i)
                val fontStyle = runCatching { EditorFontStyle.valueOf(item.optString("fontStyle")) }
                    .getOrDefault(EditorFontStyle.SANS_BOLD)
                val rawEnd = item.optLong("endMs", -1L)
                texts.add(
                    TextOverlayItem(
                        id = item.optString("id"),
                        text = item.optString("text"),
                        colorArgb = item.optInt("colorArgb", 0xFFFFFFFF.toInt()),
                        pillBackground = item.optBoolean("pillBackground", true),
                        fontSizeSp = item.optDouble("fontSizeSp", 26.0).toFloat(),
                        fontStyle = fontStyle,
                        startMs = item.optLong("startMs", 0L),
                        endMs = if (rawEnd >= 0L) rawEnd else null,
                        normX = item.optDouble("normX", 0.5).toFloat(),
                        normY = item.optDouble("normY", 0.75).toFloat()
                    )
                )
            }

            val stickers = mutableListOf<StickerOverlayItem>()
            val stickersArr = obj.optJSONArray("stickerOverlays") ?: JSONArray()
            for (i in 0 until stickersArr.length()) {
                val item = stickersArr.getJSONObject(i)
                stickers.add(
                    StickerOverlayItem(
                        id = item.optString("id"),
                        emoji = item.optString("emoji"),
                        label = item.optString("label"),
                        scale = item.optDouble("scale", 1.0).toFloat(),
                        normX = item.optDouble("normX", 0.5).toFloat(),
                        normY = item.optDouble("normY", 0.35).toFloat()
                    )
                )
            }

            EditorDraftPayload(
                aspectRatio = ratio,
                cropRect = crop,
                adjustments = adj,
                textOverlays = texts,
                stickerOverlays = stickers,
                watermark = watermark,
                exportResolution = res,
                exportQuality = qual,
                caption = obj.optString("caption", ""),
                hashtags = obj.optString("hashtags", ""),
                muteOriginal = obj.optBoolean("muteOriginal", false),
                originalVolume = obj.optDouble("originalVolume", 1.0).toFloat(),
                musicVolume = obj.optDouble("musicVolume", 0.65).toFloat()
            )
        }.getOrNull()
    }

    fun clearDraft(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_DRAFT_JSON)
            .apply()
    }
}
