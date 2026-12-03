package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.example.actions.DocumentExportFormat
import com.example.actions.ExportedDocumentResult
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

    fun endVoiceConversation() = coordinator.endVoiceConversation()

    fun requestBriefingNow() = coordinator.requestBriefingNow()

    fun readSpecificEventNow(event: InboxEventEntity) = coordinator.readSpecificEventNow(event)

    fun startCorrectionForReply(replyText: String) = coordinator.startCorrectionForReply(replyText)

    fun prefillReplyForEvent(event: InboxEventEntity) = coordinator.prefillReplyForEvent(event)

    fun speakMessageReplay(text: String) = coordinator.speakMessageReplay(text)

    fun copyTextToClipboard(text: String) = coordinator.copyTextToClipboard(text)

    fun attachImageUri(uriString: String?) = coordinator.attachImageUri(uriString)

    fun attachDocumentUri(uriString: String?) = coordinator.attachDocumentUri(uriString)

    fun convertPendingAttachmentTo(format: DocumentExportFormat) =
        coordinator.convertPendingAttachmentTo(format)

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

    fun setAnnounceNotifications(enabled: Boolean) = coordinator.setAnnounceNotifications(enabled)

    fun setVoiceName(voiceName: String) = coordinator.setVoiceName(voiceName)

    fun toggleVoiceGenderQuick() = coordinator.toggleVoiceGenderQuick()

    fun previewCurrentVoice() = coordinator.previewCurrentVoice()

    fun setSpeechSpeed(speed: Float) = coordinator.setSpeechSpeed(speed)

    fun openNotificationListenerSettings() = coordinator.openNotificationListenerSettings()

    fun openAppInfoSettings() = coordinator.openAppInfoSettings()

    fun sendDiagnosticSelfTest(type: EventType) = coordinator.sendDiagnosticSelfTest(type)

    fun exportMessageAs(
        format: DocumentExportFormat,
        text: String,
        imagePath: String? = null
    ) = coordinator.exportMessageAs(format, text, imagePath)

    fun setDocumentFontId(fontId: String) = coordinator.setDocumentFontId(fontId)

    fun setPaperPresetId(presetId: String) = coordinator.setPaperPresetId(presetId)

    fun saveEditedImageToGallery(imagePath: String) = coordinator.saveEditedImageToGallery(imagePath)

    fun shareDocumentImage(imagePath: String): Boolean = coordinator.shareDocumentImage(imagePath)

    fun reattachImageForMoreEdits(imagePath: String) = coordinator.reattachImageForMoreEdits(imagePath)

    fun openExportedFile(file: ExportedDocumentResult): Boolean = coordinator.openExportedFile(file)

    fun shareExportedFile(file: ExportedDocumentResult): Boolean = coordinator.shareExportedFile(file)

    fun dismissLastExportedFile() = coordinator.dismissLastExportedFile()

    fun dismissToast() = coordinator.dismissToast()

    fun dismissError() = coordinator.dismissError()

    fun dismissAppCheckHelpDialog() = coordinator.dismissAppCheckHelpDialog()

    fun copyAppCheckDebugToken(): Boolean = coordinator.copyAppCheckDebugToken()

    fun shareAppCheckDebugToken(): Boolean = coordinator.shareAppCheckDebugToken()

    fun setAssistantName(name: String) = coordinator.setAssistantName(name)

    fun setUserTitle(title: String) = coordinator.setUserTitle(title)

    fun openFirebaseAppCheckConsole() = coordinator.openFirebaseAppCheckConsole()

    fun setUpdateFeedUrl(url: String) = coordinator.setUpdateFeedUrl(url)

    fun checkForAppUpdate() = coordinator.checkForAppUpdate(manual = true)

    fun openAppUpdateDownload(): Boolean = coordinator.openAppUpdateDownload()

    fun copyAppUpdateDownloadLink(): Boolean = coordinator.copyAppUpdateDownloadLink()

    fun showAppUpdateDialogNow() = coordinator.showAppUpdateDialogNow()

    fun dismissAppUpdateDialog() = coordinator.dismissAppUpdateDialog(rememberDismissal = true)

    fun openTtsVoiceInstaller() = coordinator.openTtsVoiceInstaller()
}
