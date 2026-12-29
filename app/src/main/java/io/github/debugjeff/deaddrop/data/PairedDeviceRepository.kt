package io.github.debugjeff.deaddrop.data

import io.github.debugjeff.deaddrop.crypto.NoteCipher
import io.github.debugjeff.deaddrop.pairing.PairingPayload
import io.github.debugjeff.deaddrop.security.KeystoreAesCipher
import io.github.debugjeff.deaddrop.security.VaultKeyManager
import io.github.debugjeff.deaddrop.security.VaultLockedException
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

sealed interface RevokeDeviceResult {
    data object Revoked : RevokeDeviceResult
    data object BlockedLastRecoveryMethod : RevokeDeviceResult
}

class PairedDeviceRepository(
    private val dao: PairedDeviceDao,
    private val keyManager: VaultKeyManager,
) {
    fun observeDevices(): Flow<List<PairedDeviceSummary>> =
        dao.observeAll().map { list ->
            if (list.isNotEmpty()) keyManager.markVaultInitialized()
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
     * Persists a newly paired device, wrapping the existing (or first-time) vault
     * master key under the device's derived wrap key. Throws [VaultLockedException]
     * if the vault was already initialized and is currently locked.
     */
    @Throws(VaultLockedException::class)
    suspend fun savePairedDevice(payload: PairingPayload): PairedDeviceSummary = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val hasExisting = dao.getAll().isNotEmpty()
        val vaultKey = keyManager.getOrCreateVaultKeyForEnrollment(hasExistingPairedDevices = hasExisting)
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
                lastVerifiedAt = now,
            )
            dao.upsert(entity)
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

    /**
     * Prevents removing the last remaining vault key wrapper unless a vault
     * recovery passphrase or another paired device exists.
     */
    suspend fun removeDevice(deviceId: String): RevokeDeviceResult = withContext(Dispatchers.IO) {
        val remainingCount = dao.getAll().count { it.id != deviceId }
        val hasPassphrase = keyManager.sessionState.value.hasVaultPassphrase
        if (remainingCount == 0 && !hasPassphrase) {
            return@withContext RevokeDeviceResult.BlockedLastRecoveryMethod
        }
        dao.deleteById(deviceId)
        RevokeDeviceResult.Revoked
    }

    suspend fun wipeAllDevices() = withContext(Dispatchers.IO) {
        dao.deleteAll()
    }
}
