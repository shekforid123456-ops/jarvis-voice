package com.example.actions

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.local.EventType
import com.example.service.JarvisNotificationListenerService
import com.example.service.NotificationReplyStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class DeviceActionType {
    NONE,
    OPEN_APP,
    SEARCH_IN_APP,
    SEARCH_GALLERY_PHOTOS,
    FLASHLIGHT_ON,
    FLASHLIGHT_OFF,
    SET_ALARM,
    SET_TIMER,
    ADD_CALENDAR_EVENT,
    DIAL_CALL,
    COMPOSE_SMS,
    SEND_WHATSAPP_MESSAGE,
    SEND_MESSENGER_MESSAGE,
    SEND_IMO_MESSAGE,
    REPLY_TO_NOTIFICATION,
    SHARE_TEXT,
    COPY_TO_CLIPBOARD,
    WEB_SEARCH,
    YOUTUBE_SEARCH,
    OPEN_NAVIGATION,
    OPEN_SETTINGS,
    BATTERY_STATUS,
    DEVICE_TIME_DATE,
    VOLUME_UP,
    VOLUME_DOWN,
    MUTE_MEDIA,
    OPEN_CAMERA,
    SET_VOICE_FEMALE,
    SET_VOICE_MALE
}

data class ActionExecutionResult(
    val success: Boolean,
    val message: String,
    val flashlightState: Boolean? = null
)

class DeviceActionExecutor(private val context: Context) {

    fun execute(
        actionType: DeviceActionType,
        param: String,
        isBengali: Boolean,
        assistantName: String? = null,
        userTitle: String? = null
    ): ActionExecutionResult {
        val botName = assistantName?.trim()?.takeIf { it.isNotEmpty() }
            ?: if (isBengali) "জার্ভিস" else "Jarvis"
        val title = userTitle?.trim()?.takeIf { it.isNotEmpty() }
            ?: if (isBengali) "বস" else "Boss"
        return when (actionType) {
            DeviceActionType.NONE -> ActionExecutionResult(true, "")
            DeviceActionType.OPEN_APP -> openInstalledApp(param, isBengali)
            DeviceActionType.SEARCH_IN_APP -> searchInsideApp(param, isBengali)
            DeviceActionType.SEARCH_GALLERY_PHOTOS -> searchGalleryPhotos(param, isBengali)
            DeviceActionType.FLASHLIGHT_ON -> setFlashlight(true, isBengali)
            DeviceActionType.FLASHLIGHT_OFF -> setFlashlight(false, isBengali)
            DeviceActionType.SET_ALARM -> setAlarm(param, isBengali)
            DeviceActionType.SET_TIMER -> setTimer(param, isBengali)
            DeviceActionType.ADD_CALENDAR_EVENT -> addCalendarEvent(param, isBengali)
            DeviceActionType.DIAL_CALL -> dialPhone(param, isBengali)
            DeviceActionType.COMPOSE_SMS -> composeSms(param, isBengali)
            DeviceActionType.SEND_WHATSAPP_MESSAGE -> sendWhatsAppMessage(param, isBengali)
            DeviceActionType.SEND_MESSENGER_MESSAGE -> sendMessengerMessage(param, isBengali)
            DeviceActionType.SEND_IMO_MESSAGE -> sendImoMessage(param, isBengali)
            DeviceActionType.REPLY_TO_NOTIFICATION -> replyToNotification(param, isBengali, title)
            DeviceActionType.SHARE_TEXT -> shareText(param, isBengali)
            DeviceActionType.COPY_TO_CLIPBOARD -> copyToClipboard(param, isBengali)
            DeviceActionType.WEB_SEARCH -> webSearch(param, isBengali)
            DeviceActionType.YOUTUBE_SEARCH -> youtubeSearch(param, isBengali)
            DeviceActionType.OPEN_NAVIGATION -> openNavigation(param, isBengali)
            DeviceActionType.OPEN_SETTINGS -> openSettings(param, isBengali)
            DeviceActionType.BATTERY_STATUS -> readBatteryStatus(isBengali)
            DeviceActionType.DEVICE_TIME_DATE -> readDateTime(isBengali)
            DeviceActionType.VOLUME_UP -> adjustVolume(AudioManager.ADJUST_RAISE, isBengali, title)
            DeviceActionType.VOLUME_DOWN -> adjustVolume(AudioManager.ADJUST_LOWER, isBengali, title)
            DeviceActionType.MUTE_MEDIA -> adjustVolume(AudioManager.ADJUST_MUTE, isBengali, title)
            DeviceActionType.OPEN_CAMERA -> openCamera(param, isBengali, title)
            DeviceActionType.SET_VOICE_FEMALE -> ActionExecutionResult(
                true,
                if (isBengali) "ঠিক আছে $title, এখন থেকে $botName মেয়ের কণ্ঠে কথা বলবে।"
                else "Switched to $botName female voice, $title."
            )
            DeviceActionType.SET_VOICE_MALE -> ActionExecutionResult(
                true,
                if (isBengali) "ঠিক আছে $title, এখন থেকে $botName ছেলের কণ্ঠে কথা বলবে।"
                else "Switched to $botName male voice, $title."
            )
        }
    }

    fun getBatteryPercentage(): Int {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        return bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
    }

    private fun readBatteryStatus(isBengali: Boolean): ActionExecutionResult {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
        val isCharging = bm.isCharging
        val msg = if (isBengali) {
            if (isCharging) "আপনার ফোনে এখন $pct শতাংশ চার্জ আছে এবং ফোনটি চার্জ হচ্ছে।"
            else "আপনার ফোনে এখন $pct শতাংশ চার্জ বাকি আছে।"
        } else {
            if (isCharging) "Battery is at $pct percent and currently charging."
            else "Battery is at $pct percent."
        }
        return ActionExecutionResult(true, msg)
    }

    private fun readDateTime(isBengali: Boolean): ActionExecutionResult {
        val now = Date()
        val timeFmt = SimpleDateFormat("hh:mm a", Locale.getDefault())
        val bnLocale = Locale.Builder().setLanguage("bn").setRegion("BD").build()
        val dateFmt = SimpleDateFormat("EEEE, dd MMMM yyyy", if (isBengali) bnLocale else Locale.US)
        val msg = if (isBengali) {
            "এখন সময় ${timeFmt.format(now)}, আর আজ ${dateFmt.format(now)}।"
        } else {
            "It is ${timeFmt.format(now)} on ${dateFmt.format(now)}."
        }
        return ActionExecutionResult(true, msg)
    }

