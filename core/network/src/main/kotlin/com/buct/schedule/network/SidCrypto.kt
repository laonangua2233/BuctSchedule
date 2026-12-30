package com.buct.schedule.network

import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * 新版统一身份认证（sidportal）的登录载荷加密。
 *
 * 与登录页 CryptoJS 的配置一致：AES-128 / ECB / PKCS7，
 * 密钥为登录页 `#login-croypto` 输出的 Base64（16 字节），输出也是 Base64。
 */
internal object SidCrypto {
    fun aesEncrypt(plainText: String, keyBase64: String): String? = runCatching {
        val key = Base64.getDecoder().decode(keyBase64.trim())
        require(key.size == 16) { "AES key must be 16 bytes" }
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
        Base64.getEncoder().encodeToString(cipher.doFinal(plainText.toByteArray(Charsets.UTF_8)))
    }.getOrNull()
}
