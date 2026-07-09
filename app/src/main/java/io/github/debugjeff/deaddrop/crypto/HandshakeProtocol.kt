package io.github.debugjeff.deaddrop.crypto

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Nonce challenge-response handshake proving a paired device is present and
 * holds the same root secret — not just broadcasting nearby. Transport
 * (BLE GATT characteristic writes, etc.) is handled by the caller; this class
 * only deals in bytes.
 */
class HandshakeProtocol(private val keyDerivation: RollingKeyDerivation) {

    /** Verifier side: generate a fresh random challenge to send to the peer. */
    fun generateChallenge(): ByteArray {
        val nonce = ByteArray(NONCE_SIZE_BYTES)
        SecureRandom().nextBytes(nonce)
        return nonce
    }

    /** Prover side: respond to a received challenge with HMAC(currentKey, challenge). */
    fun respond(challenge: ByteArray): ByteArray = hmac(keyDerivation.deriveKey(), challenge)

    /**
     * Verifier side: check the peer's response against candidate keys for the
     * current and previous time window, tolerating small clock drift.
     * Uses a constant-time comparison to avoid leaking key material via timing.
     */
    fun verify(challenge: ByteArray, response: ByteArray): Boolean =
        keyDerivation.candidateKeys().any { key ->
            MessageDigest.isEqual(hmac(key, challenge), response)
        }

    private fun hmac(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance(HMAC_ALGORITHM)
        mac.init(SecretKeySpec(key, HMAC_ALGORITHM))
        return mac.doFinal(data)
    }

    private companion object {
        const val HMAC_ALGORITHM = "HmacSHA256"
        const val NONCE_SIZE_BYTES = 32
    }
}
