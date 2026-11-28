package com.example.actions

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.local.EventType
import com.example.service.JarvisNotificationListenerService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class DeviceActionType {
    NONE,
    OPEN_APP,
    FLASHLIGHT_ON,
    FLASHLIGHT_OFF,
    SET_ALARM,
    SET_TIMER,
    ADD_CALENDAR_EVENT,
    DIAL_CALL,
    COMPOSE_SMS,
    SEND_WHATSAPP_MESSAGE,
    SHARE_TEXT,
    COPY_TO_CLIPBOARD,
    WEB_SEARCH,
    YOUTUBE_SEARCH,
    OPEN_NAVIGATION,
    OPEN_SETTINGS,
    BATTERY_STATUS,
    DEVICE_TIME_DATE
}

data class ActionExecutionResult(
    val success: Boolean,
    val message: String,
    val flashlightState: Boolean? = null
)

class DeviceActionExecutor(private val context: Context) {

    fun execute(actionType: DeviceActionType, param: String, isBengali: Boolean): ActionExecutionResult {
        return when (actionType) {
            DeviceActionType.NONE -> ActionExecutionResult(true, "")
            DeviceActionType.OPEN_APP -> openInstalledApp(param, isBengali)
            DeviceActionType.FLASHLIGHT_ON -> setFlashlight(true, isBengali)
            DeviceActionType.FLASHLIGHT_OFF -> setFlashlight(false, isBengali)
            DeviceActionType.SET_ALARM -> setAlarm(param, isBengali)
            DeviceActionType.SET_TIMER -> setTimer(param, isBengali)
            DeviceActionType.ADD_CALENDAR_EVENT -> addCalendarEvent(param, isBengali)
            DeviceActionType.DIAL_CALL -> dialPhone(param, isBengali)
            DeviceActionType.COMPOSE_SMS -> composeSms(param, isBengali)
            DeviceActionType.SEND_WHATSAPP_MESSAGE -> sendWhatsAppMessage(param, isBengali)
            DeviceActionType.SHARE_TEXT -> shareText(param, isBengali)
            DeviceActionType.COPY_TO_CLIPBOARD -> copyToClipboard(param, isBengali)
            DeviceActionType.WEB_SEARCH -> webSearch(param, isBengali)
            DeviceActionType.YOUTUBE_SEARCH -> youtubeSearch(param, isBengali)
            DeviceActionType.OPEN_NAVIGATION -> openNavigation(param, isBengali)
            DeviceActionType.OPEN_SETTINGS -> openSettings(param, isBengali)
            DeviceActionType.BATTERY_STATUS -> readBatteryStatus(isBengali)
            DeviceActionType.DEVICE_TIME_DATE -> readDateTime(isBengali)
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
        val dateFmt = SimpleDateFormat("EEEE, dd MMMM yyyy", if (isBengali) Locale("bn", "BD") else Locale.US)
        val msg = if (isBengali) {
            "এখন সময় ${timeFmt.format(now)}, আর আজ ${dateFmt.format(now)}।"
        } else {
            "It is ${timeFmt.format(now)} on ${dateFmt.format(now)}."
        }
        return ActionExecutionResult(true, msg)
    }

    private fun openInstalledApp(appQuery: String, isBengali: Boolean): ActionExecutionResult {
        val normalized = normalizeAppAlias(appQuery)
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val apps = pm.queryIntentActivities(mainIntent, 0)
        val match = apps.firstOrNull { resolveInfo ->
            val label = resolveInfo.loadLabel(pm).toString().lowercase()
            val pkg = resolveInfo.activityInfo.packageName.lowercase()
            label.contains(normalized) || pkg.contains(normalized)
        }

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

    private fun normalizeAppAlias(raw: String): String {
        val q = raw.trim().lowercase()
        return when {
            q.contains("ইউটিউব") || q.contains("youtube") -> "youtube"
            q.contains("হোয়াটসঅ্যাপ") || q.contains("হোয়াটসঅ্যাপ") || q.contains("whatsapp") -> "whatsapp"
            q.contains("ফেসবুক") || q.contains("facebook") -> "facebook"
            q.contains("মেসেঞ্জার") || q.contains("messenger") -> "orca"
            q.contains("ইনস্টাগ্রাম") || q.contains("instagram") -> "instagram"
            q.contains("টিকটক") || q.contains("tiktok") -> "tiktok"
            q.contains("গ্যালারি") || q.contains("ফটো") || q.contains("gallery") || q.contains("photos") -> "photos"
            q.contains("জিমেইল") || q.contains("ইমেইল") || q.contains("gmail") -> "gmail"
            q.contains("প্লে স্টোর") || q.contains("play store") -> "vending"
            q.contains("ক্যামেরা") || q.contains("camera") -> "camera"
            q.contains("ম্যাপ") || q.contains("map") -> "maps"
            q.contains("ক্রোম") || q.contains("ব্রাউজার") || q.contains("chrome") -> "chrome"
            q.contains("সেটিংস") || q.contains("setting") -> "settings"
            q.contains("ক্যালকুলেটর") || q.contains("calculator") -> "calculator"
            q.contains("ঘড়ি") || q.contains("অ্যালার্ম") || q.contains("clock") -> "clock"
            q.contains("মেসেজ") || q.contains("এসএমএস") || q.contains("messages") -> "messaging"
            q.contains("ফোন") || q.contains("কল") || q.contains("phone") -> "dialer"
            else -> q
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
        val cleanedDigits = target.filter { it.isDigit() || it == '+' }
        val resolvedNumber = if (cleanedDigits.length >= 3) {
            cleanedDigits
        } else {
            lookupContactNumber(target.trim())
        }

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
                if (isBengali) "$target নম্বরে কল করার জন্য ডায়ালার খোলা হয়েছে।" else "Opened dialer for $target."
            } else {
                if (isBengali) "ফোন ডায়ালার খোলা হয়েছে (নম্বর বাছাই করুন)।" else "Opened phone dialer."
            }
            ActionExecutionResult(true, msg)
        }.getOrElse {
            ActionExecutionResult(
                false,
                if (isBengali) "ডায়ালার খোলা যায়নি।" else "Could not open phone dialer."
            )
        }
    }

    private fun lookupContactNumber(nameQuery: String): String? {
        if (nameQuery.isBlank()) return null
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return null

        return runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$nameQuery%"),
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(1) else null
            }
        }.getOrNull()
    }

    private fun composeSms(param: String, isBengali: Boolean): ActionExecutionResult {
        val parts = param.split("|", limit = 2)
        val rawRecipient = parts.getOrNull(0)?.trim().orEmpty()
        val body = parts.getOrNull(1)?.trim().orEmpty()
        val digits = rawRecipient.filter { it.isDigit() || it == '+' }
        val resolved = if (digits.length >= 3) digits else lookupContactNumber(rawRecipient).orEmpty()

        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$resolved")).apply {
            if (body.isNotEmpty()) putExtra("sms_body", body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            ActionExecutionResult(
                true,
                if (isBengali) "SMS লেখার স্ক্রিন খোলা হয়েছে।" else "Opened SMS composer."
            )
        }.getOrElse {
            ActionExecutionResult(
                false,
                if (isBengali) "SMS অ্যাপ খোলা যায়নি।" else "Could not open SMS app."
            )
        }
    }

    private fun sendWhatsAppMessage(param: String, isBengali: Boolean): ActionExecutionResult {
        val parts = param.split("|", limit = 2)
        val rawRecipient = parts.getOrNull(0)?.trim().orEmpty()
        val body = parts.getOrNull(1)?.trim().orEmpty()
        val digits = rawRecipient.filter { it.isDigit() || it == '+' }
        val resolved = if (digits.length >= 6) digits else lookupContactNumber(rawRecipient).orEmpty()

        val url = if (resolved.isNotBlank()) {
            "https://wa.me/${resolved.removePrefix("+")}?text=${Uri.encode(body)}"
        } else {
            "https://wa.me/?text=${Uri.encode(body)}"
        }

        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            ActionExecutionResult(
                true,
                if (isBengali) "WhatsApp-এ মেসেজ প্রস্তুত করা হয়েছে।" else "Opened WhatsApp message composer."
            )
        }.getOrElse {
            ActionExecutionResult(
                false,
                if (isBengali) "WhatsApp খোলা যায়নি।" else "Could not open WhatsApp."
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
}
