package com.example.video

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class VideoProviderCapability(
    val id: String,
    val name: String,
    val available: Boolean,
    val maxDurationLabel: String,
    val resolutionLabel: String,
    val costDisclosure: String,
    val statusDetail: String
)

class RemoteVeoClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun probeBackend(baseUrl: String): VideoProviderCapability = withContext(Dispatchers.IO) {
        val clean = baseUrl.trim().trimEnd('/')
        if (clean.isBlank() || (!clean.startsWith("https://") && !clean.startsWith("http://"))) {
            return@withContext VideoProviderCapability(
                id = "remote_veo",
                name = "Cloud Veo Video Backend",
                available = false,
                maxDurationLabel = "Up to 30+ min via scene stitching",
                resolutionLabel = "720p / 1080p",
                costDisclosure = "Metered per generated clip on your authorized cloud billing account.",
                statusDetail = "Not configured. Local ORION Studio works offline & standalone. Add a backend URL in Settings to enable Cloud Veo."
            )
        }
        return@withContext try {
            val req = Request.Builder().url("$clean/api/health").get().build()
            client.newCall(req).execute().use { res ->
                if (res.isSuccessful) {
                    val body = res.body?.string().orEmpty()
                    val json = runCatching { JSONObject(body) }.getOrNull()
                    val veoReady = json?.optBoolean("veoConfigured", false) ?: false
                    VideoProviderCapability(
                        id = "remote_veo",
                        name = "Cloud Veo Video Backend",
                        available = veoReady,
                        maxDurationLabel = "Long-form clip stitching",
                        resolutionLabel = "720p / 1080p",
                        costDisclosure = "Billed via your backend's authorized Vertex AI / Veo quota.",
                        statusDetail = if (veoReady) {
                            "Connected & Cloud Veo API authorized."
                        } else {
                            "Backend reachable, but Veo credentials are not enabled on server."
                        }
                    )
                } else {
                    VideoProviderCapability(
                        id = "remote_veo",
                        name = "Cloud Veo Video Backend",
                        available = false,
                        maxDurationLabel = "N/A",
                        resolutionLabel = "720p / 1080p",
                        costDisclosure = "Requires active cloud billing on backend.",
                        statusDetail = "Backend returned HTTP ${res.code}. Local ORION Studio remains active."
                    )
                }
            }
        } catch (e: Exception) {
            VideoProviderCapability(
                id = "remote_veo",
                name = "Cloud Veo Video Backend",
                available = false,
                maxDurationLabel = "N/A",
                resolutionLabel = "720p / 1080p",
                costDisclosure = "Requires active cloud billing on backend.",
                statusDetail = "Unreachable (${e.localizedMessage ?: "network error"}). Local ORION Studio remains active."
            )
        }
    }

    suspend fun submitRemoteJob(
        baseUrl: String,
        prompt: String,
        aspectRatio: String,
        resolution: String,
        durationMinutes: Int,
        voiceLanguage: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val clean = baseUrl.trim().trimEnd('/')
        try {
            val payload = JSONObject().apply {
                put("prompt", prompt)
                put("aspectRatio", aspectRatio)
                put("resolution", resolution)
                put("durationMinutes", durationMinutes)
                put("voiceLanguage", voiceLanguage)
            }.toString()

            val req = Request.Builder()
                .url("$clean/api/video/generate")
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Cloud Veo backend error (${res.code}): ${body.take(200)}")
                    )
                }
                val jobId = runCatching { JSONObject(body).optString("jobId") }.getOrDefault("")
                Result.success(jobId.ifBlank { "remote_submitted" })
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun defaultLocalStudioCapability(deviceProfile: DeviceVideoProfile?): VideoProviderCapability = VideoProviderCapability(
        id = "orion_studio",
        name = "ORION Local Studio Engine (Active)",
        available = true,
        maxDurationLabel = "Multi-scene projects with full timeline editing",
        resolutionLabel = if (deviceProfile?.supports1080p == true) "480p / 720p / 1080p MP4" else "480p / 720p MP4 (Low-RAM Safe)",
        costDisclosure = "Local photo-to-video, timeline editing, music mixing & MP4 export are 100% on-device. AI storyboard + keyframes use Firebase AI Logic.",
        statusDetail = deviceProfile?.hardwareSummary ?: "Ready: On-device H.264 MP4 + AAC music muxing."
    )
}
