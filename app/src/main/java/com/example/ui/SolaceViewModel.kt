package com.example.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.FirebaseSolaceAiRepository
import com.example.data.SolaceAiRepository
import com.example.data.SolacePreferencesRepository
import com.example.model.AssistantPhase
import com.example.model.ConversationStyle
import com.example.model.MatrixDensity
import com.example.model.MessageRole
import com.example.model.SolaceMessage
import com.example.model.SolaceSettings
import com.example.speech.SolaceSpeechEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "SolaceViewModel"

data class SolaceUiState(
    val messages: List<SolaceMessage> = emptyList(),
    val inputText: String = "",
    val phase: AssistantPhase = AssistantPhase.IDLE,
    val voiceEnergy: Float = 0f,
    val partialTranscript: String = "",
    val activeSpokenPhrase: String = "",
    val settings: SolaceSettings = SolaceSettings(),
    val isSettingsOpen: Boolean = false,
    val errorMessage: String? = null,
    val statusBanner: String? = null
) {
    val isBusy: Boolean
        get() = phase == AssistantPhase.THINKING || phase == AssistantPhase.SPEAKING
}

class SolaceViewModel(
    application: Application,
    private val aiRepository: SolaceAiRepository,
    private val preferencesRepository: SolacePreferencesRepository,
    private val speechEngine: SolaceSpeechEngine
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(SolaceUiState())
    val uiState: StateFlow<SolaceUiState> = _uiState.asStateFlow()

    private val isGenerating = MutableStateFlow(false)
    private var generationJob: Job? = null
    private var lastSubmittedPrompt: String? = null

    init {
        viewModelScope.launch {
            preferencesRepository.settingsFlow.collect { settings ->
                speechEngine.updateVoiceTuning(
                    rate = settings.speechRate,
                    pitch = settings.speechPitch
                )
                _uiState.update { it.copy(settings = settings) }
            }
        }

        viewModelScope.launch {
            combine(
                speechEngine.isListening,
                isGenerating,
                speechEngine.isSpeaking,
                speechEngine.voiceEnergy,
                speechEngine.partialTranscript
            ) { listening, generating, speaking, energy, partial ->
                val phase = when {
                    listening -> AssistantPhase.LISTENING
                    speaking -> AssistantPhase.SPEAKING
                    generating -> AssistantPhase.THINKING
                    else -> AssistantPhase.IDLE
                }
                SpeechTelemetry(phase, energy, partial)
            }.collect { telemetry ->
                _uiState.update { state ->
                    state.copy(
                        phase = telemetry.phase,
                        voiceEnergy = telemetry.energy,
                        partialTranscript = telemetry.partial
                    )
                }
            }
        }

        viewModelScope.launch {
            speechEngine.activeSpokenPhrase.collect { phrase ->
                _uiState.update { it.copy(activeSpokenPhrase = phrase) }
            }
        }
    }

    fun updateInputText(newText: String) {
        _uiState.update { it.copy(inputText = newText, errorMessage = null) }
    }

    fun sendCurrentInput() {
        val text = _uiState.value.inputText.trim()
        if (text.isBlank()) return
        _uiState.update { it.copy(inputText = "", errorMessage = null) }
        sendPrompt(text)
    }

    fun sendPrompt(prompt: String) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isBlank()) return
        lastSubmittedPrompt = cleanPrompt

        generationJob?.cancel()
        speechEngine.stopListening()
        speechEngine.stopSpeaking()

        val priorHistory = _uiState.value.messages
        val userMessage = SolaceMessage(
            role = MessageRole.USER,
            text = cleanPrompt
        )
        val assistantPlaceholder = SolaceMessage(
            role = MessageRole.ASSISTANT,
            text = "",
            isStreaming = true
        )

        _uiState.update { state ->
            state.copy(
                messages = state.messages + userMessage + assistantPlaceholder,
                errorMessage = null,
                statusBanner = null
            )
        }

        generationJob = viewModelScope.launch {
            isGenerating.value = true
            val fullResponse = StringBuilder()
            val pendingSpeechBuffer = StringBuilder()
            val shouldSpeak = _uiState.value.settings.autoSpeak
            val style = _uiState.value.settings.conversationStyle

            try {
                aiRepository.streamReply(
                    prompt = cleanPrompt,
                    history = priorHistory,
                    style = style
                ).collect { chunk ->
                    fullResponse.append(chunk)
                    val updatedText = fullResponse.toString()

                    _uiState.update { state ->
                        state.copy(
                            messages = state.messages.map { msg ->
                                if (msg.id == assistantPlaceholder.id) {
                                    msg.copy(text = updatedText, isStreaming = true)
                                } else {
                                    msg
                                }
                            }
                        )
                    }

                    if (shouldSpeak) {
                        pendingSpeechBuffer.append(chunk)
                        val speakableSentences = extractCompletedSentences(pendingSpeechBuffer)
                        for (sentence in speakableSentences) {
                            speechEngine.speakQueued(sentence, flushExisting = false)
                        }
                    }
                }

                val finalText = fullResponse.toString().trim()
                if (finalText.isBlank()) {
                    _uiState.update { state ->
                        state.copy(
                            messages = state.messages.filterNot { it.id == assistantPlaceholder.id },
                            errorMessage = "Solace returned an empty response. Please try again."
                        )
                    }
                } else {
                    _uiState.update { state ->
                        state.copy(
                            messages = state.messages.map { msg ->
                                if (msg.id == assistantPlaceholder.id) {
                                    msg.copy(text = finalText, isStreaming = false)
                                } else {
                                    msg
                                }
                            }
                        )
                    }

                    if (shouldSpeak) {
                        val remainder = pendingSpeechBuffer.toString().trim()
                        if (remainder.isNotBlank()) {
                            speechEngine.speakQueued(remainder, flushExisting = false)
                        }
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Solace generation timed out", e)
                finalizeOnError(
                    assistantPlaceholder.id,
                    fullResponse.toString(),
                    "Response timed out after 60 seconds. Please try again."
                )
            } catch (e: CancellationException) {
                finalizeCancelledMessage(assistantPlaceholder.id, fullResponse.toString())
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Solace generation failed", e)
                val detail = e.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "${e.javaClass.simpleName}: Unable to reach Solace right now."
                finalizeOnError(
                    assistantPlaceholder.id,
                    fullResponse.toString(),
                    detail
                )
            } finally {
                isGenerating.value = false
            }
        }
    }

    private fun finalizeOnError(messageId: String, partial: String, errorText: String) {
        _uiState.update { state ->
            val updatedMessages = if (partial.isBlank()) {
                state.messages.filterNot { it.id == messageId }
            } else {
                state.messages.map { msg ->
                    if (msg.id == messageId) msg.copy(text = partial, isStreaming = false) else msg
                }
            }
            state.copy(
                messages = updatedMessages,
                errorMessage = errorText
            )
        }
    }

    private fun finalizeCancelledMessage(messageId: String, partial: String) {
        _uiState.update { state ->
            val updatedMessages = if (partial.isBlank()) {
                state.messages.filterNot { it.id == messageId }
            } else {
                state.messages.map { msg ->
                    if (msg.id == messageId) msg.copy(text = partial, isStreaming = false) else msg
                }
            }
            state.copy(messages = updatedMessages)
        }
    }

    fun startVoiceListening() {
        generationJob?.cancel()
        isGenerating.value = false
        _uiState.update { it.copy(errorMessage = null, statusBanner = null) }
        speechEngine.startListening(
            onResult = { spokenText ->
                if (spokenText.isNotBlank()) {
                    sendPrompt(spokenText)
                }
            },
            onError = { message ->
                _uiState.update { it.copy(statusBanner = message) }
            }
        )
    }

    fun stopVoiceListening() {
        speechEngine.stopListening()
    }

    fun stopActiveResponse() {
        generationJob?.cancel()
        isGenerating.value = false
        speechEngine.stopSpeaking()
        speechEngine.stopListening()
    }

    fun replayMessage(text: String) {
        speechEngine.speakQueued(text, flushExisting = true)
    }

    fun testVoiceAndMatrix() {
        speechEngine.speakQueued(
            "Solace core online. Acoustic calibration complete and dot matrix responding smoothly.",
            flushExisting = true
        )
    }

    fun toggleAutoSpeak() {
        val next = !_uiState.value.settings.autoSpeak
        if (!next) {
            speechEngine.stopSpeaking()
        }
        viewModelScope.launch {
            preferencesRepository.setAutoSpeak(next)
        }
    }

    fun setSpeechRate(rate: Float) {
        viewModelScope.launch {
            preferencesRepository.setSpeechRate(rate)
        }
    }

    fun setSpeechPitch(pitch: Float) {
        viewModelScope.launch {
            preferencesRepository.setSpeechPitch(pitch)
        }
    }

    fun setMatrixDensity(density: MatrixDensity) {
        viewModelScope.launch {
            preferencesRepository.setMatrixDensity(density)
        }
    }

    fun setConversationStyle(style: ConversationStyle) {
        viewModelScope.launch {
            preferencesRepository.setConversationStyle(style)
        }
    }

    fun openSettings() {
        _uiState.update { it.copy(isSettingsOpen = true) }
    }

    fun closeSettings() {
        _uiState.update { it.copy(isSettingsOpen = false) }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun clearStatusBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    fun retryLastPrompt() {
        val prompt = lastSubmittedPrompt ?: return
        sendPrompt(prompt)
    }

    fun showStatusNotice(message: String) {
        _uiState.update { it.copy(statusBanner = message) }
    }

    fun clearConversation() {
        stopActiveResponse()
        _uiState.update {
            it.copy(
                messages = emptyList(),
                inputText = "",
                errorMessage = null,
                statusBanner = null
            )
        }
    }

    override fun onCleared() {
        generationJob?.cancel()
        speechEngine.release()
        super.onCleared()
    }

    private fun extractCompletedSentences(buffer: StringBuilder): List<String> {
        val sentences = mutableListOf<String>()
        while (true) {
            val content = buffer.toString()
            val match = SENTENCE_BOUNDARY_REGEX.find(content) ?: break
            val endIndex = match.range.last + 1
            val candidate = content.substring(0, endIndex).trim()
            // Avoid flushing tiny fragments like "Dr." prematurely
            if (candidate.length < 18 && !candidate.endsWith("?") && !candidate.endsWith("!")) {
                break
            }
            sentences.add(candidate)
            buffer.delete(0, endIndex)
        }
        return sentences
    }

    private data class SpeechTelemetry(
        val phase: AssistantPhase,
        val energy: Float,
        val partial: String
    )

    class Factory(
        private val application: Application
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val repository: SolaceAiRepository = FirebaseSolaceAiRepository()
            val prefs = SolacePreferencesRepository(application.applicationContext)
            val speech = SolaceSpeechEngine(application.applicationContext)
            return SolaceViewModel(
                application = application,
                aiRepository = repository,
                preferencesRepository = prefs,
                speechEngine = speech
            ) as T
        }
    }

    companion object {
        private val SENTENCE_BOUNDARY_REGEX = Regex("[.!?](?:\\s+|\\n)|\\n+")
    }
}
