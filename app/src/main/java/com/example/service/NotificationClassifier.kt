package com.example.service

import com.example.data.local.EventType
import com.example.data.local.InboxEventEntity
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.util.Locale

enum class NotificationDirection {
    INCOMING,
    OUTGOING,
    MISSED,
    ENDED
}

data class ClassifiedNotification(
    val eventType: EventType,
    val direction: NotificationDirection,
    val formattedBody: String,
    val isTimerTickOnly: Boolean = false
)

/**
 * Shared live-event bus between JarvisNotificationListenerService and JarvisCoordinator
 * so only genuinely new notifications trigger live announcements.
 */
object NotificationLiveBus {
    private val _events = MutableSharedFlow<InboxEventEntity>(extraBufferCapacity = 32)
    val events: SharedFlow<InboxEventEntity> = _events.asSharedFlow()

    fun emit(event: InboxEventEntity) {
        _events.tryEmit(event)
    }
}

object NotificationClassifier {
    const val TAG_CALL_INCOMING = "[ফোন আসল]"
    const val TAG_CALL_OUTGOING = "[ফোন গেল]"
    const val TAG_CALL_MISSED = "[মিসড কল]"
    const val TAG_CALL_ENDED = "[কল শেষ]"
    const val TAG_SMS_INCOMING = "[SMS আসল]"
    const val TAG_SMS_OUTGOING = "[SMS গেল]"
    const val TAG_MSG_INCOMING = "[মেসেজ আসল]"
    const val TAG_MSG_OUTGOING = "[মেসেজ গেল]"

    private val DURATION_TICK_REGEX = Regex("""^\s*(ongoing call|call in progress|কল চলছে)?\s*[:·-]?\s*\d{1,2}:\d{2}(:\d{2})?\s*$""", RegexOption.IGNORE_CASE)
    private val PURE_TIME_REGEX = Regex("""\b\d{1,2}:\d{2}(:\d{2})?\b""")

    fun isCallDurationTick(body: String): Boolean {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return false
        if (DURATION_TICK_REGEX.matches(trimmed)) return true
        val lower = trimmed.lowercase(Locale.ROOT)
        return (lower.startsWith("ongoing call") || lower.contains("কল চলছে")) &&
            PURE_TIME_REGEX.containsMatchIn(lower)
    }

    fun isCallPackage(pkg: String): Boolean {
        val lower = pkg.lowercase(Locale.ROOT)
        return lower.contains("dialer") ||
            lower.contains("telecom") ||
            lower.contains("incallui") ||
            lower.contains("android.phone") ||
            lower.contains("contacts.dialer") ||
            lower.contains("call")
    }

    fun isSmsPackage(pkg: String): Boolean {
        val lower = pkg.lowercase(Locale.ROOT)
        return lower.contains("apps.messaging") ||
            lower.contains(".mms") ||
            lower.contains(".sms") ||
            lower == "com.android.messaging" ||
            lower == "com.android.mms" ||
            lower == "com.miui.mms" ||
            lower == "com.xiaomi.mms" ||
            lower == "com.samsung.android.messaging" ||
            lower == "com.oppo.mms" ||
            lower == "com.coloros.mms" ||
            lower == "com.vivo.mms" ||
            lower == "com.oneplus.mms" ||
            lower.contains("smsorganizer") ||
            lower.contains("textra")
    }

    fun isTrackedSocialMessagingPackage(pkg: String, appLabel: String = ""): Boolean {
        val lower = pkg.lowercase(Locale.ROOT)
        val label = appLabel.lowercase(Locale.ROOT)
        val isWhatsApp = lower.contains("whatsapp") || label.contains("whatsapp")
        val isMessenger = lower.contains("facebook.orca") ||
            lower.contains("facebook.mlite") ||
            lower.contains("facebook.talk") ||
            label == "messenger" ||
            (lower.startsWith("com.facebook.") && label.contains("messenger"))
        val isImo = lower.startsWith("com.imo.") ||
            lower.contains(".imoim") ||
            label == "imo" ||
            label.startsWith("imo ")
        return isWhatsApp || isMessenger || isImo
    }

    fun isAllowedLiveNotification(
        pkg: String,
        appLabel: String,
        eventType: EventType,
        isSelfTest: Boolean = false
    ): Boolean {
        if (isSelfTest) return true
        return when (eventType) {
            EventType.CALL -> true
            EventType.MESSAGE -> isTrackedSocialMessagingPackage(pkg, appLabel)
            EventType.SMS -> false
        }
    }

    fun isMessagingPackage(pkg: String): Boolean {
        val lower = pkg.lowercase(Locale.ROOT)
        return lower.contains("whatsapp") ||
            lower.contains("facebook.orca") ||
            lower.contains("facebook.mlite") ||
            lower.contains("telegram") ||
            lower.contains("viber") ||
            lower.contains("imo") ||
            lower.contains("signal") ||
            lower.contains("discord")
    }

