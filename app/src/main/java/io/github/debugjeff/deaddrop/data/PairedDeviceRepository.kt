package io.github.debugjeff.deaddrop.data

import io.github.debugjeff.deaddrop.crypto.NoteCipher
import io.github.debugjeff.deaddrop.pairing.PairingPayload
import io.github.debugjeff.deaddrop.security.KeystoreAesCipher
import io.github.debugjeff.deaddrop.security.VaultKeyManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** UI-safe summary of a paired device — never exposes the root secret. */
data class PairedDeviceSummary(
    val id: String,
    val name: String,
    val fingerprint: String,
    val pairedAt: Long,
    val lastVerifiedAt: Long?,
)

/** Transient secret holder used strictly inside BLE handshake/beacon operations. */
data class PairedDeviceSecret(
    val id: String,
    val name: String,
    val rootSecret: ByteArray,
    val wrappedVaultKey: ByteArray,
) {
    fun wipe() {
        NoteCipher.wipe(rootSecret)
    }
}

class PairedDeviceRepository(
    private val dao: PairedDeviceDao,
    private val keyManager: VaultKeyManager,
) {
    fun observeDevices(): Flow<List<PairedDeviceSummary>> =
        dao.observeAll().map { list ->
            list.map {
                PairedDeviceSummary(
                    id = it.id,
                    name = it.name,
                    fingerprint = it.fingerprint,
                    pairedAt = it.pairedAt,
                    lastVerifiedAt = it.lastVerifiedAt,
                )
            }
        }

    suspend fun hasPairedDevices(): Boolean = withContext(Dispatchers.IO) { dao.getAll().isNotEmpty() }

    /**
     * Persists a newly paired device (from QR scan or QR host confirmation),
     * wrapping the vault master key under the device's derived wrap key so this
     * device can unlock vault-tier notes after passing a BLE handshake.
     */
    suspend fun savePairedDevice(payload: PairingPayload): PairedDeviceSummary = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val vaultKey = keyManager.getOrCreateVaultKeyForEnrollment()
        val deviceWrapKey = NoteCipher.deriveDeviceWrapKey(payload.rootSecret, payload.deviceId)
        try {
            val wrappedVaultKey = NoteCipher.wrapKey(vaultKey, deviceWrapKey, aad = "device:${payload.deviceId}")
            val encryptedRootSecret = KeystoreAesCipher.encrypt(payload.rootSecret)
            val entity = PairedDeviceEntity(
                id = payload.deviceId,
                name = payload.deviceName.trim().ifBlank { "Trusted device" },
                fingerprint = payload.fingerprint,
                encryptedRootSecret = encryptedRootSecret,
                wrappedVaultKey = wrappedVaultKey,
                pairedAt = now,
                lastVerifiedAt = null,
            )
            dao.upsert(entity)
            keyManager.clearBootstrapCopyIfPresent()
            // Unlock the vault immediately for this freshly verified in-person pairing session.
            keyManager.unlockVaultWithDevice(
                deviceId = entity.id,
                deviceName = entity.name,
                rootSecret = payload.rootSecret,
                wrappedVaultKey = wrappedVaultKey,
                verifiedAt = now,
            )
            PairedDeviceSummary(
                id = entity.id,
                name = entity.name,
                fingerprint = entity.fingerprint,
                pairedAt = entity.pairedAt,
                lastVerifiedAt = now,
            )
        } finally {
            NoteCipher.wipe(vaultKey, deviceWrapKey)
        }
    }

    suspend fun loadSecretById(deviceId: String): PairedDeviceSecret? = withContext(Dispatchers.IO) {
        val entity = dao.getById(deviceId) ?: return@withContext null
        runCatching {
            PairedDeviceSecret(
                id = entity.id,
                name = entity.name,
                rootSecret = KeystoreAesCipher.decrypt(entity.encryptedRootSecret),
                wrappedVaultKey = entity.wrappedVaultKey,
            )
        }.getOrNull()
    }

    suspend fun loadAllSecrets(): List<PairedDeviceSecret> = withContext(Dispatchers.IO) {
        dao.getAll().mapNotNull { entity ->
            runCatching {
                PairedDeviceSecret(
                    id = entity.id,
                    name = entity.name,
                    rootSecret = KeystoreAesCipher.decrypt(entity.encryptedRootSecret),
                    wrappedVaultKey = entity.wrappedVaultKey,
                )
            }.getOrNull()
        }
    }

    suspend fun recordVerified(device: PairedDeviceSecret): Boolean {
        val now = System.currentTimeMillis()
        val unlocked = keyManager.unlockVaultWithDevice(
            deviceId = device.id,
            deviceName = device.name,
            rootSecret = device.rootSecret,
            wrappedVaultKey = device.wrappedVaultKey,
            verifiedAt = now,
        )
        if (unlocked) {
            withContext(Dispatchers.IO) { dao.updateLastVerified(device.id, now) }
        }
        return unlocked
    }

    suspend fun removeDevice(deviceId: String) = withContext(Dispatchers.IO) {
        dao.deleteById(deviceId)
    }

    suspend fun wipeAllDevices() = withContext(Dispatchers.IO) {
        dao.deleteAll()
    }
}
