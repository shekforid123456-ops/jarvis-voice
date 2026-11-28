package com.example.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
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

class JarvisNotificationListenerService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var repository: InboxRepository

    override fun onCreate() {
        super.onCreate()
        val dao = JarvisDatabase.getInstance(applicationContext).inboxEventDao()
        repository = InboxRepository(dao)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        NotificationReplyStore.attachListener(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val notification = sbn.notification ?: return
        val extras = notification.extras ?: return
        val pkg = sbn.packageName ?: return

        val isSelfTest = extras.getBoolean(EXTRA_JARVIS_SELF_TEST, false)
        if (pkg == packageName && !isSelfTest) {
            return
        }

        if (!isSelfTest) {
            NotificationReplyStore.indexNotification(this, sbn)
        }

        val category = notification.category
        if (sbn.isOngoing && category != Notification.CATEGORY_CALL) {
            return
        }

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val normalText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val body = bigText.ifEmpty { normalText }

        if (title.isEmpty() && body.isEmpty()) return

        val selfTestType = extras.getString(EXTRA_SELF_TEST_TYPE)
        val eventType = when {
            selfTestType == EventType.CALL.name -> EventType.CALL
            selfTestType == EventType.SMS.name -> EventType.SMS
            isCallNotification(pkg, category, title, body) -> EventType.CALL
            isSmsNotification(pkg) -> EventType.SMS
            isMessagingNotification(pkg, category) -> EventType.MESSAGE
            else -> return
        }

        val appLabel = resolveAppLabel(pkg)
        val sender = title.ifEmpty { appLabel }
        val finalBody = body.ifEmpty {
            if (eventType == EventType.CALL) "Incoming or missed call" else "New message"
        }

        serviceScope.launch {
            repository.recordNotificationEvent(
                type = eventType,
                senderName = sender,
                appLabel = appLabel,
                packageName = pkg,
                messageBody = finalBody,
                timestamp = sbn.postTime.takeIf { it > 0L } ?: System.currentTimeMillis()
            )
        }
    }

    private fun isCallNotification(
        pkg: String,
        category: String?,
        title: String,
        body: String
    ): Boolean {
        if (category == Notification.CATEGORY_CALL || category == "missed_call") {
            return true
        }
        val lowerPkg = pkg.lowercase()
        if (lowerPkg.contains("dialer") ||
            lowerPkg.contains("telecom") ||
            lowerPkg.contains("incallui") ||
            lowerPkg.contains("android.phone")
        ) {
            return true
        }
        val combined = "$title $body".lowercase()
        return combined.contains("missed call") ||
            combined.contains("incoming call") ||
            combined.contains("মিসড কল")
    }

    private fun isSmsNotification(pkg: String): Boolean {
        val lower = pkg.lowercase()
        return lower.contains("apps.messaging") ||
            lower.contains(".mms") ||
            lower.contains(".sms") ||
            lower == "com.android.messaging" ||
            lower == "com.samsung.android.messaging"
    }

    private fun isMessagingNotification(pkg: String, category: String?): Boolean {
        if (category == Notification.CATEGORY_MESSAGE) return true
        val lower = pkg.lowercase()
        return lower.contains("whatsapp") ||
            lower.contains("facebook.orca") ||
            lower.contains("telegram") ||
            lower.contains("viber") ||
            lower.contains("imo") ||
            lower.contains("signal")
    }

    private fun resolveAppLabel(pkg: String): String {
        return runCatching {
            val appInfo = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        }.getOrElse { pkg.substringAfterLast('.') }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        NotificationReplyStore.removeNotification(sbn?.key)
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
