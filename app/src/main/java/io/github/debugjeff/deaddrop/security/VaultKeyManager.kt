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

enum class AutoLockTimeout(val label: String, val millis: Long) {
    Immediate("Immediate", 0L),
    OneMinute("1 min", 60_000L),
    FiveMinutes("5 min", 300_000L),
    FifteenMinutes("15 min", 900_000L),
    Manual("Manual", -1L),
    ;

    companion object {
        fun fromMillis(millis: Long): AutoLockTimeout =
            entries.firstOrNull { it.millis == millis } ?: Immediate
    }
}

sealed interface VaultUnlockMethod {
    data class Proximity(val deviceId: String, val deviceName: String, val verifiedAt: Long) : VaultUnlockMethod
    data object Passphrase : VaultUnlockMethod
}

data class VaultSessionState(
    val appUnlocked: Boolean = false,
    val vaultUnlocked: Boolean = false,
    val unlockMethod: VaultUnlockMethod? = null,
    val isVaultInitialized: Boolean = false,
    val hasVaultPassphrase: Boolean = false,
    val autoLockOnBackground: Boolean = true,
    val autoLockTimeout: AutoLockTimeout = AutoLockTimeout.Immediate,
)

/** Thrown when attempting to add or rotate a vault wrapper while an existing vault is locked. */
class VaultLockedException : IllegalStateException(
    "Unlock your existing vault first before adding a device or changing your recovery passphrase.",
)

/**
 * Holds active symmetric note keys strictly in memory and zeroes them on lock.
 *
 * Security invariants:
 * - Existing vault keys are never silently replaced: adding a second device or
 *   rotating the recovery passphrase requires the existing vault key to be
 *   unlocked in memory first.
 * - A monotonic [sessionGeneration] counter prevents an in-flight PBKDF2 or BLE
 *   unlock from restoring keys after `lockVault()` or `lockAll()` has run.
 */
