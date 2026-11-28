package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.example.data.local.EventType
import com.example.data.local.InboxEventEntity
import com.example.data.local.MemoryCategory
import com.example.service.JarvisCoordinator
import kotlinx.coroutines.flow.StateFlow

class JarvisViewModel(application: Application) : AndroidViewModel(application) {

    private val coordinator = JarvisCoordinator.getInstance(application)

    val uiState: StateFlow<JarvisUiState> = coordinator.uiState

    fun setAppInForeground(inForeground: Boolean) = coordinator.setAppInForeground(inForeground)

    fun refreshSystemStates() = coordinator.refreshSystemStates()

    fun setWakeWordEnabled(enabled: Boolean) = coordinator.setWakeWordEnabled(enabled)

    fun setAlwaysOnBackground(enabled: Boolean) = coordinator.setAlwaysOnBackground(enabled)

    fun startVoiceListening() = coordinator.startVoiceListening()

    fun stopVoiceListening() = coordinator.stopVoiceListening()

    fun stopSpeaking() = coordinator.stopSpeaking()

    fun requestBriefingNow() = coordinator.requestBriefingNow()

    fun readSpecificEventNow(event: InboxEventEntity) = coordinator.readSpecificEventNow(event)

    fun startCorrectionForReply(replyText: String) = coordinator.startCorrectionForReply(replyText)

    fun prefillReplyForEvent(event: InboxEventEntity) = coordinator.prefillReplyForEvent(event)

    fun speakMessageReplay(text: String) = coordinator.speakMessageReplay(text)

    fun copyTextToClipboard(text: String) = coordinator.copyTextToClipboard(text)

    fun attachImageUri(uriString: String?) = coordinator.attachImageUri(uriString)

    fun clearAttachedImage() = coordinator.clearAttachedImage()

    fun consumePrefillDraft() = coordinator.consumePrefillDraft()

    fun confirmPendingAction() = coordinator.confirmPendingAction()

    fun cancelPendingAction() = coordinator.cancelPendingAction()

    fun submitUserInput(rawText: String) = coordinator.submitUserInput(rawText)

    fun addManualMemory(category: MemoryCategory, content: String) =
        coordinator.addManualMemory(category, content)

    fun forgetMemory(id: Long) = coordinator.forgetMemory(id)

    fun clearAllMemories() = coordinator.clearAllMemories()

    fun clearChatHistory() = coordinator.clearChatHistory()

    fun markAllInboxRead() = coordinator.markAllInboxRead()

    fun deleteInboxEvent(id: Long) = coordinator.deleteInboxEvent(id)

    fun clearAllInbox() = coordinator.clearAllInbox()

    fun setLanguageCode(code: String) = coordinator.setLanguageCode(code)

    fun setAskBeforeActing(enabled: Boolean) = coordinator.setAskBeforeActing(enabled)

    fun setAutoFollowUpMic(enabled: Boolean) = coordinator.setAutoFollowUpMic(enabled)

    fun setSpeakReplies(enabled: Boolean) = coordinator.setSpeakReplies(enabled)

    fun setVoiceName(voiceName: String) = coordinator.setVoiceName(voiceName)

    fun setSpeechSpeed(speed: Float) = coordinator.setSpeechSpeed(speed)

    fun openNotificationListenerSettings() = coordinator.openNotificationListenerSettings()

    fun openAppInfoSettings() = coordinator.openAppInfoSettings()

    fun sendDiagnosticSelfTest(type: EventType) = coordinator.sendDiagnosticSelfTest(type)

    fun dismissError() = coordinator.dismissError()

    fun dismissAppCheckHelpDialog() = coordinator.dismissAppCheckHelpDialog()

    fun copyAppCheckDebugToken(): Boolean = coordinator.copyAppCheckDebugToken()

    fun openFirebaseAppCheckConsole() = coordinator.openFirebaseAppCheckConsole()

    fun openTtsVoiceInstaller() = coordinator.openTtsVoiceInstaller()
}
