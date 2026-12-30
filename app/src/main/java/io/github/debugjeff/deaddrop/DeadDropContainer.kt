package io.github.debugjeff.deaddrop

import android.content.Context
import io.github.debugjeff.deaddrop.ble.BleBeaconServer
import io.github.debugjeff.deaddrop.ble.BleProximityVerifier
import io.github.debugjeff.deaddrop.data.AppDatabase
import io.github.debugjeff.deaddrop.data.NoteRepository
import io.github.debugjeff.deaddrop.data.PairedDeviceRepository
import io.github.debugjeff.deaddrop.security.PinRepository
import io.github.debugjeff.deaddrop.security.VaultKeyManager
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * In-memory draft retained only inside process RAM across rotation or lock/auth
 * transitions — never written to Android SavedInstanceState bundles.
 */
data class InMemoryNoteDraft(
    val noteId: Long?,
    val title: String,
    val content: String,
    val tags: List<String> = emptyList(),
    val requiresProximity: Boolean,
)

/**
 * Lightweight process-wide container keeping single instances of the database,
 * in-memory key manager, repositories, transient drafts, and BLE controllers
 * across navigation destinations and configuration changes.
 */
class DeadDropContainer private constructor(context: Context) {
    private val appContext = context.applicationContext

    val database: AppDatabase = AppDatabase.getInstance(appContext)
    val pinRepository: PinRepository = PinRepository(appContext)
    val vaultKeyManager: VaultKeyManager = VaultKeyManager(appContext)
    val noteRepository: NoteRepository = NoteRepository(database.noteDao(), vaultKeyManager)
    val pairedDeviceRepository: PairedDeviceRepository =
        PairedDeviceRepository(database.pairedDeviceDao(), vaultKeyManager)
    val proximityVerifier: BleProximityVerifier =
        BleProximityVerifier(appContext, pairedDeviceRepository)
    val beaconServer: BleBeaconServer =
        BleBeaconServer(appContext, pairedDeviceRepository)

    @Volatile var activeEditorDraft: InMemoryNoteDraft? = null
    @Volatile private var suppressNextBgLock: Boolean = false

    fun clearEditorDraft() {
        activeEditorDraft = null
    }

    /** Prevents Immediate auto-lock when briefly opening the system SAF file picker. */
    fun suppressNextBackgroundLock() {
        suppressNextBgLock = true
    }

    fun consumeSuppressNextBackgroundLock(): Boolean {
        val current = suppressNextBgLock
        suppressNextBgLock = false
        return current
    }

    /**
     * Runs every wipe step inside [NonCancellable] and clears PIN/data BEFORE
     * clearing vault unlock state so leaving Settings or auth navigation can
     * never interrupt the reset halfway.
     */
    suspend fun wipeAllData() = withContext(NonCancellable) {
        beaconServer.stop()
        proximityVerifier.resetToIdle()
        clearEditorDraft()
        noteRepository.wipeAllNotes()
        pairedDeviceRepository.wipeAllDevices()
        pinRepository.clearAll()
        vaultKeyManager.wipeAll()
    }

    companion object {
        @Volatile private var instance: DeadDropContainer? = null

        fun getInstance(context: Context): DeadDropContainer =
            instance ?: synchronized(this) {
                instance ?: DeadDropContainer(context.applicationContext).also { instance = it }
            }
    }
}
