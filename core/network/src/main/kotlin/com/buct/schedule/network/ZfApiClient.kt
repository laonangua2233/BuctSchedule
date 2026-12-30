package com.buct.schedule.network

import com.buct.schedule.parser.KbListParser
import com.buct.schedule.parser.ScheduleParseResult
import com.buct.schedule.parser.ZfParseException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

class ZfAuthException(message: String) : Exception(message)

data class ZfTermOption(val value: String, val label: String)

data class ZfTermOptions(
    val xnmOptions: List<ZfTermOption>,
    val xqmOptions: List<ZfTermOption>,
    val selectedXnm: ZfTermOption?,
    val selectedXqm: ZfTermOption?,
)

private data class HttpResponse(val finalUrl: String, val body: String)

/**
 * 正方教务系统客户端 + 北京化工大学新版统一身份认证（sidportal.buct.edu.cn）登录。
 *
 * 新版统一身份认证是 Angular 单页应用，登录链路与页面实际提交一致：
 *  1. GET  https://sidportal.buct.edu.cn/login?service=…/sso/jziotlogin
 *     从登录页取 execution（#login-page-flowkey）与本次 AES 密钥（#login-croypto），
 *     同时拿到 SESSION Cookie；
 *  2. 用该 AES-128 密钥以 AES/ECB/PKCS7 加密密码与 captcha_payload（"{}"）；
 *  3. POST /login 提交 type=UsernamePassword、_eventId=submit、execution、
 *     username、password（密文）、croypto、captcha_payload（密文）；
 *  4. 302 → https://jwglxt.buct.edu.cn/sso/jziotlogin?ticket=… → 教务系统首页，
 *     各域 Cookie 由 CookieJar 自动携带；
 *  5. 再访问正方教务课表接口，只有解析出 kbList 才算导入成功。
 *
 * 若账号开启图形验证码、短信或二次验证，直连会失败并提示改用 WebView 网页授权导入。
 */