    private fun openInstalledApp(appQuery: String, isBengali: Boolean): ActionExecutionResult {
        val pm = context.packageManager
        val match = findLauncherAppMatch(appQuery)

        if (match != null) {
            val launchIntent = pm.getLaunchIntentForPackage(match.activityInfo.packageName)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (launchIntent != null) {
                context.startActivity(launchIntent)
                val appName = match.loadLabel(pm).toString()
                return ActionExecutionResult(
                    true,
                    if (isBengali) "$appName খোলা হয়েছে।" else "Opened $appName."
                )
            }
        }
        return ActionExecutionResult(
            false,
            if (isBengali) "'$appQuery' অ্যাপটি ফোনে খুঁজে পাওয়া যায়নি।" else "Couldn't find '$appQuery' on this device."
        )
    }

    private fun searchGalleryPhotos(query: String, isBengali: Boolean): ActionExecutionResult {
        val cleanQuery = query.trim()
        val pm = context.packageManager
        val googlePhotosPkg = "com.google.android.apps.photos"
        val hasGooglePhotos = runCatching {
            pm.getLaunchIntentForPackage(googlePhotosPkg) != null
        }.getOrDefault(false)

        if (cleanQuery.isNotBlank() && hasGooglePhotos) {
            val searchIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://photos.google.com/search/${Uri.encode(cleanQuery)}")
            ).apply {
                setPackage(googlePhotosPkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val started = runCatching {
                context.startActivity(searchIntent)
                true
            }.getOrDefault(false)
            if (started) {
                return ActionExecutionResult(
                    true,
                    if (isBengali) "Google Photos-এ '$cleanQuery' খুঁজে দেখানো হচ্ছে।"
                    else "Searching Google Photos for '$cleanQuery'."
                )
            }
        }

        val galleryMatch = findLauncherAppMatch("gallery") ?: findLauncherAppMatch("photos")
        if (galleryMatch != null) {
            val pkg = galleryMatch.activityInfo.packageName
            val appName = galleryMatch.loadLabel(pm).toString()

            if (cleanQuery.isNotBlank()) {
                val searchIntent = Intent(Intent.ACTION_SEARCH).apply {
                    setPackage(pkg)
                    putExtra(SearchManager.QUERY, cleanQuery)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (pm.resolveActivity(searchIntent, 0) != null) {
                    val started = runCatching {
                        context.startActivity(searchIntent)
                        true
                    }.getOrDefault(false)
                    if (started) {
                        return ActionExecutionResult(
                            true,
                            if (isBengali) "$appName-এ '$cleanQuery' খোঁজা হচ্ছে।"
                            else "Searching $appName for '$cleanQuery'."
                        )
                    }
                }
            }

            val launchIntent = pm.getLaunchIntentForPackage(pkg)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (launchIntent != null) {
                context.startActivity(launchIntent)
                val msg = if (cleanQuery.isBlank()) {
                    if (isBengali) "$appName খোলা হয়েছে।" else "Opened $appName."
                } else {
                    if (isBengali) {
                        "$appName খোলা হয়েছে। এই লোকাল গ্যালারি অ্যাপটি বাইরে থেকে সরাসরি '$cleanQuery' সার্চ সাপোর্ট না করলে গ্যালারির সার্চ বা অ্যালবাম থেকে দেখে নিন।"
                    } else {
                        "Opened $appName. If this local gallery app doesn't support external keyword search, please use its search bar for '$cleanQuery'."
                    }
                }
                return ActionExecutionResult(true, msg)
            }
        }

        return ActionExecutionResult(
            false,
            if (isBengali) "ফোনে গ্যালারি বা ফটোস অ্যাপ পাওয়া যায়নি।" else "No Gallery or Photos app was found on this device."
        )
    }

    private fun searchInsideApp(param: String, isBengali: Boolean): ActionExecutionResult {
        val parts = param.split("|", limit = 2)
        val rawApp = parts.getOrNull(0)?.trim().orEmpty()
        val query = parts.getOrNull(1)?.trim().orEmpty()

        if (rawApp.isBlank() && query.isNotBlank()) {
            return webSearch(query, isBengali)
        }
        if (query.isBlank()) {
            return openInstalledApp(rawApp, isBengali)
        }

        val lowerApp = rawApp.lowercase(Locale.ROOT)
        return when {
            lowerApp.contains("গ্যালারি") || lowerApp.contains("ফটো") ||
                lowerApp.contains("gallery") || lowerApp.contains("photos") ->
                searchGalleryPhotos(query, isBengali)

            lowerApp.contains("ইউটিউব") || lowerApp.contains("youtube") ->
                youtubeSearch(query, isBengali)

            lowerApp.contains("ম্যাপ") || lowerApp.contains("map") ->
                openNavigation(query, isBengali)

            lowerApp.contains("প্লে স্টোর") || lowerApp.contains("play store") || lowerApp.contains("vending") ->
                playStoreSearch(query, isBengali)

            lowerApp.contains("ক্রোম") || lowerApp.contains("chrome") ||
                lowerApp.contains("গুগল") || lowerApp.contains("google") ||
                lowerApp.contains("ব্রাউজার") || lowerApp.contains("browser") ->
                webSearch(query, isBengali)

            lowerApp.contains("সেটিংস") || lowerApp.contains("setting") ->
                openSettings(query, isBengali)

            lowerApp.contains("হোয়াটসঅ্যাপ") || lowerApp.contains("হোয়াটসঅ্যাপ") || lowerApp.contains("whatsapp") ->
                sendWhatsAppMessage("|$query", isBengali)

            lowerApp.contains("মেসেঞ্জার") || lowerApp.contains("messenger") ->
                sendMessengerMessage("|$query", isBengali)

            lowerApp.contains("ইমো") || lowerApp.contains("imo") ->
                sendImoMessage("|$query", isBengali)

            else -> executeGenericInAppSearch(rawApp, query, isBengali)
        }
    }

    private fun executeGenericInAppSearch(
        appQuery: String,
        searchQuery: String,
        isBengali: Boolean
    ): ActionExecutionResult {
        val pm = context.packageManager
        val match = findLauncherAppMatch(appQuery)
            ?: return ActionExecutionResult(
                false,
                if (isBengali) "'$appQuery' অ্যাপটি ফোনে খুঁজে পাওয়া যায়নি।"
                else "Couldn't find '$appQuery' on this device."
            )

        val pkg = match.activityInfo.packageName
        val appName = match.loadLabel(pm).toString()

        val searchIntent = Intent(Intent.ACTION_SEARCH).apply {
            setPackage(pkg)
            putExtra(SearchManager.QUERY, searchQuery)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (pm.resolveActivity(searchIntent, 0) != null) {
            val started = runCatching {
                context.startActivity(searchIntent)
                true
            }.getOrDefault(false)
            if (started) {
                return ActionExecutionResult(
                    true,
                    if (isBengali) "$appName অ্যাপে '$searchQuery' খোঁজা হচ্ছে।"
                    else "Searching inside $appName for '$searchQuery'."
                )
            }
        }

        val mediaSearchIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            setPackage(pkg)
            putExtra(SearchManager.QUERY, searchQuery)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (pm.resolveActivity(mediaSearchIntent, 0) != null) {
            val started = runCatching {
                context.startActivity(mediaSearchIntent)
                true
            }.getOrDefault(false)
            if (started) {
                return ActionExecutionResult(
                    true,
                    if (isBengali) "$appName অ্যাপে '$searchQuery' খুঁজে চালু করা হচ্ছে।"
                    else "Searching and playing '$searchQuery' in $appName."
                )
            }
        }

        val launchIntent = pm.getLaunchIntentForPackage(pkg)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (launchIntent != null) {
            runCatching {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Jarvis Search", searchQuery))
            }
            context.startActivity(launchIntent)
            return ActionExecutionResult(
                true,
                if (isBengali) {
                    "$appName খোলা হয়েছে। অ্যাপটি সরাসরি বাইরে থেকে সার্চ সাপোর্ট না করলে '$searchQuery' ক্লিপবোর্ডে কপি করে দিয়েছি—সার্চ বক্সে পেস্ট করুন।"
                } else {
                    "Opened $appName. If it doesn't support external search intents, '$searchQuery' has been copied to your clipboard to paste in the search bar."
                }
            )
        }

        return ActionExecutionResult(
            false,
            if (isBengali) "$appName খোলা যায়নি।" else "Could not open $appName."
        )
    }

    private fun playStoreSearch(query: String, isBengali: Boolean): ActionExecutionResult {
        val marketIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("market://search?q=${Uri.encode(query)}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val webIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://play.google.com/store/search?q=${Uri.encode(query)}&c=apps")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(marketIntent)
            ActionExecutionResult(
                true,
                if (isBengali) "Play Store-এ '$query' খোঁজা হচ্ছে।" else "Searching Play Store for '$query'."
            )
        }.getOrElse {
            runCatching {
                context.startActivity(webIntent)
                ActionExecutionResult(
                    true,
                    if (isBengali) "Play Store-এ '$query' খোঁজা হচ্ছে।" else "Searching Play Store for '$query'."
                )
            }.getOrElse {
                ActionExecutionResult(
                    false,
                    if (isBengali) "Play Store খোলা যায়নি।" else "Could not open Play Store."
                )
            }
        }
    }

    private fun findLauncherAppMatch(appQuery: String): ResolveInfo? {
        val candidates = normalizeAppAliases(appQuery)
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val apps = pm.queryIntentActivities(mainIntent, 0)
        for (candidate in candidates) {
            val match = apps.firstOrNull { resolveInfo ->
                val label = resolveInfo.loadLabel(pm).toString().lowercase(Locale.ROOT)
                val pkg = resolveInfo.activityInfo.packageName.lowercase(Locale.ROOT)
                label.contains(candidate) || pkg.contains(candidate)
            }
            if (match != null) return match
        }
        return null
    }

    private fun normalizeAppAliases(raw: String): List<String> {
        val q = raw.trim().lowercase(Locale.ROOT)
        return when {
            q.contains("ইউটিউব") || q.contains("youtube") -> listOf("youtube")
            q.contains("হোয়াটসঅ্যাপ") || q.contains("হোয়াটসঅ্যাপ") || q.contains("whatsapp") -> listOf("whatsapp")
            q.contains("ফেসবুক") || q.contains("facebook") -> listOf("facebook", "katana", "lite")
            q.contains("মেসেঞ্জার") || q.contains("messenger") -> listOf("messenger", "orca")
            q.contains("ইনস্টাগ্রাম") || q.contains("instagram") -> listOf("instagram")
            q.contains("টেলিগ্রাম") || q.contains("telegram") -> listOf("telegram")
            q.contains("ইমো") || q.contains("imo") -> listOf("imo")
            q.contains("টিকটক") || q.contains("tiktok") -> listOf("tiktok", "musically")
            q.contains("স্পটিফাই") || q.contains("spotify") -> listOf("spotify")
            q.contains("গ্যালারি") || q.contains("gallery") -> listOf("gallery", "photos", "miui.gallery", "gallery3d", "album")
            q.contains("ফটো") || q.contains("photos") -> listOf("photos", "gallery", "miui.gallery", "gallery3d")
            q.contains("জিমেইল") || q.contains("ইমেইল") || q.contains("gmail") -> listOf("gmail")
            q.contains("প্লে স্টোর") || q.contains("play store") -> listOf("play store", "vending")
            q.contains("ক্যামেরা") || q.contains("camera") -> listOf("camera")
            q.contains("ম্যাপ") || q.contains("map") -> listOf("maps")
            q.contains("ক্রোম") || q.contains("ব্রাউজার") || q.contains("chrome") -> listOf("chrome", "browser")
            q.contains("সেটিংস") || q.contains("setting") -> listOf("settings")
            q.contains("ক্যালকুলেটর") || q.contains("calculator") -> listOf("calculator")
            q.contains("ঘড়ি") || q.contains("অ্যালার্ম") || q.contains("clock") -> listOf("clock", "deskclock")
            q.contains("ফাইল") || q.contains("file") -> listOf("files", "filemanager", "documentsui")
            q.contains("মেসেজ") || q.contains("এসএমএস") || q.contains("messages") -> listOf("messaging", "messages", "mms")
            q.contains("কন্টাক্ট") || q.contains("contact") -> listOf("contacts")
            q.contains("ফোন") || q.contains("কল") || q.contains("phone") -> listOf("dialer", "phone")
            else -> listOf(q)
        }
    }

    private fun setFlashlight(enable: Boolean, isBengali: Boolean): ActionExecutionResult {
        return runCatching {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                hasFlash && facing == CameraCharacteristics.LENS_FACING_BACK
            } ?: cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }

            if (cameraId == null) {
                return ActionExecutionResult(
                    false,
                    if (isBengali) "এই ডিভাইসে ফ্ল্যাশলাইট পাওয়া যায়নি।" else "No flashlight found on this device."
                )
            }
            cameraManager.setTorchMode(cameraId, enable)
            ActionExecutionResult(
                success = true,
                message = if (enable) {
                    if (isBengali) "ফ্ল্যাশলাইট অন করা হয়েছে।" else "Flashlight turned on."
                } else {
                    if (isBengali) "ফ্ল্যাশলাইট অফ করা হয়েছে।" else "Flashlight turned off."
                },
                flashlightState = enable
            )
        }.getOrElse { e ->
            ActionExecutionResult(
                false,
                if (isBengali) "ফ্ল্যাশলাইট চালু করা যায়নি: ${e.localizedMessage}" else "Flashlight error: ${e.localizedMessage}"
            )
        }
    }

