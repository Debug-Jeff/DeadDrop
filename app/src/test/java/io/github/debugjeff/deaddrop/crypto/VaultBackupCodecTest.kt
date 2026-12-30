package io.github.debugjeff.deaddrop.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.security.GeneralSecurityException

class VaultBackupCodecTest {

    private val fastIterations = 10_000

    @Test
    fun `encrypt and decrypt archive round-trips notes tags tiers and timestamps`() {
        val notes = listOf(
            BackupNoteRecord(
                title = "Recovery Codes",
                content = "Line 1\nLine 2 · 🔐",
                tags = listOf("keys", "recovery"),
                requiresProximity = true,
                createdAt = 1_700_000_000_000L,
                updatedAt = 1_700_000_500_000L,
            ),
            BackupNoteRecord(
                title = "Groceries",
                content = "• Milk\n• Coffee",
                tags = listOf("personal"),
                requiresProximity = false,
                createdAt = 1_700_001_000_000L,
                updatedAt = 1_700_001_100_000L,
            ),
        )

        val passphrase = "correct-horse-battery".toCharArray()
        val archive = VaultBackupCodec.encryptArchive(notes, passphrase, iterations = fastIterations)
        val restored = VaultBackupCodec.decryptArchive(archive, passphrase)

        assertEquals(notes, restored)
    }

    @Test
    fun `wrong passphrase fails GCM authentication`() {
        val notes = listOf(
            BackupNoteRecord("Secret", "Hidden", listOf("vault"), true, 100L, 200L),
        )
        val archive = VaultBackupCodec.encryptArchive(
            notes = notes,
            passphrase = "right-passphrase".toCharArray(),
            iterations = fastIterations,
        )

        try {
            VaultBackupCodec.decryptArchive(archive, "wrong-passphrase".toCharArray())
            fail("Expected GeneralSecurityException on wrong passphrase")
        } catch (_: GeneralSecurityException) {
            // Expected AEADBadTagException
        }
    }

    @Test
    fun `tampering with header iterations fails GCM AAD check`() {
        val notes = listOf(
            BackupNoteRecord("Title", "Body", emptyList(), false, 1L, 2L),
        )
        val archive = VaultBackupCodec.encryptArchive(
            notes = notes,
            passphrase = "super-secret-pass".toCharArray(),
            iterations = fastIterations,
        )

        // Flip a bit in the iteration count bytes (offsets 6..9)
        val tampered = archive.copyOf()
        tampered[9] = (tampered[9].toInt() xor 0x01).toByte()

        try {
            VaultBackupCodec.decryptArchive(tampered, "super-secret-pass".toCharArray())
            fail("Expected GeneralSecurityException when header is tampered")
        } catch (_: GeneralSecurityException) {
            // Expected because header bytes are authenticated as AAD
        }
    }

    @Test
    fun `encryptArchive produces fresh salt and IV each call`() {
        val notes = listOf(BackupNoteRecord("Same", "Same", listOf("tag"), false, 1L, 1L))
        val pass = "identical-passphrase".toCharArray()
        val a = VaultBackupCodec.encryptArchive(notes, pass, iterations = fastIterations)
        val b = VaultBackupCodec.encryptArchive(notes, pass, iterations = fastIterations)
        assertTrue(a.size == b.size)
        assertNotEquals(a.toList(), b.toList())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `short passphrase is rejected`() {
        VaultBackupCodec.encryptArchive(emptyList(), "short".toCharArray(), iterations = fastIterations)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `non-deaddrop file magic is rejected`() {
        val garbage = ByteArray(128) { 0x42 }
        VaultBackupCodec.decryptArchive(garbage, "valid-passphrase".toCharArray())
    }
}