class ZfApiClient(
    private val baseUrl: String = DEFAULT_BASE_URL,
    client: OkHttpClient = defaultClient(),
) {
    private val http = client

    suspend fun login(username: String, password: String) = withContext(Dispatchers.IO) {
        val loginHtml = getUrl(SID_LOGIN_URL)
        val flowKey = SidHtmlParser.extractFlowKey(loginHtml)
            ?: throw ZfAuthException("无法从统一身份认证页提取登录参数（execution），入口可能已更新，请改用「网页授权导入」")
        val cryptoKey = SidHtmlParser.extractCryptoKey(loginHtml)
            ?: throw ZfAuthException("无法从统一身份认证页提取加密参数（croypto），请改用「网页授权导入」")
        val encryptedPassword = SidCrypto.aesEncrypt(password, cryptoKey)
            ?: throw ZfAuthException("统一身份认证密码加密失败，请改用「网页授权导入」")
        val captchaPayload = SidCrypto.aesEncrypt("{}", cryptoKey)
            ?: throw ZfAuthException("统一身份认证参数加密失败，请改用「网页授权导入」")

        // 与新版登录页 #normalLoginForm 实际提交的字段保持一致（页面 JS 在 submit 前追加
        // croypto / password / captcha_payload 三个隐藏字段）。
        val form = FormBody.Builder()
            .add("type", "UsernamePassword")
            .add("_eventId", "submit")
            .add("geolocation", "")
            .add("execution", flowKey)
            .add("captcha_code", "")
            .add("username", username)
            .add("password", encryptedPassword)
            .add("croypto", cryptoKey)
            .add("captcha_payload", captchaPayload)
            .build()

        // 登录失败时服务端返回 401 + 带错误提示的登录页；成功时 302 回教务系统，OkHttp 自动跟随。
        val response = postForm("$SID_BASE_URL$SID_LOGIN_POST_PATH", form, SID_LOGIN_URL)
        val finalUrl = response.finalUrl.toHttpUrlOrNull()
        val finalHost = finalUrl?.host.orEmpty()
        val finalPath = finalUrl?.encodedPath.orEmpty()

        if (finalHost.endsWith(SID_HOST_SUFFIX) && finalPath == "/login") {
            if (SidHtmlParser.requiresCaptcha(response.body)) {
                throw ZfAuthException("统一身份认证需要图形验证码，请改用「网页授权导入」完成登录")
            }
            val serverMessage = SidHtmlParser.extractLoginError(response.body)
            if (serverMessage != null) {
                val hint = if (serverMessage.contains("锁定") || serverMessage.contains("次数")) {
                    "，请稍后再试或改用「网页授权导入」"
                } else {
                    "（如确认密码无误，请改用「网页授权导入」试试）"
                }
                throw ZfAuthException("统一身份认证返回：$serverMessage$hint")
            }
            throw ZfAuthException("统一身份认证登录未完成，账号可能需要短信或二次验证，请改用「网页授权导入」")
        }
        if (finalHost.endsWith(SID_HOST_SUFFIX)) {
            throw ZfAuthException("统一身份认证还需要额外验证（如短信/二次验证），请改用「网页授权导入」")
        }
        if (finalHost.endsWith(ZF_HOST_SUFFIX) && finalPath.contains("/jwglxt/xtgl/login_slogin.html")) {
            throw ZfAuthException("统一身份认证已通过，但教务系统未接受登录，请重试或改用「网页授权导入」")
        }
        if (finalHost.isBlank()) {
            throw ZfAuthException("统一身份认证登录未返回有效响应，请改用「网页授权导入」")
        }
        Unit
    }

    /** 登录后读取学年/学期下拉选项。 */
    suspend fun fetchTermOptions(): ZfTermOptions = withContext(Dispatchers.IO) {
        val html = get(KBCX_INDEX_PATH)
        if (!ZfHtmlParser.looksLikeSchedulePage(html)) {
            throw ZfAuthException("尚未登录或登录已失效")
        }
        ZfHtmlParser.parseTermOptions(html)
    }

    /**
     * 抓取课表。优先直接用传入的学年学期 POST 查询（成功与否以能否解析出 kbList 为准）；
     * 失败再从课表页面解析当前选中的学年学期后重试。
     */
    suspend fun fetchSchedule(xnm: String? = null, xqm: String? = null): ScheduleParseResult =
        withContext(Dispatchers.IO) {
            if (!xnm.isNullOrBlank() && !xqm.isNullOrBlank()) {
                tryPostQuery(xnm, xqm)?.let { return@withContext it }
            }

            val indexHtml = get(KBCX_INDEX_PATH)
            if (!ZfHtmlParser.looksLikeSchedulePage(indexHtml)) {
                throw ZfAuthException("登录已失效或尚未登录，请重新登录（或改用「网页授权导入」）")
            }
            val options = ZfHtmlParser.parseTermOptions(indexHtml)
            val year = xnm?.takeIf { it.isNotBlank() }
                ?: options.selectedXnm?.value
                ?: options.xnmOptions.firstOrNull()?.value
            val termCode = xqm?.takeIf { it.isNotBlank() }
                ?: options.selectedXqm?.value
                ?: options.xqmOptions.firstOrNull()?.value

            if (!year.isNullOrBlank() && !termCode.isNullOrBlank()) {
                tryPostQuery(year, termCode)?.let { return@withContext it }
            }
            throw ZfAuthException("获取课表失败：登录状态可能已失效，或学年学期参数不正确，请改用「网页授权导入」")
        }

    /** 登录 + 抓取，一步完成。 */
    suspend fun import(username: String, password: String, xnm: String?, xqm: String?): ScheduleParseResult {
        login(username, password)
        return fetchSchedule(xnm, xqm)
    }

    private suspend fun tryPostQuery(xnm: String, xqm: String): ScheduleParseResult? {
        val body = FormBody.Builder()
            .add("xnm", xnm)
            .add("xqm", xqm)
            .build()
        val text = post(KBCX_QUERY_PATH, body)
        return try {
            KbListParser.parse(xnm, xqm, text)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ZfParseException) {
            null
        } catch (e: Exception) {
            null
        }
    }

    private suspend fun get(path: String): String = getUrl(baseUrl + path)

    private suspend fun getUrl(url: String): String = withContext(Dispatchers.IO) {
        http.newCall(
            Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", ACCEPT)
                .header("Accept-Language", "zh-CN,zh;q=0.9")
                .get()
                .build(),
        ).execute().use { it.body?.string().orEmpty() }
    }

    private suspend fun post(path: String, body: FormBody): String =
        postForm(baseUrl + path, body, baseUrl + KBCX_INDEX_PATH).body

    private suspend fun postForm(url: String, body: FormBody, referer: String? = null): HttpResponse =
        withContext(Dispatchers.IO) {
            val builder = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", ACCEPT)
                .header("Accept-Language", "zh-CN,zh;q=0.9")
            if (!referer.isNullOrBlank()) builder.header("Referer", referer)
            if (url.startsWith(SID_BASE_URL)) builder.header("Origin", SID_BASE_URL)
            http.newCall(builder.post(body).build()).execute().use { response ->
                HttpResponse(
                    finalUrl = response.request.url.toString(),
                    body = response.body?.string().orEmpty(),
                )
            }
        }

    companion object {
        const val DEFAULT_BASE_URL = "https://jwglxt.buct.edu.cn"
        const val SID_BASE_URL = "https://sidportal.buct.edu.cn"
        const val SID_LOGIN_POST_PATH = "/login"
        const val SID_LOGIN_URL =
            "$SID_BASE_URL/login?service=https%3A%2F%2Fjwglxt.buct.edu.cn%2Fsso%2Fjziotlogin"
        const val GNMKDM = "N2151"
        const val KBCX_INDEX_PATH = "/jwglxt/kbcx/xskbcx_cxXskbcxIndex.html?gnmkdm=$GNMKDM&layout=default"
        const val KBCX_QUERY_PATH = "/jwglxt/kbcx/xskbcx_cxXsKb.html?gnmkdm=$GNMKDM"

        private const val SID_HOST_SUFFIX = "sidportal.buct.edu.cn"
        private const val ZF_HOST_SUFFIX = "jwglxt.buct.edu.cn"
        private const val ACCEPT =
            "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8"

        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .cookieJar(MemoryCookieJar())
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }
}

/** 内存 CookieJar，会话只保存在内存中，不落盘密码与凭据。 */
internal class MemoryCookieJar : CookieJar {
    private val cookies = CopyOnWriteArrayList<Cookie>()
    private val seen = ConcurrentHashMap.newKeySet<String>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        for (cookie in cookies) {
            val key = "${cookie.name}@${cookie.domain}@${cookie.path}"
            if (seen.add(key)) {
                this.cookies += cookie
            } else {
                this.cookies.removeAll { it.name == cookie.name && it.domain == cookie.domain && it.path == cookie.path }
                this.cookies += cookie
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> = cookies.filter { it.matches(url) }
}
