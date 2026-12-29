package io.github.debugjeff.deaddrop.ble

import java.util.UUID

/**
 * BLE GATT protocol constants for DeadDrop's cryptographic proximity handshake.
 *
 * Flow:
 * 1. Companion phone (Prover) advertises [SERVICE_UUID] and hosts a GATT server.
 * 2. Vault phone (Verifier) scans for [SERVICE_UUID], connects, and reads
 *    [DEVICE_ID_CHAR_UUID] to identify which paired device it is talking to.
 * 3. Verifier enables notifications on [RESPONSE_CHAR_UUID] and writes a fresh
 *    32-byte random nonce to [CHALLENGE_CHAR_UUID].
 * 4. Prover computes HMAC-SHA256(derivedRollingKey, challenge) and notifies
 *    [RESPONSE_CHAR_UUID] (also readable as a fallback).
 * 5. Verifier checks the 32-byte response in constant time via HandshakeProtocol.
 */
object BleProtocol {
    val SERVICE_UUID: UUID = UUID.fromString("d3ad0001-7b4e-4c9a-9f12-8b3d1e5f0001")
    val DEVICE_ID_CHAR_UUID: UUID = UUID.fromString("d3ad0002-7b4e-4c9a-9f12-8b3d1e5f0001")
    val CHALLENGE_CHAR_UUID: UUID = UUID.fromString("d3ad0003-7b4e-4c9a-9f12-8b3d1e5f0001")
    val RESPONSE_CHAR_UUID: UUID = UUID.fromString("d3ad0004-7b4e-4c9a-9f12-8b3d1e5f0001")
    val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    const val CHALLENGE_BYTES = 32
    const val RESPONSE_BYTES = 32
    const val HANDSHAKE_TIMEOUT_MS = 10_000L
    const val SCAN_TIMEOUT_MS = 15_000L
    const val PROXIMITY_LEASE_MS = 30_000L

    fun isValidChallenge(bytes: ByteArray?): Boolean = bytes != null && bytes.size == CHALLENGE_BYTES

    fun isValidResponse(bytes: ByteArray?): Boolean = bytes != null && bytes.size == RESPONSE_BYTES

    fun encodeDeviceId(deviceId: String): ByteArray = deviceId.toByteArray(Charsets.UTF_8)

    fun decodeDeviceId(bytes: ByteArray?): String? =
        bytes?.takeIf { it.isNotEmpty() && it.size <= 64 }?.toString(Charsets.UTF_8)?.trim()?.takeIf { it.isNotEmpty() }
}
