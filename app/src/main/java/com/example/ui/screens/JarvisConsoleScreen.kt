package com.example.ui.screens

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.actions.DocumentExportFormat
import com.example.actions.DocumentFontCatalog
import com.example.actions.PaperStylePreset
import com.example.ai.PendingConfirmationContext
import com.example.data.local.ChatMessageEntity
import com.example.ui.AssistantStatus
import com.example.ui.JarvisUiState
import com.example.ui.components.JarvisOrb
import com.example.voice.VoicePipeline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class ExportTargetMessage(
    val text: String,
    val imagePath: String?
)

@Composable
fun JarvisConsoleScreen(
    uiState: JarvisUiState,
    onOrbClick: () -> Unit,
    onSendText: (String) -> Unit,
    onConfirmPending: () -> Unit,
    onCancelPending: () -> Unit,
    onStopSpeaking: () -> Unit,
    onEndVoiceConversation: () -> Unit = {},
    onEnableListener: () -> Unit,
    onToggleLanguage: () -> Unit,
    onToggleWakeWord: () -> Unit,
    onToggleVoiceGender: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onImproveReply: (String) -> Unit,
    onReplayMessage: (String) -> Unit,
    onCopyMessage: (String) -> Unit,
    onExportMessage: (DocumentExportFormat, String, String?) -> Unit,
    onSaveImageToGallery: (String) -> Unit,
    onShareDocumentImage: (String) -> Unit,
    onReattachForEdit: (String) -> Unit,
    onPickPhotoClick: () -> Unit,
    onPickFileClick: () -> Unit,
    onConvertAttachment: (DocumentExportFormat) -> Unit,
    onClearAttachment: () -> Unit,
    onConsumePrefill: () -> Unit,
    onClearChat: () -> Unit = {},
    onOpenSystemMenu: () -> Unit = {},
    selectedFontId: String = "AUTO",
    selectedPresetId: String = "AUTO",
    onSelectFontId: (String) -> Unit = {},
    onSelectPresetId: (String) -> Unit = {},
    onDownloadAppUpdate: () -> Unit = {},
    onOpenAppUpdateDialog: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isBn = uiState.preferences.languageCode.startsWith("bn")
    val botName = uiState.preferences.effectiveAssistantName(isBn)
    val density = LocalDensity.current
    val isKeyboardOpen = WindowInsets.ime.getBottom(density) > with(density) { 80.dp.roundToPx() }
    var draftText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    var showEditPaperDialog by remember { mutableStateOf(false) }
    var showDocStudioDialog by remember { mutableStateOf(false) }
    var exportTarget by remember { mutableStateOf<ExportTargetMessage?>(null) }
    var fullscreenImagePath by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(uiState.prefillDraftText) {
        val prefill = uiState.prefillDraftText
        if (!prefill.isNullOrEmpty()) {
            draftText = prefill
            onConsumePrefill()
        }
    }

    LaunchedEffect(uiState.messages.size, isKeyboardOpen) {
        if (uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.lastIndex)
        }
    }

    val auraColor by animateColorAsState(
        targetValue = when (uiState.assistantStatus) {
            AssistantStatus.IDLE -> MaterialTheme.colorScheme.primary
            AssistantStatus.LISTENING -> MaterialTheme.colorScheme.secondary
            AssistantStatus.THINKING -> MaterialTheme.colorScheme.primary
            AssistantStatus.SPEAKING -> MaterialTheme.colorScheme.primary
            AssistantStatus.AWAITING_CONFIRMATION -> MaterialTheme.colorScheme.tertiary
        },
        label = "console_aura_color"
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val centerTop = Offset(size.width * 0.5f, size.height * 0.08f)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            auraColor.copy(alpha = 0.11f),
                            auraColor.copy(alpha = 0.03f),
                            Color.Transparent
                        ),
                        center = centerTop,
                        radius = size.maxDimension * 0.60f
                    )
                )
                // Subtle cybernetic HUD orbital accent arcs in background
                val arcCenter = Offset(size.width * 0.5f, size.height * 0.14f)
                drawCircle(
                    color = auraColor.copy(alpha = 0.06f),
                    radius = size.minDimension * 0.44f,
                    center = arcCenter,
                    style = Stroke(width = 1.dp.toPx())
                )
                drawCircle(
                    color = auraColor.copy(alpha = 0.04f),
                    radius = size.minDimension * 0.66f,
                    center = arcCenter,
                    style = Stroke(width = 0.8.dp.toPx())
                )
            }
    ) {
        val isWide = maxWidth >= 700.dp

        if (isWide) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.38f)
                        .fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    WideHudStatusHeader(
                        uiState = uiState,
                        isBn = isBn,
                        onEnableListener = onEnableListener,
                        onToggleLanguage = onToggleLanguage,
                        onToggleWakeWord = onToggleWakeWord
                    )
                    WideOrbStageSection(
                        uiState = uiState,
                        isBn = isBn,
                        onOrbClick = onOrbClick,
                        onStopSpeaking = onStopSpeaking,
                        onEndVoiceConversation = onEndVoiceConversation,
                        onToggleVoiceGender = onToggleVoiceGender
                    )
                    SuggestedFollowUpsRow(
                        isBn = isBn,
                        suggestedFollowUps = uiState.suggestedFollowUps,
                        showStudioButton = true,
                        onOpenDocStudio = { showDocStudioDialog = true },
                        onChipClick = onSendText,
                        onDismiss = null
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(0.62f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ActiveWorkBanner(
                        visible = uiState.isEditingDocument || uiState.statusDetailText.isNotBlank(),
                        detailText = uiState.statusDetailText.ifBlank {
                            if (isBn) "$botName কাজ করছে…" else "$botName is processing…"
                        }
                    )
                    uiState.appUpdateAvailable?.let { update ->
                        AppUpdateAvailableBanner(
                            isBn = isBn,
                            versionLabel = update.versionName,
                            downloadUrl = update.downloadUrl,
                            onDownloadClick = onDownloadAppUpdate,
                            onCardClick = onOpenAppUpdateDialog
                        )
                    }
                    if (uiState.preferences.wakeWordEnabled && !uiState.hasMicPermission) {
                        MicPermissionPromptBanner(isBn = isBn, onGrantClick = onRequestMicPermission)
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
                        onReplayMessage = onReplayMessage,
                        onCopyMessage = onCopyMessage,
                        onOpenExportPicker = { text, img ->
                            exportTarget = ExportTargetMessage(text, img)
                        },
                        onSaveImageToGallery = onSaveImageToGallery,
                        onShareDocumentImage = onShareDocumentImage,
                        onReattachForEdit = onReattachForEdit,
                        onOpenImageViewer = { fullscreenImagePath = it },
                        modifier = Modifier.weight(1f)
                    )
                    AttachedImageStrip(
                        uriString = uiState.pendingAttachmentUri,
                        fileName = uiState.pendingAttachmentName,
                        mimeType = uiState.pendingAttachmentMime,
                        isBn = isBn,
                        selectedFontId = selectedFontId,
                        selectedPresetId = selectedPresetId,
                        onOpenFontStudio = { showDocStudioDialog = true },
                        onOpenEditDialog = { showEditPaperDialog = true },
                        onQuickAnalyze = {
                            onSendText(
                                draftText.ifBlank {
                                    if (isBn) "এই ফাইল, PDF বা ছবিতে কী লেখা আছে পড়ে বাংলায় বলুন।" else "Read and explain what is in this file/PDF/photo."
                                }
                            )
                            draftText = ""
                        },
                        onCheckMistakes = {
                            onSendText(
                                draftText.ifBlank {
                                    if (isBn) {
                                        "এই ফাইল বা অফিসিয়াল ডকুমেন্টের সব ভুল (বানান, হিসাব, ব্যাকরণ বা তথ্য) খুঁজে বের করে বলুন এবং সম্পূর্ণ সঠিক করে লিখে দিন।"
                                    } else {
                                        "Find every mistake (spelling, math, grammar, or info) in this document and write out the corrected version."
                                    }
                                }
                            )
                            draftText = ""
                        },
                        onConvertTo = onConvertAttachment,
                        onClear = onClearAttachment
                    )
                    MorphingInputDock(
                        draftText = draftText,
                        onDraftChange = { draftText = it },
                        isBn = isBn,
                        assistantName = botName,
                        isKeyboardOpen = isKeyboardOpen,
                        isListening = uiState.assistantStatus == AssistantStatus.LISTENING,
                        isThinking = uiState.assistantStatus == AssistantStatus.THINKING,
                        hasAttachment = uiState.pendingAttachmentUri != null,
                        suggestedFollowUps = uiState.suggestedFollowUps,
                        onMicClick = onOrbClick,
                        onPickPhotoClick = onPickPhotoClick,
                        onPickFileClick = onPickFileClick,
                        onOpenDocStudio = { showDocStudioDialog = true },
                        onPrefillResearch = {
                            draftText = if (isBn) "সঠিক তথ্য যাচাই করে বলো: " else "Verify & research carefully: "
                        },
                        onQuickPrompt = { prompt ->
                            onSendText(prompt)
                        },
                        onSend = {
                            if (draftText.isNotBlank() || uiState.pendingAttachmentUri != null) {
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
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Always-visible sleek Jarvis Orb Command Bar (~52dp tall idle, ~44dp typing)
                JarvisCommandBar(
                    uiState = uiState,
                    isBn = isBn,
                    isKeyboardOpen = isKeyboardOpen,
                    onOrbClick = onOrbClick,
                    onStopSpeaking = onStopSpeaking,
                    onEndVoiceConversation = onEndVoiceConversation,
                    onOpenDocStudio = { showDocStudioDialog = true },
                    onOpenQuickControls = onOpenSystemMenu
                )

                ActiveWorkBanner(
                    visible = uiState.isEditingDocument || uiState.statusDetailText.isNotBlank(),
                    detailText = uiState.statusDetailText.ifBlank {
                        if (isBn) "$botName কাজ করছে…" else "$botName is processing…"
                    }
                )

                uiState.appUpdateAvailable?.let { update ->
                    AppUpdateAvailableBanner(
                        isBn = isBn,
                        versionLabel = update.versionName,
                        downloadUrl = update.downloadUrl,
                        onDownloadClick = onDownloadAppUpdate,
                        onCardClick = onOpenAppUpdateDialog
                    )
                }

                if (uiState.preferences.wakeWordEnabled && !uiState.hasMicPermission) {
                    MicPermissionPromptBanner(isBn = isBn, onGrantClick = onRequestMicPermission)
                }

                PendingActionBanner(
                    pending = uiState.pendingConfirmation,
                    isBn = isBn,
                    onConfirm = onConfirmPending,
                    onCancel = onCancelPending
                )

                // Spacious open workspace
                ConversationTranscript(
                    messages = uiState.messages,
                    isBn = isBn,
                    listState = listState,
                    onImproveReply = onImproveReply,
                    onReplayMessage = onReplayMessage,
                    onCopyMessage = onCopyMessage,
                    onOpenExportPicker = { text, img ->
                        exportTarget = ExportTargetMessage(text, img)
                    },
                    onSaveImageToGallery = onSaveImageToGallery,
                    onShareDocumentImage = onShareDocumentImage,
                    onReattachForEdit = onReattachForEdit,
                    onOpenImageViewer = { fullscreenImagePath = it },
                    modifier = Modifier.weight(1f)
                )

                AttachedImageStrip(
                    uriString = uiState.pendingAttachmentUri,
                    fileName = uiState.pendingAttachmentName,
                    mimeType = uiState.pendingAttachmentMime,
                    isBn = isBn,
                    selectedFontId = selectedFontId,
                    selectedPresetId = selectedPresetId,
                    onOpenFontStudio = { showDocStudioDialog = true },
                    onOpenEditDialog = { showEditPaperDialog = true },
                    onQuickAnalyze = {
                        onSendText(
                            draftText.ifBlank {
                                if (isBn) "এই ফাইল, PDF বা ছবিতে কী লেখা আছে পড়ে বাংলায় বলুন।" else "Read and explain what is in this file/PDF/photo."
                            }
                        )
                        draftText = ""
                    },
                    onCheckMistakes = {
                        onSendText(
                            draftText.ifBlank {
                                if (isBn) {
                                    "এই ফাইল বা অফিসিয়াল ডকুমেন্টের সব ভুল (বানান, হিসাব, ব্যাকরণ বা তথ্য) খুঁজে বের করে বলুন এবং সম্পূর্ণ সঠিক করে লিখে দিন।"
                                } else {
                                    "Find every mistake (spelling, math, grammar, or info) in this document and write out the corrected version."
                                }
                            }
                        )
                        draftText = ""
                    },
                    onConvertTo = onConvertAttachment,
                    onClear = onClearAttachment
                )

                MorphingInputDock(
                    draftText = draftText,
                    onDraftChange = { draftText = it },
                    isBn = isBn,
                    assistantName = botName,
                    isKeyboardOpen = isKeyboardOpen,
                    isListening = uiState.assistantStatus == AssistantStatus.LISTENING,
                    isThinking = uiState.assistantStatus == AssistantStatus.THINKING,
                    hasAttachment = uiState.pendingAttachmentUri != null,
                    suggestedFollowUps = uiState.suggestedFollowUps,
                    onMicClick = onOrbClick,
                    onPickPhotoClick = onPickPhotoClick,
                    onPickFileClick = onPickFileClick,
                    onOpenDocStudio = { showDocStudioDialog = true },
                    onPrefillResearch = {
                        draftText = if (isBn) "সঠিক তথ্য যাচাই করে বলো: " else "Verify & research carefully: "
                    },
                    onQuickPrompt = { prompt ->
                        onSendText(prompt)
                    },
                    onSend = {
                        if (draftText.isNotBlank() || uiState.pendingAttachmentUri != null) {
                            onSendText(draftText)
                            draftText = ""
                        }
                    }
                )
            }
        }
    }

    if (showEditPaperDialog) {
        EditPaperPromptDialog(
            isBn = isBn,
            onSubmitEdit = { instruction ->
                showEditPaperDialog = false
                onSendText(instruction)
                draftText = ""
            },
            onDismiss = { showEditPaperDialog = false }
        )
    }

    if (showDocStudioDialog) {
        DocumentStudioDialog(
            isBn = isBn,
            hasAttachment = uiState.pendingAttachmentUri != null,
            selectedFontId = selectedFontId,
            selectedPresetId = selectedPresetId,
            onSelectFontId = onSelectFontId,
            onSelectPresetId = onSelectPresetId,
            onPickFileToConvert = {
                showDocStudioDialog = false
                onPickFileClick()
            },
            onAttachPhotoAndEdit = {
                showDocStudioDialog = false
                if (uiState.pendingAttachmentUri != null) {
                    showEditPaperDialog = true
                } else {
                    onPickPhotoClick()
                }
            },
            onRunCommand = { prompt ->
                showDocStudioDialog = false
                onSendText(prompt)
            },
            onPrefillCommand = { template ->
                showDocStudioDialog = false
                draftText = template
            },
            onClearChat = {
                showDocStudioDialog = false
                onClearChat()
            },
            onDismiss = { showDocStudioDialog = false }
        )
    }

    exportTarget?.let { target ->
        ExportFormatPickerDialog(
            isBn = isBn,
            onSelectFormat = { format ->
                exportTarget = null
                onExportMessage(format, target.text, target.imagePath)
            },
            onDismiss = { exportTarget = null }
        )
    }

    fullscreenImagePath?.let { path ->
        FullScreenImageViewerDialog(
            imagePath = path,
            isBn = isBn,
            onSaveGallery = { onSaveImageToGallery(path) },
            onShare = { onShareDocumentImage(path) },
            onReedit = {
                fullscreenImagePath = null
                onReattachForEdit(path)
            },
            onDismiss = { fullscreenImagePath = null }
        )
    }
}

@Composable
private fun resolveStatusText(uiState: JarvisUiState, isBn: Boolean): String {
    val botName = uiState.preferences.effectiveAssistantName(isBn)
    return when (uiState.assistantStatus) {
        AssistantStatus.IDLE -> when {
            uiState.isWakeWordListening && uiState.partialTranscript.isNotBlank() -> uiState.partialTranscript
            uiState.isVoiceConversationActive && isBn -> "ভয়েস চ্যাট চালু — শুনছি…"
            uiState.isVoiceConversationActive -> "Voice chat active — listening…"
            uiState.isWakeWordListening && uiState.isAlwaysOnServiceActive && isBn ->
                "\"$botName\" বললে শুনবে • লিখলে লেখা"
            uiState.isWakeWordListening && uiState.isAlwaysOnServiceActive ->
                "Say \"$botName\" to talk"
            uiState.isWakeWordListening && isBn -> "\"$botName\" বললে কথা বলবে"
            uiState.isWakeWordListening -> "Say \"$botName\" to start voice"
            isBn -> "$botName প্রস্তুত"
            else -> "$botName ready"
        }
        AssistantStatus.LISTENING -> uiState.partialTranscript.ifBlank {
            if (isBn) "শুনছি… আপনার কথা বলুন" else stringResource(R.string.status_listening)
        }
        AssistantStatus.THINKING -> uiState.statusDetailText.ifBlank {
            if (isBn) "$botName ভাবছে…" else "$botName is thinking…"
        }
        AssistantStatus.SPEAKING -> if (isBn) "$botName বলছে…" else "$botName is speaking…"
        AssistantStatus.AWAITING_CONFIRMATION -> if (isBn) "অনুমতির অপেক্ষায়" else stringResource(R.string.status_awaiting_confirm)
    }
}

@Composable
private fun JarvisCommandBar(
    uiState: JarvisUiState,
    isBn: Boolean,
    isKeyboardOpen: Boolean,
    onOrbClick: () -> Unit,
    onStopSpeaking: () -> Unit,
    onEndVoiceConversation: () -> Unit,
    onOpenDocStudio: () -> Unit,
    onOpenQuickControls: () -> Unit
) {
    val statusText = resolveStatusText(uiState, isBn)
    val metaLine = remember(
        isBn,
        uiState.isNotificationAccessEnabled,
        uiState.unreadCount,
        uiState.preferences.wakeWordEnabled,
        uiState.isAlwaysOnServiceActive,
        uiState.batteryPercent
    ) {
        buildString {
            append(
                if (uiState.isNotificationAccessEnabled) {
                    if (uiState.unreadCount > 0) {
                        if (isBn) "${uiState.unreadCount} নতুন বার্তা" else "${uiState.unreadCount} new alerts"
                    } else {
                        if (isBn) "কল/মেসেজ চালু" else "Listener ON"
                    }
                } else {
                    if (isBn) "কল/মেসেজ বন্ধ" else "Listener OFF"
                }
            )
            if (uiState.preferences.wakeWordEnabled) {
                append(
                    if (uiState.isAlwaysOnServiceActive) {
                        if (isBn) " • লক চালু" else " • Lock"
                    } else {
                        if (isBn) " • ওয়েক" else " • Wake"
                    }
                )
            }
            append(" • ${uiState.batteryPercent}%")
            append(if (isBn) " • বাংলা" else " • ENG")
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.42f)),
        shadowElevation = 1.5.dp,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = if (isKeyboardOpen) 4.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Jarvis signature Orb — always present on screen
            JarvisOrb(
                status = uiState.assistantStatus,
                rmsLevel = uiState.rmsLevel,
                onClick = onOrbClick,
                orbSize = if (isKeyboardOpen) 34.dp else 44.dp
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onOpenQuickControls),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!isKeyboardOpen) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (uiState.isNotificationAccessEnabled) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        MaterialTheme.colorScheme.tertiary
                                    }
                                )
                        )
                        Text(
                            text = metaLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (uiState.assistantStatus == AssistantStatus.SPEAKING || uiState.isVoiceConversationActive) {
                VoiceStopPill(
                    isBn = isBn,
                    isSpeaking = uiState.assistantStatus == AssistantStatus.SPEAKING,
                    onStopSpeaking = onStopSpeaking,
                    onEndVoiceConversation = onEndVoiceConversation
                )
            }

            FilledIconButton(
                onClick = onOpenDocStudio,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f),
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ),
                modifier = Modifier
                    .size(36.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("doc_studio_chip")
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoFixHigh,
                    contentDescription = if (isBn) "ডকুমেন্ট স্টুডিও" else "Document Studio",
                    modifier = Modifier.size(18.dp)
                )
            }

            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onOpenQuickControls)
                    .testTag("quick_controls_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GridView,
                        contentDescription = if (isBn) "সিস্টেম মেনু" else "System Menu",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (isBn) "মেনু" else "Menu",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    if (!uiState.isNotificationAccessEnabled || uiState.unreadCount > 0) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (uiState.unreadCount > 0) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.tertiary
                                )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WideHudStatusHeader(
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
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
            } else {
                MaterialTheme.colorScheme.surface
            },
            border = if (uiState.isNotificationAccessEnabled) null else BorderStroke(
                0.7.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
            ),
            shape = RoundedCornerShape(50),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(50))
                .testTag("listener_status_pill")
                .clickable(onClick = onEnableListener)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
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
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = if (uiState.isNotificationAccessEnabled) {
                        if (isBn) "লিসেনার চালু" else "Listener"
                    } else {
                        if (isBn) "কল/মেসেজ দিন" else "Listener"
                    },
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = if (uiState.preferences.wakeWordEnabled) {
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
                } else {
                    MaterialTheme.colorScheme.surface
                },
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(50))
                    .testTag("wake_word_pill")
                    .clickable(onClick = onToggleWakeWord)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(13.dp))
                    Text(
                        text = if (uiState.preferences.wakeWordEnabled) {
                            if (isBn) "ওয়েক চালু" else "Wake ON"
                        } else {
                            if (isBn) "ওয়েক অফ" else "Wake"
                        },
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(50)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BatteryChargingFull,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(13.dp)
                    )
                    Text("${uiState.batteryPercent}%", style = MaterialTheme.typography.labelSmall)
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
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
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun WideOrbStageSection(
    uiState: JarvisUiState,
    isBn: Boolean,
    onOrbClick: () -> Unit,
    onStopSpeaking: () -> Unit,
    onEndVoiceConversation: () -> Unit,
    onToggleVoiceGender: () -> Unit
) {
    val isFemaleVoice = VoicePipeline.isFemaleVoice(uiState.preferences.voiceName)
    val statusText = resolveStatusText(uiState, isBn)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        JarvisOrb(
            status = uiState.assistantStatus,
            rmsLevel = uiState.rmsLevel,
            onClick = onOrbClick,
            orbSize = 136.dp
        )
        Text(
            text = statusText,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.62f),
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .testTag("quick_voice_toggle_pill")
                    .clickable(onClick = onToggleVoiceGender)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(13.dp))
                    Text(
                        text = if (isBn) {
                            if (isFemaleVoice) "মেয়ের কণ্ঠ" else "ছেলের কণ্ঠ"
                        } else {
                            if (isFemaleVoice) "Female" else "Male"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            if (uiState.assistantStatus == AssistantStatus.SPEAKING || uiState.isVoiceConversationActive) {
                VoiceStopPill(
                    isBn = isBn,
                    isSpeaking = uiState.assistantStatus == AssistantStatus.SPEAKING,
                    onStopSpeaking = onStopSpeaking,
                    onEndVoiceConversation = onEndVoiceConversation
                )
            }
        }
    }
}

