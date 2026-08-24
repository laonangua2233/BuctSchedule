package com.buct.schedule.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "terms")
data class TermEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val schoolName: String,
    val termName: String,
    val xnm: String,
    val xqm: String,
    val startMondayEpochDay: Long,
    val timeTableJson: String,
)

@Entity(
    tableName = "courses",
    foreignKeys = [
        androidx.room.ForeignKey(
            entity = TermEntity::class,
            parentColumns = ["id"],
            childColumns = ["termId"],
            onDelete = androidx.room.ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("termId")],
)
data class CourseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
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

@Entity(
    tableName = "sessions",
    foreignKeys = [
        androidx.room.ForeignKey(
            entity = CourseEntity::class,
            parentColumns = ["id"],
            childColumns = ["courseId"],
            onDelete = androidx.room.ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("courseId")],
)
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val courseId: Long,
    val dayOfWeek: Int,
    val startSection: Int,
    val endSection: Int,
    val weeksJson: String,
)
