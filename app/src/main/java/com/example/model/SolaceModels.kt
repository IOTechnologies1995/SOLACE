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

enum class VoiceGender(val label: String) {
    FEMALE("Female"),
    MALE("Male")
}

enum class VoiceProfile(
    val displayName: String,
    val gender: VoiceGender,
    val geminiVoiceName: String,
    val description: String,
    val fallbackPitch: Float
) {
    AOEDE(
        displayName = "Aoede",
        gender = VoiceGender.FEMALE,
        geminiVoiceName = "Aoede",
        description = "Warm, fluid & conversational",
        fallbackPitch = 1.03f
    ),
    KORE(
        displayName = "Kore",
        gender = VoiceGender.FEMALE,
        geminiVoiceName = "Kore",
        description = "Clear, calm & studio-crisp",
        fallbackPitch = 1.06f
    ),
    CHARON(
        displayName = "Charon",
        gender = VoiceGender.MALE,
        geminiVoiceName = "Charon",
        description = "Deep, poised & resonant",
        fallbackPitch = 0.85f
    ),
    FENRIR(
        displayName = "Fenrir",
        gender = VoiceGender.MALE,
        geminiVoiceName = "Fenrir",
        description = "Warm, grounded & natural",
        fallbackPitch = 0.90f
    );

    companion object {
        fun profilesFor(gender: VoiceGender): List<VoiceProfile> =
            entries.filter { it.gender == gender }

        fun defaultFor(gender: VoiceGender): VoiceProfile = when (gender) {
            VoiceGender.FEMALE -> AOEDE
            VoiceGender.MALE -> CHARON
        }
    }
}

enum class VoiceEngineMode(
    val label: String,
    val description: String
) {
    NEURAL_AI(
        label = "Human AI",
        description = "Studio neural voice with lifelike breath & inflection"
    ),
    ON_DEVICE(
        label = "Instant Local",
        description = "Fast on-device Android speech engine"
    )
}

enum class SolaceThemePreset(
    val label: String,
    val shortLabel: String,
    val description: String
) {
    CYAN("Cyan Pulse", "Cyan", "Signature electric cyan on pitch obsidian"),
    EMERALD("Emerald Matrix", "Emerald", "Bioluminescent cyber emerald on deep carbon"),
    AMBER("Solar Amber", "Amber", "Warm optical gold on smoked obsidian"),
    CRIMSON("Crimson Horizon", "Crimson", "Precision laser crimson on void black"),
    MONOCHROME("Arctic Mono", "Arctic", "Pure stark white & titanium on true black")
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
        promptDirective = "Speak naturally and fluidly like a calm, articulate human companion. Use smooth transitions, varied sentence lengths, contractions, and conversational cadence. Avoid bullet lists, markdown symbols, or robotic preambles unless the user explicitly asks for a list or code."
    ),
    CONCISE(
        label = "Concise",
        description = "Crisp, direct answers in two to three clean sentences",
        promptDirective = "Respond concisely in two to three crisp, naturally spoken sentences. Be direct, warm, and avoid unnecessary filler or markdown formatting."
    ),
    ANALYTICAL(
        label = "Deep",
        description = "Thoughtful, structured explanations with clear reasoning",
        promptDirective = "Provide thoughtful, lucid explanations that flow smoothly when spoken aloud. Walk through reasoning cleanly in cohesive prose without cluttered markdown symbols."
    )
}

enum class DeviceActionKind {
    APP_LAUNCH,
    TIMER_ALARM,
    NAVIGATION,
    COMMUNICATION,
    MEDIA,
    CALENDAR,
    SETTINGS,
    WEB,
    SOLACE_CORE
}

data class ExecutedDeviceAction(
    val id: String = UUID.randomUUID().toString(),
    val kind: DeviceActionKind,
    val title: String,
    val subtitle: String,
    val succeeded: Boolean,
    val canRelaunch: Boolean = false
)

data class SolaceMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: MessageRole,
    val text: String,
    val timestampMillis: Long = System.currentTimeMillis(),
    val isStreaming: Boolean = false,
    val actions: List<ExecutedDeviceAction> = emptyList()
)

data class SolaceSettings(
    val autoSpeak: Boolean = true,
    val voiceGender: VoiceGender = VoiceGender.FEMALE,
    val voiceProfile: VoiceProfile = VoiceProfile.AOEDE,
    val voiceEngineMode: VoiceEngineMode = VoiceEngineMode.ON_DEVICE,
    val speechRate: Float = 1.00f,
    val speechPitch: Float = 1.00f,
    val matrixDensity: MatrixDensity = MatrixDensity.BALANCED,
    val conversationStyle: ConversationStyle = ConversationStyle.FLUID,
    val themePreset: SolaceThemePreset = SolaceThemePreset.CYAN,
    val advancedModelEnabled: Boolean = false
)
