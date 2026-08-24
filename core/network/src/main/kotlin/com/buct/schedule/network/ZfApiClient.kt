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
import java.math.BigInteger
import java.security.KeyFactory
import java.security.spec.RSAPublicKeySpec
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import javax.crypto.Cipher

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
 * 新版正方教务系统客户端（北京化工大学入口，已按真实登录页校准）。
 *
 * 登录链路与浏览器完全一致：
 *  1. GET  /jwglxt/xtgl/login_slogin.html        取 csrftoken 与全部隐藏字段
 *  2. GET  /jwglxt/xtgl/login_getPublicKey.html  取 RSA 公钥（页面 JS 用 b64tohex + jsbn，
 *     本实现用等价的 PKCS#1 v1.5 加密）
 *  3. POST /jwglxt/xtgl/login_slogin.html?time=…  提交“页面全部隐藏字段 + yhm + mm”
 *  4. 从响应正文中提取教务系统的**真实错误提示**（如“用户名或密码不正确”“验证码”）
 *  5. 直接 POST /jwglxt/kbcx/xskbcx_cxXsKb.html 拉课表 JSON——
 *     只有能取到 kbList 才算登录成功，不再靠 HTML 特征猜测。
 *
 * 若入口前置了统一身份认证(CAS)或出现验证码，直连会失败并给出明确提示，
 * 此时应引导用户走 WebView 授权导入（网页导入走的是学校自己的 JS，天然兼容）。
 */
class ZfApiClient(
    private val baseUrl: String = DEFAULT_BASE_URL,
    client: OkHttpClient = defaultClient(),
) {
    private val http = client

    suspend fun login(username: String, password: String) = withContext(Dispatchers.IO) {
        val loginHtml = get(LOGIN_PATH)
        val csrf = ZfHtmlParser.extractCsrfToken(loginHtml)
            ?: throw ZfAuthException("无法从登录页提取 csrftoken，入口可能已升级，请改用「网页授权导入」")

        val keyJson = get("$LOGIN_KEY_PATH?time=${System.currentTimeMillis()}")
        val key = ZfHtmlParser.extractPublicKey(keyJson)
            ?: throw ZfAuthException("无法获取 RSA 公钥，请改用「网页授权导入」")

        val encrypted = RsaUtil.encrypt(password, key.first, key.second)
            ?: throw ZfAuthException("密码加密失败")

        // 复刻浏览器表单提交：登录页所有隐藏字段 + yhm + mm。
        val form = FormBody.Builder()
        ZfHtmlParser.extractHiddenFields(loginHtml).forEach { (name, value) ->
            if (name.isNotBlank()) form.add(name, value)
        }
        form.add("yhm", username)
        form.add("mm", encrypted)

        val response = postFull("$LOGIN_PATH?time=${System.currentTimeMillis()}", form.build())

        val host = runCatching { response.finalUrl.toHttpUrlOrNull()?.host }.getOrNull()
        if (host != null && host != baseHost) {
            throw ZfAuthException("登录被跳转到统一身份认证($host)，请改用「网页授权导入」")
        }

        val serverMessage = ZfHtmlParser.extractLoginError(response.body)
        if (serverMessage != null) {
            val hint = if (serverMessage.contains("验证码") || serverMessage.contains("次数") || serverMessage.contains("锁定")) {
                "，这种情况请改用「网页授权导入」完成登录"
            } else {
                "（如确认密码无误，请改用「网页授权导入」试试）"
            }
            throw ZfAuthException("教务系统返回：$serverMessage$hint")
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

    private suspend fun get(path: String): String = withContext(Dispatchers.IO) {
        http.newCall(
            Request.Builder().url(baseUrl + path).header("User-Agent", USER_AGENT).get().build(),
        ).execute().use { it.body?.string().orEmpty() }
    }

    private suspend fun post(path: String, body: FormBody): String = postFull(path, body).body

    private suspend fun postFull(path: String, body: FormBody): HttpResponse = withContext(Dispatchers.IO) {
        http.newCall(
            Request.Builder()
                .url(baseUrl + path)
                .header("User-Agent", USER_AGENT)
                .header("Referer", baseUrl + LOGIN_PATH)
                .header(
                    "Accept",
                    "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8",
                )
                .post(body)
                .build(),
        ).execute().use { response ->
            HttpResponse(
                finalUrl = response.request.url.toString(),
                body = response.body?.string().orEmpty(),
            )
        }
    }

    private val baseHost: String? = runCatching { baseUrl.toHttpUrlOrNull()?.host }.getOrNull()

    companion object {
        const val DEFAULT_BASE_URL = "https://jwglxt.buct.edu.cn"
        const val GNMKDM = "N2151"
        const val KBCX_INDEX_PATH = "/jwglxt/kbcx/xskbcx_cxXskbcxIndex.html?gnmkdm=$GNMKDM&layout=default"
        const val KBCX_QUERY_PATH = "/jwglxt/kbcx/xskbcx_cxXsKb.html?gnmkdm=$GNMKDM"
        const val LOGIN_PATH = "/jwglxt/xtgl/login_slogin.html"
        const val LOGIN_KEY_PATH = "/jwglxt/xtgl/login_getPublicKey.html"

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

internal object RsaUtil {
    fun encrypt(plain: String, modulusB64: String, exponentB64: String): String? = runCatching {
        val modulus = BigInteger(1, Base64.getDecoder().decode(modulusB64))
        val exponent = BigInteger(1, Base64.getDecoder().decode(exponentB64))
        val key = KeyFactory.getInstance("RSA")
            .generatePublic(RSAPublicKeySpec(modulus, exponent))
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        Base64.getEncoder().encodeToString(cipher.doFinal(plain.toByteArray(Charsets.UTF_8)))
    }.getOrNull()
}
