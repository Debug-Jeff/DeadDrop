package io.github.debugjeff.deaddrop.crypto

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Plaintext record serialized inside an encrypted `.deaddrop` backup archive. */
data class BackupNoteRecord(
    val title: String,
    val content: String,
    val tags: List<String>,
    val requiresProximity: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
)

/**
 * Pure-JVM authenticated encrypted backup codec (`.deaddrop` archive).
 *
 * Binary wire format:
 * ```
 * [4 bytes]  Magic: "DDVB"
 * [2 bytes]  Format version (unsigned big-endian, currently 1)
 * [4 bytes]  PBKDF2 iteration count (big-endian int)
 * [16 bytes] Random salt
 * [12 bytes] Random AES-GCM IV
 * [N bytes]  AES-256-GCM ciphertext + 16-byte authentication tag
 *            AAD = the first 26 header bytes (magic || version || iterations || salt)
 * ```
 *
 * Encrypting with AAD over the header prevents downgrade attacks (e.g., tampering
 * with iteration count or format version). All keys and passphrases are wiped
 * from memory before returning.
 */
object VaultBackupCodec {
    private val MAGIC = byteArrayOf('D'.code.toByte(), 'D'.code.toByte(), 'V'.code.toByte(), 'B'.code.toByte())
    private const val FORMAT_VERSION = 1
    private const val SALT_BYTES = 16
    private const val HEADER_BYTES = 4 + 2 + 4 + SALT_BYTES // 26 bytes
    private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
    const val DEFAULT_ITERATIONS = 600_000
    const val MIN_PASSPHRASE_LENGTH = 8
    private const val MAX_NOTES = 10_000
    private const val MAX_STRING_BYTES = 1_048_576 // 1 MiB safety cap per field

    fun encryptArchive(
        notes: List<BackupNoteRecord>,
        passphrase: CharArray,
        iterations: Int = DEFAULT_ITERATIONS,
    ): ByteArray {
        require(passphrase.size >= MIN_PASSPHRASE_LENGTH) {
            "Backup passphrase must be at least $MIN_PASSPHRASE_LENGTH characters"
        }
        require(iterations in 10_000..2_000_000) { "Invalid PBKDF2 iteration count" }
        require(notes.size <= MAX_NOTES) { "Archive exceeds maximum note count" }

        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val header = ByteArrayOutputStream(HEADER_BYTES).apply {
            DataOutputStream(this).use { out ->
                out.write(MAGIC)
                out.writeShort(FORMAT_VERSION)
                out.writeInt(iterations)
                out.write(salt)
            }
        }.toByteArray()

        val payload = encodePayload(notes)
        val key = deriveKey(passphrase, salt, iterations)
        return try {
            val encrypted = NoteCipher.encrypt(payload, key, aad = header)
            ByteArrayOutputStream(header.size + encrypted.iv.size + encrypted.ciphertext.size).apply {
                write(header)
                write(encrypted.iv)
                write(encrypted.ciphertext)
            }.toByteArray()
        } finally {
            NoteCipher.wipe(key, payload)
        }
    }

    @Throws(IllegalArgumentException::class, GeneralSecurityException::class)
    fun decryptArchive(archiveBytes: ByteArray, passphrase: CharArray): List<BackupNoteRecord> {
        require(archiveBytes.size > HEADER_BYTES + NoteCipher.IV_SIZE_BYTES + 16) {
            "Not a valid DeadDrop backup file"
        }
        val header = archiveBytes.copyOfRange(0, HEADER_BYTES)
        val headerIn = DataInputStream(ByteArrayInputStream(header))
        val magic = ByteArray(4)
        headerIn.readFully(magic)
        require(magic.contentEquals(MAGIC)) { "Not a DeadDrop backup file" }

        val version = headerIn.readUnsignedShort()
        require(version == FORMAT_VERSION) { "Unsupported backup version: $version" }

        val iterations = headerIn.readInt()
        require(iterations in 10_000..2_000_000) { "Invalid backup KDF parameters" }

        val salt = ByteArray(SALT_BYTES)
        headerIn.readFully(salt)

        val iv = archiveBytes.copyOfRange(HEADER_BYTES, HEADER_BYTES + NoteCipher.IV_SIZE_BYTES)
        val ciphertext = archiveBytes.copyOfRange(HEADER_BYTES + NoteCipher.IV_SIZE_BYTES, archiveBytes.size)

        val key = deriveKey(passphrase, salt, iterations)
        var plaintext: ByteArray? = null
        return try {
            plaintext = NoteCipher.decrypt(ciphertext, iv, key, aad = header)
            decodePayload(plaintext)
        } finally {
            NoteCipher.wipe(key, plaintext)
        }
    }

    private fun deriveKey(passphrase: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(passphrase, salt, iterations, NoteCipher.KEY_SIZE_BYTES * 8)
        return try {
            SecretKeyFactory.getInstance(PBKDF2_ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun encodePayload(notes: List<BackupNoteRecord>): ByteArray {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            out.writeInt(notes.size)
            for (note in notes) {
                writeString(out, note.title)
                writeString(out, note.content)
                out.writeBoolean(note.requiresProximity)
                out.writeLong(note.createdAt)
                out.writeLong(note.updatedAt)
                val normalized = TagCodec.normalizeTags(note.tags)
                out.writeInt(normalized.size)
                for (tag in normalized) {
                    writeString(out, tag)
                }
            }
        }
        return baos.toByteArray()
    }

    private fun decodePayload(bytes: ByteArray): List<BackupNoteRecord> {
        val input = DataInputStream(ByteArrayInputStream(bytes))
        val count = input.readInt()
        require(count in 0..MAX_NOTES) { "Corrupt backup note count" }
        val result = ArrayList<BackupNoteRecord>(count)
        repeat(count) {
            val title = readString(input)
            val content = readString(input)
            val requiresProximity = input.readBoolean()
            val createdAt = input.readLong()
            val updatedAt = input.readLong()
            val tagCount = input.readInt()
            require(tagCount in 0..TagCodec.MAX_TAGS_PER_NOTE) { "Corrupt tag count" }
            val tags = ArrayList<String>(tagCount)
            repeat(tagCount) { tags.add(readString(input)) }
            result.add(
                BackupNoteRecord(
                    title = title,
                    content = content,
                    tags = TagCodec.normalizeTags(tags),
                    requiresProximity = requiresProximity,
                    createdAt = createdAt,
                    updatedAt = updatedAt,
                ),
            )
        }
        return result
    }

    private fun writeString(out: DataOutputStream, value: String) {
        val encoded = value.toByteArray(Charsets.UTF_8)
        require(encoded.size <= MAX_STRING_BYTES) { "Field exceeds maximum backup size" }
        out.writeInt(encoded.size)
        out.write(encoded)
    }

    private fun readString(input: DataInputStream): String {
        val length = input.readInt()
        require(length in 0..MAX_STRING_BYTES) { "Corrupt string length in backup" }
        val bytes = ByteArray(length)
        input.readFully(bytes)
        return bytes.toString(Charsets.UTF_8)
    }
}
