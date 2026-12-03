package com.example.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MarkEmailUnread
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.horizontalScroll
import com.example.actions.DocumentExportFormat
import com.example.actions.DocumentFontCatalog
import com.example.actions.PaperStylePreset
import com.example.ui.JarvisTab
import com.example.ui.JarvisUiState
import com.example.voice.VoicePipeline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickControlsSheetDialog(
    uiState: JarvisUiState,
    currentTab: JarvisTab,
    isBn: Boolean,
    onSelectTab: (JarvisTab) -> Unit,
    onEnableListener: () -> Unit,
    onToggleWakeWord: () -> Unit,
    onToggleLanguage: () -> Unit,
    onToggleVoiceGender: () -> Unit,
    onRunQuickPrompt: (String) -> Unit,
    onClearChat: () -> Unit,
    onDismiss: () -> Unit
) {
    val isFemaleVoice = VoicePipeline.isFemaleVoice(uiState.preferences.voiceName)
    val quickPrompts = remember(isBn) {
        if (isBn) {
            listOf(
                "আজকের আপডেট",
                "কী খবর?",
                "কে ফোন দিয়েছে?",
                "ভলিউম বাড়াও",
                "ক্যামেরা খোলো",
                "ব্যাটারি কত?",
                "টর্চ জ্বালাও"
            )
        } else {
            listOf(
                "Today's briefing",
                "What's new?",
                "Who called me?",
                "Volume up",
                "Open camera",
                "Battery status?",
                "Turn on flashlight"
            )
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            val botName = uiState.preferences.effectiveAssistantName(isBn)
            Text(if (isBn) "$botName সিস্টেম মেনু" else "$botName System Menu")
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (isBn) "সব বিভাগ:" else "Sections:",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SystemNavTile(
                        icon = Icons.Rounded.AutoAwesome,
                        title = if (isBn) "জার্ভিস" else "Jarvis",
                        subtitle = if (isBn) "চ্যাট ও ভয়েস" else "Chat & Voice",
                        selected = currentTab == JarvisTab.CONSOLE,
                        badgeCount = 0,
                        testTag = "nav_tab_console",
                        onClick = {
                            onDismiss()
                            onSelectTab(JarvisTab.CONSOLE)
                        },
                        modifier = Modifier.weight(1f)
                    )
                    SystemNavTile(
                        icon = Icons.Rounded.MarkEmailUnread,
                        title = if (isBn) "কল ও মেসেজ" else "Calls & Chats",
                        subtitle = if (uiState.unreadCount > 0) {
                            if (isBn) "${uiState.unreadCount} নতুন" else "${uiState.unreadCount} new"
                        } else {
                            if (isBn) "ইনবক্স অ্যালার্ট" else "Alerts"
                        },
                        selected = currentTab == JarvisTab.INBOX,
                        badgeCount = uiState.unreadCount,
                        testTag = "nav_tab_inbox",
                        onClick = {
                            onDismiss()
                            onSelectTab(JarvisTab.INBOX)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SystemNavTile(
                        icon = Icons.Rounded.Psychology,
                        title = if (isBn) "স্মৃতি" else "Memory",
                        subtitle = if (isBn) "${uiState.memories.size}টি তথ্য" else "${uiState.memories.size} items",
                        selected = currentTab == JarvisTab.MEMORY,
                        badgeCount = 0,
                        testTag = "nav_tab_memory",
                        onClick = {
                            onDismiss()
                            onSelectTab(JarvisTab.MEMORY)
                        },
                        modifier = Modifier.weight(1f)
                    )
                    SystemNavTile(
                        icon = Icons.Rounded.Tune,
                        title = if (isBn) "নিয়ন্ত্রণ" else "Controls",
                        subtitle = if (isBn) "সেটিংস ও ভয়েস" else "Settings",
                        selected = currentTab == JarvisTab.CONTROLS,
                        badgeCount = 0,
                        testTag = "nav_tab_controls",
                        onClick = {
                            onDismiss()
                            onSelectTab(JarvisTab.CONTROLS)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                Text(
                    text = if (isBn) "দ্রুত নিয়ন্ত্রণ:" else "Quick Controls:",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )

                Surface(
                    color = if (uiState.isNotificationAccessEnabled) {
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                    } else {
                        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(14.dp))
                        .testTag("listener_status_pill")
                        .clickable {
                            onDismiss()
                            onEnableListener()
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (uiState.isNotificationAccessEnabled) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        MaterialTheme.colorScheme.tertiary
                                    }
                                )
                        )
                        Icon(
                            imageVector = if (uiState.isNotificationAccessEnabled) {
                                Icons.Rounded.NotificationsActive
                            } else {
                                Icons.Rounded.NotificationsOff
                            },
                            contentDescription = null,
                            tint = if (uiState.isNotificationAccessEnabled) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.tertiary
                            },
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (uiState.isNotificationAccessEnabled) {
                                    if (isBn) "ফোন কল ও মেসেজ লিসেনার চালু" else "Calls & Social Chats Active"
                                } else {
                                    if (isBn) "ফোন কল ও মেসেজ অনুমতি দিন" else "Enable Calls & Chat Access"
                                },
                                style = MaterialTheme.typography.labelLarge
                            )
                            Text(
                                text = if (uiState.unreadCount > 0) {
                                    if (isBn) "${uiState.unreadCount}টি অপঠিত বার্তা" else "${uiState.unreadCount} unread items"
                                } else {
                                    if (isBn) "ফোন কল + WhatsApp/Messenger/imo" else "Phone Calls + WhatsApp/Messenger/imo"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = if (uiState.preferences.wakeWordEnabled) {
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(14.dp))
                            .testTag("wake_word_pill")
                            .clickable(onClick = onToggleWakeWord)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = when {
                                    uiState.preferences.wakeWordEnabled && uiState.isAlwaysOnServiceActive ->
                                        if (isBn) "ওয়েক + লক চালু" else "Wake Lock ON"
                                    uiState.preferences.wakeWordEnabled ->
                                        if (isBn) "ওয়েক চালু" else "Wake ON"
                                    else -> if (isBn) "ওয়েক অফ" else "Wake OFF"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(14.dp))
                            .testTag("language_toggle_chip")
                            .clickable(onClick = onToggleLanguage)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Translate,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isBn) "বাংলা" else "ENG",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.52f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(14.dp))
                            .testTag("quick_voice_toggle_pill")
                            .clickable(onClick = onToggleVoiceGender)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RecordVoiceOver,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isBn) {
                                    if (isFemaleVoice) "মেয়ের কণ্ঠ" else "ছেলের কণ্ঠ"
                                } else {
                                    if (isFemaleVoice) "Female Voice" else "Male Voice"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BatteryChargingFull,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "${uiState.batteryPercent}%",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Text(
                    text = if (isBn) "এক ট্যাপে কমান্ড:" else "One-tap Commands:",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    quickPrompts.forEachIndexed { idx, prompt ->
                        AssistChip(
                            onClick = {
                                onDismiss()
                                onRunQuickPrompt(prompt)
                            },
                            label = { Text(prompt, style = MaterialTheme.typography.labelMedium) },
                            modifier = Modifier.testTag("quick_prompt_chip_$idx")
                        )
                    }
                }

                StudioActionRow(
                    icon = Icons.Rounded.DeleteSweep,
                    title = if (isBn) "নতুন চ্যাট শুরু করুন (চ্যাট পরিষ্কার)" else "Start Fresh Chat (Clear History)",
                    onClick = {
                        onDismiss()
                        onClearChat()
                    }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isBn) "বন্ধ করুন" else "Close")
            }
        }
    )
}

