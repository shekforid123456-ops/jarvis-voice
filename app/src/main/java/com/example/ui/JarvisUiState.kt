package com.example.ui

import com.example.ai.PendingConfirmationContext
import com.example.data.local.AssistantMemoryEntity
import com.example.data.local.ChatMessageEntity
import com.example.data.local.InboxEventEntity
import com.example.data.preferences.JarvisPreferences

enum class AssistantStatus {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
    AWAITING_CONFIRMATION
}

data class JarvisUiState(
    val assistantStatus: AssistantStatus = AssistantStatus.IDLE,
    val rmsLevel: Float = 0f,
    val partialTranscript: String = "",
    val messages: List<ChatMessageEntity> = emptyList(),
    val memories: List<AssistantMemoryEntity> = emptyList(),
    val pendingConfirmation: PendingConfirmationContext? = null,
    val inboxEvents: List<InboxEventEntity> = emptyList(),
    val unreadCount: Int = 0,
    val preferences: JarvisPreferences = JarvisPreferences(),
    val isNotificationAccessEnabled: Boolean = false,
    val hasMicPermission: Boolean = false,
    val hasContactsPermission: Boolean = false,
    val isFlashlightOn: Boolean = false,
    val batteryPercent: Int = 100,
    val isBengaliVoiceReady: Boolean = true,
    val isWakeWordListening: Boolean = false,
    val isAlwaysOnServiceActive: Boolean = false,
    val prefillDraftText: String? = null,
    val pendingAttachmentUri: String? = null,
    val suggestedFollowUps: List<String> = emptyList(),
    val appCheckDebugToken: String? = null,
    val firebaseProjectId: String = "",
    val showAppCheckHelpDialog: Boolean = false,
    val errorMessage: String? = null
)
