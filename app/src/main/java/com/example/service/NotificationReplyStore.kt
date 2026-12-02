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
        if (cleanRecipient.isEmpty() ||
            cleanRecipient in setOf("latest", "last", "উনি", "তাকে", "ওকে", "শেষের জন", "শেষজন")
        ) {
            return platformFiltered.firstOrNull()
        }

        return platformFiltered.firstOrNull { normalizeSender(it.senderName) == cleanRecipient }
            ?: platformFiltered.firstOrNull { normalizeSender(it.senderName).contains(cleanRecipient) }
            ?: platformFiltered.firstOrNull { cleanRecipient.contains(normalizeSender(it.senderName)) }
            ?: platformFiltered.firstOrNull { phoneticNameMatches(it.senderName, recipientQuery) }
    }

    private fun matchesPlatform(target: ReplyTarget, hint: String): Boolean {
        val pkg = target.packageName.lowercase(Locale.ROOT)
        val label = target.appLabel.lowercase(Locale.ROOT)
        val h = hint.trim().lowercase(Locale.ROOT)
        return when {
            h.contains("whatsapp") || h.contains("হোয়াটসঅ্যাপ") || h.contains("হোয়াটসঅ্যাপ") ->
                pkg.contains("whatsapp") || label.contains("whatsapp")
            h.contains("messenger") || h.contains("orca") || h.contains("মেসেঞ্জার") ->
                pkg.contains("orca") || pkg.contains("mlite") || label.contains("messenger")
            h.contains("imo") || h.contains("ইমো") ->
                pkg.contains("imo") || label.contains("imo")
            h.contains("telegram") || h.contains("টেলিগ্রাম") ->
                pkg.contains("telegram") || label.contains("telegram")
            h.contains("sms") || h.contains("messaging") || h.contains("messages") ||
                h.contains("এসএমএস") || h.contains("মেসেজ") ->
                pkg.contains("messaging") ||
                    pkg.contains("mms") ||
                    pkg.contains("sms") ||
                    label == "messages" ||
                    label == "messaging" ||
                    label.contains("sms")
            else -> pkg.contains(h) || label.contains(h)
        }
    }

    private fun normalizeSender(raw: String): String {
        return raw.trim()
            .replace(Regex("""\(\d+\s*(messages?|বার্তা|মেসেজ)\)""", RegexOption.IGNORE_CASE), "")
            .trim()
            .lowercase(Locale.ROOT)
    }

    /**
     * Checks whether a candidate contact/sender name matches a user query across scripts
     * (e.g. Bengali "অনু" <-> English "Anu" / "Onu" / "Anu Akter", "রহিম" <-> "Rahim").
     */
    fun phoneticNameMatches(candidate: String, query: String): Boolean {
        val cleanCand = cleanRecipientQuery(candidate)
        val cleanQuery = cleanRecipientQuery(query)
        if (cleanCand.isBlank() || cleanQuery.isBlank()) return false
        if (cleanCand == cleanQuery || cleanCand.contains(cleanQuery) || cleanQuery.contains(cleanCand)) {
            return true
        }

        val candVariants = phoneticVariants(cleanCand)
        val queryVariants = phoneticVariants(cleanQuery)
        if (candVariants.any { cv -> queryVariants.any { qv -> cv == qv || cv.contains(qv) || qv.contains(cv) } }) {
            return true
        }

        val candTokens = cleanCand.split(Regex("\\s+")).filter { it.length >= 2 }
        val queryTokens = cleanQuery.split(Regex("\\s+")).filter { it.length >= 2 }
        for (qt in queryTokens) {
            val qtVars = phoneticVariants(qt)
            for (ct in candTokens) {
                val ctVars = phoneticVariants(ct)
                if (qtVars.any { qv -> ctVars.any { cv -> qv == cv || (qv.length >= 3 && cv.startsWith(qv)) || (cv.length >= 3 && qv.startsWith(cv)) } }) {
                    return true
                }
            }
        }
        return false
    }

    fun cleanRecipientQuery(raw: String): String {
        var s = raw.trim()
            .replace(Regex("""\(\d+\s*(messages?|বার্তা|মেসেজ)\)""", RegexOption.IGNORE_CASE), "")
            .lowercase(Locale.ROOT)
            .trim()
        val suffixes = listOf("-কে", "কে", "-এর", "এর", "-এ", " ভাই", " আপা", " স্যার", " ম্যাম", " bhai", " apa")
        for (suffix in suffixes) {
            if (s.endsWith(suffix) && s.length > suffix.length + 1) {
                s = s.removeSuffix(suffix).trim()
            }
        }
        return s
    }

    fun phoneticVariants(input: String): Set<String> {
        val clean = input.trim().lowercase(Locale.ROOT)
        if (clean.isEmpty()) return emptySet()

        val hasBengali = clean.any { it in '\u0980'..'\u09FF' }
        val rawForms = if (hasBengali) {
            listOf(transliterateBengali(clean, oInitialAsA = false), transliterateBengali(clean, oInitialAsA = true))
        } else {
            listOf(clean)
        }

        val results = LinkedHashSet<String>()
        for (form in rawForms) {
            val norm = normalizePhoneticSkeleton(form)
            if (norm.isNotEmpty()) {
                results.add(norm)
                val noA = norm.replace("a", "").takeIf { it.length >= 2 }
                if (noA != null) results.add(noA)
            }
        }
        return results
    }

    private fun normalizePhoneticSkeleton(roman: String): String {
        var s = roman.lowercase(Locale.ROOT)
            .replace("ph", "f")
            .replace("bh", "v")
            .replace("chh", "c")
            .replace("ch", "c")
            .replace("sh", "s")
            .replace("kh", "k")
            .replace("gh", "g")
            .replace("th", "t")
            .replace("dh", "d")
            .replace("jh", "j")
            .replace("z", "j")
            .replace("q", "k")
            .replace("w", "o")
            .replace("y", "i")
            .replace("ee", "i")
            .replace("oo", "u")
            .replace("ou", "o")
            .replace("au", "o")
            .replace("aa", "a")
            .replace(Regex("[^a-z0-9+]"), "")
        // Collapse repeated consecutive characters (e.g. "abbu" -> "abu")
        val sb = StringBuilder(s.length)
        for (ch in s) {
            if (sb.isEmpty() || sb[sb.length - 1] != ch) {
                sb.append(ch)
            }
        }
        s = sb.toString()
        return s
    }

    private fun transliterateBengali(text: String, oInitialAsA: Boolean): String {
        val out = StringBuilder()
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            val next = text.getOrNull(i + 1)
            when (ch) {
                'অ' -> out.append(if (oInitialAsA) "a" else "o")
                'আ', 'া' -> out.append("a")
                'ই', 'ঈ', 'ি', 'ী' -> out.append("i")
                'উ', 'ঊ', 'ু', 'ূ' -> out.append("u")
                'ঋ', 'ৃ' -> out.append("ri")
                'এ', 'ে' -> out.append("e")
                'ঐ', 'ৈ' -> out.append("oi")
                'ও', 'ো' -> out.append("o")
                'ঔ', 'ৌ' -> out.append("ou")
                'ং' -> out.append("ng")
                'ঃ' -> Unit
                'ঁ' -> Unit
                '্' -> Unit
                'ৎ' -> out.append("t")
                else -> {
                    val cons = BENGALI_CONSONANTS[ch]
                    if (cons != null) {
                        out.append(cons)
                        val nextIsVowelOrVirama = next != null && (next in BENGALI_VOWEL_SIGNS || next == '্' || next == 'ঁ' || next == 'ং')
                        val atWordEnd = next == null || next.isWhitespace() || !next.isLetter()
                        if (!nextIsVowelOrVirama && !atWordEnd) {
                            out.append(if (oInitialAsA) "a" else "o")
                        }
                    } else {
                        out.append(ch)
                    }
                }
            }
            i++
        }
        return out.toString()
    }

    private val BENGALI_VOWEL_SIGNS = setOf('া', 'ি', 'ী', 'ু', 'ূ', 'ৃ', 'ে', 'ৈ', 'ো', 'ৌ')
    private val BENGALI_CONSONANTS = mapOf(
        'ক' to "k", 'খ' to "kh", 'গ' to "g", 'ঘ' to "gh", 'ঙ' to "ng",
        'চ' to "ch", 'ছ' to "chh", 'জ' to "j", 'ঝ' to "jh", 'ঞ' to "n",
        'ট' to "t", 'ঠ' to "th", 'ড' to "d", 'ঢ' to "dh", 'ণ' to "n",
        'ত' to "t", 'থ' to "th", 'দ' to "d", 'ধ' to "dh", 'ন' to "n",
        'প' to "p", 'ফ' to "f", 'ব' to "b", 'ভ' to "bh", 'ম' to "m",
        'য' to "j", 'র' to "r", 'ল' to "l", 'শ' to "sh", 'ষ' to "sh",
        'স' to "s", 'হ' to "h", 'ড়' to "r", 'ঢ়' to "r", 'য়' to "y"
    )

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