@Composable
private fun SystemNavTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    badgeCount: Int,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        },
        border = if (selected) {
            BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(0.6.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
        },
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (badgeCount > 0) {
                Badge {
                    Text(badgeCount.toString())
                }
            }
        }
    }
}

@Composable
internal fun EditPaperPromptDialog(
    isBn: Boolean,
    onSubmitEdit: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var editPrompt by remember { mutableStateOf("") }
    val presets = if (isBn) {
        listOf(
            "এই কাগজের ছবিতে নাম বদলে দাও: ",
            "এই কাগজ/ফর্মে ঠিকানা পরিবর্তন করে দাও: ",
            "পদবি, তারিখ বা সিরিয়াল নম্বর ঠিক করে দাও: ",
            "অফিসিয়াল কাগজের সব বানান ও তথ্য ছবিতেই পরিষ্কারভাবে ঠিক করে দাও।"
        )
    } else {
        listOf(
            "Change the name on this paper to: ",
            "Update the address on this paper to: ",
            "Fix the designation, date, or reference number to: ",
            "Fix all spelling and official details cleanly directly on this document."
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.AutoFixHigh,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(if (isBn) "যেকোনো কাগজ বা অফিসিয়াল ডকুমেন্ট এডিট" else "Edit Any Paper or Official Document")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isBn) {
                        "নাম, ঠিকানা, পদবি, তারিখ, নম্বর বা বানান কী পরিবর্তন করতে চান নিচে লিখুন অথবা প্রিসেটে ট্যাপ করুন:"
                    } else {
                        "Describe what name, address, date, number, or spelling you want updated:"
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = editPrompt,
                    onValueChange = { editPrompt = it },
                    placeholder = {
                        Text(
                            if (isBn) "যেমন: নাম বদলে মো: করিম আহমেদ ও ঠিকানা ঢাকা করো" else "e.g., Change name to Karim Ahmed and address to Dhaka"
                        )
                    },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_paper_instruction_input")
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { preset ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { editPrompt = preset }
                        ) {
                            Text(
                                text = preset,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val prompt = editPrompt.trim().ifBlank {
                        if (isBn) "এই সরকারি, অফিসিয়াল বা ব্যক্তিগত কাগজ, PDF বা ছবির সব ভুল ও লেখা হুবহু রেখে পরিষ্কারভাবে ঠিক করে দাও।" else "Cleanly fix any errors in this document verbatim."
                    }
                    onSubmitEdit(prompt)
                },
                modifier = Modifier.testTag("confirm_edit_paper_button")
            ) {
                Text(if (isBn) "এডিট ও ঠিক করুন" else "Apply Edit")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        }
    )
}

@Composable
internal fun DocumentStudioDialog(
    isBn: Boolean,
    hasAttachment: Boolean,
    selectedFontId: String = "AUTO",
    selectedPresetId: String = "AUTO",
    onSelectFontId: (String) -> Unit = {},
    onSelectPresetId: (String) -> Unit = {},
    onPickFileToConvert: () -> Unit,
    onAttachPhotoAndEdit: () -> Unit,
    onRunCommand: (String) -> Unit,
    onPrefillCommand: (String) -> Unit,
    onClearChat: () -> Unit,
    onDismiss: () -> Unit
) {
    val activePreset = remember(selectedPresetId) { PaperStylePreset.fromId(selectedPresetId) }
    val activeFont = remember(selectedFontId) { DocumentFontCatalog.findFont(selectedFontId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.AutoFixHigh,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(if (isBn) "স্মার্ট সুবিধা ও ডকুমেন্ট স্টুডিও" else "Smart Tools & Document Studio")
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (isBn) {
                                "কাগজের ধরন ও ফন্ট (${activeFont.wordFontName}):"
                            } else {
                                "Paper Template & Font (${activeFont.wordFontName}):"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )

                        Text(
                            text = if (isBn) {
                                "কাগজের ডিজাইন (সরকারি / স্কুল-কলেজ / দলিল):"
                            } else {
                                "Paper Style Preset:"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            PaperStylePreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = activePreset == preset,
                                    onClick = { onSelectPresetId(preset.id) },
                                    label = {
                                        Text(
                                            text = if (isBn) preset.labelBn else preset.labelEn,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1
                                        )
                                    },
                                    modifier = Modifier.testTag("paper_preset_chip_${preset.id.lowercase()}")
                                )
                            }
                        }

                        Text(
                            text = if (isBn) {
                                "ফন্ট (Nikosh, SutonnyMJ, Kalpurush, Times, বাংলা সেরিফ):"
                            } else {
                                "Document Font (Bangla & Official):"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            DocumentFontCatalog.allFonts.forEach { fontOpt ->
                                FilterChip(
                                    selected = activeFont.id.equals(fontOpt.id, ignoreCase = true),
                                    onClick = { onSelectFontId(fontOpt.id) },
                                    label = {
                                        Text(
                                            text = if (isBn) fontOpt.labelBn else fontOpt.labelEn,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1
                                        )
                                    },
                                    modifier = Modifier.testTag("doc_font_chip_${fontOpt.id.lowercase().replace(' ', '_')}")
                                )
                            }
                        }
                    }
                }

                Text(
                    text = if (isBn) {
                        "ফাইল/PDF/ছবি রূপান্তর ও সরকারি বা স্কুল-কলেজ কাগজ এডিট:"
                    } else {
                        "Convert files/PDF/photos or edit official documents:"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )

                StudioActionRow(
                    icon = Icons.Rounded.AttachFile,
                    title = if (isBn) {
                        "যেকোনো ফাইল / Word / PDF / ছবি → Word, Excel ও PDF"
                    } else {
                        "Any File / Word / PDF / Photo → Word, Excel & PDF"
                    },
                    onClick = onPickFileToConvert
                )

                StudioActionRow(
                    icon = Icons.Rounded.AddPhotoAlternate,
                    title = if (isBn) {
                        if (hasAttachment) "সংযুক্ত কাগজ/ফাইলের নাম ও তথ্য এডিট করুন" else "যেকোনো কাগজ বা সার্টিফিকেটের ছবি এডিট / Word করুন"
                    } else {
                        "Edit Paper / Official Document Photo"
                    },
                    onClick = onAttachPhotoAndEdit
                )

                StudioActionRow(
                    icon = Icons.Rounded.Description,
                    title = if (isBn) "সরকারি অফিসিয়াল নোটিশ / চিঠি → Word (.docx)" else "Govt Official Notice / Letter → Word",
                    onClick = {
                        onRunCommand(
                            if (isBn) "সরকারি অফিসিয়াল ফরম্যাটে একটি পূর্ণাঙ্গ নোটিশ ও অফিস আদেশ বাংলায় লিখে Microsoft Word (.docx) ফাইল বানিয়ে দাও।"
                            else "Write a formal government official notice and export it as a Microsoft Word (.docx) file."
                        )
                    }
                )

                StudioActionRow(
                    icon = Icons.Rounded.Description,
                    title = if (isBn) "স্কুল / কলেজের প্রত্যয়ন বা প্রশংসাপত্র → Word (.docx)" else "School / College Testimonial → Word",
                    onClick = {
                        onRunCommand(
                            if (isBn) "স্কুল ও কলেজের আনুষ্ঠানিক ফরম্যাটে একটি প্রশংসাপত্র ও ছুটির আবেদনপত্র লিখে Microsoft Word (.docx) ফাইল বানিয়ে দাও।"
                            else "Write a school/college testimonial and official application and export it as a Microsoft Word (.docx) file."
                        )
                    }
                )

                StudioActionRow(
                    icon = Icons.Rounded.Description,
                    title = if (isBn) "চাকরির সিভি / বায়োডাটা (CV) → Word (.docx)" else "Professional CV / Resume → Word",
                    onClick = {
                        onRunCommand(
                            if (isBn) "একটি সুন্দর, প্রফেশনাল বাংলা/ইংরেজি চাকরির সিভি বা বায়োডাটা ফরম্যাট তৈরি করে Microsoft Word (.docx) ফাইল বানিয়ে দাও।"
                            else "Create a clean, professional CV/Resume template and export it as a Microsoft Word (.docx) file."
                        )
                    }
                )

                StudioActionRow(
                    icon = Icons.Rounded.Description,
                    title = if (isBn) "চুক্তিপত্র / দলিল বা হলফনামা খসড়া → Word (.docx)" else "Legal Agreement / Deed Draft → Word",
                    onClick = {
                        onRunCommand(
                            if (isBn) "সরকারি ও আদালতের নিয়ম অনুযায়ী একটি সুন্দর চুক্তিপত্র বা হলফনামার খসড়া বাংলায় লিখে Microsoft Word (.docx) ফাইল বানিয়ে দাও।"
                            else "Draft a formal legal agreement template and export it as Microsoft Word (.docx)."
                        )
                    }
                )

                StudioActionRow(
                    icon = Icons.Rounded.PictureAsPdf,
                    title = if (isBn) "অফিসিয়াল চিঠি / সনদ / আবেদন → PDF (.pdf)" else "Draft Official Notice / Letter → PDF",
                    onClick = {
                        onRunCommand(
                            if (isBn) "একটি সুন্দর অফিসিয়াল প্রত্যয়নপত্র বা নোটিশ বাংলায় লিখে নির্ধারিত ফন্টে PDF ফাইল বানিয়ে দাও।"
                            else "Write a formal certificate or official notice and export it as PDF."
                        )
                    }
                )

                StudioActionRow(
                    icon = Icons.Rounded.TableChart,
                    title = if (isBn) "মাসিক হিসাব / পরীক্ষার মার্কশিট → Excel (.xlsx)" else "Expense / Marksheet Sheet → Excel",
                    onClick = {
                        onRunCommand(
                            if (isBn) "একটি সুন্দর মাসিক খরচ ও হিসাবের টেবিল বানিয়ে Microsoft Excel (.xlsx) ফাইল করে দাও।"
                            else "Create a clean monthly expense table and export it as Microsoft Excel (.xlsx)."
                        )
                    }
                )

                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (isBn) "দ্রুত অ্যাসিস্ট্যান্ট ও ফোন সুবিধা:" else "Quick Assistant & Device Shortcuts:",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary
                )

                StudioActionRow(
                    icon = Icons.Rounded.Translate,
                    title = if (isBn) "বাংলা ↔ ইংরেজি স্মার্ট অনুবাদ" else "Translate Bangla ↔ English",
                    onClick = {
                        onPrefillCommand(if (isBn) "সুন্দরভাবে ইংরেজি অনুবাদ করে দাও: " else "Translate naturally to Bengali: ")
                    }
                )

                StudioActionRow(
                    icon = Icons.Rounded.Alarm,
                    title = if (isBn) "সকাল ৭টার অ্যালার্ম সেট করো" else "Set 7:00 AM Alarm",
                    onClick = {
                        onRunCommand(if (isBn) "সকাল ৭টার জন্য একটি অ্যালার্ম সেট করে দাও।" else "Set an alarm for 7:00 AM.")
                    }
                )

                StudioActionRow(
                    icon = Icons.Rounded.Timer,
                    title = if (isBn) "৫ মিনিটের টাইমার চালু করো" else "Start a 5-Minute Timer",
                    onClick = {
                        onRunCommand(if (isBn) "৫ মিনিটের একটি টাইমার চালু করে দাও।" else "Start a 5 minute timer.")
                    }
                )

                StudioActionRow(
                    icon = Icons.Rounded.NotificationsActive,
                    title = if (isBn) "আজকের সব কল ও মেসেজ সারাংশ বলো" else "Brief Recent Calls & Messages",
                    onClick = {
                        onRunCommand(if (isBn) "আজকের সব কল ও মেসেজের সংক্ষিপ্ত বিবরণ বলো।" else "Give me a briefing of today's calls and messages.")
                    }
                )

                StudioActionRow(
                    icon = Icons.Rounded.DeleteSweep,
                    title = if (isBn) "নতুন চ্যাট শুরু করুন (চ্যাট পরিষ্কার)" else "Start Fresh Chat (Clear History)",
                    onClick = onClearChat
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isBn) "বন্ধ করুন" else "Close")
            }
        }
    )
}

