package io.github.debugjeff.deaddrop.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import io.github.debugjeff.deaddrop.crypto.HandshakeProtocol
import io.github.debugjeff.deaddrop.crypto.RollingKeyDerivation
import io.github.debugjeff.deaddrop.data.PairedDeviceRepository
import io.github.debugjeff.deaddrop.data.PairedDeviceSecret
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

sealed interface ProximityState {
    data object Idle : ProximityState
    data object Scanning : ProximityState
    data class Handshaking(val deviceLabel: String) : ProximityState
    data class Verified(val deviceName: String, val verifiedAt: Long) : ProximityState
    data class Failed(val message: String) : ProximityState
}

/**
 * Verifier-side BLE proximity scanner and GATT handshake client.
 *
 * Scans exclusively for [BleProtocol.SERVICE_UUID], connects to a discovered
 * companion device, runs [HandshakeProtocol.generateChallenge] ->
 * [HandshakeProtocol.verify] over GATT, and unlocks the vault in memory only
 * if the constant-time HMAC check passes.
 */
@SuppressLint("MissingPermission")
class BleProximityVerifier(
    private val context: Context,
    private val deviceRepository: PairedDeviceRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val bluetoothManager = context.getSystemService(BluetoothManager::class.java)

    private var activeJob: Job? = null
    private var activeGatt: BluetoothGatt? = null

    private val _state = MutableStateFlow<ProximityState>(ProximityState.Idle)
    val state: StateFlow<ProximityState> = _state.asStateFlow()

    fun startVerificationScan() {
        if (!BlePermissions.hasPermissions(context, BlePermissions.verifierPermissions)) {
            _state.value = ProximityState.Failed("Bluetooth scan & connect permissions required")
            return
        }
        val adapter = bluetoothManager?.adapter
        if (adapter == null || !adapter.isEnabled) {
            _state.value = ProximityState.Failed("Turn on Bluetooth to verify a nearby device")
            return
        }
        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            _state.value = ProximityState.Failed("BLE scanning is unavailable on this device")
            return
        }

        cancel()

        activeJob = scope.launch {
            val pairedSecrets = deviceRepository.loadAllSecrets()
            if (pairedSecrets.isEmpty()) {
                _state.value = ProximityState.Failed("Pair a trusted device first")
                return@launch
            }

            try {
                _state.value = ProximityState.Scanning
                val foundDevice = CompletableDeferred<BluetoothDevice>()
                val scanCallback = object : ScanCallback() {
                    override fun onScanResult(callbackType: Int, result: ScanResult) {
                        if (!foundDevice.isCompleted) {
                            foundDevice.complete(result.device)
                        }
                    }

                    override fun onScanFailed(errorCode: Int) {
                        if (!foundDevice.isCompleted) {
                            foundDevice.completeExceptionally(IllegalStateException("BLE scan failed ($errorCode)"))
                        }
                    }
                }

                val filter = ScanFilter.Builder()
                    .setServiceUuid(ParcelUuid(BleProtocol.SERVICE_UUID))
                    .build()
                val settings = ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                    .build()

                scanner.startScan(listOf(filter), settings, scanCallback)
                val target = try {
                    withTimeoutOrNull(BleProtocol.SCAN_TIMEOUT_MS) { foundDevice.await() }
                } catch (e: Exception) {
                    _state.value = ProximityState.Failed(e.message ?: "BLE scan failed")
                    null
                } finally {
                    runCatching { scanner.stopScan(scanCallback) }
                }

                if (target == null) {
                    if (_state.value is ProximityState.Scanning) {
                        _state.value = ProximityState.Failed("No trusted device detected nearby. Make sure Companion Beacon is on.")
                    }
                    return@launch
                }

                runGattHandshake(target, pairedSecrets)
            } finally {
                pairedSecrets.forEach { it.wipe() }
                closeGatt()
            }
        }
    }

    private suspend fun runGattHandshake(
        bluetoothDevice: BluetoothDevice,
        pairedSecrets: List<PairedDeviceSecret>,
    ) {
        _state.value = ProximityState.Handshaking("Nearby device")

        val servicesReady = CompletableDeferred<BluetoothGatt>()
        val deviceIdBytes = CompletableDeferred<ByteArray?>()
        val responseBytes = CompletableDeferred<ByteArray?>()
        val cccdReady = CompletableDeferred<Boolean>()

        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    if (!servicesReady.isCompleted) servicesReady.completeExceptionally(IllegalStateException("GATT error $status"))
                    return
                }
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    gatt.discoverServices()
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    if (!servicesReady.isCompleted) servicesReady.completeExceptionally(IllegalStateException("Disconnected"))
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    servicesReady.complete(gatt)
                } else {
                    servicesReady.completeExceptionally(IllegalStateException("Service discovery failed ($status)"))
                }
            }

            override fun onCharacteristicRead(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray,
                status: Int,
            ) {
                when (characteristic.uuid) {
                    BleProtocol.DEVICE_ID_CHAR_UUID ->
                        if (!deviceIdBytes.isCompleted) deviceIdBytes.complete(if (status == BluetoothGatt.GATT_SUCCESS) value else null)
                    BleProtocol.RESPONSE_CHAR_UUID ->
                        if (!responseBytes.isCompleted) responseBytes.complete(if (status == BluetoothGatt.GATT_SUCCESS) value else null)
                }
            }

            override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
                if (!cccdReady.isCompleted) cccdReady.complete(status == BluetoothGatt.GATT_SUCCESS)
            }

            override fun onCharacteristicChanged(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray,
            ) {
                if (characteristic.uuid == BleProtocol.RESPONSE_CHAR_UUID && !responseBytes.isCompleted) {
                    responseBytes.complete(value)
                }
            }
        }

        val gatt = bluetoothDevice.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
        activeGatt = gatt

        val connectedGatt = withTimeoutOrNull(BleProtocol.HANDSHAKE_TIMEOUT_MS) {
            runCatching { servicesReady.await() }.getOrNull()
        }
        if (connectedGatt == null) {
            _state.value = ProximityState.Failed("Could not connect to nearby DeadDrop device")
            return
        }

        val service = connectedGatt.getService(BleProtocol.SERVICE_UUID)
        if (service == null) {
            _state.value = ProximityState.Failed("Peer does not expose DeadDrop handshake service")
            return
        }

        val deviceIdChar = service.getCharacteristic(BleProtocol.DEVICE_ID_CHAR_UUID)
        val challengeChar = service.getCharacteristic(BleProtocol.CHALLENGE_CHAR_UUID)
        val responseChar = service.getCharacteristic(BleProtocol.RESPONSE_CHAR_UUID)
        if (challengeChar == null || responseChar == null) {
            _state.value = ProximityState.Failed("Incomplete DeadDrop GATT service on peer")
            return
        }

        // Identify the peer if it advertises a matching device ID, otherwise try all paired secrets.
        val peerId = if (deviceIdChar != null && connectedGatt.readCharacteristic(deviceIdChar)) {
            BleProtocol.decodeDeviceId(withTimeoutOrNull(3_000L) { deviceIdBytes.await() })
        } else {
            null
        }

        val candidates = if (peerId != null) {
            pairedSecrets.filter { it.id == peerId }.ifEmpty { pairedSecrets }
        } else {
            pairedSecrets
        }
        _state.value = ProximityState.Handshaking(candidates.first().name)

        // Enable notifications on RESPONSE_CHAR_UUID.
        connectedGatt.setCharacteristicNotification(responseChar, true)
        responseChar.getDescriptor(BleProtocol.CCCD_UUID)?.let { cccd ->
            connectedGatt.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            withTimeoutOrNull(2_000L) { cccdReady.await() }
        }

        // Send fresh 32-byte challenge nonce.
        val primaryProtocol = HandshakeProtocol(RollingKeyDerivation(candidates.first().rootSecret))
        val challenge = primaryProtocol.generateChallenge()
        connectedGatt.writeCharacteristic(
            challengeChar,
            challenge,
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT,
        )

        // Await notification or fall back to direct read.
        val response = withTimeoutOrNull(4_000L) { responseBytes.await() } ?: run {
            if (connectedGatt.readCharacteristic(responseChar)) {
                withTimeoutOrNull(3_000L) { responseBytes.await() }
            } else {
                null
            }
        }

        if (!BleProtocol.isValidResponse(response)) {
            _state.value = ProximityState.Failed("No valid handshake response received")
            return
        }

        val verifiedDevice = candidates.firstOrNull { candidate ->
            HandshakeProtocol(RollingKeyDerivation(candidate.rootSecret)).verify(challenge, response!!)
        }

        if (verifiedDevice != null && deviceRepository.recordVerified(verifiedDevice)) {
            _state.value = ProximityState.Verified(verifiedDevice.name, System.currentTimeMillis())
        } else {
            _state.value = ProximityState.Failed("Cryptographic handshake failed — untrusted device")
        }
    }

    fun resetToIdle() {
        cancel()
        _state.value = ProximityState.Idle
    }

    fun cancel() {
        activeJob?.cancel()
        activeJob = null
        closeGatt()
    }

    private fun closeGatt() {
        runCatching { activeGatt?.disconnect() }
        runCatching { activeGatt?.close() }
        activeGatt = null
    }
}
