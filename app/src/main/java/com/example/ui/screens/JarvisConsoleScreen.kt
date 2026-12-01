package com.example.ui.screens

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.actions.DocumentExportFormat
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
    modifier: Modifier = Modifier
) {
    val isBn = uiState.preferences.languageCode.startsWith("bn")
    val density = LocalDensity.current
    val isKeyboardOpen = WindowInsets.ime.getBottom(density) > WindowInsets.navigationBars.getBottom(density)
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
                val centerTop = Offset(size.width * 0.5f, size.height * 0.12f)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            auraColor.copy(alpha = 0.11f),
                            auraColor.copy(alpha = 0.03f),
                            Color.Transparent
                        ),
                        center = centerTop,
                        radius = size.maxDimension * 0.58f
                    )
                )
            }
    ) {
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
                        onStopSpeaking = onStopSpeaking,
                        onEndVoiceConversation = onEndVoiceConversation,
                        onToggleVoiceGender = onToggleVoiceGender
                    )
                    QuickVoiceSuggestions(
                        isBn = isBn,
                        suggestedFollowUps = uiState.suggestedFollowUps,
                        onOpenDocStudio = { showDocStudioDialog = true },
                        onChipClick = onSendText
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(0.58f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ActiveWorkBanner(
                        visible = uiState.isEditingDocument || uiState.statusDetailText.isNotBlank(),
                        detailText = uiState.statusDetailText.ifBlank {
                            if (isBn) "জার্ভিস কাজ করছে…" else "Jarvis is processing…"
                        }
                    )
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
                        onPickFileToConvert = onPickFileClick,
                        onPickPhotoToEdit = onPickPhotoClick,
                        onOpenDocStudio = { showDocStudioDialog = true },
                        onPrefillResearch = {
                            draftText = if (isBn) "সঠিক তথ্য যাচাই করে বলো: " else "Verify & research carefully: "
                        },
                        modifier = Modifier.weight(1f)
                    )
                    AttachedImageStrip(
                        uriString = uiState.pendingAttachmentUri,
                        fileName = uiState.pendingAttachmentName,
                        mimeType = uiState.pendingAttachmentMime,
                        isBn = isBn,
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
                    InputDock(
                        draftText = draftText,
                        onDraftChange = { draftText = it },
                        isBn = isBn,
                        isListening = uiState.assistantStatus == AssistantStatus.LISTENING,
                        isThinking = uiState.assistantStatus == AssistantStatus.THINKING,
                        hasAttachment = uiState.pendingAttachmentUri != null,
                        onMicClick = onOrbClick,
                        onPickPhotoClick = onPickPhotoClick,
                        onPickFileClick = onPickFileClick,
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
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                HudStatusHeader(
                    uiState = uiState,
                    isBn = isBn,
                    onEnableListener = onEnableListener,
                    onToggleLanguage = onToggleLanguage,
                    onToggleWakeWord = onToggleWakeWord
                )

                AnimatedVisibility(visible = !isKeyboardOpen) {
                    OrbStageSection(
                        uiState = uiState,
                        isBn = isBn,
                        onOrbClick = onOrbClick,
                        onStopSpeaking = onStopSpeaking,
                        onEndVoiceConversation = onEndVoiceConversation,
                        onToggleVoiceGender = onToggleVoiceGender,
                        compact = true
                    )
                }

                ActiveWorkBanner(
                    visible = uiState.isEditingDocument || uiState.statusDetailText.isNotBlank(),
                    detailText = uiState.statusDetailText.ifBlank {
                        if (isBn) "জার্ভিস কাজ করছে…" else "Jarvis is processing…"
                    }
                )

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
                    onPickFileToConvert = onPickFileClick,
                    onPickPhotoToEdit = onPickPhotoClick,
                    onOpenDocStudio = { showDocStudioDialog = true },
                    onPrefillResearch = {
                        draftText = if (isBn) "সঠিক তথ্য যাচাই করে বলো: " else "Verify & research carefully: "
                    },
                    modifier = Modifier.weight(1f)
                )

                AnimatedVisibility(visible = !isKeyboardOpen) {
                    QuickVoiceSuggestions(
                        isBn = isBn,
                        suggestedFollowUps = uiState.suggestedFollowUps,
                        onOpenDocStudio = { showDocStudioDialog = true },
                        onChipClick = onSendText
                    )
                }

                AttachedImageStrip(
                    uriString = uiState.pendingAttachmentUri,
                    fileName = uiState.pendingAttachmentName,
                    mimeType = uiState.pendingAttachmentMime,
                    isBn = isBn,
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

                InputDock(
                    draftText = draftText,
                    onDraftChange = { draftText = it },
                    isBn = isBn,
                    isListening = uiState.assistantStatus == AssistantStatus.LISTENING,
                    isThinking = uiState.assistantStatus == AssistantStatus.THINKING,
                    hasAttachment = uiState.pendingAttachmentUri != null,
                    onMicClick = onOrbClick,
                    onPickPhotoClick = onPickPhotoClick,
                    onPickFileClick = onPickFileClick,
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
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = detailText,
                        style = MaterialTheme.typography.labelLarge,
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
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.tertiary
                    },
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = if (uiState.isNotificationAccessEnabled) {
                        if (uiState.unreadCount > 0) {
                            if (isBn) "${uiState.unreadCount} নতুন" else "${uiState.unreadCount} New"
                        } else {
                            if (isBn) "লিসেনার চালু" else "Listener"
                        }
                    } else {
                        if (isBn) "কল/SMS দিন" else "Listener"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface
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
                border = if (uiState.preferences.wakeWordEnabled) null else BorderStroke(
                    0.7.dp,
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                ),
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
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = if (isBn) "জার্ভিস ওয়েক-ওয়ার্ড" else "Wake word",
                        tint = if (uiState.preferences.wakeWordEnabled) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = when {
                            uiState.preferences.wakeWordEnabled && uiState.isAlwaysOnServiceActive ->
                                if (isBn) "লক চালু" else "Lock ON"
                            uiState.preferences.wakeWordEnabled ->
                                if (isBn) "ওয়েক চালু" else "Wake ON"
                            else ->
                                if (isBn) "ওয়েক অফ" else "Wake"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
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
                        contentDescription = "Battery ${uiState.batteryPercent}%",
                        tint = MaterialTheme.colorScheme.secondary,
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
private fun OrbStageSection(
    uiState: JarvisUiState,
    isBn: Boolean,
    onOrbClick: () -> Unit,
    onStopSpeaking: () -> Unit,
    onEndVoiceConversation: () -> Unit,
    onToggleVoiceGender: () -> Unit,
    compact: Boolean = false
) {
    val statusText = when (uiState.assistantStatus) {
        AssistantStatus.IDLE -> when {
            uiState.isWakeWordListening && uiState.partialTranscript.isNotBlank() -> uiState.partialTranscript
            uiState.isVoiceConversationActive && isBn ->
                "ভয়েস চ্যাট চালু — শুনছি… (থামতে \"থামো\" বলুন)"
            uiState.isVoiceConversationActive ->
                "Voice chat active — say \"Stop\" to pause"
            uiState.isWakeWordListening && uiState.isAlwaysOnServiceActive && isBn ->
                "\"জার্ভিস\" বললে কথা বলবে • লিখলে শুধু লেখা"
            uiState.isWakeWordListening && uiState.isAlwaysOnServiceActive ->
                "Say \"Jarvis\" to talk • Typing is text-only"
            uiState.isWakeWordListening && isBn -> "\"জার্ভিস\" বলুন (লিখলে শুধু লেখা)"
            uiState.isWakeWordListening -> "Say \"Jarvis\" to start voice talk"
            isBn -> "মাইকে বা \"জার্ভিস\" বলুন • লিখলে শুধু লেখা"
            else -> stringResource(R.string.status_idle)
        }
        AssistantStatus.LISTENING -> uiState.partialTranscript.ifBlank {
            if (uiState.isVoiceConversationActive) {
                if (isBn) "শুনছি… কথা বলুন (থামতে \"থামো\" বলুন)" else "Listening… (say \"Stop\" anytime)"
            } else {
                if (isBn) "শুনছি… আপনার কথা বলুন" else stringResource(R.string.status_listening)
            }
        }
        AssistantStatus.THINKING -> uiState.statusDetailText.ifBlank {
            if (isBn) "জার্ভিস ভাবছে ও যাচাই করছে…" else stringResource(R.string.status_thinking)
        }
        AssistantStatus.SPEAKING -> if (isBn) "জার্ভিস বলছে…" else stringResource(R.string.status_speaking)
        AssistantStatus.AWAITING_CONFIRMATION -> if (isBn) "আপনার অনুমতির অপেক্ষায়" else stringResource(R.string.status_awaiting_confirm)
    }

    val isFemaleVoice = VoicePipeline.isFemaleVoice(uiState.preferences.voiceName)
    val showHeroOrb = !compact ||
        uiState.messages.size <= 2 ||
        uiState.isVoiceConversationActive ||
        uiState.assistantStatus != AssistantStatus.IDLE

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = 0.85f,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
    ) {
        if (showHeroOrb) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                JarvisOrb(
                    status = uiState.assistantStatus,
                    rmsLevel = uiState.rmsLevel,
                    onClick = onOrbClick,
                    orbSize = if (compact) 98.dp else 144.dp
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    VoiceGenderPill(
                        isBn = isBn,
                        isFemaleVoice = isFemaleVoice,
                        onClick = onToggleVoiceGender
                    )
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
        } else {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                shadowElevation = 1.dp,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    JarvisOrb(
                        status = uiState.assistantStatus,
                        rmsLevel = uiState.rmsLevel,
                        onClick = onOrbClick,
                        orbSize = 42.dp
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    VoiceGenderPill(
                        isBn = isBn,
                        isFemaleVoice = isFemaleVoice,
                        onClick = onToggleVoiceGender
                    )
                }
            }
        }
    }
}

@Composable
private fun VoiceGenderPill(
    isBn: Boolean,
    isFemaleVoice: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.62f),
        shape = RoundedCornerShape(50),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .testTag("quick_voice_toggle_pill")
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.RecordVoiceOver,
                contentDescription = if (isBn) "কণ্ঠ পরিবর্তন করুন" else "Switch voice",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = if (isBn) {
                    if (isFemaleVoice) "মেয়ের কণ্ঠ" else "ছেলের কণ্ঠ"
                } else {
                    if (isFemaleVoice) "Female" else "Male"
                },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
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
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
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
                text = if (isSpeaking) {
                    if (isBn) "থামুন" else "Stop"
                } else {
                    if (isBn) "কথা বন্ধ" else "End Talk"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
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
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.75f)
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
    listState: LazyListState,
    onImproveReply: (String) -> Unit,
    onReplayMessage: (String) -> Unit,
    onCopyMessage: (String) -> Unit,
    onOpenExportPicker: (String, String?) -> Unit,
    onSaveImageToGallery: (String) -> Unit,
    onShareDocumentImage: (String) -> Unit,
    onReattachForEdit: (String) -> Unit,
    onOpenImageViewer: (String) -> Unit,
    onPickFileToConvert: () -> Unit,
    onPickPhotoToEdit: () -> Unit,
    onOpenDocStudio: () -> Unit,
    onPrefillResearch: () -> Unit,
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
                    shadowElevation = if (msg.isUser) 0.dp else 1.5.dp,
                    modifier = Modifier.widthIn(max = 342.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 15.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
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
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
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
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.MoreHoriz,
                                                contentDescription = if (isBn) "আরও অপশন" else "More actions",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(14.dp)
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

        if (messages.size <= 2) {
            item(key = "quick_tools_bento") {
                QuickCapabilitiesBentoGrid(
                    isBn = isBn,
                    onPickFileToConvert = onPickFileToConvert,
                    onPickPhotoToEdit = onPickPhotoToEdit,
                    onPrefillResearch = onPrefillResearch,
                    onOpenDocStudio = onOpenDocStudio
                )
            }
        }
    }
}

@Composable
private fun QuickCapabilitiesBentoGrid(
    isBn: Boolean,
    onPickFileToConvert: () -> Unit,
    onPickPhotoToEdit: () -> Unit,
    onPrefillResearch: () -> Unit,
    onOpenDocStudio: () -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .testTag("quick_tools_bento")
    ) {
        Text(
            text = if (isBn) "দ্রুত টুলস ও স্মার্ট সুবিধা" else "Quick Smart Tools",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QuickBentoCard(
                icon = Icons.Rounded.AttachFile,
                accentColor = MaterialTheme.colorScheme.primary,
                title = if (isBn) "ফাইল / PDF রূপান্তর" else "Convert File / PDF",
                subtitle = if (isBn) "Word, Excel ও PDF বানান" else "To Word, Excel & PDF",
                onClick = onPickFileToConvert,
                modifier = Modifier
                    .weight(1f)
                    .testTag("bento_convert_file")
            )
            QuickBentoCard(
                icon = Icons.Rounded.AutoFixHigh,
                accentColor = MaterialTheme.colorScheme.secondary,
                title = if (isBn) "কাগজ ও ছবি এডিট" else "Edit Official Paper",
                subtitle = if (isBn) "নাম, তথ্য ও বানান ঠিক করুন" else "Fix info, spelling & errors",
                onClick = onPickPhotoToEdit,
                modifier = Modifier
                    .weight(1f)
                    .testTag("bento_edit_paper")
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QuickBentoCard(
                icon = Icons.Rounded.AutoAwesome,
                accentColor = MaterialTheme.colorScheme.tertiary,
                title = if (isBn) "গুগল রিসার্চ ও তথ্য" else "Verified Research",
                subtitle = if (isBn) "যাচাইকৃত নির্ভুল উত্তর পান" else "Double-checked accurate answers",
                onClick = onPrefillResearch,
                modifier = Modifier
                    .weight(1f)
                    .testTag("bento_research")
            )
            QuickBentoCard(
                icon = Icons.Rounded.Description,
                accentColor = MaterialTheme.colorScheme.primary,
                title = if (isBn) "ডকুমেন্ট স্টুডিও" else "Document Studio",
                subtitle = if (isBn) "আবেদন, চিঠি ও হিসাব শিট" else "Letters, notices & sheets",
                onClick = onOpenDocStudio,
                modifier = Modifier
                    .weight(1f)
                    .testTag("bento_doc_studio")
            )
        }
    }
}

@Composable
private fun QuickBentoCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accentColor: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        shadowElevation = 1.5.dp,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                color = accentColor.copy(alpha = 0.12f),
                shape = CircleShape,
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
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
    }
}

