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
import androidx.compose.foundation.layout.height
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
                    text = if (isBn) "আগত কল ও মেসেজ" else "Calls & Messages",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = if (isBn) {
                        "অপঠিত ${uiState.unreadCount}টি · জার্ভিস আগে জিজ্ঞেস করে পড়ে শোনাবে"
                    } else {
                        "${uiState.unreadCount} unread · Jarvis asks before reading"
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
                            text = if (isBn) "Notification Access বন্ধ আছে" else "Notification Access Disabled",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = if (isBn) "কল ও SMS ধরতে এটি চালু করুন।" else "Enable it so Jarvis can capture calls & SMS.",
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
                            "Notification Access চালু থাকলে নতুন কল, SMS ও মেসেজ এখানে সংরক্ষিত হবে—এবং আপনি জিজ্ঞেস করলে জার্ভিস অনুমতি নিয়ে পড়ে শোনাবে।"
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
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = typeIcon,
                        contentDescription = event.type,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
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
                text = event.messageBody,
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
