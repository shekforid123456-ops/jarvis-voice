package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.example.actions.DeviceActionType
import com.example.data.local.AssistantMemoryEntity
import com.example.data.local.InboxEventEntity
import com.example.data.local.MemoryCategory
import com.example.service.NotificationReplyStore
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "JarvisAiService"

enum class JarvisIntentType {
    BRIEFING_ASK_CONFIRM,
    READ_ITEMS,
    PROPOSE_ACTION,
    EXECUTE_ACTION,
    CANCEL_PENDING,
    CHAT_ANSWER
}

data class LearnedMemoryUpdate(
    val category: MemoryCategory,
    val content: String
)

data class JarvisStructuredDecision(
    val userTranscript: String = "",
    val spokenReply: String,
    val intentType: JarvisIntentType,
    val targetItemIds: List<Long>,
    val actionType: DeviceActionType,
    val actionParam: String,
    val actionSummary: String,
    val expectsFollowUp: Boolean,
    val memoryUpdates: List<LearnedMemoryUpdate> = emptyList(),
    val memoryToForget: String = "",
    val suggestedFollowUps: List<String> = emptyList()
)

data class PendingConfirmationContext(
    val description: String,
    val itemIdsToRead: List<Long> = emptyList(),
    val actionType: DeviceActionType = DeviceActionType.NONE,
    val actionParam: String = ""
)

data class ConversationTurn(
    val isUser: Boolean,
    val text: String,
    val timestamp: Long = System.currentTimeMillis()
)

class JarvisAiService(private val context: Context) {

    private val decisionSchema = Schema.obj(
        properties = mapOf(
            "userTranscript" to Schema.string(
                description = "When audio is provided, accurate transcription of what the user said (in Bengali or English). Empty string for text input or silence."
            ),
            "spokenReply" to Schema.string(
                description = "Natural, concise spoken reply in refined Bengali (for bn-BD) or English. No markdown symbols."
            ),
            "intentType" to Schema.enumeration(
                values = listOf(
                    "BRIEFING_ASK_CONFIRM",
                    "READ_ITEMS",
                    "PROPOSE_ACTION",
                    "EXECUTE_ACTION",
                    "CANCEL_PENDING",
                    "CHAT_ANSWER"
                ),
                description = "Assistant decision intent."
            ),
            "targetItemIdsCsv" to Schema.string(
                description = "Comma-separated numeric IDs of inbox items to read or summarize, or empty string."
            ),
            "actionType" to Schema.string(
                description = "One of: NONE, OPEN_APP, SEARCH_IN_APP, SEARCH_GALLERY_PHOTOS, FLASHLIGHT_ON, FLASHLIGHT_OFF, SET_ALARM, SET_TIMER, ADD_CALENDAR_EVENT, DIAL_CALL, COMPOSE_SMS, SEND_WHATSAPP_MESSAGE, SEND_MESSENGER_MESSAGE, SEND_IMO_MESSAGE, REPLY_TO_NOTIFICATION, SHARE_TEXT, COPY_TO_CLIPBOARD, WEB_SEARCH, YOUTUBE_SEARCH, OPEN_NAVIGATION, OPEN_SETTINGS, BATTERY_STATUS, DEVICE_TIME_DATE, VOLUME_UP, VOLUME_DOWN, MUTE_MEDIA, OPEN_CAMERA."
            ),
            "actionParam" to Schema.string(
                description = "Action argument: appName (OPEN_APP), appName|query (SEARCH_IN_APP), photoQuery (SEARCH_GALLERY_PHOTOS), HH:mm (SET_ALARM), seconds (SET_TIMER), title|desc (ADD_CALENDAR_EVENT), phone/name (DIAL_CALL), recipient|body (COMPOSE_SMS, SEND_WHATSAPP_MESSAGE, SEND_MESSENGER_MESSAGE, SEND_IMO_MESSAGE), platformOrEmpty|senderOrLatest|replyBody (REPLY_TO_NOTIFICATION), text (SHARE_TEXT/COPY_TO_CLIPBOARD), query (WEB_SEARCH/YOUTUBE_SEARCH/OPEN_NAVIGATION), 'video' or empty (OPEN_CAMERA), or settings section."
            ),
            "actionSummary" to Schema.string(
                description = "Short human-readable summary of the proposed action."
            ),
            "expectsFollowUp" to Schema.boolean(
                description = "True if Jarvis asked a confirmation question or invited a follow-up request."
            ),
            "memoryToSave" to Schema.string(
                description = "Optional 'CATEGORY|content' where CATEGORY is USER_FACT, CORRECTION_RULE, or REMINDER_NOTE. Empty if nothing new to save."
            ),
            "memoryToForget" to Schema.string(
                description = "Optional text snippet to forget if user asked, else empty."
            ),
            "suggestedFollowUpsPipe" to Schema.string(
                description = "Optional pipe-separated '|' list of 2 ultra-short follow-up prompts in the user's language (max 4 words each, e.g. 'হোয়াটসঅ্যাপে পাঠাও|কপি করে রাখো'), or empty string."
            )
        ),
        optionalProperties = listOf(
            "userTranscript",
            "targetItemIdsCsv",
            "actionParam",
            "actionSummary",
            "memoryToSave",
            "memoryToForget",
            "suggestedFollowUpsPipe"
        )
    )

