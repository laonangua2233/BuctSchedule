package com.buct.schedule.schedule

import com.buct.schedule.model.ClassSession
import com.buct.schedule.model.Course
import com.buct.schedule.model.SectionTime
import com.buct.schedule.model.Term
import com.buct.schedule.model.TimeTable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class ScheduleEngineTest {

    private val engine = ScheduleEngine()

    private val timeTable = TimeTable(
        listOf(
            SectionTime(1, LocalTime.of(8, 0), LocalTime.of(8, 45)),
            SectionTime(2, LocalTime.of(8, 55), LocalTime.of(9, 40)),
            SectionTime(3, LocalTime.of(10, 0), LocalTime.of(10, 45)),
            SectionTime(4, LocalTime.of(10, 55), LocalTime.of(11, 40)),
        ),
    )

    // 2025-09-01 是周一
    private val term = Term(
        id = 1,
        schoolName = "北京化工大学",
        termName = "2025 学年第一学期",
        xnm = "2025",
        xqm = "3",
        startMonday = LocalDate.of(2025, 9, 1),
        timeTable = timeTable,
    )

    private val math = Course(1, 1, "K1", "高等数学", "张老师", "主教-101", "", "必修", "5", "#1E88E5")
    private val physics = Course(2, 1, "K2", "大学物理", "李老师", "科教-201", "", "必修", "4", "#43A047")
    private val oddWeeks = Course(3, 1, "K3", "单周课", "王老师", "A-1", "", "选修", "2", "#E53935")

    private val sessions = listOf(
        ClassSession(1, 1, 1, 1, 2, (1..16).toSet()),
        ClassSession(2, 2, 1, 3, 4, (1..16).toSet()),
        ClassSession(3, 3, 3, 3, 4, (1..15 step 2).toSet()),
    )

    private val courses = mapOf(1L to math, 2L to physics, 3L to oddWeeks)

    @Test
    fun `week index is computed from term start`() {
        assertEquals(1, engine.weekIndexFor(LocalDate.of(2025, 9, 1), term.startMonday))
        assertEquals(1, engine.weekIndexFor(LocalDate.of(2025, 9, 7), term.startMonday))
        assertEquals(2, engine.weekIndexFor(LocalDate.of(2025, 9, 8), term.startMonday))
        assertEquals(0, engine.weekIndexFor(LocalDate.of(2025, 8, 25), term.startMonday))
        // 开学前的最后一天与开学前 6 天都必须是第 0 周，不能因截断除法变成第 1 周。
        assertEquals(0, engine.weekIndexFor(LocalDate.of(2025, 8, 31), term.startMonday))
        assertEquals(0, engine.weekIndexFor(LocalDate.of(2025, 8, 26), term.startMonday))
        assertEquals(-1, engine.weekIndexFor(LocalDate.of(2025, 8, 18), term.startMonday))
    }

    @Test
    fun `builds week with odd week filtering`() {
        val week1 = engine.buildWeek(term, courses, sessions, 1)
        assertEquals(7, week1.days.size)
        assertEquals(2, week1.days[0].occurrences.size) // 周一：数学 + 物理
        assertEquals(1, week1.days[2].occurrences.size) // 周三：单周课（第1周上）

        val week2 = engine.buildWeek(term, courses, sessions, 2)
        assertEquals(0, week2.days[2].occurrences.size) // 第2周单周课不上
    }

    @Test
    fun `finds current and next class`() {
        // 周一 09:00 正在上数学（08:00-09:40）
        val during = engine.currentOrNext(term, courses, sessions, LocalDateTime.of(2025, 9, 1, 9, 0))
        assertTrue(during.inClass)
        assertEquals("高等数学", during.current?.course?.name)
        assertEquals("大学物理", during.next?.course?.name)
        assertEquals(60L, during.minutesUntilNext)

        // 周一 12:00 已下课，下一节是周三单周课
        val after = engine.currentOrNext(term, courses, sessions, LocalDateTime.of(2025, 9, 1, 12, 0))
        assertFalse(after.inClass)
        assertNull(after.current)
        assertEquals("单周课", after.next?.course?.name)
        assertEquals(LocalDate.of(2025, 9, 3), after.nextDate)
    }

    @Test
    fun `detects overlapping sessions on shared weeks`() {
        val clash = ClassSession(4, 3, 1, 3, 4, setOf(1, 2, 3))
        val conflicts = engine.findConflicts(courses, sessions + clash)
        // 物理(1-16周) 与 冲突课 在周一 3-4 节，共同周为 1,2,3
        assertEquals(listOf(1, 2, 3), conflicts.map { it.week })
        assertTrue(conflicts.all { it.dayOfWeek == 1 })
    }

    @Test
    fun `no conflicts when weeks do not intersect`() {
        val separated = ClassSession(4, 3, 1, 3, 4, setOf(17, 18))
        assertTrue(engine.findConflicts(courses, sessions + separated).isEmpty())
    }

    @Test
    fun `upcoming occurrences skip off weeks and do not repeat weekly blindly`() {
        // 周二 1-2 节的单周课（2025-09-09 是第 2 周周二 → 双周，不应出现）。
        val tuesdayOdd = ClassSession(9, 3, 2, 1, 2, (1..15 step 2).toSet())
        val from = LocalDateTime.of(2025, 9, 8, 7, 0)

        val upcoming = engine.upcomingOccurrences(term, courses, listOf(tuesdayOdd), from, maxDays = 10)

        assertTrue(
            "第2周周二是双周，单周课不应出现",
            upcoming.none { it.start.toLocalDate() == LocalDate.of(2025, 9, 9) },
        )
        assertTrue(
            "第3周周二是单周，课程应出现",
            upcoming.any { it.start.toLocalDate() == LocalDate.of(2025, 9, 16) },
        )
    }

    @Test
    fun `days before term start produce no upcoming classes`() {
        // 9/1(周一) 开学，8/25 是开学前一周的周二，即使有周二课程也必须跳过。
        val tuesday = ClassSession(10, 1, 2, 1, 2, (1..16).toSet())
        val from = LocalDateTime.of(2025, 8, 24, 8, 0)

        val upcoming = engine.upcomingOccurrences(term, courses, listOf(tuesday), from, maxDays = 12)

        assertTrue(
            "开学前的周二不应出现课程",
            upcoming.none { it.start.toLocalDate() == LocalDate.of(2025, 8, 25) },
        )
        assertEquals(
            "第一节课应是第 1 周周二（9/2）",
            LocalDate.of(2025, 9, 2),
            upcoming.first().start.toLocalDate(),
        )
    }
}
