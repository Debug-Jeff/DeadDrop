package io.github.debugjeff.deaddrop

import android.content.Context
import io.github.debugjeff.deaddrop.ble.BleBeaconServer
import io.github.debugjeff.deaddrop.ble.BleProximityVerifier
import io.github.debugjeff.deaddrop.data.AppDatabase
import io.github.debugjeff.deaddrop.data.NoteRepository
import io.github.debugjeff.deaddrop.data.PairedDeviceRepository
import io.github.debugjeff.deaddrop.security.PinRepository
import io.github.debugjeff.deaddrop.security.VaultKeyManager

/**
 * Lightweight process-wide container keeping single instances of the database,
 * in-memory key manager, repositories, and BLE controllers across navigation
 * destinations and configuration changes.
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
        BleBeaconServer(appContext, pairedDeviceRepository, vaultKeyManager)

    suspend fun wipeAllData() {
        beaconServer.stop()
        proximityVerifier.resetToIdle()
        noteRepository.wipeAllNotes()
        pairedDeviceRepository.wipeAllDevices()
        vaultKeyManager.wipeAll()
        pinRepository.clearAll()
    }

    companion object {
        @Volatile private var instance: DeadDropContainer? = null

        fun getInstance(context: Context): DeadDropContainer =
            instance ?: synchronized(this) {
                instance ?: DeadDropContainer(context.applicationContext).also { instance = it }
            }
    }
}
