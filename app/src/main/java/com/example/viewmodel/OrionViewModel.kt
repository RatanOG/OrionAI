package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.AttachmentPayload
import com.example.ai.OrionAiEngine
import com.example.ai.TextAiProvider
import com.example.data.AiMemory
import com.example.data.ChatMessage
import com.example.data.Conversation
import com.example.data.CustomAssistant
import com.example.data.OrionModels
import com.example.data.OrionModes
import com.example.data.OrionRepository
import com.example.data.SavedPrompt
import com.example.data.UiState
import com.example.data.UserProfile
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val CHAT_VM_TAG = "OrionViewModel"

data class ChatComposerState(
    val activeConversationId: String? = null,
    val selectedModelId: String = "orion_core",
    val selectedModeId: String = "CHAT",
    val activeAssistantId: String = "",
    val streamingReply: String? = null,
    val isGenerating: Boolean = false,
    val pendingAttachment: AttachmentPayload? = null,
    val followUpSuggestions: List<String> = emptyList(),
    val errorMessage: String? = null,
    val statusBanner: String? = null,
    val voiceAutoReplyMode: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
class OrionViewModel(
    private val repository: OrionRepository,
    private val aiProvider: TextAiProvider,
    private val currentUserId: String,
    private val initialDisplayName: String
) : ViewModel() {

    private var generationJob: Job? = null

    val userProfile: StateFlow<UserProfile> = repository.observeUserProfile(currentUserId)
        .map { it ?: UserProfile(userId = currentUserId, displayName = initialDisplayName) }
        .catch { error ->
            if (isPureCancellation(error)) throw error
            Log.w(CHAT_VM_TAG, "Error observing profile", unwrapFirestore(error))
            emit(UserProfile(userId = currentUserId, displayName = initialDisplayName))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UserProfile(userId = currentUserId, displayName = initialDisplayName)
        )

    val conversationsState: StateFlow<UiState<List<Conversation>>> =
        repository.observeConversations(currentUserId)
            .map<List<Conversation>, UiState<List<Conversation>>> { UiState.Success(it) }
            .catch { error ->
                if (isPureCancellation(error)) throw error
                val root = unwrapFirestore(error)
                Log.w(CHAT_VM_TAG, "Error observing conversations", root)
                emit(UiState.Error(root.message ?: "Failed to load conversations."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    val memories: StateFlow<List<AiMemory>> = repository.observeMemories(currentUserId)
        .catch { error ->
            if (isPureCancellation(error)) throw error
            Log.w(CHAT_VM_TAG, "Error observing memories", unwrapFirestore(error))
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val assistants: StateFlow<List<CustomAssistant>> = repository.observeAssistants(currentUserId)
        .catch { error ->
            if (isPureCancellation(error)) throw error
            Log.w(CHAT_VM_TAG, "Error observing assistants", unwrapFirestore(error))
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val savedPrompts: StateFlow<List<SavedPrompt>> = repository.observeSavedPrompts(currentUserId)
        .catch { error ->
            if (isPureCancellation(error)) throw error
            Log.w(CHAT_VM_TAG, "Error observing saved prompts", unwrapFirestore(error))
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _composer = MutableStateFlow(ChatComposerState())
    val composer: StateFlow<ChatComposerState> = _composer.asStateFlow()

    val activeMessagesState: StateFlow<UiState<List<ChatMessage>>> = _composer
        .map { it.activeConversationId }
        .flatMapLatest { convId ->
            if (convId.isNullOrBlank()) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeMessages(currentUserId, convId)
                    .map<List<ChatMessage>, UiState<List<ChatMessage>>> { UiState.Success(it) }
                    .catch { error ->
                        if (isPureCancellation(error)) throw error
                        val root = unwrapFirestore(error)
                        Log.w(CHAT_VM_TAG, "Error observing messages", root)
                        emit(UiState.Error(root.message ?: "Failed to load messages."))
                    }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Success(emptyList())
        )

    init {
        viewModelScope.launch {
            repository.ensureUserProfile(currentUserId, initialDisplayName)
        }
    }

    fun startNewChat(
        modeId: String = "CHAT",
        modelId: String? = null,
        assistantId: String = ""
    ) {
        stopGeneration()
        val chosenModel = modelId ?: OrionModes.byId(modeId).recommendedModelId
        _composer.value = _composer.value.copy(
            activeConversationId = null,
            selectedModeId = modeId,
            selectedModelId = chosenModel,
            activeAssistantId = assistantId,
            streamingReply = null,
            pendingAttachment = null,
            followUpSuggestions = emptyList(),
            errorMessage = null
        )
    }

    fun selectConversation(conversation: Conversation) {
        stopGeneration()
        _composer.value = _composer.value.copy(
            activeConversationId = conversation.id,
            selectedModeId = conversation.modeId.ifBlank { "CHAT" },
            selectedModelId = conversation.modelId.ifBlank { "orion_core" },
            activeAssistantId = conversation.assistantId,
            streamingReply = null,
            followUpSuggestions = emptyList(),
            errorMessage = null
        )
    }

    fun selectModel(modelId: String) {
        _composer.value = _composer.value.copy(selectedModelId = modelId)
        val convId = _composer.value.activeConversationId ?: return
        viewModelScope.launch {
            repository.updateConversation(currentUserId, convId, modelId = modelId)
        }
    }

    fun selectMode(modeId: String) {
        val mode = OrionModes.byId(modeId)
        _composer.value = _composer.value.copy(
            selectedModeId = mode.id,
            selectedModelId = mode.recommendedModelId
        )
        val convId = _composer.value.activeConversationId ?: return
        viewModelScope.launch {
            repository.updateConversation(currentUserId, convId, modeId = mode.id, modelId = mode.recommendedModelId)
        }
    }

    fun selectAssistant(assistant: CustomAssistant?) {
        _composer.value = _composer.value.copy(
            activeAssistantId = assistant?.id.orEmpty(),
            selectedModelId = assistant?.preferredModelId ?: _composer.value.selectedModelId
        )
    }

    fun setPendingAttachment(payload: AttachmentPayload?) {
        _composer.value = _composer.value.copy(pendingAttachment = payload, errorMessage = null)
    }

    fun setVoiceAutoReplyMode(enabled: Boolean) {
        _composer.value = _composer.value.copy(voiceAutoReplyMode = enabled)
    }

    fun clearError() {
        _composer.value = _composer.value.copy(errorMessage = null)
    }

    fun clearStatusBanner() {
        _composer.value = _composer.value.copy(statusBanner = null)
    }

    fun sendMessage(
        rawText: String,
        onAssistantCompleted: ((String) -> Unit)? = null
    ) {
        val text = rawText.trim()
        val attachment = _composer.value.pendingAttachment
        if (text.isEmpty() && attachment == null) return
        if (_composer.value.isGenerating) return

        val effectivePrompt = text.ifBlank {
            when (attachment?.attachmentType) {
                "IMAGE" -> "Analyze this image thoroughly and highlight key details."
                "PDF", "DOCX", "TXT" -> "Summarize this document, extract key facts, and answer what matters most."
                else -> "Analyze this attachment."
            }
        }

        generationJob?.cancel()
        generationJob = viewModelScope.launch {
            val state = _composer.value
            val model = OrionModels.byId(state.selectedModelId)
            val mode = OrionModes.byId(state.selectedModeId)
            val currentHistory = (activeMessagesState.value as? UiState.Success)?.data.orEmpty()

            _composer.value = state.copy(
                isGenerating = true,
                streamingReply = "",
                pendingAttachment = null,
                followUpSuggestions = emptyList(),
                errorMessage = null
            )

            // 1. Ensure conversation exists
            val convId = state.activeConversationId ?: run {
                val autoTitle = effectivePrompt.replace("\n", " ").take(48).ifBlank { mode.title }
                val createResult = repository.createConversation(
                    userId = currentUserId,
                    title = autoTitle,
                    modeId = mode.id,
                    modelId = model.id,
                    assistantId = state.activeAssistantId
                )
                createResult.getOrElse { err ->
                    _composer.value = _composer.value.copy(
                        isGenerating = false,
                        streamingReply = null,
                        errorMessage = err.localizedMessage ?: "Could not create conversation."
                    )
                    return@launch
                }
            }

            _composer.value = _composer.value.copy(activeConversationId = convId)

            // 2. Persist user message
            repository.addMessage(
                userId = currentUserId,
                conversationId = convId,
                role = "user",
                content = effectivePrompt,
                modeId = mode.id,
                modelLabel = model.displayName,
                attachmentName = attachment?.fileName.orEmpty(),
                attachmentType = attachment?.attachmentType.orEmpty()
            ).onFailure { err ->
                _composer.value = _composer.value.copy(
                    isGenerating = false,
                    streamingReply = null,
                    errorMessage = err.localizedMessage ?: "Failed to save message."
                )
                return@launch
            }

            // 3. Stream AI response
            runAssistantGeneration(
                conversationId = convId,
                history = currentHistory,
                userPrompt = effectivePrompt,
                attachment = attachment,
                onAssistantCompleted = onAssistantCompleted
            )
        }
    }

    fun regenerateLastResponse(onAssistantCompleted: ((String) -> Unit)? = null) {
        if (_composer.value.isGenerating) return
        val convId = _composer.value.activeConversationId ?: return
        val messages = (activeMessagesState.value as? UiState.Success)?.data.orEmpty()
        val lastUserIndex = messages.indexOfLast { it.role == "user" }
        if (lastUserIndex < 0) return

        val lastUserMsg = messages[lastUserIndex]
        val trailingIds = messages.drop(lastUserIndex + 1).map { it.id }
        val priorHistory = messages.take(lastUserIndex)

        generationJob?.cancel()
        generationJob = viewModelScope.launch {
            _composer.value = _composer.value.copy(
                isGenerating = true,
                streamingReply = "",
                followUpSuggestions = emptyList(),
                errorMessage = null
            )
            if (trailingIds.isNotEmpty()) {
                repository.deleteMessagesAfter(currentUserId, convId, trailingIds)
            }
            runAssistantGeneration(
                conversationId = convId,
                history = priorHistory,
                userPrompt = lastUserMsg.content,
                attachment = null,
                onAssistantCompleted = onAssistantCompleted
            )
        }
    }

    fun editUserMessageAndResend(
        message: ChatMessage,
        newContent: String,
        onAssistantCompleted: ((String) -> Unit)? = null
    ) {
        val cleaned = newContent.trim()
        if (cleaned.isEmpty() || _composer.value.isGenerating) return
        val convId = _composer.value.activeConversationId ?: return
        val messages = (activeMessagesState.value as? UiState.Success)?.data.orEmpty()
        val idx = messages.indexOfFirst { it.id == message.id }
        if (idx < 0) return

        val trailingIds = messages.drop(idx + 1).map { it.id }
        val priorHistory = messages.take(idx)

        generationJob?.cancel()
        generationJob = viewModelScope.launch {
            _composer.value = _composer.value.copy(
                isGenerating = true,
                streamingReply = "",
                followUpSuggestions = emptyList(),
                errorMessage = null
            )
            repository.updateMessage(currentUserId, convId, message.id, cleaned)
            if (trailingIds.isNotEmpty()) {
                repository.deleteMessagesAfter(currentUserId, convId, trailingIds)
            }
            runAssistantGeneration(
                conversationId = convId,
                history = priorHistory,
                userPrompt = cleaned,
                attachment = null,
                onAssistantCompleted = onAssistantCompleted
            )
        }
    }

    fun stopGeneration() {
        val partial = _composer.value.streamingReply
        val convId = _composer.value.activeConversationId
        val wasGenerating = _composer.value.isGenerating
        generationJob?.cancel()
        generationJob = null
        _composer.value = _composer.value.copy(isGenerating = false, streamingReply = null)
        if (wasGenerating && !partial.isNullOrBlank() && !convId.isNullOrBlank()) {
            val model = OrionModels.byId(_composer.value.selectedModelId)
            viewModelScope.launch {
                repository.addMessage(
                    userId = currentUserId,
                    conversationId = convId,
                    role = "assistant",
                    content = "$partial\n\n_(Generation stopped)_",
                    modeId = _composer.value.selectedModeId,
                    modelLabel = model.displayName
                )
            }
        }
    }

    private suspend fun runAssistantGeneration(
        conversationId: String,
        history: List<ChatMessage>,
        userPrompt: String,
        attachment: AttachmentPayload?,
        onAssistantCompleted: ((String) -> Unit)?
    ) {
        val state = _composer.value
        val profile = userProfile.value
        val model = OrionModels.byId(state.selectedModelId)
        val mode = OrionModes.byId(state.selectedModeId)
        val activeMemFacts = if (profile.memoryEnabled) {
            memories.value.filter { it.active }.map { it.fact }
        } else emptyList()
        val customPrompt = assistants.value.firstOrNull { it.id == state.activeAssistantId }?.systemPrompt

        try {
            var latestReply = ""
            aiProvider.streamChatReply(
                history = history,
                userPrompt = userPrompt,
                attachment = attachment,
                modelTier = model,
                mode = mode,
                languagePref = profile.language,
                personalInstructions = profile.personalInstructions,
                activeMemories = activeMemFacts,
                customSystemPrompt = customPrompt
            ).collect { accumulated ->
                latestReply = accumulated
                _composer.value = _composer.value.copy(streamingReply = accumulated)
            }

            if (latestReply.isBlank()) {
                _composer.value = _composer.value.copy(
                    isGenerating = false,
                    streamingReply = null,
                    errorMessage = "ORION AI returned an empty response. Please retry."
                )
                return
            }

            repository.addMessage(
                userId = currentUserId,
                conversationId = conversationId,
                role = "assistant",
                content = latestReply,
                modeId = mode.id,
                modelLabel = model.displayName
            )

            _composer.value = _composer.value.copy(
                isGenerating = false,
                streamingReply = null,
                errorMessage = null
            )

            onAssistantCompleted?.invoke(latestReply)

            // Fetch smart follow-up suggestions asynchronously without blocking chat
            viewModelScope.launch {
                val suggestions = aiProvider.generateFollowUpSuggestions(
                    lastUserPrompt = userPrompt,
                    lastAssistantReply = latestReply,
                    languagePref = profile.language
                )
                if (_composer.value.activeConversationId == conversationId) {
                    _composer.value = _composer.value.copy(followUpSuggestions = suggestions)
                }
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(CHAT_VM_TAG, "Chat generation timed out", e)
            _composer.value = _composer.value.copy(
                isGenerating = false,
                streamingReply = null,
                errorMessage = "Response timed out. Check your connection and tap Retry."
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(CHAT_VM_TAG, "Chat generation failed", e)
            _composer.value = _composer.value.copy(
                isGenerating = false,
                streamingReply = null,
                errorMessage = e.localizedMessage ?: "Failed to generate response."
            )
        }
    }

    // --- CHAT MANAGEMENT ---

    fun renameConversation(conversationId: String, newTitle: String) {
        viewModelScope.launch {
            repository.updateConversation(currentUserId, conversationId, title = newTitle)
                .onSuccess { _composer.value = _composer.value.copy(statusBanner = "Conversation renamed.") }
                .onFailure { _composer.value = _composer.value.copy(errorMessage = it.localizedMessage) }
        }
    }

    fun togglePinConversation(conversation: Conversation) {
        viewModelScope.launch {
            repository.updateConversation(currentUserId, conversation.id, pinned = !conversation.pinned)
        }
    }

    fun toggleArchiveConversation(conversation: Conversation) {
        viewModelScope.launch {
            repository.updateConversation(currentUserId, conversation.id, archived = !conversation.archived)
            if (!conversation.archived && _composer.value.activeConversationId == conversation.id) {
                startNewChat()
            }
        }
    }

    fun deleteConversation(conversationId: String) {
        viewModelScope.launch {
            repository.deleteConversation(currentUserId, conversationId)
                .onSuccess {
                    if (_composer.value.activeConversationId == conversationId) {
                        startNewChat()
                    }
                    _composer.value = _composer.value.copy(statusBanner = "Conversation deleted.")
                }
                .onFailure { _composer.value = _composer.value.copy(errorMessage = it.localizedMessage) }
        }
    }

    fun buildConversationExportText(conversationTitle: String, messages: List<ChatMessage>): String {
        return buildString {
            appendLine("# ORION AI — $conversationTitle")
            appendLine()
            messages.forEach { msg ->
                val speaker = if (msg.role == "user") "You" else "ORION AI (${msg.modelLabel})"
                appendLine("### $speaker")
                if (msg.attachmentName.isNotBlank()) {
                    appendLine("_Attachment: ${msg.attachmentName} (${msg.attachmentType})_")
                }
                appendLine(msg.content)
                appendLine()
            }
        }
    }

    // --- PERSONALIZATION, MEMORY, ASSISTANTS, SAVED PROMPTS & SETTINGS ---

    fun updateProfileSettings(
        displayName: String? = null,
        themeMode: String? = null,
        language: String? = null,
        defaultModelId: String? = null,
        memoryEnabled: Boolean? = null,
        personalInstructions: String? = null,
        voiceLocale: String? = null,
        voiceSpeed: Double? = null,
        voicePitch: Double? = null,
        videoBackendUrl: String? = null
    ) {
        viewModelScope.launch {
            repository.updateUserProfile(
                userId = currentUserId,
                displayName = displayName,
                themeMode = themeMode,
                language = language,
                defaultModelId = defaultModelId,
                memoryEnabled = memoryEnabled,
                personalInstructions = personalInstructions,
                voiceLocale = voiceLocale,
                voiceSpeed = voiceSpeed,
                voicePitch = voicePitch,
                videoBackendUrl = videoBackendUrl
            ).onFailure {
                _composer.value = _composer.value.copy(errorMessage = it.localizedMessage ?: "Could not save settings.")
            }
        }
    }

    fun addMemory(fact: String, category: String) {
        viewModelScope.launch {
            repository.addMemory(currentUserId, fact, category)
                .onSuccess { _composer.value = _composer.value.copy(statusBanner = "Memory saved.") }
                .onFailure { _composer.value = _composer.value.copy(errorMessage = it.localizedMessage) }
        }
    }

    fun toggleMemory(memory: AiMemory) {
        viewModelScope.launch {
            repository.toggleMemory(currentUserId, memory.id, !memory.active)
        }
    }

    fun deleteMemory(memoryId: String) {
        viewModelScope.launch {
            repository.deleteMemory(currentUserId, memoryId)
        }
    }

    fun createAssistant(name: String, tagline: String, systemPrompt: String, modelId: String, iconKey: String) {
        viewModelScope.launch {
            repository.createAssistant(currentUserId, name, tagline, systemPrompt, modelId, iconKey)
                .onSuccess { _composer.value = _composer.value.copy(statusBanner = "Custom assistant created.") }
                .onFailure { _composer.value = _composer.value.copy(errorMessage = it.localizedMessage) }
        }
    }

    fun deleteAssistant(assistantId: String) {
        viewModelScope.launch {
            repository.deleteAssistant(currentUserId, assistantId)
        }
    }

    fun createSavedPrompt(title: String, promptText: String, category: String) {
        viewModelScope.launch {
            repository.createSavedPrompt(currentUserId, title, promptText, category)
                .onSuccess { _composer.value = _composer.value.copy(statusBanner = "Prompt template saved.") }
                .onFailure { _composer.value = _composer.value.copy(errorMessage = it.localizedMessage) }
        }
    }

    fun deleteSavedPrompt(promptId: String) {
        viewModelScope.launch {
            repository.deleteSavedPrompt(currentUserId, promptId)
        }
    }

    fun deleteAllData() {
        viewModelScope.launch {
            stopGeneration()
            repository.deleteAllUserData(currentUserId)
                .onSuccess {
                    startNewChat()
                    _composer.value = _composer.value.copy(statusBanner = "All chats, memories, and studio data deleted.")
                }
                .onFailure { _composer.value = _composer.value.copy(errorMessage = it.localizedMessage) }
        }
    }

    private fun unwrapFirestore(error: Throwable): Throwable =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull() ?: error

    private fun isPureCancellation(error: Throwable): Boolean {
        val fs = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        return fs == null && error is CancellationException
    }

    companion object {
        fun provideFactory(
            repository: OrionRepository,
            currentUserId: String,
            displayName: String
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                OrionViewModel(
                    repository = repository,
                    aiProvider = OrionAiEngine(),
                    currentUserId = currentUserId,
                    initialDisplayName = displayName
                )
            }
        }
    }
}
