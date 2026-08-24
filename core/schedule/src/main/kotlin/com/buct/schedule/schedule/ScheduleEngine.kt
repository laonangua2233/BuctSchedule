package com.buct.schedule.schedule

import com.buct.schedule.model.ClassSession
import com.buct.schedule.model.Course
import com.buct.schedule.model.CurrentClassInfo
import com.buct.schedule.model.DaySchedule
import com.buct.schedule.model.ScheduleConflict
import com.buct.schedule.model.SessionOccurrence
import com.buct.schedule.model.Term
import com.buct.schedule.model.WeekSchedule
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** 一次即将/正在发生的上课事件。 */
data class UpcomingOccurrence(
    val occurrence: SessionOccurrence,
    val start: LocalDateTime,
    val end: LocalDateTime,
)

/**
 * 纯 Kotlin 周课表引擎，不依赖 Android / UI。
 * 小组件、流体云、系统通知后续都可复用这里的查询。
 */
class ScheduleEngine {

    /** 某个日期处于教学第几周（可能 <1，表示学期开始前）。负数日期必须向下取整，否则开学前一周会被误判成第 1 周。 */
    fun weekIndexFor(date: LocalDate, termStartMonday: LocalDate): Int {
        val days = ChronoUnit.DAYS.between(termStartMonday, date)
        return Math.floorDiv(days, 7L).toInt() + 1
    }

    /** 第 weekIndex 周的 7 个日期（周一到周日）。 */
    fun weekDates(termStartMonday: LocalDate, weekIndex: Int): List<LocalDate> =
        (0..6).map { offset ->
            termStartMonday.plusWeeks((weekIndex - 1).toLong()).plusDays(offset.toLong())
        }

    /** 某天（教学周 week）实际要上的课，按开始节次排序。 */
    fun sessionsOn(
        courses: Map<Long, Course>,
        sessions: List<ClassSession>,
        dayOfWeek: Int,
        week: Int,
    ): List<SessionOccurrence> = sessions
        .asSequence()
        .filter { it.dayOfWeek == dayOfWeek && week in it.weeks }
        .mapNotNull { s -> courses[s.courseId]?.let { SessionOccurrence(s, it) } }
        .sortedWith(compareBy({ it.session.startSection }, { it.session.endSection }, { it.course.name }))
        .toList()

    fun buildWeek(
        term: Term,
        courses: Map<Long, Course>,
        sessions: List<ClassSession>,
        weekIndex: Int,
    ): WeekSchedule {
        val dates = weekDates(term.startMonday, weekIndex)
        val days = dates.map { date ->
            val dow = date.dayOfWeek.value
            DaySchedule(date, dow, sessionsOn(courses, sessions, dow, weekIndex))
        }
        return WeekSchedule(term, weekIndex, days)
    }

    /** 从 now 起（含正在进行的课）按时间升序的所有上课事件，最多扫描 maxDays 天。 */
    fun upcomingOccurrences(
        term: Term,
        courses: Map<Long, Course>,
        sessions: List<ClassSession>,
        from: LocalDateTime,
        maxDays: Int = 21,
    ): List<UpcomingOccurrence> {
        val result = mutableListOf<UpcomingOccurrence>()
        for (offset in 0 until maxDays) {
            val date = from.toLocalDate().plusDays(offset.toLong())
            val week = weekIndexFor(date, term.startMonday)
            if (week < 1) continue
            for (occurrence in sessionsOn(courses, sessions, date.dayOfWeek.value, week)) {
                val startTime = term.timeTable.sectionTime(occurrence.session.startSection)?.start ?: continue
                val endTime = term.timeTable.sectionTime(occurrence.session.endSection)?.end ?: startTime
                val start = LocalDateTime.of(date, startTime)
                val end = LocalDateTime.of(date, endTime)
                if (!end.isBefore(from) && end != from) {
                    result += UpcomingOccurrence(occurrence, start, end)
                }
            }
        }
        return result.sortedBy { it.start }
    }

    /** “正在上 / 下一节”查询。 */
    fun currentOrNext(
        term: Term,
        courses: Map<Long, Course>,
        sessions: List<ClassSession>,
        now: LocalDateTime,
    ): CurrentClassInfo {
        val upcoming = upcomingOccurrences(term, courses, sessions, now)
        val current = upcoming.firstOrNull { !it.start.isAfter(now) && it.end.isAfter(now) }
        val next = upcoming.firstOrNull { it.start.isAfter(now) }
        val minutesUntilNext = next?.let {
            Duration.between(now, it.start).seconds.coerceAtLeast(0) / 60
        } ?: 0L
        return CurrentClassInfo(
            now = now,
            current = current?.occurrence,
            currentEndsAt = current?.end?.toLocalTime(),
            next = next?.occurrence,
            nextDate = next?.start?.toLocalDate(),
            nextStartsAt = next?.start?.toLocalTime(),
            minutesUntilNext = minutesUntilNext,
        )
    }

    /** 找出时间重叠的排课冲突（同一天、周次相交、节次相交）。 */
    fun findConflicts(
        courses: Map<Long, Course>,
        sessions: List<ClassSession>,
    ): List<ScheduleConflict> {
        val conflicts = mutableListOf<ScheduleConflict>()
        for (i in sessions.indices) {
            for (j in i + 1 until sessions.size) {
                val a = sessions[i]
                val b = sessions[j]
                if (a.dayOfWeek != b.dayOfWeek) continue
                val overlap = a.startSection <= b.endSection && b.startSection <= a.endSection
                if (!overlap) continue
                val commonWeeks = a.weeks.intersect(b.weeks)
                if (commonWeeks.isEmpty()) continue
                val courseA = courses[a.courseId] ?: continue
                val courseB = courses[b.courseId] ?: continue
                val occA = SessionOccurrence(a, courseA)
                val occB = SessionOccurrence(b, courseB)
                for (week in commonWeeks.sorted()) {
                    conflicts += ScheduleConflict(week, a.dayOfWeek, occA, occB)
                }
            }
        }
        return conflicts
    }
}
