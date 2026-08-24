package com.buct.schedule.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.buct.schedule.BuctApp
import com.buct.schedule.data.ScheduleRepository
import com.buct.schedule.data.SettingsRepository
import com.buct.schedule.model.ClassSession
import com.buct.schedule.model.Course
import com.buct.schedule.model.Term
import com.buct.schedule.schedule.ScheduleEngine
import com.buct.schedule.ui.CardStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** 把课表数据渲染成小组件快照，并刷新所有 Glance 小组件。 */
object WidgetUpdater {

    private val engine = ScheduleEngine()
    private val timeFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    private val monthDayFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("M/d")

    /** 小组件进程渲染时调用：优先实时读取 Room，读不到再用上次保存的快照。 */
    suspend fun currentSnapshot(context: Context): WidgetSnapshot = withContext(Dispatchers.IO) {
        val app = context.applicationContext as? BuctApp
        val repository = app?.container?.repository
        val settings = app?.container?.settings
        if (repository != null && settings != null) compute(repository, settings) else SnapshotStore.load(context)
    }

    /** App 数据变更后调用：保存快照并刷新桌面上的所有小组件。 */
    suspend fun update(
        context: Context,
        repository: ScheduleRepository,
        settings: SettingsRepository,
    ) = withContext(Dispatchers.IO) {
        val snapshot = compute(repository, settings)
        SnapshotStore.save(context, snapshot)
        TodayScheduleWidget().updateAll(context)
        WeekScheduleWidget().updateAll(context)
    }

    suspend fun compute(repository: ScheduleRepository, settings: SettingsRepository): WidgetSnapshot =
        withContext(Dispatchers.IO) {
            val bundle = repository.bundleForReminder()
            val now = LocalDateTime.now()
            if (bundle == null) {
                WidgetSnapshot()
            } else {
                val bgMode = settings.cardBgMode.first()
                val textMode = settings.cardTextMode.first()
                buildSnapshot(bundle.term, bundle.courses, bundle.sessions, now, bgMode, textMode)
            }
        }

    private fun buildSnapshot(
        term: Term,
        courses: Map<Long, Course>,
        sessions: List<ClassSession>,
        now: LocalDateTime,
        bgMode: String,
        textMode: String,
    ): WidgetSnapshot {
        val info = engine.currentOrNext(term, courses, sessions, now)
        val current = info.current
        val next = info.next

        val todayTitle: String
        val todayTime: String
        val todayName: String
        val todayPlace: String
        val todayHint: String

        if (current != null) {
            todayTitle = current.course.place.ifBlank { "正在上课" }
            todayTime = info.currentEndsAt?.format(timeFmt) ?: ""
            todayName = current.course.name
            todayPlace = current.course.place.ifBlank { "教室未排" }
            todayHint = "预计 $todayTime 下课"
        } else if (next != null) {
            todayTitle = next.course.place.ifBlank { "下一节" }
            todayTime = info.nextStartsAt?.format(timeFmt) ?: ""
            todayName = next.course.name
            todayPlace = next.course.place.ifBlank { "教室未排" }
            todayHint = if (info.minutesUntilNext > 0) {
                "${info.nextDate?.format(monthDayFmt) ?: ""} · 还有 ${info.minutesUntilNext} 分钟"
            } else {
                "即将开始"
            }
        } else {
            todayTitle = "今日无课"
            todayTime = ""
            todayName = "近期没有课程安排"
            todayPlace = now.toLocalDate().format(monthDayFmt)
            todayHint = ""
        }

        val days = (0..2).map { offset ->
            val date = LocalDate.now().plusDays(offset.toLong())
            val week = engine.weekIndexFor(date, term.startMonday)
            val occurrences = if (week >= 1) {
                engine.sessionsOn(courses, sessions, date.dayOfWeek.value, week)
            } else {
                emptyList()
            }
            val label = when (offset) {
                0 -> "今天 ${date.format(monthDayFmt)}"
                1 -> "明天 ${date.format(monthDayFmt)}"
                else -> "${DAY_LABELS[date.dayOfWeek.value - 1]} ${date.format(monthDayFmt)}"
            }
            DaySection(
                label = label,
                blocks = occurrences.map { occurrence ->
                    CourseBlock(
                        time = term.timeTable.rangeText(
                            occurrence.session.startSection,
                            occurrence.session.endSection,
                        ),
                        name = occurrence.course.name,
                        place = occurrence.course.place.ifBlank { "教室未排" },
                        bgColor = CardStyle.resolveBackground(bgMode, occurrence.course.color),
                        textColor = CardStyle.resolveTextHex(textMode, bgMode),
                    )
                },
            )
        }

        val currentWeek = engine.weekIndexFor(LocalDate.now(), term.startMonday)
        val weekTitle = "${term.termName} · " +
            if (currentWeek < 1) "开学前" else "第 $currentWeek 周"

        return WidgetSnapshot(
            todayTitle = todayTitle,
            todayTime = todayTime,
            todayName = todayName,
            todayPlace = todayPlace,
            todayHint = todayHint,
            weekTitle = weekTitle,
            bgColor = CardStyle.resolveBackground(bgMode, "#1B6EE8"),
            textColor = CardStyle.resolveTextHex(textMode, bgMode),
            days = days,
        )
    }

    private val DAY_LABELS = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
}
