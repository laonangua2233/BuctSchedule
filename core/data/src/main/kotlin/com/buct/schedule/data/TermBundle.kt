package com.buct.schedule.data

import com.buct.schedule.model.ClassSession
import com.buct.schedule.model.Course
import com.buct.schedule.model.Term

/** 一个学期的完整快照：学期 + 课程 + 排课。 */
data class TermBundle(
    val term: Term,
    val courses: Map<Long, Course>,
    val sessions: List<ClassSession>,
)
