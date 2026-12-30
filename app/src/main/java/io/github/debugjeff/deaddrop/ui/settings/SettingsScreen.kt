package io.github.debugjeff.deaddrop.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.debugjeff.deaddrop.BuildConfig
import io.github.debugjeff.deaddrop.crypto.VaultBackupCodec
import io.github.debugjeff.deaddrop.data.NoteRepository
import io.github.debugjeff.deaddrop.data.PairedDeviceRepository
import io.github.debugjeff.deaddrop.security.AutoLockTimeout
import io.github.debugjeff.deaddrop.security.PinRepository
import io.github.debugjeff.deaddrop.security.VaultKeyManager
import io.github.debugjeff.deaddrop.security.VaultLockedException
import io.github.debugjeff.deaddrop.security.VaultSessionState
import io.github.debugjeff.deaddrop.ui.components.DeadDropSheet
import io.github.debugjeff.deaddrop.ui.components.DestructiveButton
import io.github.debugjeff.deaddrop.ui.components.MAX_PIN_LENGTH
import io.github.debugjeff.deaddrop.ui.components.MIN_PIN_LENGTH
import io.github.debugjeff.deaddrop.ui.components.VaultBadge
import io.github.debugjeff.deaddrop.ui.theme.AccentBlue
import io.github.debugjeff.deaddrop.ui.theme.BorderGlassTop
import io.github.debugjeff.deaddrop.ui.theme.GlassCard
import io.github.debugjeff.deaddrop.ui.theme.PrimaryButton
import io.github.debugjeff.deaddrop.ui.theme.SecondaryButton
import io.github.debugjeff.deaddrop.ui.theme.StatusError
import io.github.debugjeff.deaddrop.ui.theme.StatusSuccess
import io.github.debugjeff.deaddrop.ui.theme.SurfaceCard
import io.github.debugjeff.deaddrop.ui.theme.TextPrimary
import io.github.debugjeff.deaddrop.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    session: VaultSessionState,
    pinRepository: PinRepository,
    keyManager: VaultKeyManager,
    noteRepository: NoteRepository,
    deviceRepository: PairedDeviceRepository,
    onSuppressNextBackgroundLock: () -> Unit,
    onRequestVaultUnlock: () -> Unit,
    onWipeAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showChangePin by remember { mutableStateOf(false) }
    var showPassphraseSheet by remember { mutableStateOf(false) }
    var showWipeConfirm by remember { mutableStateOf(false) }
    var pendingExportUri by remember { mutableStateOf<Uri?>(null) }
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }
    var wipeOnFailedPin by remember { mutableStateOf(pinRepository.isWipeOnFailedAttemptsEnabled()) }
    var statusNotice by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri != null) pendingExportUri = uri
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) pendingImportUri = uri
    }

    val needsVaultUnlockForPassphrase = session.isVaultInitialized && !session.vaultUnlocked

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 118.dp),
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
                VaultBadge(
                    text = statusNotice!!,
                    accentColor = if (statusIsError) StatusError else StatusSuccess,
                )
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
                            showPassphraseSheet = true
                        }
                    },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (session.hasVaultPassphrase) "Update vault passphrase" else "Set vault recovery passphrase",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        if (session.hasVaultPassphrase) {
                            VaultBadge(text = "ACTIVE", accentColor = StatusSuccess)
                        }
                    }
                    Text(
                        text = when {
                            needsVaultUnlockForPassphrase ->
                                "Unlock your vault first so your existing vault key can be re-wrapped safely."
                            session.hasVaultPassphrase ->
                                "Lets you recover proximity-tier notes if your paired device is unavailable."
                            else ->
                                "Recommended fallback so you never lose vault notes if a companion device is lost."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        // Configurable background auto-lock timer
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Auto-lock timer", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Zero decrypted keys in memory after leaving DeadDrop.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AutoLockTimeout.entries.forEach { option ->
                            val active = session.autoLockTimeout == option
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (active) StatusSuccess.copy(alpha = 0.22f) else SurfaceCard)
                                    .clickable { keyManager.setAutoLockTimeout(option) }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    text = option.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (active) StatusSuccess else TextSecondary,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Optional panic wipe after 10 wrong PIN attempts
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
                        Text("Wipe after ${PinRepository.MAX_ATTEMPTS_BEFORE_WIPE} wrong PINs", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Automatically erase all notes, devices, and keys after ${PinRepository.MAX_ATTEMPTS_BEFORE_WIPE} consecutive wrong PIN entries.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Switch(
                        checked = wipeOnFailedPin,
                        onCheckedChange = { enabled ->
                            wipeOnFailedPin = enabled
                            pinRepository.setWipeOnFailedAttempts(enabled)
                            statusIsError = false
                            statusNotice = if (enabled) "AUTO-WIPE ARMED (10 ATTEMPTS)" else "AUTO-WIPE DISABLED"
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = TextPrimary,
                            checkedTrackColor = StatusError,
                        ),
                    )
                }
            }
        }

        // Offline passphrase-encrypted backup (.deaddrop)
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Encrypted backup (.deaddrop)", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (session.vaultUnlocked) {
                            "Export or restore an AES-256-GCM passphrase-encrypted archive including standard and unlocked vault notes."
                        } else {
                            "Export or restore an AES-256-GCM encrypted archive. Unlock your vault first to include proximity-tier notes."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PrimaryButton(
                            text = "Export",
                            onClick = {
                                val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                                onSuppressNextBackgroundLock()
                                exportLauncher.launch("deaddrop-backup-$stamp.deaddrop")
                            },
                            modifier = Modifier.weight(1f),
                        )
                        SecondaryButton(
                            text = "Import",
                            onClick = {
                                onSuppressNextBackgroundLock()
                                importLauncher.launch(arrayOf("application/octet-stream", "*/*"))
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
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
                    Text("Security architecture · v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
                    Text("• Note & tag encryption: AES-256-GCM with per-field random 96-bit IVs & AAD", style = MaterialTheme.typography.bodyMedium)
                    Text("• Proximity proof: HKDF-Expand 30s rolling keys + HMAC-SHA256 challenge-response", style = MaterialTheme.typography.bodyMedium)
                    Text("• PIN / Backup KDF: PBKDF2-HMAC-SHA256 (600,000 iterations) + AndroidKeyStore", style = MaterialTheme.typography.bodyMedium)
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
        ChangePinSheet(
            pinRepository = pinRepository,
            onSuccess = {
                showChangePin = false
                statusIsError = false
                statusNotice = "APP PIN UPDATED"
            },
            onDismiss = { showChangePin = false },
        )
    }

    if (showPassphraseSheet) {
        VaultPassphraseSheet(
            keyManager = keyManager,
            deviceRepository = deviceRepository,
            onSuccess = {
                showPassphraseSheet = false
                statusIsError = false
                statusNotice = "VAULT RECOVERY PASSPHRASE SAVED"
            },
            onDismiss = { showPassphraseSheet = false },
        )
    }

    pendingExportUri?.let { uri ->
        BackupExportSheet(
            vaultUnlocked = session.vaultUnlocked,
            onExport = { passphrase ->
                val (bytes, summary) = noteRepository.exportBackup(passphrase)
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                        ?: error("Could not open backup destination")
                }
                val total = summary.exportedStandard + summary.exportedVault
                val skippedText = if (summary.skippedLockedVault > 0) {
                    " (${summary.skippedLockedVault} LOCKED VAULT SKIPPED)"
                } else {
                    ""
                }
                statusIsError = false
                statusNotice = "EXPORTED $total NOTES$skippedText"
                pendingExportUri = null
            },
            onDismiss = { pendingExportUri = null },
        )
    }

    pendingImportUri?.let { uri ->
        BackupImportSheet(
            vaultUnlocked = session.vaultUnlocked,
            onImport = { passphrase ->
                val bytes = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("Could not read selected backup file")
                }
                val summary = noteRepository.importBackup(bytes, passphrase)
                val total = summary.importedStandard + summary.importedVault
                val skippedText = if (summary.skippedLockedVault > 0) {
                    " · UNLOCK VAULT FOR ${summary.skippedLockedVault} VAULT NOTES"
                } else {
                    ""
                }
                statusIsError = false
                statusNotice = "IMPORTED $total NOTES$skippedText"
                pendingImportUri = null
            },
            onDismiss = { pendingImportUri = null },
        )
    }

    if (showWipeConfirm) {
        DeadDropSheet(
            title = "Wipe all DeadDrop data?",
            subtitle = "All encrypted notes, paired devices, keys, and PIN settings will be permanently erased from this device. There is no cloud backup.",
            titleColor = StatusError,
            onDismiss = { showWipeConfirm = false },
        ) {
            DestructiveButton(
                text = "Wipe everything permanently",
                onClick = {
                    showWipeConfirm = false
                    onWipeAll()
                },
                modifier = Modifier.fillMaxWidth(),
            )
            SecondaryButton(
                text = "Cancel",
                onClick = { showWipeConfirm = false },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun BackupExportSheet(
    vaultUnlocked: Boolean,
    onExport: suspend (CharArray) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var passphrase by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    DeadDropSheet(
        title = "Encrypt backup archive",
        subtitle = if (vaultUnlocked) {
            "Choose a strong passphrase (min ${VaultBackupCodec.MIN_PASSPHRASE_LENGTH} chars). Standard and unlocked vault notes will be encrypted inside."
        } else {
            "Vault is locked: only standard notes will be exported. Choose a passphrase (min ${VaultBackupCodec.MIN_PASSPHRASE_LENGTH} chars)."
        },
        onDismiss = onDismiss,
    ) {
        OutlinedTextField(
            value = passphrase,
            onValueChange = { passphrase = it; error = null },
            label = { Text("Backup passphrase", color = TextSecondary) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            visualTransformation = PasswordVisualTransformation(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = AccentBlue,
                unfocusedBorderColor = BorderGlassTop.copy(alpha = 0.5f),
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = confirm,
            onValueChange = { confirm = it; error = null },
            label = { Text("Confirm passphrase", color = TextSecondary) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            visualTransformation = PasswordVisualTransformation(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = AccentBlue,
                unfocusedBorderColor = BorderGlassTop.copy(alpha = 0.5f),
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        if (error != null) Text(error!!, style = MaterialTheme.typography.bodyMedium, color = StatusError)

        PrimaryButton(
            text = if (busy) "Encrypting archive..." else "Write encrypted backup",
            enabled = !busy && passphrase.length >= VaultBackupCodec.MIN_PASSPHRASE_LENGTH && confirm.isNotEmpty(),
            onClick = {
                if (passphrase != confirm) {
                    error = "Passphrases do not match"
                    return@PrimaryButton
                }
                busy = true
                scope.launch {
                    val chars = passphrase.toCharArray()
                    try {
                        onExport(chars)
                    } catch (e: Exception) {
                        error = e.message ?: "Backup export failed"
                        busy = false
                    } finally {
                        chars.fill('\u0000')
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        SecondaryButton(text = "Cancel", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun BackupImportSheet(
    vaultUnlocked: Boolean,
    onImport: suspend (CharArray) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var passphrase by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    DeadDropSheet(
        title = "Restore encrypted backup",
        subtitle = if (vaultUnlocked) {
            "Enter the backup passphrase to decrypt and import standard and vault notes."
        } else {
            "Enter the backup passphrase. Vault-tier notes in the archive will be skipped while your vault is locked."
        },
        onDismiss = onDismiss,
    ) {
        OutlinedTextField(
            value = passphrase,
            onValueChange = { passphrase = it; error = null },
            label = { Text("Backup passphrase", color = TextSecondary) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            visualTransformation = PasswordVisualTransformation(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = AccentBlue,
                unfocusedBorderColor = BorderGlassTop.copy(alpha = 0.5f),
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        if (error != null) Text(error!!, style = MaterialTheme.typography.bodyMedium, color = StatusError)

        PrimaryButton(
            text = if (busy) "Decrypting archive..." else "Decrypt & import",
            enabled = !busy && passphrase.isNotEmpty(),
            onClick = {
                busy = true
                scope.launch {
                    val chars = passphrase.toCharArray()
                    try {
                        onImport(chars)
                    } catch (_: Exception) {
                        error = "Wrong passphrase or corrupted backup file"
                        busy = false
                    } finally {
                        chars.fill('\u0000')
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        SecondaryButton(text = "Cancel", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun ChangePinSheet(
    pinRepository: PinRepository,
    onSuccess: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var currentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    DeadDropSheet(
        title = "Change app PIN",
        subtitle = "Enter your current PIN and a new 4–6 digit ASCII PIN.",
        onDismiss = onDismiss,
    ) {
        OutlinedTextField(
            value = currentPin,
            onValueChange = {
                if (it.all { ch -> ch in '0'..'9' } && it.length <= MAX_PIN_LENGTH) {
                    currentPin = it
                    error = null
                }
            },
            label = { Text("Current PIN", color = TextSecondary) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            visualTransformation = PasswordVisualTransformation(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = AccentBlue,
                unfocusedBorderColor = BorderGlassTop.copy(alpha = 0.5f),
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
            ),
            modifier = Modifier.fillMaxWidth(),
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
            shape = RoundedCornerShape(14.dp),
            visualTransformation = PasswordVisualTransformation(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = AccentBlue,
                unfocusedBorderColor = BorderGlassTop.copy(alpha = 0.5f),
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        if (error != null) Text(error!!, style = MaterialTheme.typography.bodyMedium, color = StatusError)

        PrimaryButton(
            text = if (busy) "Saving..." else "Update PIN",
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
            modifier = Modifier.fillMaxWidth(),
        )
        SecondaryButton(text = "Cancel", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun VaultPassphraseSheet(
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

    DeadDropSheet(
        title = "Vault recovery passphrase",
        subtitle = "Use at least 8 characters. Keep it separate from your app PIN.",
        onDismiss = onDismiss,
    ) {
        OutlinedTextField(
            value = passphrase,
            onValueChange = { passphrase = it; error = null },
            label = { Text("Passphrase", color = TextSecondary) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            visualTransformation = PasswordVisualTransformation(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = AccentBlue,
                unfocusedBorderColor = BorderGlassTop.copy(alpha = 0.5f),
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = confirm,
            onValueChange = { confirm = it; error = null },
            label = { Text("Confirm passphrase", color = TextSecondary) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            visualTransformation = PasswordVisualTransformation(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = AccentBlue,
                unfocusedBorderColor = BorderGlassTop.copy(alpha = 0.5f),
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        if (error != null) Text(error!!, style = MaterialTheme.typography.bodyMedium, color = StatusError)

        PrimaryButton(
            text = if (busy) "Deriving key..." else "Save passphrase",
            enabled = !busy && passphrase.length >= 8 && confirm.isNotEmpty(),
            onClick = {
                if (passphrase != confirm) {
                    error = "Passphrases do not match"
                    return@PrimaryButton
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
            modifier = Modifier.fillMaxWidth(),
        )
        SecondaryButton(text = "Cancel", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
    }
}
