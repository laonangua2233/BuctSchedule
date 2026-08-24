package com.buct.schedule.reminder

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.buct.schedule.MainActivity
import com.buct.schedule.R
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 原生 Android 16 Live Updates（推广式进行中通知）。
 * ColorOS 16 会自动以「流体云」形态呈现，老系统由调用方降级为普通通知。
 *
 * 生命周期严格按官方政策：
 *  课前提醒触发时 → 发布倒计时 Live Update（状态栏 chip 倒计时）
 *  上课开始     → 切换为 ProgressStyle“正在上课 · 已上 X 分钟”
 *  下课         → 立即撤销，不残留
 */
object FluidCloudNotifier {

    const val NOTIFICATION_ID = 0xF1C0

    private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun isSupported(): Boolean = Build.VERSION.SDK_INT >= 36

    fun showBeforeClass(
        context: Context,
        courseName: String,
        place: String,
        start: LocalDateTime,
        end: LocalDateTime,
        minutesBefore: Int,
    ) {
        if (!isSupported()) return
        runCatching {
            NotificationHelper.ensureChannel(context)
            val builder = NotificationCompat.Builder(context, NotificationHelper.CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_class)
                .setContentTitle("$courseName · $minutesBefore 分钟后上课")
                .setContentText(buildDetail(place, start, end))
                .setStyle(NotificationCompat.BigTextStyle().bigText(buildDetail(place, start, end)))
                .setOngoing(true)
                .setAutoCancel(false)
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setWhen(start.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setShowWhen(true)
                .setContentIntent(contentIntent(context))
                .setDeleteIntent(deleteIntent(context))
                .setRequestPromotedOngoing(true)

            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build())
        }
    }

    fun showInClass(
        context: Context,
        courseName: String,
        place: String,
        now: LocalDateTime,
        start: LocalDateTime,
        end: LocalDateTime,
    ) {
        if (!isSupported()) return
        runCatching {
            NotificationHelper.ensureChannel(context)
            val totalMinutes = Duration.between(start, end).toMinutes().coerceAtLeast(1).toInt()
            val elapsed = Duration.between(start, now).toMinutes()
                .coerceIn(0, totalMinutes.toLong()).toInt()

            val progressStyle = NotificationCompat.ProgressStyle()
                .setProgress(elapsed)
                .setProgressSegments(
                    listOf(
                        NotificationCompat.ProgressStyle.Segment(totalMinutes)
                            .setColor(Color.parseColor("#1B6EE8")),
                    ),
                )

            val builder = NotificationCompat.Builder(context, NotificationHelper.CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_class)
                .setContentTitle("正在上课 · $courseName")
                .setContentText("已上 $elapsed / $totalMinutes 分钟" + if (place.isNotBlank()) " · $place" else "")
                .setStyle(progressStyle)
                .setOngoing(true)
                .setAutoCancel(false)
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(contentIntent(context))
                .setDeleteIntent(deleteIntent(context))
                .setRequestPromotedOngoing(true)

            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build())
        }
    }

    fun dismiss(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
    }

    private fun buildDetail(place: String, start: LocalDateTime, end: LocalDateTime): String = buildString {
        append(start.format(TIME_FMT)).append('-').append(end.format(TIME_FMT))
        if (place.isNotBlank()) append(" · ").append(place)
    }

    private fun contentIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        1,
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun deleteIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        2,
        Intent(context, FluidCloudReceiver::class.java).apply {
            action = FluidCloudReceiver.ACTION_DISMISS
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
