package com.example.service

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.PowerManager
import android.os.SystemClock
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.actions.AttachedDocumentPayload
import com.example.actions.DeviceActionExecutor
import com.example.actions.DeviceActionType
import com.example.actions.DocumentExportFormat
import com.example.actions.DocumentExportHelper
import com.example.actions.ExportedDocumentResult
import com.example.ai.ConversationTurn
import com.example.ai.JarvisAiService
import com.example.ai.JarvisIntentType
import com.example.ai.JarvisStructuredDecision
import com.example.ai.PendingConfirmationContext
import com.example.data.local.AssistantMemoryEntity
import com.example.data.local.ChatMessageEntity
import com.example.data.local.EventType
import com.example.data.local.InboxEventEntity
import com.example.data.local.JarvisDatabase
import com.example.data.local.MemoryCategory
import com.example.data.preferences.JarvisPreferences
import com.example.data.preferences.UserPreferencesRepository
import com.example.data.repository.AssistantMemoryRepository
import com.example.data.repository.InboxRepository
import com.example.R
import com.example.firebase.getFirebaseProjectId
import com.example.firebase.getOrCreateDebugToken
import com.example.firebase.isUsingDebugAppCheckProvider
import com.example.ui.AssistantStatus
import com.example.ui.JarvisUiState
import com.example.update.AppUpdateCheckResult
import com.example.update.AppUpdateChecker
import com.example.update.AppUpdateInfo
import com.example.voice.VoicePipeline
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "JarvisCoordinator"

