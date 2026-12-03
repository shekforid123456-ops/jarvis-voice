package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.EventType
import com.example.ui.JarvisUiState
import com.example.voice.VoicePipeline

@Composable
fun ControlsScreen(
    uiState: JarvisUiState,
    onWakeWordChange: (Boolean) -> Unit,
    onAlwaysOnChange: (Boolean) -> Unit,
    onAskBeforeActingChange: (Boolean) -> Unit,
    onAutoFollowUpChange: (Boolean) -> Unit,
    onSpeakRepliesChange: (Boolean) -> Unit,
    onAnnounceNotificationsChange: (Boolean) -> Unit,
    onLanguageSelect: (String) -> Unit,
    onVoiceSelect: (String) -> Unit,
    onPreviewVoice: () -> Unit,
    onSpeechSpeedChange: (Float) -> Unit,
    onRunVoiceExample: (String) -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestContactsPermission: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onInstallBengaliVoice: () -> Unit,
    onSendSelfTest: (EventType) -> Unit,
    onCopyAppCheckToken: () -> Unit,
    onShareAppCheckToken: () -> Unit = {},
    onOpenFirebaseAppCheck: () -> Unit,
    onAssistantNameSave: (String) -> Unit = {},
    onUserTitleSave: (String) -> Unit = {},
    onUpdateFeedUrlSave: (String) -> Unit = {},
    onCheckAppUpdate: () -> Unit = {},
    onClearChatHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isBn = uiState.preferences.languageCode.startsWith("bn")
    val botName = uiState.preferences.effectiveAssistantName(isBn)
    val userTitle = uiState.preferences.effectiveUserTitle(isBn)

    var assistantNameDraft by remember { mutableStateOf(uiState.preferences.assistantName) }
    var userTitleDraft by remember { mutableStateOf(uiState.preferences.userTitle) }
    var updateFeedUrlDraft by remember { mutableStateOf(uiState.preferences.updateFeedUrl) }
    LaunchedEffect(uiState.preferences.assistantName) {
        assistantNameDraft = uiState.preferences.assistantName
    }
    LaunchedEffect(uiState.preferences.userTitle) {
        userTitleDraft = uiState.preferences.userTitle
    }
    LaunchedEffect(uiState.preferences.updateFeedUrl) {
        updateFeedUrlDraft = uiState.preferences.updateFeedUrl
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = if (isBn) "নিয়ন্ত্রণ ও অনুমতি" else "Controls & Permissions",
            style = MaterialTheme.typography.headlineSmall
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Badge,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = if (isBn) "পরিচয় ও সম্বোধন (নাম ও ডাক)" else "Identity & Addressing",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (isBn) {
                            "সহকারীর নাম (যে নামে ডাকলে সাড়া দেবে)"
                        } else {
                            "Assistant Name (Custom Wake Name)"
                        },
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = assistantNameDraft,
                            onValueChange = { assistantNameDraft = it.take(32) },
                            singleLine = true,
                            placeholder = {
                                Text(if (isBn) "যেমন: অ্যালিসা / মিনা / জার্ভিস" else "e.g., Friday / Luna / Jarvis")
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("input_assistant_name")
                        )
                        Button(
                            onClick = { onAssistantNameSave(assistantNameDraft) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("save_assistant_name_button")
                        ) {
                            Text(if (isBn) "সেভ" else "Save")
                        }
                    }
                    val botPresets = if (isBn) {
                        listOf("" to "জার্ভিস (ডিফল্ট)", "অ্যালিসা" to "অ্যালিসা", "মিনা" to "মিনা", "রকি" to "রকি", "Friday" to "Friday")
                    } else {
                        listOf("" to "Jarvis (Default)", "Friday" to "Friday", "Luna" to "Luna", "Nova" to "Nova")
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        botPresets.forEach { (presetValue, label) ->
                            val isSelected = uiState.preferences.assistantName.equals(presetValue, ignoreCase = true)
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    assistantNameDraft = presetValue
                                    onAssistantNameSave(presetValue)
                                },
                                label = { Text(label) }
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (isBn) {
                            "আপনাকে কী বলে ডাকবে? (এখন: \"$userTitle\")"
                        } else {
                            "How should $botName address you? (Now: \"$userTitle\")"
                        },
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = userTitleDraft,
                            onValueChange = { userTitleDraft = it.take(32) },
                            singleLine = true,
                            placeholder = {
                                Text(if (isBn) "যেমন: বস / ভাই / স্যার / আপনার নাম" else "e.g., Boss / Sir / Friend")
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("input_user_title")
                        )
                        Button(
                            onClick = { onUserTitleSave(userTitleDraft) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("save_user_title_button")
                        ) {
                            Text(if (isBn) "সেভ" else "Save")
                        }
                    }
                    val titlePresets = if (isBn) {
                        listOf("" to "বস (ডিফল্ট)", "ভাই" to "ভাই", "স্যার" to "স্যার", "ম্যাম" to "ম্যাম", "বন্ধু" to "বন্ধু")
                    } else {
                        listOf("" to "Boss (Default)", "Sir" to "Sir", "Ma'am" to "Ma'am", "Friend" to "Friend")
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        titlePresets.forEach { (presetValue, label) ->
                            val isSelected = uiState.preferences.userTitle.equals(presetValue, ignoreCase = true)
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    userTitleDraft = presetValue
                                    onUserTitleSave(presetValue)
                                },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (isBn) "আচরণ ও নিরাপত্তা" else "Assistant Behavior",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                SettingSwitchRow(
                    title = if (isBn) "\"$botName\" বললেই সক্রিয় হবে" else "\"$botName\" Wake-Word Mode",
                    subtitle = if (isBn) {
                        "আপনি \"$botName\" বললেই কথা শুরু করবে এবং থামতে না বলা পর্যন্ত কথা চালিয়ে যাবে।"
                    } else {
                        "Starts continuous voice conversation when you say \"$botName\" until you tell it to stop."
                    },
                    checked = uiState.preferences.wakeWordEnabled,
                    onCheckedChange = onWakeWordChange,
                    testTag = "switch_wake_word"
                )

                SettingSwitchRow(
                    title = if (isBn) "ফোন লক থাকলেও শুনবে" else "Listen When Phone Is Locked",
                    subtitle = if (isBn) {
                        "চালু থাকলে অ্যাপ বন্ধ বা স্ক্রিন লক থাকলেও ব্যাকগ্রাউন্ড সার্ভিসের মাধ্যমে \"$botName\" শুনবে ও উত্তর দেবে।"
                    } else {
                        "Runs a foreground microphone service so $botName still hears and replies while screen is locked."
                    },
                    checked = uiState.preferences.alwaysOnBackground,
                    onCheckedChange = onAlwaysOnChange,
                    testTag = "switch_always_on_lockscreen"
                )

                SettingSwitchRow(
                    title = if (isBn) "কাজ করার আগে অনুমতি নিন" else "Ask Before Acting",
                    subtitle = if (isBn) {
                        "চালু থাকলে $botName নিজে থেকে কোনো মেসেজ পড়বে না বা কাজ করবে না—আগে আপনার অনুমতি নেবে।"
                    } else {
                        "$botName always asks confirmation before reading messages or running actions."
                    },
                    checked = uiState.preferences.askBeforeActing,
                    onCheckedChange = onAskBeforeActingChange,
                    testTag = "switch_ask_before_acting"
                )

                SettingSwitchRow(
                    title = if (isBn) "প্রশ্নের পর স্বয়ংক্রিয় মাইক" else "Auto Follow-up Mic",
                    subtitle = if (isBn) {
                        "ভয়েস কথোপকথনে প্রতিটি উত্তরের পর স্বয়ংক্রিয়ভাবে আপনার পরবর্তী কথা শোনার জন্য মাইক চালু থাকবে।"
                    } else {
                        "Automatically keeps listening for your next reply during active voice conversation."
                    },
                    checked = uiState.preferences.autoFollowUpMic,
                    onCheckedChange = onAutoFollowUpChange,
                    testTag = "switch_auto_follow_up"
                )

                SettingSwitchRow(
                    title = if (isBn) "ভয়েস সেশনে মুখে উত্তর শোনানো" else "Speak Replies in Voice Chat",
                    subtitle = if (isBn) {
                        "শুধু \"$botName\" বলে বা মাইকে কথা বললে মুখে উত্তর শোনাবে; টাইপ করলে শুধু লেখা আসবে।"
                    } else {
                        "Speaks aloud during voice conversations; typed questions always show text only."
                    },
                    checked = uiState.preferences.speakReplies,
                    onCheckedChange = onSpeakRepliesChange,
                    testTag = "switch_speak_replies"
                )

                SettingSwitchRow(
                    title = if (isBn) "ফোন কল ও মেসেজ ভয়েস অ্যালার্ট" else "Notification Mode Voice Alerts",
                    subtitle = if (isBn) {
                        "শুধু ফোন কল এবং WhatsApp, Messenger ও imo মেসেজ আসলে জার্ভিস মুখে জানিয়ে দেবে।"
                    } else {
                        "Announces Phone Calls and WhatsApp, Messenger & imo messages."
                    },
                    checked = uiState.preferences.announceNotifications,
                    onCheckedChange = onAnnounceNotificationsChange,
                    testTag = "switch_announce_notifications"
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (isBn) "ভাষা নির্বাচন" else "Voice & Reply Language",
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = uiState.preferences.languageCode == "bn-BD",
                            onClick = { onLanguageSelect("bn-BD") },
                            label = { Text("বাংলা (bn-BD)") },
                            modifier = Modifier.testTag("lang_chip_bn")
                        )
                        FilterChip(
                            selected = uiState.preferences.languageCode == "en-US",
                            onClick = { onLanguageSelect("en-US") },
                            label = { Text("English (en-US)") },
                            modifier = Modifier.testTag("lang_chip_en")
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isBn) "${botName}-এর কণ্ঠ (ছেলে / মেয়ে)" else "$botName Voice (Male / Female)",
                            style = MaterialTheme.typography.bodyLarge
                        )
                        OutlinedButton(
                            onClick = onPreviewVoice,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("preview_voice_button")
                        ) {
                            Text(
                                text = if (isBn) "কণ্ঠ শুনুন" else "Test Voice",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                    val isFemaleSelected = VoicePipeline.isFemaleVoice(uiState.preferences.voiceName)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !isFemaleSelected,
                            onClick = {
                                if (isFemaleSelected) onVoiceSelect("Charon") else onPreviewVoice()
                            },
                            label = { Text(if (isBn) "ছেলের কণ্ঠ (Male)" else "Male Voice") },
                            modifier = Modifier.testTag("voice_gender_male")
                        )
                        FilterChip(
                            selected = isFemaleSelected,
                            onClick = {
                                if (!isFemaleSelected) onVoiceSelect("Aoede") else onPreviewVoice()
                            },
                            label = { Text(if (isBn) "মেয়ের কণ্ঠ (Female)" else "Female Voice") },
                            modifier = Modifier.testTag("voice_gender_female")
                        )
                    }
                    val maleVoices = listOf(
                        "Charon" to (if (isBn) "স্বাভাবিক ছেলে (Charon)" else "Charon (Clear Male)"),
                        "Puck" to (if (isBn) "তরুণ ও প্রাণবন্ত (Puck)" else "Puck (Warm Young Male)"),
                        "Orus" to (if (isBn) "গম্ভীর ছেলে (Orus)" else "Orus (Deep Male)")
                    )
                    val femaleVoices = listOf(
                        "Aoede" to (if (isBn) "মিষ্টি ও স্বাভাবিক মেয়ে (Aoede)" else "Aoede (Natural Female)"),
                        "Kore" to (if (isBn) "স্পষ্ট ও দৃঢ় মেয়ে (Kore)" else "Kore (Clear Female)"),
                        "Leda" to (if (isBn) "কোমল তরুণী মেয়ে (Leda)" else "Leda (Youthful Female)")
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        maleVoices.forEach { (id, label) ->
                            FilterChip(
                                selected = uiState.preferences.voiceName == id,
                                onClick = { onVoiceSelect(id) },
                                label = { Text(label) },
                                modifier = Modifier.testTag("voice_chip_${id.lowercase()}")
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        femaleVoices.forEach { (id, label) ->
                            FilterChip(
                                selected = uiState.preferences.voiceName == id,
                                onClick = { onVoiceSelect(id) },
                                label = { Text(label) },
                                modifier = Modifier.testTag("voice_chip_${id.lowercase()}")
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (isBn) "কথা বলার গতি (Speech Speed)" else "Speech Speed",
                        style = MaterialTheme.typography.bodyLarge
                    )
                    val speeds = listOf(
                        0.85f to (if (isBn) "ধীর" else "Slow"),
                        1.0f to (if (isBn) "স্বাভাবিক" else "Normal"),
                        1.18f to (if (isBn) "দ্রুত" else "Fast")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        speeds.forEach { (rate, label) ->
                            val selected = kotlin.math.abs(uiState.preferences.speechSpeed - rate) < 0.05f
                            FilterChip(
                                selected = selected,
                                onClick = { onSpeechSpeedChange(rate) },
                                label = { Text(label) },
                                modifier = Modifier.testTag("speech_speed_${rate}")
                            )
                        }
                    }
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (isBn) "সিস্টেম অনুমতিসমূহ" else "Device Permissions",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                PermissionStatusRow(
                    icon = Icons.Rounded.NotificationsActive,
                    title = if (isBn) "Notification Access (ফোন কল ও মেসেজ)" else "Notification Access (Calls & Chats)",
                    granted = uiState.isNotificationAccessEnabled,
                    actionLabel = if (isBn) "সেটিংস" else "Settings",
                    onAction = onOpenNotificationSettings,
                    testTag = "perm_notif_button"
                )

                PermissionStatusRow(
                    icon = Icons.Rounded.Mic,
                    title = if (isBn) "মাইক্রোফোন (ভয়েস কমান্ড)" else "Microphone (Voice Input)",
                    granted = uiState.hasMicPermission,
                    actionLabel = if (isBn) "অনুমতি দিন" else "Grant",
                    onAction = onRequestMicPermission,
                    testTag = "perm_mic_button"
                )

                PermissionStatusRow(
                    icon = Icons.Rounded.Contacts,
                    title = if (isBn) "কন্টাক্টস (নামের মাধ্যমে কল)" else "Contacts (Call by Name)",
                    granted = uiState.hasContactsPermission,
                    actionLabel = if (isBn) "অনুমতি দিন" else "Grant",
                    onAction = onRequestContactsPermission,
                    testTag = "perm_contacts_button"
                )

                PermissionStatusRow(
                    icon = Icons.Rounded.Mic,
                    title = if (isBn) "বাংলা ও ইংরেজি AI ভয়েস" else "Jarvis Neural & Offline TTS Voice",
                    granted = uiState.isBengaliVoiceReady,
                    actionLabel = if (isBn) "ডাউনলোড" else "Install",
                    onAction = onInstallBengaliVoice,
                    testTag = "perm_bn_tts_button"
                )
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BugReport,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = if (isBn) "লিসেনার ডায়াগনস্টিক টেস্ট" else "Listener Self-Test",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Text(
                    text = if (isBn) {
                        "Notification Access চালু করার পর ফোনে একটি টেস্ট কল বা টেস্ট মেসেজ নোটিফিকেশন পাঠিয়ে পরীক্ষা করুন।"
                    } else {
                        "Post a local diagnostic notification to verify Call & Social chat capture."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onSendSelfTest(EventType.CALL) },
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("test_call_alert_button")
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
                            .testTag("test_sms_alert_button")
                    ) {
                        Icon(Icons.Rounded.Sms, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isBn) "টেস্ট মেসেজ" else "Test Chat")
                    }
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = if (isBn) "$botName কী কী করতে পারে? (ট্যাপ করে চালান)" else "Try $botName Commands",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Text(
                    text = if (isBn) {
                        "ছবি বিশ্লেষণ, অ্যালার্ম, টাইমার, ক্যালেন্ডার, ওয়াইফাই সেটিংস বা ভয়েস উত্তর—যেকোনো একটিতে ট্যাপ করে দেখুন:"
                    } else {
                        "Tap any smart voice command below to run it right now:"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val examples = if (isBn) {
                    listOf(
                        "আজকের আপডেট",
                        "সকাল ৬টায় অ্যালার্ম দাও",
                        "৫ মিনিটের টাইমার দাও",
                        "ওয়াইফাই সেটিংস খোলো",
                        "আজকের ক্যালেন্ডারে মিটিং যোগ করো",
                        "ভলিউম বাড়াও"
                    )
                } else {
                    listOf(
                        "Daily briefing",
                        "Set alarm for 6 AM",
                        "Set 5 minute timer",
                        "Open Wi-Fi settings",
                        "Add calendar meeting",
                        "Volume up"
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    examples.forEachIndexed { idx, cmd ->
                        AssistChip(
                            onClick = { onRunVoiceExample(cmd) },
                            label = { Text(cmd) },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("voice_example_chip_$idx")
                        )
                    }
                }
            }
        }

        val debugToken = uiState.appCheckDebugToken
        if (!debugToken.isNullOrBlank()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Security,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (isBn) "Firebase App Check ডিবাগ টোকেন" else "Firebase App Check Debug Token",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Text(
                        text = if (isBn) {
                            "অন্য কারো ফোনে ইনস্টল করলে ওই ফোনে আপনার জিমেইল লগইন করার দরকার নেই। সেই ফোন থেকে \"টোকেন শেয়ার\" চেপে আপনার নিজের ফোনে পাঠান, তারপর আপনার নিজের ফোনের Firebase Console > App Check > Manage debug tokens-এ যোগ করলেই চলবে:"
                        } else {
                            "If installing on someone else's phone, you don't need your Gmail signed in there. Tap Share Token to send this code to your own phone, then add it under Firebase Console > App Check > Manage debug tokens:"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SelectionContainer {
                        Text(
                            text = debugToken,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onCopyAppCheckToken,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("controls_copy_appcheck_token")
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isBn) "কপি" else "Copy")
                        }
                        OutlinedButton(
                            onClick = onShareAppCheckToken,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("controls_share_appcheck_token")
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isBn) "টোকেন শেয়ার" else "Share")
                        }
                    }
                    OutlinedButton(
                        onClick = onOpenFirebaseAppCheck,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("controls_open_firebase_appcheck")
                    ) {
                        Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isBn) "আপনার নিজের ফোনে Firebase খুলুন" else "Open Firebase Console")
                    }
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SystemUpdate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = if (isBn) "অ্যাপ আপডেট ও লিংক (Auto Update)" else "App Update & Download Link",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (uiState.installedVersionLabel.isNotBlank()) {
                    Text(
                        text = if (isBn) {
                            "বর্তমান ভার্সন: ${uiState.installedVersionLabel}"
                        } else {
                            "Current Version: ${uiState.installedVersionLabel}"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                val defaultFeedUrl = stringResource(R.string.default_update_feed_url)
                Text(
                    text = if (isBn) {
                        if (defaultFeedUrl.isNotBlank() && uiState.preferences.updateFeedUrl.isBlank()) {
                            "ডিফল্ট আপডেট লিংক আগে থেকেই সেট করা আছে ($defaultFeedUrl)। প্রতিবার নতুন আপডেট ছাড়লে পুরান ফোনে স্বয়ংক্রিয়ভাবে পপ-আপ ও ডাউনলোড লিংক আসবে।"
                        } else {
                            "এখানে আপনার GitHub রেপো লিংক অথবা update.json লিংক সেভ করলে, প্রতিবার নতুন আপডেট ছাড়লে পুরান ফোনে স্বয়ংক্রিয়ভাবে পপ-আপ ও ডাউনলোড লিংক আসবে।"
                        }
                    } else {
                        if (defaultFeedUrl.isNotBlank() && uiState.preferences.updateFeedUrl.isBlank()) {
                            "Built-in update source active ($defaultFeedUrl). Older phones automatically show an update popup with the download link when a new build is released."
                        } else {
                            "Save your GitHub repository URL or an update.json feed. Older phones will automatically show an update popup with the direct download link."
                        }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = updateFeedUrlDraft,
                        onValueChange = { updateFeedUrlDraft = it },
                        singleLine = true,
                        placeholder = {
                            Text(
                                defaultFeedUrl.ifBlank {
                                    if (isBn) "https://github.com/owner/repo" else "GitHub repo or update.json URL"
                                }
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("input_update_feed_url")
                    )
                    Button(
                        onClick = { onUpdateFeedUrlSave(updateFeedUrlDraft) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("save_update_feed_url_button")
                    ) {
                        Text(if (isBn) "সেভ" else "Save")
                    }
                }
                OutlinedButton(
                    onClick = onCheckAppUpdate,
                    enabled = !uiState.isCheckingAppUpdate,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("check_app_update_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = when {
                            uiState.isCheckingAppUpdate && isBn -> "আপডেট চেক করা হচ্ছে..."
                            uiState.isCheckingAppUpdate -> "Checking for updates..."
                            isBn -> "এখনই আপডেট চেক করুন"
                            else -> "Check for Update Now"
                        }
                    )
                }
            }
        }

        Button(
            onClick = onClearChatHistory,
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("clear_chat_history_button")
        ) {
            Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (isBn) "কথোপকথনের ইতিহাস মুছুন" else "Clear Chat Transcript")
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun PermissionStatusRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary
        )
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        if (granted) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = "Granted",
                tint = MaterialTheme.colorScheme.secondary
            )
        } else {
            OutlinedButton(
                onClick = onAction,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag(testTag)
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(actionLabel)
            }
        }
    }
}
