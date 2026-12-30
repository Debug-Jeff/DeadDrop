package io.github.debugjeff.deaddrop.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.content.Context
import android.os.ParcelUuid
import io.github.debugjeff.deaddrop.crypto.HandshakeProtocol
import io.github.debugjeff.deaddrop.crypto.RollingKeyDerivation
import io.github.debugjeff.deaddrop.data.PairedDeviceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface BeaconStatus {
    data object Idle : BeaconStatus
    data object Advertising : BeaconStatus
    data class Responded(val peerCount: Int, val lastRespondedAt: Long) : BeaconStatus
    data class Error(val message: String) : BeaconStatus
}

/**
 * Companion (Prover) mode BLE GATT server + advertiser.
 *
 * Accepts framed challenge writes (`[pairingIdLen][pairingId][32B nonce]`),
 * selects the exact stored pairing secret for `pairingId`, computes
 * `HMAC-SHA256(rollingKey, nonce)`, and notifies the verifier.
 */
@SuppressLint("MissingPermission")
class BleBeaconServer(
    private val context: Context,
    private val deviceRepository: PairedDeviceRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val bluetoothManager = context.getSystemService(BluetoothManager::class.java)

    private var gattServer: BluetoothGattServer? = null
    private var advertiser: BluetoothLeAdvertiser? = null
    private var responseCharacteristic: BluetoothGattCharacteristic? = null
    private var lastResponse: ByteArray = ByteArray(0)
    private var responseCount = 0

    private val _status = MutableStateFlow<BeaconStatus>(BeaconStatus.Idle)
    val status: StateFlow<BeaconStatus> = _status.asStateFlow()

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings) {
            _status.value = BeaconStatus.Advertising
        }

        override fun onStartFailure(errorCode: Int) {
            _status.value = BeaconStatus.Error("BLE advertising failed (code $errorCode)")
        }
    }

    private val gattCallback = object : BluetoothGattServerCallback() {
        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                lastResponse = ByteArray(0)
            }
        }

        override fun onCharacteristicReadRequest(
            device: BluetoothDevice,
            requestId: Int,
            offset: Int,
            characteristic: BluetoothGattCharacteristic,
        ) {
            val bytes = when (characteristic.uuid) {
                BleProtocol.RESPONSE_CHAR_UUID -> lastResponse
                else -> {
                    gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_READ_NOT_PERMITTED, 0, null)
                    return
                }
            }
            val slice = if (offset >= bytes.size) ByteArray(0) else bytes.copyOfRange(offset, bytes.size)
            gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, slice)
        }

        override fun onDescriptorWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            descriptor: BluetoothGattDescriptor,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray?,
        ) {
            if (responseNeeded) {
                gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value)
            }
        }

        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray?,
        ) {
            val frame = if (characteristic.uuid == BleProtocol.CHALLENGE_CHAR_UUID) {
                BleProtocol.decodeChallengeFrame(value)
            } else {
                null
            }
            if (frame == null) {
                if (responseNeeded) {
                    gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_INVALID_ATTRIBUTE_LENGTH, 0, null)
                }
                return
            }

            if (responseNeeded) {
                gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
            }

            scope.launch {
                val targetSecret = if (frame.pairingId != null) {
                    deviceRepository.loadSecretById(frame.pairingId)
                } else {
                    val all = deviceRepository.loadAllSecrets()
                    val single = if (all.size == 1) all.first() else null
                    all.filter { it !== single }.forEach { it.wipe() }
                    single
                }
                if (targetSecret == null) return@launch

                try {
                    val response = HandshakeProtocol(RollingKeyDerivation(targetSecret.rootSecret)).respond(frame.nonce)
                    lastResponse = response
                    responseCharacteristic?.let { respChar ->
                        gattServer?.notifyCharacteristicChanged(device, respChar, false, response)
                    }
                    responseCount += 1
                    _status.value = BeaconStatus.Responded(responseCount, System.currentTimeMillis())
                } finally {
                    targetSecret.wipe()
                }
            }
        }
    }

    fun start() {
        if (!BlePermissions.hasPermissions(context, BlePermissions.beaconPermissions)) {
            _status.value = BeaconStatus.Error("Bluetooth advertise & connect permissions required")
            return
        }
        val adapter = bluetoothManager?.adapter
        if (adapter == null || !adapter.isEnabled) {
            _status.value = BeaconStatus.Error("Turn on Bluetooth to broadcast as a trusted device")
            return
        }
        val bleAdvertiser = adapter.bluetoothLeAdvertiser
        if (bleAdvertiser == null) {
            _status.value = BeaconStatus.Error("This device does not support BLE advertising")
            return
        }

        stop()

        val server = bluetoothManager.openGattServer(context, gattCallback)
        if (server == null) {
            _status.value = BeaconStatus.Error("Could not open BLE GATT server")
            return
        }

        val service = BluetoothGattService(BleProtocol.SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY)

        val challengeChar = BluetoothGattCharacteristic(
            BleProtocol.CHALLENGE_CHAR_UUID,
            BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
            BluetoothGattCharacteristic.PERMISSION_WRITE,
        )
        val respChar = BluetoothGattCharacteristic(
            BleProtocol.RESPONSE_CHAR_UUID,
            BluetoothGattCharacteristic.PROPERTY_READ or BluetoothGattCharacteristic.PROPERTY_NOTIFY,
            BluetoothGattCharacteristic.PERMISSION_READ,
        ).apply {
            addDescriptor(
                BluetoothGattDescriptor(
                    BleProtocol.CCCD_UUID,
                    BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE,
                ),
            )
        }

        service.addCharacteristic(challengeChar)
        service.addCharacteristic(respChar)

        server.addService(service)
        gattServer = server
        responseCharacteristic = respChar
        advertiser = bleAdvertiser

        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setConnectable(true)
            .setTimeout(0)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
            .build()

        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .addServiceUuid(ParcelUuid(BleProtocol.SERVICE_UUID))
            .build()

        bleAdvertiser.startAdvertising(settings, data, advertiseCallback)
    }

    fun stop() {
        runCatching { advertiser?.stopAdvertising(advertiseCallback) }
        advertiser = null
        runCatching { gattServer?.close() }
        gattServer = null
        responseCharacteristic = null
        lastResponse = ByteArray(0)
        _status.value = BeaconStatus.Idle
    }
}
