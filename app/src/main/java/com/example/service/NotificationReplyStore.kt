package com.example.service

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.notification.StatusBarNotification
import android.util.Log
import java.lang.ref.WeakReference
import java.util.Locale

private const val TAG = "NotificationReplyStore"

data class ReplyTarget(
    val notificationKey: String,
    val packageName: String,
    val appLabel: String,
    val senderName: String,
    val latestMessageBody: String,
    val pendingIntent: PendingIntent,
    val remoteInputs: List<RemoteInput>,
    val timestamp: Long
)

data class DirectReplyResult(
    val sentAutomatically: Boolean,
    val matchedAppLabel: String = "",
    val matchedSender: String = "",
    val failureReason: String = ""
)

object NotificationReplyStore {

    private val lock = Any()
    private val targetsByKey = LinkedHashMap<String, ReplyTarget>()
    private var listenerRef: WeakReference<JarvisNotificationListenerService>? = null

    fun attachListener(service: JarvisNotificationListenerService) {
        synchronized(lock) {
            listenerRef = WeakReference(service)
        }
        runCatching {
            service.activeNotifications?.forEach { sbn ->
                indexNotification(service, sbn)
            }
        }
    }

    fun detachListener(service: JarvisNotificationListenerService) {
        synchronized(lock) {
            if (listenerRef?.get() === service) {
                listenerRef = null
            }
        }
    }

    fun indexNotification(context: Context, sbn: StatusBarNotification) {
        val notification = sbn.notification ?: return
        val pkg = sbn.packageName ?: return
        if (pkg == context.packageName) return

        val replyAction = findReplyAction(notification) ?: return
        val inputs = replyAction.remoteInputs?.filterNotNull().orEmpty()
        val intent = replyAction.actionIntent ?: return
        if (inputs.isEmpty()) return

        val extras = notification.extras ?: Bundle.EMPTY
        val rawTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)
            ?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            ?: extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val normalText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val body = bigText.ifEmpty { normalText }

        if (rawTitle.isBlank()) return

        val appLabel = runCatching {
            val info = context.packageManager.getApplicationInfo(pkg, 0)
            context.packageManager.getApplicationLabel(info).toString()
        }.getOrElse { pkg.substringAfterLast('.') }

        val target = ReplyTarget(
            notificationKey = sbn.key,
            packageName = pkg,
            appLabel = appLabel,
            senderName = rawTitle,
            latestMessageBody = body,
            pendingIntent = intent,
            remoteInputs = inputs,
            timestamp = sbn.postTime.takeIf { it > 0L } ?: System.currentTimeMillis()
        )

