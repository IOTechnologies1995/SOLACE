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
import com.example.data.SolaceStreamEvent
import com.example.device.DeviceActionOutcome
import com.example.device.SolaceDeviceController
import com.example.model.AssistantPhase
import com.example.model.ConversationStyle
import com.example.model.DeviceActionKind
import com.example.model.ExecutedDeviceAction
import com.example.model.MatrixDensity
import com.example.model.MessageRole
import com.example.model.SolaceMessage
import com.example.model.SolaceSettings
import com.example.model.SolaceThemePreset
import com.example.model.VoiceEngineMode
import com.example.model.VoiceGender
import com.example.model.VoiceProfile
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
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale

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
    private val speechEngine: SolaceSpeechEngine,
    private val deviceController: SolaceDeviceController
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(SolaceUiState())
    val uiState: StateFlow<SolaceUiState> = _uiState.asStateFlow()

    private val isGenerating = MutableStateFlow(false)
    private var generationJob: Job? = null
    private var lastSubmittedPrompt: String? = null

    init {
        viewModelScope.launch {
            preferencesRepository.settingsFlow.collect { settings ->
                speechEngine.updateVoiceConfiguration(
                    profile = settings.voiceProfile,
                    engineMode = settings.voiceEngineMode,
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
            val executedActions = mutableListOf<ExecutedDeviceAction>()
            val currentSettings = _uiState.value.settings
            val shouldSpeak = currentSettings.autoSpeak
            val style = currentSettings.conversationStyle
            val isNeuralVoice = currentSettings.voiceEngineMode == VoiceEngineMode.NEURAL_AI
            var spokeFirstChunk = false

            try {
                (aiRepository as? FirebaseSolaceAiRepository)?.advancedModelEnabled = currentSettings.advancedModelEnabled
                aiRepository.streamReply(
                    prompt = cleanPrompt,
                    history = priorHistory,
                    style = style,
                    toolExecutor = { name, args -> executeToolCall(name, args) }
                ).collect { event ->
                    when (event) {
                        is SolaceStreamEvent.ActionExecuted -> {
                            executedActions.add(event.action)
                            _uiState.update { state ->
                                state.copy(
                                    messages = state.messages.map { msg ->
                                        if (msg.id == assistantPlaceholder.id) {
                                            msg.copy(actions = executedActions.toList())
                                        } else {
                                            msg
                                        }
                                    }
                                )
                            }
                        }

                        is SolaceStreamEvent.TextChunk -> {
                            fullResponse.append(event.text)
                            val updatedText = fullResponse.toString()

                            _uiState.update { state ->
                                state.copy(
                                    messages = state.messages.map { msg ->
                                        if (msg.id == assistantPlaceholder.id) {
                                            msg.copy(
                                                text = updatedText,
                                                isStreaming = true,
                                                actions = executedActions.toList()
                                            )
                                        } else {
                                            msg
                                        }
                                    }
                                )
                            }

                            if (shouldSpeak) {
                                pendingSpeechBuffer.append(event.text)
                                // For Neural Human AI voice, speak first sentence fast, then larger natural
                                // paragraphs (2 sentences / ~160 chars) so prosody stays deeply continuous
                                val minChars = if (isNeuralVoice && spokeFirstChunk) 140 else 20
                                val speakableChunks = extractCompletedChunks(
                                    buffer = pendingSpeechBuffer,
                                    minChars = minChars
                                )
                                for (chunkText in speakableChunks) {
                                    spokeFirstChunk = true
                                    speechEngine.speakQueued(chunkText, flushExisting = false)
                                }
                            }
                        }
                    }
                }

                val finalText = fullResponse.toString().trim()
                if (finalText.isBlank() && executedActions.isEmpty()) {
                    _uiState.update { state ->
                        state.copy(
                            messages = state.messages.filterNot { it.id == assistantPlaceholder.id },
                            errorMessage = "Solace returned an empty response. Please try again."
                        )
                    }
                } else {
                    val resolvedText = finalText.ifBlank {
                        executedActions.lastOrNull()?.title ?: "Done."
                    }
                    _uiState.update { state ->
                        state.copy(
                            messages = state.messages.map { msg ->
                                if (msg.id == assistantPlaceholder.id) {
                                    msg.copy(
                                        text = resolvedText,
                                        isStreaming = false,
                                        actions = executedActions.toList()
                                    )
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

    private suspend fun executeToolCall(
        name: String,
        args: Map<String, JsonElement>
    ): DeviceActionOutcome {
        return when (name) {
            "open_app" -> deviceController.openApp(args.stringArg("appName").orEmpty())
            "set_timer" -> deviceController.setTimer(
                seconds = args.intArg("seconds") ?: 60,
                label = args.stringArg("label")
            )
            "set_alarm" -> deviceController.setAlarm(
                hour = args.intArg("hour") ?: 8,
                minute = args.intArg("minute") ?: 0,
                label = args.stringArg("label")
            )
            "navigate_or_search_maps" -> deviceController.navigateOrSearchMaps(
                destination = args.stringArg("destination").orEmpty(),
                navigate = args.boolArg("navigate") ?: false
            )
            "compose_text_message" -> deviceController.composeTextMessage(
                recipient = args.stringArg("recipient").orEmpty(),
                message = args.stringArg("message").orEmpty()
            )
            "dial_phone" -> deviceController.dialPhone(args.stringArg("phoneNumber").orEmpty())
            "compose_email" -> deviceController.composeEmail(
                to = args.stringArg("to"),
                subject = args.stringArg("subject"),
                body = args.stringArg("body")
            )
            "play_or_search_media" -> deviceController.playOrSearchMedia(
                query = args.stringArg("query").orEmpty(),
                appHint = args.stringArg("app")
            )
            "create_calendar_event" -> deviceController.createCalendarEvent(
                title = args.stringArg("title") ?: "New Event",
                description = args.stringArg("description"),
                location = args.stringArg("location")
            )
            "open_device_settings" -> deviceController.openDeviceSettings(
                section = args.stringArg("section") ?: "general"
            )
            "web_search_or_open_url" -> deviceController.webSearchOrOpenUrl(
                queryOrUrl = args.stringArg("queryOrUrl").orEmpty()
            )
            "change_solace_theme" -> handleThemeSwitchTool(args.stringArg("theme"))
            "change_solace_voice" -> handleVoiceSwitchTool(
                genderArg = args.stringArg("gender"),
                voiceNameArg = args.stringArg("voiceName")
            )
            else -> DeviceActionOutcome(
                toolJson = JsonObject(
                    mapOf(
                        "status" to JsonPrimitive("unsupported"),
                        "detail" to JsonPrimitive("Tool '$name' is not recognized.")
                    )
                ),
                executedAction = ExecutedDeviceAction(
                    kind = DeviceActionKind.SOLACE_CORE,
                    title = "Action unavailable",
                    subtitle = name,
                    succeeded = false
                )
            )
        }
    }

    private suspend fun handleThemeSwitchTool(themeArg: String?): DeviceActionOutcome {
        val raw = themeArg?.trim()?.uppercase(Locale.US).orEmpty()
        val preset = SolaceThemePreset.entries.find {
            it.name == raw || it.label.uppercase(Locale.US).contains(raw) || it.shortLabel.uppercase(Locale.US) == raw
        } ?: SolaceThemePreset.CYAN

        preferencesRepository.setThemePreset(preset)
        return DeviceActionOutcome(
            toolJson = JsonObject(
                mapOf(
                    "status" to JsonPrimitive("updated"),
                    "theme" to JsonPrimitive(preset.label)
                )
            ),
            executedAction = ExecutedDeviceAction(
                kind = DeviceActionKind.SOLACE_CORE,
                title = "Theme · ${preset.label}",
                subtitle = preset.description,
                succeeded = true,
                canRelaunch = false
            )
        )
    }

    private suspend fun handleVoiceSwitchTool(
        genderArg: String?,
        voiceNameArg: String?
    ): DeviceActionOutcome {
        val requestedProfile = voiceNameArg?.trim()?.let { rawName ->
            VoiceProfile.entries.find { it.displayName.equals(rawName, ignoreCase = true) }
        }
        val targetProfile = if (requestedProfile != null) {
            requestedProfile
        } else {
            val gender = when (genderArg?.trim()?.uppercase(Locale.US)) {
                "MALE" -> VoiceGender.MALE
                else -> VoiceGender.FEMALE
            }
            VoiceProfile.defaultFor(gender)
        }

        preferencesRepository.setVoiceProfile(targetProfile)
        speechEngine.updateVoiceConfiguration(
            profile = targetProfile,
            engineMode = _uiState.value.settings.voiceEngineMode,
            rate = _uiState.value.settings.speechRate,
            pitch = _uiState.value.settings.speechPitch
        )

        return DeviceActionOutcome(
            toolJson = JsonObject(
                mapOf(
                    "status" to JsonPrimitive("updated"),
                    "gender" to JsonPrimitive(targetProfile.gender.label),
                    "voice" to JsonPrimitive(targetProfile.displayName)
                )
            ),
            executedAction = ExecutedDeviceAction(
                kind = DeviceActionKind.SOLACE_CORE,
                title = "Voice · ${targetProfile.gender.label} (${targetProfile.displayName})",
                subtitle = targetProfile.description,
                succeeded = true,
                canRelaunch = false
            )
        )
    }

    fun relaunchDeviceAction(actionId: String) {
        val relaunched = deviceController.relaunchAction(actionId)
        if (!relaunched) {
            showStatusNotice("Could not launch that app on this device.")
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
        val current = _uiState.value.settings
        speechEngine.updateVoiceConfiguration(
            profile = current.voiceProfile,
            engineMode = current.voiceEngineMode,
            rate = current.speechRate,
            pitch = current.speechPitch
        )
        speechEngine.speakQueued(
            "Hi, I'm Solace. My ${current.voiceProfile.gender.label.lowercase(Locale.US)} voice is calibrated and ready whenever you need me.",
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

    fun setVoiceGender(gender: VoiceGender) {
        viewModelScope.launch {
            preferencesRepository.setVoiceGender(gender)
        }
    }

    fun setVoiceProfile(profile: VoiceProfile) {
        viewModelScope.launch {
            preferencesRepository.setVoiceProfile(profile)
        }
    }

    fun setVoiceEngineMode(mode: VoiceEngineMode) {
        viewModelScope.launch {
            preferencesRepository.setVoiceEngineMode(mode)
        }
    }

    fun setThemePreset(preset: SolaceThemePreset) {
        viewModelScope.launch {
            preferencesRepository.setThemePreset(preset)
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

    fun setAdvancedModel(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setAdvancedModel(enabled) }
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

    private fun extractCompletedChunks(buffer: StringBuilder, minChars: Int): List<String> {
        val chunks = mutableListOf<String>()
        while (true) {
            val content = buffer.toString()
            val match = SENTENCE_BOUNDARY_REGEX.find(content) ?: break
            val endIndex = match.range.last + 1
            val candidate = content.substring(0, endIndex).trim()
            if (candidate.length < minChars && !candidate.endsWith("?") && !candidate.endsWith("!")) {
                // Keep accumulating natural clauses until reaching the target chunk size
                val nextMatch = SENTENCE_BOUNDARY_REGEX.find(content, startIndex = endIndex) ?: break
                val combinedEnd = nextMatch.range.last + 1
                val combined = content.substring(0, combinedEnd).trim()
                if (combined.length < minChars) break
                chunks.add(combined)
                buffer.delete(0, combinedEnd)
                continue
            }
            chunks.add(candidate)
            buffer.delete(0, endIndex)
        }
        return chunks
    }

    private fun Map<String, JsonElement>.stringArg(key: String): String? =
        this[key]?.jsonPrimitive?.contentOrNull

    private fun Map<String, JsonElement>.intArg(key: String): Int? =
        this[key]?.jsonPrimitive?.intOrNull ?: this[key]?.jsonPrimitive?.contentOrNull?.toIntOrNull()

    private fun Map<String, JsonElement>.boolArg(key: String): Boolean? =
        this[key]?.jsonPrimitive?.booleanOrNull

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
            val device = SolaceDeviceController(application.applicationContext)
            return SolaceViewModel(
                application = application,
                aiRepository = repository,
                preferencesRepository = prefs,
                speechEngine = speech,
                deviceController = device
            ) as T
        }
    }

    companion object {
        private val SENTENCE_BOUNDARY_REGEX = Regex("[.!?](?:\\s+|\\n)|\\n+")
    }
}
