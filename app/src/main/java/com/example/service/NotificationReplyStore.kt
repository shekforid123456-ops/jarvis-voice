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

        val appLabel = runCatching {
            val info = context.packageManager.getApplicationInfo(pkg, 0)
            context.packageManager.getApplicationLabel(info).toString()
        }.getOrElse { pkg.substringAfterLast('.') }

        if (!NotificationClassifier.isTrackedSocialMessagingPackage(pkg, appLabel)) return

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

    fun findMatchedSenderName(platformHint: String, recipientQuery: String): String? {
        return findBestTarget(platformHint, recipientQuery)?.senderName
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

        return platformFiltered
            .asSequence()
            .mapNotNull { target ->
                val score = scoreRecipientMatch(target.senderName, recipientQuery)
                if (score > 0) target to score else null
            }
            .sortedByDescending { it.second }
            .firstOrNull()
            ?.first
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
            .replace(Regex("""\s+"""), " ")
            .trim()
            .lowercase(Locale.ROOT)
    }

    /**
     * Checks whether a candidate contact/sender name matches a user query across scripts
     * (e.g. Bengali "শেখ ফরিদ এ" <-> "Shekhforid A", "রিপা আপু" <-> "ripa appu", "অনু" <-> "Anu").
     */
    fun phoneticNameMatches(candidate: String, query: String): Boolean {
        return scoreRecipientMatch(candidate, query) > 0
    }

    /**
     * Returns a 0..100 match confidence score between a saved/notification name and a query.
     * Higher scores represent stricter matches so callers always pick the strongest contact candidate.
     */
    fun scoreRecipientMatch(candidate: String, query: String): Int {
        val cleanCand = cleanRecipientQuery(candidate)
        val cleanQuery = cleanRecipientQuery(query)
        if (cleanCand.isBlank() || cleanQuery.isBlank()) return 0

        if (cleanCand == cleanQuery) return 100

        val coreCand = stripHonorificsAndTitles(cleanCand)
        val coreQuery = stripHonorificsAndTitles(cleanQuery)
        if (coreCand.isNotBlank() && coreCand == coreQuery) return 94

        if (cleanQuery.length >= 3 && cleanCand.contains(cleanQuery)) return 88
        if (coreQuery.length >= 3 && coreCand.contains(coreQuery)) return 84
        if (coreCand.length >= 3 && coreQuery.contains(coreCand)) return 82

        val candVariants = phoneticVariants(cleanCand) +
            if (coreCand.isNotBlank() && coreCand != cleanCand) phoneticVariants(coreCand) else emptySet()
        val queryVariants = phoneticVariants(cleanQuery) +
            if (coreQuery.isNotBlank() && coreQuery != cleanQuery) phoneticVariants(coreQuery) else emptySet()

        if (candVariants.any { cv -> cv.length >= 2 && cv in queryVariants }) {
            return 86
        }

        // Consonant-skeleton matching catches Bengali/English vowel variation
        // (e.g. "শেখ ফরিদ" <-> "Shekhforid A" / "Sheikh Farid", "রহিম" <-> "Rahim", "করিম" <-> "Karim").
        val candSkeletons = candVariants.map { consonantSkeleton(it) }.filter { it.length >= 3 }.toSet()
        val querySkeletons = queryVariants.map { consonantSkeleton(it) }.filter { it.length >= 3 }.toSet()
        if (candSkeletons.any { cs -> cs in querySkeletons }) {
            return 80
        }
        if (candSkeletons.any { cs -> querySkeletons.any { qs -> cs.length >= 4 && (cs.startsWith(qs) || qs.startsWith(cs)) } }) {
            return 74
        }

        // Multi-token coverage: e.g. "শেখ ফরিদ" -> tokens ["শেখ", "ফরিদ"] matched inside "Shekhforid A" or "Sheikh Farid"
        val candTokens = (cleanCand.split(Regex("\\s+")) + coreCand.split(Regex("\\s+")))
            .map { it.trim() }.filter { it.length >= 2 }.distinct()
        val queryTokens = (coreQuery.split(Regex("\\s+")).filter { it.length >= 2 })
            .ifEmpty { cleanQuery.split(Regex("\\s+")).filter { it.length >= 2 } }
            .distinct()

        if (queryTokens.isNotEmpty() && candTokens.isNotEmpty()) {
            val matchedTokens = queryTokens.count { qt ->
                val qtVars = phoneticVariants(qt)
                candTokens.any { ct ->
                    val ctVars = phoneticVariants(ct)
                    tokensMatchPhonetically(qtVars, ctVars)
                } || candVariants.any { cv ->
                    qtVars.any { qv -> qv.length >= 3 && cv.contains(qv) }
                }
            }
            if (matchedTokens == queryTokens.size && queryTokens.size >= 2) {
                return 76
            }
            if (matchedTokens >= 1 && queryTokens.size == 1 && queryTokens[0].length >= 3) {
                return 64
            }
        }

        // Prefix or contained full phonetic string (min 3 chars to prevent single-letter false positives)
        if (candVariants.any { cv ->
                queryVariants.any { qv ->
                    qv.length >= 3 && cv.length >= 3 && (cv.contains(qv) || qv.contains(cv))
                }
            }
        ) {
            return 60
        }

        // Fuzzy phonetic distance for minor STT / spelling typos (e.g. "Shekforid" vs "Shekhforid")
        for (qv in queryVariants) {
            if (qv.length < 4) continue
            for (cv in candVariants) {
                if (cv.length < 4) continue
                val maxDist = if (minOf(qv.length, cv.length) >= 7) 2 else 1
                if (levenshteinDistance(qv, cv) <= maxDist) {
                    return 52
                }
            }
        }
        return 0
    }

    private fun tokensMatchPhonetically(qtVars: Set<String>, ctVars: Set<String>): Boolean {
        for (qv in qtVars) {
            if (qv.length < 2) continue
            val qSkel = consonantSkeleton(qv)
            for (cv in ctVars) {
                if (cv.length < 2) continue
                if (qv == cv) return true
                if (qv.length >= 3 && cv.length >= 3 && (cv.startsWith(qv) || qv.startsWith(cv))) return true
                val cSkel = consonantSkeleton(cv)
                if (qSkel.length >= 3 && qSkel == cSkel) return true
                if (minOf(qv.length, cv.length) >= 4 && levenshteinDistance(qv, cv) <= 1) return true
            }
        }
        return false
    }

    fun cleanRecipientQuery(raw: String): String {
        var s = raw.trim()
            .replace(Regex("""\(\d+\s*(messages?|বার্তা|মেসেজ)\)""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""^[“"'(\[]+|[”"')\]।,!?।.:;]+$"""), "")
            .replace(Regex("""\s+"""), " ")
            .lowercase(Locale.ROOT)
            .trim()

        val postpositionsAndFillers = listOf(
            " নামের লোককে", " নামের লোক", " নামের মানুষ", " নামের", " নামে", " নাম",
            "-কে", "-এর", "-রে", "-এ", "-তে",
            " কে", " এর", " রে", " এ", " তে",
            "কে", "এর", "রে"
        )
        var changed = true
        while (changed && s.length > 2) {
            changed = false
            for (suffix in postpositionsAndFillers) {
                if (s.endsWith(suffix) && s.length > suffix.length + 1) {
                    s = s.removeSuffix(suffix).trimEnd('-', ' ', '.', ',').trim()
                    changed = true
                    break
                }
            }
        }
        return s
    }

    fun stripHonorificsAndTitles(cleanLower: String): String {
        var s = cleanLower.trim()
        if (s.isEmpty()) return s

        val prefixes = listOf(
            "md. ", "md ", "mohammad ", "muhammad ", "mohammed ", "mst. ", "mst ",
            "মোঃ ", "মো. ", "মোহাম্মদ ", "মোছাম্মৎ ", "জনাব ", "mr. ", "mr ", "mrs. ", "mrs ", "ms. ", "ms "
        )
        for (prefix in prefixes) {
            if (s.startsWith(prefix) && s.length > prefix.length + 1) {
                s = s.removePrefix(prefix).trim()
                break
            }
        }

        val honorificSuffixes = listOf(
            " ভাইয়া", " ভাইয়া", " ভাইজান", " ভায়া", " ভাই",
            " আপু", " আপা", " আপি", " দাদা", " দিদি", " স্যার", " ম্যাম", " সাহেব", " বস",
            " bhaiya", " vaiya", " bhai", " vai", " appu", " apu", " apa",
            " dada", " didi", " sir", " madam", " ma'am", " shaheb", " boss", " bro",
            "ভাই", "আপু", "আপা"
        )
        var changed = true
        while (changed && s.length > 2) {
            changed = false
            for (suffix in honorificSuffixes) {
                if (s.endsWith(suffix) && s.length > suffix.length + 1) {
                    s = s.removeSuffix(suffix).trim()
                    changed = true
                    break
                }
            }
        }
        return s
    }

    /**
     * Converts a Bengali (or mixed) recipient query into a clean title-cased English Romanization
     * when no direct contact match exists yet.
     */
    fun transliterateToCleanEnglishName(raw: String): String {
        val cleaned = cleanRecipientQuery(raw)
        if (cleaned.isBlank()) return raw.trim()
        val roman = if (cleaned.any { it in '\u0980'..'\u09FF' }) {
            transliterateBengali(cleaned, oInitialAsA = false)
        } else {
            cleaned
        }
        return roman.split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .joinToString(" ") { word ->
                word.replaceFirstChar { ch -> ch.titlecase(Locale.US) }
            }
            .ifBlank { raw.trim() }
    }

    fun phoneticVariants(input: String): Set<String> {
        val clean = input.trim().lowercase(Locale.ROOT)
        if (clean.isEmpty()) return emptySet()

        val hasBengali = clean.any { it in '\u0980'..'\u09FF' }
        val rawForms = if (hasBengali) {
            listOf(
                transliterateBengali(clean, oInitialAsA = false),
                transliterateBengali(clean, oInitialAsA = true)
            )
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
            // Handle trailing single-letter initials in saved contacts like "Shekhforid A" -> "Shekhforid"
            val parts = form.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            if (parts.size >= 2 && parts.last().length == 1) {
                val withoutInitial = normalizePhoneticSkeleton(parts.dropLast(1).joinToString(" "))
                if (withoutInitial.length >= 2) results.add(withoutInitial)
            }
        }
        return results
    }

    private fun normalizePhoneticSkeleton(roman: String): String {
        val s = roman.lowercase(Locale.ROOT)
            .replace("sheikh", "sek")
            .replace("shaikh", "sek")
            .replace("shekh", "sek")
            .replace("syed", "said")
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
            .replace("rh", "r")
            .replace("z", "j")
            .replace("q", "k")
            .replace("w", "o")
            .replace("v", "v")
            .replace("y", "i")
            .replace("ee", "i")
            .replace("oo", "u")
            .replace("ou", "o")
            .replace("au", "o")
            .replace("ei", "e")
            .replace("ai", "e")
            .replace("aa", "a")
            .replace(Regex("[^a-z0-9+]"), "")

        val sb = StringBuilder(s.length)
        for (ch in s) {
            if (sb.isEmpty() || sb[sb.length - 1] != ch) {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun consonantSkeleton(phoneticRoman: String): String {
        if (phoneticRoman.isEmpty()) return ""
        val sb = StringBuilder(phoneticRoman.length)
        if (phoneticRoman[0] in setOf('a', 'e', 'i', 'o', 'u')) {
            sb.append('@')
        }
        for (ch in phoneticRoman) {
            if (ch !in setOf('a', 'e', 'i', 'o', 'u')) {
                if (sb.isEmpty() || sb[sb.length - 1] != ch) {
                    sb.append(ch)
                }
            }
        }
        return sb.toString()
    }

    private fun levenshteinDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)
        for (i in a.indices) {
            curr[0] = i + 1
            for (j in b.indices) {
                val cost = if (a[i] == b[j]) 0 else 1
                curr[j + 1] = minOf(
                    curr[j] + 1,
                    prev[j + 1] + 1,
                    prev[j] + cost
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[b.length]
    }

    private fun transliterateBengali(text: String, oInitialAsA: Boolean): String {
        val out = StringBuilder()
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            val next = text.getOrNull(i + 1)
            val next2 = text.getOrNull(i + 2)

            // Conjuncts: ক্ষ (ksh/kh) and জ্ঞ (gg)
            if (ch == 'ক' && next == '্' && next2 == 'ষ') {
                out.append(if (i == 0 || text.getOrNull(i - 1)?.isWhitespace() == true) "kh" else "kkh")
                i += 3
                continue
            }
            if (ch == 'জ' && next == '্' && next2 == 'ঞ') {
                out.append("gg")
                i += 3
                continue
            }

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
                '্' -> {
                    // ba-phala (্ব) after consonant is often silent in BD pronunciation (e.g. স্বপন -> shopon)
                    if (next == 'ব' && i > 0) {
                        out.append("o")
                        i += 2
                        continue
                    }
                }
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
