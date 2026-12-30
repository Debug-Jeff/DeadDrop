package io.github.debugjeff.deaddrop.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.BluetoothSearching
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.debugjeff.deaddrop.ble.BlePermissions
import io.github.debugjeff.deaddrop.ble.BleProximityVerifier
import io.github.debugjeff.deaddrop.ble.ProximityState
import io.github.debugjeff.deaddrop.security.VaultKeyManager
import io.github.debugjeff.deaddrop.ui.theme.AccentBlue
import io.github.debugjeff.deaddrop.ui.theme.BorderGlassTop
import io.github.debugjeff.deaddrop.ui.theme.PrimaryButton
import io.github.debugjeff.deaddrop.ui.theme.SecondaryButton
import io.github.debugjeff.deaddrop.ui.theme.StatusError
import io.github.debugjeff.deaddrop.ui.theme.StatusSuccess
import io.github.debugjeff.deaddrop.ui.theme.TextPrimary
import io.github.debugjeff.deaddrop.ui.theme.TextSecondary
import kotlinx.coroutines.launch

/**
 * Frosted-obsidian bottom sheet for unlocking proximity-tier (vault) notes via
 * either the live BLE cryptographic radar handshake or the optional fallback
 * vault passphrase.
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

    DeadDropSheet(
        title = "Unlock vault",
        subtitle = "Vault notes decrypt in memory only after a nearby paired device completes a cryptographic handshake.",
        onDismiss = {
            verifier.cancel()
            onDismiss()
        },
    ) {
        if (hasPairedDevices) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ProximityRadar(
                    proximityState = proximityState,
                    vaultUnlocked = proximityState is ProximityState.Verified,
                    size = 112.dp,
                )

                val statusLabel = when (val state = proximityState) {
                    ProximityState.Idle -> "Ready to scan for your companion phone"
                    ProximityState.Scanning -> "Scanning for DeadDrop GATT service..."
                    is ProximityState.Handshaking -> "Verifying HMAC-SHA256 with ${state.deviceLabel}..."
                    is ProximityState.Verified -> "Verified ${state.deviceName}"
                    is ProximityState.Failed -> state.message
                }
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = when (proximityState) {
                        is ProximityState.Failed -> StatusError
                        is ProximityState.Verified -> StatusSuccess
                        else -> TextSecondary
                    },
                    textAlign = TextAlign.Center,
                )

                PrimaryButton(
                    text = if (proximityState is ProximityState.Scanning || proximityState is ProximityState.Handshaking) {
                        "Verifying..."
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
            }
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
                text = "OR UNLOCK WITH VAULT PASSPHRASE",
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
                shape = RoundedCornerShape(14.dp),
                visualTransformation = PasswordVisualTransformation(),
                placeholder = { Text("Vault passphrase", color = TextSecondary) },
                isError = passphraseError != null,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AccentBlue,
                    unfocusedBorderColor = BorderGlassTop.copy(alpha = 0.45f),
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
