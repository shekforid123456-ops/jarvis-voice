package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.PendingConfirmationContext
import com.example.data.local.ChatMessageEntity
import com.example.ui.AssistantStatus
import com.example.ui.JarvisUiState
import com.example.ui.components.JarvisOrb
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun JarvisConsoleScreen(
    uiState: JarvisUiState,
    onOrbClick: () -> Unit,
    onSendText: (String) -> Unit,
    onConfirmPending: () -> Unit,
    onCancelPending: () -> Unit,
    onStopSpeaking: () -> Unit,
    onEnableListener: () -> Unit,
    onToggleLanguage: () -> Unit,
    onToggleWakeWord: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onImproveReply: (String) -> Unit,
    onConsumePrefill: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isBn = uiState.preferences.languageCode.startsWith("bn")
    var draftText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(uiState.prefillDraftText) {
        val prefill = uiState.prefillDraftText
        if (!prefill.isNullOrEmpty()) {
            draftText = prefill
            onConsumePrefill()
        }
    }

    LaunchedEffect(uiState.messages.size) {
        if (uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.lastIndex)
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth >= 700.dp

        if (isWide) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    HudStatusHeader(
                        uiState = uiState,
                        isBn = isBn,
                        onEnableListener = onEnableListener,
                        onToggleLanguage = onToggleLanguage,
                        onToggleWakeWord = onToggleWakeWord
                    )
                    OrbStageSection(
                        uiState = uiState,
                        isBn = isBn,
                        onOrbClick = onOrbClick,
                        onStopSpeaking = onStopSpeaking
                    )
                    QuickVoiceSuggestions(
                        isBn = isBn,
                        onChipClick = onSendText
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(0.58f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (uiState.preferences.wakeWordEnabled && !uiState.hasMicPermission) {
                        MicPermissionPromptBanner(
                            isBn = isBn,
                            onGrantClick = onRequestMicPermission
                        )
                    }
                    PendingActionBanner(
                        pending = uiState.pendingConfirmation,
                        isBn = isBn,
                        onConfirm = onConfirmPending,
                        onCancel = onCancelPending
                    )
                    ConversationTranscript(
                        messages = uiState.messages,
                        isBn = isBn,
                        listState = listState,
                        onImproveReply = onImproveReply,
                        modifier = Modifier.weight(1f)
                    )
                    InputDock(
                        draftText = draftText,
                        onDraftChange = { draftText = it },
                        isListening = uiState.assistantStatus == AssistantStatus.LISTENING,
                        isThinking = uiState.assistantStatus == AssistantStatus.THINKING,
                        onMicClick = onOrbClick,
                        onSend = {
                            if (draftText.isNotBlank()) {
                                onSendText(draftText)
                                draftText = ""
                            }
                        }
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HudStatusHeader(
                    uiState = uiState,
                    isBn = isBn,
                    onEnableListener = onEnableListener,
                    onToggleLanguage = onToggleLanguage,
                    onToggleWakeWord = onToggleWakeWord
                )

                OrbStageSection(
                    uiState = uiState,
                    isBn = isBn,
                    onOrbClick = onOrbClick,
                    onStopSpeaking = onStopSpeaking,
                    compact = true
                )

                if (uiState.preferences.wakeWordEnabled && !uiState.hasMicPermission) {
                    MicPermissionPromptBanner(
                        isBn = isBn,
                        onGrantClick = onRequestMicPermission
                    )
                }

                PendingActionBanner(
                    pending = uiState.pendingConfirmation,
                    isBn = isBn,
                    onConfirm = onConfirmPending,
                    onCancel = onCancelPending
                )

                ConversationTranscript(
                    messages = uiState.messages,
                    isBn = isBn,
                    listState = listState,
                    onImproveReply = onImproveReply,
                    modifier = Modifier.weight(1f)
                )

                QuickVoiceSuggestions(
                    isBn = isBn,
                    onChipClick = onSendText
                )

                InputDock(
                    draftText = draftText,
                    onDraftChange = { draftText = it },
                    isListening = uiState.assistantStatus == AssistantStatus.LISTENING,
                    isThinking = uiState.assistantStatus == AssistantStatus.THINKING,
                    onMicClick = onOrbClick,
                    onSend = {
                        if (draftText.isNotBlank()) {
                            onSendText(draftText)
                            draftText = ""
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun HudStatusHeader(
    uiState: JarvisUiState,
    isBn: Boolean,
    onEnableListener: () -> Unit,
    onToggleLanguage: () -> Unit,
    onToggleWakeWord: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            color = if (uiState.isNotificationAccessEnabled) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.tertiaryContainer
            },
            shape = RoundedCornerShape(50),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(50))
                .testTag("listener_status_pill")
                .clickable(onClick = onEnableListener)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = if (uiState.isNotificationAccessEnabled) {
                        Icons.Rounded.NotificationsActive
                    } else {
                        Icons.Rounded.NotificationsOff
                    },
                    contentDescription = stringResource(
                        if (uiState.isNotificationAccessEnabled) R.string.notif_access_active
                        else R.string.notif_access_inactive
                    ),
                    tint = if (uiState.isNotificationAccessEnabled) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onTertiaryContainer
                    },
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = if (uiState.isNotificationAccessEnabled) {
                        if (uiState.unreadCount > 0) {
                            if (isBn) "${uiState.unreadCount}টি নতুন" else "${uiState.unreadCount} New"
                        } else {
                            if (isBn) "লিসেনার" else "Listener"
                        }
                    } else {
                        if (isBn) "কল/SMS দিন" else "Listener"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (uiState.isNotificationAccessEnabled) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onTertiaryContainer
                    }
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = if (uiState.preferences.wakeWordEnabled) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(50))
                    .testTag("wake_word_pill")
                    .clickable(onClick = onToggleWakeWord)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = if (isBn) "জার্ভিস ওয়েক-ওয়ার্ড" else "Wake word",
                        tint = if (uiState.preferences.wakeWordEnabled) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = when {
                            uiState.preferences.wakeWordEnabled && uiState.isAlwaysOnServiceActive ->
                                if (isBn) "লক-স্ক্রিন চালু" else "Lock ON"
                            uiState.preferences.wakeWordEnabled ->
                                if (isBn) "জার্ভিস চালু" else "Wake ON"
                            else ->
                                if (isBn) "ওয়েক অফ" else "Wake OFF"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (uiState.preferences.wakeWordEnabled) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(50)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BatteryChargingFull,
                        contentDescription = "Battery ${uiState.batteryPercent}%",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "${uiState.batteryPercent}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(50))
                    .testTag("language_toggle_chip")
                    .clickable(onClick = onToggleLanguage)
            ) {
                Text(
                    text = if (isBn) "বাংলা" else "ENG",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun OrbStageSection(
    uiState: JarvisUiState,
    isBn: Boolean,
    onOrbClick: () -> Unit,
    onStopSpeaking: () -> Unit,
    compact: Boolean = false
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        JarvisOrb(
            status = uiState.assistantStatus,
            rmsLevel = uiState.rmsLevel,
            onClick = onOrbClick,
            orbSize = if (compact) 118.dp else 164.dp
        )

        val statusText = when (uiState.assistantStatus) {
            AssistantStatus.IDLE -> when {
                uiState.isWakeWordListening && uiState.partialTranscript.isNotBlank() -> uiState.partialTranscript
                uiState.isWakeWordListening && uiState.isAlwaysOnServiceActive && isBn ->
                    "\"জার্ভিস\" বলুন — লক-স্ক্রিন সহ সক্রিয়…"
                uiState.isWakeWordListening && uiState.isAlwaysOnServiceActive ->
                    "Say \"Jarvis\" — lock-screen active…"
                uiState.isWakeWordListening && isBn -> "\"জার্ভিস\" বলুন — আমি শুনছি…"
                uiState.isWakeWordListening -> "Say \"Jarvis\" — listening…"
                isBn -> "কথা বলতে ট্যাপ করুন বা নিচে লিখুন"
                else -> stringResource(R.string.status_idle)
            }
            AssistantStatus.LISTENING -> uiState.partialTranscript.ifBlank {
                if (isBn) "শুনছি… আপনার কথা বলুন" else stringResource(R.string.status_listening)
            }
            AssistantStatus.THINKING -> if (isBn) "জার্ভিস ভাবছে…" else stringResource(R.string.status_thinking)
            AssistantStatus.SPEAKING -> if (isBn) "জার্ভিস বলছে…" else stringResource(R.string.status_speaking)
            AssistantStatus.AWAITING_CONFIRMATION -> if (isBn) "আপনার অনুমতির অপেক্ষায়" else stringResource(R.string.status_awaiting_confirm)
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (uiState.assistantStatus == AssistantStatus.SPEAKING) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .testTag("stop_speaking_button")
                        .clickable(onClick = onStopSpeaking)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = stringResource(R.string.stop_speaking),
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isBn) "থামুন" else "Stop",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MicPermissionPromptBanner(
    isBn: Boolean,
    onGrantClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("mic_permission_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Mic,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = if (isBn) {
                    "\"জার্ভিস\" বললেই উত্তর পেতে মাইক্রোফোন অনুমতি দিন"
                } else {
                    "Allow microphone to activate \"Jarvis\" hands-free"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = onGrantClick,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("grant_mic_banner_button")
            ) {
                Text(if (isBn) "চালু করুন" else "Enable")
            }
        }
    }
}

@Composable
private fun PendingActionBanner(
    pending: PendingConfirmationContext?,
    isBn: Boolean,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    AnimatedVisibility(
        visible = pending != null,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        if (pending != null) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f)
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pending_confirmation_card")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = if (isBn) "আপনার অনুমতি প্রয়োজন:" else "Awaiting your confirmation:",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    Text(
                        text = pending.description,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onConfirm,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("confirm_yes_button")
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isBn) "হ্যাঁ, পড়ুন / করুন" else stringResource(R.string.confirm_yes))
                        }
                        OutlinedButton(
                            onClick = onCancel,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("confirm_no_button")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isBn) "না, থাক" else stringResource(R.string.confirm_no))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConversationTranscript(
    messages: List<ChatMessageEntity>,
    isBn: Boolean,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onImproveReply: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val timeFmt = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("conversation_list")
    ) {
        items(messages, key = { it.id }) { msg ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start
            ) {
                Surface(
                    color = if (msg.isUser) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    shape = RoundedCornerShape(
                        topStart = 18.dp,
                        topEnd = 18.dp,
                        bottomStart = if (msg.isUser) 18.dp else 4.dp,
                        bottomEnd = if (msg.isUser) 4.dp else 18.dp
                    ),
                    border = if (!msg.isUser) {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                    } else null,
                    modifier = Modifier.widthIn(max = 330.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (!msg.tagLabel.isNullOrBlank()) {
                            Text(
                                text = msg.tagLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = msg.text,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (msg.isUser) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = timeFmt.format(Date(msg.timestamp)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (!msg.isUser) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onImproveReply(msg.text) }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.EditNote,
                                        contentDescription = if (isBn) "সংশোধন বা উন্নত করুন" else "Improve reply",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (isBn) "উন্নত করুন" else "Improve",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickVoiceSuggestions(
    isBn: Boolean,
    onChipClick: (String) -> Unit
) {
    val suggestions = remember(isBn) {
        if (isBn) {
            listOf(
                "কী খবর?",
                "কে ফোন দিয়েছে?",
                "নতুন মেসেজ পড়ে শোনাও",
                "ব্যাটারি কত?",
                "টর্চ জ্বালাও",
                "আমাকে বস বলে ডাকবে"
            )
        } else {
            listOf(
                "What's new?",
                "Who called me?",
                "Read my latest SMS",
                "Battery status?",
                "Turn on flashlight",
                "Remember my name"
            )
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        suggestions.forEachIndexed { idx, prompt ->
            AssistChip(
                onClick = { onChipClick(prompt) },
                label = {
                    Text(
                        text = prompt,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                },
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    labelColor = MaterialTheme.colorScheme.onSurface
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("quick_prompt_chip_$idx")
            )
        }
    }
}

@Composable
private fun InputDock(
    draftText: String,
    onDraftChange: (String) -> Unit,
    isListening: Boolean,
    isThinking: Boolean,
    onMicClick: () -> Unit,
    onSend: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilledIconButton(
            onClick = onMicClick,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = if (isListening) {
                    MaterialTheme.colorScheme.secondary
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                },
                contentColor = if (isListening) {
                    MaterialTheme.colorScheme.onSecondary
                } else {
                    MaterialTheme.colorScheme.onPrimaryContainer
                }
            ),
            modifier = Modifier
                .size(50.dp)
                .testTag("dock_mic_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Mic,
                contentDescription = "Voice microphone"
            )
        }

        OutlinedTextField(
            value = draftText,
            onValueChange = onDraftChange,
            placeholder = {
                Text(
                    text = stringResource(R.string.input_placeholder),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            singleLine = true,
            shape = RoundedCornerShape(26.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { onSend() }),
            modifier = Modifier
                .weight(1f)
                .testTag("command_text_input")
        )

        FilledIconButton(
            onClick = onSend,
            enabled = draftText.isNotBlank() && !isThinking,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ),
            modifier = Modifier
                .size(50.dp)
                .testTag("send_command_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Send,
                contentDescription = "Send command"
            )
        }
    }
}