@Composable
private fun VoiceStopPill(
    isBn: Boolean,
    isSpeaking: Boolean,
    onStopSpeaking: () -> Unit,
    onEndVoiceConversation: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(50),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .testTag(if (isSpeaking) "stop_speaking_button" else "end_voice_chat_button")
            .clickable(onClick = { if (isSpeaking) onStopSpeaking() else onEndVoiceConversation() })
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Stop,
                contentDescription = stringResource(R.string.stop_speaking),
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = if (isSpeaking) {
                    if (isBn) "থামুন" else "Stop"
                } else {
                    if (isBn) "বন্ধ" else "End"
                },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
        }
    }
}

@Composable
private fun ActiveWorkBanner(
    visible: Boolean,
    detailText: String
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("active_work_banner")
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = detailText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(4.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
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
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Mic,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = if (isBn) {
                    "\"জার্ভিস\" বললেই শুনতে মাইক্রোফোন দিন"
                } else {
                    "Allow microphone to activate \"Jarvis\" hands-free"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = onGrantClick,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("grant_mic_banner_button")
            ) {
                Text(if (isBn) "চালু করুন" else "Enable", style = MaterialTheme.typography.labelMedium)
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
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.75f)
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pending_confirmation_card")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isBn) "আপনার অনুমতি প্রয়োজন:" else "Awaiting your confirmation:",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    Text(
                        text = pending.description,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(if (isBn) "হ্যাঁ, করুন" else stringResource(R.string.confirm_yes))
                        }
                        OutlinedButton(
                            onClick = onCancel,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("confirm_no_button")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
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
    listState: LazyListState,
    onImproveReply: (String) -> Unit,
    onReplayMessage: (String) -> Unit,
    onCopyMessage: (String) -> Unit,
    onOpenExportPicker: (String, String?) -> Unit,
    onSaveImageToGallery: (String) -> Unit,
    onShareDocumentImage: (String) -> Unit,
    onReattachForEdit: (String) -> Unit,
    onOpenImageViewer: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val timeFmt = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
    val lastAssistantId = remember(messages) { messages.lastOrNull { !it.isUser }?.id }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("conversation_list")
    ) {
        itemsIndexed(messages, key = { _, it -> it.id }) { _, msg ->
            val isLatestAssistant = !msg.isUser && msg.id == lastAssistantId
            var showActionsForOlder by remember(msg.id) { mutableStateOf(false) }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start
            ) {
                Surface(
                    color = if (msg.isUser) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    shape = RoundedCornerShape(
                        topStart = 20.dp,
                        topEnd = 20.dp,
                        bottomStart = if (msg.isUser) 20.dp else 5.dp,
                        bottomEnd = if (msg.isUser) 5.dp else 20.dp
                    ),
                    border = if (msg.isUser) null else BorderStroke(
                        width = 0.7.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                    ),
                    shadowElevation = if (msg.isUser) 0.dp else 1.dp,
                    modifier = Modifier.widthIn(max = 342.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        if (!msg.tagLabel.isNullOrBlank()) {
                            Surface(
                                color = if (msg.isUser) {
                                    MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.16f)
                                } else {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                                },
                                shape = RoundedCornerShape(50)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = if (msg.isUser) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Text(
                                        text = msg.tagLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (msg.isUser) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }

                        val imgPath = msg.imagePath
                        if (!imgPath.isNullOrBlank() && File(imgPath).exists()) {
                            MessageImageCard(
                                imagePath = imgPath,
                                isEditedResult = !msg.isUser,
                                isBn = isBn,
                                onOpenViewer = { onOpenImageViewer(imgPath) },
                                onSaveGallery = { onSaveImageToGallery(imgPath) },
                                onShare = { onShareDocumentImage(imgPath) },
                                onReedit = { onReattachForEdit(imgPath) }
                            )
                        }

                        Text(
                            text = msg.text,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (msg.isUser) {
                                MaterialTheme.colorScheme.onPrimary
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
                                color = if (msg.isUser) {
                                    MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            if (!msg.isUser) {
                                if (!isLatestAssistant && !showActionsForOlder) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .clickable { showActionsForOlder = true }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.MoreHoriz,
                                                contentDescription = if (isBn) "আরও অপশন" else "More actions",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = if (isBn) "অপশন" else "Tools",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        CompactBubbleAction(
                                            icon = Icons.AutoMirrored.Rounded.VolumeUp,
                                            label = if (isBn) "শোনান" else "Speak",
                                            tint = MaterialTheme.colorScheme.secondary,
                                            onClick = { onReplayMessage(msg.text) }
                                        )
                                        CompactBubbleAction(
                                            icon = Icons.Rounded.ContentCopy,
                                            label = if (isBn) "কপি" else "Copy",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            onClick = { onCopyMessage(msg.text) }
                                        )
                                        CompactBubbleAction(
                                            icon = Icons.Rounded.EditNote,
                                            label = if (isBn) "উন্নত" else "Improve",
                                            tint = MaterialTheme.colorScheme.primary,
                                            onClick = { onImproveReply(msg.text) }
                                        )
                                        CompactBubbleAction(
                                            icon = Icons.Rounded.Description,
                                            label = if (isBn) "ফাইল" else "Export",
                                            tint = MaterialTheme.colorScheme.tertiary,
                                            onClick = { onOpenExportPicker(msg.text, msg.imagePath) }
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
}

@Composable
private fun CompactBubbleAction(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
        shape = RoundedCornerShape(50),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tint
            )
        }
    }
}

@Composable
private fun MessageImageCard(
    imagePath: String,
    isEditedResult: Boolean,
    isBn: Boolean,
    onOpenViewer: () -> Unit,
    onSaveGallery: () -> Unit,
    onShare: () -> Unit,
    onReedit: () -> Unit
) {
    val bmp by produceState<ImageBitmap?>(initialValue = null, key1 = imagePath) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                BitmapFactory.decodeFile(imagePath, opts)?.asImageBitmap()
            }.getOrNull()
        }
    }

    if (bmp != null) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 240.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenViewer)
            ) {
                Image(
                    bitmap = bmp!!,
                    contentDescription = if (isBn) "কাগজ বা ডকুমেন্টের ছবি" else "Paper/document image",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth()
                )
                Surface(
                    color = Color.Black.copy(alpha = 0.56f),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ZoomIn,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (isBn) "বড় করে দেখুন" else "Zoom",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                    }
                }
            }

            if (isEditedResult) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onSaveGallery)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = if (isBn) "গ্যালারিতে সেভ" else "Save",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onShare)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = if (isBn) "শেয়ার" else "Share",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onReedit)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = if (isBn) "আবার এডিট" else "Re-edit",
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

