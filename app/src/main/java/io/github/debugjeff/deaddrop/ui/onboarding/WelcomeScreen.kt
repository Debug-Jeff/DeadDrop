package io.github.debugjeff.deaddrop.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.debugjeff.deaddrop.ui.theme.AmbientBackground
import io.github.debugjeff.deaddrop.ui.theme.PrimaryButton
import io.github.debugjeff.deaddrop.ui.theme.TextSecondary

@Composable
fun WelcomeScreen(onContinue: () -> Unit) {
    AmbientBackground(glowAlignment = Alignment.TopStart) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = "Welcome to DeadDrop",
                style = MaterialTheme.typography.headlineLarge,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Notes that stay encrypted until a device you trust is nearby. " +
                    "No accounts, no cloud. Trust is set up once, between devices you own.",
                style = MaterialTheme.typography.bodyLarge,
                color = TextSecondary,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(48.dp))
            PrimaryButton(text = "Get started", onClick = onContinue)
        }
    }
}
