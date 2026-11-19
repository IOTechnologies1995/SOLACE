package com.example.model

import java.util.UUID

enum class MessageRole {
    USER,
    ASSISTANT
}

enum class AssistantPhase {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING
}

enum class MatrixDensity(
    val label: String,
    val columns: Int,
    val rows: Int
) {
    MINIMAL("Minimal", 11, 7),
    BALANCED("Balanced", 15, 9),
    HIGH("High", 19, 11)
}

enum class ConversationStyle(
    val label: String,
    val description: String,
    val promptDirective: String
) {
    FLUID(
        label = "Fluid",
        description = "Warm, natural spoken rhythm without stiff formatting",
        promptDirective = "Speak naturally and fluidly like a calm, articulate human companion. Use smooth transitions, varied sentence lengths, and conversational cadence. Avoid bullet lists, markdown symbols, or robotic preambles unless the user explicitly asks for a list or code."
    ),
    CONCISE(
        label = "Concise",
        description = "Crisp, direct answers in two to three clean sentences",
        promptDirective = "Respond concisely in two to three crisp, naturally spoken sentences. Be direct, clear, and avoid unnecessary filler or markdown formatting."
    ),
    ANALYTICAL(
        label = "Deep",
        description = "Thoughtful, structured explanations with clear reasoning",
        promptDirective = "Provide thoughtful, lucid explanations that flow smoothly when spoken aloud. Walk through reasoning cleanly in cohesive prose without cluttered markdown symbols."
    )
}

data class SolaceMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: MessageRole,
    val text: String,
    val timestampMillis: Long = System.currentTimeMillis(),
    val isStreaming: Boolean = false
)

data class SolaceSettings(
    val autoSpeak: Boolean = true,
    val speechRate: Float = 1.02f,
    val speechPitch: Float = 0.98f,
    val matrixDensity: MatrixDensity = MatrixDensity.BALANCED,
    val conversationStyle: ConversationStyle = ConversationStyle.FLUID
)
