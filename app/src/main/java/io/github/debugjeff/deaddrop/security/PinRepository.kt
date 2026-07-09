package io.github.debugjeff.deaddrop.security

import android.content.Context
import android.util.Base64
import io.github.debugjeff.deaddrop.crypto.PinHasher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Stores the app-open PIN as a salted PBKDF2 hash, encrypted at rest with
 * [KeystoreAesCipher], never in plaintext. This PIN is distinct from the
 * device's OS lock PIN and from the vault passphrase: it only gates the
 * app-open fallback when biometric auth fails or is unavailable.
 *
 * All operations are suspend functions dispatched to [Dispatchers.IO]:
 * PBKDF2 at [PinHasher.DEFAULT_ITERATIONS] iterations and Keystore key
 * generation both take real time (hundreds of ms or more), too long to run
 * on the main thread without risking jank or an ANR.
 */
class PinRepository(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    suspend fun isPinSet(): Boolean = withContext(Dispatchers.IO) { prefs.contains(KEY_HASH) }

    suspend fun setPin(pin: CharArray) = withContext(Dispatchers.IO) {
        val hashed = PinHasher.hash(pin)
        prefs.edit()
            .putString(KEY_HASH, encode(hashed.hash))
            .putString(KEY_SALT, encode(hashed.salt))
            .putInt(KEY_ITERATIONS, hashed.iterations)
            .apply()
    }

    suspend fun verifyPin(pin: CharArray): Boolean = withContext(Dispatchers.IO) {
        val hash = prefs.getString(KEY_HASH, null) ?: return@withContext false
        val salt = prefs.getString(KEY_SALT, null) ?: return@withContext false
        val iterations = prefs.getInt(KEY_ITERATIONS, PinHasher.DEFAULT_ITERATIONS)
        val expected = PinHasher.Hashed(decode(hash), decode(salt), iterations)
        PinHasher.verify(pin, expected)
    }

    private fun encode(bytes: ByteArray): String =
        Base64.encodeToString(KeystoreAesCipher.encrypt(bytes), Base64.NO_WRAP)

    private fun decode(value: String): ByteArray =
        KeystoreAesCipher.decrypt(Base64.decode(value, Base64.NO_WRAP))

    private companion object {
        const val PREFS_NAME = "deaddrop_pin_prefs"
        const val KEY_HASH = "pin_hash"
        const val KEY_SALT = "pin_salt"
        const val KEY_ITERATIONS = "pin_iterations"
    }
}
