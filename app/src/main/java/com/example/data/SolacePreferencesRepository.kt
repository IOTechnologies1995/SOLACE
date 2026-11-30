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
import com.example.model.SolaceThemePreset
import com.example.model.VoiceEngineMode
import com.example.model.VoiceGender
import com.example.model.VoiceProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.solaceDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "solace_settings"
)

class SolacePreferencesRepository(private val context: Context) {

    private object Keys {
        val ADVANCED_MODEL = booleanPreferencesKey("advanced_model")
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak")
        val VOICE_GENDER = stringPreferencesKey("voice_gender")
        val VOICE_PROFILE = stringPreferencesKey("voice_profile")
        val VOICE_ENGINE_MODE = stringPreferencesKey("voice_engine_mode")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val SPEECH_PITCH = floatPreferencesKey("speech_pitch")
        val MATRIX_DENSITY = stringPreferencesKey("matrix_density")
        val CONVERSATION_STYLE = stringPreferencesKey("conversation_style")
        val THEME_PRESET = stringPreferencesKey("theme_preset")
    }

    val settingsFlow: Flow<SolaceSettings> = context.solaceDataStore.data.map { prefs ->
        val gender = prefs[Keys.VOICE_GENDER]
            ?.let { name -> VoiceGender.entries.find { it.name == name } }
            ?: VoiceGender.FEMALE

        val savedProfile = prefs[Keys.VOICE_PROFILE]
            ?.let { name -> VoiceProfile.entries.find { it.name == name } }
        val resolvedProfile = if (savedProfile != null && savedProfile.gender == gender) {
            savedProfile
        } else {
            VoiceProfile.defaultFor(gender)
        }

        SolaceSettings(
            autoSpeak = prefs[Keys.AUTO_SPEAK] ?: true,
            advancedModelEnabled = prefs[Keys.ADVANCED_MODEL] ?: false,
            voiceGender = gender,
            voiceProfile = resolvedProfile,
            voiceEngineMode = prefs[Keys.VOICE_ENGINE_MODE]
                ?.let { name -> VoiceEngineMode.entries.find { it.name == name } }
                ?: VoiceEngineMode.ON_DEVICE,
            speechRate = (prefs[Keys.SPEECH_RATE] ?: 1.00f).coerceIn(0.75f, 1.35f),
            speechPitch = (prefs[Keys.SPEECH_PITCH] ?: 1.00f).coerceIn(0.80f, 1.20f),
            matrixDensity = prefs[Keys.MATRIX_DENSITY]
                ?.let { name -> MatrixDensity.entries.find { it.name == name } }
                ?: MatrixDensity.BALANCED,
            conversationStyle = prefs[Keys.CONVERSATION_STYLE]
                ?.let { name -> ConversationStyle.entries.find { it.name == name } }
                ?: ConversationStyle.FLUID,
            themePreset = prefs[Keys.THEME_PRESET]
                ?.let { name -> SolaceThemePreset.entries.find { it.name == name } }
                ?: SolaceThemePreset.CYAN
        )
    }

    suspend fun setAdvancedModel(enabled: Boolean) {
        context.solaceDataStore.edit { it[Keys.ADVANCED_MODEL] = enabled }
    }

    suspend fun setAutoSpeak(enabled: Boolean) {
        context.solaceDataStore.edit { it[Keys.AUTO_SPEAK] = enabled }
    }

    suspend fun setVoiceGender(gender: VoiceGender) {
        context.solaceDataStore.edit { prefs ->
            prefs[Keys.VOICE_GENDER] = gender.name
            val currentProfile = prefs[Keys.VOICE_PROFILE]
                ?.let { name -> VoiceProfile.entries.find { it.name == name } }
            if (currentProfile == null || currentProfile.gender != gender) {
                prefs[Keys.VOICE_PROFILE] = VoiceProfile.defaultFor(gender).name
            }
        }
    }

    suspend fun setVoiceProfile(profile: VoiceProfile) {
        context.solaceDataStore.edit { prefs ->
            prefs[Keys.VOICE_GENDER] = profile.gender.name
            prefs[Keys.VOICE_PROFILE] = profile.name
        }
    }

    suspend fun setVoiceEngineMode(mode: VoiceEngineMode) {
        context.solaceDataStore.edit { it[Keys.VOICE_ENGINE_MODE] = mode.name }
    }

    suspend fun setSpeechRate(rate: Float) {
        context.solaceDataStore.edit { it[Keys.SPEECH_RATE] = rate.coerceIn(0.75f, 1.35f) }
    }

    suspend fun setSpeechPitch(pitch: Float) {
        context.solaceDataStore.edit { it[Keys.SPEECH_PITCH] = pitch.coerceIn(0.80f, 1.20f) }
    }

    suspend fun setMatrixDensity(density: MatrixDensity) {
        context.solaceDataStore.edit { it[Keys.MATRIX_DENSITY] = density.name }
    }

    suspend fun setConversationStyle(style: ConversationStyle) {
        context.solaceDataStore.edit { it[Keys.CONVERSATION_STYLE] = style.name }
    }

    suspend fun setThemePreset(preset: SolaceThemePreset) {
        context.solaceDataStore.edit { it[Keys.THEME_PRESET] = preset.name }
    }
}
