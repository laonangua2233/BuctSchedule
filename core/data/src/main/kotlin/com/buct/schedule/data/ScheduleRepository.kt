package com.buct.schedule.data

import androidx.room.withTransaction
import com.buct.schedule.model.Course
import com.buct.schedule.model.SectionTime
import com.buct.schedule.parser.ScheduleParseResult
import com.buct.schedule.parser.WeekExpressionParser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.LocalTime

class ScheduleRepository(
    private val db: AppDatabase,
    private val settings: SettingsRepository,
) {
    private val termDao = db.termDao()
    private val courseDao = db.courseDao()
    private val sessionDao = db.sessionDao()

    val terms: Flow<List<TermEntity>> = termDao.observeAll()
    val activeTermId: Flow<Long?> = settings.activeTermId

    fun observeTermBundle(termId: Long): Flow<TermBundle?> = combine(
        termDao.observeById(termId),
        courseDao.observeByTerm(termId),
        sessionDao.observeByTerm(termId),
    ) { term, courseEntities, sessionEntities ->
        term ?: return@combine null
        val courses = courseEntities.associate { it.id to it.toCourse() }
        TermBundle(
            term = term.toTerm(),
            courses = courses,
            sessions = sessionEntities.map { it.toSession() },
        )
    }

    /** 覆盖式导入：同一学年学期重复导入会清空重建，保证幂等。 */
    suspend fun importPayload(result: ScheduleParseResult, startMonday: LocalDate): Long =
        db.withTransaction {
            val termId = upsertTerm(result, startMonday)

            courseDao.deleteByTerm(termId)
            sessionDao.deleteByTerm(termId)

            for (course in result.courses) {
                val courseId = courseDao.insert(
                    CourseEntity(
                        termId = termId,
                        importKey = course.importKey,
                        name = course.name,
                        teacher = course.teacher,
                        place = course.place,
                        campus = course.campus,
                        type = course.type,
                        credit = course.credit,
                        color = colorFor(course.name),
                    ),
                )
                val sessions = result.sessions
                    .filter { it.courseKey == course.importKey }
                    .map { session ->
                        SessionEntity(
                            courseId = courseId,
                            dayOfWeek = session.dayOfWeek,
                            startSection = session.startSection,
                            endSection = session.endSection,
                            weeksJson = WeeksJson.encode(session.weeks),
                        )
                    }
                if (sessions.isNotEmpty()) sessionDao.insertAll(sessions)
            }
            termId
        }

    suspend fun addManualCourse(
        termId: Long,
        name: String,
        teacher: String,
        place: String,
        dayOfWeek: Int,
        startSection: Int,
        endSection: Int,
        weeksText: String,
    ): Long {
        if (name.isBlank()) throw IllegalArgumentException("课程名不能为空")
        val weeks = WeekExpressionParser.parse(weeksText)
        if (weeks.isEmpty()) throw IllegalArgumentException("周次无法解析，示例：1-16周 或 1-8,10-16周(单)")
        val courseId = courseDao.insert(
            CourseEntity(
                termId = termId,
                importKey = null,
                name = name.trim(),
                teacher = teacher.trim(),
                place = place.trim(),
                campus = "",
                type = "手动添加",
                credit = "",
                color = colorFor(name),
            ),
        )
        sessionDao.insert(
            SessionEntity(
                courseId = courseId,
                dayOfWeek = dayOfWeek,
                startSection = startSection,
                endSection = endSection,
                weeksJson = WeeksJson.encode(weeks),
            ),
        )
        return courseId
    }

    suspend fun deleteCourse(course: Course) {
        courseDao.deleteById(course.id)
    }

    /** 修改学期“第 1 周周一”日期（设置界面用），其他学期数据不动。 */
    suspend fun updateTermStartDate(termId: Long, startMonday: LocalDate) {
        val term = termDao.byId(termId) ?: return
        termDao.insert(term.copy(startMondayEpochDay = startMonday.toEpochDay()))
    }

    /** 保存自定义作息时间表（设置界面用），按节次排序后落库。 */
    suspend fun updateTermTimeTable(termId: Long, sections: List<SectionTime>) {
        val term = termDao.byId(termId) ?: return
        termDao.insert(term.copy(timeTableJson = TimetableJson.encode(sections.sortedBy { it.section })))
    }

    suspend fun deleteTerm(termId: Long) {
        termDao.deleteById(termId)
        if (settings.activeTermId.first() == termId) settings.setActiveTermId(null)
    }

    /** 提醒引擎取数据用：优先当前激活学期，否则最新学期。 */
    suspend fun bundleForReminder(): TermBundle? {
        val id = settings.activeTermId.first()
            ?: termDao.all().firstOrNull()?.id
            ?: return null
        return loadBundle(id)
    }

    suspend fun loadBundle(termId: Long): TermBundle? {
        val term = termDao.byId(termId) ?: return null
        val courses = courseDao.byTerm(termId).associate { it.id to it.toCourse() }
        return TermBundle(term.toTerm(), courses, sessionDao.byTerm(termId).map { it.toSession() })
    }

    private suspend fun upsertTerm(result: ScheduleParseResult, startMonday: LocalDate): Long {
        val termName = buildTermName(result.xnm, result.xqm)
        val existing = termDao.findByCodes(result.xnm, result.xqm)
        val timeTableJson = buildTimeTableJson(result, existing)
        if (existing != null) {
            termDao.insert(
                existing.copy(
                    schoolName = SCHOOL_NAME,
                    termName = termName,
                    startMondayEpochDay = startMonday.toEpochDay(),
                    timeTableJson = timeTableJson,
                ),
            )
            return existing.id
        }
        return termDao.insert(
            TermEntity(
                schoolName = SCHOOL_NAME,
                termName = termName,
                xnm = result.xnm,
                xqm = result.xqm,
                startMondayEpochDay = startMonday.toEpochDay(),
                timeTableJson = timeTableJson,
            ),
        )
    }

    /**
     * 作息时间优先级：
     * 1) 网页导入时从教务页面抓到的真实节次时间（result.sectionTimes）；
     * 2) 该学期已有的自定义配置（重复导入不覆盖用户手动修改）；
     * 3) 内置 12 节默认时间。
     */
    private fun buildTimeTableJson(result: ScheduleParseResult, existing: TermEntity?): String {
        if (result.sectionTimes.isNotEmpty()) {
            val sections = result.sectionTimes.mapNotNull { raw ->
                runCatching {
                    SectionTime(raw.section, LocalTime.parse(raw.start), LocalTime.parse(raw.end))
                }.getOrNull()
            }
            if (sections.isNotEmpty()) return TimetableJson.encode(sections)
        }
        return existing?.timeTableJson ?: TimetableJson.encode(DefaultTimetable.sections())
    }

    private fun buildTermName(xnm: String, xqm: String): String {
        val year = xnm.toIntOrNull()
        val yearText = if (year != null) "${year}-${year + 1}" else xnm
        val termText = when (xqm) {
            "3" -> "第一学期"
            "12" -> "第二学期"
            "16" -> "第三学期"
            else -> "学期$xqm"
        }
        return "$yearText 学年 $termText"
    }

    private fun colorFor(name: String): String =
        COLOR_PALETTE[Math.floorMod(name.hashCode(), COLOR_PALETTE.size)]

    companion object {
        const val SCHOOL_NAME = "北京化工大学"

        private val COLOR_PALETTE = listOf(
            "#1E88E5", "#43A047", "#E53935", "#8E24AA", "#F4511E",
            "#00897B", "#3949AB", "#D81B60", "#6D4C41", "#546E7A",
        )
    }
}
