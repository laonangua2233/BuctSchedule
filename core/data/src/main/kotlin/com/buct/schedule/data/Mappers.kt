package com.buct.schedule.data

import com.buct.schedule.model.ClassSession
import com.buct.schedule.model.Course
import com.buct.schedule.model.Term
import com.buct.schedule.model.TimeTable
import java.time.LocalDate

fun TermEntity.toTerm(): Term = Term(
    id = id,
    schoolName = schoolName,
    termName = termName,
    xnm = xnm,
    xqm = xqm,
    startMonday = LocalDate.ofEpochDay(startMondayEpochDay),
    timeTable = TimeTable(TimetableJson.decode(timeTableJson)),
)

fun CourseEntity.toCourse(): Course = Course(
    id = id,
    termId = termId,
    importKey = importKey,
    name = name,
    teacher = teacher,
    place = place,
    campus = campus,
    type = type,
    credit = credit,
    color = color,
)

fun SessionEntity.toSession(): ClassSession = ClassSession(
    id = id,
    courseId = courseId,
    dayOfWeek = dayOfWeek,
    startSection = startSection,
    endSection = endSection,
    weeks = WeeksJson.decode(weeksJson),
)
