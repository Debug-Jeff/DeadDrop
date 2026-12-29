package io.github.debugjeff.deaddrop.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.debugjeff.deaddrop.data.PairedDeviceRepository
import io.github.debugjeff.deaddrop.security.PinRepository
import io.github.debugjeff.deaddrop.security.VaultKeyManager
import io.github.debugjeff.deaddrop.security.VaultLockedException
import io.github.debugjeff.deaddrop.security.VaultSessionState
import io.github.debugjeff.deaddrop.ui.components.MAX_PIN_LENGTH
import io.github.debugjeff.deaddrop.ui.components.MIN_PIN_LENGTH
import io.github.debugjeff.deaddrop.ui.theme.AccentBlue
import io.github.debugjeff.deaddrop.ui.theme.BorderGlassTop
import io.github.debugjeff.deaddrop.ui.theme.GlassCard
import io.github.debugjeff.deaddrop.ui.theme.StatusError
import io.github.debugjeff.deaddrop.ui.theme.StatusSuccess
import io.github.debugjeff.deaddrop.ui.theme.SurfaceCard
import io.github.debugjeff.deaddrop.ui.theme.TextPrimary
import io.github.debugjeff.deaddrop.ui.theme.TextSecondary
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    session: VaultSessionState,
    pinRepository: PinRepository,
    keyManager: VaultKeyManager,
    deviceRepository: PairedDeviceRepository,
    onRequestVaultUnlock: () -> Unit,
    onWipeAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showChangePin by remember { mutableStateOf(false) }
    var showPassphraseDialog by remember { mutableStateOf(false) }
    var showWipeConfirm by remember { mutableStateOf(false) }
    var statusNotice by remember { mutableStateOf<String?>(null) }

    val needsVaultUnlockForPassphrase = session.isVaultInitialized && !session.vaultUnlocked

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
                Text("Settings", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Zero cloud, zero telemetry. All keys live strictly on this device.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        if (statusNotice != null) {
            item {
                Text(statusNotice!!, style = MaterialTheme.typography.bodyMedium, color = StatusSuccess)
            }
        }

        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showChangePin = true },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("Change app PIN", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Update the 4–6 digit fallback PIN used when biometrics aren't available.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (needsVaultUnlockForPassphrase) {
                            onRequestVaultUnlock()
                        } else {
                            showPassphraseDialog = true
                        }
                    },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = if (session.hasVaultPassphrase) "Update vault passphrase" else "Set vault recovery passphrase",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = when {
                            needsVaultUnlockForPassphrase ->
                                "Unlock your vault first so your existing vault key can be re-wrapped safely."
                            session.hasVaultPassphrase ->
                                "Configured — lets you unlock proximity-tier notes if your paired device is unavailable."
                            else ->
                                "Recommended fallback so you never lose vault notes if a companion device is lost."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Auto-lock on background", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Zero decrypted keys in memory immediately when you leave DeadDrop.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Switch(
                        checked = session.autoLockOnBackground,
                        onCheckedChange = { keyManager.setAutoLockOnBackground(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = TextPrimary,
                            checkedTrackColor = AccentBlue,
                        ),
                    )
                }
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("Security posture", style = MaterialTheme.typography.titleMedium)
                    Text("• Note encryption: AES-256-GCM with per-field random 96-bit IVs & AAD", style = MaterialTheme.typography.bodyMedium)
                    Text("• Proximity proof: HKDF-Expand 30s rolling keys + HMAC-SHA256 challenge-response", style = MaterialTheme.typography.bodyMedium)
                    Text("• PIN / Passphrase KDF: PBKDF2-HMAC-SHA256 (600,000 iterations) + AndroidKeyStore", style = MaterialTheme.typography.bodyMedium)
                    Text("• Surface hardening: FLAG_SECURE enabled, Android backups & device transfer disabled", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showWipeConfirm = true },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("Wipe vault & reset app", style = MaterialTheme.typography.titleMedium, color = StatusError)
                    Text(
                        "Permanently delete all notes, paired devices, keys, and your app PIN.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }

    if (showChangePin) {
        ChangePinDialog(
            pinRepository = pinRepository,
            onSuccess = {
                showChangePin = false
                statusNotice = "App PIN updated."
            },
            onDismiss = { showChangePin = false },
        )
    }

    if (showPassphraseDialog) {
        VaultPassphraseDialog(
            keyManager = keyManager,
            deviceRepository = deviceRepository,
            onSuccess = {
                showPassphraseDialog = false
                statusNotice = "Vault recovery passphrase saved."
            },
            onDismiss = { showPassphraseDialog = false },
        )
    }

    if (showWipeConfirm) {
        AlertDialog(
            onDismissRequest = { showWipeConfirm = false },
            containerColor = SurfaceCard,
            title = { Text("Wipe all DeadDrop data?", color = StatusError) },
            text = {
                Text(
                    "All encrypted notes, paired devices, keys, and PIN settings will be permanently erased from this device. There is no cloud backup.",
                    color = TextSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showWipeConfirm = false
                        onWipeAll()
                    },
                ) {
                    Text("Wipe everything", color = StatusError)
                }
            },
            dismissButton = {
                TextButton(onClick = { showWipeConfirm = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            },
        )
    }
}

@Composable
private fun ChangePinDialog(
    pinRepository: PinRepository,
    onSuccess: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var currentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = { Text("Change app PIN", color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = currentPin,
                    onValueChange = {
                        // Restrict to ASCII 0-9 matching PinKeypad.
                        if (it.all { ch -> ch in '0'..'9' } && it.length <= MAX_PIN_LENGTH) {
                            currentPin = it
                            error = null
                        }
                    },
                    label = { Text("Current PIN", color = TextSecondary) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentBlue,
                        unfocusedBorderColor = BorderGlassTop,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                    ),
                )
                OutlinedTextField(
                    value = newPin,
                    onValueChange = {
                        if (it.all { ch -> ch in '0'..'9' } && it.length <= MAX_PIN_LENGTH) {
                            newPin = it
                            error = null
                        }
                    },
                    label = { Text("New PIN (4–6 digits)", color = TextSecondary) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentBlue,
                        unfocusedBorderColor = BorderGlassTop,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                    ),
                )
                if (error != null) Text(error!!, style = MaterialTheme.typography.bodyMedium, color = StatusError)
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && currentPin.length >= MIN_PIN_LENGTH && newPin.length in MIN_PIN_LENGTH..MAX_PIN_LENGTH,
                onClick = {
                    busy = true
                    scope.launch {
                        val cur = currentPin.toCharArray()
                        val ok = pinRepository.verifyPin(cur)
                        cur.fill('\u0000')
                        if (ok) {
                            val next = newPin.toCharArray()
                            pinRepository.setPin(next)
                            next.fill('\u0000')
                            onSuccess()
                        } else {
                            error = "Current PIN is incorrect"
                            busy = false
                        }
                    }
                },
            ) {
                Text(if (busy) "Saving..." else "Save", color = AccentBlue)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
        },
    )
}

