package com.buct.schedule.widget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 一节课的结构化展示块。 */
data class CourseBlock(
    val time: String,
    val name: String,
    val place: String,
    val bgColor: String,
    val textColor: String,
)

/** 一天的结构化课表。 */
data class DaySection(
    val label: String,
    val blocks: List<CourseBlock>,
)

/** 小组件快照：结构化的“今日信息 + 近三天课程块”，避免单行文本被省略号截断。 */
data class WidgetSnapshot(
    val todayTitle: String = "北化课表",
    val todayTime: String = "",
    val todayName: String = "尚未导入课表",
    val todayPlace: String = "打开 App 导入教务课表",
    val todayHint: String = "",
    val weekTitle: String = "近三天课表",
    val bgColor: String = "#1B6EE8",
    val textColor: String = "#FFFFFF",
    val days: List<DaySection> = emptyList(),
)

object SnapshotStore {

    private const val PREFS = "widget_snapshot"

    fun save(context: Context, snapshot: WidgetSnapshot) {
        val root = JSONObject()
        root.put("todayTitle", snapshot.todayTitle)
        root.put("todayTime", snapshot.todayTime)
        root.put("todayName", snapshot.todayName)
        root.put("todayPlace", snapshot.todayPlace)
        root.put("todayHint", snapshot.todayHint)
        root.put("weekTitle", snapshot.weekTitle)
        root.put("bgColor", snapshot.bgColor)
        root.put("textColor", snapshot.textColor)
        val daysJson = JSONArray()
        snapshot.days.forEach { day ->
            val dayJson = JSONObject()
            dayJson.put("label", day.label)
            val blocksJson = JSONArray()
            day.blocks.forEach { block ->
                val blockJson = JSONObject()
                blockJson.put("time", block.time)
                blockJson.put("name", block.name)
                blockJson.put("place", block.place)
                blockJson.put("bgColor", block.bgColor)
                blockJson.put("textColor", block.textColor)
                blocksJson.put(blockJson)
            }
            dayJson.put("blocks", blocksJson)
            daysJson.put(dayJson)
        }
        root.put("days", daysJson)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("json", root.toString())
            .apply()
    }

    fun load(context: Context): WidgetSnapshot {
        val text = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("json", null)
            ?: return WidgetSnapshot()
        return runCatching {
            val root = JSONObject(text)
            val daysJson = root.optJSONArray("days") ?: JSONArray()
            val days = (0 until daysJson.length()).map { index ->
                val dayJson = daysJson.optJSONObject(index) ?: JSONObject()
                val blocksJson = dayJson.optJSONArray("blocks") ?: JSONArray()
                val blocks = (0 until blocksJson.length()).map { blockIndex ->
                    val blockJson = blocksJson.optJSONObject(blockIndex) ?: JSONObject()
                    CourseBlock(
                        time = blockJson.optString("time"),
                        name = blockJson.optString("name"),
                        place = blockJson.optString("place"),
                        bgColor = blockJson.optString("bgColor", "#1B6EE8"),
                        textColor = blockJson.optString("textColor", "#FFFFFF"),
                    )
                }
                DaySection(
                    label = dayJson.optString("label"),
                    blocks = blocks,
                )
            }
            WidgetSnapshot(
                todayTitle = root.optString("todayTitle", "北化课表"),
                todayTime = root.optString("todayTime"),
                todayName = root.optString("todayName", "尚未导入课表"),
                todayPlace = root.optString("todayPlace"),
                todayHint = root.optString("todayHint"),
                weekTitle = root.optString("weekTitle", "近三天课表"),
                bgColor = root.optString("bgColor", "#1B6EE8"),
                textColor = root.optString("textColor", "#FFFFFF"),
                days = days,
            )
        }.getOrElse { WidgetSnapshot() }
    }
}
