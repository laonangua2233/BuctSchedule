package com.buct.schedule.network

/** 正方教务 HTML 页面的轻量解析（避免引入 Jsoup，正则足够处理下拉框）。 */
internal object ZfHtmlParser {

    fun looksLikeSchedulePage(html: String): Boolean =
        html.contains("xskbcx_cxXsKb") || html.contains("xskbcx_cxXskbcxIndex") ||
            (html.contains("kbcx") && (html.contains("xnm") || html.contains("xqm")))

    fun parseTermOptions(html: String): ZfTermOptions {
        val xnm = parseSelect(html, "xnm")
        val xqm = parseSelect(html, "xqm")
        return ZfTermOptions(
            xnmOptions = xnm.options,
            xqmOptions = xqm.options,
            selectedXnm = xnm.selected ?: xnm.options.firstOrNull(),
            selectedXqm = xqm.selected ?: xqm.options.firstOrNull(),
        )
    }

    private data class SelectResult(
        val options: List<ZfTermOption>,
        val selected: ZfTermOption?,
    )

    private fun parseSelect(html: String, name: String): SelectResult {
        val block = Regex(
            "<select[^>]*name\\s*=\\s*[\"']$name[\"'][^>]*>(.*?)</select>",
            RegexOption.DOT_MATCHES_ALL,
        ).find(html)?.groupValues?.get(1) ?: return SelectResult(emptyList(), null)

        val options = mutableListOf<ZfTermOption>()
        var selected: ZfTermOption? = null
        val optionRegex = Regex(
            "<option[^>]*value\\s*=\\s*[\"']([^\"']*)[\"'][^>]*>(.*?)</option>",
            RegexOption.DOT_MATCHES_ALL,
        )
        for (m in optionRegex.findAll(block)) {
            val value = m.groupValues[1].trim()
            val label = m.groupValues[2]
                .replace(Regex("<[^>]+>"), "")
                .replace("&nbsp;", " ")
                .trim()
            if (value.isEmpty()) continue
            val option = ZfTermOption(value, label)
            options += option
            if (m.value.contains("selected")) selected = option
        }
        return SelectResult(options, selected)
    }
}
