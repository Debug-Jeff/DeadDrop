package io.github.debugjeff.deaddrop.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A note, encrypted at rest. Title and content are stored as ciphertext with
 * their own IVs, decrypted in memory once the root secret is unlocked.
 *
 * [requiresProximity] marks a note as vault-tier: even after the app-open
 * gate (biometric/PIN) unlocks the root secret, vault-tier content also
 * needs a successful BLE handshake with a paired device before it decrypts,
 * falling back to a separate vault passphrase if no device is nearby.
 */
@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val encryptedTitle: ByteArray,
    val titleIv: ByteArray,
    val encryptedContent: ByteArray,
    val contentIv: ByteArray,
    val encryptedTags: ByteArray? = null,
    val tagsIv: ByteArray? = null,
    val requiresProximity: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)