@Composable
private fun SuggestedFollowUpsRow(
    isBn: Boolean,
    suggestedFollowUps: List<String>,
    showStudioButton: Boolean,
    onOpenDocStudio: () -> Unit,
    onChipClick: (String) -> Unit,
    onDismiss: (() -> Unit)?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (showStudioButton) {
            AssistChip(
                onClick = onOpenDocStudio,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.AutoFixHigh,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(14.dp)
                    )
                },
                label = {
                    Text(
                        text = if (isBn) "ডকুমেন্ট স্টুডিও" else "Doc Studio",
                        style = MaterialTheme.typography.labelMedium
                    )
                },
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                    labelColor = MaterialTheme.colorScheme.onSecondaryContainer
                ),
                border = null,
                shape = RoundedCornerShape(50),
                modifier = Modifier.testTag("doc_studio_chip")
            )
        }

        suggestedFollowUps.forEachIndexed { idx, followUp ->
            AssistChip(
                onClick = { onChipClick(followUp) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                },
                label = {
                    Text(
                        text = followUp,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                    labelColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                border = null,
                shape = RoundedCornerShape(50),
                modifier = Modifier.testTag("suggested_followup_chip_$idx")
            )
        }

        if (onDismiss != null) {
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = if (isBn) "সাজেশন লুকান" else "Hide suggestions",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun AttachedImageStrip(
    uriString: String?,
    fileName: String?,
    mimeType: String?,
    isBn: Boolean,
    selectedFontId: String = "AUTO",
    selectedPresetId: String = "AUTO",
    onOpenFontStudio: () -> Unit = {},
    onOpenEditDialog: () -> Unit,
    onQuickAnalyze: () -> Unit,
    onCheckMistakes: () -> Unit,
    onConvertTo: (DocumentExportFormat) -> Unit,
    onClear: () -> Unit
) {
    AnimatedVisibility(
        visible = !uriString.isNullOrBlank(),
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        if (!uriString.isNullOrBlank()) {
            val context = LocalContext.current
            val resolvedName = fileName?.takeIf { it.isNotBlank() } ?: if (isBn) "সংযুক্ত ফাইল" else "Attached file"
            val ext = resolvedName.substringAfterLast('.', "").lowercase(Locale.US)
            val isPdf = mimeType == "application/pdf" || ext == "pdf"
            val isExcel = mimeType == DocumentExportFormat.EXCEL.mimeType || ext in setOf("xlsx", "xls", "csv")
            val isImage = (mimeType?.startsWith("image/") == true) ||
                (!isPdf && !isExcel && mimeType == null) ||
                ext in setOf("png", "jpg", "jpeg", "webp", "bmp", "gif", "heic")
            val activeFont = remember(selectedFontId) { DocumentFontCatalog.findFont(selectedFontId) }
            val activePreset = remember(selectedPresetId) { PaperStylePreset.fromId(selectedPresetId) }

            val thumbnail by produceState<ImageBitmap?>(initialValue = null, key1 = uriString, key2 = isImage) {
                value = if (!isImage) null else withContext(Dispatchers.IO) {
                    runCatching {
                        val uri = Uri.parse(uriString)
                        val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            BitmapFactory.decodeStream(stream, null, opts)?.asImageBitmap()
                        }
                    }.getOrNull()
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.52f),
                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("attached_photo_preview")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (thumbnail != null) {
                            Image(
                                bitmap = thumbnail!!,
                                contentDescription = if (isBn) "সংযুক্ত কাগজ বা ছবি" else "Attached photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                        } else {
                            Surface(
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.size(34.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = when {
                                            isPdf -> Icons.Rounded.PictureAsPdf
                                            isExcel -> Icons.Rounded.TableChart
                                            isImage -> Icons.Rounded.AddPhotoAlternate
                                            else -> Icons.Rounded.Description
                                        },
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = resolvedName,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .clip(RoundedCornerShape(50))
                                    .clickable(onClick = onOpenFontStudio)
                                    .testTag("attachment_font_preset_pill")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoFixHigh,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Text(
                                        text = if (isBn) {
                                            val fText = if (activeFont.id == "AUTO") "অটো ফন্ট" else activeFont.wordFontName
                                            val pText = if (activePreset == PaperStylePreset.AUTO) "" else " • ${activePreset.labelBn}"
                                            "$fText$pText (ফন্ট বদলান)"
                                        } else {
                                            "${if (activeFont.id == "AUTO") "Auto Font" else activeFont.wordFontName} • Style"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = onClear,
                            modifier = Modifier
                                .size(32.dp)
                                .testTag("clear_attached_photo_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = if (isBn) "ফাইল সরান" else "Remove attachment",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { onConvertTo(DocumentExportFormat.WORD) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 36.dp)
                                .testTag("convert_to_word_button")
                        ) {
                            Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Word", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                        Button(
                            onClick = { onConvertTo(DocumentExportFormat.EXCEL) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 36.dp)
                                .testTag("convert_to_excel_button")
                        ) {
                            Icon(Icons.Rounded.TableChart, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Excel", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                        Button(
                            onClick = { onConvertTo(DocumentExportFormat.PDF) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 36.dp)
                                .testTag("convert_to_pdf_button")
                        ) {
                            Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("PDF", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onOpenEditDialog,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 36.dp)
                                .testTag("edit_photo_paper_button")
                        ) {
                            Text(if (isBn) "এডিট" else "Edit", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onCheckMistakes,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 36.dp)
                                .testTag("check_photo_mistakes_button")
                        ) {
                            Text(if (isBn) "ভুল ধরো" else "Fix Errors", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onQuickAnalyze,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 36.dp)
                                .testTag("quick_analyze_photo_button")
                        ) {
                            Text(if (isBn) "পড়ে বলো" else "Read", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MorphingInputDock(
    draftText: String,
    onDraftChange: (String) -> Unit,
    isBn: Boolean,
    assistantName: String,
    isKeyboardOpen: Boolean,
    isListening: Boolean,
    isThinking: Boolean,
    hasAttachment: Boolean,
    suggestedFollowUps: List<String>,
    onMicClick: () -> Unit,
    onPickPhotoClick: () -> Unit,
    onPickFileClick: () -> Unit,
    onOpenDocStudio: () -> Unit,
    onPrefillResearch: () -> Unit,
    onQuickPrompt: (String) -> Unit,
    onSend: () -> Unit
) {
    var isInputFocused by remember { mutableStateOf(false) }
    var showToolsDrawer by remember { mutableStateOf(false) }
    var wasKeyboardOpen by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    val constantKeyboardOptions = remember {
        KeyboardOptions(
            keyboardType = KeyboardType.Text,
            imeAction = ImeAction.Default
        )
    }

    LaunchedEffect(isKeyboardOpen) {
        if (wasKeyboardOpen && !isKeyboardOpen && isInputFocused) {
            focusManager.clearFocus()
        }
        if (isKeyboardOpen) {
            showToolsDrawer = false
        }
        wasKeyboardOpen = isKeyboardOpen
    }

    val isExpanded = isInputFocused || isKeyboardOpen || draftText.isNotBlank() || hasAttachment

    val handleSendAndCollapse = {
        if ((draftText.isNotBlank() || hasAttachment) && !isThinking) {
            onSend()
            showToolsDrawer = false
            focusManager.clearFocus()
            keyboardController?.hide()
        }
    }

    val quickChips = remember(isBn, suggestedFollowUps) {
        if (suggestedFollowUps.isNotEmpty()) {
            suggestedFollowUps.take(4)
        } else if (isBn) {
            listOf("আজকের আপডেট", "কে ফোন দিয়েছে?", "ভলিউম বাড়াও", "ব্যাটারি কত?")
        } else {
            listOf("Today's briefing", "Who called me?", "Volume up", "Battery status?")
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Organized expandable bottom tool & shortcut tray (appears ONLY when '+' is tapped)
        AnimatedVisibility(
            visible = showToolsDrawer && !isKeyboardOpen,
            enter = fadeIn() + expandVertically(expandFrom = Alignment.Bottom),
            exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Bottom)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(20.dp),
                shadowElevation = 3.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("quick_tools_bento")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isBn) "সব কাজের অপশন" else "All Quick Tools",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        IconButton(
                            onClick = { showToolsDrawer = false },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = if (isBn) "বন্ধ করুন" else "Close",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    // 4 balanced system action tiles
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BottomSystemTile(
                            icon = Icons.Rounded.AddPhotoAlternate,
                            label = if (isBn) "ছবি / এডিট" else "Photo",
                            tint = MaterialTheme.colorScheme.primary,
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                            testTag = "bento_edit_paper",
                            onClick = {
                                showToolsDrawer = false
                                onPickPhotoClick()
                            },
                            modifier = Modifier.weight(1f)
                        )
                        BottomSystemTile(
                            icon = Icons.Rounded.AttachFile,
                            label = if (isBn) "PDF / ফাইল" else "File / PDF",
                            tint = MaterialTheme.colorScheme.secondary,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                            testTag = "bento_convert_file",
                            onClick = {
                                showToolsDrawer = false
                                onPickFileClick()
                            },
                            modifier = Modifier.weight(1f)
                        )
                        BottomSystemTile(
                            icon = Icons.Rounded.AutoFixHigh,
                            label = if (isBn) "স্টুডিও" else "Studio",
                            tint = MaterialTheme.colorScheme.tertiary,
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                            testTag = "bento_doc_studio",
                            onClick = {
                                showToolsDrawer = false
                                onOpenDocStudio()
                            },
                            modifier = Modifier.weight(1f)
                        )
                        BottomSystemTile(
                            icon = Icons.Rounded.TravelExplore,
                            label = if (isBn) "রিসার্চ" else "Research",
                            tint = MaterialTheme.colorScheme.primary,
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f),
                            testTag = "bento_research",
                            onClick = {
                                showToolsDrawer = false
                                onPrefillResearch()
                                focusRequester.requestFocus()
                                keyboardController?.show()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        quickChips.forEachIndexed { idx, promptText ->
                            AssistChip(
                                onClick = {
                                    showToolsDrawer = false
                                    onQuickPrompt(promptText)
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = promptText,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                    labelColor = MaterialTheme.colorScheme.onSurface
                                ),
                                border = null,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.testTag("suggested_followup_chip_$idx")
                            )
                        }
                    }
                }
            }
        }

        // Unified Input Card — single continuous BasicTextField that NEVER unmounts!
        Surface(
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                width = if (isExpanded) 1.1.dp else 0.75.dp,
                color = if (isExpanded) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.62f)
                } else {
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.50f)
                }
            ),
            shape = RoundedCornerShape(if (isExpanded) 22.dp else 26.dp),
            shadowElevation = if (isExpanded) 5.dp else 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = 0.88f,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (isExpanded) 10.dp else 6.dp,
                        vertical = if (isExpanded) 8.dp else 4.dp
                    )
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = if (isExpanded) Alignment.Top else Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Compact '+' button on collapsed dock
                    AnimatedVisibility(visible = !isExpanded) {
                        FilledTonalIconButton(
                            onClick = { showToolsDrawer = !showToolsDrawer },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = if (showToolsDrawer) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
                                },
                                contentColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier
                                .size(38.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("tools_drawer_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (showToolsDrawer) Icons.Rounded.Close else Icons.Rounded.Add,
                                contentDescription = if (isBn) "অপশন ও ফাইল" else "Tools and files",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // ONE AND ONLY BasicTextField — stays mounted across compact <-> expanded transitions
                    BasicTextField(
                        value = draftText,
                        onValueChange = onDraftChange,
                        singleLine = false,
                        minLines = if (isExpanded) 2 else 1,
                        maxLines = if (isExpanded) 5 else 2,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = constantKeyboardOptions,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = if (isExpanded) 56.dp else 42.dp, max = 140.dp)
                            .focusRequester(focusRequester)
                            .onFocusChanged { focusState ->
                                isInputFocused = focusState.isFocused
                                if (focusState.isFocused) {
                                    showToolsDrawer = false
                                }
                            }
                            .testTag("command_text_input"),
                        decorationBox = { innerTextField ->
                            Box(
                                contentAlignment = if (isExpanded) Alignment.TopStart else Alignment.CenterStart,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        horizontal = if (isExpanded) 4.dp else 8.dp,
                                        vertical = if (isExpanded) 4.dp else 6.dp
                                    )
                            ) {
                                if (draftText.isEmpty()) {
                                    Text(
                                        text = if (isBn) {
                                            if (isExpanded) "${assistantName}-কে বিস্তারিত লিখুন…" else "${assistantName}-কে লিখুন…"
                                        } else {
                                            if (isExpanded) "Write your message to $assistantName…" else "Message $assistantName…"
                                        },
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                innerTextField()
                            }
                        }
                    )

                    // Compact Mic button on collapsed dock
                    AnimatedVisibility(visible = !isExpanded) {
                        IconButton(
                            onClick = onMicClick,
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = if (isListening) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                                contentColor = if (isListening) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier
                                .size(38.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("dock_mic_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = "Voice microphone",
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }

                // Expanded bottom toolbar when focused / typing / attachment active
                AnimatedVisibility(
                    visible = isExpanded,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = onPickPhotoClick,
                            modifier = Modifier
                                .size(38.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("attach_photo_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddPhotoAlternate,
                                contentDescription = "Attach paper or photo",
                                tint = if (hasAttachment) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        IconButton(
                            onClick = onPickFileClick,
                            modifier = Modifier
                                .size(38.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("attach_file_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AttachFile,
                                contentDescription = "Attach any file or PDF",
                                tint = if (hasAttachment) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        IconButton(
                            onClick = onOpenDocStudio,
                            modifier = Modifier
                                .size(38.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("dock_studio_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoFixHigh,
                                contentDescription = if (isBn) "ডকুমেন্ট স্টুডিও" else "Document Studio",
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        IconButton(
                            onClick = onMicClick,
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = if (isListening) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                                contentColor = if (isListening) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier
                                .size(38.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("dock_mic_button_expanded")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = "Voice microphone",
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Spacer(Modifier.weight(1f))

                        IconButton(
                            onClick = {
                                focusManager.clearFocus()
                                keyboardController?.hide()
                            },
                            modifier = Modifier
                                .size(38.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("collapse_input_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = if (isBn) "কীবোর্ড নামান" else "Hide keyboard",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(21.dp)
                            )
                        }

                        FilledIconButton(
                            onClick = handleSendAndCollapse,
                            enabled = (draftText.isNotBlank() || hasAttachment) && !isThinking,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .size(40.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("send_command_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Send command",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomSystemTile(
    icon: ImageVector,
    label: String,
    tint: Color,
    containerColor: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun AppUpdateAvailableBanner(
    isBn: Boolean,
    versionLabel: String,
    downloadUrl: String,
    onDownloadClick: () -> Unit,
    onCardClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(0.9.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onCardClick)
            .testTag("home_app_update_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isBn) {
                        "আপনার অ্যাপটি আপডেট করতে হবে ($versionLabel)"
                    } else {
                        "App update required ($versionLabel)"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isBn) {
                        "এই লিংকে চাপ দিয়ে ডাউনলোড করুন: $downloadUrl"
                    } else {
                        "Tap to download update: $downloadUrl"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Button(
                onClick = onDownloadClick,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("banner_download_update_button")
            ) {
                Text(
                    text = if (isBn) "আপডেট" else "Update",
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}
