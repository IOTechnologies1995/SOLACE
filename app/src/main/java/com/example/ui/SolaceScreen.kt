package com.example.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.AssistantPhase
import com.example.ui.components.SolaceConversationFeed
import com.example.ui.components.SolaceDotMatrix
import com.example.ui.components.SolaceInputDock
import com.example.ui.components.SolaceSettingsSheet
import com.example.ui.theme.LocalSolacePalette
import kotlinx.coroutines.launch

@Composable
fun SolaceScreen(
    viewModel: SolaceViewModel
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalSolacePalette.current
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    val micDeniedMessage = stringResource(R.string.mic_permission_denied)
    val copiedMessage = stringResource(R.string.copied_feedback)

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.startVoiceListening()
        } else {
            viewModel.showStatusNotice(micDeniedMessage)
        }
    }

    val requestVoiceCapture: () -> Unit = {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (hasPermission) {
            viewModel.startVoiceListening()
        } else {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val onMatrixTap: () -> Unit = {
        when (state.phase) {
            AssistantPhase.IDLE -> requestVoiceCapture()
            AssistantPhase.LISTENING -> viewModel.stopVoiceListening()
            AssistantPhase.THINKING, AssistantPhase.SPEAKING -> viewModel.stopActiveResponse()
        }
    }

    val onCopyMessage: (String) -> Unit = { text ->
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Solace response", text))
        coroutineScope.launch {
            snackbarHostState.showSnackbar(copiedMessage)
        }
    }

    LaunchedEffect(state.statusBanner) {
        val notice = state.statusBanner
        if (!notice.isNullOrBlank()) {
            snackbarHostState.showSnackbar(notice)
            viewModel.clearStatusBanner()
        }
    }

    val liveCaption = when (state.phase) {
        AssistantPhase.LISTENING -> state.partialTranscript.ifBlank { "LISTENING · SPEAK NATURALLY" }
        AssistantPhase.THINKING -> "SYNTHESIZING RESPONSE…"
        AssistantPhase.SPEAKING -> state.activeSpokenPhrase.ifBlank {
            "SPEAKING · ${state.settings.voiceProfile.displayName.uppercase()}"
        }
        AssistantPhase.IDLE -> "TAP MATRIX TO SPEAK · ${state.settings.voiceProfile.displayName.uppercase()} VOICE"
    }

    Scaffold(
        containerColor = palette.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = palette.surface,
                    contentColor = palette.textPrimary,
                    actionColor = palette.accent,
                    shape = RoundedCornerShape(14.dp)
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.background)
                .padding(innerPadding)
                .statusBarsPadding()
        ) {
            SolaceTopBar(
                phase = state.phase,
                autoSpeak = state.settings.autoSpeak,
                voiceSummary = "${state.settings.voiceProfile.gender.label.uppercase()} · ${state.settings.voiceProfile.displayName.uppercase()}",
                hasMessages = state.messages.isNotEmpty(),
                onToggleAutoSpeak = viewModel::toggleAutoSpeak,
                onClearSession = viewModel::clearConversation,
                onOpenSettings = viewModel::openSettings
            )

            // Real Error Surface Banner
            AnimatedVisibility(
                visible = !state.errorMessage.isNullOrBlank(),
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.errorContainer,
                    border = BorderStroke(1.dp, palette.error.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("solace_error_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = state.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.error,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = viewModel::retryLastPrompt,
                            modifier = Modifier.testTag("solace_retry_button")
                        ) {
                            Text(
                                text = "Retry",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.accent
                            )
                        }
                        IconButton(
                            onClick = viewModel::clearError,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = stringResource(R.string.cd_dismiss_notice),
                                tint = palette.error,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Adaptive Stage: Two-pane HUD on wide screens, unified vertical stage on phones
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val isWideLayout = maxWidth >= 720.dp

                if (isWideLayout) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(0.45f)
                                .fillMaxHeight()
                                .padding(bottom = 16.dp)
                        ) {
                            SolaceDotMatrix(
                                phase = state.phase,
                                voiceEnergy = state.voiceEnergy,
                                density = state.settings.matrixDensity,
                                liveCaption = liveCaption,
                                onMatrixTap = onMatrixTap,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        Column(
                            modifier = Modifier
                                .weight(0.55f)
                                .fillMaxHeight()
                        ) {
                            SolaceConversationFeed(
                                messages = state.messages,
                                onPromptChipClick = viewModel::sendPrompt,
                                onReplayClick = viewModel::replayMessage,
                                onCopyClick = onCopyMessage,
                                onRelaunchAction = viewModel::relaunchDeviceAction,
                                modifier = Modifier.weight(1f)
                            )
                            SolaceInputDock(
                                inputText = state.inputText,
                                phase = state.phase,
                                partialTranscript = state.partialTranscript,
                                onInputChange = viewModel::updateInputText,
                                onSendClick = viewModel::sendCurrentInput,
                                onVoiceClick = requestVoiceCapture,
                                onStopClick = viewModel::stopActiveResponse
                            )
                        }
                    }
                } else {
                    val targetMatrixHeight = if (state.messages.isEmpty()) 236.dp else 180.dp
                    val animatedMatrixHeight by animateDpAsState(
                        targetValue = targetMatrixHeight,
                        animationSpec = spring(dampingRatio = 0.82f, stiffness = 240f),
                        label = "matrix_height"
                    )

                    Column(modifier = Modifier.fillMaxSize()) {
                        SolaceDotMatrix(
                            phase = state.phase,
                            voiceEnergy = state.voiceEnergy,
                            density = state.settings.matrixDensity,
                            liveCaption = liveCaption,
                            onMatrixTap = onMatrixTap,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(animatedMatrixHeight)
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                        )

                        SolaceConversationFeed(
                            messages = state.messages,
                            onPromptChipClick = viewModel::sendPrompt,
                            onReplayClick = viewModel::replayMessage,
                            onCopyClick = onCopyMessage,
                            onRelaunchAction = viewModel::relaunchDeviceAction,
                            modifier = Modifier.weight(1f)
                        )

                        SolaceInputDock(
                            inputText = state.inputText,
                            phase = state.phase,
                            partialTranscript = state.partialTranscript,
                            onInputChange = viewModel::updateInputText,
                            onSendClick = viewModel::sendCurrentInput,
                            onVoiceClick = requestVoiceCapture,
                            onStopClick = viewModel::stopActiveResponse
                        )
                    }
                }
            }
        }

        if (state.isSettingsOpen) {
            SolaceSettingsSheet(
                settings = state.settings,
                onDismiss = viewModel::closeSettings,
                onToggleAutoSpeak = viewModel::toggleAutoSpeak,
                onVoiceGenderChange = viewModel::setVoiceGender,
                onVoiceProfileChange = viewModel::setVoiceProfile,
                onVoiceEngineChange = viewModel::setVoiceEngineMode,
                onThemePresetChange = viewModel::setThemePreset,
                onSpeechRateChange = viewModel::setSpeechRate,
                onSpeechPitchChange = viewModel::setSpeechPitch,
                onMatrixDensityChange = viewModel::setMatrixDensity,
                onStyleChange = viewModel::setConversationStyle,
                onAdvancedModelChange = viewModel::setAdvancedModel,
                onTestVoice = viewModel::testVoiceAndMatrix
            )
        }
    }
}