class VaultKeyManager(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile private var standardKey: ByteArray? = null
    @Volatile private var vaultKey: ByteArray? = null
    private var sessionGeneration: Long = 0L

    private fun readAutoLockTimeout(): AutoLockTimeout {
        if (prefs.contains(KEY_AUTO_LOCK_TIMEOUT_MS)) {
            return AutoLockTimeout.fromMillis(prefs.getLong(KEY_AUTO_LOCK_TIMEOUT_MS, 0L))
        }
        return if (prefs.getBoolean(KEY_AUTO_LOCK_BG, true)) {
            AutoLockTimeout.Immediate
        } else {
            AutoLockTimeout.Manual
        }
    }

    private val _sessionState = MutableStateFlow(
        run {
            val timeout = readAutoLockTimeout()
            VaultSessionState(
                isVaultInitialized = prefs.getBoolean(KEY_VAULT_INITIALIZED, false) ||
                    prefs.contains(KEY_VAULT_WRAP_PASSPHRASE),
                hasVaultPassphrase = prefs.contains(KEY_VAULT_WRAP_PASSPHRASE),
                autoLockOnBackground = timeout != AutoLockTimeout.Manual,
                autoLockTimeout = timeout,
            )
        },
    )
    val sessionState: StateFlow<VaultSessionState> = _sessionState.asStateFlow()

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

    /** Marks the vault as initialized (e.g. if paired devices already exist in Room). */
    fun markVaultInitialized() {
        if (!prefs.getBoolean(KEY_VAULT_INITIALIZED, false)) {
            prefs.edit().putBoolean(KEY_VAULT_INITIALIZED, true).apply()
        }
        synchronized(this) {
            if (!_sessionState.value.isVaultInitialized) {
                _sessionState.value = _sessionState.value.copy(isVaultInitialized = true)
            }
        }
    }

    suspend fun unlockAppSession() = withContext(Dispatchers.IO) {
        val key = loadOrCreateStandardKey()
        val timeout = readAutoLockTimeout()
        synchronized(this@VaultKeyManager) {
            NoteCipher.wipe(standardKey)
            standardKey = key
            sessionGeneration++
            _sessionState.value = _sessionState.value.copy(
                appUnlocked = true,
                isVaultInitialized = prefs.getBoolean(KEY_VAULT_INITIALIZED, false) ||
                    prefs.contains(KEY_VAULT_WRAP_PASSPHRASE),
                hasVaultPassphrase = prefs.contains(KEY_VAULT_WRAP_PASSPHRASE),
                autoLockOnBackground = timeout != AutoLockTimeout.Manual,
                autoLockTimeout = timeout,
            )
        }
    }

    fun requireStandardKey(): ByteArray? = synchronized(this) { standardKey?.copyOf() }

    fun requireVaultKey(): ByteArray? = synchronized(this) { vaultKey?.copyOf() }

    /**
     * Returns a copy of the vault master key for wrapping under a new device or
     * passphrase. Generates a brand-new key ONLY when the vault has never been
     * initialized; otherwise requires the existing vault key to already be
     * unlocked in memory so existing vault notes can never be stranded.
     */
    @Throws(VaultLockedException::class)
    suspend fun getOrCreateVaultKeyForEnrollment(hasExistingPairedDevices: Boolean = false): ByteArray =
        withContext(Dispatchers.IO) {
            synchronized(this@VaultKeyManager) {
                vaultKey?.let { return@withContext it.copyOf() }
                val alreadyInitialized = prefs.getBoolean(KEY_VAULT_INITIALIZED, false) ||
                    prefs.contains(KEY_VAULT_WRAP_PASSPHRASE) ||
                    hasExistingPairedDevices
                if (alreadyInitialized) {
                    if (!prefs.getBoolean(KEY_VAULT_INITIALIZED, false)) {
                        prefs.edit().putBoolean(KEY_VAULT_INITIALIZED, true).apply()
                    }
                    _sessionState.value = _sessionState.value.copy(isVaultInitialized = true)
                    throw VaultLockedException()
                }
                val fresh = NoteCipher.generateKey()
                prefs.edit().putBoolean(KEY_VAULT_INITIALIZED, true).apply()
                vaultKey = fresh.copyOf()
                _sessionState.value = _sessionState.value.copy(isVaultInitialized = true)
                fresh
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
        val capturedGen = synchronized(this@VaultKeyManager) {
            if (!_sessionState.value.appUnlocked) return@withContext false
            sessionGeneration
        }
        val wrapKey = NoteCipher.deriveDeviceWrapKey(rootSecret, deviceId)
        var unwrapped: ByteArray? = null
        try {
            unwrapped = NoteCipher.unwrapKey(wrappedVaultKey, wrapKey, aad = "device:$deviceId")
            synchronized(this@VaultKeyManager) {
                if (sessionGeneration != capturedGen || !_sessionState.value.appUnlocked) {
                    NoteCipher.wipe(unwrapped)
                    return@withContext false
                }
                NoteCipher.wipe(vaultKey)
                vaultKey = unwrapped
                unwrapped = null // ownership transferred
                _sessionState.value = _sessionState.value.copy(
                    vaultUnlocked = true,
                    isVaultInitialized = true,
                    unlockMethod = VaultUnlockMethod.Proximity(deviceId, deviceName, verifiedAt),
                )
            }
            true
        } catch (_: Exception) {
            NoteCipher.wipe(unwrapped)
            false
        } finally {
            NoteCipher.wipe(wrapKey)
        }
    }

    /**
     * Configures or rotates the fallback vault passphrase. Throws
     * [VaultLockedException] if the vault was already initialized and is locked.
     */
    @Throws(VaultLockedException::class)
    suspend fun setVaultPassphrase(
        passphrase: CharArray,
        hasExistingPairedDevices: Boolean = false,
    ) = withContext(Dispatchers.IO) {
        val capturedGen = synchronized(this@VaultKeyManager) {
            if (!_sessionState.value.appUnlocked) throw VaultLockedException()
            sessionGeneration
        }
        val currentVaultKey = getOrCreateVaultKeyForEnrollment(hasExistingPairedDevices)
        val derived = PinHasher.hash(passphrase)
        try {
            val wrapped = NoteCipher.wrapKey(currentVaultKey, derived.hash, aad = "passphrase-vault")
            val encWrapped = KeystoreAesCipher.encrypt(wrapped)
            val encSalt = KeystoreAesCipher.encrypt(derived.salt)
            synchronized(this@VaultKeyManager) {
                if (sessionGeneration != capturedGen || !_sessionState.value.appUnlocked) {
                    throw VaultLockedException()
                }
                prefs.edit()
                    .putBoolean(KEY_VAULT_INITIALIZED, true)
                    .putString(KEY_VAULT_WRAP_PASSPHRASE, Base64.encodeToString(encWrapped, Base64.NO_WRAP))
                    .putString(KEY_VAULT_PASSPHRASE_SALT, Base64.encodeToString(encSalt, Base64.NO_WRAP))
                    .putInt(KEY_VAULT_PASSPHRASE_ITERATIONS, derived.iterations)
                    .apply()
                _sessionState.value = _sessionState.value.copy(
                    vaultUnlocked = true,
                    isVaultInitialized = true,
                    unlockMethod = _sessionState.value.unlockMethod ?: VaultUnlockMethod.Passphrase,
                    hasVaultPassphrase = true,
                )
            }
        } finally {
            NoteCipher.wipe(currentVaultKey, derived.hash)
        }
    }

    /** Unlocks vault-tier notes using the fallback vault passphrase when no trusted device is nearby. */
    suspend fun unlockVaultWithPassphrase(passphrase: CharArray): Boolean = withContext(Dispatchers.IO) {
        val capturedGen = synchronized(this@VaultKeyManager) {
            if (!_sessionState.value.appUnlocked) return@withContext false
            sessionGeneration
        }
        val encWrapped = prefs.getString(KEY_VAULT_WRAP_PASSPHRASE, null) ?: return@withContext false
        val encSalt = prefs.getString(KEY_VAULT_PASSPHRASE_SALT, null) ?: return@withContext false
        val iterations = prefs.getInt(KEY_VAULT_PASSPHRASE_ITERATIONS, PinHasher.DEFAULT_ITERATIONS)

        val salt = KeystoreAesCipher.decrypt(Base64.decode(encSalt, Base64.NO_WRAP))
        val wrapped = KeystoreAesCipher.decrypt(Base64.decode(encWrapped, Base64.NO_WRAP))
        val derived = PinHasher.hash(passphrase, salt = salt, iterations = iterations)
        var unwrapped: ByteArray? = null
        try {
            unwrapped = NoteCipher.unwrapKey(wrapped, derived.hash, aad = "passphrase-vault")
            synchronized(this@VaultKeyManager) {
                if (sessionGeneration != capturedGen || !_sessionState.value.appUnlocked) {
                    NoteCipher.wipe(unwrapped)
                    return@withContext false
                }
                NoteCipher.wipe(vaultKey)
                vaultKey = unwrapped
                unwrapped = null // ownership transferred
                _sessionState.value = _sessionState.value.copy(
                    vaultUnlocked = true,
                    isVaultInitialized = true,
                    unlockMethod = VaultUnlockMethod.Passphrase,
                )
            }
            true
        } catch (_: Exception) {
            NoteCipher.wipe(unwrapped)
            false
        } finally {
            NoteCipher.wipe(derived.hash, salt, wrapped)
        }
    }

    fun setAutoLockOnBackground(enabled: Boolean) {
        setAutoLockTimeout(if (enabled) AutoLockTimeout.Immediate else AutoLockTimeout.Manual)
    }

    fun setAutoLockTimeout(timeout: AutoLockTimeout) {
        prefs.edit()
            .putLong(KEY_AUTO_LOCK_TIMEOUT_MS, timeout.millis)
            .putBoolean(KEY_AUTO_LOCK_BG, timeout != AutoLockTimeout.Manual)
            .apply()
        synchronized(this) {
            _sessionState.value = _sessionState.value.copy(
                autoLockOnBackground = timeout != AutoLockTimeout.Manual,
                autoLockTimeout = timeout,
            )
        }
    }

    /** Drops the vault key from memory while keeping the app open on standard notes. */
    fun lockVault() {
        synchronized(this) {
            sessionGeneration++
            NoteCipher.wipe(vaultKey)
            vaultKey = null
            _sessionState.value = _sessionState.value.copy(
                vaultUnlocked = false,
                unlockMethod = null,
            )
        }
    }

    /** Drops both standard and vault keys from memory (e.g. backgrounding or manual lock). */
    fun lockAll() {
        synchronized(this) {
            sessionGeneration++
            NoteCipher.wipe(standardKey, vaultKey)
            standardKey = null
            vaultKey = null
            _sessionState.value = _sessionState.value.copy(
                appUnlocked = false,
                vaultUnlocked = false,
                unlockMethod = null,
            )
        }
    }

    suspend fun wipeAll() = withContext(Dispatchers.IO) {
        synchronized(this@VaultKeyManager) {
            sessionGeneration++
            NoteCipher.wipe(standardKey, vaultKey)
            standardKey = null
            vaultKey = null
            prefs.edit().clear().commit()
            _sessionState.value = VaultSessionState()
        }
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
        const val KEY_STANDARD_KEY = "standard_note_key"
        const val KEY_VAULT_INITIALIZED = "vault_initialized"
        const val KEY_VAULT_WRAP_PASSPHRASE = "vault_wrap_passphrase"
        const val KEY_VAULT_PASSPHRASE_SALT = "vault_passphrase_salt"
        const val KEY_VAULT_PASSPHRASE_ITERATIONS = "vault_passphrase_iterations"
        const val KEY_AUTO_LOCK_BG = "auto_lock_bg"
        const val KEY_AUTO_LOCK_TIMEOUT_MS = "auto_lock_timeout_ms"
    }
}
