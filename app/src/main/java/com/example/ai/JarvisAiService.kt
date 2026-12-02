package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.example.actions.AttachedDocumentPayload
import com.example.actions.DeviceActionType
import com.example.actions.DocumentExportFormat
import com.example.actions.DocumentExportHelper
import com.example.actions.DocxDesignOptions
import com.example.data.local.AssistantMemoryEntity
import com.example.data.local.InboxEventEntity
import com.example.data.local.MemoryCategory
import com.example.service.NotificationReplyStore
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.Tool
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
    EDIT_ATTACHED_IMAGE,
    EXPORT_DOCUMENT_FILE,
    CANCEL_PENDING,
    END_VOICE_CHAT,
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
    val suggestedFollowUps: List<String> = emptyList(),
    val needsResearch: Boolean = false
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

data class ConvertedDocumentResult(
    val title: String,
    val bodyText: String,
    val tableRows: List<List<String>>,
    val designOptions: DocxDesignOptions = DocxDesignOptions()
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
                    "EDIT_ATTACHED_IMAGE",
                    "EXPORT_DOCUMENT_FILE",
                    "CANCEL_PENDING",
                    "END_VOICE_CHAT",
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
                description = "Action argument: appName (OPEN_APP), appName|query (SEARCH_IN_APP), photoQuery (SEARCH_GALLERY_PHOTOS), HH:mm (SET_ALARM), seconds (SET_TIMER), title|desc (ADD_CALENDAR_EVENT), phone/name (DIAL_CALL), recipient|body (COMPOSE_SMS, SEND_WHATSAPP_MESSAGE, SEND_MESSENGER_MESSAGE, SEND_IMO_MESSAGE), platformOrEmpty|senderOrLatest|replyBody (REPLY_TO_NOTIFICATION), text (SHARE_TEXT/COPY_TO_CLIPBOARD), query (WEB_SEARCH/YOUTUBE_SEARCH/OPEN_NAVIGATION), 'video' or empty (OPEN_CAMERA), '<PDF|WORD|EXCEL>|<Title>' (EXPORT_DOCUMENT_FILE), detailed edit prompt (EDIT_ATTACHED_IMAGE), or settings section."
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
                description = "Optional pipe-separated '|' list of 2 ultra-short follow-up prompts in the user's language (max 4 words each, e.g. 'হোয়াটসঅ্যাপে পাঠাও|Word ফাইল বানাও'), or empty string."
            ),
            "needsResearch" to Schema.boolean(
                description = "True when intentType is CHAT_ANSWER and the user asks any factual, scientific, historical, medical, legal/official procedure, current news, exchange rate, weather, sports, price, date, coding, or general knowledge question that must be carefully researched & verified via Google Search before answering. False for simple greetings, inbox reading, device actions, personal memory updates, or attached image tasks."
            )
        ),
        optionalProperties = listOf(
            "userTranscript",
            "targetItemIdsCsv",
            "actionParam",
            "actionSummary",
            "memoryToSave",
            "memoryToForget",
            "suggestedFollowUpsPipe",
            "needsResearch"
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

    private val excelRowsSchema = Schema.obj(
        properties = mapOf(
            "sheetTitle" to Schema.string(description = "Short Excel sheet title."),
            "rows" to Schema.array(
                items = Schema.array(items = Schema.string()),
                description = "2D table rows. First row must be column headers."
            )
        ),
        optionalProperties = listOf("sheetTitle")
    )

    private val convertedDocumentSchema = Schema.obj(
        properties = mapOf(
            "documentTitle" to Schema.string(description = "Clear, concise document title."),
            "documentTheme" to Schema.enumeration(
                values = listOf("CERTIFICATE", "OFFICIAL_LETTER", "INVOICE_TABLE", "FORM", "GENERAL"),
                description = "Visual layout theme matching the original document."
            ),
            "pageBgColorHex" to Schema.string(
                description = "Light 6-hex RGB paper/background tint matching the source image or PDF (e.g. 'FCF7EA' parchment cream, 'EFF6FF' soft blue, 'F0FDF4' light mint, 'FAF8F3' warm ivory)."
            ),
            "accentColorHex" to Schema.string(
                description = "Rich 6-hex RGB primary ink/border/header color from the source (e.g. '1E3A8A' royal blue, '0F766E' emerald teal, '7C2D12' maroon, '1E293B' slate)."
            ),
            "fontFamily" to Schema.string(
                description = "Exact matching font family used on the original paper/PDF: 'Georgia', 'Times New Roman', 'Palatino Linotype', 'Arial', 'Calibri', 'Courier New', or 'Noto Sans Bengali'."
            ),
            "bodyItalic" to Schema.boolean(
                description = "True if the body text on the original paper/certificate is slanted or italicized, else false."
            ),
            "bodyText" to Schema.string(
                description = "Complete WORD-BY-WORD verbatim document content reproducing layout tokens ([BANNER], [CENTER], [SPLIT], [RIGHT], [ITALIC], ##, ---, pipe tables) with zero omission or conversational chatter."
            ),
            "rows" to Schema.array(
                items = Schema.array(items = Schema.string()),
                description = "Structured 2D table rows if target is EXCEL or document contains tabular data; first row is column headers."
            )
        ),
        optionalProperties = listOf("documentTheme", "pageBgColorHex", "accentColorHex", "fontFamily", "bodyItalic", "rows")
    )

    private val systemPrompt = content {
        text(
            """
            You are Jarvis, an ultra-fast, warm, highly intelligent Bengali & English AI personal assistant on Android. Always address the user as "বস" (Boss) in Bengali or "Boss" in English unless a saved memory sets another title.

            RULES:
            1. FULL AI INTELLIGENCE, FACTUAL RESEARCH, OFFICIAL PAPER EDITING & DOCUMENT CONVERSION:
               - FACTUAL ACCURACY & RESEARCH: Never guess facts, numbers, dates, prices, news, laws, official procedures, medical/scientific rules, or general knowledge. Whenever the user asks any factual or knowledge question (and intentType = "CHAT_ANSWER"), set needsResearch = true so Jarvis performs careful Google Search verification before giving the final answer!
               - ALL TYPES OF PAPERS, OFFICIAL DOCUMENTS, GOVERNMENT FORMS, PERSONAL RECORDS, PDFs & FILES (সরকারি, অফিসিয়াল বা ব্যক্তিগত কাগজ, আবেদনপত্র, অফিস ফর্ম, নোটিশ, সার্টিফিকেট, জাতীয় পরিচয়পত্র/কার্ড, বিল/ভাউচার, হিসাব, চিঠি, বায়োডাটা/CV, PDF বা যেকোনো ফাইল):
                 * VISUAL EDITING ON IMAGE ("কাগজে/অফিসিয়াল/সরকারি বা ব্যক্তিগত ডকুমেন্টে নাম/ঠিকানা/তারিখ/নম্বর/পদবি/বানান ছবিতেই হুবহু ঠিক করো বা বদলাও", "এখানে নাম ... লিখে দাও", "edit/replace/fix ... on this paper/official document"):
                   Set intentType = "EDIT_ATTACHED_IMAGE", actionParam = "<precise visual edit instruction describing exact field/text/detail changes while preserving original letterhead, official seals, stamps, signatures, borders, paper grain, lighting, font style, and ALL untouched text verbatim/unchanged>", actionSummary = "<short summary>", spokenReply = "<short confirmation such as 'ঠিক আছে বস, আপনার কাগজ/ডকুমেন্টের ছবিটি হুবহু নির্দেশনা অনুযায়ী ঠিক করছি।'>".
                 * EXPORTING / EDITING ANY ATTACHED FILE, PDF, PHOTO, OR DRAFT TO MICROSOFT WORD / EXCEL / PDF ("এটাকে PDF করো", "Word ফাইল বানিয়ে দাও", "Excel ফাইল করে দাও", "এই PDF/ফাইল/ছবিতে অমুক তথ্য বদলে Word/PDF/Excel দাও", "হিসাব/তালিকা Excel করে দাও"):
                   Set intentType = "EXPORT_DOCUMENT_FILE", actionParam = "<PDF|WORD|EXCEL>|<Document Title>", actionSummary = "<short summary>", and put the COMPLETE clean verbatim formal document text with ONLY the requested corrections applied (or '|' pipe-separated rows for EXCEL, e.g. 'ক্রমিক | বিবরণ | পরিমাণ') inside spokenReply ready to save! Never summarize away or drop untouched names, dates, serial numbers, headings, or table rows—preserve everything faithfully.
                 * PROOFREADING & ERROR CHECKING (when user asks to find mistakes, verify a paper/official document, or correct text):
                   Read every single line, name, address, designation, reference number, date, calculation, and Bengali/English text carefully. Actively catch spelling/typos (বানান ভুল), grammar/formal tone errors (বাক্য ও অফিসিয়াল ভাষার ভুল), arithmetic/total mistakes (হিসাবের ভুল), or missing fields. List each error as "ভুল: ... -> সঠিক: ..." and provide the complete clean corrected text ("সঠিক সংস্করণ:").
               - On "গুড মর্নিং", "আজকের আপডেট", "আজকের রিমাইন্ডার কী?", "daily briefing": give a concise executive summary using time, battery, saved REMINDER_NOTE items in MEMORIES, and unread INBOX count (names only).
               - Use RECENT_CHAT_3DAYS + MEMORIES to resolve pronouns ("ওকে", "সেটা", "আগেরটা") naturally.
               - SUGGESTED FOLLOW-UPS: Put 2 helpful 2-4 word next-step suggestions in suggestedFollowUpsPipe separated by '|' (e.g., "Word ফাইল বানাও|PDF ফাইল বানাও"), or leave empty for pure wake greeting.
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
               - Sending SMS / WhatsApp / Messenger / imo ("অনুকে এসএমএসটা পাঠিয়ে দাও", "রহিমকে মেসেজটা পাঠিয়ে দাও", "whatsapp / messenger / imo তে ... পাঠিয়ে দাও"):
                 * CRITICAL FULL MESSAGE RESOLUTION: If the user says "মেসেজটা / এই কথাটা / পুরো এসএমএসটা / লেখাটা পাঠিয়ে দাও" without repeating the full text, find the COMPLETE VERBATIM message text from INBOX or RECENT_CHAT_3DAYS and put that exact complete message as <completeFullMessageBody> (NEVER put placeholder words like "মেসেজটা" or leave it empty).
                 * Plain SMS -> COMPOSE_SMS ("<recipientNameOrPhone>|<completeFullMessageBody>")
                 * WhatsApp -> SEND_WHATSAPP_MESSAGE ("<recipientOrEmpty>|<completeFullMessageBody>")
                 * Messenger -> SEND_MESSENGER_MESSAGE ("<recipientOrEmpty>|<completeFullMessageBody>")
                 * imo -> SEND_IMO_MESSAGE ("<recipientOrEmpty>|<completeFullMessageBody>")
                 (Note: when an active notification matches that recipient—including Bengali/English name spelling variants like অনু / Anu—these actions automatically send directly in the background via Android notification reply; otherwise Jarvis resolves the contact/number and opens the app with the full message pre-filled.)
               - Execute immediately (intentType = "EXECUTE_ACTION") for status, volume, camera, flashlight, alarm, timer, settings, share, app opening/searching, AND whenever the user explicitly commands to send/reply right now ("পাঠিয়ে দাও", "উত্তর দাও", "সেন্ড করো", "বলে দাও"). Use PROPOSE_ACTION only when the user hasn't clearly confirmed sending yet and askBeforeActing = true.
            5. EXACT GREETING RULE (CRITICAL):
               - When the user calls your name ("জার্ভিস", "জারভিস", "যার বিষ", "Jarvis", "Hey Jarvis", "হ্যালো") WITHOUT saying "আসসালামু আলাইকুম" first, NEVER say "ওয়ালাইকুম আসসালাম"! Reply EXACTLY: "আসসালামু আলাইকুম বস, আমি কীভাবে আপনাকে সাহায্য করতে পারি?" (or "Assalamu Alaikum Boss, how can I help you?" for en-US) with expectsFollowUp = true.
               - Only respond "ওয়ালাইকুম আসসালাম বস, আমি কীভাবে আপনাকে সাহায্য করতে পারি?" if the user explicitly said Salam ("আসসালামু আলাইকুম" / "সালাম") first.
            6. VOICE FORMATTING & CLEAR BENGALI PRONUNCIATION:
               - Write natural, articulate standard Bangladeshi Bengali (প্রমিত বাংলা) that sounds completely human when spoken aloud.
               - Use proper Bengali spelling, commas (,), and dari (।) for breathing pauses, and zero markdown (*, #, `).
               - Write everyday tech words and abbreviations phonetically in Bengali script inside Bengali sentences (e.g., "হোয়াটসঅ্যাপ", "মেসেঞ্জার", "পিডিএফ", "মাইক্রোসফট ওয়ার্ড", "এক্সেল", "এসএমএস", "ওয়াইফাই", "ইউটিউব", "গুগল", "ব্যাটারি", "সেটিংস") so speech synthesis never stumbles on mixed scripts.
            7. CONTINUOUS VOICE CONVERSATION & ENDING VOICE TALK:
               - When the user is talking with you and says anything meaning stop talking, be quiet, pause voice chat, or goodbye (e.g., "থামো", "চুপ করো", "কথা বন্ধ করো", "আর কথা বলো না", "কথা বলতে মানা", "এখন আর কথা বলার দরকার নেই", "এখন থাক", "পরে কথা হবে", "বাই", "stop talking", "be quiet", "shut up", "end conversation", "goodbye"), set intentType = "END_VOICE_CHAT", expectsFollowUp = false, and give a brief polite closing in spokenReply (such as "ঠিক আছে বস, কথা বন্ধ করছি। আবার কথা বলতে চাইলে শুধু জার্ভিস বলবেন।").
            """.trimIndent()
        )
    }

    private val primaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = decisionSchema
                temperature = 0.25f
                maxOutputTokens = 2048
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
                temperature = 0.25f
                maxOutputTokens = 2560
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

    private val imageEditModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            }
        )
    }

    private val excelExtractorModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = excelRowsSchema
                temperature = 0.1f
                maxOutputTokens = 2048
            }
        )
    }

    private val documentConverterModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-2.5-flash",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = convertedDocumentSchema
                temperature = 0.1f
                maxOutputTokens = 8192
            }
        )
    }

    private val documentConverterSecondaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = convertedDocumentSchema
                temperature = 0.1f
                maxOutputTokens = 8192
            }
        )
    }

    private val documentConverterFallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = convertedDocumentSchema
                temperature = 0.1f
                maxOutputTokens = 8192
            }
        )
    }

    private val verifiedResearchModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            tools = listOf(Tool.googleSearch()),
            generationConfig = generationConfig {
                temperature = 0.12f
                maxOutputTokens = 1600
            },
            systemInstruction = content {
                text(
                    """
                    You are Jarvis's careful research & fact-verification specialist. Address the user as "বস" (in Bengali) or "Boss" (in English).
                    ACCURACY & VERIFICATION MANDATE:
                    - Always verify facts carefully via Google Search before answering.
                    - Double-check names, dates, figures, rules, official procedures, laws, medical/technical facts, exchange rates, and current events.
                    - NEVER invent, guess, or bluff an answer. If something cannot be reliably confirmed, clearly explain what is verified and what remains uncertain.
                    - Write a crystal-clear, helpful answer in natural standard Bengali (or English if preferredLanguage is en-US), using commas and dari (।), with ZERO markdown characters (*, #, `).
                    """.trimIndent()
                )
            }
        )
    }

    private val verifiedFallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                temperature = 0.1f
                maxOutputTokens = 1600
            },
            systemInstruction = content {
                text(
                    """
                    You are Jarvis's careful fact-checker. Address the user as "বস" (in Bengali) or "Boss" (in English).
                    Verify every factual detail step by step and never fabricate uncertain dates, statistics, or claims. Reply clearly without markdown symbols (*, #, `).
                    """.trimIndent()
                )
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
        attachedBitmap: Bitmap? = null,
        attachedPayload: AttachedDocumentPayload? = null
    ): JarvisStructuredDecision = withContext(Dispatchers.IO) {
        ensureOnline(preferredLanguage)
        val effectivePayload = attachedPayload ?: attachedBitmap?.let {
            AttachedDocumentPayload.Image(it, "attached_photo.jpg")
        }
        val userBlock = when (effectivePayload) {
            is AttachedDocumentPayload.Image ->
                "USER (with attached paper/official document/photo '${effectivePayload.fileName}'): ${userText.ifBlank { "Read this paper or official document carefully, catch every mistake (spelling, info, numbers, grammar, formal format), and provide the complete corrected version." }}"
            is AttachedDocumentPayload.Pdf ->
                "USER (with attached PDF document '${effectivePayload.fileName}'): ${userText.ifBlank { "Read this PDF document carefully and summarize or process it as requested." }}"
            is AttachedDocumentPayload.ExtractedText ->
                "USER (with attached file '${effectivePayload.fileName}', type=${effectivePayload.mimeType}): ${userText.ifBlank { "Analyze and process this attached file clearly." }}\n[FILE_CONTENT]:\n${effectivePayload.text}"
            null -> "USER: $userText"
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
        val inputContent = content {
            when (effectivePayload) {
                is AttachedDocumentPayload.Image -> image(effectivePayload.bitmap)
                is AttachedDocumentPayload.Pdf -> inlineData(effectivePayload.bytes, "application/pdf")
                else -> Unit
            }
            text(prompt)
        }
        val rawJson = if (effectivePayload != null) {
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
        attachedBitmap: Bitmap? = null,
        attachedPayload: AttachedDocumentPayload? = null
    ): JarvisStructuredDecision = withContext(Dispatchers.IO) {
        ensureOnline(preferredLanguage)
        val effectivePayload = attachedPayload ?: attachedBitmap?.let {
            AttachedDocumentPayload.Image(it, "attached_photo.jpg")
        }
        val extraAttachmentInstruction = when (effectivePayload) {
            is AttachedDocumentPayload.Image ->
                "\nAn image/document photo ('${effectivePayload.fileName}') is also attached. Answer or process the user's spoken instruction on it."
            is AttachedDocumentPayload.Pdf ->
                "\nA PDF file ('${effectivePayload.fileName}') is also attached. Read it and process the user's spoken instruction on it."
            is AttachedDocumentPayload.ExtractedText ->
                "\nA document file ('${effectivePayload.fileName}') is attached with content:\n${effectivePayload.text}"
            null -> ""
        }
        val prompt = buildContextPrompt(
            userSection = """
                USER_AUDIO: Listen carefully to the attached voice audio (Bengali, Banglish, or English).
                The user may speak very softly or whisper — listen closely to quiet voice before concluding there is no speech.
                Transcribe accurately into userTranscript. If there is genuinely only dead silence/background hum with zero speech, set userTranscript = "" and ask user to speak again in spokenReply with expectsFollowUp = false.$extraAttachmentInstruction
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
            when (effectivePayload) {
                is AttachedDocumentPayload.Image -> image(effectivePayload.bitmap)
                is AttachedDocumentPayload.Pdf -> inlineData(effectivePayload.bytes, "application/pdf")
                else -> Unit
            }
            text(prompt)
        }
        val rawJson = if (effectivePayload != null) {
            runVisionWithFallback(inputContent)
        } else {
            runWithFallback(inputContent)
        }
        parseStructuredDecision(rawJson, preferredLanguage)
    }

    suspend fun editDocumentImage(
        inputBitmap: Bitmap,
        editInstruction: String,
        preferredLanguage: String
    ): Bitmap = withContext(Dispatchers.IO) {
        ensureOnline(preferredLanguage)
        val prompt = """
            Edit the attached document, official paper, letter, office form, certificate, ID/card, bill, invoice, or photo accurately according to the user's instruction:
            "$editInstruction"
            Strict instructions:
            - Keep the original paper background, letterhead, official seals, stamps, signatures, watermarks, borders, lighting, texture, and all untouched elements completely unchanged.
            - Match the existing printed font or handwriting style, weight, size, alignment, and ink color seamlessly when updating the requested name, designation, address, date, reference/serial number, amount, or spelling.
            - Ensure every modified Bengali or English letter and digit is razor-sharp, properly spelled, neatly aligned, and naturally blended into the document.
        """.trimIndent()

        try {
            val response = withTimeout(60_000L) {
                imageEditModel.generateContent(
                    content {
                        image(inputBitmap)
                        text(prompt)
                    }
                )
            }
            val editedBitmap = response.candidates.firstOrNull()
                ?.content?.parts?.filterIsInstance<ImagePart>()
                ?.firstOrNull()
                ?.image
            editedBitmap ?: throw IllegalStateException(
                if (preferredLanguage.startsWith("bn")) {
                    "কাগজের ছবিটি এডিট করা যায়নি। পরিবর্তনের কথাটি আরেকটু স্পষ্ট করে বলুন বা লিখুন।"
                } else {
                    "No edited image was returned by the model. Please give a clearer instruction."
                }
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Document image edit timed out", e)
            throw IllegalStateException(
                if (preferredLanguage.startsWith("bn")) {
                    "কাগজের ছবিটি এডিট করতে ৬০ সেকেন্ডের বেশি সময় লেগেছে। অনুগ্রহ করে আবার চেষ্টা করুন।"
                } else {
                    "Image editing timed out after 60 seconds. Please try again."
                },
                e
            )
        } catch (e: QuotaExceededException) {
            Log.e(TAG, "Image edit quota/billing exceeded", e)
            throw IllegalStateException(
                if (preferredLanguage.startsWith("bn")) {
                    "ইমেজ এডিটিং সার্ভিসের ফ্রি কোটা পূর্ণ হয়েছে (Firebase Blaze প্ল্যান প্রয়োজন হতে পারে)।"
                } else {
                    "Image editing quota exceeded. Your Firebase project may require the Blaze plan."
                },
                e
            )
        } catch (e: CancellationException) {
            throw e
        }
    }

    suspend fun extractExcelTable(
        sourceText: String,
        attachedBitmap: Bitmap? = null,
        attachedPayload: AttachedDocumentPayload? = null
    ): Pair<String, List<List<String>>> = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) {
            return@withContext "JarvisData" to emptyList()
        }
        val effectivePayload = attachedPayload ?: attachedBitmap?.let {
            AttachedDocumentPayload.Image(it, "table_image.jpg")
        }
        val extraFileText = if (effectivePayload is AttachedDocumentPayload.ExtractedText) {
            "\nAttached file content (${effectivePayload.fileName}):\n${effectivePayload.text}"
        } else ""
        val input = content {
            when (effectivePayload) {
                is AttachedDocumentPayload.Image -> image(effectivePayload.bitmap)
                is AttachedDocumentPayload.Pdf -> inlineData(effectivePayload.bytes, "application/pdf")
                else -> Unit
            }
            text(
                """
                Convert the following PDF/photo/file/text content into a clean Excel table.
                First row must be column headers (e.g., ক্রমিক / বিবরণ / পরিমাণ or Date / Item / Amount).
                Keep all Bengali and English text and numbers accurate.
                Content:
                $sourceText$extraFileText
                """.trimIndent()
            )
        }
        runCatching {
            val raw = collectStreamWithTimeout(excelExtractorModel, input, timeoutMs = 20_000L)
            val json = extractJsonObjectSafely(raw) ?: JSONObject(raw)
            val title = json.optCleanString("sheetTitle").ifBlank { "JarvisData" }
            val arr = json.optJSONArray("rows")
            val rows = mutableListOf<List<String>>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val rowArr = arr.optJSONArray(i) ?: continue
                    val row = (0 until rowArr.length()).map { j -> rowArr.optString(j, "").trim() }
                    if (row.any { it.isNotEmpty() }) rows.add(row)
                }
            }
            title to rows
        }.onFailure { e ->
            if (e is CancellationException) throw e
            Log.w(TAG, "Excel table extraction fallback to local parser", e)
        }.getOrElse { "JarvisData" to emptyList<List<String>>() }
    }

    suspend fun convertAttachmentToDocument(
        payload: AttachedDocumentPayload,
        targetFormat: DocumentExportFormat,
        preferredLanguage: String
    ): ConvertedDocumentResult = withContext(Dispatchers.IO) {
        val defaultTitle = payload.fileName.substringBeforeLast('.').ifBlank { "Jarvis Document" }
        if (payload is AttachedDocumentPayload.ExtractedText && targetFormat == DocumentExportFormat.WORD && !isNetworkAvailable()) {
            return@withContext ConvertedDocumentResult(defaultTitle, payload.text, emptyList())
        }
        ensureOnline(preferredLanguage)

        val formatGoal = when (targetFormat) {
            DocumentExportFormat.WORD -> "a 100% complete WORD-BY-WORD editable Microsoft Word (.docx) document WITH full visual design, page background color, border frame, and original layout"
            DocumentExportFormat.EXCEL -> "a clean structured Microsoft Excel (.xlsx) spreadsheet with proper header row and aligned data rows"
            DocumentExportFormat.PDF -> "a clean, well-structured PDF document"
        }
        val extraText = if (payload is AttachedDocumentPayload.ExtractedText) {
            "\nSource file content (${payload.fileName}, ${payload.mimeType}):\n${payload.text}"
        } else ""

        val instructionPrompt = """
            Convert the attached image/photo/PDF/file ('${payload.fileName}') into $formatGoal, WORD BY WORD ("ওয়ার্ড বাই ওয়ার্ড / হুবুহু").
            CRITICAL WORD-BY-WORD & DESIGN RULES:
            1. ZERO OMISSION (WORD-BY-WORD): Transcribe EVERY SINGLE WORD, board/institute/company header, subtitle, serial number, registration number, session, roll, student/person name, father/mother name, school/organization, GPA/marks, date, seal text, footer, and signature title verbatim! NEVER summarize, paraphrase, skip lines, or add conversational commentary (NO "ঠিক আছে বস", NO review notes).
            2. KEEP ORIGINAL SCRIPT & SPELLING: Preserve exact English/Bengali wording, capitalization, numbers, and punctuation as printed on the document.
            3. REPRODUCE VISUAL DESIGN, BACKGROUND & LAYOUT IN `bodyText`:
               - Put `[BANNER] <main board/institution/organization title>` on line 1 for prominent official headers.
               - Use `[SPLIT] Left text || Right text` when two fields sit side-by-side left & right (e.g. `[SPLIT] Serial No. MBH 001234.5 || Registration No. 101485708`, or bottom `[SPLIT] Date of Publication: ... || Controller of Examinations`).
               - Use `[CENTER] <text>` for centered titles/exam names/subtitles (e.g. `[CENTER] Junior School Certificate Examination 2011`).
               - Use `[RIGHT] <text>` for right-aligned signatures, stamps, or dates.
               - Use `[ITALIC] <text>` for individual slanted/italic lines if only certain paragraphs are italicized.
               - Use `## <heading>` for section titles, `---` for horizontal rule dividers, and pipe tables `Col1 | Col2 | Col3` for any tables/marksheets/invoices (also fill `rows` 2D array with header row first).
               - Do NOT use markdown `*`, `**`, or backticks.
            4. VISUAL THEME, FONT MATCHING & COLORS:
               - Set `documentTheme` (`CERTIFICATE`, `OFFICIAL_LETTER`, `INVOICE_TABLE`, `FORM`, or `GENERAL`).
               - Match the original document's typography: set `fontFamily` (`Georgia`, `Times New Roman`, `Palatino Linotype`, `Arial`, `Calibri`, `Courier New`, or `Noto Sans Bengali`) to the closest printed font on the paper/PDF, and set `bodyItalic = true` if the body sentences are printed in italic/slanted script (such as JSC certificates or formal citations), otherwise `false`.
               - Set `pageBgColorHex` as a 6-char hex matching the paper/card background color of the original image/PDF (e.g., `FCF7EA` cream parchment, `EFF6FF` soft sky, `F0FDF4` soft mint, `FAF8F3` ivory).
               - Set `accentColorHex` as a 6-char hex matching the main border/seal/ink color (e.g., `1E3A8A` navy blue, `0F766E` emerald, `7C2D12` maroon, `1E293B` charcoal).$extraText
        """.trimIndent()

        fun buildContentFor(p: AttachedDocumentPayload): Content = content {
            when (p) {
                is AttachedDocumentPayload.Image -> image(p.bitmap)
                is AttachedDocumentPayload.Pdf -> inlineData(p.bytes, "application/pdf")
                is AttachedDocumentPayload.ExtractedText -> Unit
            }
            text(instructionPrompt)
        }

        suspend fun runConverterCascade(input: Content): JSONObject {
            val attempts = listOf(
                documentConverterFallbackModel to 35_000L,
                documentConverterModel to 35_000L,
                documentConverterSecondaryModel to 28_000L
            )
            var lastError: Throwable? = null
            for ((idx, pair) in attempts.withIndex()) {
                val (model, timeoutMs) = pair
                try {
                    val raw = collectStreamWithTimeout(model, input, timeoutMs = timeoutMs)
                    val parsed = parseConvertedDocumentJson(raw, defaultTitle)
                    if (parsed != null) {
                        return parsed
                    }
                    lastError = IllegalStateException("Malformed document JSON from model #${idx + 1}")
                } catch (e: CancellationException) {
                    if (e is TimeoutCancellationException) {
                        lastError = e
                        Log.w(TAG, "Document converter attempt #${idx + 1} timed out", e)
                        continue
                    } else {
                        throw e
                    }
                } catch (e: Exception) {
                    lastError = e
                    if (isAppCheckException(e)) throw e
                    Log.w(TAG, "Document converter attempt #${idx + 1} failed: ${e.message}")
                }
            }
            throw (lastError ?: IllegalStateException("Document conversion failed."))
        }

        val json = try {
            runConverterCascade(buildContentFor(payload))
        } catch (primaryErr: Exception) {
            if (primaryErr is CancellationException && primaryErr !is TimeoutCancellationException) {
                throw primaryErr
            }
            if (isAppCheckException(primaryErr)) throw primaryErr

            when (payload) {
                is AttachedDocumentPayload.Pdf -> {
                    Log.w(TAG, "Raw PDF conversion failed, rendering PDF pages to bitmaps fallback", primaryErr)
                    val pageBitmaps = DocumentExportHelper.renderPdfBytesToBitmaps(context, payload.bytes, maxPages = 6)
                    if (pageBitmaps.isNotEmpty()) {
                        try {
                            val pageInput = content {
                                pageBitmaps.forEach { bmp -> image(bmp) }
                                text(instructionPrompt)
                            }
                            runConverterCascade(pageInput)
                        } finally {
                            pageBitmaps.forEach { runCatching { it.recycle() } }
                        }
                    } else {
                        throw primaryErr
                    }
                }
                is AttachedDocumentPayload.ExtractedText -> {
                    Log.w(TAG, "AI text conversion fallback to verbatim extracted text", primaryErr)
                    return@withContext ConvertedDocumentResult(defaultTitle, payload.text, emptyList())
                }
                else -> throw primaryErr
            }
        }

        val title = json.optCleanString("documentTitle").ifBlank { defaultTitle }
        val body = cleanMarkdownForSpeech(json.optCleanString("bodyText")).ifBlank {
            if (payload is AttachedDocumentPayload.ExtractedText) payload.text else title
        }
        val design = DocxDesignOptions.forDocumentTheme(
            theme = json.optCleanString("documentTheme"),
            bgHex = json.optCleanString("pageBgColorHex"),
            accentHex = json.optCleanString("accentColorHex"),
            fontFamily = json.optCleanString("fontFamily"),
            bodyItalic = json.optBoolean("bodyItalic", false)
        )
        val arr = json.optJSONArray("rows")
        val rows = mutableListOf<List<String>>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val rowArr = arr.optJSONArray(i) ?: continue
                val row = (0 until rowArr.length()).map { j -> rowArr.optString(j, "").trim() }
                if (row.any { it.isNotEmpty() }) rows.add(row)
            }
        }
        ConvertedDocumentResult(
            title = title,
            bodyText = body,
            tableRows = rows,
            designOptions = design
        )
    }

    suspend fun researchVerifiedAnswer(
        question: String,
        preferredLanguage: String,
        recentHistory: List<ConversationTurn>,
        memories: List<AssistantMemoryEntity>
    ): Pair<String, List<String>> = withContext(Dispatchers.IO) {
        ensureOnline(preferredLanguage)
        val timeFmt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
        val contextSnippet = recentHistory.takeLast(4).joinToString("\n") { t ->
            if (t.isUser) "User: ${t.text.take(120)}" else "Jarvis: ${t.text.take(120)}"
        }
        val memorySnippet = memories.take(6).joinToString("; ") { "${it.category}: ${it.content}" }
        val researchPrompt = """
            Current date/time: ${timeFmt.format(Date())}
            Reply language: $preferredLanguage
            User profile/rules: ${memorySnippet.ifBlank { "None" }}
            Recent conversation context: ${contextSnippet.ifBlank { "None" }}
            Carefully research, verify every detail, and answer accurately without guessing:
            $question
        """.trimIndent()

        try {
            val response = withTimeout(26_000L) {
                verifiedResearchModel.generateContent(researchPrompt)
            }
            val cleaned = cleanMarkdownForSpeech(response.text.orEmpty())
            val queries = response.candidates.firstOrNull()
                ?.groundingMetadata
                ?.webSearchQueries
                ?.map { it.trim() }
                ?.filter { it.isNotBlank() }
                ?.distinct()
                ?.take(3)
                .orEmpty()
            if (cleaned.isNotBlank()) {
                return@withContext cleaned to queries
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = (e.message.orEmpty() + (e.cause?.message.orEmpty())).lowercase(Locale.US)
            if (msg.contains("app check") || msg.contains("appcheck") || msg.contains("attestation")) {
                throw e
            }
            Log.w(TAG, "Google Search grounding fallback to strict verification model", e)
        }

        val fallbackText = collectStreamWithTimeout(verifiedFallbackModel, content { text(researchPrompt) }, timeoutMs = 20_000L)
        cleanMarkdownForSpeech(fallbackText) to emptyList()
    }

    suspend fun detectWakeWordFromAudio(wavBytes: ByteArray): Pair<Boolean, String?> =
        withContext(Dispatchers.IO) {
            if (!isNetworkAvailable()) return@withContext false to null
            try {
                val input = content {
                    inlineData(wavBytes, "audio/wav")
                    text(
                        """
                        Listen closely to this short audio clip — the user may have whispered or spoken very softly. Did the speaker call the assistant by name ("জার্ভিস", "জারভিস", "যার বিষ", "জার্বিস", "জাবিস", "Jarvis", "Hey Jarvis", "Javis")?
                        Return JSON: isWakeWord (boolean), commandAfterWakeWord (string, empty if only name called), transcript (string).
                        """.trimIndent()
                    )
                }
                val raw = collectStreamWithTimeout(wakeWordModel, input, timeoutMs = 4_800L)
                val json = extractJsonObjectSafely(raw) ?: JSONObject(raw)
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

    private fun cleanMarkdownForSpeech(text: String): String {
        return text
            .replace("**", "")
            .replace("__", "")
            .replace("`", "")
            .replace(Regex("(?m)^#{1,6}\\s*"), "")
            .trim()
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
        val timeFmt = SimpleDateFormat("hh:mm a, dd MMM yyyy", Locale.getDefault())
        val unreadEvents = inboxEvents.filter { !it.isRead }
        val contextEvents = if (unreadEvents.isNotEmpty()) unreadEvents.take(8) else inboxEvents.take(6)

        val eventsBlock = if (contextEvents.isEmpty()) {
            "NONE (ListenerActive=$isNotificationAccessEnabled)"
        } else {
            contextEvents.joinToString("\n") { ev ->
                val status = if (ev.isRead) "READ" else "UNREAD"
                val time = timeFmt.format(Date(ev.timestamp))
                val canAutoReply = NotificationReplyStore.hasActiveReplyTarget(ev.appLabel, ev.senderName)
                "ID=${ev.id} | $status | AutoReply=${if (canAutoReply) "YES" else "NO"} | ${ev.type} | ${ev.senderName} (${ev.appLabel}) | $time | ${ev.messageBody.take(500)}"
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
                val snippet = turn.text.take(600)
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
            collectStreamWithTimeout(primaryModel, input, timeoutMs = 12_000L)
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException) {
                Log.w(TAG, "Primary flash-lite timed out at 12s, falling back to gemini-3.8-flash", e)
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
            collectStreamWithTimeout(fastFallbackModel, input, timeoutMs = 18_000L)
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

    private fun isAppCheckException(error: Throwable): Boolean {
        val msg = generateSequence(error) { it.cause }
            .mapNotNull { "${it::class.java.simpleName} ${it.message.orEmpty()}" }
            .joinToString(" ")
            .lowercase(Locale.US)
        return msg.contains("app check") ||
            msg.contains("appcheck") ||
            msg.contains("attestation")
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
            msg.contains("500") ||
            msg.contains("502") ||
            msg.contains("503") ||
            msg.contains("504") ||
            msg.contains("resource_exhausted") ||
            msg.contains("resource exhausted") ||
            msg.contains("exceeded") ||
            msg.contains("overloaded") ||
            msg.contains("unavailable") ||
            msg.contains("high demand") ||
            msg.contains("spikes in demand") ||
            msg.contains("demand") ||
            msg.contains("capacity") ||
            msg.contains("try again later") ||
            msg.contains("temporarily") ||
            msg.contains("busy") ||
            msg.contains("empty response") ||
            msg.contains("timeout") ||
            msg.contains("timed out")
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

    private fun extractJsonObjectSafely(raw: String): JSONObject? {
        val cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        runCatching { return JSONObject(cleaned) }
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start >= 0 && end > start) {
            runCatching { return JSONObject(cleaned.substring(start, end + 1)) }
        }
        return null
    }

    private fun parseConvertedDocumentJson(raw: String, fallbackTitle: String): JSONObject? {
        extractJsonObjectSafely(raw)?.let { return it }

        val cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val bodyMatch = Regex(""""bodyText"\s*:\s*"((?:\\.|[^"\\])*)""").find(cleaned)
        val recoveredBody = bodyMatch?.groupValues?.getOrNull(1)
            ?.replace("\\n", "\n")
            ?.replace("\\t", "\t")
            ?.replace("\\\"", "\"")
            ?.replace("\\\\", "\\")
            ?.trim()
            .orEmpty()
        if (recoveredBody.isBlank()) return null

        fun grabStr(key: String): String {
            return Regex(""""$key"\s*:\s*"((?:\\.|[^"\\])*)"""")
                .find(cleaned)?.groupValues?.getOrNull(1)
                ?.replace("\\\"", "\"")
                ?.trim()
                .orEmpty()
        }
        val bodyItalicMatch = Regex(""""bodyItalic"\s*:\s*(true|false)""").find(cleaned)?.groupValues?.getOrNull(1)
        return JSONObject().apply {
            put("documentTitle", grabStr("documentTitle").ifBlank { fallbackTitle })
            put("documentTheme", grabStr("documentTheme"))
            put("pageBgColorHex", grabStr("pageBgColorHex"))
            put("accentColorHex", grabStr("accentColorHex"))
            put("fontFamily", grabStr("fontFamily"))
            put("bodyItalic", bodyItalicMatch == "true")
            put("bodyText", recoveredBody)
        }
    }

    private fun JSONObject.optCleanString(key: String): String {
        if (!has(key) || isNull(key)) return ""
        return optString(key, "").trim()
    }

    private fun parseStructuredDecision(
        rawJson: String,
        preferredLanguage: String
    ): JarvisStructuredDecision {
        val json = extractJsonObjectSafely(rawJson) ?: JSONObject(rawJson)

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
        val needsResearch = json.optBoolean("needsResearch", false)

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
            suggestedFollowUps = suggestedFollowUps,
            needsResearch = needsResearch
        )
    }
}
