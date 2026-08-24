package com.buct.schedule.parser

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

class ZfParseException(message: String) : Exception(message)

/** 一次导入解析出来的课程（尚未分配数据库 id）。 */
data class ImportedCourse(
    val importKey: String,
    val name: String,
    val teacher: String,
    val place: String,
    val campus: String,
    val type: String,
    val credit: String,
)

data class ImportedSession(
    val courseKey: String,
    val dayOfWeek: Int,
    val startSection: Int,
    val endSection: Int,
    val weeks: Set<Int>,
)

/** 从教务网页抓取到的节次作息时间（第几节 + 起止时间）。 */
data class SectionTimeRaw(
    val section: Int,
    val start: String,
    val end: String,
)

data class ScheduleParseResult(
    val xnm: String,
    val xqm: String,
    val studentName: String?,
    val courses: List<ImportedCourse>,
    val sessions: List<ImportedSession>,
    val skippedCount: Int,
    val sectionTimes: List<SectionTimeRaw>,
)

/**
 * 新版正方教务 `xskbcx_cxXsKb.html` 返回 JSON 的容错解析器。
 *
 * 不同学校 / 不同正方版本的 kbList 字段名有差异，这里做同义字段映射：
 *  课程名: kcmc / kcm
 *  教师:   skjs / xm / jsxm
 *  地点:   cdmc / jasmc / classroom / jsmc
 *  节次:   jc（如 "1-2"），单值 + jcs 连续节数时自动展开
 *  星期:   xqj / xq（支持 1-7、0-6、"星期一" 等）
 *  周次:   zcd / zcs（支持字符串表达式与数字数组）
 */
object KbListParser {

    private val json = Json { ignoreUnknownKeys = true }

    fun parse(xnm: String, xqm: String, kbJsonText: String): ScheduleParseResult {
        val root = runCatching { json.parseToJsonElement(kbJsonText).jsonObject }
            .getOrElse { throw ZfParseException("课表接口返回的不是 JSON，可能未登录或入口已变化") }

        val kbList = root["kbList"]?.jsonArray
            ?: throw ZfParseException("响应中缺少 kbList 字段：${truncate(kbJsonText)}")

        val xsxx = (root["xsxx"] as? JsonObject) ?: (root["student"] as? JsonObject)
        val studentName = pickString(xsxx, "xm", "name", "xsxm") ?: pickString(root, "xsxm")

        val courseMap = LinkedHashMap<String, ImportedCourse>()
        val sessions = mutableListOf<ImportedSession>()
        var skipped = 0

        for (element in kbList) {
            val item = element as? JsonObject ?: continue
            val name = pickString(item, "kcmc", "kcm", "courseName") ?: continue
            val teacher = pickString(item, "skjs", "xm", "jsxm", "rkjs").orEmpty()
            val place = pickString(item, "cdmc", "jasmc", "classroom", "jsmc", "zcmc", "zcdd", "ddmc").orEmpty()
            val campus = pickString(item, "xqjmc", "xqmc", "xq").orEmpty()
            val type = pickString(item, "kcxzmc", "kclbmc", "kclxmc").orEmpty()
            val credit = pickString(item, "xf", "xuefen").orEmpty()

            val sections = parseSections(item)
            val dayOfWeek = sections?.let { parseDay(item) }
            val weeks = parseWeeks(item)
            if (sections == null || dayOfWeek == null || weeks.isEmpty()) {
                // 待定/信息不全的行（如临时停课占位）不阻塞整体导入。
                skipped++
                continue
            }
            val (startSection, endSection) = sections

            // 开课编号优先，否则用名称|教师|地点 聚合，避免同一门课被拆成多门。
            val importKey = pickString(item, "kkbm_id", "kkbmid", "kch_id", "jxbh")
                ?: listOf(name, teacher, place).filter { it.isNotBlank() }.joinToString("|")

            courseMap.getOrPut(importKey) {
                ImportedCourse(importKey, name, teacher, place, campus, type, credit)
            }
            sessions += ImportedSession(importKey, dayOfWeek, startSection, endSection, weeks)
        }

        return ScheduleParseResult(
            xnm = xnm,
            xqm = xqm,
            studentName = studentName,
            courses = courseMap.values.toList(),
            sessions = sessions,
            skippedCount = skipped,
            sectionTimes = emptyList(),
        )
    }

