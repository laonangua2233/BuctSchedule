package com.buct.schedule.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.buct.schedule.data.ScheduleRepository
import com.buct.schedule.data.SettingsRepository
import com.buct.schedule.schedule.ScheduleEngine
import com.buct.schedule.schedule.UpcomingOccurrence
import com.buct.schedule.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 系统通知版上课提醒。
 *
 * 关键设计：
 *  - 只用一次性 AlarmManager（setExactAndAllowWhileIdle），不用 setRepeating，
 *    每次触发/每次数据变更都会重新从数据库计算“下一节真正要上的课”；
 *  - 触发时以数据库当前数据重新核对：课程已被删除、调周或时间已过，就静默跳过，
 *    绝不按旧数据补发“幽灵通知”；
 *  - 周次过滤由 [ScheduleEngine] 严格按课程 weeks 集合执行（单双周、1-8,10-16 等）。
 */
class ReminderScheduler(
    private val context: Context,
    private val repository: ScheduleRepository,
    private val settings: SettingsRepository,
) {
    private val engine = ScheduleEngine()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 数据变更 / 开机 / 应用打开时调用：取消旧闹钟并按当前课表重排。 */
    fun reschedule(onDone: () -> Unit = {}) {
        scope.launch {
            try {
                performReschedule(immediateNotify = true)
            } finally {
                withContext(Dispatchers.Main) { onDone() }
            }
        }
    }

    /** 闹钟触发：先核对数据库，确认这一刻真有课才通知，然后排下一次。 */
    fun onAlarmFired(intent: Intent, onDone: () -> Unit = {}) {
        scope.launch {
            try {
                val storedCourse = intent.getStringExtra(EXTRA_COURSE).orEmpty()
                val storedDate = intent.getStringExtra(EXTRA_DATE).orEmpty()
                val storedStart = intent.getStringExtra(EXTRA_START).orEmpty()
                val minutes = intent.getIntExtra(EXTRA_MINUTES, 15)

                val verified = verifyOccurrence(storedCourse, storedDate, storedStart, minutes)
                if (verified != null) {
                    NotificationHelper.showClassReminder(
                        context,
                        minutes,
                        verified.occurrence.course.name,
                        verified.occurrence.course.teacher,
                        verified.occurrence.course.place,
                        verified.start.format(TIME_FORMAT),
                        verified.end.format(TIME_FORMAT),
                    )
                    // Android 16 原生 Live Updates：ColorOS 16 呈现为流体云倒计时。
                    FluidCloudNotifier.showBeforeClass(
                        context,
                        verified.occurrence.course.name,
                        verified.occurrence.course.place,
                        verified.start,
                        verified.end,
                        minutes,
                    )
                }
                // 已响过的这一节不再补发；继续排“下一节”的闹钟。
                performReschedule(immediateNotify = false)
                // 提醒后立即刷新桌面小组件（“下一节”卡片内容变了）。
                WidgetUpdater.update(context, repository, settings)
            } finally {
                withContext(Dispatchers.Main) { onDone() }
            }
        }
    }

    private suspend fun performReschedule(immediateNotify: Boolean) {
        cancelAlarm()

        if (!settings.reminderEnabled.first()) return
        val minutes = settings.reminderMinutes.first()
        val fluidCloudEnabled = FluidCloudNotifier.isSupported() && settings.fluidCloudEnabled.first()
        val bundle = repository.bundleForReminder() ?: return

        val now = LocalDateTime.now()
        val upcoming = engine.upcomingOccurrences(bundle.term, bundle.courses, bundle.sessions, now)

        for (target in upcoming) {
            if (!target.start.isAfter(now)) continue // 正在上/已上完的课不提醒
            val fireAt = target.start.minusMinutes(minutes.toLong())

            if (fireAt.isAfter(now)) {
                scheduleAlarm(fireAt, target, minutes, fluidCloudEnabled)
                return
            }

            // 已进入课前提醒窗口：
            //  - 普通重排（数据变更/打开应用）：立即补发一次，然后继续找下一节；
            //  - 闹钟刚响过：跳过，避免同一节课重复弹两条。
            if (immediateNotify) {
                notifyNow(target, minutes)
            }
        }
    }

    /** 闹钟触发时按当前数据库数据核对：课程仍存在、日期/开始时间一致才有效。 */
    private suspend fun verifyOccurrence(
        courseName: String,
        dateText: String,
        startText: String,
        minutes: Int,
    ): UpcomingOccurrence? {
        if (courseName.isBlank()) return null
        val bundle = repository.bundleForReminder() ?: return null

        val now = LocalDateTime.now()
        // 从 now-2 分钟开始扫描今天与明天，找到“与闹钟记录一致且尚未开始太久”的上课事件。
        val candidates = engine.upcomingOccurrences(
            bundle.term, bundle.courses, bundle.sessions, now.minusMinutes(2), maxDays = 2,
        )
        return candidates.firstOrNull { candidate ->
            val sameCourse = candidate.occurrence.course.name == courseName
            val sameStart = candidate.start.format(TIME_FORMAT) == startText
            val sameDate = dateText.isBlank() || candidate.start.toLocalDate().toString() == dateText
            val notTooLate = candidate.start.isAfter(now.minusMinutes(10))
            sameCourse && sameStart && sameDate && notTooLate
        }
    }

    private fun notifyNow(target: UpcomingOccurrence, minutes: Int) {
        NotificationHelper.showClassReminder(
            context,
            minutes,
            target.occurrence.course.name,
            target.occurrence.course.teacher,
            target.occurrence.course.place,
            target.start.format(TIME_FORMAT),
            target.end.format(TIME_FORMAT),
        )
    }

    private fun scheduleAlarm(
        fireAt: LocalDateTime,
        target: UpcomingOccurrence,
        minutes: Int,
        fluidCloudEnabled: Boolean,
    ) {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_COURSE, target.occurrence.course.name)
            putExtra(EXTRA_TEACHER, target.occurrence.course.teacher)
            putExtra(EXTRA_PLACE, target.occurrence.course.place)
            putExtra(EXTRA_DATE, target.start.toLocalDate().toString())
            putExtra(EXTRA_START, target.start.format(TIME_FORMAT))
            putExtra(EXTRA_END, target.end.format(TIME_FORMAT))
            putExtra(EXTRA_MINUTES, minutes)
        }
        val pendingIntent = alarmIntent(intent)
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val triggerAtMillis = fireAt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

        runCatching {
            val canExact = Build.VERSION.SDK_INT < 31 || alarmManager.canScheduleExactAlarms()
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            }
        }.onFailure {
            // 最差情况降级为普通 set。
            alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
        }

        if (fluidCloudEnabled) {
            scheduleFluidBoundaries(target)
        }
    }

    private fun scheduleFluidBoundaries(target: UpcomingOccurrence) {
        val course = target.occurrence.course
        scheduleFluid(
            FluidCloudReceiver.ACTION_START, FluidCloudReceiver.REQUEST_START, target.start,
            course.name, course.place, target.start, target.end,
        )
        scheduleFluid(
            FluidCloudReceiver.ACTION_END, FluidCloudReceiver.REQUEST_END, target.end,
            course.name, course.place, target.start, target.end,
        )
    }

    private fun scheduleFluid(
        action: String,
        requestCode: Int,
        at: LocalDateTime,
        courseName: String,
        place: String,
        start: LocalDateTime,
        end: LocalDateTime,
    ) {
        val intent = Intent(context, FluidCloudReceiver::class.java).apply {
            this.action = action
            putExtra(FluidCloudReceiver.EXTRA_COURSE, courseName)
            putExtra(FluidCloudReceiver.EXTRA_PLACE, place)
            putExtra(FluidCloudReceiver.EXTRA_START_ISO, start.toString())
            putExtra(FluidCloudReceiver.EXTRA_END_ISO, end.toString())
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val triggerAtMillis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        runCatching {
            val canExact = Build.VERSION.SDK_INT < 31 || alarmManager.canScheduleExactAlarms()
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            }
        }.onFailure {
            alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
        }
    }

    private fun cancelAlarm() {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        alarmManager.cancel(alarmIntent(Intent(context, ReminderReceiver::class.java)))
        listOf(FluidCloudReceiver.REQUEST_START, FluidCloudReceiver.REQUEST_END, FluidCloudReceiver.REQUEST_TICK)
            .forEach { code ->
                alarmManager.cancel(
                    PendingIntent.getBroadcast(
                        context,
                        code,
                        Intent(context, FluidCloudReceiver::class.java),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
            }
        FluidCloudNotifier.dismiss(context)
    }

    private fun alarmIntent(intent: Intent): PendingIntent = PendingIntent.getBroadcast(
        context,
        ALARM_REQUEST_CODE,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        private const val ALARM_REQUEST_CODE = 0xB000
        private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

        const val EXTRA_COURSE = "extra_course"
        const val EXTRA_TEACHER = "extra_teacher"
        const val EXTRA_PLACE = "extra_place"
        const val EXTRA_DATE = "extra_date"
        const val EXTRA_START = "extra_start"
        const val EXTRA_END = "extra_end"
        const val EXTRA_MINUTES = "extra_minutes"
    }
}