    private fun setAlarm(param: String, isBengali: Boolean): ActionExecutionResult {
        val parts = param.trim().split(":")
        val hour = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 7
        val minute = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, "Jarvis Alarm")
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            ActionExecutionResult(
                true,
                if (isBengali) "অ্যালার্ম অ্যাপ খোলা হয়েছে ($hour:${minute.toString().padStart(2, '0')})।"
                else "Opened Alarm for $hour:${minute.toString().padStart(2, '0')}."
            )
        }.getOrElse {
            ActionExecutionResult(
                false,
                if (isBengali) "এই ডিভাইসে অ্যালার্ম অ্যাপ খোলা যায়নি।" else "Could not open Alarm app."
            )
        }
    }

    private fun setTimer(param: String, isBengali: Boolean): ActionExecutionResult {
        val seconds = param.trim().filter { it.isDigit() }.toIntOrNull()?.coerceAtLeast(5) ?: 60
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, "Jarvis Timer")
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            ActionExecutionResult(
                true,
                if (isBengali) "$seconds সেকেন্ডের টাইমার সেট করা হয়েছে।" else "Timer set for $seconds seconds."
            )
        }.getOrElse {
            ActionExecutionResult(
                false,
                if (isBengali) "টাইমার অ্যাপ খোলা যায়নি।" else "Could not open Timer app."
            )
        }
    }

    private fun addCalendarEvent(param: String, isBengali: Boolean): ActionExecutionResult {
        val parts = param.split("|", limit = 2)
        val title = parts.getOrNull(0)?.trim().orEmpty().ifEmpty { "Jarvis Reminder" }
        val desc = parts.getOrNull(1)?.trim().orEmpty()
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title)
            if (desc.isNotEmpty()) putExtra(CalendarContract.Events.DESCRIPTION, desc)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            ActionExecutionResult(
                true,
                if (isBengali) "'$title' ক্যালেন্ডার ইভেন্ট তৈরি করা হয়েছে।" else "Opened calendar event '$title'."
            )
        }.getOrElse {
            ActionExecutionResult(
                false,
                if (isBengali) "ক্যালেন্ডার অ্যাপ খোলা যায়নি।" else "Could not open Calendar."
            )
        }
    }

    private fun dialPhone(target: String, isBengali: Boolean): ActionExecutionResult {
        val normalizedInput = normalizeDigitsToAscii(target.trim())
        val cleanedDigits = extractDialableNumber(normalizedInput)
        val isLiteralPhoneNumber = cleanedDigits != null && (
            cleanedDigits.count { it.isDigit() } >= 7 ||
                (cleanedDigits.count { it.isDigit() } >= 3 && normalizedInput.none { it.isLetter() })
            )
        val contactMatch = if (isLiteralPhoneNumber && cleanedDigits != null) {
            cleanedDigits to target.trim()
        } else {
            lookupContactWithName(target.trim(), preferWhatsAppValid = false)
        }
        val resolvedNumber = contactMatch?.first
        val resolvedLabel = contactMatch?.second?.ifBlank { target.trim() } ?: target.trim()

        val uri = if (!resolvedNumber.isNullOrBlank()) {
            Uri.parse("tel:$resolvedNumber")
        } else {
            Uri.parse("tel:")
        }

        val intent = Intent(Intent.ACTION_DIAL, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            val msg = if (!resolvedNumber.isNullOrBlank()) {
                if (isBengali) "$resolvedLabel ($resolvedNumber) নম্বরে কল করার জন্য ডায়ালার খোলা হয়েছে।" else "Opened dialer for $resolvedLabel ($resolvedNumber)."
            } else {
                if (isBengali) "'$resolvedLabel' কন্টাক্টে না পাওয়ায় ফোন ডায়ালার খোলা হয়েছে।" else "Opened phone dialer ('$resolvedLabel' was not found in contacts)."
            }
            ActionExecutionResult(true, msg)
        }.getOrElse {
            ActionExecutionResult(
                false,
                if (isBengali) "ডায়ালার খোলা যায়নি।" else "Could not open phone dialer."
            )
        }
    }

    fun getSavedContactNamesSummary(queryHint: String = "", maxContacts: Int = 220): List<String> {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return emptyList()

        return runCatching {
            val names = LinkedHashSet<String>()
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME),
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val displayName = cursor.getString(0)?.trim().orEmpty()
                    if (displayName.isNotBlank()) {
                        names.add(displayName)
                    }
                }
            }
            val distinctList = names.toList()
            if (distinctList.size <= maxContacts) {
                distinctList
            } else if (queryHint.isNotBlank()) {
                val queryTokens = queryHint.trim().split(Regex("\\s+")).filter { it.length >= 2 }
                val prioritized = distinctList.sortedByDescending { name ->
                    var score = NotificationReplyStore.scoreRecipientMatch(name, queryHint)
                    for (t in queryTokens) {
                        score = maxOf(score, NotificationReplyStore.scoreRecipientMatch(name, t))
                    }
                    score
                }
                prioritized.take(maxContacts)
            } else {
                distinctList.take(maxContacts)
            }
        }.getOrDefault(emptyList())
    }

    fun resolveContactDisplayName(nameQuery: String): String? {
        return lookupContactWithName(nameQuery, preferWhatsAppValid = false)?.second
    }

    private fun lookupContactNumber(nameQuery: String, preferWhatsAppValid: Boolean = false): String? {
        return lookupContactWithName(nameQuery, preferWhatsAppValid = preferWhatsAppValid)?.first
    }

    private fun lookupContactWithName(
        nameQuery: String,
        preferWhatsAppValid: Boolean = false
    ): Pair<String, String>? {
        val cleanQuery = NotificationReplyStore.cleanRecipientQuery(nameQuery)
        if (cleanQuery.isBlank()) return null
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return null

        return runCatching {
            var bestFullMatch: Triple<String, String, Int>? = null
            var bestAnyMatch: Triple<String, String, Int>? = null

            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val displayName = cursor.getString(0)?.trim().orEmpty()
                    val rawNumber = cursor.getString(1)?.trim().orEmpty()
                    if (displayName.isBlank() || rawNumber.isBlank()) continue

                    val nameScore = NotificationReplyStore.scoreRecipientMatch(displayName, nameQuery)
                    if (nameScore <= 0) continue

                    val dialable = extractDialableNumber(rawNumber) ?: continue
                    val whatsAppReady = sanitizeWhatsAppNumber(rawNumber)
                    val isFullNumber = dialable.count { it.isDigit() } >= 7

                    if (whatsAppReady != null) {
                        val numberForUse = if (preferWhatsAppValid) whatsAppReady else dialable
                        val rankedScore = nameScore * 10 + 5
                        if (bestFullMatch == null || rankedScore > bestFullMatch!!.third) {
                            bestFullMatch = Triple(numberForUse, displayName, rankedScore)
                        }
                    }

                    val anyScore = nameScore * 10 + (if (isFullNumber) 4 else 0)
                    val fallbackNumber = if (preferWhatsAppValid) (whatsAppReady ?: dialable) else dialable
                    if (bestAnyMatch == null || anyScore > bestAnyMatch!!.third) {
                        bestAnyMatch = Triple(fallbackNumber, displayName, anyScore)
                    }
                }
            }
            val chosen = if (preferWhatsAppValid) {
                bestFullMatch ?: bestAnyMatch
            } else {
                bestFullMatch ?: bestAnyMatch
            }
            chosen?.let { it.first to it.second }
        }.getOrNull()
    }

    private fun composeSms(param: String, isBengali: Boolean): ActionExecutionResult {
        val parts = param.split("|", limit = 2)
        val rawRecipient = parts.getOrNull(0)?.trim().orEmpty()
        val body = parts.getOrNull(1)?.trim().orEmpty()

        if (body.isNotBlank() && rawRecipient.isNotBlank()) {
            val smsAutoReply = NotificationReplyStore.sendAutoReply(
                context = context,
                platformHint = "sms",
                recipientQuery = rawRecipient,
                replyText = body
            )
            if (smsAutoReply.sentAutomatically) {
                return ActionExecutionResult(
                    true,
                    if (isBengali) "${smsAutoReply.matchedSender}-কে সম্পূর্ণ SMS নিজে থেকেই পাঠানো হয়েছে।"
                    else "Automatically sent your full SMS to ${smsAutoReply.matchedSender}."
                )
            }
        }

        val normalizedInput = normalizeDigitsToAscii(rawRecipient)
        val literalNumber = extractDialableNumber(normalizedInput)
        val isLiteralPhoneNumber = literalNumber != null && (
            literalNumber.count { it.isDigit() } >= 7 ||
                (literalNumber.count { it.isDigit() } >= 3 && normalizedInput.none { it.isLetter() })
            )
        val contactMatch = if (isLiteralPhoneNumber && literalNumber != null) {
            literalNumber to rawRecipient
        } else {
            lookupContactWithName(rawRecipient, preferWhatsAppValid = false)
        }
        val resolvedNumber = contactMatch?.first.orEmpty()
        val resolvedLabel = contactMatch?.second?.takeIf { it.isNotBlank() } ?: rawRecipient

        // If no phone contact matched (or no carrier SMS notification was active) and an active
        // messaging notification exists for this exact recipient (e.g. Anu on Messenger/WhatsApp/RCS),
        // send directly via notification reply so Jarvis completes the send seamlessly.
        if (resolvedNumber.isBlank() && body.isNotBlank() && rawRecipient.isNotBlank()) {
            val anyChannelReply = NotificationReplyStore.sendAutoReply(
                context = context,
                platformHint = "",
                recipientQuery = rawRecipient,
                replyText = body
            )
            if (anyChannelReply.sentAutomatically) {
                return ActionExecutionResult(
                    true,
                    if (isBengali) {
                        "${anyChannelReply.matchedAppLabel}-এ ${anyChannelReply.matchedSender}-কে সম্পূর্ণ মেসেজটি নিজে থেকেই পাঠানো হয়েছে।"
                    } else {
                        "Sent your full message automatically to ${anyChannelReply.matchedSender} on ${anyChannelReply.matchedAppLabel}."
                    }
                )
            }
        }

        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$resolvedNumber")).apply {
            if (body.isNotEmpty()) {
                putExtra("sms_body", body)
                putExtra(Intent.EXTRA_TEXT, body)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            ActionExecutionResult(
                true,
                if (isBengali) {
                    when {
                        resolvedNumber.isNotBlank() && body.isNotBlank() ->
                            "$resolvedLabel ($resolvedNumber)-এর নম্বরে সম্পূর্ণ মেসেজটি বসিয়ে SMS অ্যাপ খুলে দিয়েছি—একবার Send চাপলেই চলে যাবে।"
                        resolvedNumber.isNotBlank() ->
                            "$resolvedLabel ($resolvedNumber)-এর জন্য SMS স্ক্রিন খোলা হয়েছে।"
                        else ->
                            "কন্টাক্টে '$rawRecipient'-এর নম্বর খুঁজে পাওয়া যায়নি; তাই SMS স্ক্রিন খুলে পুরো মেসেজটি বসিয়ে দিয়েছি।"
                    }
                } else {
                    if (resolvedNumber.isNotBlank()) {
                        "Opened SMS for $resolvedLabel ($resolvedNumber) with your full message pre-filled—tap Send once."
                    } else {
                        "Opened SMS composer with your full message ready—select $rawRecipient and tap Send."
                    }
                }
            )
        }.getOrElse {
            ActionExecutionResult(
                false,
                if (isBengali) "SMS অ্যাপ খোলা যায়নি।" else "Could not open SMS app."
            )
        }
    }

    private fun replyToNotification(
        param: String,
        isBengali: Boolean,
        userTitle: String = if (isBengali) "বস" else "Boss"
    ): ActionExecutionResult {
        val parts = param.split("|", limit = 3)
        val platform: String
        val sender: String
        val body: String
        when (parts.size) {
            3 -> {
                platform = parts[0].trim()
                sender = parts[1].trim()
                body = parts[2].trim()
            }
            2 -> {
                platform = ""
                sender = parts[0].trim()
                body = parts[1].trim()
            }
            else -> {
                platform = ""
                sender = ""
                body = param.trim()
            }
        }

        if (body.isBlank()) {
            return ActionExecutionResult(
                false,
                if (isBengali) "উত্তরে কী পাঠাতে হবে তা স্পষ্ট বুঝিনি, আবার বলুন $userTitle।"
                else "Please tell me what reply message you want to send, $userTitle."
            )
        }

        val autoReply = NotificationReplyStore.sendAutoReply(
            context = context,
            platformHint = platform,
            recipientQuery = sender,
            replyText = body
        )
        if (autoReply.sentAutomatically) {
            return ActionExecutionResult(
                true,
                if (isBengali) "${autoReply.matchedAppLabel}-এ ${autoReply.matchedSender}-কে আপনার উত্তর সরাসরি পাঠানো হয়েছে।"
                else "Reply sent automatically to ${autoReply.matchedSender} on ${autoReply.matchedAppLabel}."
            )
        }

        val lowerPlatform = platform.lowercase(Locale.ROOT)
        return when {
            lowerPlatform.contains("whatsapp") || lowerPlatform.contains("হোয়াটসঅ্যাপ") || lowerPlatform.contains("হোয়াটসঅ্যাপ") ->
                sendWhatsAppMessage("$sender|$body", isBengali)
            lowerPlatform.contains("messenger") || lowerPlatform.contains("মেসেঞ্জার") || lowerPlatform.contains("orca") ->
                sendMessengerMessage("$sender|$body", isBengali)
            lowerPlatform.contains("imo") || lowerPlatform.contains("ইমো") ->
                sendImoMessage("$sender|$body", isBengali)
            lowerPlatform.contains("sms") ->
                composeSms("$sender|$body", isBengali)
            !JarvisNotificationListenerService.isNotificationListenerEnabled(context) ->
                ActionExecutionResult(
                    false,
                    if (isBengali) {
                        "সরাসরি উত্তর পাঠাতে 'কল/SMS ও নোটিফিকেশন অনুমতি' চালু থাকা প্রয়োজন।"
                    } else {
                        "Please enable Notification Access so Jarvis can reply directly to incoming messages."
                    }
                )
            else ->
                ActionExecutionResult(
                    false,
                    if (isBengali) {
                        "এই মুহূর্তে নোটিফিকেশনে সক্রিয় চ্যাট রিপ্লাই পাওয়া যায়নি—নতুন চ্যাট হলে বলুন WhatsApp, imo নাকি Messenger খুলে দেব।"
                    } else {
                        "No active replyable notification was found right now. Let me know if you want to open WhatsApp, imo, or Messenger instead."
                    }
                )
        }
    }

    private fun sendWhatsAppMessage(param: String, isBengali: Boolean): ActionExecutionResult {
        val parts = param.split("|", limit = 2)
        val rawRecipient = parts.getOrNull(0)?.trim().orEmpty()
        val body = parts.getOrNull(1)?.trim().orEmpty()

        if (body.isNotBlank()) {
            val autoReply = NotificationReplyStore.sendAutoReply(
                context = context,
                platformHint = "whatsapp",
                recipientQuery = rawRecipient,
                replyText = body
            )
            if (autoReply.sentAutomatically) {
                return ActionExecutionResult(
                    true,
                    if (isBengali) {
                        "WhatsApp-এ ${autoReply.matchedSender}-কে মেসেজটি নিজে থেকেই পাঠানো হয়েছে।"
                    } else {
                        "Sent your WhatsApp message automatically to ${autoReply.matchedSender}."
                    }
                )
            }
        }

        val normalizedInput = normalizeDigitsToAscii(rawRecipient)
        val directWhatsApp = if (normalizedInput.none { it.isLetter() } ||
            normalizedInput.count { it.isDigit() } >= 7
        ) {
            sanitizeWhatsAppNumber(normalizedInput)
        } else null

        val contactMatch = if (directWhatsApp != null) {
            directWhatsApp to rawRecipient
        } else {
            lookupContactWithName(rawRecipient, preferWhatsAppValid = true)
        }
        val matchedRawNumber = contactMatch?.first.orEmpty()
        val resolvedLabel = contactMatch?.second?.takeIf { it.isNotBlank() } ?: rawRecipient
        val validWhatsAppNumber = directWhatsApp ?: sanitizeWhatsAppNumber(matchedRawNumber)

        val pm = context.packageManager
        val whatsAppPkg = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { pkg ->
            runCatching { pm.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)
        }

        if (validWhatsAppNumber != null) {
            val url = "https://wa.me/$validWhatsAppNumber?text=${Uri.encode(body)}"
            val directIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                if (whatsAppPkg != null) setPackage(whatsAppPkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val launched = runCatching {
                context.startActivity(directIntent)
                true
            }.getOrDefault(false)
            if (launched) {
                return ActionExecutionResult(
                    true,
                    if (isBengali) {
                        "নতুন চ্যাট হওয়ায় $resolvedLabel (+$validWhatsAppNumber)-এর WhatsApp খোলা হয়েছে এবং মেসেজ লেখা আছে—একবার Send বাটনে চাপলেই চলে যাবে।"
                    } else {
                        "Opened WhatsApp chat for $resolvedLabel (+$validWhatsAppNumber) with your message ready—tap Send once to complete."
                    }
                )
            }
        }

        val hadShortInvalidNumber = matchedRawNumber.isNotBlank() && validWhatsAppNumber == null

        if (whatsAppPkg != null && body.isNotBlank()) {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, body)
                setPackage(whatsAppPkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val launched = runCatching {
                context.startActivity(sendIntent)
                true
            }.getOrDefault(false)
            if (launched) {
                return ActionExecutionResult(
                    true,
                    if (isBengali) {
                        when {
                            hadShortInvalidNumber ->
                                "'$resolvedLabel'-এর সেভ করা নম্বর ($matchedRawNumber) WhatsApp-এর জন্য খুব ছোট/অসম্পূর্ণ; তাই WhatsApp খুলে মেসেজটি বসিয়ে দিয়েছি—সঠিক কন্টাক্ট বেছে নিয়ে Send চাপুন।"
                            resolvedLabel.isNotBlank() ->
                                "WhatsApp খোলা হয়েছে এবং '$body' মেসেজটি প্রস্তুত আছে—'$resolvedLabel' বেছে নিয়ে Send চাপুন।"
                            else ->
                                "WhatsApp খোলা হয়েছে এবং '$body' মেসেজটি প্রস্তুত আছে—কাকে পাঠাবেন নির্বাচন করে Send চাপুন।"
                        }
                    } else {
                        if (hadShortInvalidNumber) {
                            "Saved number ($matchedRawNumber) for $resolvedLabel is too short for WhatsApp direct lookup. Opened WhatsApp with your message ready—pick the contact and tap Send."
                        } else {
                            "Opened WhatsApp with '$body' ready—select the contact and tap Send."
                        }
                    }
                )
            }
        }

        val fallbackUrl = "https://wa.me/?text=${Uri.encode(body)}"
        val fallbackIntent = Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(fallbackIntent)
            ActionExecutionResult(
                true,
                if (isBengali) "WhatsApp-এ মেসেজ প্রস্তুত করা হয়েছে—পাঠাতে Send চাপুন।" else "Opened WhatsApp message composer—tap Send."
            )
        }.getOrElse {
            ActionExecutionResult(
                false,
                if (isBengali) "WhatsApp খোলা যায়নি।" else "Could not open WhatsApp."
            )
        }
    }

    private fun sendMessengerMessage(param: String, isBengali: Boolean): ActionExecutionResult {
        return sendSocialAppMessage(
            param = param,
            platformHint = "messenger",
            appDisplayName = "Messenger",
            candidatePackages = listOf("com.facebook.orca", "com.facebook.mlite"),
            aliasKey = "messenger",
            isBengali = isBengali
        )
    }

    private fun sendImoMessage(param: String, isBengali: Boolean): ActionExecutionResult {
        return sendSocialAppMessage(
            param = param,
            platformHint = "imo",
            appDisplayName = "imo",
            candidatePackages = listOf(
                "com.imo.android.imoim",
                "com.imo.android.imoimbeta",
                "com.imo.android.imoimhd"
            ),
            aliasKey = "imo",
            isBengali = isBengali
        )
    }

    private fun sendSocialAppMessage(
        param: String,
        platformHint: String,
        appDisplayName: String,
        candidatePackages: List<String>,
        aliasKey: String,
        isBengali: Boolean
    ): ActionExecutionResult {
        val parts = param.split("|", limit = 2)
        val rawRecipient = parts.getOrNull(0)?.trim().orEmpty()
        val body = parts.getOrNull(1)?.trim().orEmpty()

        if (body.isNotBlank()) {
            val autoReply = NotificationReplyStore.sendAutoReply(
                context = context,
                platformHint = platformHint,
                recipientQuery = rawRecipient,
                replyText = body
            )
            if (autoReply.sentAutomatically) {
                return ActionExecutionResult(
                    true,
                    if (isBengali) {
                        "$appDisplayName-এ ${autoReply.matchedSender}-কে মেসেজটি নিজে থেকেই পাঠানো হয়েছে।"
                    } else {
                        "Sent your $appDisplayName reply automatically to ${autoReply.matchedSender}."
                    }
                )
            }
        }

        val pm = context.packageManager
        val resolvedPkg = candidatePackages.firstOrNull { pkg ->
            runCatching { pm.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)
        } ?: findLauncherAppMatch(aliasKey)?.activityInfo?.packageName

        if (resolvedPkg == null) {
            return ActionExecutionResult(
                false,
                if (isBengali) "ফোনে $appDisplayName অ্যাপটি ইনস্টল করা নেই।"
                else "$appDisplayName is not installed on this device."
            )
        }

        if (body.isNotBlank()) {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, body)
                setPackage(resolvedPkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (pm.resolveActivity(sendIntent, 0) != null) {
                val started = runCatching {
                    context.startActivity(sendIntent)
                    true
                }.getOrDefault(false)
                if (started) {
                    return ActionExecutionResult(
                        true,
                        if (isBengali) {
                            val targetNote = if (rawRecipient.isNotBlank()) "'$rawRecipient' বেছে নিয়ে " else "কাকে পাঠাবেন নির্বাচন করে "
                            "$appDisplayName খোলা হয়েছে এবং '$body' মেসেজটি প্রস্তুত আছে—${targetNote}Send চাপুন।"
                        } else {
                            "Opened $appDisplayName with '$body' ready—select the recipient and tap Send."
                        }
                    )
                }
            }
        }

        val launchIntent = pm.getLaunchIntentForPackage(resolvedPkg)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (launchIntent != null) {
            if (body.isNotBlank()) {
                runCatching {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Jarvis Message", body))
                }
            }
            context.startActivity(launchIntent)
            ActionExecutionResult(
                true,
                if (isBengali) {
                    if (body.isNotBlank()) {
                        "$appDisplayName খোলা হয়েছে। মেসেজ '$body' ক্লিপবোর্ডে কপি আছে—চ্যাটে পেস্ট করে Send চাপুন।"
                    } else {
                        "$appDisplayName খোলা হয়েছে।"
                    }
                } else {
                    if (body.isNotBlank()) {
                        "Opened $appDisplayName with your message copied to clipboard—paste and tap Send."
                    } else {
                        "Opened $appDisplayName."
                    }
                }
            )
        } else {
            ActionExecutionResult(
                false,
                if (isBengali) "$appDisplayName খোলা যায়নি।" else "Could not open $appDisplayName."
            )
        }
    }

    private fun shareText(param: String, isBengali: Boolean): ActionExecutionResult {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            putExtra(Intent.EXTRA_TEXT, param)
            type = "text/plain"
        }
        val chooser = Intent.createChooser(sendIntent, "Share via Jarvis").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(chooser)
            ActionExecutionResult(
                true,
                if (isBengali) "শেয়ার মেনু খোলা হয়েছে।" else "Opened share sheet."
            )
        }.getOrElse {
            ActionExecutionResult(
                false,
                if (isBengali) "শেয়ার করা যায়নি।" else "Could not share text."
            )
        }
    }

    private fun copyToClipboard(text: String, isBengali: Boolean): ActionExecutionResult {
        return runCatching {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Jarvis Text", text))
            ActionExecutionResult(
                true,
                if (isBengali) "টেক্সটটি ক্লিপবোর্ডে কপি করা হয়েছে।" else "Copied text to clipboard."
            )
        }.getOrElse {
            ActionExecutionResult(
                false,
                if (isBengali) "কপি করা যায়নি।" else "Could not copy text."
            )
        }
    }

    private fun webSearch(query: String, isBengali: Boolean): ActionExecutionResult {
        val url = "https://www.google.com/search?q=${Uri.encode(query)}"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            ActionExecutionResult(
                true,
                if (isBengali) "'$query' লিখে ওয়েবে খোঁজা হচ্ছে।" else "Searching the web for '$query'."
            )
        }.getOrElse {
            ActionExecutionResult(
                false,
                if (isBengali) "ব্রাউজার খোলা যায়নি।" else "Could not open browser."
            )
        }
    }

    private fun youtubeSearch(query: String, isBengali: Boolean): ActionExecutionResult {
        val url = "https://www.youtube.com/results?search_query=${Uri.encode(query)}"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            ActionExecutionResult(
                true,
                if (isBengali) "YouTube-এ '$query' খোঁজা হচ্ছে।" else "Searching YouTube for '$query'."
            )
        }.getOrElse {
            ActionExecutionResult(
                false,
                if (isBengali) "YouTube খোলা যায়নি।" else "Could not open YouTube."
            )
        }
    }

    private fun openNavigation(destination: String, isBengali: Boolean): ActionExecutionResult {
        val uri = Uri.parse("geo:0,0?q=${Uri.encode(destination)}")
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            ActionExecutionResult(
                true,
                if (isBengali) "'$destination'-এর রাস্তা ম্যাপে খোলা হয়েছে।" else "Opened maps for '$destination'."
            )
        }.getOrElse {
            ActionExecutionResult(
                false,
                if (isBengali) "ম্যাপ অ্যাপ খোলা যায়নি।" else "Could not open Maps."
            )
        }
    }

    private fun openSettings(param: String, isBengali: Boolean): ActionExecutionResult {
        val lower = param.lowercase()
        val action = when {
            lower.contains("notif") -> Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
            lower.contains("bluetooth") -> Settings.ACTION_BLUETOOTH_SETTINGS
            lower.contains("display") -> Settings.ACTION_DISPLAY_SETTINGS
            lower.contains("sound") -> Settings.ACTION_SOUND_SETTINGS
            lower.contains("battery") -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            lower.contains("location") || lower.contains("gps") || lower.contains("লোকেশন") ->
                Settings.ACTION_LOCATION_SOURCE_SETTINGS
            lower.contains("wifi") || lower.contains("wi-fi") -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Settings.Panel.ACTION_WIFI
                } else {
                    Settings.ACTION_WIFI_SETTINGS
                }
            }
            else -> Settings.ACTION_SETTINGS
        }
        val intent = Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        return runCatching {
            context.startActivity(intent)
            ActionExecutionResult(
                true,
                if (isBengali) "সেটিংস খোলা হয়েছে।" else "Opened settings."
            )
        }.getOrElse {
            ActionExecutionResult(
                false,
                if (isBengali) "সেটিংস খোলা যায়নি।" else "Could not open settings."
            )
        }
    }

    private fun adjustVolume(
        direction: Int,
        isBengali: Boolean,
        userTitle: String = if (isBengali) "বস" else "Boss"
    ): ActionExecutionResult {
        return runCatching {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audioManager.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                direction,
                AudioManager.FLAG_SHOW_UI
            )
            val msg = when (direction) {
                AudioManager.ADJUST_RAISE -> if (isBengali) "$userTitle, ভলিউম বাড়ানো হয়েছে।" else "Turned volume up, $userTitle."
                AudioManager.ADJUST_LOWER -> if (isBengali) "$userTitle, ভলিউম কমানো হয়েছে।" else "Turned volume down, $userTitle."
                else -> if (isBengali) "$userTitle, মিডিয়া সাউন্ড মিউট করা হয়েছে।" else "Muted media volume, $userTitle."
            }
            ActionExecutionResult(true, msg)
        }.getOrElse {
            ActionExecutionResult(
                false,
                if (isBengali) "ভলিউম পরিবর্তন করা যায়নি।" else "Could not adjust volume."
            )
        }
    }

    private fun openCamera(
        param: String,
        isBengali: Boolean,
        userTitle: String = if (isBengali) "বস" else "Boss"
    ): ActionExecutionResult {
        val wantVideo = param.lowercase(Locale.ROOT).let {
            it.contains("video") || it.contains("ভিডিও")
        }
        val action = if (wantVideo) {
            MediaStore.INTENT_ACTION_VIDEO_CAMERA
        } else {
            MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA
        }
        val intent = Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        return runCatching {
            context.startActivity(intent)
            ActionExecutionResult(
                true,
                if (isBengali) {
                    if (wantVideo) "ভিডিও ক্যামেরা খোলা হয়েছে $userTitle।" else "ক্যামেরা খোলা হয়েছে $userTitle।"
                } else {
                    if (wantVideo) "Opened video camera, $userTitle." else "Opened camera, $userTitle."
                }
            )
        }.getOrElse {
            openInstalledApp("camera", isBengali)
        }
    }

    fun sendDiagnosticSelfTestNotification(type: EventType, isBengali: Boolean): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "jarvis_diagnostic_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Jarvis Listener Diagnostics",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            nm.createNotificationChannel(channel)
        }

        val title = when (type) {
            EventType.CALL -> if (isBengali) "রহিম ভাই (টেস্ট কল)" else "Alex (Test Missed Call)"
            EventType.SMS -> if (isBengali) "করিম (টেস্ট SMS)" else "Sam (Test SMS)"
            EventType.MESSAGE -> if (isBengali) "মায়া (টেস্ট মেসেজ)" else "Maya (Test Message)"
        }
        val text = when (type) {
            EventType.CALL -> if (isBengali) "১টি মিসড কল (ডায়াগনস্টিক টেস্ট)" else "1 missed call (diagnostic self-test)"
            EventType.SMS -> if (isBengali) "আসসালামু আলাইকুম, বাসায় ফিরে কল দিও।" else "Hey, let me know when you are free."
            EventType.MESSAGE -> if (isBengali) "আজ বিকেলে দেখা হচ্ছে তো?" else "Are we meeting this afternoon?"
        }

        val extras = android.os.Bundle().apply {
            putBoolean(JarvisNotificationListenerService.EXTRA_JARVIS_SELF_TEST, true)
            putString(JarvisNotificationListenerService.EXTRA_SELF_TEST_TYPE, type.name)
        }

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setContentTitle(title)
            .setContentText(text)
            .setExtras(extras)
            .setAutoCancel(true)
            .build()

        return runCatching {
            nm.notify((System.currentTimeMillis() % Int.MAX_VALUE).toInt(), notification)
            true
        }.getOrDefault(false)
    }

    companion object {
        internal fun normalizeDigitsToAscii(raw: String): String {
            val sb = StringBuilder(raw.length)
            for (ch in raw) {
                val mapped = when (ch) {
                    '০' -> '0'
                    '১' -> '1'
                    '২' -> '2'
                    '৩' -> '3'
                    '৪' -> '4'
                    '৫' -> '5'
                    '৬' -> '6'
                    '৭' -> '7'
                    '৮' -> '8'
                    '৯' -> '9'
                    else -> ch
                }
                sb.append(mapped)
            }
            return sb.toString()
        }

        internal fun extractDialableNumber(raw: String): String? {
            val ascii = normalizeDigitsToAscii(raw)
            val filtered = buildString {
                for (ch in ascii) {
                    if (ch.isDigit() || (ch == '+' && isEmpty())) {
                        append(ch)
                    }
                }
            }
            val digitCount = filtered.count { it.isDigit() }
            return if (digitCount >= 3) filtered else null
        }

        /**
         * Normalizes international & Bangladeshi phone numbers for WhatsApp `wa.me/<digits>` deep links.
         * Rejects short codes / extensions (< 8 digits, e.g. "6666") so WhatsApp never shows a "too short" error.
         */
        internal fun sanitizeWhatsAppNumber(raw: String): String? {
            val ascii = normalizeDigitsToAscii(raw)
            var digits = ascii.filter { it.isDigit() }
            if (digits.isEmpty()) return null

            if (digits.startsWith("00") && digits.length > 9) {
                digits = digits.drop(2)
            }
            // Bangladeshi mobile format: 01XXXXXXXXX (11 digits) -> 8801XXXXXXXXX
            if (digits.length == 11 && digits.startsWith("01")) {
                digits = "880" + digits.substring(1)
            } else if (digits.length == 10 && digits.startsWith("1")) {
                digits = "880$digits"
            }

            return if (digits.length in 8..15) digits else null
        }
    }
}
