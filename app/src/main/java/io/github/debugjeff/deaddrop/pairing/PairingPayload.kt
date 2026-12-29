package io.github.debugjeff.deaddrop.pairing

import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID

/**
 * Out-of-band QR pairing payload exchanged once between two devices you own:
 * `deaddrop://pair?v=1&id=<uuid>&name=<deviceName>&secret=<base64url-32B>`
 *
 * Pure JVM (no Android Uri dependency) so encoding, decoding, and fingerprint
 * checks are directly unit-testable.
 */
data class PairingPayload(
    val deviceId: String,
    val deviceName: String,
    val rootSecret: ByteArray,
) {
    val fingerprint: String
        get() = computeFingerprint(rootSecret)

    fun encode(): String {
        val encodedId = URLEncoder.encode(deviceId, Charsets.UTF_8.name())
        val encodedName = URLEncoder.encode(deviceName.trim().ifBlank { "Trusted device" }, Charsets.UTF_8.name())
        val encodedSecret = Base64.getUrlEncoder().withoutPadding().encodeToString(rootSecret)
        return "$SCHEME://$HOST?v=$VERSION&id=$encodedId&name=$encodedName&secret=$encodedSecret"
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PairingPayload) return false
        return deviceId == other.deviceId &&
            deviceName == other.deviceName &&
            rootSecret.contentEquals(other.rootSecret)
    }

    override fun hashCode(): Int {
        var result = deviceId.hashCode()
        result = 31 * result + deviceName.hashCode()
        result = 31 * result + rootSecret.contentHashCode()
        return result
    }

    companion object {
        const val SCHEME = "deaddrop"
        const val HOST = "pair"
        const val VERSION = "1"
        const val SECRET_BYTES = 32
        private val FP_PREFIX = "deaddrop-v1|fingerprint|".toByteArray(Charsets.UTF_8)

        fun createNew(deviceName: String, deviceId: String = UUID.randomUUID().toString()): PairingPayload {
            val secret = ByteArray(SECRET_BYTES).also { SecureRandom().nextBytes(it) }
            return PairingPayload(
                deviceId = deviceId,
                deviceName = deviceName.trim().ifBlank { "Trusted device" },
                rootSecret = secret,
            )
        }

        fun decode(raw: String): PairingPayload? {
            val trimmed = raw.trim()
            val prefix = "$SCHEME://$HOST?"
            if (!trimmed.startsWith(prefix)) return null

            val params = trimmed.removePrefix(prefix)
                .split("&")
                .mapNotNull { part ->
                    val idx = part.indexOf('=')
                    if (idx <= 0) null
                    else part.substring(0, idx) to URLDecoder.decode(part.substring(idx + 1), Charsets.UTF_8.name())
                }
                .toMap()

            if (params["v"] != VERSION) return null
            val id = params["id"]?.takeIf { it.isNotBlank() && it.length <= 64 } ?: return null
            val name = params["name"]?.trim()?.takeIf { it.isNotBlank() }?.take(48) ?: "Trusted device"
            val secretEncoded = params["secret"]?.takeIf { it.isNotBlank() } ?: return null

            val secret = runCatching { Base64.getUrlDecoder().decode(secretEncoded) }.getOrNull() ?: return null
            if (secret.size != SECRET_BYTES) return null

            return PairingPayload(deviceId = id, deviceName = name, rootSecret = secret)
        }

        /** Human-readable short authentication string (4 groups of 4 hex chars). */
        fun computeFingerprint(rootSecret: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(FP_PREFIX + rootSecret)
            return digest.take(8)
                .chunked(2)
                .joinToString(" · ") { pair ->
                    pair.joinToString("") { "%02X".format(it) }
                }
        }
    }
}
