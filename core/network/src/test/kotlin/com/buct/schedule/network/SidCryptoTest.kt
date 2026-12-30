package com.buct.schedule.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SidCryptoTest {

    /** 向量由 CryptoJS AES.encrypt(text, Base64.parse(key), {mode: ECB, padding: Pkcs7}) 生成。 */
    @Test
    fun matchesCryptoJsAesEcbVectors() {
        assertEquals(
            "jl6xe7yfyuDLi8idTfzA1/NUyf7oRiL4NnHke5y3zD4=",
            SidCrypto.aesEncrypt("wrong-password-for-probe", "4ZLNw6MlEiLAc0Kc7NnRdA=="),
        )
        assertEquals(
            "A3LiSrhyWwBgBhrTjHX4kg==",
            SidCrypto.aesEncrypt("{}", "4ZLNw6MlEiLAc0Kc7NnRdA=="),
        )
        assertEquals(
            "8GLzlGfonOhyF/E9NbdwGQ==",
            SidCrypto.aesEncrypt("Password123!", "pnOSNdKDnADjwY+Sc9KVXw=="),
        )
    }

    @Test
    fun rejectsInvalidKeys() {
        assertNull(SidCrypto.aesEncrypt("x", "not-base64"))
        assertNull(SidCrypto.aesEncrypt("x", "c2hvcnQ=")) // 5 bytes, not AES-128
    }
}
