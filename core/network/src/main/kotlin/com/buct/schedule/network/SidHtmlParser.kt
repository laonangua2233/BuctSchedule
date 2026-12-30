package com.buct.schedule.network

/**
 * 新版统一身份认证（sidportal.buct.edu.cn）登录页解析。
 *
 * 页面把登录所需参数放在隐藏节点里：
 *  - `#login-page-flowkey` : 本次登录流程的 execution；
 *  - `#login-croypto`      : 本次登录的 AES-128 密钥（Base64，16 字节）；
 *  - `#login-error-msg`    : 服务端渲染的登录错误提示；
 *  - `#captcha-url`        : 非空表示当前登录需要图形验证码。
 */
internal object SidHtmlParser {

    fun extractFlowKey(html: String): String? =
        extractElementText(html, "login-page-flowkey")?.takeIf { it.isNotBlank() }

    fun extractCryptoKey(html: String): String? =
        extractElementText(html, "login-croypto")?.takeIf { it.isNotBlank() }

    fun extractLoginError(html: String): String? {
        extractElementText(html, "login-error-msg")
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }
        return Regex(
            "用户名或密码错误|用户名或密码不正确|密码不正确|密码错误|用户不存在|账号(?:被锁定|已锁定)|" +
                "超过最大登录失败次数|验证码(?:不正确|错误|已过期)",
        ).find(html)?.value
    }

    fun requiresCaptcha(html: String): Boolean =
        !extractElementText(html, "captcha-url").isNullOrBlank() ||
            extractLoginError(html)?.contains("验证码") == true

    private fun extractElementText(html: String, id: String): String? {
        val open = Regex(
            "<([a-zA-Z][\\w-]*)\\b[^>]*?\\s+id\\s*=\\s*[\"']${Regex.escape(id)}[\"'][^>]*>",
        ).find(html) ?: return null
        val tag = open.groupValues[1]
        val rest = html.substring(open.range.last + 1)
        val closeIdx = rest.indexOf("</$tag>", ignoreCase = true)
        val inner = if (closeIdx >= 0) rest.substring(0, closeIdx) else rest.take(400)
        return cleanText(inner)
    }

    private fun cleanText(raw: String): String =
        raw.replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ")
            .replace("&#160;", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
}
