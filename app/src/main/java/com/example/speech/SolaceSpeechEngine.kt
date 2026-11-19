package com.example.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID
import kotlin.math.sin
import kotlin.random.Random

private const val TAG = "SolaceSpeechEngine"

/**
 * Coordinates fluid sentence-by-sentence Android TextToSpeech output and real-time
 * SpeechRecognizer voice capture, publishing smooth acoustic energy values for the
 * Solace dot-matrix visualizer. Includes graceful visual cadence fallback when
 * device/emulator TTS engines are unavailable.
 */
class SolaceSpeechEngine(
    private val context: Context
) : TextToSpeech.OnInitListener {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var ttsUnavailable = false
    private var speechRate = 1.02f
    private var speechPitch = 0.98f

    private var speechRecognizer: SpeechRecognizer? = null
    private var onFinalTranscript: ((String) -> Unit)? = null
    private var onListeningError: ((String) -> Unit)? = null
    private var listeningWatchdogJob: Job? = null

    private var speakingPulseJob: Job? = null
    private var fallbackCadenceJob: Job? = null
    private val pendingUtterances = ArrayDeque<Pair<String, String>>()
    private val fallbackQueue = ArrayDeque<String>()
    private var activeUtteranceCount = 0
    private var ttsActuallyStartedCurrentUtterance = false
    private var wordPulseBoost = 0f

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _voiceEnergy = MutableStateFlow(0f)
    val voiceEnergy: StateFlow<Float> = _voiceEnergy.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _activeSpokenPhrase = MutableStateFlow("")
    val activeSpokenPhrase: StateFlow<String> = _activeSpokenPhrase.asStateFlow()

    val isRecognitionAvailable: Boolean
        get() = try {
            SpeechRecognizer.isRecognitionAvailable(context)
        } catch (e: Exception) {
            false
        }

    init {
        try {
            tts = TextToSpeech(context.applicationContext, this)
        } catch (e: Exception) {
            Log.e(TAG, "Unable to construct TextToSpeech", e)
            ttsUnavailable = true
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val engine = tts ?: run {
                ttsUnavailable = true
                return
            }
            val langResult = engine.setLanguage(Locale.US)
            if (langResult == TextToSpeech.LANG_MISSING_DATA ||
                langResult == TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                Log.w(TAG, "TTS US English voice data missing/unsupported (code=$langResult); enabling visual cadence fallback.")
                ttsUnavailable = true
                drainPendingToVisualCadence()
                return
            }

            selectMostNaturalVoice(engine)
            engine.setSpeechRate(speechRate)
            engine.setPitch(speechPitch)
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    scope.launch {
                        ttsActuallyStartedCurrentUtterance = true
                        _isSpeaking.value = true
                        wordPulseBoost = 0.85f
                        startSpeakingEnvelope()
                    }
                }

                override fun onRangeStart(
                    utteranceId: String?,
                    start: Int,
                    end: Int,
                    frame: Int
                ) {
                    scope.launch {
                        val wordLengthFactor = ((end - start).coerceIn(2, 12) / 12f)
                        wordPulseBoost = (0.55f + wordLengthFactor * 0.45f).coerceIn(0.45f, 1.0f)
                    }
                }

                override fun onDone(utteranceId: String?) {
                    scope.launch {
                        activeUtteranceCount = (activeUtteranceCount - 1).coerceAtLeast(0)
                        if (activeUtteranceCount == 0 && fallbackQueue.isEmpty()) {
                            finishSpeakingState()
                        }
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    scope.launch {
                        activeUtteranceCount = (activeUtteranceCount - 1).coerceAtLeast(0)
                        if (activeUtteranceCount == 0 && fallbackQueue.isEmpty()) {
                            finishSpeakingState()
                        }
                    }
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    scope.launch {
                        Log.w(TAG, "TTS error code=$errorCode for utterance=$utteranceId")
                        activeUtteranceCount = (activeUtteranceCount - 1).coerceAtLeast(0)
                        if (activeUtteranceCount == 0 && fallbackQueue.isEmpty()) {
                            finishSpeakingState()
                        }
                    }
                }
            })
            isTtsReady = true
            ttsUnavailable = false
            flushPendingUtterances()
        } else {
            Log.w(TAG, "TextToSpeech init failed (status=$status); enabling visual cadence fallback.")
            ttsUnavailable = true
            drainPendingToVisualCadence()
        }
    }

    private fun selectMostNaturalVoice(engine: TextToSpeech) {
        try {
            val voices = engine.voices ?: return
            val englishVoices = voices.filter { voice ->
                voice.locale.language.equals("en", ignoreCase = true) &&
                    !voice.isNetworkConnectionRequired
            }
            val bestVoice = englishVoices
                .sortedWith(
                    compareByDescending<Voice> { it.quality }
                        .thenByDescending { it.locale == Locale.US }
                        .thenByDescending {
                            val lower = it.name.lowercase()
                            lower.contains("neural") || lower.contains("local") || lower.contains("sfg")
                        }
                        .thenBy { it.latency }
                )
                .firstOrNull()
            if (bestVoice != null) {
                engine.voice = bestVoice
                Log.d(TAG, "Selected TTS voice: ${bestVoice.name} (quality=${bestVoice.quality})")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to query enhanced TTS voices", e)
        }
    }

    fun updateVoiceTuning(rate: Float, pitch: Float) {
        speechRate = rate.coerceIn(0.7f, 1.4f)
        speechPitch = pitch.coerceIn(0.75f, 1.25f)
        tts?.setSpeechRate(speechRate)
        tts?.setPitch(speechPitch)
    }

    /**
     * Queues a single natural clause or sentence for fluid playback while streaming.
     */
    fun speakQueued(rawText: String, flushExisting: Boolean = false) {
        val clean = sanitizeForSpeech(rawText)
        if (clean.isBlank()) return

        if (flushExisting) {
            stopSpeaking()
        }

        _activeSpokenPhrase.value = clean

        if (ttsUnavailable) {
            enqueueVisualCadence(clean)
            return
        }

        val id = UUID.randomUUID().toString()
        if (!isTtsReady) {
            pendingUtterances.addLast(id to clean)
            // If TTS takes longer than 1.2s to initialize on an emulator, animate visually so dots still respond
            scope.launch {
                delay(1200L)
                if (!isTtsReady && pendingUtterances.isNotEmpty()) {
                    ttsUnavailable = true
                    drainPendingToVisualCadence()
                }
            }
            return
        }

        activeUtteranceCount++
        ttsActuallyStartedCurrentUtterance = false
        _isSpeaking.value = true
        startSpeakingEnvelope()

        val mode = if (flushExisting) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        val result = tts?.speak(clean, mode, params, id) ?: TextToSpeech.ERROR
        if (result == TextToSpeech.ERROR) {
            activeUtteranceCount = (activeUtteranceCount - 1).coerceAtLeast(0)
            enqueueVisualCadence(clean)
        } else {
            // Watchdog in case an emulator TTS engine accepts speak() but never fires onDone
            val estimatedMs = estimateSpeechDurationMs(clean)
            scope.launch {
                delay(estimatedMs + 3500L)
                if (!ttsActuallyStartedCurrentUtterance && activeUtteranceCount > 0) {
                    activeUtteranceCount = (activeUtteranceCount - 1).coerceAtLeast(0)
                    if (activeUtteranceCount == 0 && fallbackQueue.isEmpty()) {
                        finishSpeakingState()
                    }
                }
            }
        }
    }

    private fun drainPendingToVisualCadence() {
        while (pendingUtterances.isNotEmpty()) {
            val (_, text) = pendingUtterances.removeFirst()
            enqueueVisualCadence(text)
        }
    }

    private fun enqueueVisualCadence(text: String) {
        fallbackQueue.addLast(text)
        if (fallbackCadenceJob?.isActive == true) return
        fallbackCadenceJob = scope.launch {
            while (isActive && fallbackQueue.isNotEmpty()) {
                val phrase = fallbackQueue.removeFirst()
                _activeSpokenPhrase.value = phrase
                _isSpeaking.value = true
                startSpeakingEnvelope()
                val words = phrase.split(" ").filter { it.isNotBlank() }
                val msPerWord = (340f / speechRate).toLong().coerceIn(180L, 480L)
                for (word in words) {
                    if (!isActive || !_isSpeaking.value) break
                    val weight = (word.length.coerceIn(2, 11) / 11f)
                    wordPulseBoost = (0.50f + weight * 0.50f).coerceIn(0.45f, 1.0f)
                    delay(msPerWord)
                }
                delay(180L)
            }
            if (activeUtteranceCount == 0) {
                finishSpeakingState()
            }
        }
    }

    private fun estimateSpeechDurationMs(text: String): Long {
        val wordCount = text.split(Regex("\\s+")).count { it.isNotBlank() }.coerceAtLeast(1)
        val msPerWord = (370f / speechRate).toLong().coerceIn(200L, 550L)
        return (wordCount * msPerWord).coerceAtLeast(1200L)
    }

    private fun flushPendingUtterances() {
        while (pendingUtterances.isNotEmpty()) {
            val (_, text) = pendingUtterances.removeFirst()
            speakQueued(text, flushExisting = false)
        }
    }

    fun stopSpeaking() {
        pendingUtterances.clear()
        fallbackQueue.clear()
        fallbackCadenceJob?.cancel()
        fallbackCadenceJob = null
        activeUtteranceCount = 0
        try {
            tts?.stop()
        } catch (e: Exception) {
            Log.w(TAG, "Error stopping TTS", e)
        }
        finishSpeakingState()
    }

    private fun startSpeakingEnvelope() {
        if (speakingPulseJob?.isActive == true) return
        speakingPulseJob = scope.launch {
            var t = 0f
            while (isActive && _isSpeaking.value) {
                val harmonic = (
                    0.46f +
                        0.26f * sin(t * 7.8f) +
                        0.16f * sin(t * 13.4f + 1.1f) +
                        0.12f * sin(t * 4.1f + 2.3f)
                    ).coerceIn(0.18f, 0.95f)
                val target = (harmonic * 0.55f + wordPulseBoost * 0.45f + Random.nextFloat() * 0.06f)
                    .coerceIn(0.20f, 1.0f)
                val current = _voiceEnergy.value
                _voiceEnergy.value = current + (target - current) * 0.35f
                wordPulseBoost = (wordPulseBoost * 0.90f).coerceAtLeast(0.28f)
                t += 0.032f
                delay(32L)
            }
        }
    }

    private fun finishSpeakingState() {
        speakingPulseJob?.cancel()
        speakingPulseJob = null
        _isSpeaking.value = false
        _activeSpokenPhrase.value = ""
        if (!_isListening.value) {
            _voiceEnergy.value = 0f
        }
    }

    fun startListening(
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        stopSpeaking()
        if (!isRecognitionAvailable) {
            onError("Voice recognition service is unavailable on this device. Type in the text box below.")
            return
        }

        onFinalTranscript = onResult
        onListeningError = onError
        _partialTranscript.value = ""
        listeningWatchdogJob?.cancel()

        try {
            speechRecognizer?.destroy()
            var readyFired = false
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        readyFired = true
                        listeningWatchdogJob?.cancel()
                        _isListening.value = true
                        _voiceEnergy.value = 0.22f
                    }

                    override fun onBeginningOfSpeech() {
                        readyFired = true
                        _isListening.value = true
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                        val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.12f, 1.0f)
                        val prev = _voiceEnergy.value
                        _voiceEnergy.value = prev + (normalized - prev) * 0.45f
                    }

                    override fun onBufferReceived(buffer: ByteArray?) = Unit

                    override fun onEndOfSpeech() {
                        _isListening.value = false
                        _voiceEnergy.value = 0f
                    }

                    override fun onError(error: Int) {
                        listeningWatchdogJob?.cancel()
                        _isListening.value = false
                        _voiceEnergy.value = 0f
                        val message = when (error) {
                            SpeechRecognizer.ERROR_AUDIO -> "Audio recording error. You can type below instead."
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
                            SpeechRecognizer.ERROR_NETWORK,
                            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during voice capture."
                            SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Tap the mic or type below."
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected. Tap the mic or type below."
                            SpeechRecognizer.ERROR_CLIENT -> "Voice recognition isn't active on this device. Use the text box below."
                            else -> "Voice input paused (code $error). You can type below."
                        }
                        onListeningError?.invoke(message)
                    }

                    override fun onResults(results: Bundle?) {
                        listeningWatchdogJob?.cancel()
                        _isListening.value = false
                        _voiceEnergy.value = 0f
                        val spoken = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        _partialTranscript.value = ""
                        if (spoken.isNotBlank()) {
                            onFinalTranscript?.invoke(spoken)
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        if (partial.isNotBlank()) {
                            _partialTranscript.value = partial
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            _isListening.value = true
            speechRecognizer?.startListening(intent)

            // Guard against emulators where RecognitionService binds but never responds
            listeningWatchdogJob = scope.launch {
                delay(4000L)
                if (_isListening.value && !readyFired) {
                    stopListening()
                    onListeningError?.invoke("Voice recognition didn't respond. Type your message below.")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start SpeechRecognizer", e)
            _isListening.value = false
            _voiceEnergy.value = 0f
            onError("Could not start voice input. You can type below instead.")
        }
    }

    fun stopListening() {
        listeningWatchdogJob?.cancel()
        listeningWatchdogJob = null
        try {
            speechRecognizer?.stopListening()
        } catch (e: Exception) {
            Log.w(TAG, "Error stopping SpeechRecognizer", e)
        }
        _isListening.value = false
        _partialTranscript.value = ""
        if (!_isSpeaking.value) {
            _voiceEnergy.value = 0f
        }
    }

    fun release() {
        stopListening()
        stopSpeaking()
        speechRecognizer?.destroy()
        speechRecognizer = null
        tts?.shutdown()
        tts = null
        scope.cancel()
    }

    companion object {
        fun sanitizeForSpeech(text: String): String {
            return text
                .replace(Regex("```[\\s\\S]*?```"), " ")
                .replace(Regex("[`*_#~>]"), "")
                .replace(Regex("\\[(.*?)]\\((.*?)\\)"), "$1")
                .replace(Regex("\\s+"), " ")
                .trim()
        }
    }
}
