package io.github.debugjeff.deaddrop.security

import android.content.Context
import android.os.Build
import android.util.Base64
import io.github.debugjeff.deaddrop.crypto.NoteCipher
import io.github.debugjeff.deaddrop.crypto.PinHasher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.UUID

sealed interface VaultUnlockMethod {
    data class Proximity(val deviceId: String, val deviceName: String, val verifiedAt: Long) : VaultUnlockMethod
    data object Passphrase : VaultUnlockMethod
}

data class VaultSessionState(
    val appUnlocked: Boolean = false,
    val vaultUnlocked: Boolean = false,
    val unlockMethod: VaultUnlockMethod? = null,
    val hasVaultPassphrase: Boolean = false,
    val autoLockOnBackground: Boolean = true,
)

/**
 * Holds active symmetric note keys strictly in memory and zeroes them on lock.
 *
 * Two key tiers mirror [io.github.debugjeff.deaddrop.data.NoteEntity]:
 * - **Standard key**: unlocked once the app-open gate (biometric or PIN) passes.
 * - **Vault key**: unlocked only after a cryptographic BLE handshake with a
 *   paired trusted device (or the optional fallback vault passphrase).
 *
 * On disk, the vault key is never stored in plaintext: it is wrapped under each
 * paired device's derived key (`PairedDeviceEntity.wrappedVaultKey`) and, when
 * configured, wrapped under a PBKDF2-derived passphrase key.
 */