class JarvisCoordinator private constructor(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val database = JarvisDatabase.getInstance(appContext)
    private val inboxRepository = InboxRepository(database.inboxEventDao())
    private val memoryRepository = AssistantMemoryRepository(
        database.chatMessageDao(),
        database.assistantMemoryDao()
    )
    private val preferencesRepository = UserPreferencesRepository(appContext)
    private val voicePipeline = VoicePipeline(appContext)
    private val actionExecutor = DeviceActionExecutor(appContext)
    private val aiService = JarvisAiService(appContext)

    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val cpuWakeLock: PowerManager.WakeLock? = powerManager?.newWakeLock(
        PowerManager.PARTIAL_WAKE_LOCK,
        "JarvisVoice::InteractionLock"
    )?.apply { setReferenceCounted(false) }

    private val _isThinking = MutableStateFlow(false)
    private val _pendingConfirmation = MutableStateFlow<PendingConfirmationContext?>(null)
    private val _isNotificationAccess = MutableStateFlow(false)
    private val _hasMicPermission = MutableStateFlow(false)
    private val _hasContactsPermission = MutableStateFlow(false)
    private val _isFlashlightOn = MutableStateFlow(false)
    private val _batteryPercent = MutableStateFlow(actionExecutor.getBatteryPercentage())
    private val _isAlwaysOnServiceActive = MutableStateFlow(false)
    private val _prefillDraftText = MutableStateFlow<String?>(null)
    private val _pendingAttachmentUri = MutableStateFlow<String?>(null)
    private val _pendingAttachmentName = MutableStateFlow<String?>(null)
    private val _pendingAttachmentMime = MutableStateFlow<String?>(null)
    private val _suggestedFollowUps = MutableStateFlow<List<String>>(emptyList())
    private val _isEditingDocument = MutableStateFlow(false)
    private val _statusDetailText = MutableStateFlow("")
    private val _lastExportedFile = MutableStateFlow<ExportedDocumentResult?>(null)
    private val _selectedDocumentFontId = MutableStateFlow("AUTO")
    private val _selectedPaperPresetId = MutableStateFlow("AUTO")
    private val _toastMessage = MutableStateFlow<String?>(null)
    private val _appCheckDebugToken = MutableStateFlow<String?>(null)
    private val _firebaseProjectId = MutableStateFlow("")
    private val _showAppCheckHelpDialog = MutableStateFlow(false)
    private val _appUpdateAvailable = MutableStateFlow<AppUpdateInfo?>(null)
    private val _showAppUpdateDialog = MutableStateFlow(false)
    private val _isCheckingAppUpdate = MutableStateFlow(false)
    private val _errorMessage = MutableStateFlow<String?>(null)
    private val installedVersionLabel =
        "v${AppUpdateChecker.getInstalledVersionName()} (${AppUpdateChecker.getInstalledVersionCode()})"

    @Volatile
    private var isUiInForeground = false
    @Volatile
    private var latestRequestedVoiceName: String? = null
    private val _isVoiceConversationActive = MutableStateFlow(false)
    @Volatile
    private var consecutiveSilentTurns = 0
    @Volatile
    private var isManualSingleMicTap = false
    @Volatile
    private var lastUpdateCheckElapsedMs = 0L
    @Volatile
    private var dismissedUpdateInSessionKey = ""

    private val voiceStatusFlow = combine(
        voicePipeline.isListening,
        voicePipeline.isSpeaking,
        voicePipeline.rmsLevel,
        voicePipeline.partialTranscript,
        voicePipeline.isBengaliVoiceReady
    ) { listening, speaking, rms, partial, bnReady ->
        VoiceStatusSnapshot(listening, speaking, rms, partial, bnReady)
    }.combine(voicePipeline.isWakeWordListening) { snapshot, wakeListening ->
        snapshot.copy(wakeListening = wakeListening)
    }.combine(_isVoiceConversationActive) { snapshot, voiceChatActive ->
        snapshot.copy(voiceChatActive = voiceChatActive)
    }

    private val permissionsFlow = combine(
        _isNotificationAccess,
        _hasMicPermission,
        _hasContactsPermission,
        _isFlashlightOn,
        _batteryPercent
    ) { notifAccess, micPerm, contactsPerm, flashOn, batteryPct ->
        PermissionSnapshot(
            notifAccess = notifAccess,
            micPerm = micPerm,
            contactsPerm = contactsPerm,
            flashOn = flashOn,
            batteryPct = batteryPct,
            alwaysOnActive = false,
            prefill = null,
            attachmentUri = null,
            followUps = emptyList(),
            error = null
        )
    }.combine(_isAlwaysOnServiceActive) { snapshot, alwaysOn ->
        snapshot.copy(alwaysOnActive = alwaysOn)
    }.combine(_prefillDraftText) { snapshot, prefill ->
        snapshot.copy(prefill = prefill)
    }.combine(_pendingAttachmentUri) { snapshot, uri ->
        snapshot.copy(attachmentUri = uri)
    }.combine(_pendingAttachmentName) { snapshot, attName ->
        snapshot.copy(attachmentName = attName)
    }.combine(_pendingAttachmentMime) { snapshot, attMime ->
        snapshot.copy(attachmentMime = attMime)
    }.combine(_suggestedFollowUps) { snapshot, followUps ->
        snapshot.copy(followUps = followUps)
    }.combine(_isEditingDocument) { snapshot, editing ->
        snapshot.copy(isEditingDocument = editing)
    }.combine(_statusDetailText) { snapshot, detail ->
        snapshot.copy(statusDetailText = detail)
    }.combine(_lastExportedFile) { snapshot, exported ->
        snapshot.copy(lastExportedFile = exported)
    }.combine(_selectedDocumentFontId) { snapshot, fontId ->
        snapshot.copy(selectedDocumentFontId = fontId)
    }.combine(_selectedPaperPresetId) { snapshot, presetId ->
        snapshot.copy(selectedPaperPresetId = presetId)
    }.combine(_toastMessage) { snapshot, toast ->
        snapshot.copy(toastMessage = toast)
    }.combine(_appCheckDebugToken) { snapshot, token ->
        snapshot.copy(appCheckToken = token)
    }.combine(_firebaseProjectId) { snapshot, projId ->
        snapshot.copy(projectId = projId)
    }.combine(_showAppCheckHelpDialog) { snapshot, showHelp ->
        snapshot.copy(showAppCheckHelp = showHelp)
    }.combine(_appUpdateAvailable) { snapshot, updateInfo ->
        snapshot.copy(appUpdateInfo = updateInfo)
    }.combine(_showAppUpdateDialog) { snapshot, showUpdate ->
        snapshot.copy(showAppUpdateDialog = showUpdate)
    }.combine(_isCheckingAppUpdate) { snapshot, checkingUpdate ->
        snapshot.copy(isCheckingAppUpdate = checkingUpdate)
    }.combine(_errorMessage) { snapshot, error ->
        snapshot.copy(error = error)
    }

    private val dataSnapshotFlow = combine(
        memoryRepository.chatMessages,
        memoryRepository.memories,
        inboxRepository.allEvents,
        inboxRepository.unreadCount,
        preferencesRepository.preferencesFlow
    ) { msgs, mems, inbox, unread, prefs ->
        DataSnapshot(msgs, mems, inbox, unread, prefs)
    }

    val uiState: StateFlow<JarvisUiState> = combine(
        voiceStatusFlow,
        _isThinking,
        _pendingConfirmation,
        dataSnapshotFlow,
        permissionsFlow
    ) { voice, thinking, pending, data, perms ->
        val status = when {
            voice.listening -> AssistantStatus.LISTENING
            thinking -> AssistantStatus.THINKING
            voice.speaking -> AssistantStatus.SPEAKING
            pending != null -> AssistantStatus.AWAITING_CONFIRMATION
            else -> AssistantStatus.IDLE
        }

        JarvisUiState(
            assistantStatus = status,
            rmsLevel = voice.rms,
            partialTranscript = voice.partial,
            messages = data.msgs,
            memories = data.mems,
            pendingConfirmation = pending,
            inboxEvents = data.inbox,
            unreadCount = data.unread,
            preferences = data.prefs,
            isNotificationAccessEnabled = perms.notifAccess,
            hasMicPermission = perms.micPerm,
            hasContactsPermission = perms.contactsPerm,
            isFlashlightOn = perms.flashOn,
            batteryPercent = perms.batteryPct,
            isBengaliVoiceReady = voice.bnReady,
            isWakeWordListening = voice.wakeListening,
            isVoiceConversationActive = voice.voiceChatActive,
            isAlwaysOnServiceActive = perms.alwaysOnActive,
            prefillDraftText = perms.prefill,
            pendingAttachmentUri = perms.attachmentUri,
            pendingAttachmentName = perms.attachmentName,
            pendingAttachmentMime = perms.attachmentMime,
            suggestedFollowUps = perms.followUps,
            isEditingDocument = perms.isEditingDocument,
            statusDetailText = perms.statusDetailText,
            lastExportedFile = perms.lastExportedFile,
            selectedDocumentFontId = perms.selectedDocumentFontId,
            selectedPaperPresetId = perms.selectedPaperPresetId,
            toastMessage = perms.toastMessage,
            appCheckDebugToken = perms.appCheckToken,
            firebaseProjectId = perms.projectId,
            showAppCheckHelpDialog = perms.showAppCheckHelp,
            appUpdateAvailable = perms.appUpdateInfo,
            showAppUpdateDialog = perms.showAppUpdateDialog,
            isCheckingAppUpdate = perms.isCheckingAppUpdate,
            installedVersionLabel = installedVersionLabel,
            errorMessage = perms.error
        )
    }.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = JarvisUiState(installedVersionLabel = installedVersionLabel)
    )

    init {
        refreshSystemStates()
        seedWelcomeIfFirstLaunch()
        checkForAppUpdate(manual = false)
        scope.launch {
            preferencesRepository.preferencesFlow.collect { prefs ->
                val effectiveVoice = latestRequestedVoiceName ?: prefs.voiceName
                if (latestRequestedVoiceName != null && prefs.voiceName == latestRequestedVoiceName) {
                    latestRequestedVoiceName = null
                }
                voicePipeline.setVoiceName(effectiveVoice)
                voicePipeline.setSpeechRate(prefs.speechSpeed)
                voicePipeline.setLocale(prefs.languageCode)
                voicePipeline.setAssistantName(prefs.assistantName)
                syncWakeAndServiceState(prefs)
            }
        }
        scope.launch {
            NotificationLiveBus.events.collect { event ->
                val prefs = uiState.value.preferences
                val isBn = prefs.languageCode.startsWith("bn")
                val allowed = NotificationClassifier.isAllowedLiveNotification(
                    pkg = event.packageName,
                    appLabel = event.appLabel,
                    eventType = event.eventType,
                    isSelfTest = false
                )
                if (allowed &&
                    prefs.announceNotifications &&
                    prefs.speakReplies &&
                    !_isThinking.value &&
                    !_isVoiceConversationActive.value &&
                    !voicePipeline.isListening.value &&
                    !voicePipeline.isSpeaking.value
                ) {
                    val alertText = NotificationClassifier.formatVoiceAnnouncement(event, isBn)
                    if (!alertText.isNullOrBlank()) {
                        speakReply(JarvisAiService.convertSpokenNumbersToDigits(alertText), followUp = false)
                    }
                }
            }
        }
    }

    private fun seedWelcomeIfFirstLaunch() {
        scope.launch {
            val existing = memoryRepository.chatMessages.first()
            if (existing.isEmpty()) {
                val prefs = preferencesRepository.preferencesFlow.first()
                val isBn = prefs.languageCode.startsWith("bn")
                val botName = prefs.effectiveAssistantName(isBn)
                val userTitle = prefs.effectiveUserTitle(isBn)
                memoryRepository.appendChatMessage(
                    isUser = false,
                    text = if (isBn) {
                        "আসসালামু আলাইকুম $userTitle! আমি $botName। লিখে বা বাটনে কিছু জিজ্ঞেস করলে শুধু লিখিত উত্তর পাবেন—আর \"$botName\" বললে তখন থেকে আমি আপনার সাথে কথা বলব, যতক্ষণ না আপনি থামতে বলেন।"
                    } else {
                        "Assalamu Alaikum $userTitle! I'm $botName. Typed questions get written replies—say \"$botName\" whenever you want a live voice conversation."
                    },
                    tagLabel = "MEMORY ACTIVE"
                )
            }
        }
    }

    fun setAppInForeground(inForeground: Boolean) {
        isUiInForeground = inForeground
        val prefs = uiState.value.preferences
        if (inForeground) {
            refreshSystemStates()
            val existingUpdate = _appUpdateAvailable.value
            if (existingUpdate != null && existingUpdate.uniqueDismissKey != dismissedUpdateInSessionKey) {
                _showAppUpdateDialog.value = true
            }
            val nowMs = SystemClock.elapsedRealtime()
            val shouldRecheck = existingUpdate == null &&
                (lastUpdateCheckElapsedMs == 0L || (nowMs - lastUpdateCheckElapsedMs) >= 3 * 60_000L)
            if (shouldRecheck) {
                checkForAppUpdate(manual = false)
            }
        } else {
            if (!(prefs.wakeWordEnabled && prefs.alwaysOnBackground && _isAlwaysOnServiceActive.value)) {
                voicePipeline.pauseWakeWordListening()
            }
        }
    }

    fun onAlwaysOnServiceRunning(running: Boolean) {
        _isAlwaysOnServiceActive.value = running
        if (running) {
            syncWakeAndServiceState(uiState.value.preferences)
        }
    }

    fun refreshSystemStates() {
        val notifEnabled = JarvisNotificationListenerService.isNotificationListenerEnabled(appContext)
        _isNotificationAccess.value = notifEnabled
        if (notifEnabled) {
            JarvisNotificationListenerService.tryRebind(appContext)
        }
        _hasMicPermission.value = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        _hasContactsPermission.value = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        _batteryPercent.value = actionExecutor.getBatteryPercentage()
        refreshAppCheckDiagnostics()

        syncWakeAndServiceState(uiState.value.preferences)
    }

    private fun refreshAppCheckDiagnostics() {
        _firebaseProjectId.value = getFirebaseProjectId(appContext)
        _appCheckDebugToken.value = if (isUsingDebugAppCheckProvider(appContext)) {
            getOrCreateDebugToken(appContext)
        } else {
            null
        }
    }

    private fun syncWakeAndServiceState(prefs: JarvisPreferences) {
        val canListenMic = _hasMicPermission.value
        val wantAlwaysOn = prefs.wakeWordEnabled && prefs.alwaysOnBackground && canListenMic

        if (wantAlwaysOn) {
            if (isUiInForeground && !_isAlwaysOnServiceActive.value) {
                JarvisAlwaysOnService.start(appContext)
            }
        } else if (_isAlwaysOnServiceActive.value) {
            JarvisAlwaysOnService.stop(appContext)
        }

        val shouldRunWakeNow = prefs.wakeWordEnabled && canListenMic &&
            (isUiInForeground || _isAlwaysOnServiceActive.value) &&
            !_isVoiceConversationActive.value &&
            !_isThinking.value && !voicePipeline.isListening.value && !voicePipeline.isSpeaking.value

        if (shouldRunWakeNow) {
            startWakeWordMonitor(prefs.languageCode)
        } else if (!prefs.wakeWordEnabled || !canListenMic) {
            voicePipeline.pauseWakeWordListening()
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireInteractionWakeLock() {
        runCatching {
            cpuWakeLock?.let { lock ->
                if (!lock.isHeld) {
                    lock.acquire(10 * 60 * 1000L)
                }
            }
        }
    }

    private fun releaseInteractionWakeLock() {
        runCatching {
            cpuWakeLock?.let { lock ->
                if (lock.isHeld) {
                    lock.release()
                }
            }
        }
    }

    private fun startWakeWordMonitor(localeCode: String) {
        if (!_hasMicPermission.value) return
        if (!isUiInForeground && !_isAlwaysOnServiceActive.value) return

        voicePipeline.startWakeWordListening(
            localeTag = localeCode,
            onWakeWordDetected = { remainder ->
                acquireInteractionWakeLock()
                _isVoiceConversationActive.value = true
                consecutiveSilentTurns = 0
                if (!remainder.isNullOrBlank()) {
                    voicePipeline.playActivationChime {
                        submitUserInput(remainder, fromVoiceWake = true)
                    }
                } else {
                    greetWithSalamAndListen(localeCode)
                }
            },
            onWakeAudioBurst = { wavBytes ->
                aiService.detectWakeWordFromAudio(
                    wavBytes = wavBytes,
                    assistantName = uiState.value.preferences.assistantName
                )
            },
            onFatalError = { err ->
                _errorMessage.value = err
                if (!SpeechRecognizer.isRecognitionAvailable(appContext) && !_hasMicPermission.value) {
                    scope.launch { preferencesRepository.setWakeWordEnabled(false) }
                }
            }
        )
    }

    private fun greetWithSalamAndListen(localeCode: String) {
        val prefs = uiState.value.preferences
        val isBn = localeCode.startsWith("bn")
        val userTitle = prefs.effectiveUserTitle(isBn)
        val greeting = if (isBn) {
            "আসসালামু আলাইকুম $userTitle, আমি কীভাবে আপনাকে সাহায্য করতে পারি?"
        } else {
            "Assalamu Alaikum $userTitle, how can I help you?"
        }
        _isVoiceConversationActive.value = true
        consecutiveSilentTurns = 0
        scope.launch {
            memoryRepository.appendChatMessage(
                isUser = false,
                text = greeting,
                tagLabel = "VOICE CHAT ON"
            )
            voicePipeline.setLocale(localeCode)
            voicePipeline.setVoiceName(latestRequestedVoiceName ?: uiState.value.preferences.voiceName)
            voicePipeline.speak(greeting) {
                if (_isVoiceConversationActive.value) {
                    startVoiceListening(continuousTurn = true)
                } else {
                    releaseInteractionWakeLock()
                    val prefs = uiState.value.preferences
                    if (prefs.wakeWordEnabled && _hasMicPermission.value) {
                        startWakeWordMonitor(prefs.languageCode)
                    }
                }
            }
        }
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        scope.launch {
            preferencesRepository.setWakeWordEnabled(enabled)
            if (enabled && _hasMicPermission.value) {
                if (uiState.value.preferences.alwaysOnBackground && isUiInForeground) {
                    JarvisAlwaysOnService.start(appContext)
                }
                startWakeWordMonitor(uiState.value.preferences.languageCode)
            } else {
                voicePipeline.pauseWakeWordListening()
                JarvisAlwaysOnService.stop(appContext)
            }
        }
    }

    fun setAlwaysOnBackground(enabled: Boolean) {
        scope.launch {
            preferencesRepository.setAlwaysOnBackground(enabled)
            if (enabled && uiState.value.preferences.wakeWordEnabled && _hasMicPermission.value && isUiInForeground) {
                JarvisAlwaysOnService.start(appContext)
            } else if (!enabled) {
                JarvisAlwaysOnService.stop(appContext)
            }
        }
    }

    fun startVoiceListening(continuousTurn: Boolean = false) {
        refreshSystemStates()
        if (!_hasMicPermission.value) {
            _isVoiceConversationActive.value = false
            val isBn = uiState.value.preferences.languageCode.startsWith("bn")
            _errorMessage.value = if (isBn) {
                "কথা বলার জন্য মাইক্রোফোন অনুমতি দিন।"
            } else {
                "Please grant microphone permission to speak."
            }
            releaseInteractionWakeLock()
            return
        }
        _errorMessage.value = null
        _isVoiceConversationActive.value = true
        isManualSingleMicTap = !continuousTurn
        if (!continuousTurn) {
            consecutiveSilentTurns = 0
        }
        acquireInteractionWakeLock()
        val locale = uiState.value.preferences.languageCode
        voicePipeline.startListening(
            localeTag = locale,
            continuousSession = continuousTurn || _isVoiceConversationActive.value,
            onTextResult = { recognizedText ->
                isManualSingleMicTap = false
                consecutiveSilentTurns = 0
                submitUserInput(recognizedText, fromVoiceWake = true)
            },
            onAudioResult = { wavBytes ->
                submitUserAudio(wavBytes)
            },
            onSilentTimeout = {
                if (_isVoiceConversationActive.value && consecutiveSilentTurns < 2) {
                    consecutiveSilentTurns++
                    startVoiceListening(continuousTurn = true)
                } else {
                    val wasManual = isManualSingleMicTap
                    isManualSingleMicTap = false
                    _isVoiceConversationActive.value = false
                    consecutiveSilentTurns = 0
                    if (wasManual) {
                        val prefsNow = uiState.value.preferences
                        val isBn = prefsNow.languageCode.startsWith("bn")
                        val userTitle = prefsNow.effectiveUserTitle(isBn)
                        _errorMessage.value = if (isBn) {
                            "স্পষ্ট কথা শোনা যায়নি $userTitle, আরেকটু কাছে বলুন বা নিচে লিখুন।"
                        } else {
                            "Didn't catch speech clearly, $userTitle. Try speaking a bit closer or type below."
                        }
                    }
                    releaseInteractionWakeLock()
                    val prefs = uiState.value.preferences
                    if (prefs.wakeWordEnabled && _hasMicPermission.value) {
                        startWakeWordMonitor(prefs.languageCode)
                    }
                }
            },
            onError = { errMsg ->
                if (errMsg.isNotBlank()) {
                    _errorMessage.value = errMsg
                }
                _isVoiceConversationActive.value = false
                consecutiveSilentTurns = 0
                releaseInteractionWakeLock()
                val prefs = uiState.value.preferences
                if (prefs.wakeWordEnabled && _hasMicPermission.value) {
                    startWakeWordMonitor(prefs.languageCode)
                }
            }
        )
    }

    fun stopVoiceListening() {
        _isVoiceConversationActive.value = false
        consecutiveSilentTurns = 0
        voicePipeline.stopListening()
        releaseInteractionWakeLock()
        val prefs = uiState.value.preferences
        if (prefs.wakeWordEnabled && _hasMicPermission.value) {
            startWakeWordMonitor(prefs.languageCode)
        }
    }

    fun stopSpeaking() {
        _isVoiceConversationActive.value = false
        consecutiveSilentTurns = 0
        voicePipeline.stopSpeaking()
        releaseInteractionWakeLock()
        val prefs = uiState.value.preferences
        if (prefs.wakeWordEnabled && _hasMicPermission.value) {
            startWakeWordMonitor(prefs.languageCode)
        }
    }

    fun endVoiceConversation() {
        _isVoiceConversationActive.value = false
        consecutiveSilentTurns = 0
        voicePipeline.stopListening()
        voicePipeline.stopSpeaking()
        releaseInteractionWakeLock()
        val prefs = uiState.value.preferences
        if (prefs.wakeWordEnabled && _hasMicPermission.value) {
            startWakeWordMonitor(prefs.languageCode)
        }
    }

    fun requestBriefingNow() {
        val isBn = uiState.value.preferences.languageCode.startsWith("bn")
        val prompt = if (isBn) "কী খবর? কোনো কল বা মেসেজ আসছে?" else "What's new? Any missed calls or messages?"
        submitUserInput(prompt)
    }

    fun readSpecificEventNow(event: InboxEventEntity) {
        val isBn = uiState.value.preferences.languageCode.startsWith("bn")
        val prompt = if (isBn) {
            "${event.senderName}-এর ${event.appLabel} বার্তাটি পড়ে শোনাও।"
        } else {
            "Read the ${event.appLabel} alert from ${event.senderName}."
        }
        scope.launch {
            memoryRepository.appendChatMessage(isUser = true, text = prompt)
            val reply = if (isBn) {
                "${event.senderName} (${event.appLabel}) থেকে এসেছে: ${event.messageBody}"
            } else {
                "From ${event.senderName} via ${event.appLabel}: ${event.messageBody}"
            }
            inboxRepository.markAsRead(listOf(event.id))
            _pendingConfirmation.value = null
            memoryRepository.appendChatMessage(isUser = false, text = reply, tagLabel = "READ ALOUD")
            speakReply(reply, followUp = false)
        }
    }

    fun startCorrectionForReply(replyText: String) {
        val isBn = uiState.value.preferences.languageCode.startsWith("bn")
        val prefix = if (isBn) {
            "আগের উত্তরটা উন্নত করো (\"${replyText.take(45)}...\"): পরের বার থেকে "
        } else {
            "Improve your previous reply (\"${replyText.take(45)}...\"): next time "
        }
        _prefillDraftText.value = prefix
    }

    fun prefillReplyForEvent(event: InboxEventEntity) {
        val isBn = uiState.value.preferences.languageCode.startsWith("bn")
        _prefillDraftText.value = if (isBn) {
            "${event.senderName} (${event.appLabel})-কে উত্তর দাও: "
        } else {
            "Reply to ${event.senderName} on ${event.appLabel}: "
        }
    }

    fun speakMessageReplay(text: String) {
        if (text.isBlank()) return
        val prefs = uiState.value.preferences
        voicePipeline.stopSpeaking()
        voicePipeline.setLocale(prefs.languageCode)
        voicePipeline.setVoiceName(latestRequestedVoiceName ?: prefs.voiceName)
        acquireInteractionWakeLock()
        voicePipeline.speak(text) {
            releaseInteractionWakeLock()
            if (prefs.wakeWordEnabled && _hasMicPermission.value) {
                startWakeWordMonitor(prefs.languageCode)
            }
        }
    }

    fun copyTextToClipboard(text: String) {
        if (text.isBlank()) return
        val isBn = uiState.value.preferences.languageCode.startsWith("bn")
        actionExecutor.execute(DeviceActionType.COPY_TO_CLIPBOARD, text, isBn)
    }

    fun attachImageUri(uriString: String?) {
        attachDocumentUri(uriString)
    }

    fun attachDocumentUri(uriString: String?) {
        val clean = uriString?.takeIf { it.isNotBlank() }
        if (clean == null) {
            clearAttachedImage()
            return
        }
        _pendingAttachmentUri.value = clean
        scope.launch {
            val (name, mime) = withContext(Dispatchers.IO) {
                DocumentExportHelper.resolveAttachmentInfo(appContext, clean)
            }
            if (_pendingAttachmentUri.value == clean) {
                _pendingAttachmentName.value = name
                _pendingAttachmentMime.value = mime
            }
        }
    }

    fun clearAttachedImage() {
        _pendingAttachmentUri.value = null
        _pendingAttachmentName.value = null
        _pendingAttachmentMime.value = null
    }

    fun consumePrefillDraft() {
        _prefillDraftText.value = null
    }

    fun confirmPendingAction() {
        if (_pendingConfirmation.value == null) return
        val isBn = uiState.value.preferences.languageCode.startsWith("bn")
        val confirmText = if (isBn) "হ্যাঁ, করে দিন" else "Yes, proceed"
        submitUserInput(confirmText)
    }

    fun cancelPendingAction() {
        val pending = _pendingConfirmation.value ?: return
        val isBn = uiState.value.preferences.languageCode.startsWith("bn")
        val wasVoiceChat = _isVoiceConversationActive.value
        _pendingConfirmation.value = null
        val userCancel = if (isBn) "না, থাক" else "No, cancel"
        val reply = if (isBn) "ঠিক আছে, '${pending.description}' বাতিল করা হলো।" else "Okay, skipped '${pending.description}'."
        scope.launch {
            memoryRepository.appendChatMessage(isUser = true, text = userCancel)
            memoryRepository.appendChatMessage(isUser = false, text = reply, tagLabel = "CANCELLED")
            if (wasVoiceChat) {
                speakReply(reply, followUp = true)
            }
        }
    }

    private fun isPureWakeCall(
        text: String,
        customAssistantName: String = uiState.value.preferences.assistantName
    ): Boolean {
        val normalized = text.trim()
            .lowercase(java.util.Locale.ROOT)
            .trimEnd('?', '!', '।', '.', ',')
            .trim()
        if (normalized.isEmpty()) return false
        val (wakeMatched, wakeRemainder) = VoicePipeline.extractAfterCustomWakeWord(normalized, customAssistantName)
        if (wakeMatched && wakeRemainder.isNullOrBlank()) {
            return true
        }
        val customClean = customAssistantName.trim().lowercase(java.util.Locale.ROOT)
        if (customClean.isNotEmpty() && !VoicePipeline.isDefaultJarvisName(customClean)) {
            val customPureCalls = setOf(
                customClean,
                "ও $customClean", "এই $customClean", "হেই $customClean",
                "হে $customClean", "হ্যালো $customClean", "হাই $customClean",
                "hey $customClean", "hi $customClean", "hello $customClean", "ok $customClean"
            )
            return normalized in customPureCalls
        }
        val pureCalls = setOf(
            "জার্ভিস", "জারভিস", "জার্বিস", "যারভিস", "যার বিষ", "ও জার্ভিস",
            "হেই জার্ভিস", "হে জার্ভিস", "হ্যালো জার্ভিস", "হাই জার্ভিস",
            "jarvis", "hey jarvis", "hi jarvis", "hello jarvis", "ok jarvis"
        )
        return normalized in pureCalls
    }

    private fun isStopVoiceConversationPhrase(
        text: String,
        customAssistantName: String = uiState.value.preferences.assistantName
    ): Boolean {
        val normalized = text.trim()
            .lowercase(java.util.Locale.ROOT)
            .trimEnd('?', '!', '।', '.', ',')
            .trim()
        if (normalized.isEmpty()) return false
        val customClean = customAssistantName.trim().lowercase(java.util.Locale.ROOT)
        val exactStops = buildSet {
            addAll(
                listOf(
                    "থামো", "থাম", "থামুন", "এখন থামো", "জার্ভিস থামো", "জারভিস থামো",
                    "চুপ", "চুপ করো", "চুপ কর", "চুপ থাকো", "চুপ হও", "নীরব হও",
                    "কথা বন্ধ", "কথা বন্ধ করো", "কথা বলা বন্ধ করো", "কথা বলো না",
                    "আর কথা বলো না", "কথা বলতে হবে না", "কথা বলতে না", "কথা বলতে মানা",
                    "এখন আর কথা বলো না", "ভয়েস বন্ধ করো", "কথোপকথন বন্ধ করো",
                    "থাক এখন", "ব্যাস থাক", "এখন রাখি", "পরে কথা হবে", "বিদায়", "বাই",
                    "বাই জার্ভিস", "আল্লাহ হাফেজ",
                    "stop", "stop talking", "stop speaking", "stop listening", "stop jarvis",
                    "be quiet", "shut up", "quiet", "quiet please", "mute",
                    "end conversation", "end chat", "stop conversation", "stop voice chat",
                    "that's all", "thats all", "no more talking", "bye", "bye jarvis", "goodbye"
                )
            )
            if (customClean.isNotEmpty()) {
                add("$customClean থামো")
                add("$customClean থাম")
                add("$customClean থামুন")
                add("বাই $customClean")
                add("stop $customClean")
                add("bye $customClean")
            }
        }
        if (normalized in exactStops) return true
        val partialStops = listOf(
            "কথা বন্ধ", "কথা বলা বন্ধ", "কথা বলো না", "কথা বলতে মানা",
            "কথা বলতে হবে না", "ভয়েস বন্ধ", "চুপ করো", "চুপ থাকো",
            "stop talking", "stop speaking", "end conversation", "stop conversation",
            "be quiet", "shut up", "no more talking"
        )
        return partialStops.any { normalized.contains(it) }
    }

    fun submitUserInput(rawText: String, fromVoiceWake: Boolean = false) {
        val userText = rawText.trim()
        val pendingUri = _pendingAttachmentUri.value
        if ((userText.isEmpty() && pendingUri == null) || _isThinking.value) return

        voicePipeline.stopSpeaking()
        _errorMessage.value = null
        _batteryPercent.value = actionExecutor.getBatteryPercentage()
        if (fromVoiceWake) {
            acquireInteractionWakeLock()
            _isVoiceConversationActive.value = true
            consecutiveSilentTurns = 0
        }

        val currentPrefs = uiState.value.preferences
        val isBnCurrent = currentPrefs.languageCode.startsWith("bn")
        val botNameNow = currentPrefs.effectiveAssistantName(isBnCurrent)
        val userTitleNow = currentPrefs.effectiveUserTitle(isBnCurrent)

        if (fromVoiceWake && pendingUri == null && isStopVoiceConversationPhrase(userText)) {
            val closing = if (isBnCurrent) {
                "ঠিক আছে $userTitleNow, কথা বন্ধ করলাম। আবার কথা বলতে চাইলে শুধু $botNameNow বলবেন।"
            } else {
                "Okay $userTitleNow, ending voice chat. Just say $botNameNow whenever you want to talk again."
            }
            _isVoiceConversationActive.value = false
            _pendingConfirmation.value = null
            _suggestedFollowUps.value = emptyList()
            scope.launch {
                memoryRepository.appendChatMessage(isUser = true, text = userText)
                memoryRepository.appendChatMessage(
                    isUser = false,
                    text = closing,
                    tagLabel = "VOICE STOPPED"
                )
                speakReply(closing, followUp = false)
            }
            return
        }

        if (pendingUri == null && isPureWakeCall(userText)) {
            val greeting = if (isBnCurrent) {
                "আসসালামু আলাইকুম $userTitleNow, আমি কীভাবে আপনাকে সাহায্য করতে পারি?"
            } else {
                "Assalamu Alaikum $userTitleNow, how can I help you?"
            }
            _suggestedFollowUps.value = emptyList()
            scope.launch {
                memoryRepository.appendChatMessage(isUser = true, text = userText)
                memoryRepository.appendChatMessage(
                    isUser = false,
                    text = greeting,
                    tagLabel = if (fromVoiceWake) "VOICE CHAT ON" else "TEXT MODE"
                )
                if (fromVoiceWake) {
                    speakReply(greeting, followUp = true)
                }
            }
            return
        }

        val attachedName = _pendingAttachmentName.value
        val attachedMime = _pendingAttachmentMime.value
        clearAttachedImage()
        val isBnNow = uiState.value.preferences.languageCode.startsWith("bn")
        val loggedUserText = when {
            pendingUri != null -> {
                val label = when {
                    attachedMime == "application/pdf" || attachedName?.endsWith(".pdf", true) == true ->
                        if (isBnNow) "PDF: ${attachedName ?: "ফাইল"}" else "PDF: ${attachedName ?: "file"}"
                    attachedMime?.startsWith("image/") == true ->
                        if (isBnNow) "ছবি সংযুক্ত" else "Photo attached"
                    !attachedName.isNullOrBlank() ->
                        if (isBnNow) "ফাইল: $attachedName" else "File: $attachedName"
                    else ->
                        if (isBnNow) "ফাইল সংযুক্ত" else "File attached"
                }
                if (userText.isNotEmpty()) "[$label] $userText" else "[$label]"
            }
            else -> userText
        }

        scope.launch {
            _isThinking.value = true
            var payload: AttachedDocumentPayload? = null
            var decodedBitmap: Bitmap? = null
            try {
                payload = withContext(Dispatchers.IO) {
                    DocumentExportHelper.loadAttachmentPayload(appContext, pendingUri)
                }
                decodedBitmap = (payload as? AttachedDocumentPayload.Image)?.bitmap
                val savedInputImagePath = if (decodedBitmap != null) {
                    withContext(Dispatchers.IO) {
                        DocumentExportHelper.saveEditedImageToInternal(appContext, decodedBitmap)
                    }
                } else null

                memoryRepository.appendChatMessage(
                    isUser = true,
                    text = loggedUserText,
                    imagePath = savedInputImagePath
                )

                val prefs = uiState.value.preferences
                val recentInbox = inboxRepository.getRecentEvents()
                val savedMemories = memoryRepository.getAllMemories()
                val savedContacts = withContext(Dispatchers.IO) {
                    actionExecutor.getSavedContactNamesSummary(queryHint = userText)
                }
                val recentHistory = memoryRepository.getRecentChatHistory(limit = 40)
                    .dropLast(1)
                    .map { ConversationTurn(isUser = it.isUser, text = it.text, timestamp = it.timestamp) }

                val decision = aiService.processUserUtterance(
                    userText = userText,
                    preferredLanguage = prefs.languageCode,
                    askBeforeActing = prefs.askBeforeActing,
                    isNotificationAccessEnabled = _isNotificationAccess.value,
                    batteryPercent = _batteryPercent.value,
                    inboxEvents = recentInbox,
                    memories = savedMemories,
                    pendingConfirmation = _pendingConfirmation.value,
                    recentHistory = recentHistory,
                    savedContactNames = savedContacts,
                    attachedBitmap = decodedBitmap,
                    attachedPayload = payload,
                    assistantName = prefs.effectiveAssistantName(prefs.languageCode.startsWith("bn")),
                    userTitle = prefs.effectiveUserTitle(prefs.languageCode.startsWith("bn"))
                )
                applyDecisionAndRespond(
                    decision = decision,
                    recentInbox = recentInbox,
                    prefs = prefs,
                    userQuestionForResearch = userText,
                    recentHistory = recentHistory,
                    savedMemories = savedMemories,
                    attachedBitmap = decodedBitmap,
                    attachedImagePath = savedInputImagePath,
                    attachedPayload = payload,
                    fromVoice = fromVoiceWake
                )
            } catch (e: TimeoutCancellationException) {
                handleProcessingTimeout(e)
            } catch (e: CancellationException) {
                releaseInteractionWakeLock()
                throw e
            } catch (e: Exception) {
                handleProcessingError(e)
            } finally {
                runCatching { decodedBitmap?.recycle() }
                _isEditingDocument.value = false
                _statusDetailText.value = ""
                _isThinking.value = false
            }
        }
    }

    private fun submitUserAudio(wavBytes: ByteArray) {
        if (wavBytes.isEmpty() || _isThinking.value) return

        val pendingUri = _pendingAttachmentUri.value
        val attachedName = _pendingAttachmentName.value
        clearAttachedImage()

        voicePipeline.stopSpeaking()
        _errorMessage.value = null
        _batteryPercent.value = actionExecutor.getBatteryPercentage()
        _isVoiceConversationActive.value = true
        acquireInteractionWakeLock()

        scope.launch {
            _isThinking.value = true
            var payload: AttachedDocumentPayload? = null
            var decodedBitmap: Bitmap? = null
            var resumeListeningQuietly = false
            var endQuietlyToWake = false
            try {
                payload = withContext(Dispatchers.IO) {
                    DocumentExportHelper.loadAttachmentPayload(appContext, pendingUri)
                }
                decodedBitmap = (payload as? AttachedDocumentPayload.Image)?.bitmap
                val savedInputImagePath = if (decodedBitmap != null) {
                    withContext(Dispatchers.IO) {
                        DocumentExportHelper.saveEditedImageToInternal(appContext, decodedBitmap)
                    }
                } else null

                val prefs = uiState.value.preferences
                val recentInbox = inboxRepository.getRecentEvents()
                val savedMemories = memoryRepository.getAllMemories()
                val savedContacts = withContext(Dispatchers.IO) {
                    actionExecutor.getSavedContactNamesSummary()
                }
                val recentHistory = memoryRepository.getRecentChatHistory(limit = 40)
                    .map { ConversationTurn(isUser = it.isUser, text = it.text, timestamp = it.timestamp) }

                val prefsIsBn = prefs.languageCode.startsWith("bn")
                val botName = prefs.effectiveAssistantName(prefsIsBn)
                val userTitle = prefs.effectiveUserTitle(prefsIsBn)

                val decision = aiService.processUserAudio(
                    wavBytes = wavBytes,
                    preferredLanguage = prefs.languageCode,
                    askBeforeActing = prefs.askBeforeActing,
                    isNotificationAccessEnabled = _isNotificationAccess.value,
                    batteryPercent = _batteryPercent.value,
                    inboxEvents = recentInbox,
                    memories = savedMemories,
                    pendingConfirmation = _pendingConfirmation.value,
                    recentHistory = recentHistory,
                    savedContactNames = savedContacts,
                    attachedBitmap = decodedBitmap,
                    attachedPayload = payload,
                    assistantName = botName,
                    userTitle = userTitle
                )

                val transcript = decision.userTranscript.trim()
                if (transcript.isBlank()) {
                    if (!isManualSingleMicTap && consecutiveSilentTurns < 2) {
                        consecutiveSilentTurns++
                        resumeListeningQuietly = true
                    } else {
                        _isVoiceConversationActive.value = false
                        consecutiveSilentTurns = 0
                        isManualSingleMicTap = false
                        _errorMessage.value = if (prefsIsBn) {
                            "কথা স্পষ্ট বোঝা যায়নি $userTitle, আরেকবার বলুন বা নিচে লিখুন।"
                        } else {
                            "Didn't catch speech clearly, $userTitle. Try again or type below."
                        }
                        endQuietlyToWake = true
                    }
                    return@launch
                }

                isManualSingleMicTap = false
                consecutiveSilentTurns = 0
                val transcriptLog = when (payload) {
                    is AttachedDocumentPayload.Image ->
                        if (prefsIsBn) "[ছবি] $transcript" else "[Photo] $transcript"
                    is AttachedDocumentPayload.Pdf ->
                        "[PDF: ${payload.fileName}] $transcript"
                    is AttachedDocumentPayload.ExtractedText ->
                        "[${payload.fileName}] $transcript"
                    null ->
                        if (pendingUri != null && !attachedName.isNullOrBlank()) {
                            "[$attachedName] $transcript"
                        } else {
                            transcript
                        }
                }
                memoryRepository.appendChatMessage(
                    isUser = true,
                    text = transcriptLog,
                    imagePath = savedInputImagePath
                )

                val effectiveDecision = if (isStopVoiceConversationPhrase(transcript) ||
                    decision.intentType == JarvisIntentType.END_VOICE_CHAT
                ) {
                    decision.copy(
                        intentType = JarvisIntentType.END_VOICE_CHAT,
                        spokenReply = decision.spokenReply.ifBlank {
                            if (prefsIsBn) "ঠিক আছে $userTitle, কথা বন্ধ করলাম। আবার কথা বলতে চাইলে শুধু $botName বলবেন।"
                            else "Okay $userTitle, ending voice chat. Just say $botName when you want to talk again."
                        },
                        expectsFollowUp = false
                    )
                } else {
                    decision
                }

                applyDecisionAndRespond(
                    decision = effectiveDecision,
                    recentInbox = recentInbox,
                    prefs = prefs,
                    userQuestionForResearch = transcript,
                    recentHistory = recentHistory,
                    savedMemories = savedMemories,
                    attachedBitmap = decodedBitmap,
                    attachedImagePath = savedInputImagePath,
                    attachedPayload = payload,
                    fromVoice = true
                )
            } catch (e: TimeoutCancellationException) {
                handleProcessingTimeout(e)
            } catch (e: CancellationException) {
                releaseInteractionWakeLock()
                throw e
            } catch (e: Exception) {
                handleProcessingError(e)
            } finally {
                runCatching { decodedBitmap?.recycle() }
                _isEditingDocument.value = false
                _statusDetailText.value = ""
                _isThinking.value = false
                if (resumeListeningQuietly && _isVoiceConversationActive.value) {
                    startVoiceListening(continuousTurn = true)
                } else if (endQuietlyToWake) {
                    releaseInteractionWakeLock()
                    val prefs = uiState.value.preferences
                    if (prefs.wakeWordEnabled && _hasMicPermission.value) {
                        startWakeWordMonitor(prefs.languageCode)
                    }
                }
            }
        }
    }

    private suspend fun applyDecisionAndRespond(
        decision: JarvisStructuredDecision,
        recentInbox: List<InboxEventEntity>,
        prefs: JarvisPreferences,
        userQuestionForResearch: String = "",
        recentHistory: List<ConversationTurn> = emptyList(),
        savedMemories: List<AssistantMemoryEntity> = emptyList(),
        attachedBitmap: Bitmap? = null,
        attachedImagePath: String? = null,
        attachedPayload: AttachedDocumentPayload? = null,
        fromVoice: Boolean = false
    ) {
        val isBn = prefs.languageCode.startsWith("bn")
        val botName = prefs.effectiveAssistantName(isBn)
        val userTitle = prefs.effectiveUserTitle(isBn)

        decision.memoryUpdates.forEach { update ->
            memoryRepository.saveMemory(update.category, update.content)
        }
        if (decision.memoryToForget.isNotBlank()) {
            memoryRepository.forgetMatching(decision.memoryToForget)
        }

        var finalReply = decision.spokenReply
        var tagLabel: String? = if (decision.memoryUpdates.isNotEmpty()) {
            if (decision.memoryUpdates.any { it.category == MemoryCategory.CORRECTION_RULE }) {
                "LEARNED & UPDATED"
            } else {
                "MEMORY SAVED"
            }
        } else null
        var assistantImagePath: String? = null
        var followUpOverrides: List<String>? = null
        var voiceNameOverride: String? = null
        var shouldListenFollowUp = decision.expectsFollowUp

        when (decision.intentType) {
            JarvisIntentType.BRIEFING_ASK_CONFIRM -> {
                val ids = if (decision.targetItemIds.isNotEmpty()) {
                    decision.targetItemIds
                } else {
                    recentInbox.filter {
                        !it.isRead && NotificationClassifier.isAllowedLiveNotification(
                            pkg = it.packageName,
                            appLabel = it.appLabel,
                            eventType = it.eventType,
                            isSelfTest = false
                        )
                    }.map { it.id }
                }
                if (ids.isNotEmpty()) {
                    _pendingConfirmation.value = PendingConfirmationContext(
                        description = decision.actionSummary.ifBlank {
                            if (isBn) "নতুন কল/মেসেজ পড়ে শোনানো" else "Read new calls/messages aloud"
                        },
                        itemIdsToRead = ids
                    )
                    tagLabel = tagLabel ?: "ASK CONFIRM"
                    shouldListenFollowUp = true
                } else {
                    _pendingConfirmation.value = null
                }
            }

            JarvisIntentType.READ_ITEMS -> {
                val idsToMark = decision.targetItemIds.ifEmpty {
                    _pendingConfirmation.value?.itemIdsToRead.orEmpty()
                }
                if (idsToMark.isNotEmpty()) {
                    inboxRepository.markAsRead(idsToMark)
                }
                _pendingConfirmation.value = null
                tagLabel = tagLabel ?: "READ ALOUD"
                shouldListenFollowUp = false
            }

            JarvisIntentType.PROPOSE_ACTION -> {
                if (decision.actionType != DeviceActionType.NONE) {
                    val resolvedParam = resolveMessagingActionParam(
                        actionType = decision.actionType,
                        rawParam = decision.actionParam,
                        recentInbox = recentInbox,
                        recentHistory = recentHistory
                    )
                    _pendingConfirmation.value = PendingConfirmationContext(
                        description = decision.actionSummary.ifBlank { decision.actionType.name },
                        actionType = decision.actionType,
                        actionParam = resolvedParam
                    )
                    tagLabel = tagLabel ?: "CONFIRM ACTION"
                    shouldListenFollowUp = true
                }
            }

            JarvisIntentType.EXECUTE_ACTION -> {
                val pending = _pendingConfirmation.value
                val typeToRun = if (decision.actionType != DeviceActionType.NONE) {
                    decision.actionType
                } else {
                    pending?.actionType ?: DeviceActionType.NONE
                }
                val rawParam = decision.actionParam.ifBlank { pending?.actionParam.orEmpty() }
                val paramToRun = resolveMessagingActionParam(
                    actionType = typeToRun,
                    rawParam = rawParam,
                    recentInbox = recentInbox,
                    recentHistory = recentHistory
                )
                _pendingConfirmation.value = null

                if (typeToRun != DeviceActionType.NONE) {
                    if (typeToRun == DeviceActionType.SET_VOICE_FEMALE || typeToRun == DeviceActionType.SET_VOICE_MALE) {
                        val switchedVoice = if (typeToRun == DeviceActionType.SET_VOICE_FEMALE) "Aoede" else "Charon"
                        latestRequestedVoiceName = switchedVoice
                        voiceNameOverride = switchedVoice
                        voicePipeline.setVoiceName(switchedVoice)
                        preferencesRepository.setVoiceName(switchedVoice)
                    }
                    val result = actionExecutor.execute(
                        actionType = typeToRun,
                        param = paramToRun,
                        isBengali = isBn,
                        assistantName = botName,
                        userTitle = userTitle
                    )
                    result.flashlightState?.let { _isFlashlightOn.value = it }
                    if (typeToRun == DeviceActionType.BATTERY_STATUS ||
                        typeToRun == DeviceActionType.DEVICE_TIME_DATE ||
                        typeToRun == DeviceActionType.SEARCH_IN_APP ||
                        typeToRun == DeviceActionType.SEARCH_GALLERY_PHOTOS ||
                        typeToRun == DeviceActionType.SEND_WHATSAPP_MESSAGE ||
                        typeToRun == DeviceActionType.SEND_MESSENGER_MESSAGE ||
                        typeToRun == DeviceActionType.SEND_IMO_MESSAGE ||
                        typeToRun == DeviceActionType.REPLY_TO_NOTIFICATION ||
                        typeToRun == DeviceActionType.COMPOSE_SMS ||
                        typeToRun == DeviceActionType.OPEN_APP ||
                        typeToRun == DeviceActionType.VOLUME_UP ||
                        typeToRun == DeviceActionType.VOLUME_DOWN ||
                        typeToRun == DeviceActionType.MUTE_MEDIA ||
                        typeToRun == DeviceActionType.OPEN_CAMERA ||
                        typeToRun == DeviceActionType.SET_VOICE_FEMALE ||
                        typeToRun == DeviceActionType.SET_VOICE_MALE ||
                        !result.success
                    ) {
                        if (result.message.isNotBlank()) {
                            finalReply = result.message
                        }
                    }
                    if (result.success && (
                            typeToRun == DeviceActionType.REPLY_TO_NOTIFICATION ||
                                typeToRun == DeviceActionType.SEND_WHATSAPP_MESSAGE ||
                                typeToRun == DeviceActionType.SEND_MESSENGER_MESSAGE ||
                                typeToRun == DeviceActionType.SEND_IMO_MESSAGE ||
                                typeToRun == DeviceActionType.COMPOSE_SMS
                            )
                    ) {
                        if (decision.targetItemIds.isNotEmpty()) {
                            inboxRepository.markAsRead(decision.targetItemIds)
                        }
                        val sentDirect = result.message.contains("সরাসরি") ||
                            result.message.contains("automatically", ignoreCase = true) ||
                            result.message.contains("নিজে থেকেই")
                        if (sentDirect) {
                            val isSmsOut = typeToRun == DeviceActionType.COMPOSE_SMS ||
                                paramToRun.lowercase(java.util.Locale.ROOT).startsWith("sms|")
                            val outTag = if (isSmsOut) {
                                NotificationClassifier.TAG_SMS_OUTGOING
                            } else {
                                NotificationClassifier.TAG_MSG_OUTGOING
                            }
                            val replyParts = paramToRun.split("|")
                            val recipientLabel = replyParts.getOrNull(if (replyParts.size >= 3) 1 else 0)
                                ?.trim()?.ifBlank { "Contact" } ?: "Contact"
                            val bodyOut = replyParts.lastOrNull()?.trim().orEmpty()
                            inboxRepository.recordNotificationEvent(
                                type = if (isSmsOut) EventType.SMS else EventType.MESSAGE,
                                senderName = recipientLabel,
                                appLabel = if (isSmsOut) "Messages" else "Jarvis Auto-Reply",
                                packageName = appContext.packageName,
                                messageBody = NotificationClassifier.prependTag(outTag, bodyOut.ifBlank { result.message }),
                                isRead = true,
                                emitLive = false
                            )
                        }
                    }
                    tagLabel = tagLabel ?: if (result.success) "EXECUTED" else "ACTION FAILED"
                }
                shouldListenFollowUp = false
            }

            JarvisIntentType.EDIT_ATTACHED_IMAGE -> {
                _pendingConfirmation.value = null
                val recentImagePath = if (attachedBitmap == null) {
                    findLatestImageMessagePath()
                } else null
                var fallbackDecodedBmp: Bitmap? = null
                val sourceBmp = attachedBitmap ?: recentImagePath?.let { path ->
                    withContext(Dispatchers.IO) { BitmapFactory.decodeFile(path) }?.also {
                        fallbackDecodedBmp = it
                    }
                }

                try {
                    if (sourceBmp == null) {
                        finalReply = if (isBn) {
                            "$userTitle, কাগজ বা অফিসিয়াল ডকুমেন্টের ছবিতে পরিবর্তন করতে নিচের ছবির আইকন থেকে আগে কাগজের ছবিটি যুক্ত করুন।"
                        } else {
                            "$userTitle, please attach the paper or official document photo using the photo icon below so I can edit it."
                        }
                        tagLabel = "NEED PHOTO"
                    } else {
                        _isEditingDocument.value = true
                        _statusDetailText.value = if (isBn) {
                            "কাগজ ও অফিসিয়াল ডকুমেন্টের ছবি এডিট হচ্ছে…"
                        } else {
                            "Editing document image…"
                        }
                        val editInstruction = decision.actionParam.ifBlank { decision.spokenReply }
                        try {
                            val editedBmp = aiService.editDocumentImage(sourceBmp, editInstruction, prefs.languageCode)
                            val savedPath = withContext(Dispatchers.IO) {
                                DocumentExportHelper.saveEditedImageToInternal(appContext, editedBmp)
                            }
                            runCatching { editedBmp.recycle() }
                            assistantImagePath = savedPath
                            tagLabel = "EDITED PAPER"
                            finalReply = if (decision.spokenReply.isNotBlank()) {
                                decision.spokenReply
                            } else if (isBn) {
                                "$userTitle, আপনার নির্দেশনা অনুযায়ী কাগজ বা অফিসিয়াল ডকুমেন্টের ছবিটি ঠিক করে দিয়েছি। নিচ থেকে গ্যালারিতে সেভ, শেয়ার বা Word/PDF বানাতে পারবেন।"
                            } else {
                                "Done $userTitle! Your document image has been edited. You can save, share, or export it to Word/PDF below."
                            }
                            followUpOverrides = if (isBn) {
                                listOf("PDF ফাইল বানাও", "Word ফাইল বানাও")
                            } else {
                                listOf("Export as PDF", "Export as Word")
                            }
                        } catch (editErr: Exception) {
                            val errLow = (editErr.message.orEmpty() + (editErr.cause?.message.orEmpty())).lowercase(java.util.Locale.US)
                            val isQuotaFallback = errLow.contains("কোটা") || errLow.contains("quota") || errLow.contains("blaze")
                            if (isQuotaFallback) {
                                _statusDetailText.value = if (isBn) {
                                    "সংশোধিত editable Word (.docx) তৈরি হচ্ছে…"
                                } else {
                                    "Preparing corrected Word (.docx) document…"
                                }
                                val imgPayload = AttachedDocumentPayload.Image(sourceBmp, "Edited_Document.png")
                                val converted = aiService.convertAttachmentToDocument(
                                    payload = imgPayload,
                                    targetFormat = DocumentExportFormat.WORD,
                                    preferredLanguage = prefs.languageCode
                                )
                                val exported = withContext(Dispatchers.IO) {
                                    DocumentExportHelper.exportDocument(
                                        context = appContext,
                                        format = DocumentExportFormat.WORD,
                                        title = converted.title,
                                        bodyText = converted.bodyText,
                                        tableRows = converted.tableRows,
                                        imagePath = null,
                                        designOptions = converted.designOptions
                                    )
                                }
                                _lastExportedFile.value = exported
                                tagLabel = "WORD READY"
                                finalReply = if (isBn) {
                                    "$userTitle, সরাসরি ছবির পিক্সেল এডিট সার্ভিসের ফ্রি কোটা পূর্ণ থাকায়, আমি সম্পূর্ণ কাগজটি ওয়ার্ড বাই ওয়ার্ড ও ডিজাইন ব্যাকগ্রাউন্ডসহ editable Word (.docx) ফাইল (${exported.fileName}) তৈরি করে দিয়েছি।"
                                } else {
                                    "$userTitle, since the image pixel-edit free quota is exhausted, I extracted your document word-for-word with full design into an editable Word (.docx) file (${exported.fileName})."
                                }
                            } else {
                                throw editErr
                            }
                        }
                    }
                } finally {
                    runCatching { fallbackDecodedBmp?.recycle() }
                }
                shouldListenFollowUp = false
            }

            JarvisIntentType.EXPORT_DOCUMENT_FILE -> {
                _pendingConfirmation.value = null
                val parts = decision.actionParam.split("|", limit = 2)
                val rawFmt = parts.getOrNull(0)?.trim()?.uppercase(java.util.Locale.US).orEmpty()
                val format = when (rawFmt) {
                    "WORD", "DOCX", "DOC" -> DocumentExportFormat.WORD
                    "EXCEL", "XLSX", "XLS" -> DocumentExportFormat.EXCEL
                    else -> DocumentExportFormat.PDF
                }
                var docTitle = parts.getOrNull(1)?.trim().orEmpty().ifBlank {
                    decision.actionSummary.ifBlank { "Jarvis Document" }
                }
                _isEditingDocument.value = true
                _statusDetailText.value = if (isBn) {
                    "${format.displayBn} তৈরি হচ্ছে…"
                } else {
                    "Creating ${format.displayEn}…"
                }

                val recentChat = memoryRepository.getRecentChatHistory(12)
                val fallbackContent = recentChat.lastOrNull { !it.isUser && it.text.length > 40 }?.text.orEmpty()
                val rawReplyLooksShortStub = decision.spokenReply.length < 95 &&
                    !decision.spokenReply.contains("\n") &&
                    !decision.spokenReply.contains("|")

                val selectedFontId = _selectedDocumentFontId.value
                val selectedPresetId = _selectedPaperPresetId.value
                var tempDecodedRecentBmp: Bitmap? = null
                val convertedFromAttachment = try {
                    val effectivePayload: AttachedDocumentPayload? = attachedPayload
                        ?: attachedBitmap?.let { AttachedDocumentPayload.Image(it, "Attached_Paper.png") }
                        ?: if (rawReplyLooksShortStub) {
                            findLatestImageMessagePath()?.let { latestPath ->
                                withContext(Dispatchers.IO) { BitmapFactory.decodeFile(latestPath) }?.let { decoded ->
                                    tempDecodedRecentBmp = decoded
                                    AttachedDocumentPayload.Image(decoded, "Recent_Document.png")
                                }
                            }
                        } else null

                    if (effectivePayload != null) {
                        aiService.convertAttachmentToDocument(
                            payload = effectivePayload,
                            targetFormat = format,
                            preferredLanguage = prefs.languageCode,
                            preferredFontId = selectedFontId,
                            preferredPresetId = selectedPresetId
                        )
                    } else null
                } finally {
                    runCatching { tempDecodedRecentBmp?.recycle() }
                }

                val contentToExport: String
                val designOptions: com.example.actions.DocxDesignOptions
                val tableRows: List<List<String>>

                if (convertedFromAttachment != null) {
                    docTitle = convertedFromAttachment.title.ifBlank { docTitle }
                    contentToExport = convertedFromAttachment.bodyText
                    designOptions = convertedFromAttachment.designOptions
                    tableRows = if (format == DocumentExportFormat.EXCEL) {
                        convertedFromAttachment.tableRows.ifEmpty {
                            DocumentExportHelper.parseTextToRows(docTitle, contentToExport)
                        }
                    } else {
                        convertedFromAttachment.tableRows
                    }
                } else {
                    contentToExport = when {
                        decision.spokenReply.length >= 45 || decision.spokenReply.contains("\n") || decision.spokenReply.contains("|") ->
                            decision.spokenReply
                        fallbackContent.isNotBlank() -> fallbackContent
                        else -> decision.spokenReply
                    }
                    designOptions = com.example.actions.DocumentFontCatalog.applyUserOverrides(
                        base = com.example.actions.DocxDesignOptions(),
                        fontId = selectedFontId,
                        presetId = selectedPresetId
                    )
                    tableRows = if (format == DocumentExportFormat.EXCEL) {
                        val (_, aiRows) = aiService.extractExcelTable(contentToExport, attachedBitmap, attachedPayload)
                        if (aiRows.isNotEmpty()) aiRows
                        else DocumentExportHelper.parseTextToRows(docTitle, contentToExport)
                    } else {
                        emptyList()
                    }
                }

                val embedImagePath = if (format == DocumentExportFormat.PDF) {
                    attachedImagePath ?: findLatestImageMessagePath()
                } else null

                val exported = withContext(Dispatchers.IO) {
                    DocumentExportHelper.exportDocument(
                        context = appContext,
                        format = format,
                        title = docTitle,
                        bodyText = contentToExport,
                        tableRows = tableRows,
                        imagePath = embedImagePath,
                        designOptions = designOptions
                    )
                }
                _lastExportedFile.value = exported
                tagLabel = "${format.name} READY"
                finalReply = if (isBn) {
                    "$userTitle, আপনার ${format.displayBn} ফাইল তৈরি হয়েছে (${exported.fileName}) এবং Downloads/JarvisVoice ফোল্ডারে সেভ করা হয়েছে। পপ-আপ থেকে সরাসরি খুলতে বা শেয়ার করতে পারবেন।"
                } else {
                    "Done $userTitle! Created ${exported.fileName} and saved it to Downloads/JarvisVoice. Tap Open or Share from the dialog."
                }
                shouldListenFollowUp = false
            }

            JarvisIntentType.END_VOICE_CHAT -> {
                _pendingConfirmation.value = null
                _isVoiceConversationActive.value = false
                consecutiveSilentTurns = 0
                tagLabel = tagLabel ?: "VOICE STOPPED"
                shouldListenFollowUp = false
            }

            JarvisIntentType.CANCEL_PENDING -> {
                _pendingConfirmation.value = null
                tagLabel = tagLabel ?: "CANCELLED"
                shouldListenFollowUp = fromVoice
            }

            JarvisIntentType.CHAT_ANSWER -> {
                val qLow = userQuestionForResearch.lowercase(java.util.Locale.ROOT)
                val mentionsVoice = qLow.contains("ভয়েস") || qLow.contains("ভয়েস") ||
                    qLow.contains("কণ্ঠ") || qLow.contains("কন্ঠ") ||
                    qLow.contains("গলা") || qLow.contains("voice")
                val wantsFemaleVoice = mentionsVoice && (
                    qLow.contains("মেয়ে") || qLow.contains("মেয়ে") || qLow.contains("মেয়েদের") ||
                        qLow.contains("নারী") || qLow.contains("মহিলা") || qLow.contains("female") || qLow.contains("girl")
                    )
                val wantsMaleVoice = mentionsVoice && !wantsFemaleVoice && (
                    qLow.contains("ছেলে") || qLow.contains("পুরুষ") || qLow.contains("male") || qLow.contains("boy")
                    )
                if (wantsFemaleVoice || wantsMaleVoice) {
                    val targetType = if (wantsFemaleVoice) {
                        DeviceActionType.SET_VOICE_FEMALE
                    } else {
                        DeviceActionType.SET_VOICE_MALE
                    }
                    val switchedVoice = if (wantsFemaleVoice) "Aoede" else "Charon"
                    latestRequestedVoiceName = switchedVoice
                    voiceNameOverride = switchedVoice
                    voicePipeline.setVoiceName(switchedVoice)
                    preferencesRepository.setVoiceName(switchedVoice)
                    val switchResult = actionExecutor.execute(
                        actionType = targetType,
                        param = "",
                        isBengali = isBn,
                        assistantName = botName,
                        userTitle = userTitle
                    )
                    if (switchResult.message.isNotBlank()) {
                        finalReply = switchResult.message
                    }
                    tagLabel = tagLabel ?: "EXECUTED"
                    shouldListenFollowUp = fromVoice
                } else {
                    if (!decision.expectsFollowUp) {
                        _pendingConfirmation.value = null
                    }
                    val shallowSubstantiveAnswer = !decision.expectsFollowUp &&
                        userQuestionForResearch.length >= 24 &&
                        finalReply.length < 110 &&
                        !isPureWakeCall(userQuestionForResearch)
                    val shouldDeepReason = (decision.needsResearch || shallowSubstantiveAnswer) &&
                        attachedPayload == null &&
                        attachedBitmap == null &&
                        userQuestionForResearch.isNotBlank()
                    if (shouldDeepReason) {
                        _isEditingDocument.value = true
                        _statusDetailText.value = if (isBn) {
                            "গভীর বিশ্লেষণ ও গুগলে রিসার্চ হচ্ছে…"
                        } else {
                            "Deep reasoning & verifying facts…"
                        }
                        try {
                            val (verifiedReply, searchQueries) = aiService.researchVerifiedAnswer(
                                question = userQuestionForResearch,
                                preferredLanguage = prefs.languageCode,
                                recentHistory = recentHistory,
                                memories = savedMemories,
                                assistantName = botName,
                                userTitle = userTitle
                            )
                            if (verifiedReply.isNotBlank() &&
                                (decision.needsResearch || verifiedReply.length >= finalReply.length)
                            ) {
                                finalReply = verifiedReply
                                tagLabel = tagLabel ?: if (searchQueries.isNotEmpty()) {
                                    "VERIFIED • SEARCH"
                                } else {
                                    "DEEP REASONED"
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            val msg = (e.message.orEmpty() + (e.cause?.message.orEmpty())).lowercase(java.util.Locale.US)
                            if (msg.contains("app check") || msg.contains("appcheck") || msg.contains("attestation")) {
                                throw e
                            }
                            if (decision.needsResearch) throw e
                            Log.w(TAG, "Optional deep-reasoning upgrade skipped: ${e.message}")
                        }
                    }
                }
            }
        }

        val effectiveVoiceSession = fromVoice && decision.intentType != JarvisIntentType.END_VOICE_CHAT
        if (effectiveVoiceSession) {
            _isVoiceConversationActive.value = true
            shouldListenFollowUp = true
        }

        finalReply = JarvisAiService.convertSpokenNumbersToDigits(
            enforceCustomPersona(finalReply, prefs, isBn)
        )

        _suggestedFollowUps.value = followUpOverrides ?: decision.suggestedFollowUps
        memoryRepository.appendChatMessage(
            isUser = false,
            text = finalReply,
            tagLabel = tagLabel,
            imagePath = assistantImagePath
        )

        val shouldForceSpeakVoiceSwitch = voiceNameOverride != null
        if (fromVoice || shouldForceSpeakVoiceSwitch) {
            speakReply(
                text = finalReply,
                followUp = shouldListenFollowUp,
                voiceNameOverride = voiceNameOverride,
                forceSpeak = shouldForceSpeakVoiceSwitch
            )
        } else {
            releaseInteractionWakeLock()
            if (prefs.wakeWordEnabled && _hasMicPermission.value && !_isVoiceConversationActive.value) {
                startWakeWordMonitor(prefs.languageCode)
            }
        }
    }

    private suspend fun findLatestImageMessagePath(): String? {
        return memoryRepository.getRecentChatHistory(14)
            .asReversed()
            .firstOrNull { !it.imagePath.isNullOrBlank() && File(it.imagePath).exists() }
            ?.imagePath
    }

    private fun resolveMessagingActionParam(
        actionType: DeviceActionType,
        rawParam: String,
        recentInbox: List<InboxEventEntity>,
        recentHistory: List<ConversationTurn>
    ): String {
        if (actionType == DeviceActionType.DIAL_CALL) {
            val cleanQuery = rawParam.trim()
            if (cleanQuery.isBlank() || DeviceActionExecutor.extractDialableNumber(cleanQuery) != null) {
                return cleanQuery
            }
            actionExecutor.resolveContactDisplayName(cleanQuery)?.let { return it }
            val matchedInbox = recentInbox.firstOrNull { ev ->
                NotificationReplyStore.phoneticNameMatches(ev.senderName, cleanQuery)
            }?.senderName
            if (!matchedInbox.isNullOrBlank()) return matchedInbox
            return NotificationReplyStore.transliterateToCleanEnglishName(cleanQuery).ifBlank { cleanQuery }
        }

        val messagingTypes = setOf(
            DeviceActionType.COMPOSE_SMS,
            DeviceActionType.SEND_WHATSAPP_MESSAGE,
            DeviceActionType.SEND_MESSENGER_MESSAGE,
            DeviceActionType.SEND_IMO_MESSAGE,
            DeviceActionType.REPLY_TO_NOTIFICATION
        )
        if (actionType !in messagingTypes) return rawParam

        val isThreePart = actionType == DeviceActionType.REPLY_TO_NOTIFICATION
        val parts = rawParam.split("|", limit = if (isThreePart) 3 else 2)
        val platform = if (isThreePart && parts.size == 3) parts[0].trim() else ""
        val recipient = when {
            isThreePart && parts.size == 3 -> parts[1].trim()
            isThreePart && parts.size == 2 -> parts[0].trim()
            !isThreePart -> parts.getOrNull(0)?.trim().orEmpty()
            else -> ""
        }
        val body = parts.lastOrNull()?.trim().orEmpty()

        val placeholders = setOf(
            "", "মেসেজটা", "মেসেজটি", "এসএমএসটা", "এসএমএসটি", "এই মেসেজটা", "পুরো মেসেজটা",
            "সম্পূর্ণ মেসেজটা", "পুরো এসএমএসটা", "সম্পূর্ণ এসএমএসটা", "কথাটা", "লেখাটা",
            "message", "sms", "this message", "that message", "the message", "full message"
        )
        val normalizedBodyLow = body.lowercase(java.util.Locale.ROOT).trim()
        val needsLookup = normalizedBodyLow in placeholders ||
            (body.length <= 14 && (normalizedBodyLow.contains("মেসেজ") || normalizedBodyLow.contains("এসএমএস")))

        val resolvedBody = if (!needsLookup) {
            body
        } else {
            val genericStubs = setOf(
                "নতুন sms এসেছে", "নতুন মেসেজ এসেছে", "sms পাঠানো হয়েছে",
                "মেসেজ পাঠানো হয়েছে", "ইনকামিং কল আসছে", "মিসড কল"
            )
            val bestInboxEvent = recentInbox
                .filter { ev ->
                    ev.eventType == EventType.MESSAGE &&
                        NotificationClassifier.isTrackedSocialMessagingPackage(ev.packageName, ev.appLabel) &&
                        NotificationClassifier.parseDirection(ev) != NotificationDirection.OUTGOING
                }
                .firstOrNull { ev ->
                    val stripped = NotificationClassifier.stripTag(ev.messageBody)
                    stripped.length >= 4 && stripped.lowercase(java.util.Locale.ROOT) !in genericStubs
                }
            val bestInboxBody = bestInboxEvent?.let { NotificationClassifier.stripTag(it.messageBody) }.orEmpty()

            val bestHistoryTurn = recentHistory
                .asReversed()
                .firstOrNull { turn ->
                    !turn.isUser &&
                        turn.text.length >= 18 &&
                        !turn.text.contains("আমি কীভাবে আপনাকে সাহায্য করতে পারি") &&
                        !turn.text.contains("how can I help you", ignoreCase = true) &&
                        !turn.text.contains("SMS লেখার স্ক্রিন")
                }

            when {
                bestInboxEvent != null && bestHistoryTurn != null -> {
                    if (bestInboxEvent.timestamp >= bestHistoryTurn.timestamp) bestInboxBody else bestHistoryTurn.text
                }
                bestInboxBody.isNotBlank() -> bestInboxBody
                bestHistoryTurn != null -> bestHistoryTurn.text
                else -> body
            }
        }

        val resolvedRecipient = if (recipient.isBlank() && !isThreePart) {
            recentInbox.firstOrNull {
                it.eventType == EventType.MESSAGE &&
                    NotificationClassifier.isTrackedSocialMessagingPackage(it.packageName, it.appLabel)
            }?.senderName.orEmpty()
        } else if (recipient.isNotBlank() && DeviceActionExecutor.extractDialableNumber(recipient) == null) {
            val platformHint = when (actionType) {
                DeviceActionType.SEND_WHATSAPP_MESSAGE -> "whatsapp"
                DeviceActionType.SEND_MESSENGER_MESSAGE -> "messenger"
                DeviceActionType.SEND_IMO_MESSAGE -> "imo"
                else -> platform
            }
            val activeNotifSender = NotificationReplyStore.findMatchedSenderName(platformHint, recipient)
            val phonebookMatch = actionExecutor.resolveContactDisplayName(recipient)
            val inboxMatch = recentInbox.firstOrNull { ev ->
                NotificationReplyStore.phoneticNameMatches(ev.senderName, recipient)
            }?.senderName
            when {
                !phonebookMatch.isNullOrBlank() -> phonebookMatch
                !activeNotifSender.isNullOrBlank() -> activeNotifSender
                !inboxMatch.isNullOrBlank() -> inboxMatch
                else -> NotificationReplyStore.transliterateToCleanEnglishName(recipient).ifBlank { recipient }
            }
        } else {
            recipient
        }

        return if (isThreePart) {
            "$platform|$resolvedRecipient|$resolvedBody"
        } else {
            "$resolvedRecipient|$resolvedBody"
        }
    }

    private fun handleProcessingTimeout(e: TimeoutCancellationException) {
        Log.e(TAG, "AI timeout", e)
        _isVoiceConversationActive.value = false
        consecutiveSilentTurns = 0
        val prefs = uiState.value.preferences
        val isBn = prefs.languageCode.startsWith("bn")
        val botName = prefs.effectiveAssistantName(isBn)
        _errorMessage.value = if (isBn) {
            "${botName}-এর উত্তর আসতে সময় লাগছে। ইন্টারনেট সংযোগ দেখে আবার চেষ্টা করুন।"
        } else {
            "$botName timed out waiting for a response. Please check your connection and try again."
        }
        releaseInteractionWakeLock()
        if (prefs.wakeWordEnabled && _hasMicPermission.value) {
            startWakeWordMonitor(prefs.languageCode)
        }
    }

    private fun handleProcessingError(e: Exception) {
        Log.e(TAG, "Jarvis utterance error", e)
        _isVoiceConversationActive.value = false
        consecutiveSilentTurns = 0
        val combinedMessage = generateSequence(e as Throwable) { it.cause }
            .mapNotNull { it.message }
            .joinToString(" ")
            .lowercase(java.util.Locale.US)
        val isMissingFirebaseConfig = combinedMessage.contains("firebaseapp is not initialized") ||
            combinedMessage.contains("initializeapp(context) first")
        val isAppCheckError = combinedMessage.contains("app check") ||
            combinedMessage.contains("appcheck") ||
            combinedMessage.contains("attestation")
        val isBn = uiState.value.preferences.languageCode.startsWith("bn")
        when {
            isMissingFirebaseConfig -> {
                _errorMessage.value = if (isBn) {
                    "এই APK বিল্ডে Firebase কনফিগ (google-services.json) যুক্ত হয়নি। GitHub-এ app/google-services.json বা GOOGLE_SERVICES_JSON_B64 সিক্রেট যোগ করে নতুন আপডেট নিন।"
                } else {
                    "Firebase config (google-services.json) was missing from this APK build. Add app/google-services.json or GOOGLE_SERVICES_JSON_B64 secret and rebuild."
                }
            }
            isAppCheckError -> {
                refreshAppCheckDiagnostics()
                _showAppCheckHelpDialog.value = true
                _errorMessage.value = if (isBn) {
                    "Firebase App Check টোকেন যাচাই হয়নি। নিচের নির্দেশনা থেকে ডিবাগ টোকেনটি যোগ করুন।"
                } else {
                    "Firebase App Check token is invalid. Add your device debug token in Firebase Console."
                }
            }
            else -> {
                _errorMessage.value = e.localizedMessage ?: "Failed to process request."
            }
        }
        releaseInteractionWakeLock()
        val prefs = uiState.value.preferences
        if (prefs.wakeWordEnabled && _hasMicPermission.value) {
            startWakeWordMonitor(prefs.languageCode)
        }
    }

    private fun speakReply(
        text: String,
        followUp: Boolean,
        voiceNameOverride: String? = null,
        forceSpeak: Boolean = false
    ) {
        val prefs = uiState.value.preferences
        val targetVoice = voiceNameOverride ?: latestRequestedVoiceName ?: prefs.voiceName
        voicePipeline.setLocale(prefs.languageCode)
        voicePipeline.setVoiceName(targetVoice)
        if (!prefs.speakReplies && !forceSpeak) {
            if (followUp && (_isVoiceConversationActive.value || prefs.autoFollowUpMic) && _hasMicPermission.value) {
                startVoiceListening(continuousTurn = _isVoiceConversationActive.value)
            } else {
                releaseInteractionWakeLock()
                if (prefs.wakeWordEnabled && _hasMicPermission.value && !_isVoiceConversationActive.value) {
                    startWakeWordMonitor(prefs.languageCode)
                }
            }
            return
        }
        acquireInteractionWakeLock()
        voicePipeline.speak(text) {
            if (followUp && (_isVoiceConversationActive.value || prefs.autoFollowUpMic) && _hasMicPermission.value) {
                startVoiceListening(continuousTurn = _isVoiceConversationActive.value)
            } else {
                releaseInteractionWakeLock()
                if (prefs.wakeWordEnabled && _hasMicPermission.value && !_isVoiceConversationActive.value) {
                    startWakeWordMonitor(prefs.languageCode)
                }
            }
        }
    }

    fun addManualMemory(category: MemoryCategory, content: String) {
        scope.launch { memoryRepository.saveMemory(category, content) }
    }

    fun forgetMemory(id: Long) {
        scope.launch { memoryRepository.forgetMemory(id) }
    }

    fun clearAllMemories() {
        scope.launch { memoryRepository.clearAllMemories() }
    }

    fun clearChatHistory() {
        scope.launch {
            memoryRepository.clearChatHistory()
            _pendingConfirmation.value = null
            clearAttachedImage()
            _lastExportedFile.value = null
            _suggestedFollowUps.value = emptyList()
            seedWelcomeIfFirstLaunch()
        }
    }

    fun markAllInboxRead() {
        scope.launch { inboxRepository.markAllRead() }
    }

    fun deleteInboxEvent(id: Long) {
        scope.launch { inboxRepository.deleteById(id) }
    }

    fun clearAllInbox() {
        scope.launch {
            inboxRepository.clearAll()
            _pendingConfirmation.value = null
        }
    }

    fun setLanguageCode(code: String) {
        voicePipeline.setLocale(code)
        scope.launch { preferencesRepository.setLanguageCode(code) }
    }

    fun setAskBeforeActing(enabled: Boolean) {
        scope.launch { preferencesRepository.setAskBeforeActing(enabled) }
    }

    fun setAutoFollowUpMic(enabled: Boolean) {
        scope.launch { preferencesRepository.setAutoFollowUpMic(enabled) }
    }

    fun setSpeakReplies(enabled: Boolean) {
        if (!enabled) voicePipeline.stopSpeaking()
        scope.launch { preferencesRepository.setSpeakReplies(enabled) }
    }

    fun setAnnounceNotifications(enabled: Boolean) {
        scope.launch { preferencesRepository.setAnnounceNotifications(enabled) }
    }

    fun setVoiceName(voiceName: String) {
        val prefs = uiState.value.preferences
        val changed = prefs.voiceName != voiceName
        latestRequestedVoiceName = voiceName
        voicePipeline.setVoiceName(voiceName)
        scope.launch {
            preferencesRepository.setVoiceName(voiceName)
            if (changed && !_isThinking.value && !voicePipeline.isListening.value) {
                previewCurrentVoice(voiceName, prefs.languageCode)
            }
        }
    }

    fun toggleVoiceGenderQuick() {
        val prefs = uiState.value.preferences
        val activeVoice = latestRequestedVoiceName ?: prefs.voiceName
        val currentlyFemale = VoicePipeline.isFemaleVoice(activeVoice)
        val nextVoice = if (currentlyFemale) "Charon" else "Aoede"
        setVoiceName(nextVoice)
    }

    fun previewCurrentVoice(
        voiceName: String = latestRequestedVoiceName ?: uiState.value.preferences.voiceName,
        languageCode: String = uiState.value.preferences.languageCode
    ) {
        if (_isThinking.value || voicePipeline.isListening.value) return
        val prefs = uiState.value.preferences
        val isBn = languageCode.startsWith("bn")
        val botName = prefs.effectiveAssistantName(isBn)
        val userTitle = prefs.effectiveUserTitle(isBn)
        val isFemale = VoicePipeline.isFemaleVoice(voiceName)
        val preview = if (isBn) {
            if (isFemale) "আসসালামু আলাইকুম $userTitle, আমি $botName। এখন আপনি মেয়ের কণ্ঠে পরিষ্কার ও স্বাভাবিক বাংলায় আমার কথা শুনতে পাচ্ছেন।"
            else "আসসালামু আলাইকুম $userTitle, আমি $botName। এখন আপনি ছেলের কণ্ঠে পরিষ্কার ও স্বাভাবিক বাংলায় আমার কথা শুনতে পাচ্ছেন।"
        } else {
            if (isFemale) "Assalamu Alaikum $userTitle, this is $botName speaking in a clear, natural female voice."
            else "Assalamu Alaikum $userTitle, this is $botName speaking in a clear, natural male voice."
        }
        speakReply(preview, followUp = false, voiceNameOverride = voiceName, forceSpeak = true)
    }

    fun setAssistantName(name: String) {
        val clean = name.trim().take(32)
        voicePipeline.setAssistantName(clean)
        scope.launch { preferencesRepository.setAssistantName(clean) }
        val prefs = uiState.value.preferences
        val isBn = prefs.languageCode.startsWith("bn")
        val display = if (clean.isNotBlank()) clean else if (isBn) "জার্ভিস" else "Jarvis"
        _toastMessage.value = if (isBn) {
            "সহকারীর নাম \"$display\" সেট করা হয়েছে — এখন \"$display\" বললেই সাড়া দেবে।"
        } else {
            "Assistant name set to \"$display\" — it will respond to \"$display\"."
        }
        if (prefs.wakeWordEnabled && _hasMicPermission.value && !_isVoiceConversationActive.value && !_isThinking.value) {
            startWakeWordMonitor(prefs.languageCode)
        }
    }

    fun setUserTitle(title: String) {
        val clean = title.trim().take(32)
        scope.launch { preferencesRepository.setUserTitle(clean) }
        val isBn = uiState.value.preferences.languageCode.startsWith("bn")
        val display = if (clean.isNotBlank()) clean else if (isBn) "বস" else "Boss"
        _toastMessage.value = if (isBn) {
            "এখন থেকে আপনাকে \"$display\" বলে ডাকবে।"
        } else {
            "Will now address you as \"$display\"."
        }
    }

    fun setDocumentFontId(fontId: String) {
        _selectedDocumentFontId.value = fontId
    }

    fun setPaperPresetId(presetId: String) {
        _selectedPaperPresetId.value = presetId
    }

    fun setSpeechSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.8f, 1.3f)
        voicePipeline.setSpeechRate(clamped)
        scope.launch { preferencesRepository.setSpeechSpeed(clamped) }
    }

    fun openNotificationListenerSettings() {
        JarvisNotificationListenerService.openNotificationListenerSettings(appContext)
    }

    fun openAppInfoSettings() {
        JarvisNotificationListenerService.openAppInfoSettings(appContext)
    }

    fun sendDiagnosticSelfTest(type: EventType) {
        val isBn = uiState.value.preferences.languageCode.startsWith("bn")
        val posted = actionExecutor.sendDiagnosticSelfTestNotification(type, isBn)
        if (!posted) {
            _errorMessage.value = if (isBn) {
                "টেস্ট নোটিফিকেশন পাঠানো যায়নি।"
            } else {
                "Could not post diagnostic notification."
            }
        }
    }

    fun dismissError() {
        _errorMessage.value = null
    }

    fun dismissToast() {
        _toastMessage.value = null
    }

    fun dismissLastExportedFile() {
        _lastExportedFile.value = null
    }

    fun exportMessageAs(
        format: DocumentExportFormat,
        text: String,
        imagePath: String? = null
    ) {
        val isBn = uiState.value.preferences.languageCode.startsWith("bn")
        scope.launch {
            _isEditingDocument.value = true
            _statusDetailText.value = if (isBn) "${format.displayBn} তৈরি হচ্ছে…" else "Creating ${format.displayEn}…"
            try {
                val title = text.lines().firstOrNull { it.isNotBlank() }
                    ?.take(42)
                    ?.trim()
                    ?.ifBlank { "Jarvis Document" }
                    ?: "Jarvis Document"

                val tableRows = if (format == DocumentExportFormat.EXCEL) {
                    val bmp = if (!imagePath.isNullOrBlank()) {
                        withContext(Dispatchers.IO) { BitmapFactory.decodeFile(imagePath) }
                    } else null
                    try {
                        val (_, aiRows) = aiService.extractExcelTable(text, bmp)
                        if (aiRows.isNotEmpty()) aiRows
                        else DocumentExportHelper.parseTextToRows(title, text)
                    } finally {
                        runCatching { bmp?.recycle() }
                    }
                } else {
                    emptyList()
                }

                val designOptions = com.example.actions.DocumentFontCatalog.applyUserOverrides(
                    base = com.example.actions.DocxDesignOptions(),
                    fontId = _selectedDocumentFontId.value,
                    presetId = _selectedPaperPresetId.value
                )
                val result = withContext(Dispatchers.IO) {
                    DocumentExportHelper.exportDocument(
                        context = appContext,
                        format = format,
                        title = title,
                        bodyText = text,
                        tableRows = tableRows,
                        imagePath = if (format == DocumentExportFormat.PDF) imagePath else null,
                        designOptions = designOptions
                    )
                }
                _lastExportedFile.value = result
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorMessage.value = e.localizedMessage ?: "Export failed."
            } finally {
                _isEditingDocument.value = false
                _statusDetailText.value = ""
            }
        }
    }

    fun saveEditedImageToGallery(imagePath: String) {
        val prefs = uiState.value.preferences
        val isBn = prefs.languageCode.startsWith("bn")
        val userTitle = prefs.effectiveUserTitle(isBn)
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                DocumentExportHelper.saveImageToGallery(appContext, imagePath)
            }
            _toastMessage.value = if (saved) {
                if (isBn) "$userTitle, ছবিটি গ্যালারিতে (Pictures/JarvisVoice) সেভ হয়েছে।" else "Saved to Gallery (Pictures/JarvisVoice)."
            } else {
                if (isBn) "ছবিটি গ্যালারিতে সেভ করা যায়নি।" else "Could not save image to Gallery."
            }
        }
    }

    fun shareDocumentImage(imagePath: String): Boolean {
        return DocumentExportHelper.shareFile(appContext, imagePath, "image/png")
    }

    fun convertPendingAttachmentTo(format: DocumentExportFormat) {
        val pendingUri = _pendingAttachmentUri.value ?: return
        if (_isThinking.value) return
        val prefs = uiState.value.preferences
        val isBn = prefs.languageCode.startsWith("bn")
        val fileLabel = _pendingAttachmentName.value ?: "Document"

        clearAttachedImage()
        voicePipeline.stopSpeaking()
        _errorMessage.value = null
        acquireInteractionWakeLock()

        scope.launch {
            _isThinking.value = true
            _isEditingDocument.value = true
            _statusDetailText.value = if (isBn) {
                "$fileLabel থেকে ${format.displayBn} তৈরি হচ্ছে…"
            } else {
                "Converting $fileLabel to ${format.displayEn}…"
            }
            var payload: AttachedDocumentPayload? = null
            try {
                payload = withContext(Dispatchers.IO) {
                    DocumentExportHelper.loadAttachmentPayload(appContext, pendingUri)
                }
                val userTitle = prefs.effectiveUserTitle(isBn)
                if (payload == null) {
                    _errorMessage.value = if (isBn) {
                        "দুঃখিত $userTitle, এই ফাইলটি পড়া যায়নি। অনুগ্রহ করে অন্য ফাইল, PDF বা ছবি দিন।"
                    } else {
                        "Could not read this file. Please try another file, PDF, or photo."
                    }
                    return@launch
                }

                val savedImagePath = if (payload is AttachedDocumentPayload.Image && format != DocumentExportFormat.EXCEL) {
                    withContext(Dispatchers.IO) {
                        DocumentExportHelper.saveEditedImageToInternal(appContext, payload.bitmap)
                    }
                } else null

                val userLog = if (isBn) {
                    "[রূপান্তর] ${payload.fileName} → ${format.displayBn}"
                } else {
                    "[Convert] ${payload.fileName} → ${format.displayEn}"
                }
                memoryRepository.appendChatMessage(
                    isUser = true,
                    text = userLog,
                    imagePath = savedImagePath
                )

                val converted = aiService.convertAttachmentToDocument(
                    payload = payload,
                    targetFormat = format,
                    preferredLanguage = prefs.languageCode,
                    preferredFontId = _selectedDocumentFontId.value,
                    preferredPresetId = _selectedPaperPresetId.value
                )

                val tableRows = if (format == DocumentExportFormat.EXCEL) {
                    converted.tableRows.ifEmpty {
                        DocumentExportHelper.parseTextToRows(converted.title, converted.bodyText)
                    }
                } else {
                    converted.tableRows
                }

                val exported = withContext(Dispatchers.IO) {
                    DocumentExportHelper.exportDocument(
                        context = appContext,
                        format = format,
                        title = converted.title,
                        bodyText = converted.bodyText,
                        tableRows = tableRows,
                        imagePath = if (format == DocumentExportFormat.PDF) savedImagePath else null,
                        designOptions = converted.designOptions
                    )
                }
                _lastExportedFile.value = exported

                val reply = if (isBn) {
                    "$userTitle, ${payload.fileName} থেকে আপনার ${format.displayBn} ফাইল তৈরি হয়েছে (${exported.fileName}) এবং Downloads/JarvisVoice ফোল্ডারে সেভ করা হয়েছে। পপ-আপ থেকে সরাসরি খুলতে বা শেয়ার করতে পারবেন।"
                } else {
                    "Done $userTitle! Converted ${payload.fileName} into ${exported.fileName} and saved it to Downloads/JarvisVoice."
                }
                memoryRepository.appendChatMessage(
                    isUser = false,
                    text = reply,
                    tagLabel = "${format.name} READY"
                )
                releaseInteractionWakeLock()
                if (prefs.wakeWordEnabled && _hasMicPermission.value && !_isVoiceConversationActive.value) {
                    startWakeWordMonitor(prefs.languageCode)
                }
            } catch (e: TimeoutCancellationException) {
                handleProcessingTimeout(e)
            } catch (e: CancellationException) {
                releaseInteractionWakeLock()
                throw e
            } catch (e: Exception) {
                handleProcessingError(e)
            } finally {
                runCatching { (payload as? AttachedDocumentPayload.Image)?.bitmap?.recycle() }
                _isEditingDocument.value = false
                _statusDetailText.value = ""
                _isThinking.value = false
            }
        }
    }

    fun reattachImageForMoreEdits(imagePath: String) {
        val file = File(imagePath)
        if (!file.exists()) return
        val isBn = uiState.value.preferences.languageCode.startsWith("bn")
        _pendingAttachmentUri.value = Uri.fromFile(file).toString()
        _pendingAttachmentName.value = file.name
        _pendingAttachmentMime.value = "image/png"
        _toastMessage.value = if (isBn) {
            "কাগজটি আবার যুক্ত হয়েছে — কী পরিবর্তন করতে চান লিখুন বা বলুন।"
        } else {
            "Paper re-attached — type or speak your next edit."
        }
    }

    fun openExportedFile(file: ExportedDocumentResult): Boolean {
        return DocumentExportHelper.openDocumentFile(appContext, file.internalFilePath, file.format.mimeType)
    }

    fun shareExportedFile(file: ExportedDocumentResult): Boolean {
        return DocumentExportHelper.shareFile(appContext, file.internalFilePath, file.format.mimeType)
    }

    fun dismissAppCheckHelpDialog() {
        _showAppCheckHelpDialog.value = false
    }

    fun copyAppCheckDebugToken(): Boolean {
        refreshAppCheckDiagnostics()
        val token = _appCheckDebugToken.value ?: return false
        val isBn = uiState.value.preferences.languageCode.startsWith("bn")
        actionExecutor.execute(DeviceActionType.COPY_TO_CLIPBOARD, token, isBn)
        return true
    }

    fun shareAppCheckDebugToken(): Boolean {
        refreshAppCheckDiagnostics()
        val token = _appCheckDebugToken.value ?: return false
        val projId = _firebaseProjectId.value.ifBlank { getFirebaseProjectId(appContext) }
        val isBn = uiState.value.preferences.languageCode.startsWith("bn")
        val botName = uiState.value.preferences.effectiveAssistantName(isBn)
        val shareText = if (isBn) {
            "$botName App Check Debug Token:\n$token\n\nসেট করার নিয়ম: আপনার নিজের ফোনে/পিসিতে Firebase Console (প্রজেক্ট: $projId) -> App Check -> Jarvis Voice (⋮) -> Manage debug tokens -> Add debug token-এ এই কোডটি বসিয়ে Save দিন।"
        } else {
            "$botName App Check Debug Token:\n$token\n\nPaste into Firebase Console (Project: $projId) -> App Check -> Jarvis Voice -> Manage debug tokens -> Add debug token."
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "$botName App Check Debug Token")
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        val chooser = Intent.createChooser(
            intent,
            if (isBn) "ডেভেলপারের ফোনে টোকেন পাঠান" else "Share Debug Token"
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            appContext.startActivity(chooser)
            true
        }.getOrElse {
            copyAppCheckDebugToken()
        }
    }

    private fun enforceCustomPersona(
        rawText: String,
        prefs: JarvisPreferences,
        isBn: Boolean
    ): String {
        var result = rawText
        if (prefs.hasCustomUserTitle()) {
            val targetTitle = prefs.effectiveUserTitle(isBn)
            result = result
                .replace(Regex("(?<![\\u0980-\\u09FFA-Za-z0-9])বস(?![\\u0980-\\u09FFA-Za-z0-9])"), targetTitle)
                .replace(Regex("(?<![\\u0980-\\u09FFA-Za-z0-9])Boss(?![\\u0980-\\u09FFA-Za-z0-9])", RegexOption.IGNORE_CASE), targetTitle)
        }
        if (prefs.hasCustomAssistantName()) {
            val targetAssistant = prefs.effectiveAssistantName(isBn)
            result = result
                .replace(Regex("(?<![\\u0980-\\u09FFA-Za-z0-9])জার্ভিস(?![\\u0980-\\u09FFA-Za-z0-9])"), targetAssistant)
                .replace(Regex("(?<![\\u0980-\\u09FFA-Za-z0-9])জারভিস(?![\\u0980-\\u09FFA-Za-z0-9])"), targetAssistant)
                .replace(Regex("(?<![\\u0980-\\u09FFA-Za-z0-9])Jarvis(?![\\u0980-\\u09FFA-Za-z0-9])", RegexOption.IGNORE_CASE), targetAssistant)
        }
        return result
    }

    fun openFirebaseAppCheckConsole() {
        val projId = _firebaseProjectId.value.ifBlank { getFirebaseProjectId(appContext) }
        val url = if (projId.isNotBlank()) {
            "https://console.firebase.google.com/project/$projId/appcheck/apps"
        } else {
            "https://console.firebase.google.com/"
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { appContext.startActivity(intent) }
    }

    fun setUpdateFeedUrl(url: String) {
        val clean = url.trim().take(320)
        scope.launch {
            preferencesRepository.setUpdateFeedUrl(clean)
            preferencesRepository.setDismissedUpdateKey("")
            val isBn = uiState.value.preferences.languageCode.startsWith("bn")
            if (clean.isBlank()) {
                _appUpdateAvailable.value = null
                _showAppUpdateDialog.value = false
                _toastMessage.value = if (isBn) "আপডেট লিংক মুছে ফেলা হয়েছে।" else "Update link cleared."
            } else {
                _toastMessage.value = if (isBn) {
                    "আপডেট লিংক সেভ হয়েছে। এখন নতুন ভার্সন চেক করা হচ্ছে…"
                } else {
                    "Update link saved. Checking for updates…"
                }
                checkForAppUpdateInternal(endpointOverride = clean, manual = true)
            }
        }
    }

    fun checkForAppUpdate(manual: Boolean = true) {
        if (_isCheckingAppUpdate.value) return
        scope.launch {
            checkForAppUpdateInternal(endpointOverride = null, manual = manual)
        }
    }

    private suspend fun checkForAppUpdateInternal(
        endpointOverride: String?,
        manual: Boolean
    ) {
        val prefs = runCatching { preferencesRepository.preferencesFlow.first() }
            .getOrElse { uiState.value.preferences }
        val isBn = prefs.languageCode.startsWith("bn")
        val userTitle = prefs.effectiveUserTitle(isBn)
        val botName = prefs.effectiveAssistantName(isBn)
        val defaultBundledUrl = runCatching {
            appContext.getString(R.string.default_update_feed_url).trim()
        }.getOrDefault("")
        val effectiveUrl = (endpointOverride ?: prefs.updateFeedUrl).trim().ifBlank { defaultBundledUrl }

        if (effectiveUrl.isBlank()) {
            if (manual) {
                _toastMessage.value = if (isBn) {
                    "$userTitle, প্রথমে আপনার GitHub রেপো অথবা update.json লিংক লিখে সেভ করুন।"
                } else {
                    "Please enter and save your GitHub repo or update.json link first."
                }
            }
            return
        }

        _isCheckingAppUpdate.value = true
        try {
            val installedAtMs = AppUpdateChecker.getInstalledLastUpdateTimeMs(appContext)
            when (
                val result = AppUpdateChecker.checkForUpdate(
                    rawEndpointUrl = effectiveUrl,
                    installedTimestampMs = installedAtMs
                )
            ) {
                is AppUpdateCheckResult.UpdateAvailable -> {
                    lastUpdateCheckElapsedMs = SystemClock.elapsedRealtime()
                    _appUpdateAvailable.value = result.info
                    if (manual || result.info.uniqueDismissKey != dismissedUpdateInSessionKey) {
                        _showAppUpdateDialog.value = true
                    }
                }
                is AppUpdateCheckResult.UpToDate -> {
                    lastUpdateCheckElapsedMs = SystemClock.elapsedRealtime()
                    _appUpdateAvailable.value = null
                    if (manual) {
                        _toastMessage.value = if (isBn) {
                            "$userTitle, $botName সর্বশেষ ভার্সনেই আছে (${result.currentVersionLabel})।"
                        } else {
                            "$botName is already up to date (${result.currentVersionLabel})."
                        }
                    }
                }
                is AppUpdateCheckResult.Error -> {
                    if (manual) {
                        _errorMessage.value = if (isBn) result.messageBn else result.messageEn
                    }
                }
            }
        } finally {
            _isCheckingAppUpdate.value = false
        }
    }

    fun showAppUpdateDialogNow() {
        if (_appUpdateAvailable.value != null) {
            _showAppUpdateDialog.value = true
        } else {
            checkForAppUpdate(manual = true)
        }
    }

    fun openAppUpdateDownload(): Boolean {
        val info = _appUpdateAvailable.value ?: return false
        val targetUrl = info.downloadUrl.ifBlank { info.releasePageUrl }
        if (targetUrl.isBlank()) return false
        val isBn = uiState.value.preferences.languageCode.startsWith("bn")
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            appContext.startActivity(intent)
            _showAppUpdateDialog.value = false
            _toastMessage.value = if (isBn) {
                "ব্রাউজারে ডাউনলোড লিংক খোলা হচ্ছে — ডাউনলোড শেষে Install চাপলেই পুরান অ্যাপটি আপডেট হবে।"
            } else {
                "Opening download link in browser — tap Install once downloaded to update."
            }
            true
        }.getOrElse {
            _errorMessage.value = if (isBn) {
                "ব্রাউজারে লিংক খোলা যায়নি। নিচের লিংক কপি করে ব্রাউজারে দিন।"
            } else {
                "Could not open browser. Copy the download link below."
            }
            false
        }
    }

    fun copyAppUpdateDownloadLink(): Boolean {
        val info = _appUpdateAvailable.value ?: return false
        val targetUrl = info.downloadUrl.ifBlank { info.releasePageUrl }
        if (targetUrl.isBlank()) return false
        val prefs = uiState.value.preferences
        val isBn = prefs.languageCode.startsWith("bn")
        val userTitle = prefs.effectiveUserTitle(isBn)
        actionExecutor.execute(DeviceActionType.COPY_TO_CLIPBOARD, targetUrl, isBn)
        _toastMessage.value = if (isBn) {
            "$userTitle, ডাউনলোড লিংক কপি হয়েছে।"
        } else {
            "Download link copied."
        }
        return true
    }

    fun dismissAppUpdateDialog(rememberDismissal: Boolean = true) {
        val current = _appUpdateAvailable.value
        _showAppUpdateDialog.value = false
        if (rememberDismissal && current != null) {
            dismissedUpdateInSessionKey = current.uniqueDismissKey
        }
    }

    fun openTtsVoiceInstaller() {
        val intent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { appContext.startActivity(intent) }
    }

    private data class VoiceStatusSnapshot(
        val listening: Boolean,
        val speaking: Boolean,
        val rms: Float,
        val partial: String,
        val bnReady: Boolean,
        val wakeListening: Boolean = false,
        val voiceChatActive: Boolean = false
    )

    private data class DataSnapshot(
        val msgs: List<ChatMessageEntity>,
        val mems: List<AssistantMemoryEntity>,
        val inbox: List<InboxEventEntity>,
        val unread: Int,
        val prefs: JarvisPreferences
    )

    private data class PermissionSnapshot(
        val notifAccess: Boolean,
        val micPerm: Boolean,
        val contactsPerm: Boolean,
        val flashOn: Boolean,
        val batteryPct: Int,
        val alwaysOnActive: Boolean,
        val prefill: String?,
        val attachmentUri: String?,
        val attachmentName: String? = null,
        val attachmentMime: String? = null,
        val followUps: List<String>,
        val isEditingDocument: Boolean = false,
        val statusDetailText: String = "",
        val lastExportedFile: ExportedDocumentResult? = null,
        val selectedDocumentFontId: String = "AUTO",
        val selectedPaperPresetId: String = "AUTO",
        val toastMessage: String? = null,
        val appCheckToken: String? = null,
        val projectId: String = "",
        val showAppCheckHelp: Boolean = false,
        val appUpdateInfo: AppUpdateInfo? = null,
        val showAppUpdateDialog: Boolean = false,
        val isCheckingAppUpdate: Boolean = false,
        val error: String? = null
    )

    companion object {
        @Volatile
        private var instance: JarvisCoordinator? = null

        fun getInstance(context: Context): JarvisCoordinator {
            return instance ?: synchronized(this) {
                instance ?: JarvisCoordinator(context.applicationContext).also { instance = it }
            }
        }
    }
}
