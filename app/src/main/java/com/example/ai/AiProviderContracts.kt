package com.example.ai

import android.graphics.Bitmap
import com.example.data.ChatMessage
import com.example.data.OrionIntelligenceMode
import com.example.data.OrionModelTier
import kotlinx.coroutines.flow.Flow

data class AttachmentPayload(
    val fileName: String,
    val mimeType: String,
    val attachmentType: String, // "IMAGE", "PDF", "TXT", "DOCX"
    val bitmap: Bitmap? = null,
    val rawBytes: ByteArray? = null,
    val extractedText: String? = null
)

data class PlannedScene(
    val sceneNumber: Int,
    val title: String,
    val visualPrompt: String,
    val narrationText: String,
    val subtitleText: String,
    val overlayText: String,
    val transitionType: String,
    val durationSeconds: Int
)

data class PlannedVideoScript(
    val title: String,
    val summary: String,
    val scenes: List<PlannedScene>
)

enum class ImageAspectOption(val label: String, val ratioKey: String) {
    SQUARE("1:1", "1:1"),
    LANDSCAPE("16:9", "16:9"),
    PORTRAIT("9:16", "9:16"),
    CLASSIC("4:3", "4:3"),
    TALL("3:4", "3:4")
}

enum class ImageStudioPreset(val label: String, val promptPrefix: String) {
    GENERAL("Creative", ""),
    LOGO("Logo", "Minimalist vector brand logo design, clean geometric mark, centered composition, sharp edges: "),
    THUMBNAIL("Thumbnail", "High-contrast viral YouTube thumbnail composition, bold dramatic lighting, clear focal subject: "),
    WALLPAPER("Wallpaper", "Ultra-detailed atmospheric wallpaper artwork, cinematic lighting, rich depth, clean composition: ")
}

interface TextAiProvider {
    val providerName: String

    fun streamChatReply(
        history: List<ChatMessage>,
        userPrompt: String,
        attachment: AttachmentPayload?,
        modelTier: OrionModelTier,
        mode: OrionIntelligenceMode,
        languagePref: String,
        personalInstructions: String,
        activeMemories: List<String>,
        customSystemPrompt: String?
    ): Flow<String>

    suspend fun generateFollowUpSuggestions(
        lastUserPrompt: String,
        lastAssistantReply: String,
        languagePref: String
    ): List<String>

    suspend fun planVideoScript(
        prompt: String,
        mode: String,
        durationMinutes: Int,
        voiceLanguage: String,
        musicMood: String,
        fastPreset: Boolean,
        referenceImage: Bitmap?
    ): PlannedVideoScript
}

interface ImageAiProvider {
    val providerName: String

    suspend fun generateImage(
        prompt: String,
        aspect: ImageAspectOption,
        preset: ImageStudioPreset,
        highRes: Boolean = false
    ): Bitmap

    suspend fun editImage(
        sourceBitmap: Bitmap,
        instruction: String,
        aspect: ImageAspectOption
    ): Bitmap
}
