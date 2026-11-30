package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.ConversationStyle
import com.example.model.MatrixDensity
import com.example.model.SolaceSettings
import com.example.model.SolaceThemePreset
import com.example.model.VoiceEngineMode
import com.example.model.VoiceGender
import com.example.model.VoiceProfile
import com.example.ui.theme.LocalSolacePalette
import com.example.ui.theme.paletteFor
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SolaceSettingsSheet(
    settings: SolaceSettings,
    onDismiss: () -> Unit,
    onToggleAutoSpeak: () -> Unit,
    onVoiceGenderChange: (VoiceGender) -> Unit,
    onVoiceProfileChange: (VoiceProfile) -> Unit,
    onVoiceEngineChange: (VoiceEngineMode) -> Unit,
    onThemePresetChange: (SolaceThemePreset) -> Unit,
    onSpeechRateChange: (Float) -> Unit,
    onSpeechPitchChange: (Float) -> Unit,
    onMatrixDensityChange: (MatrixDensity) -> Unit,
    onStyleChange: (ConversationStyle) -> Unit,
    onTestVoice: () -> Unit,
    onAdvancedModelChange: (Boolean) -> Unit = {}
) {
    val palette = LocalSolacePalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.surface,
        contentColor = palette.textPrimary,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Header
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.accent
                )
                Text(
                    text = stringResource(R.string.settings_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )
            }

            HorizontalDivider(color = palette.hairline)

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Advanced AI model", color = palette.textPrimary)
                    Text(if (settings.advancedModelEnabled) "Gemini 3.8 Flash · limited quota" else "Gemini 3.5 Flash Lite · default", color = palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = settings.advancedModelEnabled, onCheckedChange = onAdvancedModelChange)
            }
            HorizontalDivider(color = palette.hairline)

            // 1. Color Theme Selector
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.settings_theme_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.textPrimary
                    )
                    Text(
                        text = settings.themePreset.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.accent
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SolaceThemePreset.entries.forEach { preset ->
                        val selected = settings.themePreset == preset
                        val swatchPalette = paletteFor(preset)
                        Surface(
                            onClick = { onThemePresetChange(preset) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) palette.accentDeep else palette.graphite,
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) palette.accent else palette.hairline
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(64.dp)
                                .testTag("theme_preset_${preset.name.lowercase()}")
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(swatchPalette.accent)
                                        .border(
                                            width = 1.dp,
                                            color = swatchPalette.textPrimary.copy(alpha = 0.5f),
                                            shape = CircleShape
                                        )
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = preset.shortLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) palette.accent else palette.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = palette.hairline)

            // 2. Fluid Voice Output Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_auto_speak),
                        style = MaterialTheme.typography.titleSmall,
                        color = palette.textPrimary
                    )
                    Text(
                        text = stringResource(R.string.settings_auto_speak_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = settings.autoSpeak,
                    onCheckedChange = { onToggleAutoSpeak() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = palette.background,
                        checkedTrackColor = palette.accent,
                        uncheckedThumbColor = palette.textSecondary,
                        uncheckedTrackColor = palette.graphite,
                        uncheckedBorderColor = palette.hairline
                    ),
                    modifier = Modifier.testTag("settings_auto_speak_switch")
                )
            }

            // 3. Voice Gender (Female / Male)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.settings_voice_gender),
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textPrimary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    VoiceGender.entries.forEach { gender ->
                        val selected = settings.voiceGender == gender
                        Surface(
                            onClick = { onVoiceGenderChange(gender) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) palette.accentDeep else palette.graphite,
                            border = BorderStroke(
                                1.dp,
                                if (selected) palette.accent else palette.hairline
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("voice_gender_${gender.name.lowercase()}")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = gender.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) palette.accent else palette.textSecondary
                                )
                            }
                        }
                    }
                }
            }

            // 4. Voice Character (Aoede/Kore for Female, Charon/Fenrir for Male)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.settings_voice_tone),
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textPrimary
                )
                val availableProfiles = VoiceProfile.profilesFor(settings.voiceGender)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    availableProfiles.forEach { profile ->
                        val selected = settings.voiceProfile == profile
                        Surface(
                            onClick = { onVoiceProfileChange(profile) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) palette.accentDeep else palette.graphite,
                            border = BorderStroke(
                                1.dp,
                                if (selected) palette.accent else palette.hairline
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("voice_profile_${profile.name.lowercase()}")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = profile.displayName,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) palette.accent else palette.textPrimary
                                )
                                Text(
                                    text = profile.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.textSecondary,
                                    maxLines = 2
                                )
                            }
                        }
                    }
                }
            }

            // 5. Voice Synthesis Mode (Neural Human AI vs Instant Local)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.settings_voice_engine),
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textPrimary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    VoiceEngineMode.entries.forEach { mode ->
                        val selected = settings.voiceEngineMode == mode
                        Surface(
                            onClick = { onVoiceEngineChange(mode) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) palette.accentDeep else palette.graphite,
                            border = BorderStroke(
                                1.dp,
                                if (selected) palette.accent else palette.hairline
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("voice_engine_${mode.name.lowercase()}")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) palette.accent else palette.textSecondary
                                )
                            }
                        }
                    }
                }
                Text(
                    text = settings.voiceEngineMode.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textMuted
                )
            }

            // On-Device tuning sliders when using Instant Local voice
            if (settings.voiceEngineMode == VoiceEngineMode.ON_DEVICE) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.settings_speech_rate),
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.textPrimary
                        )
                        Text(
                            text = String.format(Locale.US, "%.2fx", settings.speechRate),
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.accent
                        )
                    }
                    Slider(
                        value = settings.speechRate,
                        onValueChange = onSpeechRateChange,
                        valueRange = 0.75f..1.35f,
                        colors = SliderDefaults.colors(
                            thumbColor = palette.accent,
                            activeTrackColor = palette.accent,
                            inactiveTrackColor = palette.hairline
                        ),
                        modifier = Modifier.testTag("settings_rate_slider")
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.settings_speech_pitch),
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.textPrimary
                        )
                        Text(
                            text = String.format(Locale.US, "%.2f", settings.speechPitch),
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.accent
                        )
                    }
                    Slider(
                        value = settings.speechPitch,
                        onValueChange = onSpeechPitchChange,
                        valueRange = 0.80f..1.20f,
                        colors = SliderDefaults.colors(
                            thumbColor = palette.accent,
                            activeTrackColor = palette.accent,
                            inactiveTrackColor = palette.hairline
                        ),
                        modifier = Modifier.testTag("settings_pitch_slider")
                    )
                }
            }

            // 6. Matrix Resolution Selector
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.settings_matrix_density),
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textPrimary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MatrixDensity.entries.forEach { density ->
                        val selected = settings.matrixDensity == density
                        Surface(
                            onClick = { onMatrixDensityChange(density) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) palette.accentDeep else palette.graphite,
                            border = BorderStroke(
                                1.dp,
                                if (selected) palette.accent else palette.hairline
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("matrix_density_${density.name.lowercase()}")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = density.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) palette.accent else palette.textSecondary
                                )
                            }
                        }
                    }
                }
            }

            // 7. Conversational Flow Selector
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.settings_style_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textPrimary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ConversationStyle.entries.forEach { style ->
                        val selected = settings.conversationStyle == style
                        Surface(
                            onClick = { onStyleChange(style) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) palette.accentDeep else palette.graphite,
                            border = BorderStroke(
                                1.dp,
                                if (selected) palette.accent else palette.hairline
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("conversation_style_${style.name.lowercase()}")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = style.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) palette.accent else palette.textSecondary
                                )
                            }
                        }
                    }
                }
                Text(
                    text = settings.conversationStyle.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textMuted
                )
            }

            // Test Voice & Dot Matrix Trigger
            Button(
                onClick = {
                    onTestVoice()
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.accent,
                    contentColor = palette.background
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("settings_test_voice_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.GraphicEq,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.settings_test_voice),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}
