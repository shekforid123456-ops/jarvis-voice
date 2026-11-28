package com.example.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.MarkEmailUnread
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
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
                        onEnableListener = { viewModel.openNotificationListenerSettings() },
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
                        onDeleteEvent = { viewModel.deleteInboxEvent(it) },
                        onMarkAllRead = { viewModel.markAllInboxRead() },
                        onClearAll = { viewModel.clearAllInbox() },
                        onEnableListener = { viewModel.openNotificationListenerSettings() },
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
                        onRequestMicPermission = {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        onRequestContactsPermission = {
                            contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                        },
                        onOpenNotificationSettings = { viewModel.openNotificationListenerSettings() },
                        onInstallBengaliVoice = { viewModel.openTtsVoiceInstaller() },
                        onSendSelfTest = handleSelfTest,
                        onClearChatHistory = { viewModel.clearChatHistory() },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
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
