package com.buct.schedule.data

import com.buct.schedule.model.SectionTime
import java.time.LocalTime

/**
 * 默认作息时间表（12 节，通用大学作息）。
 * 正方接口只返回“第几节”，不含钟点，开学后请在设置中按 BUCT 实际作息校准。
 */
object DefaultTimetable {

    fun sections(): List<SectionTime> = listOf(
        SectionTime(1, LocalTime.of(8, 0), LocalTime.of(8, 45)),
        SectionTime(2, LocalTime.of(8, 55), LocalTime.of(9, 40)),
        SectionTime(3, LocalTime.of(10, 0), LocalTime.of(10, 45)),
        SectionTime(4, LocalTime.of(10, 55), LocalTime.of(11, 40)),
        SectionTime(5, LocalTime.of(14, 0), LocalTime.of(14, 45)),
        SectionTime(6, LocalTime.of(14, 55), LocalTime.of(15, 40)),
        SectionTime(7, LocalTime.of(16, 0), LocalTime.of(16, 45)),
        SectionTime(8, LocalTime.of(16, 55), LocalTime.of(17, 40)),
        SectionTime(9, LocalTime.of(19, 0), LocalTime.of(19, 45)),
        SectionTime(10, LocalTime.of(19, 55), LocalTime.of(20, 40)),
        SectionTime(11, LocalTime.of(20, 50), LocalTime.of(21, 35)),
        SectionTime(12, LocalTime.of(21, 40), LocalTime.of(22, 25)),
    )
}
