package io.github.debugjeff.deaddrop.ui.onboarding

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.debugjeff.deaddrop.ui.components.VaultBadge
import io.github.debugjeff.deaddrop.ui.theme.AccentBlue
import io.github.debugjeff.deaddrop.ui.theme.AmbientBackground
import io.github.debugjeff.deaddrop.ui.theme.BorderGlassTop
import io.github.debugjeff.deaddrop.ui.theme.GlassCard
import io.github.debugjeff.deaddrop.ui.theme.PrimaryButton
import io.github.debugjeff.deaddrop.ui.theme.StatusSuccess
import io.github.debugjeff.deaddrop.ui.theme.TextPrimary
import io.github.debugjeff.deaddrop.ui.theme.TextSecondary
import kotlinx.coroutines.launch

private data class OnboardingSlide(
    val badge: String,
    val title: String,
    val body: String,
    val icon: ImageVector,
    val visualType: Int,
)

private val Slides = listOf(
    OnboardingSlide(
        badge = "ZERO CLOUD · AES-256-GCM",
        title = "Encrypted on your device, nowhere else",
        body = "No accounts, no servers, no cloud backups. Every note is sealed at rest with hardware-backed keys and decrypted strictly in memory.",
        icon = Icons.Rounded.Shield,
        visualType = 0,
    ),
    OnboardingSlide(
        badge = "CRYPTOGRAPHIC PROXIMITY",
        title = "Proof of presence, not just signal strength",
        body = "Vault-tier notes unlock only when your trusted phone completes a 30-second rolling HKDF + HMAC-SHA256 BLE handshake nearby.",
        icon = Icons.Rounded.BluetoothConnected,
        visualType = 1,
    ),
    OnboardingSlide(
        badge = "IN-PERSON TRUST",
        title = "Pair once via QR code",
        body = "Exchange a one-time 256-bit secret face-to-face and verify the 4-group fingerprint. Add an optional recovery passphrase anytime.",
        icon = Icons.Rounded.QrCode2,
        visualType = 2,
    ),
)

@Composable
fun WelcomeScreen(onContinue: () -> Unit) {
    val pagerState = rememberPagerState(pageCount = { Slides.size })
    val scope = rememberCoroutineScope()
    val isLast = pagerState.currentPage == Slides.lastIndex

    val glowAlignment = when (pagerState.currentPage) {
        0 -> Alignment.TopStart
        1 -> Alignment.CenterEnd
        else -> Alignment.BottomStart
    }

    AmbientBackground(glowAlignment = glowAlignment) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "DeadDrop",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                if (!isLast) {
                    Text(
                        text = "Skip",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onContinue)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) { page ->
                val slide = Slides[page]
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    OnboardingIllustration(
                        icon = slide.icon,
                        visualType = slide.visualType,
                    )
                    Spacer(modifier = Modifier.height(32.dp))
                    VaultBadge(text = slide.badge, accentColor = StatusSuccess)
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = slide.title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = slide.body,
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            // Animated capsule page indicators
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(vertical = 20.dp),
            ) {
                repeat(Slides.size) { index ->
                    val active = index == pagerState.currentPage
                    val dotWidth by animateDpAsState(
                        targetValue = if (active) 28.dp else 8.dp,
                        label = "dot-width",
                    )
                    Box(
                        modifier = Modifier
                            .height(8.dp)
                            .width(dotWidth)
                            .clip(CircleShape)
                            .background(if (active) AccentBlue else BorderGlassTop.copy(alpha = 0.4f)),
                    )
                }
            }

            PrimaryButton(
                text = if (isLast) "Set up app PIN" else "Continue",
                onClick = {
                    if (isLast) {
                        onContinue()
                    } else {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun OnboardingIllustration(
    icon: ImageVector,
    visualType: Int,
) {
    GlassCard(
        shape = RoundedCornerShape(32.dp),
        modifier = Modifier.size(184.dp),
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val maxR = size.minDimension * 0.44f

                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(AccentBlue.copy(alpha = 0.28f), Color.Transparent),
                        center = center,
                        radius = maxR * 1.15f,
                    ),
                    radius = maxR * 1.15f,
                    center = center,
                )

                when (visualType) {
                    0 -> {
                        drawCircle(
                            color = BorderGlassTop.copy(alpha = 0.35f),
                            radius = maxR,
                            center = center,
                            style = Stroke(width = 1.2.dp.toPx()),
                        )
                        drawCircle(
                            color = AccentBlue.copy(alpha = 0.45f),
                            radius = maxR * 0.72f,
                            center = center,
                            style = Stroke(width = 1.5.dp.toPx()),
                        )
                    }
                    1 -> {
                        listOf(0.55f, 0.78f, 1.0f).forEachIndexed { idx, factor ->
                            drawCircle(
                                color = StatusSuccess.copy(alpha = 0.45f - idx * 0.12f),
                                radius = maxR * factor,
                                center = center,
                                style = Stroke(width = 1.5.dp.toPx()),
                            )
                        }
                    }
                    else -> {
                        val inset = size.width * 0.22f
                        val boxSize = size.width - inset * 2f
                        drawRoundRect(
                            color = StatusSuccess.copy(alpha = 0.45f),
                            topLeft = Offset(inset, inset),
                            size = Size(boxSize, boxSize),
                            cornerRadius = CornerRadius(18.dp.toPx()),
                            style = Stroke(width = 1.5.dp.toPx()),
                        )
                    }
                }
            }

            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = StatusSuccess,
                modifier = Modifier.size(48.dp),
            )
        }
    }
}
