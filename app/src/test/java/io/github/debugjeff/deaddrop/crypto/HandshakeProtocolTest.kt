package io.github.debugjeff.deaddrop.crypto

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

class HandshakeProtocolTest {

    private val rootSecret = ByteArray(32).also { SecureRandom().nextBytes(it) }

    @Test
    fun `two devices with the same root secret derive identical keys for the same window`() {
        val deviceA = RollingKeyDerivation(rootSecret)
        val deviceB = RollingKeyDerivation(rootSecret)

        val now = System.currentTimeMillis()
        assertTrue(deviceA.deriveKey(deviceA.currentWindow(now)).contentEquals(deviceB.deriveKey(deviceB.currentWindow(now))))
    }

    @Test
    fun `handshake succeeds between two devices sharing a root secret`() {
        val verifier = HandshakeProtocol(RollingKeyDerivation(rootSecret))
        val prover = HandshakeProtocol(RollingKeyDerivation(rootSecret))

        val challenge = verifier.generateChallenge()
        val response = prover.respond(challenge)

        assertTrue(verifier.verify(challenge, response))
    }

    @Test
    fun `handshake fails when root secrets differ`() {
        val verifier = HandshakeProtocol(RollingKeyDerivation(rootSecret))
        val impostorSecret = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val impostor = HandshakeProtocol(RollingKeyDerivation(impostorSecret))

        val challenge = verifier.generateChallenge()
        val response = impostor.respond(challenge)

        assertFalse(verifier.verify(challenge, response))
    }

    @Test
    fun `handshake fails when the response does not match the challenge`() {
        val verifier = HandshakeProtocol(RollingKeyDerivation(rootSecret))
        val prover = HandshakeProtocol(RollingKeyDerivation(rootSecret))

        val challenge = verifier.generateChallenge()
        val unrelatedResponse = prover.respond(verifier.generateChallenge())

        assertFalse(verifier.verify(challenge, unrelatedResponse))
    }
}
