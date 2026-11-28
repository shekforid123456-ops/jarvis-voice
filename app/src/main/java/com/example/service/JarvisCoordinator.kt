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
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.actions.DeviceActionExecutor
import com.example.actions.DeviceActionType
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
import com.example.firebase.getFirebaseProjectId
import com.example.firebase.getOrCreateDebugToken
import com.example.firebase.isUsingDebugAppCheckProvider
import com.example.ui.AssistantStatus
import com.example.ui.JarvisUiState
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
    private val _suggestedFollowUps = MutableStateFlow<List<String>>(emptyList())
    private val _appCheckDebugToken = MutableStateFlow<String?>(null)
    private val _firebaseProjectId = MutableStateFlow("")
    private val _showAppCheckHelpDialog = MutableStateFlow(false)
    private val _errorMessage = MutableStateFlow<String?>(null)

    @Volatile
    private var isUiInForeground = false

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
    }.combine(_suggestedFollowUps) { snapshot, followUps ->
        snapshot.copy(followUps = followUps)
    }.combine(_appCheckDebugToken) { snapshot, token ->
        snapshot.copy(appCheckToken = token)
    }.combine(_firebaseProjectId) { snapshot, projId ->
        snapshot.copy(projectId = projId)
    }.combine(_showAppCheckHelpDialog) { snapshot, showHelp ->
        snapshot.copy(showAppCheckHelp = showHelp)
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
            isAlwaysOnServiceActive = perms.alwaysOnActive,
            prefillDraftText = perms.prefill,
            pendingAttachmentUri = perms.attachmentUri,
            suggestedFollowUps = perms.followUps,
            appCheckDebugToken = perms.appCheckToken,
            firebaseProjectId = perms.projectId,
            showAppCheckHelpDialog = perms.showAppCheckHelp,
            errorMessage = perms.error
        )
    }.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = JarvisUiState()
    )

    init {
        refreshSystemStates()
        seedWelcomeIfFirstLaunch()
        scope.launch {
            preferencesRepository.preferencesFlow.collect { prefs ->
                voicePipeline.setVoiceName(prefs.voiceName)
                voicePipeline.setSpeechRate(prefs.speechSpeed)
                voicePipeline.setLocale(prefs.languageCode)
                syncWakeAndServiceState(prefs)
            }
        }
    }

    private fun seedWelcomeIfFirstLaunch() {
        scope.launch {
            val existing = memoryRepository.chatMessages.first()
            if (existing.isEmpty()) {
                memoryRepository.appendChatMessage(
                    isUser = false,
                    text = "আসসালামু আলাইকুম বস! আমি জার্ভিস। আপনার কথা, কল ও মেসেজ আমি মনে রাখব—আর ফোন লক থাকলেও \"জার্ভিস\" বললে উত্তর দেব। জিজ্ঞেস করুন: \"কী খবর?\" বা \"কে ফোন দিয়েছে?\"।",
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
        _isNotificationAccess.value =
            JarvisNotificationListenerService.isNotificationListenerEnabled(appContext)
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
                    lock.acquire(55_000L)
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
                if (!remainder.isNullOrBlank()) {
                    voicePipeline.playActivationChime {
                        submitUserInput(remainder)
                    }
                } else {
                    greetWithSalamAndListen(localeCode)
                }
            },
            onWakeAudioBurst = { wavBytes ->
                aiService.detectWakeWordFromAudio(wavBytes)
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
        val isBn = localeCode.startsWith("bn")
        val greeting = if (isBn) {
            "আসসালামু আলাইকুম বস, আমি কীভাবে আপনাকে সাহায্য করতে পারি?"
        } else {
            "Assalamu Alaikum Boss, how can I help you?"
        }
        scope.launch {
            memoryRepository.appendChatMessage(
                isUser = false,
                text = greeting,
                tagLabel = "WAKE GREETING"
            )
            voicePipeline.setLocale(localeCode)
            voicePipeline.setVoiceName(uiState.value.preferences.voiceName)
            voicePipeline.speak(greeting) {
                startVoiceListening()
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

    fun startVoiceListening() {
        refreshSystemStates()
        if (!_hasMicPermission.value) {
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
        acquireInteractionWakeLock()
        val locale = uiState.value.preferences.languageCode
        voicePipeline.startListening(
            localeTag = locale,
            onTextResult = { recognizedText ->
                submitUserInput(recognizedText)
            },
            onAudioResult = { wavBytes ->
                submitUserAudio(wavBytes)
            },
            onError = { errMsg ->
                if (errMsg.isNotBlank()) {
                    _errorMessage.value = errMsg
                }
                releaseInteractionWakeLock()
                val prefs = uiState.value.preferences
                if (prefs.wakeWordEnabled) {
                    startWakeWordMonitor(prefs.languageCode)
                }
            }
        )
    }

    fun stopVoiceListening() {
        voicePipeline.stopListening()
        releaseInteractionWakeLock()
    }

    fun stopSpeaking() {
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
        voicePipeline.setVoiceName(prefs.voiceName)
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
        _pendingAttachmentUri.value = uriString?.takeIf { it.isNotBlank() }
    }

    fun clearAttachedImage() {
        _pendingAttachmentUri.value = null
    }

    fun consumePrefillDraft() {
        _prefillDraftText.value = null
    }

    private suspend fun decodeScaledBitmapFromUri(uriString: String?): Bitmap? =
        withContext(Dispatchers.IO) {
            if (uriString.isNullOrBlank()) return@withContext null
            runCatching {
                val uri = Uri.parse(uriString)
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                appContext.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, boundsOpts)
                }
                val maxDim = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
                var sampleSize = 1
                while (maxDim / sampleSize > 1280) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                appContext.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOpts)
                }
            }.onFailure { err ->
                Log.w(TAG, "Failed to decode attached image URI", err)
            }.getOrNull()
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
        _pendingConfirmation.value = null
        val userCancel = if (isBn) "না, থাক" else "No, cancel"
        val reply = if (isBn) "ঠিক আছে, '${pending.description}' বাতিল করা হলো।" else "Okay, skipped '${pending.description}'."
        scope.launch {
            memoryRepository.appendChatMessage(isUser = true, text = userCancel)
            memoryRepository.appendChatMessage(isUser = false, text = reply, tagLabel = "CANCELLED")
            speakReply(reply, followUp = false)
        }
    }

    private fun isPureWakeCall(text: String): Boolean {
        val normalized = text.trim()
            .lowercase(java.util.Locale.ROOT)
            .trimEnd('?', '!', '।', '.', ',')
            .trim()
        val pureCalls = setOf(
            "জার্ভিস", "জারভিস", "জার্বিস", "যারভিস", "যার বিষ", "ও জার্ভিস",
            "হেই জার্ভিস", "হে জার্ভিস", "হ্যালো জার্ভিস", "হাই জার্ভিস",
            "jarvis", "hey jarvis", "hi jarvis", "hello jarvis", "ok jarvis"
        )
        return normalized in pureCalls
    }

    fun submitUserInput(rawText: String) {
        val userText = rawText.trim()
        val pendingUri = _pendingAttachmentUri.value
        if ((userText.isEmpty() && pendingUri == null) || _isThinking.value) return

        voicePipeline.stopSpeaking()
        _errorMessage.value = null
        _batteryPercent.value = actionExecutor.getBatteryPercentage()
        acquireInteractionWakeLock()

        if (pendingUri == null && isPureWakeCall(userText)) {
            val localeCode = uiState.value.preferences.languageCode
            val isBn = localeCode.startsWith("bn")
            val greeting = if (isBn) {
                "আসসালামু আলাইকুম বস, আমি কীভাবে আপনাকে সাহায্য করতে পারি?"
            } else {
                "Assalamu Alaikum Boss, how can I help you?"
            }
            _suggestedFollowUps.value = emptyList()
            scope.launch {
                memoryRepository.appendChatMessage(isUser = true, text = userText)
                memoryRepository.appendChatMessage(
                    isUser = false,
                    text = greeting,
                    tagLabel = "WAKE GREETING"
                )
                speakReply(greeting, followUp = true)
            }
            return
        }

        _pendingAttachmentUri.value = null
        val isBnNow = uiState.value.preferences.languageCode.startsWith("bn")
        val loggedUserText = when {
            pendingUri != null && userText.isNotEmpty() ->
                if (isBnNow) "[ছবি সংযুক্ত] $userText" else "[Photo attached] $userText"
            pendingUri != null ->
                if (isBnNow) "[ছবি বিশ্লেষণ করুন]" else "[Analyze attached photo]"
            else -> userText
        }

        scope.launch {
            memoryRepository.appendChatMessage(isUser = true, text = loggedUserText)
            _isThinking.value = true
            var decodedBitmap: Bitmap? = null
            try {
                decodedBitmap = decodeScaledBitmapFromUri(pendingUri)
                val prefs = uiState.value.preferences
                val recentInbox = inboxRepository.getRecentEvents()
                val savedMemories = memoryRepository.getAllMemories()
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
                    attachedBitmap = decodedBitmap
                )
                applyDecisionAndRespond(decision, recentInbox, prefs)
            } catch (e: TimeoutCancellationException) {
                handleProcessingTimeout(e)
            } catch (e: CancellationException) {
                releaseInteractionWakeLock()
                throw e
            } catch (e: Exception) {
                handleProcessingError(e)
            } finally {
                runCatching { decodedBitmap?.recycle() }
                _isThinking.value = false
            }
        }
    }

    private fun submitUserAudio(wavBytes: ByteArray) {
        if (wavBytes.isEmpty() || _isThinking.value) return

        val pendingUri = _pendingAttachmentUri.value
        _pendingAttachmentUri.value = null

        voicePipeline.stopSpeaking()
        _errorMessage.value = null
        _batteryPercent.value = actionExecutor.getBatteryPercentage()
        acquireInteractionWakeLock()

        scope.launch {
            _isThinking.value = true
            var decodedBitmap: Bitmap? = null
            try {
                decodedBitmap = decodeScaledBitmapFromUri(pendingUri)
                val prefs = uiState.value.preferences
                val recentInbox = inboxRepository.getRecentEvents()
                val savedMemories = memoryRepository.getAllMemories()
                val recentHistory = memoryRepository.getRecentChatHistory(limit = 40)
                    .map { ConversationTurn(isUser = it.isUser, text = it.text, timestamp = it.timestamp) }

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
                    attachedBitmap = decodedBitmap
                )

                if (decision.userTranscript.isNotBlank()) {
                    val isBn = prefs.languageCode.startsWith("bn")
                    val transcriptLog = if (decodedBitmap != null) {
                        if (isBn) "[ছবি] ${decision.userTranscript}" else "[Photo] ${decision.userTranscript}"
                    } else {
                        decision.userTranscript
                    }
                    memoryRepository.appendChatMessage(isUser = true, text = transcriptLog)
                }
                applyDecisionAndRespond(decision, recentInbox, prefs)
            } catch (e: TimeoutCancellationException) {
                handleProcessingTimeout(e)
            } catch (e: CancellationException) {
                releaseInteractionWakeLock()
                throw e
            } catch (e: Exception) {
                handleProcessingError(e)
            } finally {
                runCatching { decodedBitmap?.recycle() }
                _isThinking.value = false
            }
        }
    }

    private suspend fun applyDecisionAndRespond(
        decision: JarvisStructuredDecision,
        recentInbox: List<InboxEventEntity>,
        prefs: JarvisPreferences
    ) {
        val isBn = prefs.languageCode.startsWith("bn")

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
        var shouldListenFollowUp = decision.expectsFollowUp

        when (decision.intentType) {
            JarvisIntentType.BRIEFING_ASK_CONFIRM -> {
                val ids = if (decision.targetItemIds.isNotEmpty()) {
                    decision.targetItemIds
                } else {
                    recentInbox.filter { !it.isRead }.map { it.id }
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
                    _pendingConfirmation.value = PendingConfirmationContext(
                        description = decision.actionSummary.ifBlank { decision.actionType.name },
                        actionType = decision.actionType,
                        actionParam = decision.actionParam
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
                val paramToRun = decision.actionParam.ifBlank { pending?.actionParam.orEmpty() }
                _pendingConfirmation.value = null

                if (typeToRun != DeviceActionType.NONE) {
                    val result = actionExecutor.execute(typeToRun, paramToRun, isBn)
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
                        !result.success
                    ) {
                        if (result.message.isNotBlank()) {
                            finalReply = result.message
                        }
                    }
                    if (result.success && decision.targetItemIds.isNotEmpty() && (
                            typeToRun == DeviceActionType.REPLY_TO_NOTIFICATION ||
                                typeToRun == DeviceActionType.SEND_WHATSAPP_MESSAGE ||
                                typeToRun == DeviceActionType.SEND_MESSENGER_MESSAGE ||
                                typeToRun == DeviceActionType.SEND_IMO_MESSAGE ||
                                typeToRun == DeviceActionType.COMPOSE_SMS
                            )
                    ) {
                        inboxRepository.markAsRead(decision.targetItemIds)
                    }
                    tagLabel = tagLabel ?: if (result.success) "EXECUTED" else "ACTION FAILED"
                }
                shouldListenFollowUp = false
            }

            JarvisIntentType.CANCEL_PENDING -> {
                _pendingConfirmation.value = null
                tagLabel = tagLabel ?: "CANCELLED"
                shouldListenFollowUp = false
            }

            JarvisIntentType.CHAT_ANSWER -> {
                if (!decision.expectsFollowUp) {
                    _pendingConfirmation.value = null
                }
            }
        }

        _suggestedFollowUps.value = decision.suggestedFollowUps
        memoryRepository.appendChatMessage(
            isUser = false,
            text = finalReply,
            tagLabel = tagLabel
        )
        speakReply(finalReply, followUp = shouldListenFollowUp)
    }

    private fun handleProcessingTimeout(e: TimeoutCancellationException) {
        Log.e(TAG, "AI timeout", e)
        val prefs = uiState.value.preferences
        val isBn = prefs.languageCode.startsWith("bn")
        _errorMessage.value = if (isBn) {
            "জার্ভিসের উত্তর আসতে সময় লাগছে। ইন্টারনেট সংযোগ দেখে আবার চেষ্টা করুন।"
        } else {
            "Jarvis timed out waiting for a response. Please check your connection and try again."
        }
        releaseInteractionWakeLock()
        if (prefs.wakeWordEnabled && _hasMicPermission.value) {
            startWakeWordMonitor(prefs.languageCode)
        }
    }

    private fun handleProcessingError(e: Exception) {
        Log.e(TAG, "Jarvis utterance error", e)
        val combinedMessage = generateSequence(e as Throwable) { it.cause }
            .mapNotNull { it.message }
            .joinToString(" ")
            .lowercase(java.util.Locale.US)
        val isAppCheckError = combinedMessage.contains("app check") ||
            combinedMessage.contains("appcheck") ||
            combinedMessage.contains("attestation")
        if (isAppCheckError) {
            refreshAppCheckDiagnostics()
            _showAppCheckHelpDialog.value = true
            val isBn = uiState.value.preferences.languageCode.startsWith("bn")
            _errorMessage.value = if (isBn) {
                "Firebase App Check টোকেন যাচাই হয়নি। নিচের নির্দেশনা থেকে ডিবাগ টোকেনটি যোগ করুন।"
            } else {
                "Firebase App Check token is invalid. Add your device debug token in Firebase Console."
            }
        } else {
            _errorMessage.value = e.localizedMessage ?: "Failed to process request."
        }
        releaseInteractionWakeLock()
        val prefs = uiState.value.preferences
        if (prefs.wakeWordEnabled && _hasMicPermission.value) {
            startWakeWordMonitor(prefs.languageCode)
        }
    }

    private fun speakReply(text: String, followUp: Boolean) {
        val prefs = uiState.value.preferences
        voicePipeline.setLocale(prefs.languageCode)
        voicePipeline.setVoiceName(prefs.voiceName)
        if (!prefs.speakReplies) {
            releaseInteractionWakeLock()
            if (prefs.wakeWordEnabled && _hasMicPermission.value) {
                startWakeWordMonitor(prefs.languageCode)
            }
            return
        }
        acquireInteractionWakeLock()
        voicePipeline.speak(text) {
            if (followUp && prefs.autoFollowUpMic && _hasMicPermission.value) {
                startVoiceListening()
            } else {
                releaseInteractionWakeLock()
                if (prefs.wakeWordEnabled && _hasMicPermission.value) {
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
            _pendingAttachmentUri.value = null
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

    fun setVoiceName(voiceName: String) {
        val prefs = uiState.value.preferences
        val changed = prefs.voiceName != voiceName
        voicePipeline.setVoiceName(voiceName)
        scope.launch {
            preferencesRepository.setVoiceName(voiceName)
            if (changed && prefs.speakReplies && !_isThinking.value && !voicePipeline.isListening.value) {
                val isBn = prefs.languageCode.startsWith("bn")
                val isFemale = VoicePipeline.isFemaleVoice(voiceName)
                val preview = if (isBn) {
                    if (isFemale) "হ্যালো বস, এখন থেকে আমি মেয়ের কণ্ঠে কথা বলবো।"
                    else "হ্যালো বস, এখন থেকে আমি ছেলের কণ্ঠে কথা বলবো।"
                } else {
                    if (isFemale) "Hello Boss, I will now speak in a female voice."
                    else "Hello Boss, I will now speak in a male voice."
                }
                speakReply(preview, followUp = false)
            }
        }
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
        val wakeListening: Boolean = false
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
        val followUps: List<String>,
        val appCheckToken: String? = null,
        val projectId: String = "",
        val showAppCheckHelp: Boolean = false,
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
