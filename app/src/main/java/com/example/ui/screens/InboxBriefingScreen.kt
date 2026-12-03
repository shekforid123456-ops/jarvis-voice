package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.MarkEmailUnread
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.EventType
import com.example.data.local.InboxEventEntity
import com.example.service.NotificationClassifier
import com.example.service.NotificationDirection
import com.example.ui.JarvisUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class InboxFilter {
    ALL, CALL, SMS, MESSAGE
}

@Composable
fun InboxBriefingScreen(
    uiState: JarvisUiState,
    onAskBriefing: () -> Unit,
    onReadAloud: (InboxEventEntity) -> Unit,
    onQuickReply: (InboxEventEntity) -> Unit,
    onDeleteEvent: (Long) -> Unit,
    onMarkAllRead: () -> Unit,
    onClearAll: () -> Unit,
    onEnableListener: () -> Unit,
    onAnnounceNotificationsChange: (Boolean) -> Unit,
    onSendSelfTest: (EventType) -> Unit,
    modifier: Modifier = Modifier
) {
    val isBn = uiState.preferences.languageCode.startsWith("bn")
    var selectedFilter by remember { mutableStateOf(InboxFilter.ALL) }

    val filteredEvents = remember(uiState.inboxEvents, selectedFilter) {
        when (selectedFilter) {
            InboxFilter.ALL -> uiState.inboxEvents
            InboxFilter.CALL -> uiState.inboxEvents.filter { it.eventType == EventType.CALL }
            InboxFilter.SMS -> uiState.inboxEvents.filter { it.eventType == EventType.SMS }
            InboxFilter.MESSAGE -> uiState.inboxEvents.filter { it.eventType == EventType.MESSAGE }
        }
    }

    val incomingCount = remember(uiState.inboxEvents) {
        uiState.inboxEvents.count {
            val dir = NotificationClassifier.parseDirection(it)
            dir == NotificationDirection.INCOMING || dir == NotificationDirection.MISSED
        }
    }
    val outgoingCount = remember(uiState.inboxEvents) {
        uiState.inboxEvents.count {
            NotificationClassifier.parseDirection(it) == NotificationDirection.OUTGOING
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = if (isBn) "ফোন কল ও মেসেজ (WhatsApp/Messenger/imo)" else "Calls & Chats (WhatsApp/Messenger/imo)",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = if (isBn) {
                        "আসল ${incomingCount}টি · গেল ${outgoingCount}টি · অপঠিত ${uiState.unreadCount}টি"
                    } else {
                        "$incomingCount incoming · $outgoingCount outgoing · ${uiState.unreadCount} unread"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (uiState.inboxEvents.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = onMarkAllRead,
                        modifier = Modifier.testTag("mark_all_read_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DoneAll,
                            contentDescription = stringResource(R.string.mark_all_read),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = onClearAll,
                        modifier = Modifier.testTag("clear_inbox_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.clear_all),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        if (!uiState.isNotificationAccessEnabled) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
                ),
                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isBn) "নোটিফিকেশন মোড বন্ধ আছে" else "Notification Mode Disabled",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = if (isBn) "ফোন কল এবং WhatsApp, Messenger ও imo মেসেজ ধরতে এটি চালু করুন।" else "Enable access so Jarvis captures Phone Calls plus WhatsApp, Messenger & imo.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    TextButton(
                        onClick = onEnableListener,
                        modifier = Modifier.testTag("inbox_enable_listener_button")
                    ) {
                        Text(if (isBn) "চালু করুন" else "Enable")
                    }
                }
            }
        } else {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                ),
                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBn) "নোটিফিকেশন মোড চালু আছে" else "Notification Mode Active",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (isBn) "ফোন কল ও WhatsApp, Messenger, imo এলে জানাবে" else "Jarvis announces Phone Calls & WhatsApp/Messenger/imo",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uiState.preferences.announceNotifications,
                            onCheckedChange = onAnnounceNotificationsChange,
                            modifier = Modifier.testTag("inbox_announce_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onSendSelfTest(EventType.CALL) },
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("inbox_test_call_button")
                        ) {
                            Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isBn) "টেস্ট কল" else "Test Call")
                        }
                        OutlinedButton(
                            onClick = { onSendSelfTest(EventType.MESSAGE) },
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("inbox_test_sms_button")
                        ) {
                            Icon(Icons.Rounded.Sms, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isBn) "টেস্ট মেসেজ" else "Test Chat")
                        }
                    }
                }
            }
        }

        Button(
            onClick = onAskBriefing,
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("ask_briefing_button")
        ) {
            Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (isBn) "জার্ভিসকে জিজ্ঞেস করুন: কী খবর?" else stringResource(R.string.brief_me_now)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val filters = listOf(
                InboxFilter.ALL to (if (isBn) "সব" else "All"),
                InboxFilter.CALL to (if (isBn) "কল" else "Calls"),
                InboxFilter.SMS to "SMS",
                InboxFilter.MESSAGE to (if (isBn) "অ্যাপস" else "Apps")
            )
            filters.forEach { (filter, label) ->
                FilterChip(
                    selected = selectedFilter == filter,
                    onClick = { selectedFilter = filter },
                    label = { Text(label) },
                    modifier = Modifier.testTag("inbox_filter_${filter.name.lowercase()}")
                )
            }
        }

        if (filteredEvents.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MarkEmailUnread,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                        modifier = Modifier.size(56.dp)
                    )
                    Text(
                        text = if (isBn) "এখনো কোনো কল বা মেসেজ জমা হয়নি" else stringResource(R.string.inbox_empty_title),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = if (isBn) {
                            "Notification Access চালু থাকলে আপনার ফোন কল এবং WhatsApp, Messenger ও imo মেসেজ এখানে জমা হবে।"
                        } else stringResource(R.string.inbox_empty_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(filteredEvents, key = { it.id }) { item ->
                    InboxEventCard(
                        event = item,
                        isBn = isBn,
                        onReadAloud = { onReadAloud(item) },
                        onQuickReply = { onQuickReply(item) },
                        onDelete = { onDeleteEvent(item.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun InboxEventCard(
    event: InboxEventEntity,
    isBn: Boolean,
    onReadAloud: () -> Unit,
    onQuickReply: () -> Unit,
    onDelete: () -> Unit
) {
    val timeFmt = remember { SimpleDateFormat("hh:mm a · dd MMM", Locale.getDefault()) }
    val typeIcon = when (event.eventType) {
        EventType.CALL -> Icons.Rounded.Call
        EventType.SMS -> Icons.Rounded.Sms
        EventType.MESSAGE -> Icons.Rounded.ChatBubble
    }
    val direction = remember(event.id, event.messageBody) {
        NotificationClassifier.parseDirection(event)
    }
    val directionLabel = remember(event.id, event.messageBody, isBn) {
        NotificationClassifier.badgeLabel(event, isBn)
    }
    val cleanBody = remember(event.id, event.messageBody) {
        NotificationClassifier.stripTag(event.messageBody)
    }
    val (badgeContainer, badgeTextColor) = when (direction) {
        NotificationDirection.INCOMING ->
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        NotificationDirection.OUTGOING ->
            MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        NotificationDirection.MISSED ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        NotificationDirection.ENDED ->
            MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (!event.isRead) 2.dp else 1.dp),
        border = BorderStroke(
            width = if (!event.isRead) 1.dp else 0.7.dp,
            color = if (!event.isRead) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
            }
        ),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("inbox_card_${event.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = badgeContainer,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = typeIcon,
                        contentDescription = event.type,
                        tint = badgeTextColor,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(20.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = event.senderName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Surface(
                            color = badgeContainer,
                            shape = RoundedCornerShape(50)
                        ) {
                            Text(
                                text = directionLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeTextColor,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                        if (!event.isRead) {
                            Surface(
                                color = MaterialTheme.colorScheme.primary,
                                shape = RoundedCornerShape(50)
                            ) {
                                Text(
                                    text = if (isBn) "নতুন" else "NEW",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = "${event.appLabel} · ${timeFmt.format(Date(event.timestamp))}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = cleanBody,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onReadAloud,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("read_aloud_button_${event.id}")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isBn) "পড়ে শোনাও" else "Read Aloud")
                }

                if (event.eventType != EventType.CALL) {
                    FilledTonalButton(
                        onClick = onQuickReply,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("reply_event_button_${event.id}")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Reply, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isBn) "উত্তর দিন" else "Reply")
                    }
                }
            }
        }
    }
}
