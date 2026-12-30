package com.buct.schedule.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SidHtmlParserTest {

    private val loginPage = """
        <div style="display: none">
          <p id="current-login-type">corpwechatQr</p>
          <p id="login-croypto">4ZLNw6MlEiLAc0Kc7NnRdA==</p>
          <p id="recaptchaVendor">system</p>
          <p id="login-rule-type">normal</p>
          <p id="login-page-flowkey">598d87f3-c7fd-4eae-86fb-ca99ed780199_ZXlKaGJHY2lPaUpJVXpVeE1p</p>
          <p id="captcha-url"></p>
          <p id="login-error-code"></p>
          <div class="alert alert-danger" id="login-error-msg">
            <span>用户名或密码错误</span>
          </div>
          <div class="showName">短信验证码</div>
        </div>
    """.trimIndent()

    @Test
    fun extractsExecutionAndCryptoKey() {
        assertEquals(
            "598d87f3-c7fd-4eae-86fb-ca99ed780199_ZXlKaGJHY2lPaUpJVXpVeE1p",
            SidHtmlParser.extractFlowKey(loginPage),
        )
        assertEquals("4ZLNw6MlEiLAc0Kc7NnRdA==", SidHtmlParser.extractCryptoKey(loginPage))
    }

    @Test
    fun extractsServerErrorMessageFromNestedSpan() {
        assertEquals("用户名或密码错误", SidHtmlParser.extractLoginError(loginPage))
    }

    @Test
    fun detectsCaptchaRequirement() {
        val html = """<p id="captcha-url">api/captcha/generate/DEFAULT</p>"""
        assertTrue(SidHtmlParser.requiresCaptcha(html))
        assertFalse(SidHtmlParser.requiresCaptcha(loginPage))
        assertFalse(SidHtmlParser.requiresCaptcha("""<p id="captcha-url"></p>"""))
    }

    @Test
    fun ignoresNormalLoginPageWithoutError() {
        val html = """<p id="login-error-msg"></p><p id="captcha-url"></p><div class="showName">短信验证码</div>"""
        assertNull(SidHtmlParser.extractLoginError(html))
        assertFalse(SidHtmlParser.requiresCaptcha(html))
        assertNull(SidHtmlParser.extractFlowKey(html))
    }
}
