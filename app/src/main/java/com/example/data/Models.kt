package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Orion User",
    val themeMode: String = "DARK",
    val language: String = "AUTO",
    val defaultModelId: String = "orion_core",
    val memoryEnabled: Boolean = true,
    val personalInstructions: String = "",
    val voiceLocale: String = "en-IN",
    val voiceSpeed: Double = 1.0,
    val voicePitch: Double = 1.0,
    val videoBackendUrl: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Conversation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "New Conversation",
    val lastPreview: String = "",
    val modeId: String = "CHAT",
    val modelId: String = "orion_core",
    val assistantId: String = "",
    val pinned: Boolean = false,
    val archived: Boolean = false,
    val messageCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val conversationId: String = "",
    val role: String = "user",
    val content: String = "",
    val modeId: String = "CHAT",
    val modelLabel: String = "ORION Core",
    val attachmentName: String = "",
    val attachmentType: String = "",
    val edited: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AiMemory(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fact: String = "",
    val category: String = "PREFERENCE",
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CustomAssistant(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val tagline: String = "",
    val systemPrompt: String = "",
    val preferredModelId: String = "orion_core",
    val iconKey: String = "spark",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SavedPrompt(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val promptText: String = "",
    val category: String = "General",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class VideoJob(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "Untitled Project",
    val prompt: String = "",
    val mode: String = "TEXT_TO_VIDEO",
    val aspectRatio: String = "16:9",
    val resolution: String = "720p",
    val durationMinutes: Long = 1L,
    val voiceLanguage: String = "EN",
    val musicMood: String = "CINEMATIC",
    val musicVolume: Double = 0.35,
    val subtitlesEnabled: Boolean = true,
    val fastPreset: Boolean = true,
    val status: String = "PLANNING",
    val progressPercent: Long = 0L,
    val sceneCount: Long = 0L,
    val completedScenes: Long = 0L,
    val scriptSummary: String = "",
    val providerName: String = "ORION Studio Pipeline",
    val outputVideoPath: String = "",
    val errorMessage: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class VideoScene(
    @DocumentId val id: String = "",
    val userId: String = "",
    val jobId: String = "",
    val sceneNumber: Long = 1L,
    val title: String = "",
    val visualPrompt: String = "",
    val narrationText: String = "",
    val subtitleText: String = "",
    val overlayText: String = "",
    val overlayPosition: String = "TOP",
    val transitionType: String = "CROSSFADE",
    val durationSeconds: Long = 6L,
    val trimStartSec: Long = 0L,
    val trimEndSec: Long = 6L,
    val status: String = "PENDING",
    val localFramePath: String = "",
    val errorMessage: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun effectiveDurationSeconds(): Long {
        val safeEnd = trimEndSec.coerceIn(1L, durationSeconds.coerceAtLeast(1L))
        val safeStart = trimStartSec.coerceIn(0L, (safeEnd - 1L).coerceAtLeast(0L))
        return (safeEnd - safeStart).coerceAtLeast(1L)
    }
}

object VideoStudioCatalog {
    val transitions = listOf(
        "NONE" to "Cut",
        "CROSSFADE" to "Crossfade",
        "ZOOM_IN" to "Zoom In",
        "PAN_RIGHT" to "Pan Right",
        "SLIDE_LEFT" to "Slide Left",
        "FADE_BLACK" to "Fade Black"
    )
    val musicMoods = listOf(
        "NONE" to "Silent",
        "CINEMATIC" to "Cinematic",
        "LOFI" to "Lo-Fi Chill",
        "ELECTRONIC" to "Synth Pulse",
        "UPLIFTING" to "Uplifting"
    )
    val overlayPositions = listOf(
        "TOP" to "Top",
        "CENTER" to "Center",
        "BOTTOM" to "Bottom"
    )
}

// ORION AI Branded Model Tiers (Zero Gemini branding exposed in UI)
data class OrionModelTier(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val badge: String,
    val engineModelName: String,
    val thinkingProfile: String // "MINIMAL", "LOW", "MEDIUM", "HIGH"
)

object OrionModels {
    val all: List<OrionModelTier> = listOf(
        OrionModelTier(
            id = "orion_core",
            displayName = "ORION Core",
            subtitle = "Balanced speed, coding & multimodal intelligence",
            badge = "DEFAULT",
            engineModelName = "gemini-4-hydrogen",
            thinkingProfile = "LOW"
        ),
        OrionModelTier(
            id = "orion_flash",
            displayName = "ORION Pulse",
            subtitle = "Ultra-fast responses for quick chats & summaries",
            badge = "FAST",
            engineModelName = "gemini-3.5-flash-lite",
            thinkingProfile = "MINIMAL"
        ),
        OrionModelTier(
            id = "orion_deep",
            displayName = "ORION Deep",
            subtitle = "Extended multi-step reasoning, STEM & architecture",
            badge = "THINK",
            engineModelName = "gemini-4-hydrogen",
            thinkingProfile = "MEDIUM"
        ),
        OrionModelTier(
            id = "orion_apex",
            displayName = "ORION Apex",
            subtitle = "Maximum depth analysis & research synthesis",
            badge = "MAX",
            engineModelName = "gemini-3.8-flash",
            thinkingProfile = "HIGH"
        )
    )

    fun byId(id: String): OrionModelTier =
        all.firstOrNull { it.id == id } ?: all.first()
}

data class OrionIntelligenceMode(
    val id: String,
    val title: String,
    val shortLabel: String,
    val description: String,
    val systemDirective: String,
    val recommendedModelId: String,
    val starterPrompt: String
)

object OrionModes {
    val all: List<OrionIntelligenceMode> = listOf(
        OrionIntelligenceMode(
            id = "CHAT",
            title = "General Assistant",
            shortLabel = "Chat",
            description = "Natural conversations in English, Hindi & Hinglish",
            systemDirective = "Provide clear, helpful, human-like responses in the user's language (English, Hindi, or Hinglish). Offer concise follow-up ideas when relevant.",
            recommendedModelId = "orion_core",
            starterPrompt = "Help me plan a productive morning routine in Hinglish."
        ),
        OrionIntelligenceMode(
            id = "DEEP_THINK",
            title = "Deep Thinking",
            shortLabel = "Deep Think",
            description = "Structured first-principles analysis & trade-offs",
            systemDirective = "Think deeply from first principles. Break down assumptions, explore edge cases, evaluate trade-offs clearly, and deliver a comprehensive, well-structured answer.",
            recommendedModelId = "orion_deep",
            starterPrompt = "Compare microservices vs modular monolith for a 10-engineer startup."
        ),
        OrionIntelligenceMode(
            id = "REASONING",
            title = "Reasoning Mode",
            shortLabel = "Reason",
            description = "Step-by-step logical deduction & verification",
            systemDirective = "Show clear step-by-step reasoning, verify intermediate deductions, highlight constraints, and conclude with a definitive final answer.",
            recommendedModelId = "orion_deep",
            starterPrompt = "Solve this logic puzzle step by step and prove your answer."
        ),
        OrionIntelligenceMode(
            id = "FAST",
            title = "Fast Mode",
            shortLabel = "Fast",
            description = "Instant concise answers with low latency",
            systemDirective = "Be ultra-fast, direct, and concise. Give the core answer immediately with crisp bullet points.",
            recommendedModelId = "orion_flash",
            starterPrompt = "Give me 5 quick interview tips for Android developers."
        ),
        OrionIntelligenceMode(
            id = "WEB_SEARCH",
            title = "Web Research",
            shortLabel = "Web Search",
            description = "Fact-checked synthesis with citations & verification cues",
            systemDirective = "Act as an authoritative Web Research Assistant. Synthesize key facts, compare perspectives, cite verifiable reference terms/sources clearly, and explicitly note when live real-time data may vary.",
            recommendedModelId = "orion_core",
            starterPrompt = "Summarize the latest breakthroughs in solid-state EV batteries."
        ),
        OrionIntelligenceMode(
            id = "RESEARCH",
            title = "Research Assistant",
            shortLabel = "Research",
            description = "Deep executive reports, outlines & literature breakdowns",
            systemDirective = "Produce structured research briefs with Executive Summary, Key Findings, Comparative Analysis, Risks/Limitations, and Actionable Recommendations.",
            recommendedModelId = "orion_deep",
            starterPrompt = "Create a structured research report on India's renewable energy roadmap."
        ),
        OrionIntelligenceMode(
            id = "MATH",
            title = "Maths Solver",
            shortLabel = "Maths",
            description = "Step-by-step algebra, calculus, probability & proofs",
            systemDirective = "Solve mathematical problems step by step. State formulas used, show every algebraic transformation clearly, double-check arithmetic, and box/highlight the final answer.",
            recommendedModelId = "orion_deep",
            starterPrompt = "Solve the integral of x * e^(2x) dx step by step."
        ),
        OrionIntelligenceMode(
            id = "CODE",
            title = "Coding Assistant",
            shortLabel = "Code",
            description = "Clean production code, architecture & explanations",
            systemDirective = "Write clean, idiomatic, production-ready code with proper markdown fenced code blocks, complexity notes, and brief usage explanations.",
            recommendedModelId = "orion_core",
            starterPrompt = "Write a clean Kotlin Flow debounce search implementation in Jetpack Compose."
        ),
        OrionIntelligenceMode(
            id = "BUG_FIX",
            title = "Bug Fixer",
            shortLabel = "Bug Fix",
            description = "Root-cause diagnosis, stack trace analysis & patches",
            systemDirective = "Diagnose bugs systematically: identify root cause, explain why it happens, provide the minimal safe fix with code blocks, and suggest a regression test.",
            recommendedModelId = "orion_core",
            starterPrompt = "Help me diagnose a ConcurrentModificationException in Kotlin coroutines."
        ),
        OrionIntelligenceMode(
            id = "TRANSLATE",
            title = "Translator",
            shortLabel = "Translate",
            description = "Natural Hindi, English, Hinglish & global translation",
            systemDirective = "Translate accurately while preserving tone, idiom, and cultural nuance. Support English, Hindi (Devanagari), Hinglish, and major world languages. Offer formal and casual variants when helpful.",
            recommendedModelId = "orion_flash",
            starterPrompt = "Translate this email into polite Hindi and natural Hinglish."
        ),
        OrionIntelligenceMode(
            id = "WRITING",
            title = "Writing Assistant",
            shortLabel = "Write",
            description = "Emails, essays, scripts, resumes & copywriting",
            systemDirective = "Craft compelling, polished, publication-ready writing tailored to the requested audience and tone. Avoid clichés and filler.",
            recommendedModelId = "orion_core",
            starterPrompt = "Draft a crisp product launch announcement for an AI mobile app."
        ),
        OrionIntelligenceMode(
            id = "STUDY",
            title = "Study Assistant",
            shortLabel = "Study",
            description = "Concept mastery, quizzes, mnemonics & flashcards",
            systemDirective = "Teach clearly using intuitive analogies, structured notes, key takeaways, and 2-3 quick self-check practice questions at the end.",
            recommendedModelId = "orion_core",
            starterPrompt = "Explain neural backpropagation simply with a quiz at the end."
        ),
        OrionIntelligenceMode(
            id = "SUMMARIZE",
            title = "Summarizer",
            shortLabel = "Summary",
            description = "Condense long text, articles & uploaded documents",
            systemDirective = "Distill content into a crisp TL;DR, structured bullet highlights, key entities/metrics, and actionable next steps.",
            recommendedModelId = "orion_flash",
            starterPrompt = "Summarize the key points from my attached document."
        ),
        OrionIntelligenceMode(
            id = "CREATIVE",
            title = "Creative Studio",
            shortLabel = "Creative",
            description = "Stories, poetry, world-building & brainstorming",
            systemDirective = "Be vivid, original, and imaginative. Craft memorable imagery, engaging pacing, and fresh creative angles.",
            recommendedModelId = "orion_core",
            starterPrompt = "Write a gripping sci-fi opening scene set in Neo-Mumbai 2099."
        )
    )

    fun byId(id: String): OrionIntelligenceMode =
        all.firstOrNull { it.id == id } ?: all.first()
}
