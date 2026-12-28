package com.pishkener.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.pishkener.app.MainActivity
import com.pishkener.app.PishkenerApplication
import com.pishkener.app.domain.pid.StandardPids
import com.pishkener.app.translation.TranslationManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class PishkenerObdService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private var notificationJob: Job? = null

    companion object {
        const val CHANNEL_ID = "pishkener_obd_stream"
        const val NOTIFICATION_ID = 1001

        fun startService(context: Context) {
            runCatching {
                val intent = Intent(context, PishkenerObdService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stopService(context: Context) {
            runCatching {
                val intent = Intent(context, PishkenerObdService::class.java)
                context.stopService(intent)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val initial = buildNotification(TranslationManager.t("notification.initial"))
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, initial, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            } else {
                startForeground(NOTIFICATION_ID, initial)
            }
        } catch (_: SecurityException) {
            stopSelf()
            return
        }

        val repository = (application as PishkenerApplication).repository
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // Throttle ongoing notification updates to 1 Hz so real-time polling never spams NotificationManager.
        notificationJob = serviceScope.launch {
            while (isActive) {
                val sensors = repository.liveSensors.value
                val health = repository.connectionHealth.value
                val rpm = sensors[StandardPids.RPM.pid]?.value?.toInt()
                val speed = sensors[StandardPids.SPEED.pid]?.value?.toInt()
                val ect = sensors[StandardPids.COOLANT_TEMP.pid]?.value?.toInt()
                val qps = health.queriesPerSecond

                val text = if (rpm != null && speed != null) {
                    val ectPart = ect?.let { " · ${it}°C" } ?: ""
                    val qpsPart = if (qps > 0f) " · ${String.format("%.0f", qps)} q/s" else ""
                    "$speed km/h · $rpm RPM$ectPart$qpsPart"
                } else if (health.isSocketConnected && !health.isEcuResponding) {
                    TranslationManager.t("notification.waiting_ecu")
                } else {
                    TranslationManager.t("notification.session_active")
                }
                runCatching { manager.notify(NOTIFICATION_ID, buildNotification(text)) }
                delay(1_000L)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY

    override fun onDestroy() {
        notificationJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(contentText: String): Notification {
        val launchIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(TranslationManager.t("notification.title"))
            .setContentText(contentText)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                TranslationManager.t("notification.channel_name"),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = TranslationManager.t("notification.channel_desc")
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }
}
