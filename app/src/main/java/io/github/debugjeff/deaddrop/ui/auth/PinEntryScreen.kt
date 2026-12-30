package io.github.debugjeff.deaddrop.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.debugjeff.deaddrop.security.PinRepository
import io.github.debugjeff.deaddrop.security.PinVerifyResult
import io.github.debugjeff.deaddrop.ui.components.MAX_PIN_LENGTH
import io.github.debugjeff.deaddrop.ui.components.MIN_PIN_LENGTH
import io.github.debugjeff.deaddrop.ui.components.PinDots
import io.github.debugjeff.deaddrop.ui.components.PinKeypad
import io.github.debugjeff.deaddrop.ui.theme.PrimaryButton
import io.github.debugjeff.deaddrop.ui.theme.SecondaryButton
import io.github.debugjeff.deaddrop.ui.theme.StatusError
import io.github.debugjeff.deaddrop.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * App-open fallback when biometric auth fails or isn't available. Checks
 * against the app-specific PIN only - never the device's own lock PIN - and
 * enforces progressive cooldown lockouts on repeated wrong attempts.
 */
@Composable
fun PinEntryScreen(
    pinRepository: PinRepository,
    onAuthenticated: () -> Unit,
    onRetryBiometric: (() -> Unit)?,
    onPanicWipe: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isVerifying by remember { mutableStateOf(false) }
    var cooldownMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(Unit) {
        cooldownMs = pinRepository.cooldownRemainingMillis()
    }

    LaunchedEffect(cooldownMs > 0L) {
        while (cooldownMs > 0L) {
            delay(1_000L)
            cooldownMs = pinRepository.cooldownRemainingMillis()
        }
    }

    val lockedOut = cooldownMs > 0L
    val subtitle = when {
        lockedOut -> "Too many attempts. Try again in ${(cooldownMs / 1000L) + 1}s"
        errorMessage != null -> errorMessage!!
        else -> "Your app PIN, not your device lock"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "Enter your PIN",
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = if (lockedOut || errorMessage != null) StatusError else TextSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(32.dp))
        PinDots(length = input.length)
        Spacer(modifier = Modifier.height(40.dp))
        PinKeypad(
            onDigit = { digit ->
                if (!lockedOut && input.length < MAX_PIN_LENGTH) {
                    input += digit
                    errorMessage = null
                }
            },
            onBackspace = { if (input.isNotEmpty()) input = input.dropLast(1) },
        )
        Spacer(modifier = Modifier.height(24.dp))
        PrimaryButton(
            text = if (isVerifying) "Checking..." else "Unlock",
            enabled = !lockedOut && input.length in MIN_PIN_LENGTH..MAX_PIN_LENGTH && !isVerifying,
            onClick = {
                val pin = input.toCharArray()
                isVerifying = true
                scope.launch {
                    val result = pinRepository.verifyPinWithThrottle(pin)
                    pin.fill('\u0000')
                    when (result) {
                        PinVerifyResult.Success -> onAuthenticated()
                        is PinVerifyResult.Wrong -> {
                            val wipeWarn = result.attemptsRemainingBeforeWipe?.let {
                                " · $it left before wipe"
                            }.orEmpty()
                            errorMessage = "Incorrect PIN (${result.attemptsRemainingBeforeCooldown} tries left$wipeWarn)"
                            input = ""
                            isVerifying = false
                        }
                        is PinVerifyResult.Cooldown -> {
                            cooldownMs = result.remainingMillis
                            errorMessage = result.attemptsRemainingBeforeWipe?.let {
                                "$it attempts left before automatic vault wipe"
                            }
                            input = ""
                            isVerifying = false
                        }
                        PinVerifyResult.WipeTriggered -> {
                            input = ""
                            onPanicWipe()
                        }
                    }
                }
            },
        )
        if (onRetryBiometric != null) {
            Spacer(modifier = Modifier.height(16.dp))
            SecondaryButton(text = "Try biometric again", onClick = onRetryBiometric)
        }
    }
}
