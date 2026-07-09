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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.debugjeff.deaddrop.security.PinRepository
import kotlinx.coroutines.launch
import io.github.debugjeff.deaddrop.ui.components.MAX_PIN_LENGTH
import io.github.debugjeff.deaddrop.ui.components.MIN_PIN_LENGTH
import io.github.debugjeff.deaddrop.ui.components.PinDots
import io.github.debugjeff.deaddrop.ui.components.PinKeypad
import io.github.debugjeff.deaddrop.ui.theme.PrimaryButton
import io.github.debugjeff.deaddrop.ui.theme.SecondaryButton
import io.github.debugjeff.deaddrop.ui.theme.StatusError
import io.github.debugjeff.deaddrop.ui.theme.TextSecondary

/**
 * App-open fallback when biometric auth fails or isn't available. Checks
 * against the app-specific PIN only - never the device's own lock PIN.
 */
@Composable
fun PinEntryScreen(
    pinRepository: PinRepository,
    onAuthenticated: () -> Unit,
    onRetryBiometric: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    var isVerifying by remember { mutableStateOf(false) }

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
            text = if (error) "Incorrect PIN, try again" else "Your app PIN, not your device lock",
            style = MaterialTheme.typography.bodyMedium,
            color = if (error) StatusError else TextSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(32.dp))
        PinDots(length = input.length)
        Spacer(modifier = Modifier.height(40.dp))
        PinKeypad(
            onDigit = { digit ->
                if (input.length < MAX_PIN_LENGTH) {
                    input += digit
                    error = false
                }
            },
            onBackspace = { if (input.isNotEmpty()) input = input.dropLast(1) },
        )
        Spacer(modifier = Modifier.height(24.dp))
        PrimaryButton(
            text = "Unlock",
            enabled = input.length in MIN_PIN_LENGTH..MAX_PIN_LENGTH && !isVerifying,
            onClick = {
                val pin = input.toCharArray()
                isVerifying = true
                scope.launch {
                    if (pinRepository.verifyPin(pin)) {
                        onAuthenticated()
                    } else {
                        error = true
                        input = ""
                        isVerifying = false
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