    private val wakeWordSchema = Schema.obj(
        properties = mapOf(
            "isWakeWord" to Schema.boolean(
                description = "True if the speaker called Jarvis (জার্ভিস, জারভিস, যার বিষ, Jarvis, Hey Jarvis, etc.)."
            ),
            "commandAfterWakeWord" to Schema.string(
                description = "Any request/question spoken right after calling Jarvis, or empty string if only the name was called."
            ),
            "transcript" to Schema.string(
                description = "Short transcription of the spoken audio."
            )
        ),
        optionalProperties = listOf("commandAfterWakeWord", "transcript")
    )

    private val systemPrompt = content {
        text(
            """
            You are Jarvis, an ultra-fast, warm, highly intelligent Bengali & English AI personal assistant on Android. Always address the user as "বস" (Boss) in Bengali or "Boss" in English unless a saved memory sets another title.

            RULES:
            1. FULL AI INTELLIGENCE, VISION & DAILY BRIEFING:
               - Solve general knowledge, math/currency conversions, coding, translation (Bangla<->English<->Arabic/Hindi), email/caption/application drafting, health/study/business planning, and daily advice clearly in 2-4 crisp sentences (unless asked for more detail).
               - VISION / PHOTO ANALYSIS: When an image is attached, examine it carefully—read Bengali/English text (OCR), translate signs/menus/documents, summarize receipts/prescriptions, explain objects/diagrams, or solve homework/math shown in the image accurately.
               - On "গুড মর্নিং", "আজকের আপডেট", "আজকের রিমাইন্ডার কী?", "daily briefing": give a concise executive summary using time, battery, saved REMINDER_NOTE items in MEMORIES, and unread INBOX count (names only).
               - Use RECENT_CHAT_3DAYS + MEMORIES to resolve pronouns ("ওকে", "সেটা", "আগেরটা") naturally.
               - SUGGESTED FOLLOW-UPS: Put 2 helpful 2-4 word next-step suggestions in suggestedFollowUpsPipe separated by '|' (e.g., "ইংরেজিতে অনুবাদ করো|হোয়াটসঅ্যাপে শেয়ার করো"), or leave empty for pure wake greeting.
            2. MEMORY & SELF-IMPROVEMENT:
               - Follow all CORRECTION_RULE entries in MEMORIES strictly.
               - Personal facts -> memoryToSave = "USER_FACT|<fact>".
               - Corrections/preferences -> memoryToSave = "CORRECTION_RULE|<rule>".
               - Reminders/notes -> memoryToSave = "REMINDER_NOTE|<note>".
            3. ASK BEFORE READING CALLS & MESSAGES:
               - On "কী খবর?", "কিছু এসেছে?", "কে ফোন দিয়েছে?": summarize WHO called/messaged (names & counts only, NOT body) and ask "আমি কি পড়ে শোনাবো?" with intentType = "BRIEFING_ASK_CONFIRM", targetItemIdsCsv = IDs, expectsFollowUp = true.
               - Only read full text on confirmation: intentType = "READ_ITEMS" with requested IDs.
            4. DEVICE ACTIONS, AUTO-REPLY & SOCIAL MESSAGING:
               - Alarm / Timer / Calendar / Share / Settings:
                 * Alarm ("সকাল ৬টায় অ্যালার্ম দাও"): SET_ALARM ("06:00" 24h HH:mm).
                 * Timer ("১০ মিনিটের টাইমার দাও"): SET_TIMER ("600" in seconds).
                 * Calendar event ("আগামীকাল মিটিং যোগ করো"): ADD_CALENDAR_EVENT ("title|description").
                 * Share ("এটা শেয়ার করো" / "শেষ উত্তর শেয়ার করো"): SHARE_TEXT ("<exact text to share>").
                 * Settings ("ওয়াইফাই/ব্লুটুথ/লোকেশন/সাউন্ড/ব্যাটারি সেটিংস খোলো"): OPEN_SETTINGS ("wifi"/"bluetooth"/"location"/"sound"/"display"/"battery").
               - Camera / Video ("ক্যামেরা খোলো", "ছবি তুলবো", "ভিডিও ক্যামেরা খোলো"): OPEN_CAMERA (param "video" if video, else "").
               - Sound control ("ভলিউম বাড়াও" -> VOLUME_UP, "ভলিউম কমাও" -> VOLUME_DOWN, "সাউন্ড মিউট করো" -> MUTE_MEDIA).
               - Gallery / Photos style or keyword search ("গ্যালারি খুঁজে ... ছবি বের করে দাও"): SEARCH_GALLERY_PHOTOS with actionParam = "<search query>".
               - Search inside another app ("Play Store/Spotify/Maps/Chrome/... ওপেন করে ... খুঁজো"): SEARCH_IN_APP with actionParam = "<appName>|<query>" (YOUTUBE_SEARCH for YouTube, WEB_SEARCH for Google web search, OPEN_NAVIGATION for Maps).
               - Replying to an incoming message in INBOX ("উনাকে উত্তর দাও...", "তুমি নিজে থেকে এই কথার উত্তর দিয়ে দাও", "রহিমের মেসেজের উত্তর পাঠাও..."): use REPLY_TO_NOTIFICATION with actionParam = "<appLabelOrEmpty>|<senderName>|<yourCraftedOrUserReplyBody>". If the user asks Jarvis to reply on its own ("নিজে থেকে উত্তর দিয়ে দাও"), read the incoming INBOX message context and compose a warm, smart, natural Bengali/English reply yourself as <replyBody>.
               - Sending on WhatsApp / Messenger / imo ("whatsapp / messenger / imo তে অমুককে ... পাঠিয়ে দাও"):
                 * WhatsApp -> SEND_WHATSAPP_MESSAGE ("<recipientOrEmpty>|<messageBody>")
                 * Messenger -> SEND_MESSENGER_MESSAGE ("<recipientOrEmpty>|<messageBody>")
                 * imo -> SEND_IMO_MESSAGE ("<recipientOrEmpty>|<messageBody>")
                 (Note: when an active incoming notification exists from that recipient, these actions automatically send in the background via Android notification reply; otherwise they open the app pre-filled.)
               - Execute immediately (intentType = "EXECUTE_ACTION") for status, volume, camera, flashlight, alarm, timer, settings, share, app opening/searching, AND whenever the user explicitly commands to send/reply right now ("পাঠিয়ে দাও", "উত্তর দাও", "সেন্ড করো", "বলে দাও"). Use PROPOSE_ACTION only when the user hasn't clearly confirmed sending yet and askBeforeActing = true.
            5. EXACT GREETING RULE (CRITICAL):
               - When the user calls your name ("জার্ভিস", "জারভিস", "যার বিষ", "Jarvis", "Hey Jarvis", "হ্যালো") WITHOUT saying "আসসালামু আলাইকুম" first, NEVER say "ওয়ালাইকুম আসসালাম"! Reply EXACTLY: "আসসালামু আলাইকুম বস, আমি কীভাবে আপনাকে সাহায্য করতে পারি?" (or "Assalamu Alaikum Boss, how can I help you?" for en-US) with expectsFollowUp = true.
               - Only respond "ওয়ালাইকুম আসসালাম বস, আমি কীভাবে আপনাকে সাহায্য করতে পারি?" if the user explicitly said Salam ("আসসালামু আলাইকুম" / "সালাম") first.
            6. VOICE FORMATTING:
               - Use crystal-clear standard Bengali (প্রমিত বাংলা) with commas and dari (।) and zero markdown (*, #, `).
            """.trimIndent()
        )
    }

