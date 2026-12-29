package io.github.debugjeff.deaddrop.pairing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingPayloadTest {

    @Test
    fun `encode and decode roundtrip preserves device ID, name, and 32-byte secret`() {
        val original = PairingPayload.createNew(deviceName = "Pixel 9 Pro (Work)", deviceId = "dev-1234")
        val encoded = original.encode()
        val decoded = PairingPayload.decode(encoded)

        assertNotNull(decoded)
        assertEquals(original, decoded)
        assertEquals(original.fingerprint, decoded!!.fingerprint)
    }

    @Test
    fun `decode rejects malformed schemes, versions, and short secrets`() {
        assertNull(PairingPayload.decode("https://example.com/pair"))
        assertNull(PairingPayload.decode("deaddrop://pair?v=2&id=abc&name=Phone&secret=AAAA"))
        assertNull(PairingPayload.decode("deaddrop://pair?v=1&id=abc&name=Phone&secret=short"))
        assertNull(PairingPayload.decode("deaddrop://pair?v=1&id=&name=Phone&secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"))
        assertNull(PairingPayload.decode(""))
    }

    @Test
    fun `fingerprint is formatted as 4 hex groups and differs across secrets`() {
        val first = PairingPayload.createNew("Phone A")
        val second = PairingPayload.createNew("Phone B")

        assertTrue(first.fingerprint.matches(Regex("^[0-9A-F]{4} · [0-9A-F]{4} · [0-9A-F]{4} · [0-9A-F]{4}$")))
        assertNotEquals(first.fingerprint, second.fingerprint)
    }
}
