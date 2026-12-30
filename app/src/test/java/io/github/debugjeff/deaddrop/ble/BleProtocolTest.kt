package io.github.debugjeff.deaddrop.ble

import io.github.debugjeff.deaddrop.crypto.HandshakeProtocol
import io.github.debugjeff.deaddrop.crypto.NoteCipher
import io.github.debugjeff.deaddrop.crypto.RollingKeyDerivation
import io.github.debugjeff.deaddrop.pairing.PairingPayload
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
    fun `challenge frame roundtrips pairingId and 32-byte nonce and rejects malformed frames`() {
        val nonce = ByteArray(32) { it.toByte() }
        val encoded = BleProtocol.encodeChallengeFrame("pair-uuid-42", nonce)
        val decoded = BleProtocol.decodeChallengeFrame(encoded)

        assertNotNull(decoded)
        assertEquals("pair-uuid-42", decoded!!.pairingId)
        assertArrayEquals(nonce, decoded.nonce)

        // Truncated frame must be rejected.
        assertNull(BleProtocol.decodeChallengeFrame(encoded.copyOf(encoded.size - 1)))
        // Declared length mismatch must be rejected.
        val badLen = encoded.copyOf().also { it[0] = 99.toByte() }
        assertNull(BleProtocol.decodeChallengeFrame(badLen))
    }

    @Test
    fun `device ID roundtrips and rejects invalid sizes`() {
        val encoded = BleProtocol.encodeDeviceId("device-uuid-001")
        assertEquals("device-uuid-001", BleProtocol.decodeDeviceId(encoded))
        assertNull(BleProtocol.decodeDeviceId(ByteArray(0)))
        assertNull(BleProtocol.decodeDeviceId(ByteArray(65) { 'a'.code.toByte() }))
    }

    @Test
    fun `end-to-end multi-pairing BLE challenge routing and vault note decryption`() {
        // Companion phone B is paired with both vault A and vault C using distinct pairing IDs.
        val pairingA = PairingPayload.createNew(deviceName = "Vault A")
        val pairingC = PairingPayload.createNew(deviceName = "Vault C")
        val companionSecrets = mapOf(
            pairingA.deviceId to PairingPayload.decode(pairingA.encode())!!.rootSecret,
            pairingC.deviceId to PairingPayload.decode(pairingC.encode())!!.rootSecret,
        )

        // Vault A encrypts a note and wraps its vault key under pairingA.
        val vaultKey = NoteCipher.generateKey()
        val encryptedTitle = NoteCipher.encryptText("Seed phrase", vaultKey, aad = "deaddrop-note-title")
        val wrapKey = NoteCipher.deriveDeviceWrapKey(pairingA.rootSecret, pairingA.deviceId)
        val wrappedVaultKey = NoteCipher.wrapKey(vaultKey, wrapKey, aad = "device:${pairingA.deviceId}")

        // Vault A sends a framed challenge carrying pairingA.deviceId so B picks A's secret (not C's).
        val verifierA = HandshakeProtocol(RollingKeyDerivation(pairingA.rootSecret))
        val challenge = verifierA.generateChallenge()
        val wireFrame = BleProtocol.encodeChallengeFrame(pairingA.deviceId, challenge)
        val decodedFrame = BleProtocol.decodeChallengeFrame(wireFrame)!!

        val selectedSecret = companionSecrets[decodedFrame.pairingId]!!
        val response = HandshakeProtocol(RollingKeyDerivation(selectedSecret)).respond(decodedFrame.nonce)
        assertTrue(BleProtocol.isValidResponse(response))
        assertTrue(verifierA.verify(challenge, response))

        // After verification passes, Vault A unwraps the vault key and decrypts the note.
        val recoveredVaultKey = NoteCipher.unwrapKey(
            wrappedVaultKey,
            NoteCipher.deriveDeviceWrapKey(pairingA.rootSecret, pairingA.deviceId),
            aad = "device:${pairingA.deviceId}",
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