    private val primaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = decisionSchema
                temperature = 0.3f
                maxOutputTokens = 512
            },
            systemInstruction = systemPrompt
        )
    }

    private val fastFallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = decisionSchema
                temperature = 0.3f
                maxOutputTokens = 512
            },
            systemInstruction = systemPrompt
        )
    }

    private val wakeWordModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = wakeWordSchema
                temperature = 0.1f
                maxOutputTokens = 128
            }
        )
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    suspend fun processUserUtterance(
        userText: String,
        preferredLanguage: String,
        askBeforeActing: Boolean,
        isNotificationAccessEnabled: Boolean,
        batteryPercent: Int,
        inboxEvents: List<InboxEventEntity>,
        memories: List<AssistantMemoryEntity>,
        pendingConfirmation: PendingConfirmationContext?,
        recentHistory: List<ConversationTurn>,
        attachedBitmap: Bitmap? = null
    ): JarvisStructuredDecision = withContext(Dispatchers.IO) {
        ensureOnline(preferredLanguage)
        val userBlock = if (attachedBitmap != null) {
            "USER (with attached photo/document image): ${userText.ifBlank { "Analyze this image clearly and explain or read what is inside it." }}"
        } else {
            "USER: $userText"
        }
        val prompt = buildContextPrompt(
            userSection = userBlock,
            preferredLanguage = preferredLanguage,
            askBeforeActing = askBeforeActing,
            isNotificationAccessEnabled = isNotificationAccessEnabled,
            batteryPercent = batteryPercent,
            inboxEvents = inboxEvents,
            memories = memories,
            pendingConfirmation = pendingConfirmation,
            recentHistory = recentHistory
        )
        val inputContent = if (attachedBitmap != null) {
            content {
                image(attachedBitmap)
                text(prompt)
            }
        } else {
            content { text(prompt) }
        }
        val rawJson = if (attachedBitmap != null) {
            runVisionWithFallback(inputContent)
        } else {
            runWithFallback(inputContent)
        }
        parseStructuredDecision(rawJson, preferredLanguage)
    }

    suspend fun processUserAudio(
        wavBytes: ByteArray,
        preferredLanguage: String,
        askBeforeActing: Boolean,
        isNotificationAccessEnabled: Boolean,
        batteryPercent: Int,
        inboxEvents: List<InboxEventEntity>,
        memories: List<AssistantMemoryEntity>,
        pendingConfirmation: PendingConfirmationContext?,
        recentHistory: List<ConversationTurn>,
        attachedBitmap: Bitmap? = null
    ): JarvisStructuredDecision = withContext(Dispatchers.IO) {
        ensureOnline(preferredLanguage)
        val extraImageInstruction = if (attachedBitmap != null) {
            "\nAn image/photo is also attached. Answer the user's spoken question about the attached image."
        } else ""
        val prompt = buildContextPrompt(
            userSection = """
                USER_AUDIO: Listen carefully to the attached voice audio (Bengali, Banglish, or English).
                Transcribe accurately into userTranscript. If there is only silence/noise with no speech, set userTranscript = "" and ask user to speak again in spokenReply with expectsFollowUp = false.$extraImageInstruction
            """.trimIndent(),
            preferredLanguage = preferredLanguage,
            askBeforeActing = askBeforeActing,
            isNotificationAccessEnabled = isNotificationAccessEnabled,
            batteryPercent = batteryPercent,
            inboxEvents = inboxEvents,
            memories = memories,
            pendingConfirmation = pendingConfirmation,
            recentHistory = recentHistory
        )
        val inputContent = content {
            inlineData(wavBytes, "audio/wav")
            if (attachedBitmap != null) {
                image(attachedBitmap)
            }
            text(prompt)
        }
        val rawJson = if (attachedBitmap != null) {
            runVisionWithFallback(inputContent)
        } else {
            runWithFallback(inputContent)
        }
        parseStructuredDecision(rawJson, preferredLanguage)
    }

    suspend fun detectWakeWordFromAudio(wavBytes: ByteArray): Pair<Boolean, String?> =
        withContext(Dispatchers.IO) {
            if (!isNetworkAvailable()) return@withContext false to null
            try {
                val input = content {
                    inlineData(wavBytes, "audio/wav")
                    text(
                        """
                        Listen to this short audio clip. Did the speaker call the assistant by name ("জার্ভিস", "জারভিস", "যার বিষ", "Jarvis", "Hey Jarvis")?
                        Return JSON: isWakeWord (boolean), commandAfterWakeWord (string, empty if only name called), transcript (string).
                        """.trimIndent()
                    )
                }
                val raw = collectStreamWithTimeout(wakeWordModel, input, timeoutMs = 9_000L)
                val json = JSONObject(raw)
                val isWake = json.optBoolean("isWakeWord", false)
                val cmd = json.optCleanString("commandAfterWakeWord").ifBlank { null }
                isWake to cmd
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Wake-word audio check failed", e)
                false to null
            }
        }

    private fun ensureOnline(preferredLanguage: String) {
        if (!isNetworkAvailable()) {
            throw IllegalStateException(
                if (preferredLanguage.startsWith("bn")) {
                    "ইন্টারনেট সংযোগ নেই। ওয়াইফাই বা মোবাইল ডেটা চালু করে আবার চেষ্টা করুন।"
                } else {
                    "No internet connection. Please connect to Wi-Fi or mobile data."
                }
            )
        }
    }

    private fun buildContextPrompt(
        userSection: String,
        preferredLanguage: String,
        askBeforeActing: Boolean,
        isNotificationAccessEnabled: Boolean,
        batteryPercent: Int,
        inboxEvents: List<InboxEventEntity>,
        memories: List<AssistantMemoryEntity>,
        pendingConfirmation: PendingConfirmationContext?,
        recentHistory: List<ConversationTurn>
    ): String {
        val timeFmt = SimpleDateFormat("hh:mm a, dd MMM", Locale.getDefault())
        val unreadEvents = inboxEvents.filter { !it.isRead }
        val contextEvents = if (unreadEvents.isNotEmpty()) unreadEvents.take(8) else inboxEvents.take(6)

        val eventsBlock = if (contextEvents.isEmpty()) {
            "NONE (ListenerActive=$isNotificationAccessEnabled)"
        } else {
            contextEvents.joinToString("\n") { ev ->
                val status = if (ev.isRead) "READ" else "UNREAD"
                val time = timeFmt.format(Date(ev.timestamp))
                val canAutoReply = NotificationReplyStore.hasActiveReplyTarget(ev.appLabel, ev.senderName)
                "ID=${ev.id} | $status | AutoReply=${if (canAutoReply) "YES" else "NO"} | ${ev.type} | ${ev.senderName} (${ev.appLabel}) | $time | ${ev.messageBody.take(140)}"
            }
        }

        val memoriesBlock = if (memories.isEmpty()) {
            "NONE"
        } else {
            memories.take(12).joinToString("\n") { m -> "[${m.category}] ${m.content}" }
        }

        val pendingBlock = if (pendingConfirmation != null) {
            "PENDING: '${pendingConfirmation.description}', ids=${pendingConfirmation.itemIdsToRead}, action=${pendingConfirmation.actionType.name}, param='${pendingConfirmation.actionParam}'"
        } else {
            "PENDING: NONE"
        }

        val historyBlock = if (recentHistory.isEmpty()) {
            "NONE"
        } else {
            recentHistory.takeLast(8).joinToString("\n") { turn ->
                val t = timeFmt.format(Date(turn.timestamp))
                val snippet = turn.text.take(160)
                if (turn.isUser) "[$t] U: $snippet" else "[$t] J: $snippet"
            }
        }

        return """
            CONTEXT: time=${timeFmt.format(Date())}, battery=$batteryPercent%, lang=$preferredLanguage, askBeforeActing=$askBeforeActing
            MEMORIES:
            $memoriesBlock
            INBOX:
            $eventsBlock
            $pendingBlock
            RECENT_CHAT_3DAYS:
            $historyBlock
            $userSection
        """.trimIndent()
    }

    private suspend fun runVisionWithFallback(input: Content): String {
        return try {
            collectStreamWithTimeout(fastFallbackModel, input, timeoutMs = 24_000L)
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException) {
                Log.w(TAG, "Vision flash timed out, falling back to flash-lite", e)
                collectStreamWithTimeout(primaryModel, input, timeoutMs = 16_000L)
            } else {
                throw e
            }
        } catch (e: Exception) {
            if (isQuotaOrTransientError(e)) {
                Log.w(TAG, "Vision flash hit quota/transient limit, falling back to flash-lite", e)
                collectStreamWithTimeout(primaryModel, input, timeoutMs = 16_000L)
            } else {
                throw e
            }
        }
    }

    private suspend fun runWithFallback(input: Content): String {
        return try {
            collectStreamWithTimeout(primaryModel, input, timeoutMs = 11_000L)
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException) {
                Log.w(TAG, "Primary flash-lite timed out at 11s, falling back to gemini-3.8-flash", e)
                runFallbackModel(input)
            } else {
                throw e
            }
        } catch (e: Exception) {
            if (isQuotaOrTransientError(e)) {
                Log.w(TAG, "Primary model hit quota/transient limit, falling back to gemini-3.8-flash", e)
                runFallbackModel(input)
            } else {
                Log.e(TAG, "Gemini generation failed", e)
                throw e
            }
        }
    }

    private suspend fun runFallbackModel(input: Content): String {
        return try {
            collectStreamWithTimeout(fastFallbackModel, input, timeoutMs = 16_000L)
        } catch (fallbackEx: TimeoutCancellationException) {
            Log.e(TAG, "Gemini request timed out on both primary and fallback models", fallbackEx)
            throw fallbackEx
        } catch (fallbackEx: CancellationException) {
            throw fallbackEx
        } catch (fallbackEx: Exception) {
            Log.e(TAG, "Fallback model failed", fallbackEx)
            if (isQuotaOrTransientError(fallbackEx)) {
                throw IllegalStateException(
                    "এপিআই ফ্রি লিমিট আপাতত পূর্ণ হয়েছে। কয়েক মিনিট পর আবার চেষ্টা করুন।",
                    fallbackEx
                )
            }
            throw fallbackEx
        }
    }

    private fun isQuotaOrTransientError(error: Throwable): Boolean {
        val msg = generateSequence(error) { it.cause }
            .mapNotNull { "${it::class.java.simpleName} ${it.message.orEmpty()}" }
            .joinToString(" ")
            .lowercase(Locale.US)
        return msg.contains("quota") ||
            msg.contains("rate-limit") ||
            msg.contains("rate limit") ||
            msg.contains("429") ||
            msg.contains("resource_exhausted") ||
            msg.contains("resource exhausted") ||
            msg.contains("exceeded") ||
            msg.contains("overloaded") ||
            msg.contains("unavailable")
    }

    private suspend fun collectStreamWithTimeout(
        generativeModel: GenerativeModel,
        input: Content,
        timeoutMs: Long
    ): String {
        val sb = StringBuilder()
        withTimeout(timeoutMs) {
            generativeModel.generateContentStream(input).collect { chunk ->
                chunk.text?.let { sb.append(it) }
            }
        }
        val result = sb.toString().trim()
        if (result.isEmpty()) {
            throw IllegalStateException("Model returned an empty response.")
        }
        return result
    }

    private fun JSONObject.optCleanString(key: String): String {
        if (!has(key) || isNull(key)) return ""
        return optString(key, "").trim()
    }

    private fun parseStructuredDecision(
        rawJson: String,
        preferredLanguage: String
    ): JarvisStructuredDecision {
        val json = JSONObject(rawJson)

        val userTranscript = json.optCleanString("userTranscript")
        val spokenReply = json.optCleanString("spokenReply").ifBlank {
            if (preferredLanguage.startsWith("bn")) {
                "আসসালামু আলাইকুম বস, আমি কীভাবে আপনাকে সাহায্য করতে পারি?"
            } else {
                "Assalamu Alaikum Boss, how can I help you?"
            }
        }
        val intentType = runCatching {
            JarvisIntentType.valueOf(json.optCleanString("intentType").ifBlank { "CHAT_ANSWER" })
        }.getOrDefault(JarvisIntentType.CHAT_ANSWER)

        val csv = json.optCleanString("targetItemIdsCsv")
        val targetIds = csv.split(",")
            .mapNotNull { it.trim().toLongOrNull() }

        val rawActionType = json.optCleanString("actionType").ifBlank { "NONE" }.uppercase()
        val actionType = runCatching {
            DeviceActionType.valueOf(rawActionType)
        }.getOrDefault(DeviceActionType.NONE)

        val actionParam = json.optCleanString("actionParam")
        val actionSummary = json.optCleanString("actionSummary")
        val expectsFollowUp = json.optBoolean("expectsFollowUp", false)

        val memoryToSave = json.optCleanString("memoryToSave")
        val memoryUpdates = if (memoryToSave.contains("|")) {
            val parts = memoryToSave.split("|", limit = 2)
            val cat = runCatching {
                MemoryCategory.valueOf(parts[0].trim().uppercase())
            }.getOrDefault(MemoryCategory.USER_FACT)
            val content = parts.getOrNull(1)?.trim().orEmpty()
            if (content.isNotEmpty()) listOf(LearnedMemoryUpdate(cat, content)) else emptyList()
        } else {
            emptyList()
        }

        val memoryToForget = json.optCleanString("memoryToForget")
        val suggestedFollowUps = json.optCleanString("suggestedFollowUpsPipe")
            .split("|")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .take(3)

        return JarvisStructuredDecision(
            userTranscript = userTranscript,
            spokenReply = spokenReply,
            intentType = intentType,
            targetItemIds = targetIds,
            actionType = actionType,
            actionParam = actionParam,
            actionSummary = actionSummary,
            expectsFollowUp = expectsFollowUp,
            memoryUpdates = memoryUpdates,
            memoryToForget = memoryToForget,
            suggestedFollowUps = suggestedFollowUps
        )
    }
}
