package com.buct.schedule.network

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/** 正方教务 HTML 页面的轻量解析（避免引入 Jsoup，正则足够处理下拉框与隐藏字段）。 */
internal object ZfHtmlParser {

    fun extractCsrfToken(html: String): String? {
        Regex("csrftoken[^>]*value\\s*=\\s*[\"']([^\"']+)").find(html)?.let { return it.groupValues[1] }
        Regex("value\\s*=\\s*[\"']([^\"']+)[\"'][^>]*csrftoken").find(html)?.let { return it.groupValues[1] }
        Regex("id\\s*=\\s*[\"']csrftoken[\"'][^>]*value\\s*=\\s*[\"']([^\"']+)").find(html)?.let { return it.groupValues[1] }
        return null
    }

    /** 提取登录页全部 hidden 字段（含 value 不带引号的写法，如 value= 0）。 */
    fun extractHiddenFields(html: String): List<Pair<String, String>> {
        val fields = mutableListOf<Pair<String, String>>()
        val inputRegex = Regex("<input[^>]*>")
        for (match in inputRegex.findAll(html)) {
            val tag = match.value
            val isHidden = tag.contains("type=\"hidden\"", ignoreCase = true) ||
                tag.contains("type='hidden'", ignoreCase = true) ||
                tag.contains("type=hidden", ignoreCase = true)
            if (!isHidden) continue
            val name = Regex("name\\s*=\\s*[\"']?([^\"'\\s>]+)").find(tag)?.groupValues?.get(1) ?: continue
            val value = Regex("value\\s*=\\s*[\"']?([^\"'\\s>]*)").find(tag)?.groupValues?.get(1).orEmpty()
            fields += name to value
        }
        return fields
    }

    /**
     * 解析公钥 JSON。必须用 JSON 解析器而不是正则：
     * 正方接口会把 base64 中的 "/" 转义为 "\/"，正则直取会导致 Base64 解码失败。
     */
    fun extractPublicKey(jsonText: String): Pair<String, String>? = runCatching {
        val obj = Json.parseToJsonElement(jsonText).jsonObject
        val modulus = (obj["modulus"] as? JsonPrimitive)?.content ?: return null
        val exponent = (obj["exponent"] as? JsonPrimitive)?.content ?: return null
        modulus to exponent
    }.getOrNull()

    /** 从登录 POST 的返回正文中提取教务系统真实错误提示。 */
    fun extractLoginError(html: String): String? {
        val pattern = Regex(
            "(用户名或密码不正确[^<！。]*|密码不正确[^<！。]*|验证码(?:不正确|错误)[^<！。]*|" +
                "超过最大登录失败次数[^<！。]*|账号(?:被锁定|已锁定)[^<！。]*|用户不存在[^<！。]*)",
        )
        return pattern.find(html)?.value
            ?.replace("&nbsp;", " ")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
    }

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
