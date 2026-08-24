package com.buct.schedule.model

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** 学期。startMonday 为第 1 周周一。 */
data class Term(
    val id: Long,
    val schoolName: String,
    val termName: String,
    val xnm: String,
    val xqm: String,
    val startMonday: LocalDate,
    val timeTable: TimeTable,
)

/** 一节的时间段。section 从 1 开始。 */
data class SectionTime(
    val section: Int,
    val start: LocalTime,
    val end: LocalTime,
)

data class TimeTable(
    val sections: List<SectionTime>,
) {
    fun sectionTime(section: Int): SectionTime? = sections.firstOrNull { it.section == section }

    fun rangeText(startSection: Int, endSection: Int): String {
        val start = sectionTime(startSection)?.start ?: return "第${startSection}-${endSection}节"
        val end = sectionTime(endSection)?.end ?: start
        return "${fmt.format(start)}-${fmt.format(end)}"
    }

    companion object {
        private val fmt: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}

/** 课程（一次导入中同 kkbm_id / 同名教师同地点合并）。 */
data class Course(
    val id: Long,
    val termId: Long,
    val importKey: String?,
    val name: String,
    val teacher: String,
    val place: String,
    val campus: String,
    val type: String,
    val credit: String,
    val color: String,
)

/** 一次排课：星期几 + 节次范围 + 哪些教学周。 */
data class ClassSession(
    val id: Long,
    val courseId: Long,
    val dayOfWeek: Int, // ISO 1=周一 .. 7=周日
    val startSection: Int,
    val endSection: Int,
    val weeks: Set<Int>,
)

/** 某周某天实际要上的课。 */
data class SessionOccurrence(
    val session: ClassSession,
    val course: Course,
)

data class DaySchedule(
    val date: LocalDate,
    val dayOfWeek: Int,
    val occurrences: List<SessionOccurrence>,
)

data class WeekSchedule(
    val term: Term,
    val weekIndex: Int,
    val days: List<DaySchedule>,
)

/** “当前 / 下一节”信息。 */
data class CurrentClassInfo(
    val now: LocalDateTime,
    val current: SessionOccurrence?,
    val currentEndsAt: LocalTime?,
    val next: SessionOccurrence?,
    val nextDate: LocalDate?,
    val nextStartsAt: LocalTime?,
    val minutesUntilNext: Long,
) {
    val inClass: Boolean get() = current != null
}

/** 排课冲突。 */
data class ScheduleConflict(
    val week: Int,
    val dayOfWeek: Int,
    val a: SessionOccurrence,
    val b: SessionOccurrence,
)
