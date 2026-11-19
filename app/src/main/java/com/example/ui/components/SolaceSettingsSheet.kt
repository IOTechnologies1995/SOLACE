package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.ConversationStyle
import com.example.model.MatrixDensity
import com.example.model.SolaceSettings
import com.example.ui.theme.SolaceBlack
import com.example.ui.theme.SolaceCyan
import com.example.ui.theme.SolaceDeepCyan
import com.example.ui.theme.SolaceGraphite
import com.example.ui.theme.SolaceHairline
import com.example.ui.theme.SolaceObsidian
import com.example.ui.theme.SolaceSilver
import com.example.ui.theme.SolaceSteel
import com.example.ui.theme.SolaceWhite
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SolaceSettingsSheet(
    settings: SolaceSettings,
    onDismiss: () -> Unit,
    onToggleAutoSpeak: () -> Unit,
    onSpeechRateChange: (Float) -> Unit,
    onSpeechPitchChange: (Float) -> Unit,
    onMatrixDensityChange: (MatrixDensity) -> Unit,
    onStyleChange: (ConversationStyle) -> Unit,
    onTestVoice: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SolaceObsidian,
        contentColor = SolaceWhite,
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
                    color = SolaceCyan
                )
                Text(
                    text = stringResource(R.string.settings_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = SolaceSilver
                )
            }

            HorizontalDivider(color = SolaceHairline)

            // Fluid Voice Output Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_auto_speak),
                        style = MaterialTheme.typography.titleSmall,
                        color = SolaceWhite
                    )
                    Text(
                        text = stringResource(R.string.settings_auto_speak_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = SolaceSilver
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = settings.autoSpeak,
                    onCheckedChange = { onToggleAutoSpeak() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = SolaceBlack,
                        checkedTrackColor = SolaceCyan,
                        uncheckedThumbColor = SolaceSilver,
                        uncheckedTrackColor = SolaceGraphite,
                        uncheckedBorderColor = SolaceHairline
                    ),
                    modifier = Modifier.testTag("settings_auto_speak_switch")
                )
            }

            // Speech Cadence Slider
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.settings_speech_rate),
                        style = MaterialTheme.typography.labelLarge,
                        color = SolaceWhite
                    )
                    Text(
                        text = String.format(Locale.US, "%.2fx", settings.speechRate),
                        style = MaterialTheme.typography.labelMedium,
                        color = SolaceCyan
                    )
                }
                Slider(
                    value = settings.speechRate,
                    onValueChange = onSpeechRateChange,
                    valueRange = 0.75f..1.35f,
                    colors = SliderDefaults.colors(
                        thumbColor = SolaceCyan,
                        activeTrackColor = SolaceCyan,
                        inactiveTrackColor = SolaceHairline
                    ),
                    modifier = Modifier.testTag("settings_rate_slider")
                )
            }

            // Vocal Pitch Slider
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.settings_speech_pitch),
                        style = MaterialTheme.typography.labelLarge,
                        color = SolaceWhite
                    )
                    Text(
                        text = String.format(Locale.US, "%.2f", settings.speechPitch),
                        style = MaterialTheme.typography.labelMedium,
                        color = SolaceCyan
                    )
                }
                Slider(
                    value = settings.speechPitch,
                    onValueChange = onSpeechPitchChange,
                    valueRange = 0.80f..1.20f,
                    colors = SliderDefaults.colors(
                        thumbColor = SolaceCyan,
                        activeTrackColor = SolaceCyan,
                        inactiveTrackColor = SolaceHairline
                    ),
                    modifier = Modifier.testTag("settings_pitch_slider")
                )
            }

            // Matrix Resolution Selector
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.settings_matrix_density),
                    style = MaterialTheme.typography.labelLarge,
                    color = SolaceWhite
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
                            color = if (selected) SolaceDeepCyan else SolaceGraphite,
                            border = BorderStroke(
                                1.dp,
                                if (selected) SolaceCyan else SolaceHairline
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("matrix_density_${density.name.lowercase()}")
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            ) {
                                Text(
                                    text = density.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) SolaceCyan else SolaceSilver
                                )
                            }
                        }
                    }
                }
            }

            // Conversational Flow Selector
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.settings_style_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = SolaceWhite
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
                            color = if (selected) SolaceDeepCyan else SolaceGraphite,
                            border = BorderStroke(
                                1.dp,
                                if (selected) SolaceCyan else SolaceHairline
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("conversation_style_${style.name.lowercase()}")
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            ) {
                                Text(
                                    text = style.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) SolaceCyan else SolaceSilver
                                )
                            }
                        }
                    }
                }
                Text(
                    text = settings.conversationStyle.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = SolaceSteel
                )
            }

            // Test Voice & Dot Matrix Trigger
            Button(
                onClick = {
                    onTestVoice()
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = SolaceCyan,
                    contentColor = SolaceBlack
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