@Composable
private fun CompactBubbleAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
                    .heightIn(max = 260.dp)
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
private fun QuickVoiceSuggestions(
    isBn: Boolean,
    suggestedFollowUps: List<String>,
    onOpenDocStudio: () -> Unit,
    onChipClick: (String) -> Unit
) {
    val staticSuggestions = remember(isBn) {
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

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AssistChip(
            onClick = onOpenDocStudio,
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.AutoFixHigh,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(15.dp)
                )
            },
            label = {
                Text(
                    text = if (isBn) "সব সুবিধা ও স্টুডিও" else "All Tools & Studio",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            },
            colors = AssistChipDefaults.assistChipColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                labelColor = MaterialTheme.colorScheme.onSecondaryContainer
            ),
            border = null,
            shape = RoundedCornerShape(50),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("doc_studio_chip")
        )

        suggestedFollowUps.forEachIndexed { idx, followUp ->
            AssistChip(
                onClick = { onChipClick(followUp) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                },
                label = {
                    Text(
                        text = followUp,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                    labelColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                border = null,
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("suggested_followup_chip_$idx")
            )
        }

        staticSuggestions.forEachIndexed { idx, prompt ->
            AssistChip(
                onClick = { onChipClick(prompt) },
                label = {
                    Text(
                        text = prompt,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium
                    )
                },
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    labelColor = MaterialTheme.colorScheme.onSurface
                ),
                border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("quick_prompt_chip_$idx")
            )
        }
    }
}

