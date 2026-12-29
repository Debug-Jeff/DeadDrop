package io.github.debugjeff.deaddrop.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.debugjeff.deaddrop.ble.BlePermissions
import io.github.debugjeff.deaddrop.ble.BleProximityVerifier
import io.github.debugjeff.deaddrop.ble.ProximityState
import io.github.debugjeff.deaddrop.security.VaultKeyManager
import io.github.debugjeff.deaddrop.ui.theme.AccentBlue
import io.github.debugjeff.deaddrop.ui.theme.BorderGlassTop
import io.github.debugjeff.deaddrop.ui.theme.GlassCard
import io.github.debugjeff.deaddrop.ui.theme.PrimaryButton
import io.github.debugjeff.deaddrop.ui.theme.SecondaryButton
import io.github.debugjeff.deaddrop.ui.theme.StatusError
import io.github.debugjeff.deaddrop.ui.theme.StatusSuccess
import io.github.debugjeff.deaddrop.ui.theme.TextPrimary
import io.github.debugjeff.deaddrop.ui.theme.TextSecondary
import kotlinx.coroutines.launch

/**
 * Dialog to unlock proximity-tier (vault) notes via either a cryptographic BLE
 * handshake with a nearby paired device or the optional fallback vault
 * passphrase.
 */
@Composable
fun VaultUnlockDialog(
    verifier: BleProximityVerifier,
    keyManager: VaultKeyManager,
    hasPairedDevices: Boolean,
    hasPassphrase: Boolean,
    onGoToDevices: () -> Unit,
    onUnlocked: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val proximityState by verifier.state.collectAsStateWithLifecycle()

    var passphrase by remember { mutableStateOf("") }
    var passphraseError by remember { mutableStateOf<String?>(null) }
    var unlockingPassphrase by remember { mutableStateOf(false) }

    val blePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        if (grants.values.all { it }) {
            verifier.startVerificationScan()
        }
    }

    LaunchedEffect(proximityState) {
        if (proximityState is ProximityState.Verified) {
            onUnlocked()
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = AccentBlue,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = "Unlock vault notes",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                }

                Text(
                    text = "Vault notes stay encrypted until a trusted companion device completes a BLE cryptographic handshake nearby.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )

                if (hasPairedDevices) {
                    when (val state = proximityState) {
                        ProximityState.Scanning, is ProximityState.Handshaking -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(vertical = 4.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = AccentBlue,
                                )
                                Text(
                                    text = when (state) {
                                        ProximityState.Scanning -> "Scanning for trusted device..."
                                        is ProximityState.Handshaking -> "Verifying ${state.deviceLabel}..."
                                        else -> ""
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary,
                                )
                            }
                        }
                        is ProximityState.Failed -> {
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = StatusError,
                            )
                        }
                        is ProximityState.Verified -> {
                            Text(
                                text = "Verified ${state.deviceName}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = StatusSuccess,
                            )
                        }
                        ProximityState.Idle -> Unit
                    }

                    PrimaryButton(
                        text = if (proximityState is ProximityState.Scanning || proximityState is ProximityState.Handshaking) {
                            "Checking..."
                        } else {
                            "Verify nearby device"
                        },
                        enabled = proximityState !is ProximityState.Scanning && proximityState !is ProximityState.Handshaking,
                        onClick = {
                            if (BlePermissions.hasPermissions(context, BlePermissions.verifierPermissions)) {
                                verifier.startVerificationScan()
                            } else {
                                blePermissionLauncher.launch(BlePermissions.verifierPermissions)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.BluetoothSearching,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "No trusted device paired yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }
                    PrimaryButton(
                        text = "Pair a trusted device",
                        onClick = {
                            onDismiss()
                            onGoToDevices()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (hasPassphrase) {
                    HorizontalDivider(color = BorderGlassTop.copy(alpha = 0.25f))
                    Text(
                        text = "Or unlock with vault passphrase",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                    )
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = {
                            passphrase = it
                            passphraseError = null
                        },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        placeholder = { Text("Vault passphrase", color = TextSecondary) },
                        isError = passphraseError != null,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AccentBlue,
                            unfocusedBorderColor = BorderGlassTop,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            cursorColor = AccentBlue,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (passphraseError != null) {
                        Text(
                            text = passphraseError!!,
                            style = MaterialTheme.typography.bodyMedium,
                            color = StatusError,
                        )
                    }
                    SecondaryButton(
                        text = if (unlockingPassphrase) "Deriving key..." else "Unlock with passphrase",
                        enabled = passphrase.isNotEmpty() && !unlockingPassphrase,
                        onClick = {
                            val chars = passphrase.toCharArray()
                            unlockingPassphrase = true
                            scope.launch {
                                val ok = keyManager.unlockVaultWithPassphrase(chars)
                                chars.fill('\u0000')
                                unlockingPassphrase = false
                                if (ok) {
                                    passphrase = ""
                                    onUnlocked()
                                } else {
                                    passphraseError = "Incorrect vault passphrase"
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))
                SecondaryButton(
                    text = "Cancel",
                    onClick = {
                        verifier.cancel()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
