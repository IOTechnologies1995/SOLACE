package com.example.speech

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import com.example.model.VoiceEngineMode
import com.example.model.VoiceGender
import com.example.model.VoiceProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private const val TAG = "SolaceSpeechEngine"

/**
 * Coordinates natural human voice playback (Gemini Neural TTS via AudioTrack with true PCM
 * RMS waveform metering, plus automatic Male/Female On-Device Android TTS fallback) and
 * real-time SpeechRecognizer voice capture.
 *
 * Includes the phonetic fix so "Solace" is always spoken as "Sole-liss".
 */
class SolaceSpeechEngine(
    private val context: Context,
    private val neuralTtsClient: GeminiNeuralTtsClient = GeminiNeuralTtsClient()
) : TextToSpeech.OnInitListener {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var ttsUnavailable = false

    private var voiceProfile: VoiceProfile = VoiceProfile.AOEDE
    private var voiceEngineMode: VoiceEngineMode = VoiceEngineMode.NEURAL_AI
    private var speechRate = 1.00f
    private var speechPitch = 1.00f
    private var hasDistinctGenderOnDeviceVoice = false

    private var speechRecognizer: SpeechRecognizer? = null
    private var onFinalTranscript: ((String) -> Unit)? = null
    private var onListeningError: ((String) -> Unit)? = null
    private var listeningWatchdogJob: Job? = null

    // Pipelined neural speech queue
    private data class NeuralSpeechItem(
        val displayPhrase: String,
        val phoneticText: String,
        val profile: VoiceProfile,
        val audioDeferred: Deferred<SynthesizedAudio?>
    )

    private val neuralQueue = ArrayDeque<NeuralSpeechItem>()
    private var neuralConsumerJob: Job? = null
    @Volatile
    private var activeAudioTrack: AudioTrack? = null

    // On-device Android TTS + fallback cadence state
    private var speakingPulseJob: Job? = null
    private var fallbackCadenceJob: Job? = null
    private val pendingOnDeviceUtterances = ArrayDeque<Pair<String, String>>() // display to phonetic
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
                Log.w(TAG, "TTS US English voice data missing (code=$langResult); visual fallback armed.")
                ttsUnavailable = true
                drainPendingOnDeviceToVisualCadence()
                return
            }

            applyOnDeviceVoiceSettings(engine)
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
                        if (activeUtteranceCount == 0 && fallbackQueue.isEmpty() && neuralQueue.isEmpty()) {
                            finishSpeakingState()
                        }
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    scope.launch {
                        activeUtteranceCount = (activeUtteranceCount - 1).coerceAtLeast(0)
                        if (activeUtteranceCount == 0 && fallbackQueue.isEmpty() && neuralQueue.isEmpty()) {
                            finishSpeakingState()
                        }
                    }
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    scope.launch {
                        Log.w(TAG, "On-device TTS error code=$errorCode for utterance=$utteranceId")
                        activeUtteranceCount = (activeUtteranceCount - 1).coerceAtLeast(0)
                        if (activeUtteranceCount == 0 && fallbackQueue.isEmpty() && neuralQueue.isEmpty()) {
                            finishSpeakingState()
                        }
                    }
                }
            })
            isTtsReady = true
            ttsUnavailable = false
            flushPendingOnDeviceUtterances()
        } else {
            Log.w(TAG, "TextToSpeech init failed (status=$status); visual cadence fallback armed.")
            ttsUnavailable = true
            drainPendingOnDeviceToVisualCadence()
        }
    }

    fun updateVoiceConfiguration(
        profile: VoiceProfile,
        engineMode: VoiceEngineMode,
        rate: Float,
        pitch: Float
    ) {
        val profileChanged = voiceProfile != profile
        voiceProfile = profile
        voiceEngineMode = engineMode
        speechRate = rate.coerceIn(0.75f, 1.35f)
        speechPitch = pitch.coerceIn(0.80f, 1.20f)
        val engine = tts
        if (isTtsReady && engine != null) {
            if (profileChanged) {
                selectOnDeviceVoiceForGender(engine, profile.gender)
            }
            applyEffectiveOnDeviceTuning(engine)
        }
    }

    private fun applyOnDeviceVoiceSettings(engine: TextToSpeech) {
        selectOnDeviceVoiceForGender(engine, voiceProfile.gender)
        applyEffectiveOnDeviceTuning(engine)
    }

    private fun applyEffectiveOnDeviceTuning(engine: TextToSpeech) {
        engine.setSpeechRate(speechRate)
        // If device lacks a dedicated male/female TTS voice pack, bias pitch subtly so gender is still distinct
        val effectivePitch = if (hasDistinctGenderOnDeviceVoice) {
            speechPitch
        } else {
            (speechPitch * voiceProfile.fallbackPitch).coerceIn(0.72f, 1.28f)
        }
        engine.setPitch(effectivePitch)
    }

    private fun selectOnDeviceVoiceForGender(engine: TextToSpeech, gender: VoiceGender) {
        try {
            val voices = engine.voices ?: return
            val englishVoices = voices.filter { voice ->
                voice.locale.language.equals("en", ignoreCase = true) &&
                    !voice.isNetworkConnectionRequired
            }
            if (englishVoices.isEmpty()) return

            val genderMatched = englishVoices.filter { matchesGenderHint(it, gender) }
            hasDistinctGenderOnDeviceVoice = genderMatched.isNotEmpty()
            val pool = genderMatched.ifEmpty { englishVoices }

            val bestVoice = pool
                .sortedWith(
                    compareByDescending<Voice> { it.quality }
                        .thenByDescending { it.locale == Locale.US }
                        .thenByDescending {
                            val lower = it.name.lowercase(Locale.US)
                            lower.contains("neural") || lower.contains("local")
                        }
                        .thenBy { it.latency }
                )
                .firstOrNull()

            if (bestVoice != null) {
                engine.voice = bestVoice
                Log.d(
                    TAG,
                    "Selected on-device TTS voice for ${gender.label}: ${bestVoice.name} (matched=$hasDistinctGenderOnDeviceVoice)"
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to query enhanced on-device TTS voices", e)
        }
    }

    private fun matchesGenderHint(voice: Voice, gender: VoiceGender): Boolean {
        val name = voice.name.lowercase(Locale.US)
        val features = voice.features?.joinToString(" ")?.lowercase(Locale.US).orEmpty()
        val combined = "$name $features"

        // Known Google Android TTS US/GB/AU voice identifiers
        val femaleTokens = listOf(
            "female", "woman", "sfg", "tpf", "tpc", "iob", "rjs", "gba", "gbb", "gbc", "fis", "lnh"
        )
        val maleTokens = listOf(
            "male", "man", "tpd", "iom", "iol", "gbd", "gbg", "aud", "auf", "stm"
        )

        return when (gender) {
            VoiceGender.FEMALE ->
                femaleTokens.any { combined.contains(it) } && !combined.contains(" male")
            VoiceGender.MALE ->
                maleTokens.any { token ->
                    if (token == "male") {
                        combined.contains("male") && !combined.contains("female")
                    } else {
                        combined.contains(token)
                    }
                }
        }
    }

    /**
     * Queues a natural phrase or paragraph for fluid spoken playback.
     * Uses Gemini Neural TTS (studio human voice) when enabled, prefetching in parallel
     * and falling back smoothly to Male/Female Android TTS if unavailable.
     */
    fun speakQueued(rawText: String, flushExisting: Boolean = false) {
        val cleanDisplay = cleanDisplayText(rawText)
        if (cleanDisplay.isBlank()) return
        val phonetic = applyPronunciationFixes(cleanDisplay)

        if (flushExisting) {
            stopSpeaking()
        }

        if (voiceEngineMode == VoiceEngineMode.NEURAL_AI) {
            enqueueNeuralSpeech(cleanDisplay, phonetic)
        } else {
            speakOnDevice(cleanDisplay, phonetic, flushExisting = false)
        }
    }

    private fun enqueueNeuralSpeech(displayPhrase: String, phoneticText: String) {
        val selectedProfile = voiceProfile
        // Kick off neural audio generation immediately so chunks pipeline seamlessly
        val deferred = scope.async(Dispatchers.IO) {
            neuralTtsClient.synthesize(phoneticText, selectedProfile)
        }
        neuralQueue.addLast(
            NeuralSpeechItem(
                displayPhrase = displayPhrase,
                phoneticText = phoneticText,
                profile = selectedProfile,
                audioDeferred = deferred
            )
        )
        ensureNeuralConsumerRunning()
    }

    private fun ensureNeuralConsumerRunning() {
        if (neuralConsumerJob?.isActive == true) return
        neuralConsumerJob = scope.launch {
            try {
                while (isActive && neuralQueue.isNotEmpty()) {
                    val item = neuralQueue.removeFirst()
                    val audio = try {
                        item.audioDeferred.await()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "Neural TTS item failed; falling back to on-device voice", e)
                        null
                    }

                    if (!isActive) break

                    if (audio != null && audio.pcmBytes.isNotEmpty()) {
                        _activeSpokenPhrase.value = item.displayPhrase
                        _isSpeaking.value = true
                        playPcmWithLiveMetering(audio)
                    } else {
                        // Seamless fallback to Male/Female on-device TTS so SOLACE always speaks
                        speakOnDeviceAndAwait(item.displayPhrase, item.phoneticText)
                    }
                }
            } finally {
                if (activeUtteranceCount == 0 && fallbackQueue.isEmpty() && neuralQueue.isEmpty()) {
                    finishSpeakingState()
                }
            }
        }
    }

    private suspend fun playPcmWithLiveMetering(audio: SynthesizedAudio) = withContext(Dispatchers.IO) {
        val channelMask = if (audio.channels == 2) {
            AudioFormat.CHANNEL_OUT_STEREO
        } else {
            AudioFormat.CHANNEL_OUT_MONO
        }
        val minBuf = AudioTrack.getMinBufferSize(
            audio.sampleRate,
            channelMask,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(audio.sampleRate)
                    .setChannelMask(channelMask)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        activeAudioTrack = track
        try {
            track.play()
            // Write ~40ms frames so live dot-matrix RMS stays responsive and stop() is instant
            val bytesPerSample = 2 * audio.channels
            val frameBytes = ((audio.sampleRate * 40 / 1000) * bytesPerSample)
                .coerceAtLeast(bytesPerSample * 160)
                .let { it - (it % bytesPerSample) }

            var offset = 0
            val total = audio.pcmBytes.size
            while (isActive && offset < total) {
                val count = minOf(frameBytes, total - offset)
                val rmsEnergy = computePcm16RmsEnergy(audio.pcmBytes, offset, count)
                val prev = _voiceEnergy.value
                _voiceEnergy.value = prev + (rmsEnergy - prev) * 0.52f

                val written = track.write(audio.pcmBytes, offset, count)
                if (written <= 0) break
                offset += written
            }
            // Allow final hardware audio buffer to drain smoothly
            if (isActive) {
                delay(120L)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AudioTrack playback failed", e)
        } finally {
            try {
                track.pause()
                track.flush()
                track.stop()
                track.release()
            } catch (_: Exception) {
            }
            if (activeAudioTrack === track) {
                activeAudioTrack = null
            }
        }
    }

    private fun computePcm16RmsEnergy(bytes: ByteArray, offset: Int, length: Int): Float {
        var sumSquares = 0.0
        var sampleCount = 0
        var i = offset
        val end = (offset + length - 1).coerceAtMost(bytes.size - 1)
        while (i < end) {
            val low = bytes[i].toInt() and 0xFF
            val high = bytes[i + 1].toInt()
            val sample = (high shl 8) or low
            val norm = sample / 32768.0
            sumSquares += norm * norm
            sampleCount++
            i += 2
        }
        if (sampleCount == 0) return 0.15f
        val rms = sqrt(sumSquares / sampleCount).toFloat()
        // Human speech typically has RMS ~0.04..0.28 -> lift smoothly into 0.16..1.0 for expressive dots
        return (rms * 3.8f).coerceIn(0.16f, 1.0f)
    }

    private suspend fun speakOnDeviceAndAwait(displayPhrase: String, phoneticText: String) {
        val doneSignal = CompletableDeferred<Unit>()
        speakOnDevice(displayPhrase, phoneticText, flushExisting = false)
        // Wait roughly for on-device speech completion before moving to next queued neural chunk
        val waitMs = estimateSpeechDurationMs(displayPhrase)
        scope.launch {
            delay(waitMs)
            doneSignal.complete(Unit)
        }
        doneSignal.await()
    }

    private fun speakOnDevice(displayPhrase: String, phoneticText: String, flushExisting: Boolean) {
        _activeSpokenPhrase.value = displayPhrase

        if (ttsUnavailable) {
            enqueueVisualCadence(displayPhrase)
            return
        }

        if (!isTtsReady) {
            pendingOnDeviceUtterances.addLast(displayPhrase to phoneticText)
            scope.launch {
                delay(1200L)
                if (!isTtsReady && pendingOnDeviceUtterances.isNotEmpty()) {
                    ttsUnavailable = true
                    drainPendingOnDeviceToVisualCadence()
                }
            }
            return
        }

        val id = UUID.randomUUID().toString()
        activeUtteranceCount++
        ttsActuallyStartedCurrentUtterance = false
        _isSpeaking.value = true
        startSpeakingEnvelope()

        val mode = if (flushExisting) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        val result = tts?.speak(phoneticText, mode, params, id) ?: TextToSpeech.ERROR
        if (result == TextToSpeech.ERROR) {
            activeUtteranceCount = (activeUtteranceCount - 1).coerceAtLeast(0)
            enqueueVisualCadence(displayPhrase)
        } else {
            val estimatedMs = estimateSpeechDurationMs(displayPhrase)
            scope.launch {
                delay(estimatedMs + 3500L)
                if (!ttsActuallyStartedCurrentUtterance && activeUtteranceCount > 0) {
                    activeUtteranceCount = (activeUtteranceCount - 1).coerceAtLeast(0)
                    if (activeUtteranceCount == 0 && fallbackQueue.isEmpty() && neuralQueue.isEmpty()) {
                        finishSpeakingState()
                    }
                }
            }
        }
    }

    private fun drainPendingOnDeviceToVisualCadence() {
        while (pendingOnDeviceUtterances.isNotEmpty()) {
            val (display, _) = pendingOnDeviceUtterances.removeFirst()
            enqueueVisualCadence(display)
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
            if (activeUtteranceCount == 0 && neuralQueue.isEmpty()) {
                finishSpeakingState()
            }
        }
    }

    private fun estimateSpeechDurationMs(text: String): Long {
        val wordCount = text.split(Regex("\\s+")).count { it.isNotBlank() }.coerceAtLeast(1)
        val msPerWord = (370f / speechRate).toLong().coerceIn(200L, 550L)
        return (wordCount * msPerWord).coerceAtLeast(1200L)
    }

    private fun flushPendingOnDeviceUtterances() {
        while (pendingOnDeviceUtterances.isNotEmpty()) {
            val (display, phonetic) = pendingOnDeviceUtterances.removeFirst()
            speakOnDevice(display, phonetic, flushExisting = false)
        }
    }

    fun stopSpeaking() {
        neuralConsumerJob?.cancel()
        neuralConsumerJob = null
        while (neuralQueue.isNotEmpty()) {
            neuralQueue.removeFirst().audioDeferred.cancel()
        }
        try {
            activeAudioTrack?.pause()
            activeAudioTrack?.flush()
            activeAudioTrack?.stop()
        } catch (_: Exception) {
        }

        pendingOnDeviceUtterances.clear()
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
            while (isActive && _isSpeaking.value && activeAudioTrack == null) {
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

    private var recognitionSession = 0L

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

        val session = ++recognitionSession
        var completed = false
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
                        if (session != recognitionSession || completed) return
                        completed = true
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
                            SpeechRecognizer.ERROR_CLIENT -> "Voice input session ended unexpectedly. Tap the mic to retry."
                            else -> "Voice input paused (code $error). You can type below."
                        }
                        onListeningError?.invoke(message)
                    }

                    override fun onResults(results: Bundle?) {
                        if (session != recognitionSession || completed) return
                        completed = true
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
                        if (session != recognitionSession || completed) return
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
        private val SOLACE_PRONUNCIATION_REGEX = Regex("\\b[Ss][Oo][Ll][Aa][Cc][Ee](?=('s|’s|\\b))")

        fun cleanDisplayText(text: String): String {
            return text
                .replace(Regex("```[\\s\\S]*?```"), " ")
                .replace(Regex("[`*_#~>]"), "")
                .replace(Regex("\\[(.*?)]\\((.*?)\\)"), "$1")
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        /**
         * Ensures both Neural AI TTS and On-Device Android TTS pronounce "Solace"
         * as "Sole Liss" (long 'O' as in "sole", followed by "liss").
         */
        fun applyPronunciationFixes(text: String): String {
            return SOLACE_PRONUNCIATION_REGEX.replace(text, "Sole liss")
        }

        fun sanitizeForSpeech(text: String): String {
            return applyPronunciationFixes(cleanDisplayText(text))
        }
    }
}
