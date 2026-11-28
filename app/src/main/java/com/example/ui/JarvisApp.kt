package com.example.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.MarkEmailUnread
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Surface
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.data.local.EventType
import com.example.ui.screens.ControlsScreen
import com.example.ui.screens.InboxBriefingScreen
import com.example.ui.screens.JarvisConsoleScreen
import com.example.ui.screens.MemoryLearningScreen

enum class JarvisTab {
    CONSOLE,
    INBOX,
    MEMORY,
    CONTROLS
}

@Composable
fun JarvisApp(
    viewModel: JarvisViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var currentTab by rememberSaveable { mutableStateOf(JarvisTab.CONSOLE) }
    val snackbarHostState = remember { SnackbarHostState() }
    val uiScope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    if (currentTab != JarvisTab.CONSOLE) {
        BackHandler { currentTab = JarvisTab.CONSOLE }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.setAppInForeground(true)
                Lifecycle.Event.ON_PAUSE -> viewModel.setAppInForeground(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var pendingWakeEnable by remember { mutableStateOf(false) }
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshSystemStates()
        if (granted) {
            if (pendingWakeEnable) {
                pendingWakeEnable = false
                viewModel.setWakeWordEnabled(true)
            } else {
                viewModel.startVoiceListening()
            }
        } else {
            pendingWakeEnable = false
        }
    }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshSystemStates()
    }

    var pendingSelfTestType by remember { mutableStateOf<EventType?>(null) }
    val postNotifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pendingType = pendingSelfTestType
        pendingSelfTestType = null
        if (granted && pendingType != null) {
            viewModel.sendDiagnosticSelfTest(pendingType)
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.attachImageUri(uri.toString())
        }
    }

    LaunchedEffect(uiState.errorMessage) {
        val err = uiState.errorMessage
        if (!err.isNullOrBlank()) {
            snackbarHostState.showSnackbar(err)
            viewModel.dismissError()
        }
    }

    val handleOrbClick = {
        when (uiState.assistantStatus) {
            AssistantStatus.THINKING -> Unit
            AssistantStatus.LISTENING -> viewModel.stopVoiceListening()
            AssistantStatus.SPEAKING -> viewModel.stopSpeaking()
            else -> {
                if (uiState.hasMicPermission) {
                    viewModel.startVoiceListening()
                } else {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }
    }

    val handleWakeWordChange: (Boolean) -> Unit = { enable ->
        if (enable && !uiState.hasMicPermission) {
            pendingWakeEnable = true
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            viewModel.setWakeWordEnabled(enable)
        }
    }

    val handleSelfTest: (EventType) -> Unit = { type ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pendingSelfTestType = type
            postNotifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.sendDiagnosticSelfTest(type)
        }
    }

    val isBn = uiState.preferences.languageCode.startsWith("bn")
    var showNotificationGuide by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.isNotificationAccessEnabled) {
        if (uiState.isNotificationAccessEnabled) {
            showNotificationGuide = false
        }
    }

    val handleOpenNotificationAccess = {
        if (!uiState.isNotificationAccessEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            showNotificationGuide = true
        } else {
            viewModel.openNotificationListenerSettings()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 700.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.navigationBarsPadding()
                    ) {
                        JarvisTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = currentTab == tab,
                                onClick = { currentTab = tab },
                                icon = { TabIcon(tab = tab, unreadCount = uiState.unreadCount) },
                                label = { Text(tabLabel(tab, isBn)) },
                                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        JarvisTab.entries.forEach { tab ->
                            NavigationRailItem(
                                selected = currentTab == tab,
                                onClick = { currentTab = tab },
                                icon = { TabIcon(tab = tab, unreadCount = uiState.unreadCount) },
                                label = { Text(tabLabel(tab, isBn)) },
                                modifier = Modifier.testTag("rail_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }

                when (currentTab) {
                    JarvisTab.CONSOLE -> JarvisConsoleScreen(
                        uiState = uiState,
                        onOrbClick = handleOrbClick,
                        onSendText = { viewModel.submitUserInput(it) },
                        onConfirmPending = { viewModel.confirmPendingAction() },
                        onCancelPending = { viewModel.cancelPendingAction() },
                        onStopSpeaking = { viewModel.stopSpeaking() },
                        onEnableListener = handleOpenNotificationAccess,
                        onToggleLanguage = {
                            val next = if (isBn) "en-US" else "bn-BD"
                            viewModel.setLanguageCode(next)
                        },
                        onToggleWakeWord = {
                            handleWakeWordChange(!uiState.preferences.wakeWordEnabled)
                        },
                        onRequestMicPermission = {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        onImproveReply = { viewModel.startCorrectionForReply(it) },
                        onReplayMessage = { viewModel.speakMessageReplay(it) },
                        onCopyMessage = { text ->
                            viewModel.copyTextToClipboard(text)
                            uiScope.launch {
                                snackbarHostState.showSnackbar(
                                    if (isBn) "বস, লেখাটি কপি করা হয়েছে।" else "Copied to clipboard."
                                )
                            }
                        },
                        onPickPhotoClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onClearAttachment = { viewModel.clearAttachedImage() },
                        onConsumePrefill = { viewModel.consumePrefillDraft() },
                        modifier = Modifier.fillMaxSize()
                    )

                    JarvisTab.INBOX -> InboxBriefingScreen(
                        uiState = uiState,
                        onAskBriefing = {
                            currentTab = JarvisTab.CONSOLE
                            viewModel.requestBriefingNow()
                        },
                        onReadAloud = { event ->
                            currentTab = JarvisTab.CONSOLE
                            viewModel.readSpecificEventNow(event)
                        },
                        onQuickReply = { event ->
                            viewModel.prefillReplyForEvent(event)
                            currentTab = JarvisTab.CONSOLE
                        },
                        onDeleteEvent = { viewModel.deleteInboxEvent(it) },
                        onMarkAllRead = { viewModel.markAllInboxRead() },
                        onClearAll = { viewModel.clearAllInbox() },
                        onEnableListener = handleOpenNotificationAccess,
                        modifier = Modifier.fillMaxSize()
                    )

                    JarvisTab.MEMORY -> MemoryLearningScreen(
                        uiState = uiState,
                        onAddMemory = { category, content ->
                            viewModel.addManualMemory(category, content)
                        },
                        onForgetMemory = { viewModel.forgetMemory(it) },
                        onClearAllMemories = { viewModel.clearAllMemories() },
                        modifier = Modifier.fillMaxSize()
                    )

                    JarvisTab.CONTROLS -> ControlsScreen(
                        uiState = uiState,
                        onWakeWordChange = handleWakeWordChange,
                        onAlwaysOnChange = { enable ->
                            if (enable && !uiState.hasMicPermission) {
                                pendingWakeEnable = true
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else {
                                viewModel.setAlwaysOnBackground(enable)
                            }
                        },
                        onAskBeforeActingChange = { viewModel.setAskBeforeActing(it) },
                        onAutoFollowUpChange = { viewModel.setAutoFollowUpMic(it) },
                        onSpeakRepliesChange = { viewModel.setSpeakReplies(it) },
                        onLanguageSelect = { viewModel.setLanguageCode(it) },
                        onVoiceSelect = { viewModel.setVoiceName(it) },
                        onSpeechSpeedChange = { viewModel.setSpeechSpeed(it) },
                        onRunVoiceExample = { exampleCmd ->
                            currentTab = JarvisTab.CONSOLE
                            viewModel.submitUserInput(exampleCmd)
                        },
                        onRequestMicPermission = {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        onRequestContactsPermission = {
                            contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                        },
                        onOpenNotificationSettings = handleOpenNotificationAccess,
                        onInstallBengaliVoice = { viewModel.openTtsVoiceInstaller() },
                        onSendSelfTest = handleSelfTest,
                        onCopyAppCheckToken = {
                            if (viewModel.copyAppCheckDebugToken()) {
                                uiScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (isBn) "বস, App Check ডিবাগ টোকেন কপি হয়েছে।" else "App Check debug token copied."
                                    )
                                }
                            }
                        },
                        onOpenFirebaseAppCheck = { viewModel.openFirebaseAppCheckConsole() },
                        onClearChatHistory = { viewModel.clearChatHistory() },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }

    if (showNotificationGuide) {
        NotificationAccessGuideDialog(
            isBn = isBn,
            onOpenAppInfo = { viewModel.openAppInfoSettings() },
            onOpenNotificationSettings = {
                showNotificationGuide = false
                viewModel.openNotificationListenerSettings()
            },
            onDismiss = { showNotificationGuide = false }
        )
    }

    if (uiState.showAppCheckHelpDialog) {
        AppCheckSetupDialog(
            isBn = isBn,
            debugToken = uiState.appCheckDebugToken,
            projectId = uiState.firebaseProjectId,
            onCopyToken = {
                if (viewModel.copyAppCheckDebugToken()) {
                    uiScope.launch {
                        snackbarHostState.showSnackbar(
                            if (isBn) "বস, ডিবাগ টোকেন কপি হয়েছে।" else "Debug token copied."
                        )
                    }
                }
            },
            onOpenConsole = { viewModel.openFirebaseAppCheckConsole() },
            onDismiss = { viewModel.dismissAppCheckHelpDialog() }
        )
    }
}

@Composable
private fun AppCheckSetupDialog(
    isBn: Boolean,
    debugToken: String?,
    projectId: String,
    onCopyToken: () -> Unit,
    onOpenConsole: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Security,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = if (isBn) "Firebase App Check টোকেন যোগ করুন" else "Authorize Device in Firebase App Check"
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isBn) {
                        "ফোনে সরাসরি APK ইনস্টল করায় Firebase নিরাপত্তার কারণে আপনার ফোনের ডিবাগ টোকেনটি একবার অনুমতি দিতে হবে:"
                    } else {
                        "Because this APK was installed outside Google Play, add this device's App Check debug token once in Firebase Console:"
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                if (!debugToken.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SelectionContainer {
                            Text(
                                text = debugToken,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
                val projectLabel = projectId.ifBlank { "Firebase" }
                Text(
                    text = if (isBn) {
                        "১. নিচের \"টোকেন কপি করুন\" চাপুন।\n২. \"Firebase App Check খুলুন\" দিয়ে $projectLabel প্রজেক্টে যান → Jarvis Voice অ্যাপের ডানদিকে ⋮ (৩ ডট) → Manage debug tokens → Add debug token-এ পেস্ট করে Save দিন।"
                    } else {
                        "1. Tap \"Copy Token\".\n2. Open Firebase App Check ($projectLabel) → tap ⋮ on Jarvis Voice → Manage debug tokens → Add debug token → paste and Save."
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!debugToken.isNullOrBlank()) {
                        Button(
                            onClick = onCopyToken,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dialog_copy_appcheck_token")
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isBn) "১. টোকেন কপি করুন" else "1. Copy Debug Token")
                        }
                    }
                    OutlinedButton(
                        onClick = onOpenConsole,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dialog_open_firebase_appcheck")
                    ) {
                        Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isBn) "২. Firebase App Check খুলুন" else "2. Open Firebase App Check")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isBn) "ঠিক আছে" else "Done")
            }
        }
    )
}

@Composable
private fun NotificationAccessGuideDialog(
    isBn: Boolean,
    onOpenAppInfo: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.NotificationsActive,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = if (isBn) "নোটিফিকেশন অ্যাক্সেস অন করার নিয়ম" else "Unlock Notification Access"
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isBn) {
                        "ফোনে APK আলাদাভাবে ইনস্টল করলে Android নিরাপত্তার কারণে \"Restricted setting\" দেখিয়ে সুইচ বন্ধ রাখে। অন করতে এই ২টি ধাপ অনুসরণ করুন:"
                    } else {
                        "Android shows \"Restricted setting\" for sideloaded APKs until you unlock restricted settings:"
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = if (isBn) {
                        "১. নিচের \"App Info খুলুন\" বাটনে যান → উপরের ডানদিকে ⋮ (৩-ডট মেনু) অথবা পেজের একদম নিচে গিয়ে \"Allow restricted settings\" চালু করুন।"
                    } else {
                        "1. Tap \"Open App Info\" → tap ⋮ (top-right) or scroll down and allow \"Restricted settings\"."
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = if (isBn) {
                        "২. তারপর \"Notification Access খুলুন\"-এ গিয়ে Jarvis Voice সুইচটি চালু করুন। (যদি ৩-ডট মেনুতে অপশন না পান, আগে Notification Access-এ ঢুকে একবার Jarvis Voice সুইচে ট্যাপ করে ফিরে এসে App Info দেখুন।)"
                    } else {
                        "2. Return and tap \"Open Notification Access\" to turn Jarvis Voice ON. (If \"Allow restricted settings\" isn't visible yet, tap the disabled switch once first, then reopen App Info.)"
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onOpenAppInfo,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("guide_open_app_info_button")
                    ) {
                        Text(if (isBn) "১. App Info খুলুন (Restricted settings)" else "1. Open App Info")
                    }
                    OutlinedButton(
                        onClick = onOpenNotificationSettings,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("guide_open_notif_access_button")
                    ) {
                        Text(if (isBn) "২. Notification Access খুলুন" else "2. Open Notification Access")
                    }
                }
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
private fun TabIcon(tab: JarvisTab, unreadCount: Int) {
    when (tab) {
        JarvisTab.CONSOLE -> Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
        JarvisTab.INBOX -> {
            if (unreadCount > 0) {
                BadgedBox(badge = { Badge { Text(unreadCount.toString()) } }) {
                    Icon(Icons.Rounded.MarkEmailUnread, contentDescription = null)
                }
            } else {
                Icon(Icons.Rounded.MarkEmailUnread, contentDescription = null)
            }
        }
        JarvisTab.MEMORY -> Icon(Icons.Rounded.Psychology, contentDescription = null)
        JarvisTab.CONTROLS -> Icon(Icons.Rounded.Tune, contentDescription = null)
    }
}

@Composable
private fun tabLabel(tab: JarvisTab, isBn: Boolean): String {
    return when (tab) {
        JarvisTab.CONSOLE -> if (isBn) "জার্ভিস" else stringResource(R.string.nav_jarvis)
        JarvisTab.INBOX -> if (isBn) "কল ও SMS" else stringResource(R.string.nav_inbox)
        JarvisTab.MEMORY -> if (isBn) "স্মৃতি" else stringResource(R.string.nav_memory)
        JarvisTab.CONTROLS -> if (isBn) "নিয়ন্ত্রণ" else stringResource(R.string.nav_settings)
    }
}
