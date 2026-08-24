package com.buct.schedule.reminder

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.buct.schedule.MainActivity
import com.buct.schedule.R

object NotificationHelper {

    const val CHANNEL_ID = "class_reminder"
    private const val NOTIFICATION_ID = 0xBBC1

    fun showClassReminder(
        context: Context,
        minutesBefore: Int,
        courseName: String,
        teacher: String,
        place: String,
        startText: String,
        endText: String,
    ) {
        runCatching {
            ensureChannel(context)
            val contentIntent = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val detail = buildString {
                append(startText).append('-').append(endText)
                if (place.isNotBlank()) append(" · ").append(place)
                if (teacher.isNotBlank()) append(" · ").append(teacher)
            }
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_class)
                .setContentTitle("上课提醒 · $minutesBefore 分钟后")
                .setContentText("$courseName  $detail")
                .setStyle(NotificationCompat.BigTextStyle().bigText("$courseName\n$detail"))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(contentIntent)
                .build()

            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "上课提醒",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "上课前提醒与流体云实时活动"
        }
        manager.createNotificationChannel(channel)
    }
}