@Composable
internal fun StudioActionRow(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
internal fun ExportFormatPickerDialog(
    isBn: Boolean,
    onSelectFormat: (DocumentExportFormat) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Description,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(if (isBn) "কোন ফাইলে সেভ করবেন?" else "Export Document Format")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioActionRow(
                    icon = Icons.Rounded.Description,
                    title = "Microsoft Word (.docx)",
                    onClick = { onSelectFormat(DocumentExportFormat.WORD) }
                )
                StudioActionRow(
                    icon = Icons.Rounded.TableChart,
                    title = "Microsoft Excel (.xlsx)",
                    onClick = { onSelectFormat(DocumentExportFormat.EXCEL) }
                )
                StudioActionRow(
                    icon = Icons.Rounded.PictureAsPdf,
                    title = if (isBn) "PDF ফাইল (.pdf)" else "PDF Document (.pdf)",
                    onClick = { onSelectFormat(DocumentExportFormat.PDF) }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        }
    )
}

@Composable
internal fun FullScreenImageViewerDialog(
    imagePath: String,
    isBn: Boolean,
    onSaveGallery: () -> Unit,
    onShare: () -> Unit,
    onReedit: () -> Unit,
    onDismiss: () -> Unit
) {
    val bmp by produceState<ImageBitmap?>(initialValue = null, key1 = imagePath) {
        value = withContext(Dispatchers.IO) {
            runCatching { BitmapFactory.decodeFile(imagePath)?.asImageBitmap() }.getOrNull()
        }
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = Color(0xFF060B14),
            modifier = Modifier.fillMaxSize()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isBn) "জুম করে দেখুন (ডাবল ট্যাপ রিসেট)" else "Pinch to zoom (double-tap reset)",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                    }
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onDoubleTap = {
                                    scale = 1f
                                    offset = Offset.Zero
                                }
                            )
                        }
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (scale * zoom).coerceIn(1f, 5f)
                                scale = nextScale
                                if (nextScale > 1f) {
                                    offset += pan
                                } else {
                                    offset = Offset.Zero
                                }
                            }
                        }
                ) {
                    if (bmp != null) {
                        Image(
                            bitmap = bmp!!,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    translationX = offset.x
                                    translationY = offset.y
                                }
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(onClick = onSaveGallery, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isBn) "সেভ" else "Save")
                    }
                    OutlinedButton(onClick = onShare, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isBn) "শেয়ার" else "Share")
                    }
                    OutlinedButton(onClick = onReedit, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isBn) "এডিট" else "Edit")
                    }
                }
            }
        }
    }
}
