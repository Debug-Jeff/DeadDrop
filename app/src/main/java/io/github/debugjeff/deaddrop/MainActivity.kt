package io.github.debugjeff.deaddrop

import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.debugjeff.deaddrop.data.NoteListItem
import io.github.debugjeff.deaddrop.security.AutoLockTimeout
import io.github.debugjeff.deaddrop.ui.auth.AuthScreen
import io.github.debugjeff.deaddrop.ui.components.BottomDock
import io.github.debugjeff.deaddrop.ui.components.MainTab
import io.github.debugjeff.deaddrop.ui.components.VaultUnlockDialog
import io.github.debugjeff.deaddrop.ui.devices.DevicesScreen
import io.github.debugjeff.deaddrop.ui.devices.PairDeviceScreen
import io.github.debugjeff.deaddrop.ui.notes.NoteEditorScreen
import io.github.debugjeff.deaddrop.ui.notes.NotesListScreen
import io.github.debugjeff.deaddrop.ui.onboarding.PinSetupScreen
import io.github.debugjeff.deaddrop.ui.onboarding.WelcomeScreen
import io.github.debugjeff.deaddrop.ui.settings.SettingsScreen
import io.github.debugjeff.deaddrop.ui.splash.SplashScreen
import io.github.debugjeff.deaddrop.ui.theme.AmbientBackground
import io.github.debugjeff.deaddrop.ui.theme.DeadDropTheme
import kotlinx.coroutines.launch

private object Routes {
    const val Splash = "splash"
    const val OnboardingWelcome = "onboarding_welcome"
    const val OnboardingPinSetup = "onboarding_pin_setup"
    const val Auth = "auth"
    const val Main = "main"
    const val NoteEditorNew = "note_editor"
    const val NoteEditorEdit = "note_editor/{noteId}"
    const val PairDevice = "pair_device"

    fun editNote(id: Long): String = "note_editor/$id"
}

// BiometricPrompt (1.1.0 stable) requires a FragmentActivity host.
class MainActivity : FragmentActivity() {
    private lateinit var container: DeadDropContainer
    private var backgroundedAtElapsedMs: Long = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Block screenshots, screen recording, and recents switcher thumbnails.
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE,
        )
        container = DeadDropContainer.getInstance(applicationContext)
        enableEdgeToEdge()
        setContent {
            DeadDropTheme {
                DeadDropApp(container = container)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val elapsedSinceStop = if (backgroundedAtElapsedMs > 0L) {
            SystemClock.elapsedRealtime() - backgroundedAtElapsedMs
        } else {
            0L
        }
        backgroundedAtElapsedMs = 0L
        val timeout = container.vaultKeyManager.sessionState.value.autoLockTimeout
        if (timeout.millis > 0L && elapsedSinceStop >= timeout.millis) {
            container.proximityVerifier.resetToIdle()
            container.vaultKeyManager.lockAll()
        }
    }

    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        if (container.consumeSuppressNextBackgroundLock()) return

        val timeout = container.vaultKeyManager.sessionState.value.autoLockTimeout
        when (timeout) {
            AutoLockTimeout.Immediate -> {
                container.proximityVerifier.resetToIdle()
                container.vaultKeyManager.lockAll()
            }
            AutoLockTimeout.Manual -> Unit
            else -> {
                backgroundedAtElapsedMs = SystemClock.elapsedRealtime()
            }
        }
    }

    override fun onDestroy() {
        if (!isChangingConfigurations) {
            container.beaconServer.stop()
            container.proximityVerifier.cancel()
        }
        super.onDestroy()
    }
}