    /**
     * 解析 WebView 注入脚本回传的包装 JSON：
     * {"xnm":"2024","xqm":"3","times":[{section,start,end}],"payload":{ ...kbList... }}
     * 也兼容直接传入 kbList JSON。
     */
    fun parsePayload(wrapperJson: String): ScheduleParseResult {
        val root = runCatching { json.parseToJsonElement(wrapperJson).jsonObject }
            .getOrElse { throw ZfParseException("抓取结果不是有效 JSON") }
        val xnm = (root["xnm"] as? JsonPrimitive)?.content ?: ""
        val xqm = (root["xqm"] as? JsonPrimitive)?.content ?: ""
        val payload = when (val p = root["payload"]) {
            is JsonObject -> p.toString()
            is JsonPrimitive -> p.content
            else -> root.toString()
        }
        val base = parse(xnm, xqm, payload)
        return base.copy(sectionTimes = parseSectionTimes(root["times"]))
    }

    private fun parseSectionTimes(element: JsonElement?): List<SectionTimeRaw> {
        val array = element as? JsonArray ?: return emptyList()
        val seen = mutableSetOf<Int>()
        return array.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val section = pickInt(obj, "section") ?: return@mapNotNull null
            val start = pickString(obj, "start") ?: return@mapNotNull null
            val end = pickString(obj, "end") ?: return@mapNotNull null
            if (!seen.add(section)) return@mapNotNull null
            SectionTimeRaw(section, start, end)
        }.sortedBy { it.section }
    }

    private fun parseSections(item: JsonObject): Pair<Int, Int>? {
        val jcRaw = pickString(item, "jc", "ksjc", "jcxq") ?: return null
        val jcs = pickInt(item, "jcs", "cdjcrs")

        Regex("(\\d+)\\s*-\\s*(\\d+)").find(jcRaw)?.let { m ->
            val from = m.groupValues[1].toIntOrNull()
            val to = m.groupValues[2].toIntOrNull()
            if (from != null && to != null) return from to to
        }
        Regex("\\d+").find(jcRaw)?.let { m ->
            val from = m.value.toIntOrNull() ?: return null
            val count = (jcs ?: 1).coerceAtLeast(1)
            return from to (from + count - 1)
        }
        return null
    }

    private fun parseDay(item: JsonObject): Int? {
        val raw = pickString(item, "xqj", "xq", "dayOfWeek")?.trim() ?: return null
        raw.toIntOrNull()?.let {
            return when (it) {
                in 1..7 -> it
                0 -> 7
                else -> null
            }
        }
        return when (raw) {
            "星期一", "周一" -> 1
            "星期二", "周二" -> 2
            "星期三", "周三" -> 3
            "星期四", "周四" -> 4
            "星期五", "周五" -> 5
            "星期六", "周六" -> 6
            "星期日", "周日", "星期天", "周天" -> 7
            else -> null
        }
    }

    private fun parseWeeks(item: JsonObject): Set<Int> {
        for (name in listOf("zcd", "zcs", "weeks", "sjzc")) {
            when (val el = item[name]) {
                is JsonPrimitive -> {
                    val parsed = WeekExpressionParser.parse(el.content)
                    if (parsed.isNotEmpty()) return parsed
                }
                is JsonArray -> {
                    val nums = el.mapNotNull { (it as? JsonPrimitive)?.content?.trim()?.toIntOrNull() }
                        .filter { it in 1..60 }
                    if (nums.isNotEmpty()) return nums.toSet()
                }
                else -> Unit
            }
        }
        return emptySet()
    }

    private fun pickString(obj: JsonObject?, vararg names: String): String? {
        if (obj == null) return null
        for (name in names) {
            val el = obj[name] ?: continue
            // 兼容字符串与数字两种 JSON 类型（数字原语取字符串表示）。
            if (el is JsonPrimitive && el.content.isNotBlank()) return el.content
        }
        return null
    }

    private fun pickInt(obj: JsonObject?, vararg names: String): Int? {
        if (obj == null) return null
        for (name in names) {
            val el = obj[name] ?: continue
            if (el is JsonPrimitive) {
                el.content.trim().toIntOrNull()?.let { return it }
            }
        }
        return null
    }

    private fun truncate(text: String, max: Int = 300): String =
        if (text.length <= max) text else text.take(max) + "…"
}
