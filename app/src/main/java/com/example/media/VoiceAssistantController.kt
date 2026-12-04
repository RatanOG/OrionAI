package com.example.media

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

data class VoiceUiState(
    val listening: Boolean = false,
    val speaking: Boolean = false,
    val partialTranscript: String = "",
    val rmsLevel: Float = 0f,
    val errorMessage: String? = null,
    val ttsReady: Boolean = false,
    val speechAvailable: Boolean = true
)

class VoiceAssistantController(private val context: Context) {
    private val appContext = context.applicationContext

    private val _state = MutableStateFlow(
        VoiceUiState(speechAvailable = SpeechRecognizer.isRecognitionAvailable(appContext))
    )
    val state: StateFlow<VoiceUiState> = _state.asStateFlow()

    private var tts: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var currentLocaleTag: String = "en-IN"
    private var currentSpeed: Float = 1.0f
    private var currentPitch: Float = 1.0f

    init {
        tts = TextToSpeech(appContext) { status ->
            val ready = status == TextToSpeech.SUCCESS
            if (ready) {
                applyTtsConfig(currentLocaleTag, currentSpeed, currentPitch)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _state.value = _state.value.copy(speaking = true, errorMessage = null)
                    }

                    override fun onDone(utteranceId: String?) {
                        _state.value = _state.value.copy(speaking = false)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _state.value = _state.value.copy(speaking = false)
                    }
                })
            }
            _state.value = _state.value.copy(ttsReady = ready)
        }
    }

    fun applyTtsConfig(localeTag: String, speed: Float, pitch: Float) {
        currentLocaleTag = localeTag
        currentSpeed = speed.coerceIn(0.5f, 2.0f)
        currentPitch = pitch.coerceIn(0.5f, 2.0f)
        val locale = Locale.forLanguageTag(localeTag)
        tts?.language = locale
        tts?.setSpeechRate(currentSpeed)
        tts?.setPitch(currentPitch)
    }

    fun speak(
        text: String,
        localeTag: String = currentLocaleTag,
        speed: Float = currentSpeed,
        pitch: Float = currentPitch,
        onFinished: (() -> Unit)? = null
    ) {
        val clean = text
            .replace(Regex("```[\\s\\S]*?```"), " code block ")
            .replace(Regex("[#*_`~>]"), "")
            .trim()
        if (clean.isBlank()) {
            onFinished?.invoke()
            return
        }
        applyTtsConfig(localeTag, speed, pitch)
        val utteranceId = UUID.randomUUID().toString()
        if (onFinished != null) {
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {
                    _state.value = _state.value.copy(speaking = true)
                }

                override fun onDone(id: String?) {
                    _state.value = _state.value.copy(speaking = false)
                    if (id == utteranceId) onFinished()
                }

                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) {
                    _state.value = _state.value.copy(speaking = false)
                    if (id == utteranceId) onFinished()
                }
            })
        }
        _state.value = _state.value.copy(speaking = true, errorMessage = null)
        tts?.speak(clean.take(3800), TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    fun stopSpeaking() {
        tts?.stop()
        _state.value = _state.value.copy(speaking = false)
    }

    fun startListening(
        localeTag: String = currentLocaleTag,
        onResult: (String) -> Unit
    ) {
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            _state.value = _state.value.copy(
                speechAvailable = false,
                errorMessage = "Speech recognition service is unavailable on this device."
            )
            return
        }

        stopSpeaking()
        stopListening()

        val recognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
        speechRecognizer = recognizer

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _state.value = _state.value.copy(listening = true, partialTranscript = "", errorMessage = null)
            }

            override fun onBeginningOfSpeech() {}

            override fun onRmsChanged(rmsdB: Float) {
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                _state.value = _state.value.copy(rmsLevel = normalized)
            }

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                _state.value = _state.value.copy(listening = false, rmsLevel = 0f)
            }

            override fun onError(error: Int) {
                val message = when (error) {
                    SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during speech recognition."
                    SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Tap mic to try again."
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected."
                    else -> "Voice recognition unavailable (code $error)."
                }
                _state.value = _state.value.copy(listening = false, rmsLevel = 0f, errorMessage = message)
            }

            override fun onResults(results: Bundle?) {
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                _state.value = _state.value.copy(listening = false, partialTranscript = spoken, rmsLevel = 0f)
                if (spoken.isNotBlank()) {
                    onResult(spoken)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (partial.isNotBlank()) {
                    _state.value = _state.value.copy(partialTranscript = partial)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        _state.value = _state.value.copy(listening = true, errorMessage = null)
        recognizer.startListening(intent)
    }

    fun stopListening() {
        try {
            speechRecognizer?.stopListening()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        } finally {
            speechRecognizer = null
            _state.value = _state.value.copy(listening = false, rmsLevel = 0f)
        }
    }

    fun release() {
        stopListening()
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
