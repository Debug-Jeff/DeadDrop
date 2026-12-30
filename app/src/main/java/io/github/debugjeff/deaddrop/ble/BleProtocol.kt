package io.github.debugjeff.deaddrop.ble

import java.util.UUID

/**
 * BLE GATT protocol constants and framing helpers for DeadDrop's cryptographic
 * proximity handshake.
 *
 * Wire format for [CHALLENGE_CHAR_UUID]:
 * - Preferred framed format: `[pairingIdLen: 1 byte (1..64)][pairingId UTF-8][32-byte nonce]`
 *   so a companion phone paired with multiple vaults selects the exact shared secret.
 * - Legacy bare format: `[32-byte nonce]` (accepted only if unambiguous).
 */
object BleProtocol {
    val SERVICE_UUID: UUID = UUID.fromString("d3ad0001-7b4e-4c9a-9f12-8b3d1e5f0001")
    val DEVICE_ID_CHAR_UUID: UUID = UUID.fromString("d3ad0002-7b4e-4c9a-9f12-8b3d1e5f0001")
    val CHALLENGE_CHAR_UUID: UUID = UUID.fromString("d3ad0003-7b4e-4c9a-9f12-8b3d1e5f0001")
    val RESPONSE_CHAR_UUID: UUID = UUID.fromString("d3ad0004-7b4e-4c9a-9f12-8b3d1e5f0001")
    val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    const val CHALLENGE_BYTES = 32
    const val RESPONSE_BYTES = 32
    const val MAX_PAIRING_ID_BYTES = 64
    /** 1 (len) + 64 (max pairingId) + 32 (nonce) + 3 (ATT header) = 100 bytes; request 128. */
    const val PREFERRED_MTU = 128
    const val MIN_REQUIRED_MTU = 100
    const val HANDSHAKE_TIMEOUT_MS = 10_000L
    const val SCAN_TIMEOUT_MS = 15_000L
    const val PROXIMITY_LEASE_MS = 30_000L

    data class ChallengeFrame(
        val pairingId: String?,
        val nonce: ByteArray,
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is ChallengeFrame) return false
            return pairingId == other.pairingId && nonce.contentEquals(other.nonce)
        }

        override fun hashCode(): Int = 31 * (pairingId?.hashCode() ?: 0) + nonce.contentHashCode()
    }

    fun isValidChallenge(bytes: ByteArray?): Boolean = decodeChallengeFrame(bytes) != null

    fun isValidResponse(bytes: ByteArray?): Boolean = bytes != null && bytes.size == RESPONSE_BYTES

    fun encodeChallengeFrame(pairingId: String, nonce: ByteArray): ByteArray {
        require(nonce.size == CHALLENGE_BYTES) { "Challenge nonce must be 32 bytes" }
        val idBytes = pairingId.trim().toByteArray(Charsets.UTF_8)
        require(idBytes.isNotEmpty() && idBytes.size <= MAX_PAIRING_ID_BYTES) {
            "Pairing ID must be 1..$MAX_PAIRING_ID_BYTES UTF-8 bytes"
        }
        return byteArrayOf(idBytes.size.toByte()) + idBytes + nonce
    }

    fun decodeChallengeFrame(bytes: ByteArray?): ChallengeFrame? {
        if (bytes == null) return null
        if (bytes.size == CHALLENGE_BYTES) {
            return ChallengeFrame(pairingId = null, nonce = bytes.copyOf())
        }
        if (bytes.size < 2 + CHALLENGE_BYTES) return null
        val idLen = bytes[0].toInt() and 0xFF
        if (idLen !in 1..MAX_PAIRING_ID_BYTES) return null
        if (bytes.size != 1 + idLen + CHALLENGE_BYTES) return null
        val id = bytes.copyOfRange(1, 1 + idLen).toString(Charsets.UTF_8).trim()
        if (id.isEmpty()) return null
        val nonce = bytes.copyOfRange(1 + idLen, bytes.size)
        return ChallengeFrame(pairingId = id, nonce = nonce)
    }

    fun encodeDeviceId(deviceId: String): ByteArray = deviceId.toByteArray(Charsets.UTF_8)

    fun decodeDeviceId(bytes: ByteArray?): String? =
        bytes?.takeIf { it.isNotEmpty() && it.size <= MAX_PAIRING_ID_BYTES }
            ?.toString(Charsets.UTF_8)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
}