@Composable
private fun VaultPassphraseDialog(
    keyManager: VaultKeyManager,
    deviceRepository: PairedDeviceRepository,
    onSuccess: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var passphrase by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = { Text("Vault recovery passphrase", color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Use at least 8 characters. Keep it separate from your app PIN.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it; error = null },
                    label = { Text("Passphrase", color = TextSecondary) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentBlue,
                        unfocusedBorderColor = BorderGlassTop,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                    ),
                )
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it; error = null },
                    label = { Text("Confirm passphrase", color = TextSecondary) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentBlue,
                        unfocusedBorderColor = BorderGlassTop,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                    ),
                )
                if (error != null) Text(error!!, style = MaterialTheme.typography.bodyMedium, color = StatusError)
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && passphrase.length >= 8 && confirm.isNotEmpty(),
                onClick = {
                    if (passphrase != confirm) {
                        error = "Passphrases do not match"
                        return@TextButton
                    }
                    busy = true
                    scope.launch {
                        val chars = passphrase.toCharArray()
                        try {
                            val hasDevices = deviceRepository.hasPairedDevices()
                            keyManager.setVaultPassphrase(chars, hasExistingPairedDevices = hasDevices)
                            onSuccess()
                        } catch (e: VaultLockedException) {
                            error = e.message
                            busy = false
                        } finally {
                            chars.fill('\u0000')
                        }
                    }
                },
            ) {
                Text(if (busy) "Deriving..." else "Save", color = AccentBlue)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
        },
    )
}
