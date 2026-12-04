package com.example.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.example.media.CustomImageProviderConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

/**
 * Connects ORION AI to a user's own self-hosted / open-source image generation server
 * for unlimited, zero-cloud-quota generation & editing.
 *
 * Automatically supports two industry-standard protocols:
 * 1. Automatic1111 / Forge / SD WebUI: base URL (e.g. http://192.168.1.10:7860) ->
 *    POST /sdapi/v1/txt2img and POST /sdapi/v1/img2img
 * 2. OpenAI-compatible Image API (LocalAI, Diffusers server, Ollama/proxy):
 *    URL containing /v1/images or /images/generations -> POST JSON with b64_json response.
 */
class CustomImageEndpointClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun dimensionsFor(aspect: ImageAspectOption, highRes: Boolean): Pair<Int, Int> {
        val scale = if (highRes) 1024 else 768
        return when (aspect) {
            ImageAspectOption.SQUARE -> scale to scale
            ImageAspectOption.LANDSCAPE -> (if (highRes) 1280 else 1024) to (if (highRes) 720 else 576)
            ImageAspectOption.PORTRAIT -> (if (highRes) 720 else 576) to (if (highRes) 1280 else 1024)
            ImageAspectOption.CLASSIC -> (if (highRes) 1024 else 832) to (if (highRes) 768 else 624)
            ImageAspectOption.TALL -> (if (highRes) 768 else 624) to (if (highRes) 1024 else 832)
        }
    }

    private fun isOpenAiStyleUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("/images/generations") ||
            lower.contains("/v1/images") ||
            lower.endsWith("/v1")
    }

    suspend fun testConnection(config: CustomImageProviderConfig): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = config.endpointUrl.trim().trimEnd('/')
                require(base.startsWith("http://") || base.startsWith("https://")) {
                    "Endpoint URL must start with http:// or https://"
                }
                val probeUrl = when {
                    base.lowercase().contains("/images/generations") ->
                        base.substringBefore("/images/generations") + "/models"
                    base.lowercase().endsWith("/v1") -> "$base/models"
                    else -> "$base/sdapi/v1/sd-models"
                }
                val reqBuilder = Request.Builder().url(probeUrl).get()
                if (config.apiKey.isNotBlank()) {
                    reqBuilder.addHeader("Authorization", "Bearer ${config.apiKey}")
                }
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    if (resp.isSuccessful) {
                        "Connected (HTTP ${resp.code})"
                    } else {
                        "Reachable (HTTP ${resp.code} on probe — generation endpoint may still work)"
                    }
                }
            }
        }

    suspend fun generateImage(
        config: CustomImageProviderConfig,
        prompt: String,
        aspect: ImageAspectOption,
        preset: ImageStudioPreset,
        highRes: Boolean
    ): Bitmap = withContext(Dispatchers.IO) {
        val base = config.endpointUrl.trim().trimEnd('/')
        require(base.startsWith("http://") || base.startsWith("https://")) {
            "Invalid self-hosted image server URL."
        }
        val fullPrompt = "${preset.promptPrefix}$prompt".trim()
        val (width, height) = dimensionsFor(aspect, highRes)

        if (isOpenAiStyleUrl(base)) {
            val targetUrl = if (base.lowercase().contains("/images/generations")) {
                base
            } else {
                "$base/images/generations"
            }
            val payload = JSONObject().apply {
                if (config.modelName.isNotBlank()) put("model", config.modelName)
                put("prompt", fullPrompt)
                put("size", "${width}x${height}")
                put("n", 1)
                put("response_format", "b64_json")
            }
            executeAndDecodeImage(targetUrl, payload, config.apiKey)
        } else {
            val targetUrl = if (base.lowercase().contains("/sdapi/v1/")) {
                base
            } else {
                "$base/sdapi/v1/txt2img"
            }
            val payload = JSONObject().apply {
                put("prompt", fullPrompt)
                put("width", width)
                put("height", height)
                put("steps", if (highRes) 28 else 20)
                put("cfg_scale", 7.0)
                put("batch_size", 1)
            }
            executeAndDecodeImage(targetUrl, payload, config.apiKey)
        }
    }

    suspend fun editImage(
        config: CustomImageProviderConfig,
        sourceBitmap: Bitmap,
        instruction: String,
        aspect: ImageAspectOption
    ): Bitmap = withContext(Dispatchers.IO) {
        val base = config.endpointUrl.trim().trimEnd('/')
        require(base.startsWith("http://") || base.startsWith("https://")) {
            "Invalid self-hosted image server URL."
        }
        val (width, height) = dimensionsFor(aspect, highRes = false)
        val encodedSource = encodeBitmapBase64(sourceBitmap)

        if (isOpenAiStyleUrl(base)) {
            // Standard OpenAI-compatible servers commonly expose /images/generations; pass prompt context cleanly
            val targetUrl = if (base.lowercase().contains("/images/generations")) {
                base
            } else {
                "$base/images/generations"
            }
            val payload = JSONObject().apply {
                if (config.modelName.isNotBlank()) put("model", config.modelName)
                put("prompt", instruction)
                put("image", encodedSource)
                put("size", "${width}x${height}")
                put("n", 1)
                put("response_format", "b64_json")
            }
            executeAndDecodeImage(targetUrl, payload, config.apiKey)
        } else {
            val targetUrl = "$base/sdapi/v1/img2img"
            val payload = JSONObject().apply {
                put("prompt", instruction)
                put("init_images", JSONArray().put(encodedSource))
                put("denoising_strength", 0.55)
                put("width", width)
                put("height", height)
                put("steps", 22)
                put("cfg_scale", 7.0)
            }
            executeAndDecodeImage(targetUrl, payload, config.apiKey)
        }
    }

    private fun executeAndDecodeImage(url: String, payload: JSONObject, apiKey: String): Bitmap {
        val reqBuilder = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(jsonMediaType))
        if (apiKey.isNotBlank()) {
            reqBuilder.addHeader("Authorization", "Bearer $apiKey")
        }

        client.newCall(reqBuilder.build()).execute().use { response ->
            val bodyText = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val snippet = bodyText.take(220).ifBlank { "HTTP ${response.code}" }
                throw IllegalStateException("Self-hosted image server error (${response.code}): $snippet")
            }
            val root = JSONObject(bodyText)

            // 1. Automatic1111 / Forge format: { "images": ["<base64>"] }
            val sdImages = root.optJSONArray("images")
            if (sdImages != null && sdImages.length() > 0) {
                val raw = sdImages.optString(0).substringAfter("base64,", sdImages.optString(0))
                return decodeBase64Bitmap(raw)
            }

            // 2. OpenAI-compatible format: { "data": [{ "b64_json": "..." } | { "url": "..." }] }
            val dataArr = root.optJSONArray("data")
            if (dataArr != null && dataArr.length() > 0) {
                val first = dataArr.getJSONObject(0)
                val b64 = first.optString("b64_json")
                if (b64.isNotBlank()) {
                    return decodeBase64Bitmap(b64)
                }
                val imageUrl = first.optString("url")
                if (imageUrl.startsWith("http://") || imageUrl.startsWith("https://")) {
                    return downloadBitmap(imageUrl)
                }
            }

            throw IllegalStateException("Image server returned an unrecognized response format.")
        }
    }

    private fun decodeBase64Bitmap(base64Str: String): Bitmap {
        val bytes = Base64.decode(base64Str, Base64.DEFAULT)
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: throw IllegalStateException("Failed to decode image returned by server.")
    }

    private fun downloadBitmap(imageUrl: String): Bitmap {
        val req = Request.Builder().url(imageUrl).get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Failed to download generated image (HTTP ${resp.code}).")
            }
            val bytes = resp.body?.bytes()
                ?: throw IllegalStateException("Generated image download was empty.")
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: throw IllegalStateException("Downloaded image could not be decoded.")
        }
    }

    private fun encodeBitmapBase64(bitmap: Bitmap): String {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }
}
