package io.github.debugjeff.deaddrop.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A trusted companion device paired in person via QR code.
 *
 * [encryptedRootSecret] holds the shared 32-byte root secret encrypted at rest
 * via AndroidKeyStore; [wrappedVaultKey] holds the device's copy of the vault
 * master key wrapped under `NoteCipher.deriveDeviceWrapKey(rootSecret, id)` so
 * any paired trusted device can unlock vault-tier notes after passing a BLE
 * challenge-response handshake.
 */
@Entity(tableName = "paired_devices")
data class PairedDeviceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val fingerprint: String,
    val encryptedRootSecret: ByteArray,
    val wrappedVaultKey: ByteArray,
    val pairedAt: Long,
    val lastVerifiedAt: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PairedDeviceEntity) return false
        return id == other.id &&
            name == other.name &&
            fingerprint == other.fingerprint &&
            encryptedRootSecret.contentEquals(other.encryptedRootSecret) &&
            wrappedVaultKey.contentEquals(other.wrappedVaultKey) &&
            pairedAt == other.pairedAt &&
            lastVerifiedAt == other.lastVerifiedAt
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + name.hashCode()
        result = 31 * result + fingerprint.hashCode()
        result = 31 * result + encryptedRootSecret.contentHashCode()
        result = 31 * result + wrappedVaultKey.contentHashCode()
        result = 31 * result + pairedAt.hashCode()
        result = 31 * result + (lastVerifiedAt?.hashCode() ?: 0)
        return result
    }
}
