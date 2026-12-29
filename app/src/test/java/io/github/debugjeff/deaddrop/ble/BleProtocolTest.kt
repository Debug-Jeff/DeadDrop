package io.github.debugjeff.deaddrop.ble

import io.github.debugjeff.deaddrop.crypto.HandshakeProtocol
import io.github.debugjeff.deaddrop.crypto.NoteCipher
import io.github.debugjeff.deaddrop.crypto.RollingKeyDerivation
import io.github.debugjeff.deaddrop.pairing.PairingPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BleProtocolTest {

    @Test
    fun `validates exact challenge and response lengths`() {
        assertTrue(BleProtocol.isValidChallenge(ByteArray(32)))
        assertFalse(BleProtocol.isValidChallenge(ByteArray(31)))
        assertFalse(BleProtocol.isValidChallenge(null))

        assertTrue(BleProtocol.isValidResponse(ByteArray(32)))
        assertFalse(BleProtocol.isValidResponse(ByteArray(16)))
        assertFalse(BleProtocol.isValidResponse(null))
    }

    @Test
    fun `device ID roundtrips and rejects invalid sizes`() {
        val encoded = BleProtocol.encodeDeviceId("device-uuid-001")
        assertEquals("device-uuid-001", BleProtocol.decodeDeviceId(encoded))
        assertNull(BleProtocol.decodeDeviceId(ByteArray(0)))
        assertNull(BleProtocol.decodeDeviceId(ByteArray(65) { 'a'.code.toByte() }))
    }

    @Test
    fun `end-to-end QR pairing, BLE challenge-response, and vault note decryption`() {
        // 1. Device A creates a QR pairing payload; Device B scans and decodes it.
        val payload = PairingPayload.createNew(deviceName = "Pixel Backup")
        val scanned = PairingPayload.decode(payload.encode())!!

        // 2. Device A creates a vault master key, encrypts a vault note, and wraps the key for Device B.
        val vaultKey = NoteCipher.generateKey()
        val encryptedTitle = NoteCipher.encryptText("Seed phrase", vaultKey, aad = "deaddrop-note-title")
        val wrapKey = NoteCipher.deriveDeviceWrapKey(payload.rootSecret, payload.deviceId)
        val wrappedVaultKey = NoteCipher.wrapKey(vaultKey, wrapKey, aad = "device:${payload.deviceId}")

        // 3. Over BLE, Verifier (Device A) challenges Prover (Device B).
        val verifier = HandshakeProtocol(RollingKeyDerivation(payload.rootSecret))
        val prover = HandshakeProtocol(RollingKeyDerivation(scanned.rootSecret))
        val challenge = verifier.generateChallenge()
        assertTrue(BleProtocol.isValidChallenge(challenge))

        val response = prover.respond(challenge)
        assertTrue(BleProtocol.isValidResponse(response))
        assertTrue(verifier.verify(challenge, response))

        // 4. After verification passes, Device A unwraps the vault key and decrypts the note in memory.
        val recoveredVaultKey = NoteCipher.unwrapKey(
            wrappedVaultKey,
            NoteCipher.deriveDeviceWrapKey(payload.rootSecret, payload.deviceId),
            aad = "device:${payload.deviceId}",
        )
        val decryptedTitle = NoteCipher.decryptText(
            encryptedTitle.ciphertext,
            encryptedTitle.iv,
            recoveredVaultKey,
            aad = "deaddrop-note-title",
        )
        assertEquals("Seed phrase", decryptedTitle)
    }
}
