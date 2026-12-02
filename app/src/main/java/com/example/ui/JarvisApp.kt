package com.example.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.MarkEmailUnread
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MarkEmailUnread
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.actions.ExportedDocumentResult
import com.example.data.local.EventType
import com.example.ui.screens.ControlsScreen
import com.example.ui.screens.InboxBriefingScreen
import com.example.ui.screens.JarvisConsoleScreen
import com.example.ui.screens.MemoryLearningScreen
import com.example.ui.screens.QuickControlsSheetDialog
import kotlinx.coroutines.launch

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

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.attachDocumentUri(uri.toString())
        }
    }

    LaunchedEffect(uiState.errorMessage) {
        val err = uiState.errorMessage
        if (!err.isNullOrBlank()) {
            snackbarHostState.showSnackbar(err)
            viewModel.dismissError()
        }
    }

    LaunchedEffect(uiState.toastMessage) {
        val toast = uiState.toastMessage
        if (!toast.isNullOrBlank()) {
            snackbarHostState.showSnackbar(toast)
            viewModel.dismissToast()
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
    var showSystemMenu by rememberSaveable { mutableStateOf(false) }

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
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        shape = RoundedCornerShape(14.dp),
                        containerColor = MaterialTheme.colorScheme.inverseSurface,
                        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                        actionColor = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        JarvisTab.entries.forEach { tab ->
                            val isSelected = currentTab == tab
                            NavigationRailItem(
                                selected = isSelected,
                                onClick = { currentTab = tab },
                                icon = { TabIcon(tab = tab, selected = isSelected, unreadCount = uiState.unreadCount) },
                                label = { Text(tabLabel(tab, isBn)) },
                                modifier = Modifier.testTag("rail_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f).fillMaxSize()) {
                    if (!useNavRail && currentTab != JarvisTab.CONSOLE) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                            shape = RoundedCornerShape(18.dp),
                            shadowElevation = 1.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                IconButton(
                                    onClick = { currentTab = JarvisTab.CONSOLE },
                                    modifier = Modifier
                                        .size(38.dp)
                                        .minimumInteractiveComponentSize()
                                        .testTag("back_to_jarvis_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = if (isBn) "জার্ভিসে ফিরুন" else "Back to Jarvis",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Text(
                                    text = tabLabel(currentTab, isBn),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(50))
                                        .clickable { showSystemMenu = true }
                                        .testTag("open_system_menu_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.GridView,
                                            contentDescription = if (isBn) "মেনু" else "Menu",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = if (isBn) "মেনু" else "Menu",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        if (uiState.unreadCount > 0) {
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.primary)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Crossfade(
                        targetState = currentTab,
                        animationSpec = tween(durationMillis = 190),
                        label = "tab_crossfade",
                        modifier = Modifier.weight(1f).fillMaxSize()
                    ) { activeTab ->
                    when (activeTab) {
                    JarvisTab.CONSOLE -> JarvisConsoleScreen(
                        uiState = uiState,
                        onOrbClick = handleOrbClick,
                        onSendText = { viewModel.submitUserInput(it) },
                        onConfirmPending = { viewModel.confirmPendingAction() },
                        onCancelPending = { viewModel.cancelPendingAction() },
                        onStopSpeaking = { viewModel.stopSpeaking() },
                        onEndVoiceConversation = { viewModel.endVoiceConversation() },
                        onEnableListener = handleOpenNotificationAccess,
                        onToggleLanguage = {
                            val next = if (isBn) "en-US" else "bn-BD"
                            viewModel.setLanguageCode(next)
                        },
                        onToggleWakeWord = {
                            handleWakeWordChange(!uiState.preferences.wakeWordEnabled)
                        },
                        onToggleVoiceGender = { viewModel.toggleVoiceGenderQuick() },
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
                        onExportMessage = { format, text, imagePath ->
                            viewModel.exportMessageAs(format, text, imagePath)
                        },
                        onSaveImageToGallery = { viewModel.saveEditedImageToGallery(it) },
                        onShareDocumentImage = { imagePath ->
                            val shared = viewModel.shareDocumentImage(imagePath)
                            if (!shared) {
                                uiScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (isBn) "ছবিটি শেয়ার করা যায়নি।" else "Could not share image."
                                    )
                                }
                            }
                        },
                        onReattachForEdit = { viewModel.reattachImageForMoreEdits(it) },
                        onPickPhotoClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onPickFileClick = {
                            filePickerLauncher.launch(
                                arrayOf(
                                    "application/pdf",
                                    "image/*",
                                    "text/*",
                                    "application/msword",
                                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                    "application/vnd.ms-excel",
                                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                    "*/*"
                                )
                            )
                        },
                        onConvertAttachment = { format ->
                            viewModel.convertPendingAttachmentTo(format)
                        },
                        onClearAttachment = { viewModel.clearAttachedImage() },
                        onConsumePrefill = { viewModel.consumePrefillDraft() },
                        onClearChat = { viewModel.clearChatHistory() },
                        onOpenSystemMenu = { showSystemMenu = true },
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
                        onAnnounceNotificationsChange = { viewModel.setAnnounceNotifications(it) },
                        onSendSelfTest = handleSelfTest,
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
                        onAnnounceNotificationsChange = { viewModel.setAnnounceNotifications(it) },
                        onLanguageSelect = { viewModel.setLanguageCode(it) },
                        onVoiceSelect = { viewModel.setVoiceName(it) },
                        onPreviewVoice = { viewModel.previewCurrentVoice() },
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
        }
    }

    if (showSystemMenu) {
        QuickControlsSheetDialog(
            uiState = uiState,
            currentTab = currentTab,
            isBn = isBn,
            onSelectTab = { currentTab = it },
            onEnableListener = handleOpenNotificationAccess,
            onToggleWakeWord = {
                handleWakeWordChange(!uiState.preferences.wakeWordEnabled)
            },
            onToggleLanguage = {
                val next = if (isBn) "en-US" else "bn-BD"
                viewModel.setLanguageCode(next)
            },
            onToggleVoiceGender = { viewModel.toggleVoiceGenderQuick() },
            onRunQuickPrompt = { prompt ->
                currentTab = JarvisTab.CONSOLE
                viewModel.submitUserInput(prompt)
            },
            onClearChat = { viewModel.clearChatHistory() },
            onDismiss = { showSystemMenu = false }
        )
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

    uiState.lastExportedFile?.let { exported ->
        ExportedDocumentDialog(
            exported = exported,
            isBn = isBn,
            onOpen = {
                if (!viewModel.openExportedFile(exported)) {
                    uiScope.launch {
                        snackbarHostState.showSnackbar(
                            if (isBn) "ফাইলটি খোলার মতো কোনো অ্যাপ পাওয়া যায়নি; Downloads/JarvisVoice ফোল্ডারে সেভ হয়েছে।"
                            else "No viewer app found; file is saved in Downloads/JarvisVoice."
                        )
                    }
                }
            },
            onShare = {
                viewModel.shareExportedFile(exported)
            },
            onDismiss = { viewModel.dismissLastExportedFile() }
        )
    }
}

@Composable
private fun ExportedDocumentDialog(
    exported: ExportedDocumentResult,
    isBn: Boolean,
    onOpen: () -> Unit,
    onShare: () -> Unit,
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
            Text(
                text = if (isBn) "${exported.format.displayBn} প্রস্তুত" else "${exported.format.displayEn} Ready"
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = exported.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(12.dp)
                    )
                }
                Text(
                    text = if (isBn) {
                        "ফাইলটি আপনার ফোনের Downloads/JarvisVoice ফোল্ডারে সেভ হয়েছে। চাইলে এখান থেকেই সরাসরি খুলতে বা শেয়ার করতে পারেন:"
                    } else {
                        "Saved to Downloads/JarvisVoice. You can open or share it directly below:"
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onOpen,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("exported_file_open_button")
                    ) {
                        Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isBn) "অ্যাপে খুলুন" else "Open File")
                    }
                    OutlinedButton(
                        onClick = onShare,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("exported_file_share_button")
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isBn) "শেয়ার করুন" else "Share File")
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
private fun TabIcon(
    tab: JarvisTab,
    selected: Boolean,
    unreadCount: Int,
    tint: Color = Color.Unspecified
) {
    val icon = when (tab) {
        JarvisTab.CONSOLE -> if (selected) Icons.Rounded.AutoAwesome else Icons.Outlined.AutoAwesome
        JarvisTab.INBOX -> if (selected) Icons.Rounded.MarkEmailUnread else Icons.Outlined.MarkEmailUnread
        JarvisTab.MEMORY -> if (selected) Icons.Rounded.Psychology else Icons.Outlined.Psychology
        JarvisTab.CONTROLS -> if (selected) Icons.Rounded.Tune else Icons.Outlined.Tune
    }
    val resolvedTint = if (tint != Color.Unspecified) tint else {
        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    }
    if (tab == JarvisTab.INBOX && unreadCount > 0) {
        BadgedBox(badge = { Badge { Text(unreadCount.toString()) } }) {
            Icon(icon, contentDescription = null, tint = resolvedTint, modifier = Modifier.size(19.dp))
        }
    } else {
        Icon(icon, contentDescription = null, tint = resolvedTint, modifier = Modifier.size(19.dp))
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
