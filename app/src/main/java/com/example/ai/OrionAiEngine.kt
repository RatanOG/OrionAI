package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.ChatMessage
import com.example.data.OrionIntelligenceMode
import com.example.data.OrionModelTier
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "OrionAiEngine"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val IMAGE_TIMEOUT_MS = 60_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

class OrionAiEngine : TextAiProvider, ImageAiProvider {
    override val providerName: String = "ORION Neural Cloud"

    private fun resolveThinkingLevel(modelName: String, requested: String): ThinkingLevel {
        return when (modelName) {
            "gemini-3.5-flash-lite" -> when (requested) {
                "HIGH" -> ThinkingLevel.HIGH
                "MEDIUM" -> ThinkingLevel.MEDIUM
                "LOW" -> ThinkingLevel.LOW
                else -> ThinkingLevel.MINIMAL
            }
            else -> when (requested) {
                // gemini-4-hydrogen and gemini-3.8-flash reject MINIMAL with HTTP 400
                "HIGH" -> ThinkingLevel.HIGH
                "MEDIUM" -> ThinkingLevel.MEDIUM
                else -> ThinkingLevel.LOW
            }
        }
    }

    private fun createTextModel(
        modelName: String,
        thinkingProfile: String,
        systemInstructionText: String
    ): GenerativeModel {
        val level = resolveThinkingLevel(modelName, thinkingProfile)
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content { text(systemInstructionText) }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) {
                return false
            }
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) ||
                TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary engine timed out after ${PRIMARY_TIMEOUT_MS}ms; switching to fallback", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary engine transient error; switching to fallback", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private fun buildSystemInstruction(
        mode: OrionIntelligenceMode,
        languagePref: String,
        personalInstructions: String,
        activeMemories: List<String>,
        customSystemPrompt: String?
    ): String {
        val languageDirective = when (languagePref) {
            "HI" -> "Respond primarily in natural Hindi (Devanagari script) unless code or technical identifiers require English."
            "HINGLISH" -> "Respond in natural, friendly Hinglish (Hindi written in Roman script mixed naturally with English)."
            "EN" -> "Respond in crisp, clear English."
            else -> "Detect and mirror the user's language seamlessly (English, Hindi, or Hinglish)."
        }

        return buildString {
            appendLine("You are ORION AI — an advanced, futuristic, deeply intelligent personal AI assistant.")
            appendLine("Tagline: Your Intelligence. Beyond Limits.")
            appendLine("Never refer to yourself as Gemini or Google AI; always identify as ORION AI.")
            appendLine("Active Intelligence Mode: ${mode.title}. ${mode.systemDirective}")
            appendLine("Language Guidance: $languageDirective")
            appendLine("Use clean Markdown headings, bullet lists, and fenced code blocks with language labels where appropriate.")
            if (!customSystemPrompt.isNullOrBlank()) {
                appendLine("Custom Assistant Persona Instructions:\n$customSystemPrompt")
            }
            if (personalInstructions.isNotBlank()) {
                appendLine("User Personal Instructions:\n$personalInstructions")
            }
            if (activeMemories.isNotEmpty()) {
                appendLine("Consented User Memory Facts (apply naturally when relevant):")
                activeMemories.take(15).forEach { appendLine("- $it") }
            }
        }
    }

    override fun streamChatReply(
        history: List<ChatMessage>,
        userPrompt: String,
        attachment: AttachmentPayload?,
        modelTier: OrionModelTier,
        mode: OrionIntelligenceMode,
        languagePref: String,
        personalInstructions: String,
        activeMemories: List<String>,
        customSystemPrompt: String?
    ): Flow<String> = flow {
        val systemText = buildSystemInstruction(
            mode = mode,
            languagePref = languagePref,
            personalInstructions = personalInstructions,
            activeMemories = activeMemories,
            customSystemPrompt = customSystemPrompt
        )

        val primary = createTextModel(
            modelName = modelTier.engineModelName,
            thinkingProfile = modelTier.thinkingProfile,
            systemInstructionText = systemText
        )
        val fallback = createTextModel(
            modelName = "gemini-3.5-flash-lite",
            thinkingProfile = "MINIMAL",
            systemInstructionText = systemText
        )

        val chatHistory: List<Content> = history.takeLast(18).map { msg ->
            content(role = if (msg.role == "assistant") "model" else "user") {
                text(msg.content)
            }
        }

        val outgoingContent: Content = content(role = "user") {
            if (attachment != null) {
                when {
                    attachment.bitmap != null -> {
                        image(attachment.bitmap)
                        text("Attached image: ${attachment.fileName}")
                    }
                    attachment.rawBytes != null && attachment.mimeType == "application/pdf" -> {
                        inlineData(attachment.rawBytes, "application/pdf")
                        text("Attached PDF document: ${attachment.fileName}")
                    }
                    !attachment.extractedText.isNullOrBlank() -> {
                        text(
                            "Attached ${attachment.attachmentType} document (${attachment.fileName}):\n" +
                                "--- BEGIN DOCUMENT ---\n${attachment.extractedText.take(36000)}\n--- END DOCUMENT ---"
                        )
                    }
                }
            }
            text(userPrompt)
        }

        var emittedAny = false
        try {
            withTimeout(PRIMARY_TIMEOUT_MS) {
                val chat = primary.startChat(history = chatHistory)
                val acc = StringBuilder()
                chat.sendMessageStream(outgoingContent).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        emittedAny = true
                        acc.append(delta)
                        emit(acc.toString())
                    }
                }
            }
            if (emittedAny) return@flow
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            if (emittedAny) throw e
            Log.w(TAG, "Primary stream timed out before first token; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (emittedAny || !isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary stream hit transient failure; failing over", e)
        }

        withTimeout(FALLBACK_TIMEOUT_MS) {
            val chat = fallback.startChat(history = chatHistory)
            val acc = StringBuilder()
            chat.sendMessageStream(outgoingContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    acc.append(delta)
                    emit(acc.toString())
                }
            }
        }
    }

    private val suggestionSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "suggestions" to Schema.array(
                    items = Schema.string(),
                    description = "Exactly 3 concise follow-up questions under 60 characters each."
                )
            )
        )
    }

    private val suggestionModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = suggestionSchema
                maxOutputTokens = 1024
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            }
        )
    }

    override suspend fun generateFollowUpSuggestions(
        lastUserPrompt: String,
        lastAssistantReply: String,
        languagePref: String
    ): List<String> {
        return try {
            val prompt = "Based on the conversation below, generate 3 short, smart follow-up prompts " +
                "the user might ask next (language preference: $languagePref).\n" +
                "User: ${lastUserPrompt.take(500)}\nAssistant: ${lastAssistantReply.take(1000)}"
            val jsonText = withTimeout(15_000L) {
                val sb = StringBuilder()
                suggestionModel.generateContentStream(prompt).collect { chunk ->
                    sb.append(chunk.text.orEmpty())
                }
                sb.toString()
            }
            if (jsonText.isBlank()) return emptyList()
            val obj = JSONObject(jsonText)
            val arr = obj.optJSONArray("suggestions") ?: return emptyList()
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }.take(3)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Follow-up suggestions skipped: ${e.message}")
            emptyList()
        }
    }

    private val videoPlanSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "title" to Schema.string(description = "Compelling short production title"),
                "summary" to Schema.string(description = "Overall script narrative arc summary"),
                "scenes" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "sceneNumber" to Schema.integer(description = "1-based index"),
                            "title" to Schema.string(description = "Short scene title"),
                            "visualPrompt" to Schema.string(description = "Rich cinematic visual prompt for scene frame generation"),
                            "narrationText" to Schema.string(description = "Voiceover script line in the requested language"),
                            "subtitleText" to Schema.string(description = "Concise subtitle caption line"),
                            "overlayText" to Schema.string(description = "Short punchy on-screen title badge under 40 chars"),
                            "transitionType" to Schema.enumeration(
                                values = listOf("NONE", "CROSSFADE", "ZOOM_IN", "PAN_RIGHT", "SLIDE_LEFT", "FADE_BLACK"),
                                description = "Transition effect into next scene"
                            ),
                            "durationSeconds" to Schema.integer(description = "Duration of scene in seconds (4 to 16)")
                        )
                    ),
                    description = "Ordered list of production scenes"
                )
            )
        )
    }

    private fun createVideoPlanModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = videoPlanSchema
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryVideoPlanner by lazy {
        createVideoPlanModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }
    private val fallbackVideoPlanner by lazy {
        createVideoPlanModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    override suspend fun planVideoScript(
        prompt: String,
        mode: String,
        durationMinutes: Int,
        voiceLanguage: String,
        musicMood: String,
        fastPreset: Boolean,
        referenceImage: Bitmap?
    ): PlannedVideoScript {
        val targetScenes = when {
            fastPreset && durationMinutes <= 1 -> 4
            fastPreset && durationMinutes <= 5 -> 6
            fastPreset -> 8
            durationMinutes <= 1 -> 5
            durationMinutes <= 5 -> 8
            else -> 10
        }

        val langDescription = when (voiceLanguage) {
            "HI" -> "Hindi (Devanagari script)"
            "HINGLISH" -> "Hinglish (natural conversational Hindi in Roman script mixed with English)"
            else -> "English"
        }

        val planPrompt = buildString {
            appendLine("You are the ORION AI Video Studio Director & Scriptwriter.")
            appendLine("Create a complete multi-scene storyboard plan for a $durationMinutes-minute video.")
            appendLine("Mode: $mode | Music Mood: $musicMood | Narration Language: $langDescription")
            appendLine("Produce exactly $targetScenes well-paced, cohesive scenes.")
            appendLine("Each visualPrompt must be vivid, cinematic, safe, and descriptive (no embedded text in frame).")
            appendLine("Each narrationText and subtitleText must be in $langDescription.")
            appendLine("Each overlayText should be a crisp 2-4 word scene title or empty if none.")
            appendLine("Creative brief: $prompt")
        }

        val inputContent = content {
            if (referenceImage != null) {
                image(referenceImage)
                text("Preserve this reference image's visual subject, palette, and atmosphere across scenes.")
            }
            text(planPrompt)
        }

        val rawJson = runWithFallback(primaryVideoPlanner, fallbackVideoPlanner) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(inputContent).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("Script planner returned an empty response.")
        }

        val root = JSONObject(rawJson)
        val title = root.optString("title", "ORION Production").ifBlank { "ORION Production" }
        val summary = root.optString("summary", "")
        val scenesArr = root.optJSONArray("scenes")
            ?: throw IllegalStateException("Script planner did not return scenes.")

        val scenes = (0 until scenesArr.length()).map { idx ->
            val s = scenesArr.getJSONObject(idx)
            val narration = s.optString("narrationText", "Scene ${idx + 1}").ifBlank { "Scene ${idx + 1}" }
            PlannedScene(
                sceneNumber = s.optInt("sceneNumber", idx + 1),
                title = s.optString("title", "Scene ${idx + 1}").ifBlank { "Scene ${idx + 1}" },
                visualPrompt = s.optString("visualPrompt", prompt).ifBlank { prompt },
                narrationText = narration,
                subtitleText = s.optString("subtitleText", narration),
                overlayText = s.optString("overlayText", ""),
                transitionType = s.optString("transitionType", "CROSSFADE"),
                durationSeconds = s.optInt("durationSeconds", 6).coerceIn(4, 16)
            )
        }

        if (scenes.isEmpty()) {
            throw IllegalStateException("No scenes were planned for this video.")
        }

        return PlannedVideoScript(title = title, summary = summary, scenes = scenes)
    }

    // --- IMAGE GENERATION & EDITING ("Nano Banana" via Firebase AI Logic) ---

    private fun mapAspectRatio(option: ImageAspectOption): AspectRatio = when (option) {
        ImageAspectOption.SQUARE -> AspectRatio.SQUARE_1x1
        ImageAspectOption.LANDSCAPE -> AspectRatio.LANDSCAPE_16x9
        ImageAspectOption.PORTRAIT -> AspectRatio.PORTRAIT_9x16
        ImageAspectOption.CLASSIC -> AspectRatio.LANDSCAPE_4x3
        ImageAspectOption.TALL -> AspectRatio.PORTRAIT_3x4
    }

    private fun createImageModel(aspect: ImageAspectOption, highRes: Boolean): GenerativeModel {
        val config = generationConfig {
            responseModalities = listOf(ResponseModality.IMAGE)
            imageConfig = ImageConfig.builder()
                .setAspectRatio(mapAspectRatio(aspect))
                .setImageSize(if (highRes) ImageSize.SIZE_2K else ImageSize.SIZE_1K)
                .build()
        }
        return Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = config
        )
    }

    override suspend fun generateImage(
        prompt: String,
        aspect: ImageAspectOption,
        preset: ImageStudioPreset,
        highRes: Boolean
    ): Bitmap {
        val model = createImageModel(aspect, highRes)
        val fullPrompt = "${preset.promptPrefix}$prompt".trim()
        return withTimeout(IMAGE_TIMEOUT_MS) {
            val response = model.generateContent(fullPrompt)
            val bitmap = response.candidates.firstOrNull()
                ?.content?.parts?.filterIsInstance<ImagePart>()
                ?.firstOrNull()?.image
            bitmap ?: throw IllegalStateException("Image engine returned no visual output. Check billing/quota or adjust prompt.")
        }
    }

    override suspend fun editImage(
        sourceBitmap: Bitmap,
        instruction: String,
        aspect: ImageAspectOption
    ): Bitmap {
        val model = createImageModel(aspect, highRes = false)
        return withTimeout(IMAGE_TIMEOUT_MS) {
            val response = model.generateContent(
                content {
                    image(sourceBitmap)
                    text(instruction)
                }
            )
            val bitmap = response.candidates.firstOrNull()
                ?.content?.parts?.filterIsInstance<ImagePart>()
                ?.firstOrNull()?.image
            bitmap ?: throw IllegalStateException("Image editor returned no edited image.")
        }
    }
}
