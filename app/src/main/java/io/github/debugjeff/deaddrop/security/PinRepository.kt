package io.github.debugjeff.deaddrop.security

import android.content.Context
import android.util.Base64
import io.github.debugjeff.deaddrop.crypto.PinHasher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min

sealed interface PinVerifyResult {
    data object Success : PinVerifyResult
    data class Wrong(
        val attemptsRemainingBeforeCooldown: Int,
        val attemptsRemainingBeforeWipe: Int? = null,
    ) : PinVerifyResult
    data class Cooldown(
        val remainingMillis: Long,
        val attemptsRemainingBeforeWipe: Int? = null,
    ) : PinVerifyResult
    data object WipeTriggered : PinVerifyResult
}

/**
 * Stores the app-open PIN as a salted PBKDF2 hash, encrypted at rest with
 * [KeystoreAesCipher], never in plaintext. Also enforces progressive lockout
 * cooldowns after consecutive wrong guesses and an optional panic-wipe after
 * [MAX_ATTEMPTS_BEFORE_WIPE] consecutive failures.
 */
class PinRepository(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    suspend fun isPinSet(): Boolean = withContext(Dispatchers.IO) { prefs.contains(KEY_HASH) }

    fun isWipeOnFailedAttemptsEnabled(): Boolean =
        prefs.getBoolean(KEY_WIPE_ON_FAILED, false)

    fun setWipeOnFailedAttempts(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_WIPE_ON_FAILED, enabled).apply()
    }

    suspend fun cooldownRemainingMillis(nowMillis: Long = System.currentTimeMillis()): Long =
        withContext(Dispatchers.IO) {
            val until = prefs.getLong(KEY_LOCKOUT_UNTIL, 0L)
            (until - nowMillis).coerceAtLeast(0L)
        }

    suspend fun setPin(pin: CharArray) = withContext(Dispatchers.IO) {
        val hashed = PinHasher.hash(pin)
        prefs.edit()
            .putString(KEY_HASH, encode(hashed.hash))
            .putString(KEY_SALT, encode(hashed.salt))
            .putInt(KEY_ITERATIONS, hashed.iterations)
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putLong(KEY_LOCKOUT_UNTIL, 0L)
            .apply()
    }

    suspend fun verifyPin(pin: CharArray): Boolean =
        verifyPinWithThrottle(pin) is PinVerifyResult.Success

    suspend fun verifyPinWithThrottle(
        pin: CharArray,
        nowMillis: Long = System.currentTimeMillis(),
    ): PinVerifyResult = withContext(Dispatchers.IO) {
        val lockoutUntil = prefs.getLong(KEY_LOCKOUT_UNTIL, 0L)
        val wipeEnabled = prefs.getBoolean(KEY_WIPE_ON_FAILED, false)
        if (lockoutUntil > nowMillis) {
            val attempts = prefs.getInt(KEY_FAILED_ATTEMPTS, 0)
            val remainingBeforeWipe = if (wipeEnabled) {
                (MAX_ATTEMPTS_BEFORE_WIPE - attempts).coerceAtLeast(0)
            } else {
                null
            }
            return@withContext PinVerifyResult.Cooldown(lockoutUntil - nowMillis, remainingBeforeWipe)
        }

        val hash = prefs.getString(KEY_HASH, null) ?: return@withContext PinVerifyResult.Wrong(0)
        val salt = prefs.getString(KEY_SALT, null) ?: return@withContext PinVerifyResult.Wrong(0)
        val iterations = prefs.getInt(KEY_ITERATIONS, PinHasher.DEFAULT_ITERATIONS)
        val expected = PinHasher.Hashed(decode(hash), decode(salt), iterations)

        if (PinHasher.verify(pin, expected)) {
            prefs.edit()
                .putInt(KEY_FAILED_ATTEMPTS, 0)
                .putLong(KEY_LOCKOUT_UNTIL, 0L)
                .apply()
            PinVerifyResult.Success
        } else {
            val attempts = prefs.getInt(KEY_FAILED_ATTEMPTS, 0) + 1
            if (wipeEnabled && attempts >= MAX_ATTEMPTS_BEFORE_WIPE) {
                prefs.edit().putInt(KEY_FAILED_ATTEMPTS, attempts).commit()
                return@withContext PinVerifyResult.WipeTriggered
            }
            val remainingBeforeWipe = if (wipeEnabled) {
                (MAX_ATTEMPTS_BEFORE_WIPE - attempts).coerceAtLeast(1)
            } else {
                null
            }
            if (attempts >= MAX_ATTEMPTS_BEFORE_COOLDOWN) {
                val multiplier = 1L shl min(attempts - MAX_ATTEMPTS_BEFORE_COOLDOWN, 4)
                val cooldownMs = (BASE_COOLDOWN_MS * multiplier).coerceAtMost(MAX_COOLDOWN_MS)
                prefs.edit()
                    .putInt(KEY_FAILED_ATTEMPTS, attempts)
                    .putLong(KEY_LOCKOUT_UNTIL, nowMillis + cooldownMs)
                    .apply()
                PinVerifyResult.Cooldown(cooldownMs, remainingBeforeWipe)
            } else {
                prefs.edit().putInt(KEY_FAILED_ATTEMPTS, attempts).apply()
                PinVerifyResult.Wrong(MAX_ATTEMPTS_BEFORE_COOLDOWN - attempts, remainingBeforeWipe)
            }
        }
    }

    suspend fun clearAll() = withContext(Dispatchers.IO) {
        prefs.edit().clear().commit()
    }

    private fun encode(bytes: ByteArray): String =
        Base64.encodeToString(KeystoreAesCipher.encrypt(bytes), Base64.NO_WRAP)

    private fun decode(value: String): ByteArray =
        KeystoreAesCipher.decrypt(Base64.decode(value, Base64.NO_WRAP))

    companion object {
        const val MAX_ATTEMPTS_BEFORE_WIPE = 10
        private const val PREFS_NAME = "deaddrop_pin_prefs"
        private const val KEY_HASH = "pin_hash"
        private const val KEY_SALT = "pin_salt"
        private const val KEY_ITERATIONS = "pin_iterations"
        private const val KEY_FAILED_ATTEMPTS = "pin_failed_attempts"
        private const val KEY_LOCKOUT_UNTIL = "pin_lockout_until"
        private const val KEY_WIPE_ON_FAILED = "pin_wipe_on_failed"
        private const val MAX_ATTEMPTS_BEFORE_COOLDOWN = 5
        private const val BASE_COOLDOWN_MS = 30_000L
        private const val MAX_COOLDOWN_MS = 300_000L
    }
}
