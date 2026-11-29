package com.example.speech

import android.util.Log
import com.example.model.VoiceProfile
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "GeminiNeuralTtsClient"
private const val TTS_MODEL_NAME = "gemini-3.1-flash-tts-preview"
private const val DEFAULT_SAMPLE_RATE = 24_000

data class SynthesizedAudio(
    val pcmBytes: ByteArray,
    val sampleRate: Int,
    val channels: Int
)

/**
 * Generates human-sounding, natural studio speech using Firebase AI Logic's
 * Gemini Flash TTS model (`gemini-3.1-flash-tts-preview`) with selectable
 * Male and Female neural voices.
 */
class GeminiNeuralTtsClient {

    private val modelCache = ConcurrentHashMap<VoiceProfile, GenerativeModel>()

    @OptIn(PublicPreviewAPI::class)
    private fun modelFor(profile: VoiceProfile): GenerativeModel {
        return modelCache.getOrPut(profile) {
            Firebase.ai.generativeModel(
                modelName = TTS_MODEL_NAME,
                generationConfig = generationConfig {
                    responseModalities = listOf(ResponseModality.AUDIO)
                    speechConfig = SpeechConfig(voice = Voice(profile.geminiVoiceName))
                }
            )
        }
    }

    suspend fun synthesize(
        phoneticText: String,
        profile: VoiceProfile
    ): SynthesizedAudio? = withContext(Dispatchers.IO) {
        val trimmed = phoneticText.trim()
        if (trimmed.isBlank()) return@withContext null

        val stylePrompt = "Speak in a warm, natural, calm human conversational voice with smooth rhythm and subtle pauses: $trimmed"

        try {
            val response = withTimeout(25_000L) {
                modelFor(profile).generateContent(stylePrompt)
            }

            val parts = response.candidates
                .firstOrNull()
                ?.content
                ?.parts
                .orEmpty()

            val audioPart = parts.filterIsInstance<InlineDataPart>().firstOrNull()
                ?: return@withContext null

            val rawBytes = audioPart.inlineData
            if (rawBytes.isEmpty()) return@withContext null

            decodeAudioPayload(rawBytes, audioPart.mimeType)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Neural TTS synthesis failed for voice=${profile.geminiVoiceName}", e)
            null
        }
    }

    private fun decodeAudioPayload(bytes: ByteArray, mimeType: String): SynthesizedAudio {
        // Check for RIFF/WAVE header and extract exact PCM payload + sample rate
        if (bytes.size > 44 &&
            bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte()
        ) {
            val header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val channels = header.getShort(22).toInt().coerceIn(1, 2)
            val sampleRate = header.getInt(24).coerceIn(8_000, 48_000)

            // Locate "data" chunk offset safely
            var offset = 12
            while (offset + 8 <= bytes.size) {
                val chunkId = String(bytes, offset, 4, Charsets.US_ASCII)
                val chunkSize = header.getInt(offset + 4)
                if (chunkId == "data") {
                    val dataStart = offset + 8
                    val dataEnd = (dataStart + chunkSize).coerceAtMost(bytes.size)
                    return SynthesizedAudio(
                        pcmBytes = bytes.copyOfRange(dataStart, dataEnd),
                        sampleRate = sampleRate,
                        channels = channels
                    )
                }
                if (chunkSize <= 0) break
                offset += 8 + chunkSize + (chunkSize % 2)
            }
            return SynthesizedAudio(
                pcmBytes = bytes.copyOfRange(44, bytes.size),
                sampleRate = sampleRate,
                channels = channels
            )
        }

        // Raw headerless linear PCM (typically audio/L16;codec=pcm;rate=24000)
        val parsedRate = RATE_REGEX.find(mimeType)
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()
            ?.coerceIn(8_000, 48_000)
            ?: DEFAULT_SAMPLE_RATE

        return SynthesizedAudio(
            pcmBytes = bytes,
            sampleRate = parsedRate,
            channels = 1
        )
    }

    companion object {
        private val RATE_REGEX = Regex("rate=(\\d+)")
    }
}
