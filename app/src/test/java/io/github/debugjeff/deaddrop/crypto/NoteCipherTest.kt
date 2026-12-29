package io.github.debugjeff.deaddrop.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import javax.crypto.AEADBadTagException

class NoteCipherTest {

    @Test
    fun `encryptText and decryptText roundtrip with matching AAD`() {
        val key = NoteCipher.generateKey()
        val plaintext = "Secret rendezvous coordinates — Nairobi 1.2921 S, 36.8219 E"
        val encrypted = NoteCipher.encryptText(plaintext, key, aad = "title")

        val decrypted = NoteCipher.decryptText(encrypted.ciphertext, encrypted.iv, key, aad = "title")
        assertEquals(plaintext, decrypted)
    }

    @Test
    fun `encrypting same text twice produces unique IVs and ciphertexts`() {
        val key = NoteCipher.generateKey()
        val first = NoteCipher.encryptText("same secret", key, aad = "content")
        val second = NoteCipher.encryptText("same secret", key, aad = "content")

        assertFalse(first.iv.contentEquals(second.iv))
        assertFalse(first.ciphertext.contentEquals(second.ciphertext))
    }

    @Test
    fun `decryption fails when AAD does not match`() {
        val key = NoteCipher.generateKey()
        val encrypted = NoteCipher.encryptText("top secret", key, aad = "title")

        try {
            NoteCipher.decryptText(encrypted.ciphertext, encrypted.iv, key, aad = "content")
            fail("Expected AEADBadTagException for mismatched AAD")
        } catch (_: AEADBadTagException) {
            // Expected
        }
    }

    @Test
    fun `decryption fails when ciphertext is tampered with`() {
        val key = NoteCipher.generateKey()
        val encrypted = NoteCipher.encryptText("integrity check", key, aad = "content")
        val tampered = encrypted.ciphertext.copyOf().also { it[0] = (it[0].toInt() xor 0xFF).toByte() }

        try {
            NoteCipher.decryptText(tampered, encrypted.iv, key, aad = "content")
            fail("Expected AEADBadTagException for tampered ciphertext")
        } catch (_: AEADBadTagException) {
            // Expected
        }
    }

    @Test
    fun `wrapKey and unwrapKey roundtrip with derived device wrap key`() {
        val rootSecret = NoteCipher.generateKey()
        val vaultKey = NoteCipher.generateKey()
        val wrapKey = NoteCipher.deriveDeviceWrapKey(rootSecret, "device-alpha")

        val wrapped = NoteCipher.wrapKey(vaultKey, wrapKey, aad = "device:device-alpha")
        val unwrapped = NoteCipher.unwrapKey(wrapped, wrapKey, aad = "device:device-alpha")

        assertArrayEquals(vaultKey, unwrapped)
    }

    @Test
    fun `device wrap keys differ across device IDs`() {
        val rootSecret = NoteCipher.generateKey()
        val keyA = NoteCipher.deriveDeviceWrapKey(rootSecret, "device-a")
        val keyB = NoteCipher.deriveDeviceWrapKey(rootSecret, "device-b")

        assertFalse(keyA.contentEquals(keyB))
    }

    @Test
    fun `wipe zeroes byte arrays in place`() {
        val secret = NoteCipher.generateKey()
        assertTrue(secret.any { it != 0.toByte() })
        NoteCipher.wipe(secret)
        assertTrue(secret.all { it == 0.toByte() })
    }
}
