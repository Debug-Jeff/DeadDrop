package io.github.debugjeff.deaddrop.ui.auth

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import io.github.debugjeff.deaddrop.security.BiometricAuthenticator
import io.github.debugjeff.deaddrop.security.BiometricResult
import io.github.debugjeff.deaddrop.security.PinRepository
import io.github.debugjeff.deaddrop.ui.theme.AmbientBackground

/**
 * App-open gate: biometric first, falling through to the app PIN on
 * failure or unavailability. Never falls back to the device's own lock
 * screen credential.
 */
@Composable
fun AuthScreen(
    onAuthenticated: () -> Unit,
    onPanicWipe: () -> Unit = {},
) {
    val context = LocalContext.current
    val activity = remember(context) { context as FragmentActivity }
    val authenticator = remember(activity) { BiometricAuthenticator(activity) }
    val pinRepository = remember(context) { PinRepository(context) }

    var showPinFallback by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(attempt) {
        if (!authenticator.isAvailable()) {
            showPinFallback = true
            return@LaunchedEffect
        }
        when (authenticator.authenticate(title = "Unlock DeadDrop")) {
            BiometricResult.Success -> onAuthenticated()
            is BiometricResult.Cancelled, is BiometricResult.Failed -> showPinFallback = true
        }
    }

    AmbientBackground(glowAlignment = Alignment.TopStart) {
        if (showPinFallback) {
            PinEntryScreen(
                pinRepository = pinRepository,
                onAuthenticated = onAuthenticated,
                onPanicWipe = onPanicWipe,
                onRetryBiometric = {
                    showPinFallback = false
                    attempt++
                },
            )
        } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(text = "DeadDrop", style = MaterialTheme.typography.headlineMedium)
            }
        }
    }
}
