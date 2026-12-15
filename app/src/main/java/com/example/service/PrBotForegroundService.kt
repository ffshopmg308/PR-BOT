package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.domain.model.BotCommand

class PrBotForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> BotCoordinator.getOrNull()?.dispatchCommand(BotCommand.PAUSE)
            ACTION_STOP -> {
                BotCoordinator.getOrNull()?.dispatchCommand(BotCommand.STOP)
                clearAlertNotification(this)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_CONFIRM_HUMAN -> {
                BotCoordinator.getOrNull()?.confirmHumanAction(true)
                clearAlertNotification(this)
            }
            ACTION_CANCEL_HUMAN -> {
                BotCoordinator.getOrNull()?.confirmHumanAction(false)
                clearAlertNotification(this)
            }
        }

        ensureChannels()
        val title = intent?.getStringExtra(EXTRA_TITLE) ?: "PR Bot actif"
        val body = intent?.getStringExtra(EXTRA_BODY) ?: "Surveillance en direct · 0/50"
        startForeground(NOTIFICATION_ID, buildNotification(title, body))
        return START_STICKY
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
            }
            val alertChannel = NotificationChannel(
                ALERT_CHANNEL_ID,
                "Alertes & validations PR Bot",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerte immédiate lorsqu'une validation humaine, un doublon ou une pause survient."
            }
            nm.createNotificationChannel(channel)
            nm.createNotificationChannel(alertChannel)
        }
    }

    private fun buildNotification(title: String, body: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val pauseIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, PrBotForegroundService::class.java).setAction(ACTION_PAUSE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, PrBotForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .addAction(0, "Pause", pauseIntent)
            .addAction(0, "Arrêter", stopIntent)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "prbot_status_channel"
        const val ALERT_CHANNEL_ID = "prbot_alerts_channel"
        const val NOTIFICATION_ID = 4021
        const val ALERT_NOTIFICATION_ID = 4022
        const val ACTION_PAUSE = "com.example.ACTION_PAUSE"
        const val ACTION_STOP = "com.example.ACTION_STOP"
        const val ACTION_CONFIRM_HUMAN = "com.example.ACTION_CONFIRM_HUMAN"
        const val ACTION_CANCEL_HUMAN = "com.example.ACTION_CANCEL_HUMAN"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_BODY = "extra_body"

        fun startOrUpdate(context: Context, title: String, body: String) {
            val intent = Intent(context, PrBotForegroundService::class.java).apply {
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_BODY, body)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun showAlertNotification(
            context: Context,
            title: String,
            body: String,
            withConfirmActions: Boolean
        ) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val alertChannel = NotificationChannel(
                    ALERT_CHANNEL_ID,
                    "Alertes & validations PR Bot",
                    NotificationManager.IMPORTANCE_HIGH
                )
                nm.createNotificationChannel(alertChannel)
            }
            val openIntent = PendingIntent.getActivity(
                context,
                10,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val builder = NotificationCompat.Builder(context, ALERT_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(openIntent)

            if (withConfirmActions) {
                val confirmIntent = PendingIntent.getService(
                    context,
                    11,
                    Intent(context, PrBotForegroundService::class.java).setAction(ACTION_CONFIRM_HUMAN),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                val cancelIntent = PendingIntent.getService(
                    context,
                    12,
                    Intent(context, PrBotForegroundService::class.java).setAction(ACTION_CANCEL_HUMAN),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                builder.addAction(0, "Confirmer", confirmIntent)
                builder.addAction(0, "Pause / Annuler", cancelIntent)
            }

            nm.notify(ALERT_NOTIFICATION_ID, builder.build())
        }

        fun clearAlertNotification(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(ALERT_NOTIFICATION_ID)
        }

        fun stop(context: Context) {
            clearAlertNotification(context)
            context.stopService(Intent(context, PrBotForegroundService::class.java))
        }
    }
}
