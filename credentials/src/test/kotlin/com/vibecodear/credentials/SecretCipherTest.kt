package com.vibecodear.credentials

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import javax.crypto.AEADBadTagException
import javax.crypto.KeyGenerator

class SecretCipherTest {
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val cipher = SecretCipher { key }

    @Test fun `round trip`() {
        assertEquals("ghp_secreto", cipher.decrypt(cipher.encrypt("ghp_secreto")))
    }

    @Test fun `ciphertext hides the value and differs per encryption`() {
        val a = cipher.encrypt("ghp_secreto")
        assertFalse(String(a, Charsets.ISO_8859_1).contains("ghp_secreto"))
        assertFalse(a.contentEquals(cipher.encrypt("ghp_secreto")))
    }

    @Test(expected = AEADBadTagException::class)
    fun `tampering is detected`() {
        val a = cipher.encrypt("ghp_secreto")
        a[a.size - 1] = (a[a.size - 1].toInt() xor 1).toByte()
        cipher.decrypt(a)
    }
}
