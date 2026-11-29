package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Launch
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.DeviceActionKind
import com.example.model.ExecutedDeviceAction
import com.example.model.MessageRole
import com.example.model.SolaceMessage
import com.example.ui.theme.LocalSolacePalette

private val STARTER_PROMPTS = listOf(
    "Set a 5 minute timer",
    "Open YouTube and search lo-fi",
    "Switch to a male voice",
    "Change theme to Emerald"
)

@Composable
fun SolaceConversationFeed(
    messages: List<SolaceMessage>,
    onPromptChipClick: (String) -> Unit,
    onReplayClick: (String) -> Unit,
    onCopyClick: (String) -> Unit,
    onRelaunchAction: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, messages.lastOrNull()?.text?.length, messages.lastOrNull()?.actions?.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    if (messages.isEmpty()) {
        SolaceEmptyState(
            onPromptChipClick = onPromptChipClick,
            modifier = modifier
        )
    } else {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = modifier
                .fillMaxSize()
                .testTag("solace_conversation_list")
        ) {
            items(
                items = messages,
                key = { it.id }
            ) { message ->
                AnimatedVisibility(
                    visible = true,
                    enter = fadeIn() + slideInVertically { it / 6 }
                ) {
                    if (message.role == MessageRole.USER) {
                        UserMessageRow(message = message)
                    } else {
                        AssistantMessageRow(
                            message = message,
                            onReplayClick = { onReplayClick(message.text) },
                            onCopyClick = { onCopyClick(message.text) },
                            onRelaunchAction = onRelaunchAction
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SolaceEmptyState(
    onPromptChipClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalSolacePalette.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = stringResource(R.string.empty_headline),
            style = MaterialTheme.typography.headlineSmall,
            color = palette.textPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.empty_subhead),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 330.dp)
        )
        Spacer(modifier = Modifier.height(20.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            STARTER_PROMPTS.forEachIndexed { index, prompt ->
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.hairline),
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { onPromptChipClick(prompt) }
                        .testTag("starter_prompt_chip_$index")
                ) {
                    Text(
                        text = prompt,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun UserMessageRow(message: SolaceMessage) {
    val palette = LocalSolacePalette.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End
    ) {
        Text(
            text = stringResource(R.string.role_user),
            style = MaterialTheme.typography.labelSmall,
            color = palette.textMuted,
            modifier = Modifier.padding(end = 4.dp, bottom = 4.dp)
        )
        Box(
            modifier = Modifier
                .widthIn(max = 310.dp)
                .clip(RoundedCornerShape(18.dp, 4.dp, 18.dp, 18.dp))
                .background(palette.graphite)
                .border(
                    width = 1.dp,
                    color = palette.hairline,
                    shape = RoundedCornerShape(18.dp, 4.dp, 18.dp, 18.dp)
                )
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Text(
                text = message.text,
                style = MaterialTheme.typography.bodyLarge,
                color = palette.textPrimary
            )
        }
    }
}

@Composable
private fun AssistantMessageRow(
    message: SolaceMessage,
    onReplayClick: () -> Unit,
    onCopyClick: () -> Unit,
    onRelaunchAction: (String) -> Unit
) {
    val palette = LocalSolacePalette.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.Start
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 6.dp)
        ) {
            Text(
                text = stringResource(R.string.role_solace),
                style = MaterialTheme.typography.labelMedium,
                color = palette.accent
            )
        }

        // Executed Device / Core Action Cards
        if (message.actions.isNotEmpty()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
            ) {
                message.actions.forEach { action ->
                    DeviceActionCard(
                        action = action,
                        onRelaunch = { onRelaunchAction(action.id) }
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 4.dp)
                    .width(2.dp)
                    .height(if (message.text.length > 140) 56.dp else 32.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(palette.accent.copy(alpha = if (message.isStreaming) 0.95f else 0.55f))
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                val displayText = if (message.isStreaming && message.text.isBlank()) {
                    "…"
                } else if (message.isStreaming) {
                    "${message.text}▍"
                } else {
                    message.text
                }

                Text(
                    text = displayText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.textPrimary
                )

                if (!message.isStreaming && message.text.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = onReplayClick,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("replay_message_${message.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.GraphicEq,
                                contentDescription = stringResource(R.string.cd_replay_message),
                                tint = palette.accent.copy(alpha = 0.85f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = onCopyClick,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("copy_message_${message.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = stringResource(R.string.cd_copy_message),
                                tint = palette.textMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceActionCard(
    action: ExecutedDeviceAction,
    onRelaunch: () -> Unit
) {
    val palette = LocalSolacePalette.current
    val borderColor = if (action.succeeded) {
        palette.accent.copy(alpha = 0.42f)
    } else {
        palette.error.copy(alpha = 0.45f)
    }
    val iconTint = if (action.succeeded) palette.accent else palette.error

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (action.succeeded) palette.accentDeep.copy(alpha = 0.42f) else palette.errorContainer,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("device_action_card_${action.id}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = iconForActionKind(action.kind),
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = action.title,
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = action.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (action.canRelaunch && action.succeeded) {
                Surface(
                    onClick = onRelaunch,
                    shape = RoundedCornerShape(10.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.45f)),
                    modifier = Modifier.height(36.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.action_launch_again),
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.accent
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Launch,
                            contentDescription = stringResource(R.string.cd_relaunch_action),
                            tint = palette.accent,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun iconForActionKind(kind: DeviceActionKind): ImageVector = when (kind) {
    DeviceActionKind.APP_LAUNCH -> Icons.AutoMirrored.Outlined.Launch
    DeviceActionKind.TIMER_ALARM -> Icons.Outlined.Alarm
    DeviceActionKind.NAVIGATION -> Icons.Outlined.Map
    DeviceActionKind.COMMUNICATION -> Icons.Outlined.Phone
    DeviceActionKind.MEDIA -> Icons.Outlined.MusicNote
    DeviceActionKind.CALENDAR -> Icons.Outlined.CalendarMonth
    DeviceActionKind.SETTINGS -> Icons.Outlined.Settings
    DeviceActionKind.WEB -> Icons.Outlined.Public
    DeviceActionKind.SOLACE_CORE -> Icons.Outlined.AutoAwesome
}
