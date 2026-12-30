package io.github.debugjeff.deaddrop.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.debugjeff.deaddrop.ble.ProximityState
import io.github.debugjeff.deaddrop.ui.theme.AccentBlue
import io.github.debugjeff.deaddrop.ui.theme.BorderGlassTop
import io.github.debugjeff.deaddrop.ui.theme.StatusError
import io.github.debugjeff.deaddrop.ui.theme.StatusSuccess
import io.github.debugjeff.deaddrop.ui.theme.SurfaceCard
import io.github.debugjeff.deaddrop.ui.theme.TextSecondary

/**
 * Hardware-vault style animated BLE proximity radar.
 *
 * Visually encodes every stage of the cryptographic handshake:
 * - Dormant matte ring when locked
 * - Expanding emerald sonar ripples + rotating sweep arc while scanning
 * - Tight double-pulse ring while running HMAC challenge-response
 * - Spring-animated verified emerald shield with haptic confirmation
 */
@Composable
fun ProximityRadar(
    proximityState: ProximityState,
    vaultUnlocked: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 128.dp,
) {
    val haptic = LocalHapticFeedback.current
    val isScanning = proximityState is ProximityState.Scanning
    val isHandshaking = proximityState is ProximityState.Handshaking
    val isVerified = vaultUnlocked || proximityState is ProximityState.Verified
    val isFailed = proximityState is ProximityState.Failed && !vaultUnlocked

    LaunchedEffect(isVerified) {
        if (isVerified) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "ble-radar")
    val pulseA by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isHandshaking) 1100 else 2100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse-a",
    )
    val pulseB by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isHandshaking) 1100 else 2100, delayMillis = 650, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse-b",
    )
    val sweepAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isHandshaking) 1400 else 2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "sweep",
    )

    val coreScale by animateFloatAsState(
        targetValue = if (isVerified) 1.06f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "core-scale",
    )

    val activeColor = when {
        isVerified -> StatusSuccess
        isFailed -> StatusError
        isScanning || isHandshaking -> AccentBlue
        else -> BorderGlassTop
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(size),
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val maxR = this.size.minDimension / 2f
            val baseR = maxR * 0.44f

            // Subtle concentric guide rings
            drawCircle(
                color = activeColor.copy(alpha = if (isVerified) 0.22f else 0.12f),
                radius = maxR * 0.94f,
                center = center,
                style = Stroke(width = 1.dp.toPx()),
            )
            drawCircle(
                color = activeColor.copy(alpha = if (isVerified) 0.30f else 0.16f),
                radius = maxR * 0.68f,
                center = center,
                style = Stroke(width = 1.dp.toPx()),
            )

            if (isScanning || isHandshaking) {
                listOf(pulseA, pulseB).forEach { p ->
                    val r = baseR + (maxR - baseR) * p
                    drawCircle(
                        color = activeColor.copy(alpha = (1f - p) * 0.55f),
                        radius = r,
                        center = center,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }

                rotate(degrees = sweepAngle, pivot = center) {
                    drawArc(
                        brush = Brush.sweepGradient(
                            0f to Color.Transparent,
                            0.72f to Color.Transparent,
                            1f to activeColor.copy(alpha = 0.65f),
                        ),
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            } else if (isVerified) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(StatusSuccess.copy(alpha = 0.28f), Color.Transparent),
                        center = center,
                        radius = maxR,
                    ),
                    radius = maxR,
                    center = center,
                )
            }
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size * 0.46f)
                .graphicsLayer {
                    scaleX = coreScale
                    scaleY = coreScale
                }
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(activeColor.copy(alpha = 0.24f), SurfaceCard),
                    ),
                )
                .border(1.5.dp, activeColor.copy(alpha = 0.55f), CircleShape),
        ) {
            Icon(
                imageVector = when {
                    isVerified -> Icons.Rounded.VerifiedUser
                    isHandshaking -> Icons.Rounded.BluetoothConnected
                    isScanning -> Icons.Rounded.Sensors
                    isFailed -> Icons.Rounded.ErrorOutline
                    else -> Icons.Rounded.Lock
                },
                contentDescription = null,
                tint = if (isVerified || isScanning || isHandshaking || isFailed) activeColor else TextSecondary,
                modifier = Modifier.size(size * 0.22f),
            )
        }
    }
}
