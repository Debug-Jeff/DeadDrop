package io.github.debugjeff.deaddrop

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.github.debugjeff.deaddrop.security.PinRepository
import io.github.debugjeff.deaddrop.ui.auth.AuthScreen
import io.github.debugjeff.deaddrop.ui.onboarding.PinSetupScreen
import io.github.debugjeff.deaddrop.ui.onboarding.WelcomeScreen
import io.github.debugjeff.deaddrop.ui.splash.SplashScreen
import io.github.debugjeff.deaddrop.ui.theme.AmbientBackground
import io.github.debugjeff.deaddrop.ui.theme.DeadDropTheme

private object Routes {
    const val Splash = "splash"
    const val OnboardingWelcome = "onboarding_welcome"
    const val OnboardingPinSetup = "onboarding_pin_setup"
    const val Auth = "auth"
    const val Main = "main"
}

// BiometricPrompt (1.1.0 stable) requires a FragmentActivity host.
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DeadDropTheme {
                DeadDropApp()
            }
        }
    }
}

@Composable
private fun DeadDropApp() {
    val navController = rememberNavController()
    val context = LocalContext.current
    val pinRepository = remember(context) { PinRepository(context) }

    fun goToMainClearingBackStack() {
        navController.navigate(Routes.Main) {
            popUpTo(navController.graph.findStartDestination().id) { inclusive = true }
            launchSingleTop = true
        }
    }

    NavHost(navController = navController, startDestination = Routes.Splash) {
        composable(Routes.Splash) {
            SplashScreen(
                onFinished = {
                    val next = if (pinRepository.isPinSet()) Routes.Auth else Routes.OnboardingWelcome
                    navController.navigate(next) {
                        popUpTo(Routes.Splash) { inclusive = true }
                    }
                },
            )
        }
        composable(Routes.OnboardingWelcome) {
            WelcomeScreen(onContinue = { navController.navigate(Routes.OnboardingPinSetup) })
        }
        composable(Routes.OnboardingPinSetup) {
            PinSetupScreen(onComplete = { goToMainClearingBackStack() })
        }
        composable(Routes.Auth) {
            AuthScreen(onAuthenticated = { goToMainClearingBackStack() })
        }
        composable(Routes.Main) {
            // Notes list + bottom dock replace this next.
            AmbientBackground(glowAlignment = Alignment.BottomEnd) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(text = "Notes list coming next", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