@Composable
private fun DeadDropApp(container: DeadDropContainer) {
    val navController = rememberNavController()
    val scope = rememberCoroutineScope()
    val session by container.vaultKeyManager.sessionState.collectAsStateWithLifecycle()
    val notes by container.noteRepository.observeNotes().collectAsStateWithLifecycle(initialValue = emptyList())
    val devices by container.pairedDeviceRepository.observeDevices().collectAsStateWithLifecycle(initialValue = emptyList())
    val availableTags = remember(notes) {
        notes.filterIsInstance<NoteListItem.Unlocked>()
            .flatMap { it.tags }
            .distinct()
            .sorted()
    }

    var selectedTab by rememberSaveable { mutableStateOf(MainTab.Notes) }
    var showVaultUnlockDialog by remember { mutableStateOf(false) }
    var isWiping by remember { mutableStateOf(false) }

    fun triggerFullWipe() {
        if (isWiping) return
        isWiping = true
        scope.launch {
            try {
                container.wipeAllData()
                selectedTab = MainTab.Notes
                navController.navigate(Routes.OnboardingWelcome) {
                    popUpTo(navController.graph.findStartDestination().id) { inclusive = true }
                    launchSingleTop = true
                }
            } finally {
                isWiping = false
            }
        }
    }

    fun goAfterAuth() {
        scope.launch {
            container.vaultKeyManager.unlockAppSession()
            navController.navigate(Routes.Main) {
                popUpTo(navController.graph.findStartDestination().id) { inclusive = true }
                launchSingleTop = true
            }
            container.activeEditorDraft?.let { draft ->
                val target = draft.noteId?.let { Routes.editNote(it) } ?: Routes.NoteEditorNew
                navController.navigate(target)
            }
        }
    }

    fun lockAndReturnToAuth() {
        container.proximityVerifier.resetToIdle()
        container.vaultKeyManager.lockAll()
        navController.navigate(Routes.Auth) {
            popUpTo(navController.graph.findStartDestination().id) { inclusive = true }
            launchSingleTop = true
        }
    }

    LaunchedEffect(session.appUnlocked, isWiping) {
        if (isWiping) return@LaunchedEffect
        val currentRoute = navController.currentBackStackEntry?.destination?.route
        val onProtectedRoute = currentRoute != null &&
            currentRoute != Routes.Splash &&
            currentRoute != Routes.OnboardingWelcome &&
            currentRoute != Routes.OnboardingPinSetup &&
            currentRoute != Routes.Auth
        if (!session.appUnlocked && onProtectedRoute) {
            navController.navigate(Routes.Auth) {
                popUpTo(navController.graph.findStartDestination().id) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = Routes.Splash,
        enterTransition = { fadeIn(tween(200)) },
        exitTransition = { fadeOut(tween(150)) },
    ) {
        composable(Routes.Splash) {
            SplashScreen(
                onFinished = {
                    val next = if (container.pinRepository.isPinSet()) Routes.Auth else Routes.OnboardingWelcome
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
            PinSetupScreen(onComplete = { goAfterAuth() })
        }
        composable(Routes.Auth) {
            AuthScreen(
                onAuthenticated = { goAfterAuth() },
                onPanicWipe = { triggerFullWipe() },
            )
        }
        composable(Routes.Main) {
            val glowAlignment = when (selectedTab) {
                MainTab.Notes -> Alignment.BottomEnd
                MainTab.Devices -> Alignment.TopEnd
                MainTab.Settings -> Alignment.BottomStart
            }
            AmbientBackground(glowAlignment = glowAlignment) {
                Box(modifier = Modifier.fillMaxSize()) {
                    AnimatedContent(
                        targetState = selectedTab,
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                        label = "main-tab-content",
                    ) { tab ->
                        when (tab) {
                            MainTab.Notes -> NotesListScreen(
                                notes = notes,
                                session = session,
                                onOpenNote = { id -> navController.navigate(Routes.editNote(id)) },
                                onNewNote = {
                                    container.clearEditorDraft()
                                    navController.navigate(Routes.NoteEditorNew)
                                },
                                onDeleteNote = { id ->
                                    scope.launch { container.noteRepository.deleteNote(id) }
                                },
                                onRequestVaultUnlock = { showVaultUnlockDialog = true },
                                onLockVault = {
                                    container.proximityVerifier.resetToIdle()
                                    container.vaultKeyManager.lockVault()
                                },
                                onLockApp = { lockAndReturnToAuth() },
                            )
                            MainTab.Devices -> DevicesScreen(
                                devices = devices,
                                session = session,
                                verifier = container.proximityVerifier,
                                beaconServer = container.beaconServer,
                                deviceRepository = container.pairedDeviceRepository,
                                onLockVault = { container.vaultKeyManager.lockVault() },
                                onPairNewDevice = { navController.navigate(Routes.PairDevice) },
                            )
                            MainTab.Settings -> SettingsScreen(
                                session = session,
                                pinRepository = container.pinRepository,
                                keyManager = container.vaultKeyManager,
                                noteRepository = container.noteRepository,
                                deviceRepository = container.pairedDeviceRepository,
                                onSuppressNextBackgroundLock = { container.suppressNextBackgroundLock() },
                                onRequestVaultUnlock = { showVaultUnlockDialog = true },
                                onWipeAll = { triggerFullWipe() },
                            )
                        }
                    }

                    BottomDock(
                        selectedTab = selectedTab,
                        onSelectTab = { selectedTab = it },
                        onNewNote = if (selectedTab == MainTab.Notes) {
                            {
                                container.clearEditorDraft()
                                navController.navigate(Routes.NoteEditorNew)
                            }
                        } else {
                            null
                        },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
        composable(Routes.NoteEditorNew) {
            NoteEditorScreen(
                noteId = null,
                container = container,
                session = session,
                availableTags = availableTags,
                onRequestVaultUnlock = { showVaultUnlockDialog = true },
                onDone = { navController.popBackStack() },
            )
        }
        composable(
            route = Routes.NoteEditorEdit,
            arguments = listOf(navArgument("noteId") { type = NavType.LongType }),
        ) { entry ->
            val noteId = entry.arguments?.getLong("noteId")
            NoteEditorScreen(
                noteId = noteId,
                container = container,
                session = session,
                availableTags = availableTags,
                onRequestVaultUnlock = { showVaultUnlockDialog = true },
                onDone = { navController.popBackStack() },
            )
        }
        composable(Routes.PairDevice) {
            PairDeviceScreen(
                deviceRepository = container.pairedDeviceRepository,
                keyManager = container.vaultKeyManager,
                session = session,
                onRequestVaultUnlock = { showVaultUnlockDialog = true },
                onDone = { navController.popBackStack() },
            )
        }
    }

    if (showVaultUnlockDialog) {
        VaultUnlockDialog(
            verifier = container.proximityVerifier,
            keyManager = container.vaultKeyManager,
            hasPairedDevices = devices.isNotEmpty(),
            hasPassphrase = session.hasVaultPassphrase,
            onGoToDevices = {
                selectedTab = MainTab.Devices
                navController.navigate(Routes.PairDevice)
            },
            onUnlocked = { showVaultUnlockDialog = false },
            onDismiss = { showVaultUnlockDialog = false },
        )
    }
}
