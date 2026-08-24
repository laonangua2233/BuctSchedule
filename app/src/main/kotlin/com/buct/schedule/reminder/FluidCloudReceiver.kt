package com.buct.schedule.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.LocalDateTime
import java.time.ZoneId

/** 流体云生命周期闹钟：开始上课 → 每分钟刷新进度 → 下课撤销。 */
class FluidCloudReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val course = intent.getStringExtra(EXTRA_COURSE).orEmpty()
        val place = intent.getStringExtra(EXTRA_PLACE).orEmpty()
        val start = intent.getStringExtra(EXTRA_START_ISO)?.let { parseOrNull(it) }
        val end = intent.getStringExtra(EXTRA_END_ISO)?.let { parseOrNull(it) }
        val now = LocalDateTime.now()

        when (action) {
            ACTION_START -> {
                if (start != null && end != null && course.isNotBlank()) {
                    FluidCloudNotifier.showInClass(context, course, place, now, start, end)
                }
                if (end != null && now.isBefore(end)) scheduleTick(context, intent)
            }

            ACTION_TICK -> {
                if (start != null && end != null && course.isNotBlank()) {
                    if (now.isBefore(end)) {
                        FluidCloudNotifier.showInClass(context, course, place, now, start, end)
                        scheduleTick(context, intent)
                    } else {
                        FluidCloudNotifier.dismiss(context)
                    }
                }
            }

            ACTION_END, ACTION_DISMISS -> FluidCloudNotifier.dismiss(context)
        }
    }

    private fun scheduleTick(context: Context, source: Intent) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val tick = Intent(context, FluidCloudReceiver::class.java).apply {
            action = ACTION_TICK
            putExtra(EXTRA_COURSE, source.getStringExtra(EXTRA_COURSE).orEmpty())
            putExtra(EXTRA_PLACE, source.getStringExtra(EXTRA_PLACE).orEmpty())
            putExtra(EXTRA_START_ISO, source.getStringExtra(EXTRA_START_ISO).orEmpty())
            putExtra(EXTRA_END_ISO, source.getStringExtra(EXTRA_END_ISO).orEmpty())
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_TICK,
            tick,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val at = LocalDateTime.now().plusMinutes(1).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        runCatching {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pendingIntent)
        }.onFailure {
            alarmManager.set(AlarmManager.RTC_WAKEUP, at, pendingIntent)
        }
    }

    private fun parseOrNull(text: String): LocalDateTime? =
        runCatching { LocalDateTime.parse(text) }.getOrNull()

    companion object {
        const val ACTION_START = "buct.fluid.START"
        const val ACTION_TICK = "buct.fluid.TICK"
        const val ACTION_END = "buct.fluid.END"
        const val ACTION_DISMISS = "buct.fluid.DISMISS"

        const val REQUEST_START = 0xB001
        const val REQUEST_END = 0xB002
        const val REQUEST_TICK = 0xB003

        const val EXTRA_COURSE = "extra_course"
        const val EXTRA_PLACE = "extra_place"
        const val EXTRA_START_ISO = "extra_start_iso"
        const val EXTRA_END_ISO = "extra_end_iso"
    }
}
