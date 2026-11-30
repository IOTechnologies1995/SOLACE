package com.example.data

import android.util.Log
import com.example.BuildConfig
import com.google.firebase.appcheck.FirebaseAppCheck
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.TimeoutCancellationException
import com.example.device.DeviceActionOutcome
import com.example.model.ConversationStyle
import com.example.model.ExecutedDeviceAction
import com.example.model.MessageRole
import com.example.model.SolaceMessage
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.FunctionCallPart
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.FunctionResponsePart
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonElement

private const val TAG = "SolaceAiRepository"
private const val PRIMARY_MODEL = "gemini-3.5-flash-lite"
private const val FALLBACK_MODEL = "gemini-3.8-flash"

sealed interface SolaceStreamEvent {
    data class TextChunk(val text: String) : SolaceStreamEvent
    data class ActionExecuted(val action: ExecutedDeviceAction) : SolaceStreamEvent
}

fun interface SolaceToolExecutor {
    suspend fun execute(name: String, args: Map<String, JsonElement>): DeviceActionOutcome
}

interface SolaceAiRepository {
    fun streamReply(
        prompt: String,
        history: List<SolaceMessage>,
        style: ConversationStyle,
        toolExecutor: SolaceToolExecutor
    ): Flow<SolaceStreamEvent>
}

class FirebaseSolaceAiRepository : SolaceAiRepository {
    var advancedModelEnabled: Boolean = false

