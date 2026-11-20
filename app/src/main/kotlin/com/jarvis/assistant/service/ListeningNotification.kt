package com.jarvis.assistant.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.jarvis.assistant.MainActivity
import com.jarvis.assistant.R

object ListeningNotification {
    const val CHANNEL_ID = "jarvis_listening"
    const val ID = 1

    fun build(context: Context): Notification {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )

        val immutable = PendingIntent.FLAG_IMMUTABLE
        val openApp = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), immutable,
        )
        val stop = PendingIntent.getService(
            context, 1,
            Intent(context, ListeningService::class.java).setAction(ListeningService.ACTION_STOP),
            immutable,
        )

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(context.getString(R.string.notif_title))
            .setContentText(context.getString(R.string.notif_text))
            .setOngoing(true)
            .setContentIntent(openApp)
            .addAction(R.drawable.ic_stop, context.getString(R.string.notif_stop), stop)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }
}
