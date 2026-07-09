package io.github.debugjeff.deaddrop.ui.onboarding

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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.debugjeff.deaddrop.security.PinRepository
import kotlinx.coroutines.launch
import io.github.debugjeff.deaddrop.ui.components.MAX_PIN_LENGTH
import io.github.debugjeff.deaddrop.ui.components.MIN_PIN_LENGTH
import io.github.debugjeff.deaddrop.ui.components.PinDots
import io.github.debugjeff.deaddrop.ui.components.PinKeypad
import io.github.debugjeff.deaddrop.ui.theme.AmbientBackground
import io.github.debugjeff.deaddrop.ui.theme.PrimaryButton
import io.github.debugjeff.deaddrop.ui.theme.StatusError
import io.github.debugjeff.deaddrop.ui.theme.TextSecondary

private enum class SetupStage { Create, Confirm }

/**
 * First-run PIN creation: enter, then confirm. This PIN is the app-open
 * fallback for when biometric auth fails or isn't available - distinct from
 * the device's own lock PIN and from the vault passphrase.
 */
@Composable
fun PinSetupScreen(onComplete: () -> Unit) {
    val context = LocalContext.current
    val pinRepository = remember { PinRepository(context) }
    val scope = rememberCoroutineScope()

    var stage by remember { mutableStateOf(SetupStage.Create) }
    var firstPin by remember { mutableStateOf("") }
    var input by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    AmbientBackground(glowAlignment = Alignment.TopEnd) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = if (stage == SetupStage.Create) "Create an app PIN" else "Confirm your PIN",
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = error ?: if (stage == SetupStage.Create) {
                    "Used if biometric unlock isn't available. 4 to 6 digits."
                } else {
                    "Enter it once more"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (error != null) StatusError else TextSecondary,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(32.dp))
            PinDots(length = input.length)
            Spacer(modifier = Modifier.height(40.dp))
            PinKeypad(
                onDigit = { digit ->
                    if (input.length < MAX_PIN_LENGTH) {
                        input += digit
                        error = null
                    }
                },
                onBackspace = { if (input.isNotEmpty()) input = input.dropLast(1) },
            )
            Spacer(modifier = Modifier.height(24.dp))
            PrimaryButton(
                text = if (stage == SetupStage.Create) "Continue" else "Confirm",
                enabled = input.length in MIN_PIN_LENGTH..MAX_PIN_LENGTH && !isSaving,
                onClick = {
                    when (stage) {
                        SetupStage.Create -> {
                            firstPin = input
                            input = ""
                            stage = SetupStage.Confirm
                        }
                        SetupStage.Confirm -> {
                            if (input == firstPin) {
                                val pin = input.toCharArray()
                                isSaving = true
                                scope.launch {
                                    pinRepository.setPin(pin)
                                    onComplete()
                                }
                            } else {
                                error = "PINs didn't match, try again"
                                input = ""
                                firstPin = ""
                                stage = SetupStage.Create
                            }
                        }
                    }
                },
            )
        }
    }
}
