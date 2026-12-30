package io.github.debugjeff.deaddrop.ui.devices

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.debugjeff.deaddrop.ble.BlePermissions
import io.github.debugjeff.deaddrop.data.PairedDeviceRepository
import io.github.debugjeff.deaddrop.pairing.PairingPayload
import io.github.debugjeff.deaddrop.pairing.QrCodeGenerator
import io.github.debugjeff.deaddrop.pairing.QrScannerView
import io.github.debugjeff.deaddrop.security.VaultKeyManager
import io.github.debugjeff.deaddrop.security.VaultLockedException
import io.github.debugjeff.deaddrop.security.VaultSessionState
import io.github.debugjeff.deaddrop.ui.components.VaultBadge
import io.github.debugjeff.deaddrop.ui.theme.AccentBlue
import io.github.debugjeff.deaddrop.ui.theme.AccentViolet
import io.github.debugjeff.deaddrop.ui.theme.AmbientBackground
import io.github.debugjeff.deaddrop.ui.theme.BorderGlassTop
import io.github.debugjeff.deaddrop.ui.theme.GlassCard
import io.github.debugjeff.deaddrop.ui.theme.PrimaryButton
import io.github.debugjeff.deaddrop.ui.theme.SecondaryButton
import io.github.debugjeff.deaddrop.ui.theme.StatusError
import io.github.debugjeff.deaddrop.ui.theme.StatusSuccess
import io.github.debugjeff.deaddrop.ui.theme.SurfaceCard
import io.github.debugjeff.deaddrop.ui.theme.TextPrimary
import io.github.debugjeff.deaddrop.ui.theme.TextSecondary
import kotlinx.coroutines.launch

private enum class PairMode(val label: String) {
    ShowQr("Show QR"),
    ScanQr("Scan QR"),
}