    fun classifyRaw(
        pkg: String,
        category: String?,
        channelId: String?,
        title: String,
        body: String,
        subText: String = "",
        isOngoing: Boolean = false,
        hasIncomingCallActions: Boolean = false,
        lastMessageAuthor: String? = null,
        selfTestType: String? = null
    ): ClassifiedNotification? {
        val lowerTitle = title.lowercase(Locale.ROOT)
        val lowerBody = body.lowercase(Locale.ROOT)
        val lowerSub = subText.lowercase(Locale.ROOT)
        val lowerChan = channelId?.lowercase(Locale.ROOT).orEmpty()
        val combined = "$lowerTitle $lowerBody $lowerSub $lowerChan"

        val isMissedSignal = category == "missed_call" ||
            lowerChan.contains("missed") ||
            combined.contains("missed call") ||
            combined.contains("missed a call") ||
            combined.contains("মিসড কল")

        val isCall = selfTestType == EventType.CALL.name ||
            category == "call" ||
            isMissedSignal ||
            isCallPackage(pkg) ||
            combined.contains("incoming call") ||
            combined.contains("outgoing call") ||
            combined.contains("calling") ||
            combined.contains("dialing") ||
            combined.contains("আগত কল") ||
            combined.contains("কল আসছে") ||
            combined.contains("কল যাচ্ছে")

        if (isCall) {
            val direction = when {
                isMissedSignal -> NotificationDirection.MISSED
                lowerBody.contains("call ended") ||
                    lowerBody.contains("কল শেষ") ||
                    lowerBody.contains("কেটে গেছে") -> NotificationDirection.ENDED
                combined.contains("dialing") ||
                    combined.contains("calling") ||
                    combined.contains("outgoing") ||
                    lowerChan.contains("outgoing") ||
                    combined.contains("ডায়াল") ||
                    combined.contains("ডায়াল") ||
                    combined.contains("কল যাচ্ছে") ||
                    combined.contains("ফোন গেল") -> NotificationDirection.OUTGOING
                hasIncomingCallActions ||
                    combined.contains("incoming") ||
                    combined.contains("ringing") ||
                    lowerChan.contains("incoming") ||
                    combined.contains("আগত") ||
                    combined.contains("কল আসছে") ||
                    combined.contains("ফোন আসল") -> NotificationDirection.INCOMING
                isOngoing -> NotificationDirection.INCOMING
                else -> NotificationDirection.INCOMING
            }
            val cleanBody = body.trim().ifBlank {
                when (direction) {
                    NotificationDirection.INCOMING -> "ইনকামিং কল আসছে"
                    NotificationDirection.OUTGOING -> "আউটগোয়িং কল করা হয়েছে"
                    NotificationDirection.MISSED -> "মিসড কল"
                    NotificationDirection.ENDED -> "কল শেষ হয়েছে"
                }
            }
            val tag = when (direction) {
                NotificationDirection.INCOMING -> TAG_CALL_INCOMING
                NotificationDirection.OUTGOING -> TAG_CALL_OUTGOING
                NotificationDirection.MISSED -> TAG_CALL_MISSED
                NotificationDirection.ENDED -> TAG_CALL_ENDED
            }
            return ClassifiedNotification(
                eventType = EventType.CALL,
                direction = direction,
                formattedBody = prependTag(tag, cleanBody),
                isTimerTickOnly = isCallDurationTick(body)
            )
        }

        val isSms = selfTestType == EventType.SMS.name ||
            isSmsPackage(pkg) ||
            (pkg.lowercase(Locale.ROOT).contains("truecaller") &&
                (lowerChan.contains("sms") || combined.contains("sms") || combined.contains("message")))

        val isMessage = isSms ||
            selfTestType == EventType.MESSAGE.name ||
            category == "msg" ||
            isMessagingPackage(pkg)

        if (!isMessage) return null

        val eventType = if (isSms) EventType.SMS else EventType.MESSAGE
        val outgoingAuthor = lastMessageAuthor?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val isOutgoing = outgoingAuthor in setOf("you", "me", "আপনি", "আমি") ||
            lowerChan.contains("outgoing") ||
            lowerChan.contains("sent") ||
            lowerBody.startsWith("you:") ||
            lowerBody.startsWith("me:") ||
            lowerBody.startsWith("আপনি:") ||
            lowerBody.startsWith("আমি:") ||
            combined.contains("message sent") ||
            combined.contains("sms sent") ||
            combined.contains("sending sms") ||
            combined.contains("sending message") ||
            combined.contains("delivered") ||
            combined.contains("পাঠানো হয়েছে") ||
            combined.contains("পাঠাচ্ছে") ||
            combined.contains("এসএমএস গেল") ||
            combined.contains("sms গেল")

        val direction = if (isOutgoing) NotificationDirection.OUTGOING else NotificationDirection.INCOMING
        val tag = when {
            eventType == EventType.SMS && direction == NotificationDirection.OUTGOING -> TAG_SMS_OUTGOING
            eventType == EventType.SMS -> TAG_SMS_INCOMING
            direction == NotificationDirection.OUTGOING -> TAG_MSG_OUTGOING
            else -> TAG_MSG_INCOMING
        }
        val cleanBody = body.trim().ifBlank {
            if (eventType == EventType.SMS) {
                if (direction == NotificationDirection.OUTGOING) "SMS পাঠানো হয়েছে" else "নতুন SMS এসেছে"
            } else {
                if (direction == NotificationDirection.OUTGOING) "মেসেজ পাঠানো হয়েছে" else "নতুন মেসেজ এসেছে"
            }
        }
        return ClassifiedNotification(
            eventType = eventType,
            direction = direction,
            formattedBody = prependTag(tag, cleanBody),
            isTimerTickOnly = false
        )
    }

