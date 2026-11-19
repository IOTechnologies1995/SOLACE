package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ConversationStyle
import com.example.model.MatrixDensity
import com.example.model.SolaceSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.solaceDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "solace_settings"
)

class SolacePreferencesRepository(private val context: Context) {

    private object Keys {
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val SPEECH_PITCH = floatPreferencesKey("speech_pitch")
        val MATRIX_DENSITY = stringPreferencesKey("matrix_density")
        val CONVERSATION_STYLE = stringPreferencesKey("conversation_style")
    }

    val settingsFlow: Flow<SolaceSettings> = context.solaceDataStore.data.map { prefs ->
        SolaceSettings(
            autoSpeak = prefs[Keys.AUTO_SPEAK] ?: true,
            speechRate = (prefs[Keys.SPEECH_RATE] ?: 1.02f).coerceIn(0.7f, 1.4f),
            speechPitch = (prefs[Keys.SPEECH_PITCH] ?: 0.98f).coerceIn(0.75f, 1.25f),
            matrixDensity = prefs[Keys.MATRIX_DENSITY]
                ?.let { name -> MatrixDensity.entries.find { it.name == name } }
                ?: MatrixDensity.BALANCED,
            conversationStyle = prefs[Keys.CONVERSATION_STYLE]
                ?.let { name -> ConversationStyle.entries.find { it.name == name } }
                ?: ConversationStyle.FLUID
        )
    }

    suspend fun setAutoSpeak(enabled: Boolean) {
        context.solaceDataStore.edit { it[Keys.AUTO_SPEAK] = enabled }
    }

    suspend fun setSpeechRate(rate: Float) {
        context.solaceDataStore.edit { it[Keys.SPEECH_RATE] = rate.coerceIn(0.7f, 1.4f) }
    }

    suspend fun setSpeechPitch(pitch: Float) {
        context.solaceDataStore.edit { it[Keys.SPEECH_PITCH] = pitch.coerceIn(0.75f, 1.25f) }
    }

    suspend fun setMatrixDensity(density: MatrixDensity) {
        context.solaceDataStore.edit { it[Keys.MATRIX_DENSITY] = density.name }
    }

    suspend fun setConversationStyle(style: ConversationStyle) {
        context.solaceDataStore.edit { it[Keys.CONVERSATION_STYLE] = style.name }
    }
}
