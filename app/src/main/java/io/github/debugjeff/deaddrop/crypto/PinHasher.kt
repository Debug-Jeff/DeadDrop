package io.github.debugjeff.deaddrop.crypto

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Salted PBKDF2-HMAC-SHA256 hashing for secrets a user types in (the
 * app-open PIN, the vault passphrase). Never compared in plaintext:
 * verification re-derives the hash from the candidate and compares in
 * constant time.
 */
object PinHasher {
    private const val ALGORITHM = "PBKDF2WithHmacSHA256"
    // OWASP (2023) baseline for PBKDF2-HMAC-SHA256.
    const val DEFAULT_ITERATIONS = 600_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_SIZE_BYTES = 16

    data class Hashed(val hash: ByteArray, val salt: ByteArray, val iterations: Int = DEFAULT_ITERATIONS)

    fun hash(secret: CharArray, salt: ByteArray = randomSalt(), iterations: Int = DEFAULT_ITERATIONS): Hashed {
        val spec = PBEKeySpec(secret, salt, iterations, KEY_LENGTH_BITS)
        try {
            val factory = SecretKeyFactory.getInstance(ALGORITHM)
            return Hashed(factory.generateSecret(spec).encoded, salt, iterations)
        } finally {
            spec.clearPassword()
        }
    }

    fun verify(secret: CharArray, expected: Hashed): Boolean {
        val candidate = hash(secret, expected.salt, expected.iterations)
        return MessageDigest.isEqual(candidate.hash, expected.hash)
    }

    private fun randomSalt(): ByteArray = ByteArray(SALT_SIZE_BYTES).also { SecureRandom().nextBytes(it) }
}