    private val solaceTools: List<Tool> by lazy {
        listOf(Tool.functionDeclarations(buildToolDeclarations()))
    }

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
            append("You are Solace, a warm, poised, futuristic AI companion on Android. ")
            append("Always spell your name 'Solace' in text (the voice engine handles pronouncing it 'Sole Liss'). ")
            append(style.promptDirective)
            append(" Write responses that feel genuinely human when spoken aloud — natural contractions, gentle rhythm, and conversational warmth. ")
            append("You have device-control tools to open apps, set timers or alarms, navigate in Maps, draft SMS or emails, dial numbers, search/play media, create calendar events, open device settings, search the web, and switch Solace's own color theme or Male/Female voice. ")
            append("When the user asks you to perform a device action or change Solace's theme or voice, call the appropriate tool immediately, then confirm naturally in one or two conversational sentences.")
        }
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                temperature = 0.75f
                topP = 0.92f
            },
            systemInstruction = content { text(systemPrompt) },
            tools = solaceTools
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
        style: ConversationStyle,
        toolExecutor: SolaceToolExecutor
    ): Flow<SolaceStreamEvent> = kotlinx.coroutines.flow.channelFlow {
        val chatHistory = buildValidChatHistory(history)
        val advanced = advancedModelEnabled

        if (BuildConfig.AXIS_DISTRIBUTION) {
            try {
                withTimeout(20_000L) {
                    FirebaseAppCheck.getInstance().getAppCheckToken(false).await()
                }
                Log.i(TAG, "AXIS App Check preflight succeeded")
            } catch (e: TimeoutCancellationException) {
                throw IllegalStateException("Play Integrity token request timed out after 20 seconds. Check Firebase registration and device connectivity.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "AXIS App Check preflight failed: " + e.javaClass.simpleName)
                throw IllegalStateException("Play Integrity token request failed (" + e.javaClass.simpleName + "). Check Firebase signing fingerprint and Play Integrity setup.")
            }
        }

        // Keep flow emission in the original coroutine context.
        var emittedAnyEvent = false
        var toolStarted = false
        val trackedExecutor = SolaceToolExecutor { name, args ->
            toolStarted = true
            toolExecutor.execute(name, args)
        }
        try {
            kotlinx.coroutines.coroutineScope {
                val events = kotlinx.coroutines.channels.Channel<SolaceStreamEvent>(kotlinx.coroutines.channels.Channel.RENDEZVOUS)
                val producer = launch {
                    try {
                        withTimeout(60_000L) {
                            runChatTurnWithTools(if (advanced) fallbackModelFor(style) else primaryModelFor(style), prompt, chatHistory, trackedExecutor).collect {
                                emittedAnyEvent = true
                                events.send(it)
                            }
                        }
                        events.close()
                    } catch (e: Throwable) {
                        events.close(e)
                    }
                }
                try {
                    for (event in events) send(event)
                } finally {
                    producer.cancel()
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException && e !is TimeoutCancellationException) throw e
            if (!advanced || emittedAnyEvent || toolStarted || !(e is TimeoutCancellationException || isHighDemandError(e))) {
                if (e is TimeoutCancellationException) throw IllegalStateException("Gemini response timed out after 60 seconds; no automatic retry after output or device actions.")
                if (isQuotaError(e)) throw IllegalStateException("Gemini quota reached. Wait for the quota to reset or select Flash Lite if using Advanced mode.")
                throw e
            }
            Log.w(TAG, "Primary model failed before output; trying fallback: " + e.javaClass.simpleName)
            kotlinx.coroutines.coroutineScope {
                val events = kotlinx.coroutines.channels.Channel<SolaceStreamEvent>(kotlinx.coroutines.channels.Channel.RENDEZVOUS)
                val producer = launch {
                    try {
                        withTimeout(45_000L) {
                            runChatTurnWithTools(primaryModelFor(style), prompt, chatHistory, trackedExecutor).collect { events.send(it) }
                        }
                        events.close()
                    } catch (e: Throwable) {
                        events.close(e)
                    }
                }
                try {
                    for (event in events) send(event)
                } catch (e: TimeoutCancellationException) {
                    throw IllegalStateException("Gemini primary and fallback requests timed out. App Check preflight completed for AXIS.")
                } finally {
                    producer.cancel()
                }
            }
        }
    }

    private fun runChatTurnWithTools(
        model: GenerativeModel,
        prompt: String,
        chatHistory: List<Content>,
        toolExecutor: SolaceToolExecutor
    ): Flow<SolaceStreamEvent> = flow {
        val chat = model.startChat(history = chatHistory)
        val pendingCalls = mutableListOf<FunctionCallPart>()

        chat.sendMessageStream(prompt).collect { chunk ->
            val text = chunk.text
            if (!text.isNullOrEmpty()) {
                emit(SolaceStreamEvent.TextChunk(text))
            }
            if (chunk.functionCalls.isNotEmpty()) {
                pendingCalls.addAll(chunk.functionCalls)
            }
        }

        if (pendingCalls.isNotEmpty()) {
            val responseParts = mutableListOf<FunctionResponsePart>()
            for (call in pendingCalls) {
                val outcome = toolExecutor.execute(call.name, call.args)
                emit(SolaceStreamEvent.ActionExecuted(outcome.executedAction))
                responseParts.add(
                    FunctionResponsePart(
                        name = call.name,
                        response = outcome.toolJson,
                        id = call.id
                    )
                )
            }

            val functionReplyContent = content(role = "function") {
                for (part in responseParts) {
                    part(part)
                }
            }

            chat.sendMessageStream(functionReplyContent).collect { followUpChunk ->
                val text = followUpChunk.text
                if (!text.isNullOrEmpty()) {
                    emit(SolaceStreamEvent.TextChunk(text))
                }
            }
        }
    }

    private fun buildToolDeclarations(): List<FunctionDeclaration> = listOf(
        FunctionDeclaration(
            name = "open_app",
            description = "Open an installed app on the user's Android device (e.g., YouTube, Spotify, Chrome, Maps, Gmail, Calendar, Camera, Clock, Calculator, Messages, Phone, Photos, Keep, WhatsApp, Instagram, Discord, Slack, Netflix, Settings).",
            parameters = mapOf(
                "appName" to Schema.string("The friendly name of the app to launch.")
            )
        ),
        FunctionDeclaration(
            name = "set_timer",
            description = "Start a countdown timer in the device's Clock app.",
            parameters = mapOf(
                "seconds" to Schema.integer("Total duration of the timer in seconds."),
                "label" to Schema.string("Optional short label for the timer.")
            ),
            optionalParameters = listOf("label")
        ),
        FunctionDeclaration(
            name = "set_alarm",
            description = "Set an alarm in the device's Clock app.",
            parameters = mapOf(
                "hour" to Schema.integer("Hour in 24-hour format (0 to 23)."),
                "minute" to Schema.integer("Minute (0 to 59)."),
                "label" to Schema.string("Optional short label for the alarm.")
            ),
            optionalParameters = listOf("label")
        ),
        FunctionDeclaration(
            name = "navigate_or_search_maps",
            description = "Open Google Maps to navigate to a destination or search for a place.",
            parameters = mapOf(
                "destination" to Schema.string("Address, business name, or place to search or navigate to."),
                "navigate" to Schema.boolean("True to start turn-by-turn navigation, false to search on the map.")
            ),
            optionalParameters = listOf("navigate")
        ),
        FunctionDeclaration(
            name = "compose_text_message",
            description = "Open the device's messaging app with a text message prefilled for the user to send.",
            parameters = mapOf(
                "recipient" to Schema.string("Phone number or recipient name."),
                "message" to Schema.string("Text body to prefill in the SMS app.")
            )
        ),
        FunctionDeclaration(
            name = "dial_phone",
            description = "Open the Phone dialer with a phone number ready for the user to call.",
            parameters = mapOf(
                "phoneNumber" to Schema.string("The phone number to dial.")
            )
        ),
        FunctionDeclaration(
            name = "compose_email",
            description = "Open the user's email app with recipient, subject, and body prefilled.",
            parameters = mapOf(
                "to" to Schema.string("Recipient email address."),
                "subject" to Schema.string("Email subject line."),
                "body" to Schema.string("Email body content.")
            ),
            optionalParameters = listOf("to", "subject", "body")
        ),
        FunctionDeclaration(
            name = "play_or_search_media",
            description = "Search or play music, podcasts, or videos in YouTube, YouTube Music, Spotify, or the default media app.",
            parameters = mapOf(
                "query" to Schema.string("Song, artist, playlist, podcast, or video to search or play."),
                "app" to Schema.string("Optional app name such as YouTube, Spotify, or YouTube Music.")
            ),
            optionalParameters = listOf("app")
        ),
        FunctionDeclaration(
            name = "create_calendar_event",
            description = "Open the Calendar app with a new event prefilled.",
            parameters = mapOf(
                "title" to Schema.string("Title of the calendar event."),
                "description" to Schema.string("Optional notes for the event."),
                "location" to Schema.string("Optional location of the event.")
            ),
            optionalParameters = listOf("description", "location")
        ),
        FunctionDeclaration(
            name = "open_device_settings",
            description = "Open a specific section of Android Device Settings (wifi, bluetooth, display, sound, battery, location, or general).",
            parameters = mapOf(
                "section" to Schema.string("The settings section to open: wifi, bluetooth, display, sound, battery, location, or general.")
            )
        ),
        FunctionDeclaration(
            name = "web_search_or_open_url",
            description = "Open a website URL or run a web search in the device's browser.",
            parameters = mapOf(
                "queryOrUrl" to Schema.string("A website URL or web search query.")
            )
        ),
        FunctionDeclaration(
            name = "change_solace_theme",
            description = "Change Solace's UI color theme.",
            parameters = mapOf(
                "theme" to Schema.enumeration(
                    values = listOf("CYAN", "EMERALD", "AMBER", "CRIMSON", "MONOCHROME"),
                    description = "The Solace color theme preset to apply."
                )
            )
        ),
        FunctionDeclaration(
            name = "change_solace_voice",
            description = "Switch Solace's spoken voice between female and male personas, or choose a specific voice character (Aoede, Kore, Charon, Fenrir).",
            parameters = mapOf(
                "gender" to Schema.enumeration(
                    values = listOf("FEMALE", "MALE"),
                    description = "Desired voice gender."
                ),
                "voiceName" to Schema.string("Optional specific voice character: Aoede, Kore, Charon, or Fenrir.")
            ),
            optionalParameters = listOf("voiceName")
        )
    )

    private fun isQuotaError(e: Exception): Boolean {
        val detail = (e.message.orEmpty() + " " + e.cause?.message.orEmpty()).lowercase()
        return listOf("quota", "429", "resource exhausted", "resource_exhausted", "too many requests").any { detail.contains(it) }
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