        synchronized(lock) {
            targetsByKey.remove(sbn.key)
            targetsByKey[sbn.key] = target
            while (targetsByKey.size > 40) {
                val oldestKey = targetsByKey.keys.firstOrNull() ?: break
                targetsByKey.remove(oldestKey)
            }
        }
    }

    fun removeNotification(key: String?) {
        if (key.isNullOrBlank()) return
        synchronized(lock) {
            targetsByKey.remove(key)
        }
    }

    fun sendAutoReply(
        context: Context,
        platformHint: String,
        recipientQuery: String,
        replyText: String
    ): DirectReplyResult {
        val cleanReply = replyText.trim()
        if (cleanReply.isEmpty()) {
            return DirectReplyResult(sentAutomatically = false, failureReason = "EMPTY_REPLY")
        }

        // Refresh from live activeNotifications first if listener is bound
        synchronized(lock) { listenerRef?.get() }?.let { service ->
            runCatching {
                service.activeNotifications?.forEach { sbn ->
                    indexNotification(service, sbn)
                }
            }
        }

        val target = findBestTarget(platformHint, recipientQuery)
            ?: return DirectReplyResult(sentAutomatically = false, failureReason = "NO_ACTIVE_NOTIFICATION")

        return runCatching {
            val fillInIntent = Intent()
            val resultsBundle = Bundle()
            for (input in target.remoteInputs) {
                resultsBundle.putCharSequence(input.resultKey, cleanReply)
            }
            val inputArray = target.remoteInputs.toTypedArray()
            RemoteInput.addResultsToIntent(inputArray, fillInIntent, resultsBundle)
            target.pendingIntent.send(context.applicationContext, 0, fillInIntent)

            DirectReplyResult(
                sentAutomatically = true,
                matchedAppLabel = target.appLabel,
                matchedSender = target.senderName
            )
        }.getOrElse { e ->
            Log.w(TAG, "Direct RemoteInput reply failed for ${target.appLabel} / ${target.senderName}", e)
            DirectReplyResult(
                sentAutomatically = false,
                matchedAppLabel = target.appLabel,
                matchedSender = target.senderName,
                failureReason = e.localizedMessage ?: "PENDING_INTENT_FAILED"
            )
        }
    }

    fun hasActiveReplyTarget(platformHint: String, recipientQuery: String): Boolean {
        return findBestTarget(platformHint, recipientQuery) != null
    }

    private fun findBestTarget(platformHint: String, recipientQuery: String): ReplyTarget? {
        val snapshot = synchronized(lock) {
            targetsByKey.values.toList().reversed()
        }
        if (snapshot.isEmpty()) return null

        val platformFiltered = if (platformHint.isBlank()) {
            snapshot
        } else {
            val matched = snapshot.filter { target -> matchesPlatform(target, platformHint) }
            if (matched.isEmpty()) return null
            matched
        }

        val cleanRecipient = normalizeSender(recipientQuery)
        if (cleanRecipient.isEmpty() || cleanRecipient == "latest" || cleanRecipient == "উনি" || cleanRecipient == "last") {
            return platformFiltered.firstOrNull()
        }

        return platformFiltered.firstOrNull { normalizeSender(it.senderName) == cleanRecipient }
            ?: platformFiltered.firstOrNull { normalizeSender(it.senderName).contains(cleanRecipient) }
            ?: platformFiltered.firstOrNull { cleanRecipient.contains(normalizeSender(it.senderName)) }
    }

    private fun matchesPlatform(target: ReplyTarget, hint: String): Boolean {
        val pkg = target.packageName.lowercase(Locale.ROOT)
        val label = target.appLabel.lowercase(Locale.ROOT)
        val h = hint.trim().lowercase(Locale.ROOT)
        return when {
            h.contains("whatsapp") || h.contains("হোয়াটসঅ্যাপ") || h.contains("হোয়াটসঅ্যাপ") ->
                pkg.contains("whatsapp") || label.contains("whatsapp")
            h.contains("messenger") || h.contains("orca") || h.contains("মেসেঞ্জার") ->
                pkg.contains("orca") || label.contains("messenger")
            h.contains("imo") || h.contains("ইমো") ->
                pkg.contains("imo") || label.contains("imo")
            h.contains("telegram") || h.contains("টেলিগ্রাম") ->
                pkg.contains("telegram") || label.contains("telegram")
            h.contains("sms") || h.contains("messaging") || h.contains("এসএমএস") ->
                pkg.contains("messaging") || pkg.contains("mms") || pkg.contains("sms")
            else -> pkg.contains(h) || label.contains(h)
        }
    }

    private fun normalizeSender(raw: String): String {
        return raw.trim()
            .replace(Regex("""\(\d+\s*(messages?|বার্তা|মেসেজ)\)""", RegexOption.IGNORE_CASE), "")
            .trim()
            .lowercase(Locale.ROOT)
    }

    @Suppress("DEPRECATION")
    private fun findReplyAction(notification: Notification): Notification.Action? {
        val primaryActions = notification.actions?.toList().orEmpty()
        val wearableActions = Notification.WearableExtender(notification).actions
        val allActions = primaryActions + wearableActions

        return allActions.firstOrNull { action ->
            action.actionIntent != null &&
                action.remoteInputs?.any { it != null && it.allowFreeFormInput } == true
        } ?: allActions.firstOrNull { action ->
            action.actionIntent != null && !action.remoteInputs.isNullOrEmpty()
        }
    }
}
