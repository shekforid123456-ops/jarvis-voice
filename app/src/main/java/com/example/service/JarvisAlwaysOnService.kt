package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.ui.AssistantStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

private const val TAG = "JarvisAlwaysOnService"
private const val CHANNEL_ID = "jarvis_always_on_channel"
private const val NOTIFICATION_ID = 4102
private const val ACTION_STOP_ALWAYS_ON = "com.example.jarvisassistant.ACTION_STOP_ALWAYS_ON"

class JarvisAlwaysOnService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var statusJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_ALWAYS_ON) {
            val coordinator = JarvisCoordinator.getInstance(applicationContext)
            coordinator.setAlwaysOnBackground(false)
            coordinator.onAlwaysOnServiceRunning(false)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            Log.w(TAG, "Cannot start microphone foreground service without RECORD_AUDIO permission.")
            stopSelf()
            return START_NOT_STICKY
        }

        val coordinator = JarvisCoordinator.getInstance(applicationContext)
        val uiState = coordinator.uiState.value
        val isBn = uiState.preferences.languageCode.startsWith("bn")
        val initialNotif = buildNotification(isBn = isBn, status = uiState.assistantStatus)

        try {
            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, initialNotif, fgsType)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to promote JarvisAlwaysOnService to foreground", e)
            stopSelf()
            return START_NOT_STICKY
        }

        coordinator.onAlwaysOnServiceRunning(true)

        if (statusJob == null) {
            statusJob = serviceScope.launch {
                coordinator.uiState.collect { state ->
                    val notifManager = getSystemService(NotificationManager::class.java)
                    notifManager?.notify(
                        NOTIFICATION_ID,
                        buildNotification(
                            isBn = state.preferences.languageCode.startsWith("bn"),
                            status = state.assistantStatus
                        )
                    )
                }
            }
        }

        return START_STICKY
    }

    override fun onDestroy() {
        statusJob?.cancel()
        serviceScope.cancel()
        JarvisCoordinator.getInstance(applicationContext).onAlwaysOnServiceRunning(false)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Jarvis Lock-Screen Voice",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Keeps Jarvis listening for the wake word even when the phone is locked."
                    setShowBadge(false)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(isBn: Boolean, status: AssistantStatus): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, JarvisAlwaysOnService::class.java).apply {
            action = ACTION_STOP_ALWAYS_ON
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prefs = JarvisCoordinator.getInstance(applicationContext).uiState.value.preferences
        val botName = prefs.effectiveAssistantName(isBn)
        val title = if (isBn) "$botName লক-স্ক্রিনে সক্রিয়" else "$botName Lock-Screen Active"
        val body = when (status) {
            AssistantStatus.LISTENING -> if (isBn) "শুনছি… আপনার কথা বলুন" else "Listening for your command…"
            AssistantStatus.THINKING -> if (isBn) "$botName ভাবছে…" else "$botName is thinking…"
            AssistantStatus.SPEAKING -> if (isBn) "$botName উত্তর দিচ্ছে…" else "$botName is speaking…"
            else -> if (isBn) "ফোন লক থাকলেও \"$botName\" বললেই উত্তর দেবে।" else "Say \"$botName\" anytime, even when locked."
        }
        val stopLabel = if (isBn) "বন্ধ করুন" else "Stop"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openPending)
            .addAction(0, stopLabel, stopPending)
            .build()
    }

    companion object {
        fun start(context: Context) {
            val hasMic = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasMic) return
            val intent = Intent(context, JarvisAlwaysOnService::class.java)
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }.onFailure { e ->
                Log.w(TAG, "Could not start JarvisAlwaysOnService", e)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, JarvisAlwaysOnService::class.java)
            runCatching { context.stopService(intent) }
        }
    }
}
