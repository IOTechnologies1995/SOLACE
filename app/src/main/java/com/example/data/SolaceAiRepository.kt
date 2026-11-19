package com.example.data

import com.example.model.ConversationStyle
import com.example.model.MessageRole
import com.example.model.SolaceMessage
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

interface SolaceAiRepository {
    fun streamReply(
        prompt: String,
        history: List<SolaceMessage>,
        style: ConversationStyle
    ): Flow<String>
}

class FirebaseSolaceAiRepository : SolaceAiRepository {

    private val fluidModel: GenerativeModel by lazy { createModel(ConversationStyle.FLUID) }
    private val conciseModel: GenerativeModel by lazy { createModel(ConversationStyle.CONCISE) }
    private val analyticalModel: GenerativeModel by lazy { createModel(ConversationStyle.ANALYTICAL) }

    private fun createModel(style: ConversationStyle): GenerativeModel {
        val systemPrompt = buildString {
            append("You are SOLACE, a poised, futuristic, intelligent AI voice and text assistant. ")
            append(style.promptDirective)
            append(" Write responses that feel effortless when read aloud — smooth rhythm, natural contractions, and clear phrasing.")
        }
        return Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                temperature = 0.75f
                topP = 0.92f
            },
            systemInstruction = content { text(systemPrompt) }
        )
    }

    private fun modelFor(style: ConversationStyle): GenerativeModel = when (style) {
        ConversationStyle.FLUID -> fluidModel
        ConversationStyle.CONCISE -> conciseModel
        ConversationStyle.ANALYTICAL -> analyticalModel
    }

    override fun streamReply(
        prompt: String,
        history: List<SolaceMessage>,
        style: ConversationStyle
    ): Flow<String> = flow {
        val chatHistory = history
            .filter { it.text.isNotBlank() && !it.isStreaming }
            .takeLast(14)
            .map { msg ->
                val role = if (msg.role == MessageRole.USER) "user" else "model"
                content(role) { text(msg.text) }
            }

        val chat = modelFor(style).startChat(history = chatHistory)
        withTimeout(60_000L) {
            chat.sendMessageStream(prompt).collect { chunk ->
                val text = chunk.text
                if (!text.isNullOrEmpty()) {
                    emit(text)
                }
            }
        }
    }
}