@Composable
private fun SolaceTopBar(
    phase: AssistantPhase,
    autoSpeak: Boolean,
    voiceSummary: String,
    hasMessages: Boolean,
    onToggleAutoSpeak: () -> Unit,
    onClearSession: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val palette = LocalSolacePalette.current
    val phaseLabel = when (phase) {
        AssistantPhase.IDLE -> stringResource(R.string.status_idle)
        AssistantPhase.LISTENING -> stringResource(R.string.status_listening)
        AssistantPhase.THINKING -> stringResource(R.string.status_thinking)
        AssistantPhase.SPEAKING -> stringResource(R.string.status_speaking)
    }

    val indicatorColor = when (phase) {
        AssistantPhase.SPEAKING, AssistantPhase.LISTENING -> palette.accent
        AssistantPhase.THINKING -> palette.accentSoft
        AssistantPhase.IDLE -> palette.dimGrey
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(indicatorColor)
                )
                Text(
                    text = stringResource(R.string.solace_brand_display),
                    style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 5.sp),
                    color = palette.textPrimary,
                    modifier = Modifier.testTag("solace_title")
                )
            }
            Text(
                text = if (phase == AssistantPhase.IDLE) "$phaseLabel · $voiceSummary" else phaseLabel,
                style = MaterialTheme.typography.labelSmall,
                color = if (phase == AssistantPhase.IDLE) palette.textSecondary else palette.accent,
                modifier = Modifier
                    .padding(start = 16.dp, top = 2.dp)
                    .testTag("solace_phase_label")
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onToggleAutoSpeak,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("toggle_speech_button")
            ) {
                Icon(
                    imageVector = if (autoSpeak) {
                        Icons.AutoMirrored.Outlined.VolumeUp
                    } else {
                        Icons.AutoMirrored.Outlined.VolumeOff
                    },
                    contentDescription = stringResource(R.string.cd_toggle_speech),
                    tint = if (autoSpeak) palette.accent else palette.textSecondary,
                    modifier = Modifier.size(21.dp)
                )
            }

            if (hasMessages) {
                IconButton(
                    onClick = onClearSession,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("clear_session_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = stringResource(R.string.cd_clear_session),
                        tint = palette.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("open_settings_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Tune,
                    contentDescription = stringResource(R.string.cd_open_settings),
                    tint = palette.textPrimary,
                    modifier = Modifier.size(21.dp)
                )
            }
        }
    }
}
