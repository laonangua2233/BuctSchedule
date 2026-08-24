package com.buct.schedule.data

import com.buct.schedule.model.SectionTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalTime

internal object TimetableJson {

    @Serializable
    private data class SectionDto(val section: Int, val start: String, val end: String)

    private val json = Json { ignoreUnknownKeys = true }

    fun encode(sections: List<SectionTime>): String = json.encodeToString(
        sections.map { SectionDto(it.section, it.start.toString(), it.end.toString()) },
    )

    fun decode(raw: String?): List<SectionTime> {
        if (raw.isNullOrBlank()) return DefaultTimetable.sections()
        return runCatching {
            json.decodeFromString<List<SectionDto>>(raw).map {
                SectionTime(it.section, LocalTime.parse(it.start), LocalTime.parse(it.end))
            }
        }.getOrElse { DefaultTimetable.sections() }
    }
}

internal object WeeksJson {
    fun encode(weeks: Set<Int>): String = weeks.sorted().joinToString(",")
    fun decode(raw: String?): Set<Int> = raw
        ?.split(',')
        ?.mapNotNull { it.trim().toIntOrNull() }
        ?.filter { it in 1..60 }
        ?.toSet()
        .orEmpty()
}
