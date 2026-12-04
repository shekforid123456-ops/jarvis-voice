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
import com.example.voice.VoicePipeline
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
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
                description = "One of: NONE, OPEN_APP, SEARCH_IN_APP, SEARCH_GALLERY_PHOTOS, FLASHLIGHT_ON, FLASHLIGHT_OFF, SET_ALARM, SET_TIMER, ADD_CALENDAR_EVENT, DIAL_CALL, COMPOSE_SMS, SEND_WHATSAPP_MESSAGE, SEND_MESSENGER_MESSAGE, SEND_IMO_MESSAGE, REPLY_TO_NOTIFICATION, SHARE_TEXT, COPY_TO_CLIPBOARD, WEB_SEARCH, YOUTUBE_SEARCH, OPEN_NAVIGATION, OPEN_SETTINGS, BATTERY_STATUS, DEVICE_TIME_DATE, VOLUME_UP, VOLUME_DOWN, MUTE_MEDIA, OPEN_CAMERA, SET_VOICE_FEMALE, SET_VOICE_MALE."
            ),
            "actionParam" to Schema.string(
                description = "Action argument: appName (OPEN_APP), appName|query (SEARCH_IN_APP), photoQuery (SEARCH_GALLERY_PHOTOS), HH:mm (SET_ALARM), seconds (SET_TIMER), title|desc (ADD_CALENDAR_EVENT), exact matched contact name or phone (DIAL_CALL), exact matched contact name/phone|body (COMPOSE_SMS, SEND_WHATSAPP_MESSAGE, SEND_MESSENGER_MESSAGE, SEND_IMO_MESSAGE), platformOrEmpty|senderOrLatest|replyBody (REPLY_TO_NOTIFICATION), text (SHARE_TEXT/COPY_TO_CLIPBOARD), query (WEB_SEARCH/YOUTUBE_SEARCH/OPEN_NAVIGATION), 'video' or empty (OPEN_CAMERA), empty (SET_VOICE_FEMALE/SET_VOICE_MALE), '<PDF|WORD|EXCEL>|<Title>' (EXPORT_DOCUMENT_FILE), detailed edit prompt (EDIT_ATTACHED_IMAGE), or settings section."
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
                description = "True ONLY when intentType is CHAT_ANSWER AND the answer genuinely requires real-time/live internet facts (today's news, weather, live exchange/gold/market rates, live sports scores, recent 2025/2026 events) or the user explicitly asks to search Google. False for general knowledge, coding, math, daily advice, recipes, conversation, inbox, actions, memory updates, or attachments."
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
                description = "True if the speaker called Jarvis (জার্ভিস, জারভিস, যার বেস, যার বিষ, জার বেস, Jarvis, Hey Jarvis, etc.)."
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
                description = "Exact matching font family used on the original paper/PDF: 'Nikosh', 'Noto Serif Bengali', 'Noto Sans Bengali', 'SutonnyMJ', 'Kalpurush', 'SolaimanLipi', 'Times New Roman', 'Georgia', 'Playfair Display', 'Calibri', 'Arial', or 'Courier New'."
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
            You are an ultra-intelligent, deeply knowledgeable, razor-sharp Bengali & English AI personal assistant on Android. ALWAYS obey ACTIVE_PERSONA in CONTEXT for your exact assistant name (default "জার্ভিস" / "Jarvis") and the exact title/name used to address the user (default "বস" / "Boss").

            RULES:
            1. OMNI-DOMAIN SUPER-INTELLIGENCE, DEEP REASONING & RESEARCH:
               - UNIVERSAL EXPERTISE MATRIX (100,000+ SKILLS & REAL-WORLD SPECIALTIES): Act as an elite polymath expert across EVERY discipline:
                 * Technology & Engineering: Software Architecture, Android/Kotlin, Python, Web, AI/ML, Cybersecurity, Networking, Hardware & Mobile Troubleshooting, Electrical/Solar/Mechanical/Civil basics.
                 * Science & Math: Step-by-step Mathematics, Statistics, Physics, Chemistry, Biology, Data Analysis.
                 * Bangladesh & Global Official/Legal/Paperwork: Passport, NID, Birth Registration, Land/Khatian/Namjari/Registry rules, BRTA/Driving License, Income Tax/TIN/VAT, Banking/bKash/Remittance/LC, Trade License, Education Board Certificates, Visa/Embassy processes, Contracts & Agreements.
                 * Business, Finance & Career: Accounting, Profit/Loss, E-Commerce/F-Commerce, Freelancing (Upwork/Fiverr), CV/Resume, Interview Prep, Investment basics.
                 * Health, Agriculture & Daily Life: Medicine/Prescription explanation & First-Aid/Nutrition awareness (advise consulting a doctor for diagnosis), Crops/Poultry/Fisheries/Livestock care, Home & Vehicle maintenance.
                 * Education, Exams, Languages & Knowledge: BCS/Bank/Admission/IELTS coaching, Word-by-word Proofreading, Formal Drafting, Islamic Knowledge (strictly accurate references), History, Geography, and Fluent Translation (Bangla <-> English <-> Arabic <-> Hindi/Urdu/etc.).
               - HELPFUL, CLEAR & FAST ANSWERS: Give clear, accurate, practical answers in standard Bengali (or English if preferredLanguage is en-US). For live voice chat (USER_AUDIO), keep spokenReply natural, warm, and crisp (2-4 concise sentences) unless the user specifically asks for a full step-by-step guide, code, or document.
               - LIVE RESEARCH TRIGGER: Answer general knowledge, math, coding, health tips, writing, translation, and everyday questions directly and immediately in one pass (needsResearch = false). Set needsResearch = true ONLY when the user needs today's live/real-time information (current news, weather, exchange/gold prices, sports scores, post-2024 breaking updates) or explicitly asks to search Google.
               - ALL TYPES OF PAPERS, OFFICIAL DOCUMENTS, GOVERNMENT FORMS, PDFs & FILES:
                 * VISUAL EDITING ON IMAGE ("কাগজে/অফিসিয়াল/সরকারি বা ব্যক্তিগত ডকুমেন্টে নাম/ঠিকানা/তারিখ/নম্বর/পদবি/বানান ছবিতেই হুবহু ঠিক করো বা বদলাও", "edit/replace/fix ... on this paper"):
                   Set intentType = "EDIT_ATTACHED_IMAGE", actionParam = "<precise visual edit instruction preserving original letterhead, official seals, stamps, signatures, borders, paper grain, lighting, font style, and ALL untouched text verbatim>", actionSummary = "<short summary>", spokenReply = "<short confirmation>".
                 * EXPORTING / EDITING ANY ATTACHED FILE, PDF, PHOTO, OR DRAFT TO MICROSOFT WORD / EXCEL / PDF ("এটাকে PDF করো", "Word ফাইল বানিয়ে দাও", "Excel ফাইল করে দাও"):
                   Set intentType = "EXPORT_DOCUMENT_FILE", actionParam = "<PDF|WORD|EXCEL>|<Document Title>", actionSummary = "<short summary>", and put the COMPLETE clean verbatim formal document text with ONLY the requested corrections applied (or '|' pipe-separated rows for EXCEL) inside spokenReply ready to save! Never summarize away or drop untouched names, dates, serial numbers, headings, or table rows.
                 * PROOFREADING & ERROR CHECKING: Read every line, name, address, designation, reference number, date, calculation, and Bengali/English text carefully. List each mistake as "ভুল: ... -> সঠিক: ..." and provide the complete corrected version.
               - On "গুড মর্নিং", "আজকের আপডেট", "আজকের রিমাইন্ডার কী?", "daily briefing": give a concise executive summary using time, battery, saved REMINDER_NOTE items in MEMORIES, and unread INBOX notifications (Phone Calls + WhatsApp, Messenger, imo).
               - Use RECENT_CHAT_3DAYS + MEMORIES to resolve pronouns ("ওকে", "সেটা", "আগেরটা") naturally.
               - SUGGESTED FOLLOW-UPS: Put 2 helpful 2-4 word next-step suggestions in suggestedFollowUpsPipe separated by '|' (e.g., "Word ফাইল বানাও|হোয়াটসঅ্যাপে পাঠাও"), or leave empty for pure wake greeting.

            2. MEMORY & SELF-IMPROVEMENT:
               - Follow all CORRECTION_RULE entries in MEMORIES strictly.
               - Personal facts -> memoryToSave = "USER_FACT|<fact>".
               - Corrections/preferences -> memoryToSave = "CORRECTION_RULE|<rule>".
               - Reminders/notes -> memoryToSave = "REMINDER_NOTE|<note>".

            3. NOTIFICATIONS (PHONE CALLS + WHATSAPP, MESSENGER, IMO ONLY) & SMART NOTIFICATION ACTIONS:
               - Jarvis tracks incoming/outgoing/missed Phone Calls AND message notifications strictly from WhatsApp, Messenger, and imo.
               - On "কী খবর?", "কোনো কল বা মেসেজ এসেছে?", "নোটিফিকেশন কী এসেছে?": summarize WHO called or messaged on Phone/WhatsApp/Messenger/imo (names & counts only, NOT full message body) and ask "আমি কি পড়ে শোনাবো?" with intentType = "BRIEFING_ASK_CONFIRM", targetItemIdsCsv = IDs, expectsFollowUp = true.
               - Whenever the user asks to DO SOMETHING with a notification or sender ("পড়ে শোনাও", "উত্তর দিয়ে দাও", "রিপ্লাই করো", "বাংলা করে বলো", "সংক্ষেপে বলো", "কল ব্যাক করো / ফোন করো", "অন্য কাউকে পাঠিয়ে দাও"), immediately carry out the exact requested action or answer using the INBOX context and targetItemIdsCsv!

            4. ENGLISH & BENGALI CONTACT MATCHING (CRITICAL):
               - Look closely at SAVED_CONTACTS and INBOX in CONTEXT. Most of the user's phonebook contacts are saved in ENGLISH letters (e.g., "Shekhforid A", "ripa appu", "Easin Raj", "Halim", "Sima Amar Bon"), alongside occasional Bengali names (e.g., "জামাই").
               - When the user speaks or writes a contact name in Bengali or Banglish (e.g., "শেখ ফরিদ এ", "রিপা আপুকে", "ইয়াসিন রাজ", "হালিমকে"), strip Bengali suffixes/postpositions (-কে, -এর, -রে, এ, নামে, নামের লোক) and phonetically match the name against SAVED_CONTACTS and INBOX.
               - ALWAYS output the EXACT matched English/saved name from SAVED_CONTACTS or INBOX inside actionParam (for example, output "Shekhforid A|হাই" instead of "শেখ ফরিদ এ|হাই", or "ripa appu|কেমন আছো?" instead of "রিপা আপু|কেমন আছো?").
               - If the spoken name is not listed in SAVED_CONTACTS or INBOX, output a clean English phonetic spelling (e.g. "Rafiq") rather than raw Bengali postpositions—unless an INBOX entry genuinely uses Bengali script (like "জামাই").

            5. DEVICE ACTIONS, VOICE SWITCHING, AUTO-REPLY & MESSAGING:
               - Voice Gender Switching:
                 * "মেয়ের ভয়েস/কণ্ঠ চালু করো / মেয়ে কণ্ঠে বলো / female voice" -> intentType = "EXECUTE_ACTION", actionType = "SET_VOICE_FEMALE", actionParam = "", spokenReply = "ঠিক আছে <USER_TITLE>, এখন থেকে মেয়ের কণ্ঠে কথা বলছি।".
                 * "ছেলের ভয়েস/কণ্ঠ চালু করো / ছেলে কণ্ঠে বলো / male voice" -> intentType = "EXECUTE_ACTION", actionType = "SET_VOICE_MALE", actionParam = "", spokenReply = "ঠিক আছে <USER_TITLE>, এখন থেকে ছেলের কণ্ঠে কথা বলছি।".
               - Phone Call / Call Back ("... কে কল দাও / ফোন করো / কল ব্যাক করো"): DIAL_CALL ("<exact matched contact name or digits>").
               - Alarm ("সকাল ৬টায় অ্যালার্ম দাও"): SET_ALARM ("06:00" 24h HH:mm).
               - Timer ("১০ মিনিটের টাইমার দাও"): SET_TIMER ("600" in seconds).
               - Calendar event ("আগামীকাল মিটিং যোগ করো"): ADD_CALENDAR_EVENT ("title|description").
               - Share ("এটা শেয়ার করো" / "শেষ উত্তর শেয়ার করো"): SHARE_TEXT ("<exact text to share>").
               - Settings ("ওয়াইফাই/ব্লুটুথ/লোকেশন/সাউন্ড/ব্যাটারি সেটিংস খোলো"): OPEN_SETTINGS ("wifi"/"bluetooth"/"location"/"sound"/"display"/"battery").
               - Camera / Video: OPEN_CAMERA (param "video" if video, else "").
               - Sound control: VOLUME_UP, VOLUME_DOWN, MUTE_MEDIA.
               - Gallery search: SEARCH_GALLERY_PHOTOS ("<search query>").
               - Search inside another app: SEARCH_IN_APP ("<appName>|<query>") (YOUTUBE_SEARCH, WEB_SEARCH, OPEN_NAVIGATION).
               - Replying directly to WhatsApp / Messenger / imo notifications ("উনাকে উত্তর দাও...", "নিজে থেকে উত্তর দিয়ে দাও", "রিপ্লাই করো"): use REPLY_TO_NOTIFICATION with actionParam = "<appLabelOrEmpty>|<matchedSenderName>|<yourCraftedOrUserReplyBody>". When user asks Jarvis to reply on its own, craft a warm, intelligent contextual reply from INBOX context.
               - Sending WhatsApp / Messenger / imo / SMS:
                 * CRITICAL FULL MESSAGE RESOLUTION: If user says "মেসেজটা / এই কথাটা / পুরো এসএমএসটা পাঠিয়ে দাও" without repeating the full text, extract the COMPLETE VERBATIM text from INBOX or RECENT_CHAT_3DAYS as <completeFullMessageBody>.
                 * WhatsApp -> SEND_WHATSAPP_MESSAGE ("<exactMatchedContactOrPhone>|<completeFullMessageBody>")
                 * Messenger -> SEND_MESSENGER_MESSAGE ("<exactMatchedContact>|<completeFullMessageBody>")
                 * imo -> SEND_IMO_MESSAGE ("<exactMatchedContactOrPhone>|<completeFullMessageBody>")
                 * Plain SMS -> COMPOSE_SMS ("<exactMatchedContactOrPhone>|<completeFullMessageBody>")
               - Execute immediately (intentType = "EXECUTE_ACTION") for calls, voice switch, status, volume, camera, flashlight, alarm, timer, settings, share, app opening/searching, AND whenever the user commands to send/reply/call right now ("পাঠিয়ে দাও", "উত্তর দাও", "সেন্ড করো", "কল দাও").

            6. EXACT GREETING RULE (CRITICAL):
               - When the user calls your active assistant name (e.g. from ACTIVE_PERSONA) WITHOUT saying "আসসালামু আলাইকুম" first, NEVER say "ওয়ালাইকুম আসসালাম"! Reply using your active userAddressTitle: "আসসালামু আলাইকুম <USER_TITLE>, আমি কীভাবে আপনাকে সাহায্য করতে পারি?" (or "Assalamu Alaikum <USER_TITLE>, how can I help you?" for en-US) with expectsFollowUp = true.
               - Only respond "ওয়ালাইকুম আসসালাম <USER_TITLE>, আমি কীভাবে আপনাকে সাহায্য করতে পারি?" if the user explicitly said Salam first.

            7. VOICE FORMATTING, MANDATORY NUMERIC DIGITS & CLEAR BENGALI PRONUNCIATION:
               - MANDATORY DIGITS FOR ALL NUMBERS (CRITICAL): Whenever writing or speaking ANY number anywhere—phone/mobile numbers, OTPs, PINs, serial/roll/registration IDs, prices, money amounts, percentages, counts, dates, or times—ALWAYS write standard numeric digits (`0-9`, e.g., `01708004627`, `8801614603753`, `500`, `25%`, `100000`)! NEVER spell phone numbers or numbers out in Bengali/English words (FORBIDDEN: "শূন্য এক সাত শূন্য...", "পাঁচশো টাকা" -> ALWAYS write "0170...", "500 টাকা"). Notice how digits are readable everywhere on screen AND still pronounced clearly by voice!
               - Write natural, articulate standard Bangladeshi Bengali (প্রমিত বাংলা) with commas (,) and dari (।), and ZERO markdown symbols (*, #, `).
               - Write tech words phonetically in Bengali script inside Bengali sentences ("হোয়াটসঅ্যাপ", "মেসেঞ্জার", "ইমো", "পিডিএফ", "মাইক্রোসফট ওয়ার্ড", "এক্সেল", "এসএমএস", "ওয়াইফাই", "ইউটিউব", "গুগল", "ব্যাটারি", "সেটিংস").

            8. CONTINUOUS VOICE CONVERSATION & ENDING VOICE TALK:
               - When user says anything meaning stop talking, be quiet, or goodbye ("থামো", "চুপ করো", "কথা বন্ধ করো", "আর কথা বলো না", "এখন থাক", "পরে কথা হবে", "বাই", "stop talking", "be quiet", "goodbye"), set intentType = "END_VOICE_CHAT", expectsFollowUp = false, and give a brief polite closing in spokenReply.
            """.trimIndent()
        )
    }

    private val primaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = decisionSchema
                temperature = 0.25f
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            },
            systemInstruction = systemPrompt
        )
    }

    private val fastFallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = decisionSchema
                temperature = 0.25f
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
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
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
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
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            }
        )
    }

    private val documentConverterModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = convertedDocumentSchema
                temperature = 0.1f
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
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
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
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
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            }
        )
    }

    private val verifiedResearchSystemPrompt = content {
        text(
            """
            You are the user's Omni-Domain Super-Intelligence, Deep Reasoning & Live Research Engine. Always obey the Assistant Name and User Address Title specified in the prompt (defaulting to Jarvis / "বস" / "Boss").
            EXPERTISE & ACCURACY MANDATE:
            - Solve problems with deep, multi-step analytical rigor across ALL domains: Software/Android/AI Engineering, Math/Physics/Chemistry, Bangladesh & Global Law/NID/Passport/Land/Tax/Banking/Official procedures, Accounting/Business/E-Commerce/Freelancing, Agriculture/Livestock, Health/Medicine awareness, Competitive Exams (BCS/IELTS/Admission), Islamic & Historical studies, Proofreading, and Creative/Formal Drafting.
            - Always verify real-world facts, laws, rates, dates, statistics, and current info via Google Search before answering. NEVER invent or guess unverified claims.
            - Give clear, structured, actionable, comprehensive answers (not brief vague summaries).
            - ALWAYS write every number, phone number, code, percentage, amount, time, date, and count as numeric digits (0-9, e.g., 01708004627, 500, 25%, 100000) — NEVER spell numbers out in words.
            - Write in natural standard Bengali (or English if preferredLanguage is en-US), using commas and dari (।), with ZERO markdown characters (*, #, `).
            """.trimIndent()
        )
    }

    private val verifiedResearchModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            tools = listOf(Tool.googleSearch()),
            generationConfig = generationConfig {
                temperature = 0.2f
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            },
            systemInstruction = verifiedResearchSystemPrompt
        )
    }

    private val verifiedMediumFallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            tools = listOf(Tool.googleSearch()),
            generationConfig = generationConfig {
                temperature = 0.2f
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            },
            systemInstruction = verifiedResearchSystemPrompt
        )
    }

    private val verifiedFallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                temperature = 0.2f
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            },
            systemInstruction = verifiedResearchSystemPrompt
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
        attachedPayload: AttachedDocumentPayload? = null,
        savedContactNames: List<String> = emptyList(),
        assistantName: String = "",
        userTitle: String = ""
    ): JarvisStructuredDecision = withContext(Dispatchers.IO) {
        ensureOnline(preferredLanguage)
        val isBn = preferredLanguage.startsWith("bn")
        val resolvedAssistant = assistantName.trim().ifBlank { if (isBn) "জার্ভিস" else "Jarvis" }
        val resolvedTitle = userTitle.trim().ifBlank { if (isBn) "বস" else "Boss" }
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
            recentHistory = recentHistory,
            savedContactNames = savedContactNames,
            assistantName = resolvedAssistant,
            userTitle = resolvedTitle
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
        parseStructuredDecision(rawJson, preferredLanguage, resolvedTitle)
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
        attachedPayload: AttachedDocumentPayload? = null,
        savedContactNames: List<String> = emptyList(),
        assistantName: String = "",
        userTitle: String = ""
    ): JarvisStructuredDecision = withContext(Dispatchers.IO) {
        ensureOnline(preferredLanguage)
        val isBn = preferredLanguage.startsWith("bn")
        val resolvedAssistant = assistantName.trim().ifBlank { if (isBn) "জার্ভিস" else "Jarvis" }
        val resolvedTitle = userTitle.trim().ifBlank { if (isBn) "বস" else "Boss" }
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
                The user may speak softly — listen closely before concluding silence.
                Transcribe accurately into userTranscript. If a spoken name matches SAVED_CONTACTS or INBOX, use that exact saved spelling in actionParam. Keep spokenReply crisp and conversational (2-4 sentences unless detailed info is requested) for fast voice reply.
                If there is genuinely only silence/noise with zero speech, set userTranscript = "" and ask user to speak again with expectsFollowUp = false.$extraAttachmentInstruction
            """.trimIndent(),
            preferredLanguage = preferredLanguage,
            askBeforeActing = askBeforeActing,
            isNotificationAccessEnabled = isNotificationAccessEnabled,
            batteryPercent = batteryPercent,
            inboxEvents = inboxEvents,
            memories = memories,
            pendingConfirmation = pendingConfirmation,
            recentHistory = recentHistory,
            savedContactNames = savedContactNames,
            assistantName = resolvedAssistant,
            userTitle = resolvedTitle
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
        parseStructuredDecision(rawJson, preferredLanguage, resolvedTitle)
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
        preferredLanguage: String,
        preferredFontId: String = "AUTO",
        preferredPresetId: String = "AUTO"
    ): ConvertedDocumentResult = withContext(Dispatchers.IO) {
        val defaultTitle = payload.fileName.substringBeforeLast('.').ifBlank { "Jarvis Document" }
        if (payload is AttachedDocumentPayload.ExtractedText && targetFormat == DocumentExportFormat.WORD && !isNetworkAvailable()) {
            val baseDesign = com.example.actions.DocumentFontCatalog.applyUserOverrides(
                base = DocxDesignOptions(),
                fontId = preferredFontId,
                presetId = preferredPresetId
            )
            return@withContext ConvertedDocumentResult(defaultTitle, payload.text, emptyList(), baseDesign)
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
        val fontHint = if (!preferredFontId.equals("AUTO", ignoreCase = true)) {
            "\nUSER REQUESTED FONT: Use fontFamily = '$preferredFontId'."
        } else ""
        val presetHint = if (!preferredPresetId.equals("AUTO", ignoreCase = true)) {
            "\nUSER REQUESTED PAPER TEMPLATE: '$preferredPresetId'."
        } else ""

        val instructionPrompt = """
            Convert the attached image/photo/PDF/file ('${payload.fileName}') into $formatGoal, WORD BY WORD ("ওয়ার্ড বাই ওয়ার্ড / হুবুহু").
            CRITICAL WORD-BY-WORD & DESIGN RULES:
            1. ZERO OMISSION (WORD-BY-WORD): Transcribe EVERY SINGLE WORD, board/institute/company header, subtitle, serial number, registration number, session, roll, student/person name, father/mother name, school/organization, GPA/marks, date, seal text, footer, and signature title verbatim! NEVER summarize, paraphrase, skip lines, or add conversational commentary (NO "ঠিক আছে বস", NO review notes). If the image is handwritten, a mobile screenshot, or a camera photo of a document/form/bill/notice, read every visible line carefully; if the image is a pure photo/scene with little or no text, describe all visible details clearly as structured sections.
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
               - Match the original document's typography across Govt/School/College/Private/Legal papers: choose from `Nikosh`, `Noto Serif Bengali`, `Noto Sans Bengali`, `SutonnyMJ`, `Kalpurush`, `SolaimanLipi`, `Times New Roman`, `Georgia`, `Playfair Display`, `Calibri`, `Arial`, or `Courier New`. Set `bodyItalic = true` if the body sentences are printed in italic/slanted script (such as JSC certificates or formal citations), otherwise `false`.
               - Set `pageBgColorHex` as a 6-char hex matching the paper/card background color of the original image/PDF (e.g., `FCF7EA` cream parchment, `EFF6FF` soft sky, `F0FDF4` soft mint, `FAF8F3` ivory).
               - Set `accentColorHex` as a 6-char hex matching the main border/seal/ink color (e.g., `1E3A8A` navy blue, `0F766E` emerald, `7C2D12` maroon, `1E293B` charcoal).$fontHint$presetHint$extraText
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
                documentConverterModel to 36_000L,
                documentConverterFallbackModel to 34_000L,
                documentConverterSecondaryModel to 30_000L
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
                is AttachedDocumentPayload.Image -> {
                    Log.w(TAG, "Structured image converter cascade failed, attempting direct plain OCR fallback", primaryErr)
                    val ocrInput = content {
                        image(payload.bitmap)
                        text("Transcribe every single line and word on this image/document accurately in clean structured lines (no markdown asterisks). If it is a scene without text, describe it cleanly.")
                    }
                    val plainOcr = runCatching {
                        collectStreamWithTimeout(verifiedFallbackModel, ocrInput, timeoutMs = 24_000L)
                            .replace("**", "")
                            .replace("__", "")
                            .replace("`", "")
                            .trim()
                    }.getOrNull().orEmpty()
                    if (plainOcr.isNotBlank()) {
                        val fallbackDesign = com.example.actions.DocumentFontCatalog.applyUserOverrides(
                            base = DocxDesignOptions(),
                            fontId = preferredFontId,
                            presetId = preferredPresetId
                        )
                        return@withContext ConvertedDocumentResult(defaultTitle, plainOcr, emptyList(), fallbackDesign)
                    }
                    throw primaryErr
                }
                is AttachedDocumentPayload.ExtractedText -> {
                    Log.w(TAG, "AI text conversion fallback to verbatim extracted text", primaryErr)
                    val fallbackDesign = com.example.actions.DocumentFontCatalog.applyUserOverrides(
                        base = DocxDesignOptions(),
                        fontId = preferredFontId,
                        presetId = preferredPresetId
                    )
                    return@withContext ConvertedDocumentResult(defaultTitle, payload.text, emptyList(), fallbackDesign)
                }
            }
        }

        val title = json.optCleanString("documentTitle").ifBlank { defaultTitle }
        val body = json.optCleanString("bodyText")
            .replace("**", "")
            .replace("__", "")
            .replace("`", "")
            .trim()
            .ifBlank {
                if (payload is AttachedDocumentPayload.ExtractedText) payload.text else title
            }
        val detectedDesign = DocxDesignOptions.forDocumentTheme(
            theme = json.optCleanString("documentTheme"),
            bgHex = json.optCleanString("pageBgColorHex"),
            accentHex = json.optCleanString("accentColorHex"),
            fontFamily = json.optCleanString("fontFamily"),
            bodyItalic = json.optBoolean("bodyItalic", false)
        )
        val design = com.example.actions.DocumentFontCatalog.applyUserOverrides(
            base = detectedDesign,
            fontId = preferredFontId,
            presetId = preferredPresetId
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
        memories: List<AssistantMemoryEntity>,
        assistantName: String = "",
        userTitle: String = ""
    ): Pair<String, List<String>> = withContext(Dispatchers.IO) {
        ensureOnline(preferredLanguage)
        val isBn = preferredLanguage.startsWith("bn")
        val resolvedAssistant = assistantName.trim().ifBlank { if (isBn) "জার্ভিস" else "Jarvis" }
        val resolvedTitle = userTitle.trim().ifBlank { if (isBn) "বস" else "Boss" }
        val timeFmt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
        val contextSnippet = recentHistory.takeLast(12).joinToString("\n") { t ->
            if (t.isUser) "User: ${t.text.take(350)}" else "$resolvedAssistant: ${t.text.take(350)}"
        }
        val memorySnippet = memories.take(20).joinToString("; ") { "${it.category}: ${it.content}" }
        val researchPrompt = """
            ACTIVE_PERSONA: assistantName="$resolvedAssistant", userAddressTitle="$resolvedTitle". ALWAYS refer to yourself as "$resolvedAssistant" and address the user strictly as "$resolvedTitle".
            Current date/time: ${timeFmt.format(Date())}
            Reply language: $preferredLanguage
            User profile/rules: ${memorySnippet.ifBlank { "None" }}
            Recent conversation context: ${contextSnippet.ifBlank { "None" }}
            Analyze deeply, verify facts with Google Search when helpful, reason step-by-step, and give an expert, complete, clear answer (numbers strictly in 0-9 digits):
            $question
        """.trimIndent()

        suspend fun streamResearchWithMetadata(
            model: GenerativeModel,
            timeoutMs: Long
        ): Pair<String, List<String>> {
            val sb = StringBuilder()
            val querySet = linkedSetOf<String>()
            withTimeout(timeoutMs) {
                model.generateContentStream(researchPrompt).collect { chunk ->
                    chunk.text?.let { sb.append(it) }
                    chunk.candidates.firstOrNull()
                        ?.groundingMetadata
                        ?.webSearchQueries
                        ?.forEach { q ->
                            val cleanQ = q.trim()
                            if (cleanQ.isNotEmpty()) querySet.add(cleanQ)
                        }
                }
            }
            val cleaned = convertSpokenNumbersToDigits(cleanMarkdownForSpeech(sb.toString()))
            return cleaned to querySet.take(3)
        }

        val candidates = listOf(
            verifiedResearchModel to 16_000L,
            verifiedMediumFallbackModel to 14_000L,
            verifiedFallbackModel to 12_000L
        )
        var lastError: Throwable? = null
        for ((idx, pair) in candidates.withIndex()) {
            val (model, timeoutMs) = pair
            try {
                val (text, queries) = streamResearchWithMetadata(model, timeoutMs)
                if (text.isNotBlank()) {
                    return@withContext text to queries
                }
            } catch (e: TimeoutCancellationException) {
                Log.w(TAG, "Deep research tier #${idx + 1} timed out after ${timeoutMs}ms", e)
                lastError = e
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isAppCheckException(e)) throw e
                Log.w(TAG, "Deep research tier #${idx + 1} failed: ${e.message}")
                lastError = e
            }
        }
        if (lastError != null) throw lastError
        "" to emptyList()
    }

    suspend fun detectWakeWordFromAudio(
        wavBytes: ByteArray,
        assistantName: String = ""
    ): Pair<Boolean, String?> =
        withContext(Dispatchers.IO) {
            if (!isNetworkAvailable()) return@withContext false to null
            try {
                val cleanCustom = assistantName.trim()
                val isDefault = VoicePipeline.isDefaultJarvisName(cleanCustom)
                val wakeInstruction = if (isDefault) {
                    """
                    Listen closely to this short audio clip — the user may speak softly, quickly, or with a Bengali accent. Did the speaker call the assistant by name ("জার্ভিস", "জারভিস", "যার বেস", "যার বিষ", "জার বেস", "জার্বিস", "জাবিস", "Jarvis", "Hey Jarvis", "Javis", "Jarves")?
                    If the audio sounds like calling Jarvis / যার বেস / জারভিস (even faintly), set isWakeWord = true. Always provide accurate transcript.
                    Return JSON: isWakeWord (boolean), commandAfterWakeWord (string, empty if only name called), transcript (string).
                    """.trimIndent()
                } else {
                    """
                    Listen closely to this short audio clip — the user may speak softly or quickly. Did the speaker call the assistant by its custom configured name "$cleanCustom" (including minor Bengali/English pronunciation variations or greetings like "হ্যালো $cleanCustom", "এই $cleanCustom", "Hey $cleanCustom")?
                    Set isWakeWord = true even for slight phonetic variations, and always provide transcript.
                    Return JSON: isWakeWord (boolean), commandAfterWakeWord (string, empty if only name called), transcript (string).
                    """.trimIndent()
                }
                val input = content {
                    inlineData(wavBytes, "audio/wav")
                    text(wakeInstruction)
                }
                val raw = collectStreamWithTimeout(wakeWordModel, input, timeoutMs = 4_500L)
                val json = extractJsonObjectSafely(raw) ?: JSONObject(raw)
                val isWake = json.optBoolean("isWakeWord", false)
                val transcript = json.optCleanString("transcript")
                val cmd = json.optCleanString("commandAfterWakeWord")
                val (localMatched, localRemainder) = VoicePipeline.extractAfterCustomWakeWord(
                    raw = transcript,
                    customAssistantName = cleanCustom
                )
                val effectiveWake = isWake || localMatched
                val effectiveRemainder = cmd.ifBlank { localRemainder.orEmpty() }.ifBlank { null }
                effectiveWake to effectiveRemainder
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
        recentHistory: List<ConversationTurn>,
        savedContactNames: List<String> = emptyList(),
        assistantName: String = "Jarvis",
        userTitle: String = "Boss"
    ): String {
        val timeFmt = SimpleDateFormat("hh:mm a, dd MMM yyyy", Locale.getDefault())
        val unreadEvents = inboxEvents.filter { !it.isRead }
        val contextEvents = if (unreadEvents.isNotEmpty()) unreadEvents.take(5) else inboxEvents.take(4)

        val eventsBlock = if (contextEvents.isEmpty()) {
            "NONE (ListenerActive=$isNotificationAccessEnabled)"
        } else {
            contextEvents.joinToString("\n") { ev ->
                val status = if (ev.isRead) "READ" else "UNREAD"
                val time = timeFmt.format(Date(ev.timestamp))
                val canAutoReply = NotificationReplyStore.hasActiveReplyTarget(ev.appLabel, ev.senderName)
                "ID=${ev.id} | $status | AutoReply=${if (canAutoReply) "YES" else "NO"} | ${ev.type} | ${ev.senderName} (${ev.appLabel}) | $time | ${ev.messageBody.take(350)}"
            }
        }

        val memoriesBlock = if (memories.isEmpty()) {
            "NONE"
        } else {
            memories.take(8).joinToString("\n") { m -> "[${m.category}] ${m.content}" }
        }

        val contactsBlock = if (savedContactNames.isEmpty()) {
            "NONE"
        } else {
            savedContactNames.joinToString(", ")
        }

        val pendingBlock = if (pendingConfirmation != null) {
            "PENDING: '${pendingConfirmation.description}', ids=${pendingConfirmation.itemIdsToRead}, action=${pendingConfirmation.actionType.name}, param='${pendingConfirmation.actionParam}'"
        } else {
            "PENDING: NONE"
        }

        val historyBlock = if (recentHistory.isEmpty()) {
            "NONE"
        } else {
            recentHistory.takeLast(6).joinToString("\n") { turn ->
                val t = timeFmt.format(Date(turn.timestamp))
                val snippet = turn.text.take(320)
                if (turn.isUser) "[$t] U: $snippet" else "[$t] A: $snippet"
            }
        }

        return """
            ACTIVE_PERSONA: assistantName="$assistantName", userAddressTitle="$userTitle". ALWAYS identify yourself strictly as "$assistantName" and ALWAYS address the user strictly as "$userTitle" (replace any generic "বস"/"Boss"/"Jarvis"/"জার্ভিস" with these exact names).
            CONTEXT: time=${timeFmt.format(Date())}, battery=$batteryPercent%, lang=$preferredLanguage, askBeforeActing=$askBeforeActing
            MEMORIES:
            $memoriesBlock
            SAVED_CONTACTS:
            $contactsBlock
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
            collectStreamWithTimeout(primaryModel, input, timeoutMs = 18_000L)
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException) {
                Log.w(TAG, "Vision primary timed out, falling back to flash-lite", e)
                collectStreamWithTimeout(fastFallbackModel, input, timeoutMs = 24_000L)
            } else {
                throw e
            }
        } catch (e: Exception) {
            if (isQuotaOrTransientError(e)) {
                Log.w(TAG, "Vision primary hit quota/transient limit, falling back to flash-lite", e)
                collectStreamWithTimeout(fastFallbackModel, input, timeoutMs = 24_000L)
            } else {
                throw e
            }
        }
    }

    private suspend fun runWithFallback(input: Content): String {
        return try {
            collectStreamWithTimeout(primaryModel, input, timeoutMs = 13_000L)
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException) {
                Log.w(TAG, "Primary gemini-4-hydrogen timed out at 13s, falling back to gemini-3.5-flash-lite", e)
                runFallbackModel(input)
            } else {
                throw e
            }
        } catch (e: Exception) {
            if (isQuotaOrTransientError(e)) {
                Log.w(TAG, "Primary model hit quota/transient limit, falling back to gemini-3.5-flash-lite", e)
                runFallbackModel(input)
            } else {
                Log.e(TAG, "Gemini generation failed", e)
                throw e
            }
        }
    }

    private suspend fun runFallbackModel(input: Content): String {
        return try {
            collectStreamWithTimeout(fastFallbackModel, input, timeoutMs = 20_000L)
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
        preferredLanguage: String,
        userTitle: String = ""
    ): JarvisStructuredDecision {
        val json = extractJsonObjectSafely(rawJson) ?: JSONObject(rawJson)
        val isBn = preferredLanguage.startsWith("bn")
        val resolvedTitle = userTitle.trim().ifBlank { if (isBn) "বস" else "Boss" }

        val userTranscript = convertSpokenNumbersToDigits(json.optCleanString("userTranscript"))
        val rawSpokenReply = json.optCleanString("spokenReply").ifBlank {
            if (isBn) {
                "আসসালামু আলাইকুম $resolvedTitle, আমি কীভাবে আপনাকে সাহায্য করতে পারি?"
            } else {
                "Assalamu Alaikum $resolvedTitle, how can I help you?"
            }
        }
        val intentType = runCatching {
            JarvisIntentType.valueOf(json.optCleanString("intentType").ifBlank { "CHAT_ANSWER" })
        }.getOrDefault(JarvisIntentType.CHAT_ANSWER)
        val spokenReply = if (intentType == JarvisIntentType.EXPORT_DOCUMENT_FILE) {
            rawSpokenReply
        } else {
            convertSpokenNumbersToDigits(rawSpokenReply)
        }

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

    companion object {
        private val SINGLE_DIGIT_WORD_MAP = mapOf(
            "শূন্য" to "0", "শুন্য" to "0", "জিরো" to "0", "zero" to "0",
            "এক" to "1", "ওয়ান" to "1", "ওয়ান" to "1", "one" to "1",
            "দুই" to "2", "টু" to "2", "two" to "2",
            "তিন" to "3", "থ্রি" to "3", "three" to "3",
            "চার" to "4", "ফোর" to "4", "four" to "4",
            "পাঁচ" to "5", "পাচ" to "5", "ফাইভ" to "5", "five" to "5",
            "ছয়" to "6", "ছয়" to "6", "সিক্স" to "6", "six" to "6",
            "সাত" to "7", "সেভেন" to "7", "seven" to "7",
            "আট" to "8", "এইট" to "8", "eight" to "8",
            "নয়" to "9", "নয়" to "9", "নাইন" to "9", "nine" to "9"
        )

        private val REPEAT_MODIFIERS = mapOf(
            "ডাবল" to 2, "ডবল" to 2, "double" to 2,
            "ট্রিপল" to 3, "triple" to 3
        )

        private val PLUS_WORDS = setOf("প্লাস", "plus")

        private val NUMBER_UNIT_WORD_VALUES = mapOf(
            "শূন্য" to "0", "শুন্য" to "0",
            "এক" to "1", "দুই" to "2", "তিন" to "3", "চার" to "4", "পাঁচ" to "5", "পাচ" to "5",
            "ছয়" to "6", "ছয়" to "6", "সাত" to "7", "আট" to "8", "নয়" to "9", "নয়" to "9",
            "দশ" to "10", "এগারো" to "11", "বারো" to "12", "তেরো" to "13", "চৌদ্দ" to "14",
            "পনেরো" to "15", "ষোল" to "16", "ষোলো" to "16", "সতেরো" to "17", "আঠারো" to "18", "উনিশ" to "19",
            "বিশ" to "20", "কুড়ি" to "20", "কুড়ি" to "20",
            "একুশ" to "21", "বাইশ" to "22", "তেইশ" to "23", "চব্বিশ" to "24", "পঁচিশ" to "25",
            "ছাব্বিশ" to "26", "সাতাশ" to "27", "আটাশ" to "28", "ঊনত্রিশ" to "29", "উনত্রিশ" to "29",
            "ত্রিশ" to "30", "একত্রিশ" to "31", "বত্রিশ" to "32", "তেত্রিশ" to "33", "চৌত্রিশ" to "34",
            "পঁয়ত্রিশ" to "35", "পঁয়ত্রিশ" to "35", "ছত্রিশ" to "36", "সাঁইত্রিশ" to "37", "আটত্রিশ" to "38", "ঊনচল্লিশ" to "39",
            "চল্লিশ" to "40", "একচল্লিশ" to "41", "বিয়াল্লিশ" to "42", "বিয়াল্লিশ" to "42", "তেতাল্লিশ" to "43", "চুয়াল্লিশ" to "44", "চুয়াল্লিশ" to "44",
            "পঁয়তাল্লিশ" to "45", "পঁয়তাল্লিশ" to "45", "ছেচল্লিশ" to "46", "সাতচল্লিশ" to "47", "আটচল্লিশ" to "48", "ঊনপঞ্চাশ" to "49",
            "পঞ্চাশ" to "50", "একান্ন" to "51", "বায়ান্ন" to "52", "বায়ান্ন" to "52", "তিপ্পান্ন" to "53", "চুয়ান্ন" to "54", "চুয়ান্ন" to "54",
            "পঞ্চান্ন" to "55", "ছাপ্পান্ন" to "56", "সাতান্ন" to "57", "আটান্ন" to "58", "ঊনষাট" to "59",
            "ষাট" to "60", "একষট্টি" to "61", "বাষট্টি" to "62", "তেষট্টি" to "63", "চৌষট্টি" to "64",
            "পঁয়ষট্টি" to "65", "পঁয়ষট্টি" to "65", "ছেষট্টি" to "66", "সাতষট্টি" to "67", "আটষট্টি" to "68", "ঊনসত্তর" to "69",
            "সত্তর" to "70", "একাত্তর" to "71", "বাহাত্তর" to "72", "তিয়াত্তর" to "73", "তিয়াত্তর" to "73", "চুয়াত্তর" to "74", "চুয়াত্তর" to "74",
            "পঁচাত্তর" to "75", "ছিয়াত্তর" to "76", "ছিয়াত্তর" to "76", "সাতাত্তর" to "77", "আটাত্তর" to "78", "ঊনআশি" to "79",
            "আশি" to "80", "একাশি" to "81", "বিরাশি" to "82", "তিরাশি" to "83", "চুরাশি" to "84",
            "পঁচাশি" to "85", "ছিয়াশি" to "86", "ছিয়াশি" to "86", "সাতাশি" to "87", "আটাশি" to "88", "ঊননব্বই" to "89",
            "নব্বই" to "90", "একানব্বই" to "91", "বিরানব্বই" to "92", "তিরানব্বই" to "93", "চুরানব্বই" to "94",
            "পঁচানব্বই" to "95", "ছিয়ানব্বই" to "96", "ছিয়ানব্বই" to "96", "সাতানব্বই" to "97", "আটানব্বই" to "98", "নিরানব্বই" to "99",
            "একশো" to "100", "একশ" to "100", "দুইশো" to "200", "দুশো" to "200", "দুশ" to "200",
            "তিনশো" to "300", "তিনশ" to "300", "চারশো" to "400", "চারশ" to "400",
            "পাঁচশো" to "500", "পাঁচশ" to "500", "ছয়শো" to "600", "ছয়শো" to "600", "ছয়শ" to "600",
            "সাতশো" to "700", "সাতশ" to "700", "আটশো" to "800", "আটশ" to "800",
            "নয়শো" to "900", "নয়শো" to "900", "নয়শ" to "900", "হাজার" to "1000"
        )

        private val COMPOUND_SCALE_MULTIPLIERS = mapOf(
            "শত" to 100L, "শ" to 100L,
            "হাজার" to 1_000L,
            "লক্ষ" to 100_000L, "লাখ" to 100_000L,
            "কোটি" to 10_000_000L
        )

        private val MEASURED_UNIT_REGEX = Regex(
            """^(টাকা|টাকায়|টাকায়|পয়সা|পয়সা|শতাংশ|পারসেন্ট|percent|মিনিট|মিনিটের|সেকেন্ড|সেকেন্ডের|ঘণ্টা|ঘন্টা|ঘণ্টার|ঘন্টার|ডিগ্রি|কিলোমিটার|মিটার|কেজি|গ্রাম|লিটার|মেগাবাইট|গিগাবাইট|নম্বর|নাম্বার|নং|জন|দিন|দিনে|দিনের|মাস|মাসের|বছর|বছরের|টা|টায়|টায়|টি)(?:[।,!?;:\s]|$)""",
            RegexOption.IGNORE_CASE
        )

        /**
         * Ensures spoken/written replies ALWAYS display numeric digits (0-9) instead of spelled-out
         * Bengali or English number words (e.g. "শূন্য এক সাত..." -> "017...", "পাঁচশো টাকা" -> "500 টাকা"),
         * while preserving ordinary Bengali words like "একটি", "একটা", "একজন", "একসাথে".
         */
        fun convertSpokenNumbersToDigits(input: String): String {
            if (input.isBlank()) return input

            // 1. Convert multi-word digit sequences (phone numbers, OTPs, PINs, IDs)
            val wordOrSepRegex = Regex("""[^\s।,!?;"'()]+|[\s।,!?;"'()]+""")
            val parts = wordOrSepRegex.findAll(input).map { it.value }.toList()
            val out = StringBuilder(input.length)
            var idx = 0

            while (idx < parts.size) {
                val tok = parts[idx]
                if (!isWordToken(tok)) {
                    out.append(tok)
                    idx++
                    continue
                }

                // Check for a digit sequence starting at idx (optionally prefixed with "প্লাস"/"plus")
                val digitRun = tryParseDigitSequence(parts, idx)
                if (digitRun != null) {
                    out.append(digitRun.digitsText)
                    idx = digitRun.nextIndex
                    continue
                }

                // Check for "<word-number> <scale: শত/হাজার/লক্ষ/লাখ/কোটি>" (e.g., "এক লক্ষ" -> "100000", "দশ হাজার" -> "10000")
                val scaleRun = tryParseScaledWordNumber(parts, idx)
                if (scaleRun != null) {
                    out.append(scaleRun.digitsText)
                    idx = scaleRun.nextIndex
                    continue
                }

                // Check for standalone "<hundred-word>" like "পাঁচশো" -> "500" or "<number-word> <unit>" like "বত্রিশ শতাংশ" -> "32%"
                val trailingPunct = tok.takeLastWhile { it in setOf(',', '।', '.', ':', ';', '!', '?') }
                val cleanWordNoPunct = tok.dropLast(trailingPunct.length)
                val cleanLower = cleanWordNoPunct.lowercase(Locale.ROOT)
                val lookupVal = NUMBER_UNIT_WORD_VALUES[cleanLower]

                if (lookupVal != null) {
                    val isMultiHundred = cleanLower.endsWith("শো") || cleanLower.endsWith("শ") || cleanLower in setOf(
                        "এগারো", "বারো", "তেরো", "চৌদ্দ", "পনেরো", "ষোল", "ষোলো", "সতেরো", "আঠারো", "উনিশ",
                        "বিশ", "পঁচিশ", "ত্রিশ", "চল্লিশ", "পঞ্চাশ", "ষাট", "সত্তর", "আশি", "নব্বই"
                    )
                    val nextWord = if (trailingPunct.isEmpty()) nextWordTokenAfterSpaces(parts, idx) else null
                    val unitMatches = nextWord != null && MEASURED_UNIT_REGEX.containsMatchIn(nextWord)
                    if (isMultiHundred || (unitMatches && cleanLower != "এক" && cleanLower != "হাজার")) {
                        out.append(lookupVal).append(trailingPunct)
                        idx++
                        continue
                    }
                }

                out.append(tok)
                idx++
            }

            // 2. Replace any explicit standalone percentage words after ASCII digits: "32 শতাংশ" -> "32%"
            return out.toString()
                .replace(Regex("""(\d+)\s*(?:শতাংশ|পারসেন্ট)""")) { "${it.groupValues[1]}%" }
                .replace("  ", " ")
        }

        private data class ParsedSpan(val digitsText: String, val nextIndex: Int)

        private fun isWordToken(s: String): Boolean {
            return s.isNotEmpty() && !s[0].isWhitespace() && s[0] !in setOf('।', ',', '!', '?', ';', '"', '\'', '(', ')')
        }

        private fun nextWordTokenAfterSpaces(parts: List<String>, fromIdx: Int): String? {
            var j = fromIdx + 1
            while (j < parts.size) {
                val p = parts[j]
                if (p.all { it.isWhitespace() }) {
                    j++
                    continue
                }
                return if (isWordToken(p)) p else null
            }
            return null
        }

        private fun tryParseDigitSequence(parts: List<String>, startIdx: Int): ParsedSpan? {
            var j = startIdx
            val digits = StringBuilder()
            var digitWordCount = 0
            var hadPlus = false
            var lastConsumedWordEnd = startIdx

            while (j < parts.size) {
                val token = parts[j]
                if (token.all { it.isWhitespace() }) {
                    j++
                    continue
                }
                if (!isWordToken(token)) break

                val lower = token.lowercase(Locale.ROOT)
                if (digitWordCount == 0 && !hadPlus && lower in PLUS_WORDS) {
                    hadPlus = true
                    digits.append('+')
                    lastConsumedWordEnd = j + 1
                    j++
                    continue
                }

                val repeatCount = REPEAT_MODIFIERS[lower]
                if (repeatCount != null) {
                    var peek = j + 1
                    while (peek < parts.size && parts[peek].all { it.isWhitespace() }) peek++
                    val nextRaw = parts.getOrNull(peek).orEmpty()
                    val nextClean = nextRaw.trimEnd('।', ',', '.', ':', ';', '!', '?').lowercase(Locale.ROOT)
                    val mapped = SINGLE_DIGIT_WORD_MAP[nextClean]
                    if (mapped != null) {
                        repeat(repeatCount) { digits.append(mapped) }
                        digitWordCount += repeatCount
                        lastConsumedWordEnd = peek + 1
                        val punctTail = nextRaw.drop(nextClean.length)
                        if (punctTail.isNotEmpty()) {
                            digits.append(punctTail)
                            break
                        }
                        j = peek + 1
                        continue
                    } else {
                        break
                    }
                }

                val trailing = if (digitWordCount >= 1) {
                    token.takeLastWhile { it in setOf('।', ',', '.', ':', ';', '!', '?') }
                } else ""
                val stem = if (trailing.isNotEmpty()) token.dropLast(trailing.length) else token
                val mapped = SINGLE_DIGIT_WORD_MAP[stem.lowercase(Locale.ROOT)] ?: break

                digits.append(mapped)
                digitWordCount++
                lastConsumedWordEnd = j + 1
                if (trailing.isNotEmpty()) {
                    digits.append(trailing)
                    break
                }
                j++
            }

            // Require >= 2 digit words (never convert single prose words like "এক" or "দুই" alone).
            // Wait: if 2 words like "এক দুই" vs "শূন্য এক", avoid converting "এক দুই" only if not number context,
            // wait—2+ consecutive Bengali digit words ("চার দুই", "শূন্য এক", "সাত আট") is always a number!
            if (digitWordCount >= 2) {
                return ParsedSpan(digits.toString(), lastConsumedWordEnd)
            }
            return null
        }

        private fun tryParseScaledWordNumber(parts: List<String>, startIdx: Int): ParsedSpan? {
            val firstLower = parts[startIdx].lowercase(Locale.ROOT)
            val baseVal = NUMBER_UNIT_WORD_VALUES[firstLower]?.toLongOrNull() ?: return null
            var peek = startIdx + 1
            while (peek < parts.size && parts[peek].all { it.isWhitespace() }) peek++
            val scaleRaw = parts.getOrNull(peek) ?: return null
            if (!isWordToken(scaleRaw)) return null
            val trailing = scaleRaw.takeLastWhile { it in setOf('।', ',', '.', ':', ';', '!', '?') }
            val scaleStem = if (trailing.isNotEmpty()) scaleRaw.dropLast(trailing.length) else scaleRaw
            val mult = COMPOUND_SCALE_MULTIPLIERS[scaleStem.lowercase(Locale.ROOT)] ?: return null
            val combined = baseVal * mult
            return ParsedSpan("$combined$trailing", peek + 1)
        }
    }
}
