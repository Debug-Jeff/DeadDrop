package io.github.debugjeff.deaddrop.crypto

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-JVM AES-256-GCM cipher for encrypting note fields and wrapping vault
 * keys. Uses a fresh 12-byte random IV per call and optional AAD so title
 * ciphertext can never be swapped into content (or across note IDs) without
 * failing authentication.
 */
object NoteCipher {
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val HMAC_ALGORITHM = "HmacSHA256"
    private const val GCM_TAG_BITS = 128
    const val IV_SIZE_BYTES = 12
    const val KEY_SIZE_BYTES = 32
    private val VAULT_KEY_INFO = "deaddrop-v1|vault-wrap".toByteArray(Charsets.UTF_8)
    private val COUNTER = byteArrayOf(0x01)

    data class EncryptedField(val ciphertext: ByteArray, val iv: ByteArray)

    fun generateKey(): ByteArray = ByteArray(KEY_SIZE_BYTES).also { SecureRandom().nextBytes(it) }

    fun encrypt(plaintext: ByteArray, key: ByteArray, aad: ByteArray? = null): EncryptedField {
        require(key.size == KEY_SIZE_BYTES) { "Expected 32-byte AES-256 key" }
        val iv = ByteArray(IV_SIZE_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        if (aad != null) cipher.updateAAD(aad)
        return EncryptedField(ciphertext = cipher.doFinal(plaintext), iv = iv)
    }

    fun decrypt(ciphertext: ByteArray, iv: ByteArray, key: ByteArray, aad: ByteArray? = null): ByteArray {
        require(key.size == KEY_SIZE_BYTES) { "Expected 32-byte AES-256 key" }
        require(iv.size == IV_SIZE_BYTES) { "Expected 12-byte GCM IV" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        if (aad != null) cipher.updateAAD(aad)
        return cipher.doFinal(ciphertext)
    }

    fun encryptText(text: String, key: ByteArray, aad: String? = null): EncryptedField =
        encrypt(text.toByteArray(Charsets.UTF_8), key, aad?.toByteArray(Charsets.UTF_8))

    fun decryptText(ciphertext: ByteArray, iv: ByteArray, key: ByteArray, aad: String? = null): String =
        decrypt(ciphertext, iv, key, aad?.toByteArray(Charsets.UTF_8)).toString(Charsets.UTF_8)

    /** Prepends the 12-byte IV to the ciphertext for compact single-blob storage. */
    fun wrapKey(keyToWrap: ByteArray, wrappingKey: ByteArray, aad: String = "key-wrap"): ByteArray {
        val encrypted = encrypt(keyToWrap, wrappingKey, aad.toByteArray(Charsets.UTF_8))
        return encrypted.iv + encrypted.ciphertext
    }

    fun unwrapKey(wrappedBlob: ByteArray, wrappingKey: ByteArray, aad: String = "key-wrap"): ByteArray {
        require(wrappedBlob.size > IV_SIZE_BYTES) { "Wrapped key blob too short" }
        val iv = wrappedBlob.copyOfRange(0, IV_SIZE_BYTES)
        val ciphertext = wrappedBlob.copyOfRange(IV_SIZE_BYTES, wrappedBlob.size)
        return decrypt(ciphertext, iv, wrappingKey, aad.toByteArray(Charsets.UTF_8))
    }

    /**
     * HKDF-Expand(PRK = rootSecret, info = "deaddrop-v1|vault-wrap" || deviceId, L = 32).
     * Produces a deterministic 256-bit wrapping key bound to a specific paired device.
     */
    fun deriveDeviceWrapKey(rootSecret: ByteArray, deviceId: String): ByteArray {
        val mac = Mac.getInstance(HMAC_ALGORITHM)
        mac.init(SecretKeySpec(rootSecret, HMAC_ALGORITHM))
        val info = VAULT_KEY_INFO + "|".toByteArray(Charsets.UTF_8) + deviceId.toByteArray(Charsets.UTF_8)
        return mac.doFinal(info + COUNTER)
    }

    /** Best-effort zeroization of sensitive key material in memory. */
    fun wipe(vararg arrays: ByteArray?) {
        arrays.forEach { it?.fill(0) }
    }
}
