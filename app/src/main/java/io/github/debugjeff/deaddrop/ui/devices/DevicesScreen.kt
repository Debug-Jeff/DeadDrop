package io.github.debugjeff.deaddrop.ui.devices

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.debugjeff.deaddrop.ble.BeaconStatus
import io.github.debugjeff.deaddrop.ble.BleBeaconServer
import io.github.debugjeff.deaddrop.ble.BlePermissions
import io.github.debugjeff.deaddrop.ble.BleProximityVerifier
import io.github.debugjeff.deaddrop.ble.ProximityState
import io.github.debugjeff.deaddrop.data.PairedDeviceRepository
import io.github.debugjeff.deaddrop.data.PairedDeviceSummary
import io.github.debugjeff.deaddrop.data.RevokeDeviceResult
import io.github.debugjeff.deaddrop.security.VaultSessionState
import io.github.debugjeff.deaddrop.ui.theme.AccentBlue
import io.github.debugjeff.deaddrop.ui.theme.GlassCard
import io.github.debugjeff.deaddrop.ui.theme.PrimaryButton
import io.github.debugjeff.deaddrop.ui.theme.SecondaryButton
import io.github.debugjeff.deaddrop.ui.theme.StatusError
import io.github.debugjeff.deaddrop.ui.theme.StatusSuccess
import io.github.debugjeff.deaddrop.ui.theme.SurfaceCard
import io.github.debugjeff.deaddrop.ui.theme.TextPrimary
import io.github.debugjeff.deaddrop.ui.theme.TextSecondary
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
fun DevicesScreen(
    devices: List<PairedDeviceSummary>,
    session: VaultSessionState,
    verifier: BleProximityVerifier,
    beaconServer: BleBeaconServer,
    deviceRepository: PairedDeviceRepository,
    onLockVault: () -> Unit,
    onPairNewDevice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val proximityState by verifier.state.collectAsStateWithLifecycle()
    val beaconStatus by beaconServer.status.collectAsStateWithLifecycle()

    var deviceToRevoke by remember { mutableStateOf<PairedDeviceSummary?>(null) }
    var revokeBlockedMessage by remember { mutableStateOf<String?>(null) }

    val verifierPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        if (grants.values.all { it }) verifier.startVerificationScan()
    }

    val beaconPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        if (grants.values.all { it }) beaconServer.start()
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(top = 16.dp, bottom = 110.dp),
    ) {
        item {
            Column {
                Text(text = "Trusted devices", style = MaterialTheme.typography.headlineMedium)
                Text(
                    text = "Proximity unlock uses a BLE challenge-response handshake — never signal strength alone.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        if (revokeBlockedMessage != null) {
            item {
                Text(
                    text = revokeBlockedMessage!!,
                    style = MaterialTheme.typography.bodyMedium,
                    color = StatusError,
                )
            }
        }

        // Proximity verifier status card
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = if (session.vaultUnlocked) Icons.Rounded.BluetoothConnected else Icons.AutoMirrored.Rounded.BluetoothSearching,
                            contentDescription = null,
                            tint = if (session.vaultUnlocked) StatusSuccess else AccentBlue,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            text = if (session.vaultUnlocked) "Vault unlocked" else "Vault locked",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }

                    val statusText = when (val state = proximityState) {
                        ProximityState.Idle ->
                            if (session.vaultUnlocked) "Proximity session active in memory." else "Run a cryptographic check when your paired device is nearby."
                        ProximityState.Scanning -> "Scanning for DeadDrop BLE service..."
                        is ProximityState.Handshaking -> "Running HMAC-SHA256 handshake with ${state.deviceLabel}..."
                        is ProximityState.Verified -> "Verified ${state.deviceName} at ${formatTime(state.verifiedAt)}."
                        is ProximityState.Failed -> state.message
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (proximityState is ProximityState.Failed) StatusError else TextSecondary,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PrimaryButton(
                            text = if (proximityState is ProximityState.Scanning || proximityState is ProximityState.Handshaking) {
                                "Checking..."
                            } else {
                                "Verify now"
                            },
                            enabled = devices.isNotEmpty() &&
                                proximityState !is ProximityState.Scanning &&
                                proximityState !is ProximityState.Handshaking,
                            onClick = {
                                if (BlePermissions.hasPermissions(context, BlePermissions.verifierPermissions)) {
                                    verifier.startVerificationScan()
                                } else {
                                    verifierPermissionLauncher.launch(BlePermissions.verifierPermissions)
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )

                        if (session.vaultUnlocked) {
                            SecondaryButton(
                                text = "Lock",
                                onClick = {
                                    verifier.resetToIdle()
                                    onLockVault()
                                },
                            )
                        }
                    }
                }
            }
        }

        // Companion Beacon (Prover) mode card
        item {
            val beaconActive = beaconStatus is BeaconStatus.Advertising || beaconStatus is BeaconStatus.Responded
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Sensors,
                                contentDescription = null,
                                tint = if (beaconActive) StatusSuccess else TextSecondary,
                                modifier = Modifier.size(22.dp),
                            )
                            Column {
                                Text("Companion beacon mode", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = when (val st = beaconStatus) {
                                        BeaconStatus.Idle -> "Answer unlock handshakes for another paired phone"
                                        BeaconStatus.Advertising -> "Broadcasting DeadDrop GATT prover service..."
                                        is BeaconStatus.Responded -> "Answered ${st.peerCount} challenge(s) · last ${formatTime(st.lastRespondedAt)}"
                                        is BeaconStatus.Error -> st.message
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (beaconStatus is BeaconStatus.Error) StatusError else TextSecondary,
                                )
                            }
                        }

                        Switch(
                            checked = beaconActive,
                            enabled = devices.isNotEmpty() || beaconActive,
                            onCheckedChange = { enable ->
                                if (enable) {
                                    if (BlePermissions.hasPermissions(context, BlePermissions.beaconPermissions)) {
                                        beaconServer.start()
                                    } else {
                                        beaconPermissionLauncher.launch(BlePermissions.beaconPermissions)
                                    }
                                } else {
                                    beaconServer.stop()
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = TextPrimary,
                                checkedTrackColor = AccentBlue,
                            ),
                        )
                    }
                }
            }
        }

        // Pair new device button
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onPairNewDevice),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QrCode2,
                        contentDescription = null,
                        tint = AccentBlue,
                        modifier = Modifier.size(24.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Pair a new device", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Exchange a one-time 256-bit secret in person via QR code",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }

        if (devices.isEmpty()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Devices,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(28.dp),
                        )
                        Text("No paired devices yet", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Pair a second phone you own in person to unlock proximity-tier notes.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        } else {
            items(devices, key = { it.id }) { device ->
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(device.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Key fingerprint: ${device.fingerprint}",
                                style = MaterialTheme.typography.labelSmall,
                                color = StatusSuccess,
                            )
                            Text(
                                text = device.lastVerifiedAt?.let { "Last verified ${formatTime(it)}" }
                                    ?: "Paired ${formatTime(device.pairedAt)}",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Revoke device",
                            tint = StatusError,
                            modifier = Modifier
                                .size(24.dp)
                                .clickable {
                                    revokeBlockedMessage = null
                                    deviceToRevoke = device
                                },
                        )
                    }
                }
            }
        }
    }

    deviceToRevoke?.let { target ->
        val isLastRecoveryWrapper = devices.size <= 1 && !session.hasVaultPassphrase
        AlertDialog(
            onDismissRequest = { deviceToRevoke = null },
            containerColor = SurfaceCard,
            title = {
                Text(
                    text = if (isLastRecoveryWrapper) "Cannot revoke last device" else "Revoke ${target.name}?",
                    color = if (isLastRecoveryWrapper) StatusError else TextPrimary,
                )
            },
            text = {
                Text(
                    text = if (isLastRecoveryWrapper) {
                        "This is the only remaining key that can unlock your vault notes. Pair another trusted device or set a vault recovery passphrase in Settings first."
                    } else {
                        "This removes its shared root secret from this device. It will no longer be able to unlock your vault notes."
                    },
                    color = TextSecondary,
                )
            },
            confirmButton = {
                if (!isLastRecoveryWrapper) {
                    TextButton(
                        onClick = {
                            deviceToRevoke = null
                            scope.launch {
                                when (deviceRepository.removeDevice(target.id)) {
                                    RevokeDeviceResult.Revoked -> revokeBlockedMessage = null
                                    RevokeDeviceResult.BlockedLastRecoveryMethod -> {
                                        revokeBlockedMessage = "Set a vault recovery passphrase or pair another device before revoking your last device."
                                    }
                                }
                            }
                        },
                    ) {
                        Text("Revoke", color = StatusError)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { deviceToRevoke = null }) {
                    Text(if (isLastRecoveryWrapper) "Understood" else "Cancel", color = TextSecondary)
                }
            },
        )
    }
}

private fun formatTime(millis: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(millis))
