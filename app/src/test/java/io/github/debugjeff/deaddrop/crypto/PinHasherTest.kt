package io.github.debugjeff.deaddrop.crypto

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinHasherTest {

    // Low iteration count so the test suite stays fast; correctness of the
    // scheme doesn't depend on the iteration count.
    private val testIterations = 100

    @Test
    fun `verify succeeds for the correct pin`() {
        val hashed = PinHasher.hash("1234".toCharArray(), iterations = testIterations)
        assertTrue(PinHasher.verify("1234".toCharArray(), hashed))
    }

    @Test
    fun `verify fails for the wrong pin`() {
        val hashed = PinHasher.hash("1234".toCharArray(), iterations = testIterations)
        assertFalse(PinHasher.verify("4321".toCharArray(), hashed))
    }

    @Test
    fun `same pin hashed twice produces different salts and hashes`() {
        val first = PinHasher.hash("123456".toCharArray(), iterations = testIterations)
        val second = PinHasher.hash("123456".toCharArray(), iterations = testIterations)
        assertFalse(first.salt.contentEquals(second.salt))
        assertFalse(first.hash.contentEquals(second.hash))
    }
}