@Composable
fun PairDeviceScreen(
    deviceRepository: PairedDeviceRepository,
    keyManager: VaultKeyManager,
    session: VaultSessionState,
    onRequestVaultUnlock: () -> Unit,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var mode by remember { mutableStateOf(PairMode.ShowQr) }
    var peerLabel by remember { mutableStateOf("Companion phone") }
    val hostedPayload = remember {
        PairingPayload.createNew(deviceName = keyManager.defaultLocalDeviceName())
    }
    val qrBitmap = remember(hostedPayload) {
        QrCodeGenerator.generateBitmap(hostedPayload.encode(), sizePx = 640).asImageBitmap()
    }

    var cameraGranted by remember { mutableStateOf(BlePermissions.hasCameraPermission(context)) }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        cameraGranted = granted
    }

    var scannedPayload by remember { mutableStateOf<PairingPayload?>(null) }
    var manualUri by remember { mutableStateOf("") }
    var parseError by remember { mutableStateOf<String?>(null) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    val needsExistingVaultUnlock = session.isVaultInitialized && !session.vaultUnlocked

    AmbientBackground(glowAlignment = Alignment.BottomStart) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GlassCard(
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.clickable(onClick = onDone),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = TextPrimary,
                        modifier = Modifier.padding(10.dp).size(20.dp),
                    )
                }
                Text("Pair trusted device", style = MaterialTheme.typography.headlineMedium)
            }

            if (needsExistingVaultUnlock) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Unlock your existing vault first",
                            style = MaterialTheme.typography.titleMedium,
                            color = StatusError,
                        )
                        Text(
                            text = "To preserve access to existing vault notes, unlock your vault with an already-paired device or your recovery passphrase before enrolling another device.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        PrimaryButton(
                            text = "Unlock vault",
                            onClick = onRequestVaultUnlock,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            if (saveError != null) {
                Text(saveError!!, style = MaterialTheme.typography.bodyMedium, color = StatusError)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PairMode.entries.forEach { tab ->
                    val selected = mode == tab
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) AccentBlue.copy(alpha = 0.24f) else SurfaceCard)
                            .clickable { mode = tab }
                            .padding(vertical = 12.dp),
                    ) {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (selected) TextPrimary else TextSecondary,
                        )
                    }
                }
            }

            when (mode) {
                PairMode.ShowQr -> {
                    // Hardware keycard layout
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .background(Brush.horizontalGradient(listOf(AccentBlue, StatusSuccess, AccentViolet))),
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                VaultBadge(text = "ONE-TIME 256-BIT KEYCARD", accentColor = StatusSuccess)

                                Text(
                                    text = "Scan this keycard with your other phone in DeadDrop → Pair → Scan QR.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    textAlign = TextAlign.Center,
                                )

                                Box(
                                    modifier = Modifier
                                        .size(240.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(Color.White)
                                        .padding(12.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Image(
                                        bitmap = qrBitmap,
                                        contentDescription = "Pairing QR code",
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }

                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = "VERIFICATION FINGERPRINT",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary,
                                    )
                                    VaultBadge(text = hostedPayload.fingerprint, accentColor = StatusSuccess)
                                }

                                OutlinedTextField(
                                    value = peerLabel,
                                    onValueChange = { peerLabel = it },
                                    label = { Text("Name for the other phone", color = TextSecondary) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = AccentBlue,
                                        unfocusedBorderColor = BorderGlassTop.copy(alpha = 0.5f),
                                        focusedTextColor = TextPrimary,
                                        unfocusedTextColor = TextPrimary,
                                        cursorColor = AccentBlue,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )

                                PrimaryButton(
                                    text = if (isSaving) "Saving..." else "I scanned it — save trust",
                                    enabled = !isSaving && !needsExistingVaultUnlock,
                                    onClick = {
                                        isSaving = true
                                        saveError = null
                                        scope.launch {
                                            try {
                                                deviceRepository.savePairedDevice(
                                                    hostedPayload.copy(
                                                        deviceName = peerLabel.trim().ifBlank { "Companion phone" },
                                                    ),
                                                )
                                                onDone()
                                            } catch (e: VaultLockedException) {
                                                saveError = e.message
                                                isSaving = false
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }

                PairMode.ScanQr -> {
                    val scanned = scannedPayload
                    if (scanned != null) {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VerifiedUser,
                                    contentDescription = null,
                                    tint = StatusSuccess,
                                    modifier = Modifier.size(34.dp),
                                )
                                Text("Confirm pairing fingerprint", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Confirm these 4 hex groups match the other phone before saving:",
                                    style = MaterialTheme.typography.bodyMedium,
                                    textAlign = TextAlign.Center,
                                )
                                VaultBadge(text = scanned.fingerprint, accentColor = StatusSuccess)
                                Text(
                                    text = "Device: ${scanned.deviceName}",
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                PrimaryButton(
                                    text = if (isSaving) "Saving..." else "Trust this device",
                                    enabled = !isSaving && !needsExistingVaultUnlock,
                                    onClick = {
                                        isSaving = true
                                        saveError = null
                                        scope.launch {
                                            try {
                                                deviceRepository.savePairedDevice(scanned)
                                                onDone()
                                            } catch (e: VaultLockedException) {
                                                saveError = e.message
                                                isSaving = false
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                SecondaryButton(
                                    text = "Scan again",
                                    onClick = { scannedPayload = null },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    } else {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                if (cameraGranted) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(1f)
                                            .clip(RoundedCornerShape(18.dp)),
                                    ) {
                                        QrScannerView(
                                            onPayloadScanned = { scannedPayload = it },
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                        QrViewfinderOverlay(modifier = Modifier.fillMaxSize())
                                    }
                                    Text(
                                        text = "Align the DeadDrop QR keycard inside the emerald frame.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        textAlign = TextAlign.Center,
                                    )
                                } else {
                                    Text(
                                        text = "Camera access is needed only to scan a pairing QR code locally.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        textAlign = TextAlign.Center,
                                    )
                                    PrimaryButton(
                                        text = "Allow camera",
                                        onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }

                                Spacer(modifier = Modifier.height(6.dp))
                                OutlinedTextField(
                                    value = manualUri,
                                    onValueChange = {
                                        manualUri = it
                                        parseError = null
                                    },
                                    label = { Text("Or paste deaddrop://pair URI", color = TextSecondary) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    isError = parseError != null,
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = AccentBlue,
                                        unfocusedBorderColor = BorderGlassTop.copy(alpha = 0.5f),
                                        focusedTextColor = TextPrimary,
                                        unfocusedTextColor = TextPrimary,
                                        cursorColor = AccentBlue,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                if (parseError != null) {
                                    Text(parseError!!, style = MaterialTheme.typography.bodyMedium, color = StatusError)
                                }
                                SecondaryButton(
                                    text = "Decode URI",
                                    enabled = manualUri.isNotBlank(),
                                    onClick = {
                                        val decoded = PairingPayload.decode(manualUri)
                                        if (decoded != null) {
                                            scannedPayload = decoded
                                        } else {
                                            parseError = "Invalid DeadDrop pairing URI"
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Animated emerald corner brackets + sweeping laser line drawn over the live
 * CameraX QR preview.
 */
@Composable
private fun QrViewfinderOverlay(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "qr-scan-line")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "laser-y",
    )

    Canvas(modifier = modifier) {
        val margin = size.minDimension * 0.14f
        val left = margin
        val top = margin
        val right = size.width - margin
        val bottom = size.height - margin
        val cornerLen = size.minDimension * 0.12f
        val strokePx = 3.dp.toPx()

        // Corner L-brackets
        val brackets = listOf(
            // Top-left
            Offset(left, top) to Offset(left + cornerLen, top),
            Offset(left, top) to Offset(left, top + cornerLen),
            // Top-right
            Offset(right, top) to Offset(right - cornerLen, top),
            Offset(right, top) to Offset(right, top + cornerLen),
            // Bottom-left
            Offset(left, bottom) to Offset(left + cornerLen, bottom),
            Offset(left, bottom) to Offset(left, bottom - cornerLen),
            // Bottom-right
            Offset(right, bottom) to Offset(right - cornerLen, bottom),
            Offset(right, bottom) to Offset(right, bottom - cornerLen),
        )
        brackets.forEach { (start, end) ->
            drawLine(
                color = StatusSuccess,
                start = start,
                end = end,
                strokeWidth = strokePx,
                cap = StrokeCap.Round,
            )
        }

        // Animated horizontal scan laser line
        val y = top + (bottom - top) * progress
        drawLine(
            brush = Brush.horizontalGradient(
                listOf(Color.Transparent, StatusSuccess.copy(alpha = 0.85f), Color.Transparent),
                startX = left,
                endX = right,
            ),
            start = Offset(left + 8.dp.toPx(), y),
            end = Offset(right - 8.dp.toPx(), y),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}