    fun prependTag(tag: String, body: String): String {
        val clean = body.trim()
        return if (clean.startsWith(tag)) clean else "$tag $clean"
    }

    fun parseDirection(event: InboxEventEntity): NotificationDirection {
        val body = event.messageBody
        return when {
            body.startsWith(TAG_CALL_MISSED) || body.contains("মিসড কল") || body.contains("missed", ignoreCase = true) ->
                NotificationDirection.MISSED
            body.startsWith(TAG_CALL_ENDED) -> NotificationDirection.ENDED
            body.startsWith(TAG_CALL_OUTGOING) || body.startsWith(TAG_SMS_OUTGOING) || body.startsWith(TAG_MSG_OUTGOING) ->
                NotificationDirection.OUTGOING
            else -> NotificationDirection.INCOMING
        }
    }

    fun stripTag(messageBody: String): String {
        val knownTags = listOf(
            TAG_CALL_INCOMING, TAG_CALL_OUTGOING, TAG_CALL_MISSED, TAG_CALL_ENDED,
            TAG_SMS_INCOMING, TAG_SMS_OUTGOING, TAG_MSG_INCOMING, TAG_MSG_OUTGOING
        )
        var stripped = messageBody.trim()
        for (tag in knownTags) {
            if (stripped.startsWith(tag)) {
                stripped = stripped.removePrefix(tag).trim()
                break
            }
        }
        return stripped.ifBlank { messageBody.trim() }
    }

    fun badgeLabel(event: InboxEventEntity, isBn: Boolean): String {
        val dir = parseDirection(event)
        return when (event.eventType) {
            EventType.CALL -> when (dir) {
                NotificationDirection.INCOMING -> if (isBn) "ফোন আসল" else "Call In"
                NotificationDirection.OUTGOING -> if (isBn) "ফোন গেল" else "Call Out"
                NotificationDirection.MISSED -> if (isBn) "মিসড কল" else "Missed Call"
                NotificationDirection.ENDED -> if (isBn) "কল শেষ" else "Call Ended"
            }
            EventType.SMS -> when (dir) {
                NotificationDirection.OUTGOING -> if (isBn) "SMS গেল" else "SMS Sent"
                else -> if (isBn) "SMS আসল" else "SMS In"
            }
            EventType.MESSAGE -> when (dir) {
                NotificationDirection.OUTGOING -> if (isBn) "মেসেজ গেল" else "Msg Sent"
                else -> if (isBn) "মেসেজ আসল" else "Msg In"
            }
        }
    }

    fun formatVoiceAnnouncement(event: InboxEventEntity, isBn: Boolean): String? {
        val dir = parseDirection(event)
        return when (event.eventType) {
            EventType.CALL -> when (dir) {
                NotificationDirection.INCOMING ->
                    if (isBn) "বস, ${event.senderName}-এর ফোন আসল।"
                    else "Boss, incoming call from ${event.senderName}."
                NotificationDirection.OUTGOING ->
                    if (isBn) "বস, ${event.senderName}-কে ফোন গেল।"
                    else "Boss, outgoing call to ${event.senderName}."
                NotificationDirection.MISSED ->
                    if (isBn) "বস, ${event.senderName} থেকে মিসড কল এসেছে।"
                    else "Boss, missed call from ${event.senderName}."
                NotificationDirection.ENDED -> null
            }
            EventType.SMS -> when (dir) {
                NotificationDirection.OUTGOING ->
                    if (isBn) "বস, ${event.senderName}-কে এসএমএস পাঠানো হয়েছে।"
                    else "Boss, SMS sent to ${event.senderName}."
                else ->
                    if (isBn) "বস, ${event.senderName} থেকে এসএমএস আসল।"
                    else "Boss, new SMS from ${event.senderName}."
            }
            EventType.MESSAGE -> when (dir) {
                NotificationDirection.OUTGOING -> null
                else ->
                    if (isBn) "বস, ${event.appLabel}-এ ${event.senderName} থেকে মেসেজ আসল।"
                    else "Boss, new ${event.appLabel} message from ${event.senderName}."
            }
        }
    }
}
