package com.example.data

import android.util.Log
import com.example.model.ConversationStyle
import com.example.model.MessageRole
import com.example.model.SolaceMessage
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

private const val TAG = "SolaceAiRepository"
private const val PRIMARY_MODEL = "gemini-3.8-flash"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"

interface SolaceAiRepository {
    fun streamReply(
        prompt: String,
        history: List<SolaceMessage>,
        style: ConversationStyle
    ): Flow<String>
}

class FirebaseSolaceAiRepository : SolaceAiRepository {

    private val primaryFluidModel: GenerativeModel by lazy {
        createModel(PRIMARY_MODEL, ConversationStyle.FLUID)
    }
    private val primaryConciseModel: GenerativeModel by lazy {
        createModel(PRIMARY_MODEL, ConversationStyle.CONCISE)
    }
    private val primaryAnalyticalModel: GenerativeModel by lazy {
        createModel(PRIMARY_MODEL, ConversationStyle.ANALYTICAL)
    }

    private val fallbackFluidModel: GenerativeModel by lazy {
        createModel(FALLBACK_MODEL, ConversationStyle.FLUID)
    }
    private val fallbackConciseModel: GenerativeModel by lazy {
        createModel(FALLBACK_MODEL, ConversationStyle.CONCISE)
    }
    private val fallbackAnalyticalModel: GenerativeModel by lazy {
        createModel(FALLBACK_MODEL, ConversationStyle.ANALYTICAL)
    }

    private fun createModel(modelName: String, style: ConversationStyle): GenerativeModel {
        val systemPrompt = buildString {
            append("You are SOLACE, a poised, futuristic, intelligent AI voice and text assistant. ")
            append(style.promptDirective)
            append(" Write responses that feel effortless when read aloud — smooth rhythm, natural contractions, and clear phrasing.")
        }
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                temperature = 0.75f
                topP = 0.92f
            },
            systemInstruction = content { text(systemPrompt) }
        )
    }

    private fun primaryModelFor(style: ConversationStyle): GenerativeModel = when (style) {
        ConversationStyle.FLUID -> primaryFluidModel
        ConversationStyle.CONCISE -> primaryConciseModel
        ConversationStyle.ANALYTICAL -> primaryAnalyticalModel
    }

    private fun fallbackModelFor(style: ConversationStyle): GenerativeModel = when (style) {
        ConversationStyle.FLUID -> fallbackFluidModel
        ConversationStyle.CONCISE -> fallbackConciseModel
        ConversationStyle.ANALYTICAL -> fallbackAnalyticalModel
    }

    override fun streamReply(
        prompt: String,
        history: List<SolaceMessage>,
        style: ConversationStyle
    ): Flow<String> = flow {
        val chatHistory = buildValidChatHistory(history)

        withTimeout(60_000L) {
            var emittedAnyChunk = false
            try {
                Log.d(TAG, "Streaming via $PRIMARY_MODEL (style=$style, historyTurns=${chatHistory.size})")
                streamFromModel(primaryModelFor(style), prompt, chatHistory).collect { text ->
                    emittedAnyChunk = true
                    emit(text)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!emittedAnyChunk && isHighDemandError(e)) {
                    Log.w(TAG, "$PRIMARY_MODEL under high demand; falling back to $FALLBACK_MODEL", e)
                    delay(350L)
                    streamFromModel(fallbackModelFor(style), prompt, chatHistory).collect { text ->
                        emit(text)
                    }
                } else {
                    throw e
                }
            }
        }
    }

    private fun streamFromModel(
        model: GenerativeModel,
        prompt: String,
        chatHistory: List<Content>
    ): Flow<String> = flow {
        val responseStream = if (chatHistory.isEmpty()) {
            model.generateContentStream(prompt)
        } else {
            model.startChat(history = chatHistory).sendMessageStream(prompt)
        }

        responseStream.collect { chunk ->
            val text = chunk.text
            if (!text.isNullOrEmpty()) {
                emit(text)
            }
        }
    }

    private fun isHighDemandError(e: Exception): Boolean {
        val text = buildString {
            append(e.message.orEmpty())
            append(' ')
            append(e.cause?.message.orEmpty())
        }.lowercase()
        return text.contains("high demand") ||
            text.contains("overloaded") ||
            text.contains("unavailable") ||
            text.contains("503") ||
            text.contains("429") ||
            text.contains("resource exhausted") ||
            text.contains("too many requests")
    }

    /**
     * Builds strictly alternating user -> model pairs so Gemini never rejects
     * history after an interrupted or failed turn.
     */
    private fun buildValidChatHistory(messages: List<SolaceMessage>): List<Content> {
        val completed = messages.filter { it.text.isNotBlank() && !it.isStreaming }
        val result = mutableListOf<Content>()
        var expectUser = true

        for (msg in completed) {
            if (expectUser && msg.role == MessageRole.USER) {
                result.add(content("user") { text(msg.text) })
                expectUser = false
            } else if (!expectUser && msg.role == MessageRole.ASSISTANT) {
                result.add(content("model") { text(msg.text) })
                expectUser = true
            }
        }

        // Chat history passed to startChat() before sendMessageStream(prompt) must end with "model"
        if (result.isNotEmpty() && !expectUser) {
            result.removeAt(result.lastIndex)
        }

        return if (result.size > 12) {
            result.takeLast(12)
        } else {
            result
        }
    }
}
