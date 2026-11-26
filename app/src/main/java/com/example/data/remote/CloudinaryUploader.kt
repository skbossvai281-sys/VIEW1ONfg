package com.example.data.remote

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.example.BuildConfig
import com.example.data.security.SecuritySanitizer
import com.example.editor.Media3VideoNormalizer
import com.google.firebase.Firebase
import com.google.firebase.app
import com.google.firebase.appcheck.appCheck
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.source
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

data class CloudinaryUploadResult(
    val secureUrl: String,
    val optimizedVideoUrl: String,
    val hlsUrl: String? = null,
    val thumbnailUrl: String,
    val durationSeconds: Long,
    val width: Long = 0L,
    val height: Long = 0L,
    val publicId: String,
    val uploadIntentId: String? = null
)

data class CloudinaryDeliveryUrls(
    val originalVideoUrl: String,
    val optimizedVideoUrl: String,
    val thumbnailUrl: String,
    val hlsUrl: String? = null
)

private data class SignedUploadParams(
    val cloudName: String,
    val apiKey: String,
    val timestamp: Long,
    val signature: String,
    val folder: String,
    val publicId: String,
    val uploadIntentId: String,
    val uploadUrl: String
)

class CloudinaryUploader(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(180, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()
) {
    private val activeCallRef = AtomicReference<Call?>(null)
    private val cancelledFlag = AtomicBoolean(false)

    fun cancelActiveUpload() {
        cancelledFlag.set(true)
        activeCallRef.getAndSet(null)?.cancel()
        Log.i(LOG_TAG, "Cloudinary active upload cancelled by user.")
    }

    fun isConfigured(): Boolean {
        val cloudName = BuildConfig.CLOUDINARY_CLOUD_NAME.trim()
        val uploadPreset = BuildConfig.CLOUDINARY_UPLOAD_PRESET.trim()
        return cloudName.isNotBlank() &&
            cloudName != PLACEHOLDER_CLOUD_NAME &&
            uploadPreset.isNotBlank() &&
            uploadPreset != PLACEHOLDER_UPLOAD_PRESET
    }

    suspend fun uploadVideo(
        context: Context,
        videoUri: Uri,
        onProgress: (Float) -> Unit
    ): Result<CloudinaryUploadResult> = withContext(Dispatchers.IO) {
        runCatching {
            cancelledFlag.set(false)
            val resolver = context.contentResolver
            val mimeType = Media3VideoNormalizer.normalizeMimeBase(resolver.getType(videoUri) ?: "video/mp4")
            require(mimeType in FirebaseStorageUploader.SUPPORTED_VIDEO_MIMES) {
                "Unsupported video format ($mimeType)."
            }
            val fileName = sanitizeUploadFileName(queryFileName(context, videoUri), "view1on_upload.mp4")
            val totalBytes = queryFileSize(context, videoUri)
            require(totalBytes > 0L) {
                "Selected video is empty or unreadable."
            }
            require(totalBytes <= FirebaseStorageUploader.MAX_VIDEO_BYTES) {
                "Video exceeds maximum allowed size of 100 MB."
            }
            val magic = SecuritySanitizer.inspectUriHeader(context, videoUri, mimeType, expectedIsVideo = true)
            require(magic.isValid) { magic.reason ?: "Video content failed binary signature check." }

            val signedParams = fetchSignedUploadParams(
                resourceType = "video",
                mimeType = mimeType,
                fileSizeBytes = totalBytes
            )

            val localCloudName = BuildConfig.CLOUDINARY_CLOUD_NAME.trim()
            val localPreset = BuildConfig.CLOUDINARY_UPLOAD_PRESET.trim()

            if (signedParams == null) {
                require(
                    localCloudName.isNotEmpty() &&
                        localCloudName != PLACEHOLDER_CLOUD_NAME &&
                        CLOUD_NAME_REGEX.matches(localCloudName) &&
                        localPreset.isNotEmpty() &&
                        localPreset != PLACEHOLDER_UPLOAD_PRESET
                ) {
                    "Cloudinary signing secrets or unsigned upload preset are not configured."
                }
            }

            val effectiveCloudName = signedParams?.cloudName ?: localCloudName
            val endpoint = signedParams?.uploadUrl ?: "https://api.cloudinary.com/v1_1/$effectiveCloudName/video/upload"

            val fileRequestBody = object : RequestBody() {
                override fun contentType() = mimeType.toMediaTypeOrNull()
                override fun contentLength() = totalBytes
                override fun writeTo(sink: BufferedSink) {
                    resolver.openInputStream(videoUri)?.use { input ->
                        val source = input.source()
                        var uploaded = 0L
                        val buffer = okio.Buffer()
                        var read: Long
                        while (source.read(buffer, 8192L).also { read = it } != -1L) {
                            if (cancelledFlag.get()) {
                                throw IOException("Upload cancelled.")
                            }
                            sink.write(buffer, read)
                            uploaded += read
                            if (totalBytes > 0L) {
                                onProgress((uploaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.98f))
                            }
                        }
                    } ?: error("Unable to open selected video stream.")
                }
            }

            val multipartBuilder = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", fileName, fileRequestBody)
                .addFormDataPart("resource_type", "video")

            if (signedParams != null) {
                multipartBuilder
                    .addFormDataPart("api_key", signedParams.apiKey)
                    .addFormDataPart("timestamp", signedParams.timestamp.toString())
                    .addFormDataPart("signature", signedParams.signature)
                    .addFormDataPart("folder", signedParams.folder)
                    .addFormDataPart("public_id", signedParams.publicId)
            } else {
                multipartBuilder.addFormDataPart("upload_preset", localPreset)
            }

            val request = Request.Builder()
                .url(endpoint)
                .post(multipartBuilder.build())
                .build()

            val call = client.newCall(request)
            activeCallRef.set(call)
            try {
                call.execute().use { response ->
                    val bodyString = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val errMsg = try {
                            JSONObject(bodyString).optJSONObject("error")?.optString("message")
                                ?: "Cloudinary upload failed (${response.code})"
                        } catch (_: Exception) {
                            "Cloudinary upload failed (${response.code})"
                        }
                        error(errMsg)
                    }

                    val json = JSONObject(bodyString)
                    val secureUrl = json.optString("secure_url")
                    val publicId = json.optString("public_id")
                    val duration = json.optDouble("duration", 0.0).toLong().coerceAtLeast(0L)
                    val width = json.optLong("width", 0L).coerceAtLeast(0L)
                    val height = json.optLong("height", 0L).coerceAtLeast(0L)
                    val delivery = buildDeliveryUrls(
                        cloudName = effectiveCloudName,
                        publicId = publicId,
                        rawSecureUrl = secureUrl
                    )

                    require(SecuritySanitizer.validateSafeHttpsUrl(delivery.originalVideoUrl).isValid) {
                        "Cloudinary response returned unsafe video URL."
                    }
                    require(SecuritySanitizer.validateSafeHttpsUrl(delivery.optimizedVideoUrl).isValid) {
                        "Cloudinary response returned unsafe optimized video URL."
                    }
                    require(SecuritySanitizer.validateSafeHttpsUrl(delivery.thumbnailUrl).isValid) {
                        "Generated Cloudinary thumbnail URL is unsafe."
                    }
                    require(delivery.originalVideoUrl != delivery.thumbnailUrl) {
                        "Resolved video URL must not match thumbnail URL."
                    }

                    onProgress(1f)
                    Log.d(
                        LOG_TAG,
                        "Cloudinary video uploaded publicId=$publicId duration=${duration}s signed=${signedParams != null}"
                    )
                    CloudinaryUploadResult(
                        secureUrl = delivery.originalVideoUrl,
                        optimizedVideoUrl = delivery.optimizedVideoUrl,
                        hlsUrl = delivery.hlsUrl,
                        thumbnailUrl = delivery.thumbnailUrl,
                        durationSeconds = duration,
                        width = width,
                        height = height,
                        publicId = publicId,
                        uploadIntentId = signedParams?.uploadIntentId
                    )
                }
            } finally {
                activeCallRef.compareAndSet(call, null)
            }
        }
    }

    suspend fun uploadImage(
        context: Context,
        imageUri: Uri,
        onProgress: (Float) -> Unit = {}
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            cancelledFlag.set(false)
            val resolver = context.contentResolver
            val mimeType = Media3VideoNormalizer.normalizeMimeBase(resolver.getType(imageUri) ?: "image/jpeg")
            require(mimeType in FirebaseStorageUploader.SUPPORTED_IMAGE_MIMES) {
                "Unsupported image format ($mimeType)."
            }
            val fileName = sanitizeUploadFileName(queryFileName(context, imageUri), "view1on_image.jpg")
            val totalBytes = queryFileSize(context, imageUri)
            require(totalBytes > 0L) {
                "Selected image is empty or unreadable."
            }
            require(totalBytes <= FirebaseStorageUploader.MAX_IMAGE_BYTES) {
                "Image exceeds maximum allowed size of 15 MB."
            }
            val magic = SecuritySanitizer.inspectUriHeader(context, imageUri, mimeType, expectedIsVideo = false)
            require(magic.isValid) { magic.reason ?: "Image content failed binary signature check." }

            val signedParams = fetchSignedUploadParams(
                resourceType = "image",
                mimeType = mimeType,
                fileSizeBytes = totalBytes
            )
            val cloudName = BuildConfig.CLOUDINARY_CLOUD_NAME.trim()
            val uploadPreset = BuildConfig.CLOUDINARY_UPLOAD_PRESET.trim()
            if (signedParams == null) {
                require(
                    cloudName.isNotEmpty() &&
                        cloudName != PLACEHOLDER_CLOUD_NAME &&
                        CLOUD_NAME_REGEX.matches(cloudName) &&
                        uploadPreset.isNotEmpty() &&
                        uploadPreset != PLACEHOLDER_UPLOAD_PRESET
                ) {
                    "Cloudinary image upload is not configured cleanly."
                }
            }

            val fileRequestBody = object : RequestBody() {
                override fun contentType() = mimeType.toMediaTypeOrNull()
                override fun contentLength() = totalBytes
                override fun writeTo(sink: BufferedSink) {
                    resolver.openInputStream(imageUri)?.use { input ->
                        val source = input.source()
                        var uploaded = 0L
                        val buffer = okio.Buffer()
                        var read: Long
                        while (source.read(buffer, 8192L).also { read = it } != -1L) {
                            if (cancelledFlag.get()) {
                                throw IOException("Upload cancelled.")
                            }
                            sink.write(buffer, read)
                            uploaded += read
                            if (totalBytes > 0L) {
                                onProgress((uploaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.98f))
                            }
                        }
                    } ?: error("Unable to open selected image.")
                }
            }

            val multipartBuilder = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", fileName, fileRequestBody)
                .addFormDataPart("resource_type", "image")

            if (signedParams != null) {
                multipartBuilder
                    .addFormDataPart("api_key", signedParams.apiKey)
                    .addFormDataPart("timestamp", signedParams.timestamp.toString())
                    .addFormDataPart("signature", signedParams.signature)
                    .addFormDataPart("folder", signedParams.folder)
                    .addFormDataPart("public_id", signedParams.publicId)
            } else {
                multipartBuilder.addFormDataPart("upload_preset", uploadPreset)
            }

            val endpoint = signedParams?.uploadUrl ?: "https://api.cloudinary.com/v1_1/$cloudName/image/upload"
            val request = Request.Builder()
                .url(endpoint)
                .post(multipartBuilder.build())
                .build()

            val call = client.newCall(request)
            activeCallRef.set(call)
            try {
                call.execute().use { response ->
                    val bodyString = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val errMsg = try {
                            JSONObject(bodyString).optJSONObject("error")?.optString("message")
                                ?: "Cloudinary image upload failed (${response.code})"
                        } catch (_: Exception) {
                            "Cloudinary image upload failed (${response.code})"
                        }
                        error(errMsg)
                    }

                    val json = JSONObject(bodyString)
                    val secureUrl = json.optString("secure_url")
                    val urlValidation = SecuritySanitizer.validateSafeHttpsUrl(secureUrl)
                    require(urlValidation.isValid) { urlValidation.reason ?: "Cloudinary response returned unsafe image URL." }
                    onProgress(1f)
                    secureUrl
                }
            } finally {
                activeCallRef.compareAndSet(call, null)
            }
        }
    }

    private suspend fun fetchSignedUploadParams(
        resourceType: String,
        mimeType: String,
        fileSizeBytes: Long
    ): SignedUploadParams? {
        val currentUser = Firebase.auth.currentUser ?: return null
        return runCatching {
            val idToken = currentUser.getIdToken(false).await()?.token ?: return null
            val projectId = runCatching { Firebase.app.options.projectId }.getOrNull()
                ?.takeIf { it.isNotBlank() } ?: "view1on"
            val intentId = "and_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}"
            val endpoint = "https://us-central1-$projectId.cloudfunctions.net/generateCloudinaryUploadSignature"

            val appCheckToken = runCatching {
                Firebase.appCheck.getAppCheckToken(false).await().token
            }.getOrNull()
            val bodyJson = JSONObject().apply {
                put(
                    "data",
                    JSONObject().apply {
                        put("resourceType", resourceType)
                        put("mimeType", mimeType)
                        put("fileSizeBytes", fileSizeBytes)
                        put("uploadIntentId", intentId)
                    }
                )
            }
            val requestBuilder = Request.Builder()
                .url(endpoint)
                .addHeader("Authorization", "Bearer $idToken")
                .addHeader("Content-Type", "application/json; charset=utf-8")
                .post(bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            if (!appCheckToken.isNullOrBlank()) {
                requestBuilder.addHeader("X-Firebase-AppCheck", appCheckToken)
            }
            val request = requestBuilder.build()

            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val parsed = JSONObject(resp.body?.string().orEmpty())
                val map = parsed.optJSONObject("result") ?: parsed.optJSONObject("data") ?: return@runCatching null
                val cloud = map.optString("cloudName").trim()
                val apiKey = map.optString("apiKey").trim()
                val sig = map.optString("signature").trim()
                val ts = map.optLong("timestamp", 0L)
                val folder = map.optString("folder").trim()
                val pubId = map.optString("publicId").trim()
                val url = map.optString("uploadUrl").trim()
                if (cloud.isBlank() || apiKey.isBlank() || sig.isBlank() || ts <= 0L || url.isBlank()) {
                    null
                } else {
                    SignedUploadParams(
                        cloudName = cloud,
                        apiKey = apiKey,
                        timestamp = ts,
                        signature = sig,
                        folder = folder,
                        publicId = pubId,
                        uploadIntentId = map.optString("uploadIntentId").ifBlank { intentId },
                        uploadUrl = url
                    )
                }
            }
        }.getOrNull()
    }

    private fun queryFileName(context: Context, uri: Uri): String? {
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }

    private fun sanitizeUploadFileName(raw: String?, fallback: String): String {
        val base = (raw ?: fallback).substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .take(80)
        return base.ifBlank { fallback }
    }

    private fun queryFileSize(context: Context, uri: Uri): Long {
        val queried = context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else -1L
        } ?: -1L
        if (queried > 0L) return queried
        return runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        }.getOrDefault(-1L)
    }

    companion object {
        private const val LOG_TAG = "NOVA-Player"
        private const val PLACEHOLDER_CLOUD_NAME = "YOUR_CLOUDINARY_CLOUD_NAME"
        private const val PLACEHOLDER_UPLOAD_PRESET = "YOUR_CLOUDINARY_UPLOAD_PRESET"
        private val CLOUD_NAME_REGEX = Regex("^[a-z0-9_-]{2,64}$")

        fun buildDeliveryUrls(
            cloudName: String,
            publicId: String,
            rawSecureUrl: String
        ): CloudinaryDeliveryUrls {
            val cleanCloud = cloudName.trim().lowercase()
            val cleanId = publicId.trim().trim('/')
            if (cleanCloud.isNotBlank() && cleanId.isNotBlank() && CLOUD_NAME_REGEX.matches(cleanCloud)) {
                val encodedPath = cleanId.split("/")
                    .filter { it.isNotBlank() }
                    .joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
                return CloudinaryDeliveryUrls(
                    originalVideoUrl = "https://res.cloudinary.com/$cleanCloud/video/upload/$encodedPath.mp4",
                    optimizedVideoUrl = "https://res.cloudinary.com/$cleanCloud/video/upload/q_auto,f_auto,vc_h264/$encodedPath.mp4",
                    thumbnailUrl = "https://res.cloudinary.com/$cleanCloud/video/upload/so_1,f_jpg,q_auto/$encodedPath.jpg",
                    hlsUrl = "https://res.cloudinary.com/$cleanCloud/video/upload/sp_auto/$encodedPath.m3u8"
                )
            }
            val original = rawSecureUrl.trim()
            val optimized = if (original.contains("/video/upload/") && !original.contains("/q_auto")) {
                original.replace("/video/upload/", "/video/upload/q_auto,f_auto,vc_h264/")
            } else {
                original
            }
            val hls = if (original.contains("/video/upload/")) {
                original.replace("/video/upload/", "/video/upload/sp_auto/")
                    .replace(Regex("\\.(mp4|mov|webm|mkv|3gp|m4v)(\\?.*)?$", RegexOption.IGNORE_CASE), ".m3u8")
            } else {
                null
            }
            val thumb = if (original.contains("/video/upload/")) {
                original.replace("/video/upload/", "/video/upload/so_1,f_jpg,q_auto/")
                    .replace(Regex("\\.(mp4|mov|webm|mkv|3gp|m4v)(\\?.*)?$", RegexOption.IGNORE_CASE), ".jpg")
            } else {
                original.substringBeforeLast('.') + ".jpg"
            }
            return CloudinaryDeliveryUrls(
                originalVideoUrl = original,
                optimizedVideoUrl = optimized,
                thumbnailUrl = thumb,
                hlsUrl = hls
            )
        }
    }
}