@Composable
private fun AttachedImageStrip(
    uriString: String?,
    fileName: String?,
    mimeType: String?,
    isBn: Boolean,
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
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.60f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("attached_photo_preview")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (thumbnail != null) {
                            Image(
                                bitmap = thumbnail!!,
                                contentDescription = if (isBn) "সংযুক্ত কাগজ বা ছবি" else "Attached photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                        } else {
                            Surface(
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.size(46.dp)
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
                                        modifier = Modifier.size(26.dp)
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
                            Text(
                                text = if (isBn) {
                                    "এক ট্যাপে Word, Excel ও PDF বানাতে বা বিশ্লেষণ করতে নিচে চাপুন"
                                } else {
                                    "Convert to Word, Excel, or PDF in one tap below"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        IconButton(
                            onClick = onClear,
                            modifier = Modifier.testTag("clear_attached_photo_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = if (isBn) "ফাইল সরান" else "Remove attachment",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Button(
                            onClick = { onConvertTo(DocumentExportFormat.WORD) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("convert_to_word_button")
                        ) {
                            Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Word",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Button(
                            onClick = { onConvertTo(DocumentExportFormat.EXCEL) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("convert_to_excel_button")
                        ) {
                            Icon(Icons.Rounded.TableChart, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Excel",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Button(
                            onClick = { onConvertTo(DocumentExportFormat.PDF) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("convert_to_pdf_button")
                        ) {
                            Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "PDF",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = onOpenEditDialog,
                            modifier = Modifier
                                .weight(1.1f)
                                .testTag("edit_photo_paper_button")
                        ) {
                            Text(
                                text = if (isBn) "নাম/তথ্য এডিট" else "Edit Info",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = onCheckMistakes,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("check_photo_mistakes_button")
                        ) {
                            Text(
                                text = if (isBn) "ভুল ধরো" else "Fix Errors",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = onQuickAnalyze,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_analyze_photo_button")
                        ) {
                            Text(
                                text = if (isBn) "পড়ে শোনাও" else "Read",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InputDock(
    draftText: String,
    onDraftChange: (String) -> Unit,
    isBn: Boolean,
    isListening: Boolean,
    isThinking: Boolean,
    hasAttachment: Boolean,
    onMicClick: () -> Unit,
    onPickPhotoClick: () -> Unit,
    onPickFileClick: () -> Unit,
    onSend: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        shape = RoundedCornerShape(28.dp),
        shadowElevation = 3.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            IconButton(
                onClick = onPickPhotoClick,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("attach_photo_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.AddPhotoAlternate,
                    contentDescription = "Attach paper or photo",
                    tint = if (hasAttachment) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(21.dp)
                )
            }

            IconButton(
                onClick = onPickFileClick,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("attach_file_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.AttachFile,
                    contentDescription = "Attach any file or PDF",
                    tint = if (hasAttachment) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }

            OutlinedTextField(
                value = draftText,
                onValueChange = onDraftChange,
                placeholder = {
                    Text(
                        text = if (isBn) "জার্ভিসকে লিখুন…" else "Message Jarvis…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend() }),
                modifier = Modifier
                    .weight(1f)
                    .testTag("command_text_input")
            )

            IconButton(
                onClick = onMicClick,
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = if (isListening) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                    contentColor = if (isListening) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("dock_mic_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = "Voice microphone",
                    modifier = Modifier.size(21.dp)
                )
            }

            FilledIconButton(
                onClick = onSend,
                enabled = (draftText.isNotBlank() || hasAttachment) && !isThinking,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .size(44.dp)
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

@Composable
private fun EditPaperPromptDialog(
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
private fun DocumentStudioDialog(
    isBn: Boolean,
    hasAttachment: Boolean,
    onPickFileToConvert: () -> Unit,
    onAttachPhotoAndEdit: () -> Unit,
    onRunCommand: (String) -> Unit,
    onPrefillCommand: (String) -> Unit,
    onClearChat: () -> Unit,
    onDismiss: () -> Unit
) {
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
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (isBn) {
                        "ফাইল/PDF/ছবি রূপান্তর ও সরকারি বা অফিসিয়াল কাগজ এডিট:"
                    } else {
                        "Convert files/PDF/photos or edit official documents:"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )

                StudioActionRow(
                    icon = Icons.Rounded.AttachFile,
                    title = if (isBn) {
                        "যেকোনো ফাইল / PDF / ছবি → Word, Excel ও PDF"
                    } else {
                        "Any File / PDF / Photo → Word, Excel & PDF"
                    },
                    onClick = onPickFileToConvert
                )

                StudioActionRow(
                    icon = Icons.Rounded.AddPhotoAlternate,
                    title = if (isBn) {
                        if (hasAttachment) "সংযুক্ত কাগজের নাম/ঠিকানা এডিট করুন" else "কাগজ বা অফিসিয়াল ডকুমেন্টের ছবি এডিট করুন"
                    } else {
                        "Edit Paper / Official Document Photo"
                    },
                    onClick = onAttachPhotoAndEdit
                )

                StudioActionRow(
                    icon = Icons.Rounded.Description,
                    title = if (isBn) "অফিসিয়াল ছুটির আবেদনপত্র → Word (.docx)" else "Draft Official Leave Letter → Word",
                    onClick = {
                        onRunCommand(
                            if (isBn) "একটি আনুষ্ঠানিক অফিসিয়াল ছুটির আবেদনপত্র বাংলায় লিখে Microsoft Word ফাইল করে দাও।"
                            else "Write a formal office leave application and export it as a Microsoft Word file."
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
                    icon = Icons.Rounded.PictureAsPdf,
                    title = if (isBn) "অফিসিয়াল চিঠি / প্রত্যয়নপত্র → PDF" else "Draft Official Notice / Letter → PDF",
                    onClick = {
                        onRunCommand(
                            if (isBn) "একটি সুন্দর অফিসিয়াল প্রত্যয়নপত্র বা নোটিশ বাংলায় লিখে PDF ফাইল বানিয়ে দাও।"
                            else "Write a formal certificate or official notice and export it as PDF."
                        )
                    }
                )

                StudioActionRow(
                    icon = Icons.Rounded.TableChart,
                    title = if (isBn) "মাসিক হিসাব / খরচের তালিকা → Excel (.xlsx)" else "Expense / Inventory Sheet → Excel",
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
private fun StudioActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
private fun ExportFormatPickerDialog(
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
                    title = if (isBn) "Microsoft Word (.docx)" else "Microsoft Word (.docx)",
                    onClick = { onSelectFormat(DocumentExportFormat.WORD) }
                )
                StudioActionRow(
                    icon = Icons.Rounded.TableChart,
                    title = if (isBn) "Microsoft Excel (.xlsx)" else "Microsoft Excel (.xlsx)",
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
private fun FullScreenImageViewerDialog(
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
