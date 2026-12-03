package com.example.service

import android.app.Notification
import android.app.Person
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.example.data.local.EventType
import com.example.data.local.JarvisDatabase
import com.example.data.repository.InboxRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class JarvisNotificationListenerService : NotificationListenerService() {

    private data class ActiveCallSession(
        val key: String,
        val senderName: String,
        val appLabel: String,
        val packageName: String,
        val direction: NotificationDirection,
        val startedAtMs: Long,
        val sawTimerOrOngoing: Boolean
    )

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var repository: InboxRepository
    private val activeCallSessions = ConcurrentHashMap<String, ActiveCallSession>()

    override fun onCreate() {
        super.onCreate()
        val dao = JarvisDatabase.getInstance(applicationContext).inboxEventDao()
        repository = InboxRepository(dao)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        NotificationReplyStore.attachListener(this)
        serviceScope.launch {
            val active = runCatching { activeNotifications?.toList().orEmpty() }.getOrDefault(emptyList())
            active.forEach { sbn ->
                processStatusBarNotification(sbn, emitLive = false)
            }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val pkg = sbn.packageName ?: return
        val extras = sbn.notification?.extras
        val isSelfTest = extras?.getBoolean(EXTRA_JARVIS_SELF_TEST, false) == true
        if (pkg == packageName && !isSelfTest) {
            return
        }
        if (!isSelfTest) {
            NotificationReplyStore.indexNotification(this, sbn)
        }
        serviceScope.launch {
            processStatusBarNotification(sbn, emitLive = true)
        }
    }

    private suspend fun processStatusBarNotification(sbn: StatusBarNotification, emitLive: Boolean) {
        val notification = sbn.notification ?: return
        val extras = notification.extras ?: Bundle.EMPTY
        val pkg = sbn.packageName ?: return
        val isSelfTest = extras.getBoolean(EXTRA_JARVIS_SELF_TEST, false)
        if (pkg == packageName && !isSelfTest) return

        // Skip Android group summary shells unless it carries actual MessagingStyle lines
        val isGroupSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        val extracted = extractNotificationFields(notification, extras)
        if (isGroupSummary && extracted.messagingText.isEmpty()) {
            return
        }

        val category = notification.category
        if (sbn.isOngoing && category != Notification.CATEGORY_CALL && !NotificationClassifier.isCallPackage(pkg)) {
            return
        }

        val title = extracted.title
        val body = extracted.body
        if (title.isEmpty() && body.isEmpty()) return

        val channelId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) notification.channelId else null
        val selfTestType = extras.getString(EXTRA_SELF_TEST_TYPE)
        val hasIncomingActions = hasIncomingCallAction(notification)

        val classified = NotificationClassifier.classifyRaw(
            pkg = pkg,
            category = category,
            channelId = channelId,
            title = title,
            body = body,
            subText = extracted.subText,
            isOngoing = sbn.isOngoing,
            hasIncomingCallActions = hasIncomingActions,
            lastMessageAuthor = extracted.lastAuthor,
            selfTestType = selfTestType
        ) ?: return

        val appLabel = resolveAppLabel(pkg)
        if (!NotificationClassifier.isAllowedLiveNotification(pkg, appLabel, classified.eventType, isSelfTest)) {
            return
        }

        val sender = extracted.lastAuthor
            ?.takeIf { it.isNotBlank() && it.lowercase(Locale.ROOT) !in setOf("you", "me", "আপনি", "আমি") && title.isEmpty() }
            ?: title.ifEmpty { appLabel }

        val eventTime = sbn.postTime.takeIf { it > 0L } ?: System.currentTimeMillis()

        if (classified.eventType == EventType.CALL) {
            val key = sbn.key
            val existing = activeCallSessions[key]

            // Skip 1-second ongoing call timer ticks once the call session is already logged
            if (existing != null && classified.isTimerTickOnly) {
                activeCallSessions[key] = existing.copy(sawTimerOrOngoing = true)
                return
            }
            if (existing != null && existing.direction == classified.direction && classified.direction != NotificationDirection.MISSED) {
                if (sbn.isOngoing) {
                    activeCallSessions[key] = existing.copy(sawTimerOrOngoing = true)
                }
                return
            }

            if (classified.direction == NotificationDirection.INCOMING ||
                classified.direction == NotificationDirection.OUTGOING
            ) {
                activeCallSessions[key] = ActiveCallSession(
                    key = key,
                    senderName = sender,
                    appLabel = appLabel,
                    packageName = pkg,
                    direction = classified.direction,
                    startedAtMs = existing?.startedAtMs ?: eventTime,
                    sawTimerOrOngoing = sbn.isOngoing || classified.isTimerTickOnly
                )
            } else {
                activeCallSessions.remove(key)
            }
        }

        repository.recordNotificationEvent(
            type = classified.eventType,
            senderName = sender,
            appLabel = appLabel,
            packageName = pkg,
            messageBody = classified.formattedBody,
            timestamp = eventTime,
            isRead = false,
            emitLive = emitLive
        )
    }

    private data class ExtractedFields(
        val title: String,
        val body: String,
        val subText: String,
        val messagingText: String,
        val lastAuthor: String?
    )

    @Suppress("DEPRECATION")
    private fun extractNotificationFields(notification: Notification, extras: Bundle): ExtractedFields {
        val convTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim().orEmpty()
        val rawTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val title = convTitle.ifEmpty { rawTitle }

        var messagingText = ""
        var lastAuthor: String? = null
        val msgParcelables = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        if (!msgParcelables.isNullOrEmpty()) {
            val lastBundle = msgParcelables.lastOrNull() as? Bundle
            if (lastBundle != null) {
                messagingText = lastBundle.getCharSequence("text")?.toString()?.trim().orEmpty()
                lastAuthor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    (lastBundle.getParcelable("sender_person") as? Person)?.name?.toString()?.trim()
                } else {
                    null
                } ?: lastBundle.getCharSequence("sender")?.toString()?.trim()
            }
        }

        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val normalText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
        val textLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }
            ?.lastOrNull()
            .orEmpty()

        val body = when {
            messagingText.isNotEmpty() -> messagingText
            bigText.isNotEmpty() -> bigText
            normalText.isNotEmpty() -> normalText
            textLines.isNotEmpty() -> textLines
            subText.isNotEmpty() -> subText
            else -> notification.tickerText?.toString()?.trim().orEmpty()
        }

        return ExtractedFields(
            title = title,
            body = body,
            subText = subText,
            messagingText = messagingText,
            lastAuthor = lastAuthor
        )
    }

    @Suppress("DEPRECATION")
    private fun hasIncomingCallAction(notification: Notification): Boolean {
        val actions = notification.actions?.toList().orEmpty()
        return actions.any { action ->
            val label = action.title?.toString()?.lowercase(Locale.ROOT).orEmpty()
            label.contains("answer") ||
                label.contains("accept") ||
                label.contains("decline") ||
                label.contains("reject") ||
                label.contains("উত্তর") ||
                label.contains("রিসিভ")
        }
    }

    private fun resolveAppLabel(pkg: String): String {
        return runCatching {
            val appInfo = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        }.getOrElse { pkg.substringAfterLast('.') }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val key = sbn?.key ?: return
        NotificationReplyStore.removeNotification(key)
        val session = activeCallSessions.remove(key) ?: return
        val now = System.currentTimeMillis()
        val durationSec = ((now - session.startedAtMs) / 1000L).coerceAtLeast(0L)
        if (durationSec >= 3L && (session.sawTimerOrOngoing || session.direction == NotificationDirection.OUTGOING)) {
            val endText = NotificationClassifier.prependTag(
                NotificationClassifier.TAG_CALL_ENDED,
                "কল শেষ হয়েছে (${durationSec} সেকেন্ড)"
            )
            serviceScope.launch {
                repository.recordNotificationEvent(
                    type = EventType.CALL,
                    senderName = session.senderName,
                    appLabel = session.appLabel,
                    packageName = session.packageName,
                    messageBody = endText,
                    timestamp = now,
                    isRead = true,
                    emitLive = false
                )
            }
        }
    }

    override fun onDestroy() {
        NotificationReplyStore.detachListener(this)
        super.onDestroy()
        serviceScope.cancel()
    }

    companion object {
        const val EXTRA_JARVIS_SELF_TEST = "jarvis_self_test"
        const val EXTRA_SELF_TEST_TYPE = "jarvis_self_test_type"

        fun isNotificationListenerEnabled(context: Context): Boolean {
            return NotificationManagerCompat
                .getEnabledListenerPackages(context)
                .contains(context.packageName)
        }

        fun tryRebind(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isNotificationListenerEnabled(context)) {
                runCatching {
                    requestRebind(ComponentName(context, JarvisNotificationListenerService::class.java))
                }
            }
        }

        fun openNotificationListenerSettings(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val detailIntent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).apply {
                    putExtra(
                        Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                        ComponentName(context, JarvisNotificationListenerService::class.java).flattenToString()
                    )
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (runCatching { context.startActivity(detailIntent); true }.getOrDefault(false)) {
                    return
                }
            }
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
        }

        fun openAppInfoSettings(context: Context) {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null)
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
        }
    }
}
