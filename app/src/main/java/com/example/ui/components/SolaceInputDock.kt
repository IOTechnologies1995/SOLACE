package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AssistantPhase
import com.example.ui.theme.SolaceBlack
import com.example.ui.theme.SolaceCyan
import com.example.ui.theme.SolaceDeepCyan
import com.example.ui.theme.SolaceGraphite
import com.example.ui.theme.SolaceHairline
import com.example.ui.theme.SolaceObsidian
import com.example.ui.theme.SolaceSteel
import com.example.ui.theme.SolaceWhite

/**
 * Floating obsidian input dock combining a sleek multi-line text box with voice capture
 * and instant send/interrupt controls.
 */
@Composable
fun SolaceInputDock(
    inputText: String,
    phase: AssistantPhase,
    partialTranscript: String,
    onInputChange: (String) -> Unit,
    onSendClick: () -> Unit,
    onVoiceClick: () -> Unit,
    onStopClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }

    val isListening = phase == AssistantPhase.LISTENING
    val isBusy = phase == AssistantPhase.THINKING || phase == AssistantPhase.SPEAKING
    val canSend = inputText.isNotBlank()

    val borderColor by animateColorAsState(
        targetValue = when {
            isListening -> SolaceCyan
            isFocused -> SolaceCyan.copy(alpha = 0.72f)
            else -> SolaceHairline
        },
        label = "input_dock_border"
    )

    val voiceButtonBg by animateColorAsState(
        targetValue = if (isListening) SolaceCyan else SolaceGraphite,
        label = "voice_button_bg"
    )
    val voiceIconTint by animateColorAsState(
        targetValue = if (isListening) SolaceBlack else SolaceCyan,
        label = "voice_icon_tint"
    )

    val voiceCd = if (isListening) {
        stringResource(R.string.cd_stop_listening)
    } else {
        stringResource(R.string.cd_voice_input)
    }

    val actionCd = if (isBusy && !canSend) {
        stringResource(R.string.cd_stop_speaking)
    } else {
        stringResource(R.string.cd_send_message)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(SolaceObsidian)
                .border(
                    width = 1.dp,
                    color = borderColor,
                    shape = RoundedCornerShape(28.dp)
                )
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Left: Tactile Voice Capture Trigger (48.dp touch target)
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(voiceButtonBg)
                    .border(
                        width = 1.dp,
                        color = if (isListening) SolaceCyan else SolaceHairline,
                        shape = CircleShape
                    )
                    .semantics { contentDescription = voiceCd }
                    .clickable(
                        role = Role.Button,
                        onClick = {
                            if (isListening) onStopClick() else onVoiceClick()
                        }
                    )
                    .testTag("solace_voice_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                    contentDescription = null,
                    tint = voiceIconTint,
                    modifier = Modifier.size(21.dp)
                )
            }

            // Center: Minimalist Multi-Line Text Box
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                val displayedValue = if (isListening && partialTranscript.isNotBlank()) {
                    partialTranscript
                } else {
                    inputText
                }

                BasicTextField(
                    value = displayedValue,
                    onValueChange = { newValue ->
                        if (isListening) {
                            onStopClick()
                        }
                        onInputChange(newValue)
                    },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = SolaceWhite),
                    cursorBrush = SolidColor(SolaceCyan),
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Send
                    ),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (canSend) onSendClick()
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { isFocused = it.isFocused }
                        .testTag("solace_text_input"),
                    decorationBox = { innerTextField ->
                        if (displayedValue.isEmpty()) {
                            Text(
                                text = stringResource(
                                    if (isListening) R.string.input_listening_placeholder
                                    else R.string.input_placeholder
                                ),
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (isListening) SolaceCyan.copy(alpha = 0.8f) else SolaceSteel
                            )
                        }
                        innerTextField()
                    }
                )
            }

            // Right: Dynamic Send / Interrupt Button (48.dp touch target)
            val showStop = isBusy && !canSend
            val sendBg by animateColorAsState(
                targetValue = when {
                    showStop -> SolaceDeepCyan
                    canSend -> SolaceCyan
                    else -> SolaceGraphite
                },
                label = "send_button_bg"
            )
            val sendTint by animateColorAsState(
                targetValue = when {
                    showStop -> SolaceCyan
                    canSend -> SolaceBlack
                    else -> SolaceSteel
                },
                label = "send_button_tint"
            )

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(sendBg)
                    .border(
                        width = 1.dp,
                        color = if (showStop || canSend) SolaceCyan else SolaceHairline,
                        shape = CircleShape
                    )
                    .semantics { contentDescription = actionCd }
                    .clickable(
                        enabled = canSend || showStop,
                        role = Role.Button,
                        onClick = {
                            if (showStop) onStopClick() else onSendClick()
                        }
                    )
                    .testTag("solace_send_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (showStop) {
                        Icons.Rounded.Stop
                    } else {
                        Icons.AutoMirrored.Rounded.ArrowForward
                    },
                    contentDescription = null,
                    tint = sendTint,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
