package io.github.debugjeff.deaddrop.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

// Dark only, always. This is a private, quiet app, not something that
// should flip to a bright theme because the system does.
private val DeadDropColorScheme = darkColorScheme(
    primary = AccentBlue,
    secondary = AccentViolet,
    background = SurfaceBase,
    surface = SurfaceBase,
    surfaceVariant = SurfaceCard,
    onPrimary = TextPrimary,
    onSecondary = TextPrimary,
    onBackground = TextPrimary,
    onSurface = TextPrimary,
    onSurfaceVariant = TextSecondary,
    outline = BorderGlassTop,
    error = StatusError,
)

@Composable
fun DeadDropTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DeadDropColorScheme,
        typography = Typography,
        content = content,
    )
}
