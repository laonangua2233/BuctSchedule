package com.buct.schedule.parser

/**
 * 正方教务周次表达式解析器。
 *
 * 支持的形态（兼容全角/半角、空格）：
 *  - "1-16周"        -> 1..16
 *  - "1-8,10-16周"   -> 1..8 + 10..16
 *  - "1-16周(单)"    -> 奇数周
 *  - "2-17周(双)"    -> 偶数周
 *  - "5周" / "5"     -> 单周
 */
object WeekExpressionParser {

    fun parse(raw: String?): Set<Int> {
        if (raw.isNullOrBlank()) return emptySet()

        var text = raw.trim()
            .replace('，', ',')
            .replace('、', ',')
            .replace('（', '(')
            .replace('）', ')')
            .replace(" ", "")

        var parity: Int? = null
        val odd = Regex("\\(单(?:周)?\\)$")
        val even = Regex("\\(双(?:周)?\\)$")
        when {
            odd.containsMatchIn(text) -> {
                parity = 1
                text = odd.replace(text, "")
            }
            even.containsMatchIn(text) -> {
                parity = 0
                text = even.replace(text, "")
            }
        }

        text = text.removeSuffix("周")

        val result = sortedSetOf<Int>()
        for (rawSegment in text.split(',')) {
            val segment = rawSegment.trim().removeSuffix("周")
            if (segment.isEmpty()) continue

            val range = Regex("^(\\d+)-(\\d+)$").find(segment)
            val single = Regex("^(\\d+)$").find(segment)
            val numbers: List<Int> = when {
                range != null -> {
                    val from = range.groupValues[1].toIntOrNull() ?: continue
                    val to = range.groupValues[2].toIntOrNull() ?: continue
                    if (from > to || to > 60) emptyList() else (from..to).toList()
                }
                single != null -> {
                    val n = single.groupValues[1].toIntOrNull() ?: continue
                    if (n > 60) emptyList() else listOf(n)
                }
                else -> continue
            }
            for (n in numbers) {
                if (parity == null || n % 2 == parity) result.add(n)
            }
        }
        return result
    }

    /** 把周次集合压缩回人类可读文本，例如 "1-16" / "1-8,10-16" / "1-15(单)"。 */
    fun format(weeks: Set<Int>): String {
        if (weeks.isEmpty()) return ""
        val sorted = weeks.sorted()
        val allOdd = sorted.all { it % 2 == 1 }
        val allEven = sorted.all { it % 2 == 0 }

        return if (sorted.size >= 2 && (allOdd || allEven)) {
            val suffix = if (allOdd) "(单)" else "(双)"
            consecutiveRanges(sorted, step = 2).joinToString(",") + "周" + suffix
        } else {
            consecutiveRanges(sorted, step = 1).joinToString(",") + "周"
        }
    }

    private fun consecutiveRanges(values: List<Int>, step: Int): List<String> {
        val ranges = mutableListOf<String>()
        var start = values.first()
        var prev = start
        for (i in 1 until values.size) {
            val cur = values[i]
            if (cur == prev + step) {
                prev = cur
            } else {
                ranges += if (start == prev) "$start" else "$start-$prev"
                start = cur
                prev = cur
            }
        }
        ranges += if (start == prev) "$start" else "$start-$prev"
        return ranges
    }
}
