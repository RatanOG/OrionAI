package com.example.viewmodel

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.AttachmentPayload
import com.example.ai.ImageAiProvider
import com.example.ai.ImageAspectOption
import com.example.ai.ImageStudioPreset
import com.example.ai.OrionAiEngine
import com.example.ai.TextAiProvider
import com.example.data.OrionModels
import com.example.data.OrionModes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val IMG_TAG = "ImageStudioVM"

enum class ImageWorkspaceTab(val label: String) {
    GENERATE("Generate"),
    EDIT("Edit / I2I"),
    UNDERSTAND("Understand")
}

data class GeneratedImageItem(
    val id: String,
    val prompt: String,
    val preset: ImageStudioPreset,
    val aspect: ImageAspectOption,
    val bitmap: Bitmap
)

data class ImageStudioUiState(
    val activeTab: ImageWorkspaceTab = ImageWorkspaceTab.GENERATE,
    val selectedPreset: ImageStudioPreset = ImageStudioPreset.GENERAL,
    val selectedAspect: ImageAspectOption = ImageAspectOption.SQUARE,
    val highRes: Boolean = false,
    val isLoading: Boolean = false,
    val currentBitmap: Bitmap? = null,
    val sourceBitmap: Bitmap? = null,
    val sourceFileName: String = "",
    val analysisText: String = "",
    val history: List<GeneratedImageItem> = emptyList(),
    val errorMessage: String? = null,
    val statusMessage: String? = null
)

class ImageStudioViewModel(
    private val imageProvider: ImageAiProvider,
    private val textProvider: TextAiProvider
) : ViewModel() {

    private val _uiState = MutableStateFlow(ImageStudioUiState())
    val uiState: StateFlow<ImageStudioUiState> = _uiState.asStateFlow()

    fun selectTab(tab: ImageWorkspaceTab) {
        _uiState.value = _uiState.value.copy(activeTab = tab, errorMessage = null)
    }

    fun selectPreset(preset: ImageStudioPreset) {
        _uiState.value = _uiState.value.copy(selectedPreset = preset)
    }

    fun selectAspect(aspect: ImageAspectOption) {
        _uiState.value = _uiState.value.copy(selectedAspect = aspect)
    }

    fun toggleHighRes(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(highRes = enabled)
    }

    fun setSourceBitmap(bitmap: Bitmap?, fileName: String = "Selected image") {
        _uiState.value = _uiState.value.copy(
            sourceBitmap = bitmap,
            sourceFileName = fileName,
            errorMessage = null
        )
    }

    fun useCurrentAsEditSource() {
        val current = _uiState.value.currentBitmap ?: return
        _uiState.value = _uiState.value.copy(
            sourceBitmap = current,
            sourceFileName = "ORION Generated Image",
            activeTab = ImageWorkspaceTab.EDIT,
            errorMessage = null
        )
    }

    fun selectHistoryItem(item: GeneratedImageItem) {
        _uiState.value = _uiState.value.copy(currentBitmap = item.bitmap, errorMessage = null)
    }

    fun clearMessages() {
        _uiState.value = _uiState.value.copy(errorMessage = null, statusMessage = null)
    }

    fun setStatus(msg: String) {
        _uiState.value = _uiState.value.copy(statusMessage = msg)
    }

    fun generateImage(prompt: String) {
        val clean = prompt.trim()
        if (clean.isEmpty() || _uiState.value.isLoading) return
        val state = _uiState.value

        viewModelScope.launch {
            _uiState.value = state.copy(isLoading = true, errorMessage = null, statusMessage = null)
            try {
                val bitmap = imageProvider.generateImage(
                    prompt = clean,
                    aspect = state.selectedAspect,
                    preset = state.selectedPreset,
                    highRes = state.highRes
                )
                val item = GeneratedImageItem(
                    id = System.currentTimeMillis().toString(),
                    prompt = clean,
                    preset = state.selectedPreset,
                    aspect = state.selectedAspect,
                    bitmap = bitmap
                )
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    currentBitmap = bitmap,
                    history = (listOf(item) + _uiState.value.history).take(12),
                    errorMessage = null
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(IMG_TAG, "Image generation timed out", e)
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    errorMessage = "Image generation timed out after 60s. Please retry."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(IMG_TAG, "Image generation failed", e)
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    errorMessage = e.localizedMessage
                        ?: "Image generation failed. Verify Firebase Blaze billing/quota for image generation."
                )
            }
        }
    }

    fun editSourceImage(instruction: String) {
        val clean = instruction.trim()
        val src = _uiState.value.sourceBitmap
        if (src == null) {
            _uiState.value = _uiState.value.copy(errorMessage = "Select or generate a source image first.")
            return
        }
        if (clean.isEmpty() || _uiState.value.isLoading) return

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null, statusMessage = null)
            try {
                val edited = imageProvider.editImage(
                    sourceBitmap = src,
                    instruction = clean,
                    aspect = _uiState.value.selectedAspect
                )
                val item = GeneratedImageItem(
                    id = System.currentTimeMillis().toString(),
                    prompt = "Edit: $clean",
                    preset = ImageStudioPreset.GENERAL,
                    aspect = _uiState.value.selectedAspect,
                    bitmap = edited
                )
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    currentBitmap = edited,
                    history = (listOf(item) + _uiState.value.history).take(12),
                    errorMessage = null
                )
            } catch (e: TimeoutCancellationException) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    errorMessage = "Image editing timed out after 60s. Please retry."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(IMG_TAG, "Image edit failed", e)
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    errorMessage = e.localizedMessage ?: "Image editing failed."
                )
            }
        }
    }

    fun understandSourceImage(question: String) {
        val src = _uiState.value.sourceBitmap
        if (src == null) {
            _uiState.value = _uiState.value.copy(errorMessage = "Pick an image to analyze first.")
            return
        }
        if (_uiState.value.isLoading) return
        val effectiveQ = question.trim().ifBlank { "Describe this image in rich detail, including text, objects, lighting, and context." }

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, analysisText = "", errorMessage = null)
            try {
                val payload = AttachmentPayload(
                    fileName = _uiState.value.sourceFileName.ifBlank { "image.jpg" },
                    mimeType = "image/jpeg",
                    attachmentType = "IMAGE",
                    bitmap = src
                )
                var result = ""
                textProvider.streamChatReply(
                    history = emptyList(),
                    userPrompt = effectiveQ,
                    attachment = payload,
                    modelTier = OrionModels.byId("orion_core"),
                    mode = OrionModes.byId("CHAT"),
                    languagePref = "AUTO",
                    personalInstructions = "",
                    activeMemories = emptyList(),
                    customSystemPrompt = null
                ).collect { acc ->
                    result = acc
                    _uiState.value = _uiState.value.copy(analysisText = acc)
                }
                _uiState.value = _uiState.value.copy(isLoading = false, analysisText = result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(IMG_TAG, "Image understanding failed", e)
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    errorMessage = e.localizedMessage ?: "Image analysis failed."
                )
            }
        }
    }

    companion object {
        fun provideFactory(): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val engine = OrionAiEngine()
                ImageStudioViewModel(imageProvider = engine, textProvider = engine)
            }
        }
    }
}