class VaultKeyManager(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile private var standardKey: ByteArray? = null
    @Volatile private var vaultKey: ByteArray? = null

    private val _sessionState = MutableStateFlow(
        VaultSessionState(
            hasVaultPassphrase = prefs.contains(KEY_VAULT_WRAP_PASSPHRASE),
            autoLockOnBackground = prefs.getBoolean(KEY_AUTO_LOCK_BG, true),
        ),
    )
    val sessionState: StateFlow<VaultSessionState> = _sessionState.asStateFlow()

    fun getOrCreateLocalDeviceId(): String {
        prefs.getString(KEY_LOCAL_DEVICE_ID, null)?.let { return it }
        val id = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_LOCAL_DEVICE_ID, id).apply()
        return id
    }

    fun defaultLocalDeviceName(): String {
        val model = Build.MODEL?.trim().orEmpty()
        val manufacturer = Build.MANUFACTURER?.trim().orEmpty()
        return when {
            model.isBlank() -> "DeadDrop Phone"
            manufacturer.isNotBlank() && !model.startsWith(manufacturer, ignoreCase = true) ->
                "${manufacturer.replaceFirstChar { it.uppercase() }} $model"
            else -> model
        }.take(40)
    }

    suspend fun unlockAppSession() = withContext(Dispatchers.IO) {
        val key = loadOrCreateStandardKey()
        synchronized(this@VaultKeyManager) {
            NoteCipher.wipe(standardKey)
            standardKey = key
        }
        _sessionState.value = _sessionState.value.copy(
            appUnlocked = true,
            hasVaultPassphrase = prefs.contains(KEY_VAULT_WRAP_PASSPHRASE),
            autoLockOnBackground = prefs.getBoolean(KEY_AUTO_LOCK_BG, true),
        )
    }

    fun requireStandardKey(): ByteArray? = synchronized(this) { standardKey?.copyOf() }

    fun requireVaultKey(): ByteArray? = synchronized(this) { vaultKey?.copyOf() }

    /**
     * Ensures a vault master key exists in memory (creating one on first use)
     * and returns a copy for wrapping under a newly paired device or passphrase.
     */
    suspend fun getOrCreateVaultKeyForEnrollment(): ByteArray = withContext(Dispatchers.IO) {
        synchronized(this@VaultKeyManager) {
            vaultKey?.let { return@withContext it.copyOf() }
        }
        // If a vault key was already bootstrapped in Keystore (before first device/passphrase),
        // load it; otherwise mint a fresh 256-bit key.
        val existingBootstrap = prefs.getString(KEY_VAULT_BOOTSTRAP, null)
        val key = if (existingBootstrap != null) {
            KeystoreAesCipher.decrypt(Base64.decode(existingBootstrap, Base64.NO_WRAP))
        } else {
            val fresh = NoteCipher.generateKey()
            // Stored in Keystore only until at least one external unwrapper (device or passphrase) exists.
            val encrypted = KeystoreAesCipher.encrypt(fresh)
            prefs.edit().putString(KEY_VAULT_BOOTSTRAP, Base64.encodeToString(encrypted, Base64.NO_WRAP)).apply()
            fresh
        }
        synchronized(this@VaultKeyManager) {
            NoteCipher.wipe(vaultKey)
            vaultKey = key.copyOf()
        }
        key
    }

    /** Once wrapped under a device or passphrase, drop any temporary bootstrap copy. */
    fun clearBootstrapCopyIfPresent() {
        if (prefs.contains(KEY_VAULT_BOOTSTRAP)) {
            prefs.edit().remove(KEY_VAULT_BOOTSTRAP).apply()
        }
    }

    /** Called only after a verified BLE challenge-response handshake succeeds. */
    suspend fun unlockVaultWithDevice(
        deviceId: String,
        deviceName: String,
        rootSecret: ByteArray,
        wrappedVaultKey: ByteArray,
        verifiedAt: Long = System.currentTimeMillis(),
    ): Boolean = withContext(Dispatchers.IO) {
        val wrapKey = NoteCipher.deriveDeviceWrapKey(rootSecret, deviceId)
        try {
            val unwrapped = NoteCipher.unwrapKey(wrappedVaultKey, wrapKey, aad = "device:$deviceId")
            synchronized(this@VaultKeyManager) {
                NoteCipher.wipe(vaultKey)
                vaultKey = unwrapped
            }
            _sessionState.value = _sessionState.value.copy(
                vaultUnlocked = true,
                unlockMethod = VaultUnlockMethod.Proximity(deviceId, deviceName, verifiedAt),
            )
            true
        } catch (_: Exception) {
            false
        } finally {
            NoteCipher.wipe(wrapKey)
        }
    }

    /** Configures or rotates the fallback vault passphrase (independent of the app PIN). */
    suspend fun setVaultPassphrase(passphrase: CharArray) = withContext(Dispatchers.IO) {
        val currentVaultKey = getOrCreateVaultKeyForEnrollment()
        val derived = PinHasher.hash(passphrase)
        try {
            val wrapped = NoteCipher.wrapKey(currentVaultKey, derived.hash, aad = "passphrase-vault")
            val encWrapped = KeystoreAesCipher.encrypt(wrapped)
            val encSalt = KeystoreAesCipher.encrypt(derived.salt)
            prefs.edit()
                .putString(KEY_VAULT_WRAP_PASSPHRASE, Base64.encodeToString(encWrapped, Base64.NO_WRAP))
                .putString(KEY_VAULT_PASSPHRASE_SALT, Base64.encodeToString(encSalt, Base64.NO_WRAP))
                .putInt(KEY_VAULT_PASSPHRASE_ITERATIONS, derived.iterations)
                .apply()
            clearBootstrapCopyIfPresent()
            _sessionState.value = _sessionState.value.copy(
                vaultUnlocked = true,
                unlockMethod = _sessionState.value.unlockMethod ?: VaultUnlockMethod.Passphrase,
                hasVaultPassphrase = true,
            )
        } finally {
            NoteCipher.wipe(currentVaultKey, derived.hash)
        }
    }

    /** Unlocks vault-tier notes using the fallback vault passphrase when no trusted device is nearby. */
    suspend fun unlockVaultWithPassphrase(passphrase: CharArray): Boolean = withContext(Dispatchers.IO) {
        val encWrapped = prefs.getString(KEY_VAULT_WRAP_PASSPHRASE, null) ?: return@withContext false
        val encSalt = prefs.getString(KEY_VAULT_PASSPHRASE_SALT, null) ?: return@withContext false
        val iterations = prefs.getInt(KEY_VAULT_PASSPHRASE_ITERATIONS, PinHasher.DEFAULT_ITERATIONS)

        val salt = KeystoreAesCipher.decrypt(Base64.decode(encSalt, Base64.NO_WRAP))
        val wrapped = KeystoreAesCipher.decrypt(Base64.decode(encWrapped, Base64.NO_WRAP))
        val derived = PinHasher.hash(passphrase, salt = salt, iterations = iterations)
        try {
            val unwrapped = NoteCipher.unwrapKey(wrapped, derived.hash, aad = "passphrase-vault")
            synchronized(this@VaultKeyManager) {
                NoteCipher.wipe(vaultKey)
                vaultKey = unwrapped
            }
            _sessionState.value = _sessionState.value.copy(
                vaultUnlocked = true,
                unlockMethod = VaultUnlockMethod.Passphrase,
            )
            true
        } catch (_: Exception) {
            false
        } finally {
            NoteCipher.wipe(derived.hash, salt, wrapped)
        }
    }

    fun setAutoLockOnBackground(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_LOCK_BG, enabled).apply()
        _sessionState.value = _sessionState.value.copy(autoLockOnBackground = enabled)
    }

    /** Drops the vault key from memory while keeping the app open on standard notes. */
    fun lockVault() {
        synchronized(this) {
            NoteCipher.wipe(vaultKey)
            vaultKey = null
        }
        _sessionState.value = _sessionState.value.copy(
            vaultUnlocked = false,
            unlockMethod = null,
        )
    }

    /** Drops both standard and vault keys from memory (e.g. backgrounding or manual lock). */
    fun lockAll() {
        synchronized(this) {
            NoteCipher.wipe(standardKey, vaultKey)
            standardKey = null
            vaultKey = null
        }
        _sessionState.value = _sessionState.value.copy(
            appUnlocked = false,
            vaultUnlocked = false,
            unlockMethod = null,
        )
    }

    suspend fun wipeAll() = withContext(Dispatchers.IO) {
        lockAll()
        prefs.edit().clear().apply()
        _sessionState.value = VaultSessionState()
    }

    private fun loadOrCreateStandardKey(): ByteArray {
        val stored = prefs.getString(KEY_STANDARD_KEY, null)
        if (stored != null) {
            return KeystoreAesCipher.decrypt(Base64.decode(stored, Base64.NO_WRAP))
        }
        val fresh = NoteCipher.generateKey()
        val encrypted = KeystoreAesCipher.encrypt(fresh)
        prefs.edit().putString(KEY_STANDARD_KEY, Base64.encodeToString(encrypted, Base64.NO_WRAP)).apply()
        return fresh
    }

    private companion object {
        const val PREFS_NAME = "deaddrop_vault_keys"
        const val KEY_LOCAL_DEVICE_ID = "local_device_id"
        const val KEY_STANDARD_KEY = "standard_note_key"
        const val KEY_VAULT_BOOTSTRAP = "vault_key_bootstrap"
        const val KEY_VAULT_WRAP_PASSPHRASE = "vault_wrap_passphrase"
        const val KEY_VAULT_PASSPHRASE_SALT = "vault_passphrase_salt"
        const val KEY_VAULT_PASSPHRASE_ITERATIONS = "vault_passphrase_iterations"
        const val KEY_AUTO_LOCK_BG = "auto_lock_bg"
    }
}
