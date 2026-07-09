package io.github.debugjeff.deaddrop.ui.theme

import android.graphics.RuntimeShader
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.runtime.withFrameNanos

/**
 * Fullscreen backdrop shared by every screen: a near-black base, an
 * AGSL-driven glow that warps and drifts organically (light moving behind
 * glass) rather than a static gradient, and a low-opacity grain overlay on
 * top. The glow's origin can shift per screen (top-left on splash,
 * bottom-right on the notes list, etc.) for visual rhythm without every
 * screen re-implementing the shader.
 */
@Composable
fun AmbientBackground(
    modifier: Modifier = Modifier,
    glowAlignment: Alignment = Alignment.TopStart,
    content: @Composable () -> Unit,
) {
    val glowModifier = if (LocalInspectionMode.current) {
        // The AGSL shader needs a real GPU-backed canvas; skip it in the
        // layout preview and fall back to the plain base color.
        Modifier
    } else {
        rememberShaderGlowModifier(glowAlignment)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(SurfaceBase)
            .then(glowModifier)
            .grainOverlay(),
    ) {
        content()
    }
}

@Composable
private fun rememberShaderGlowModifier(glowAlignment: Alignment): Modifier {
    val shader = remember { RuntimeShader(AmbientGlowShader) }
    var timeSeconds by remember { mutableFloatStateOf(0f) }
    val origin = remember(glowAlignment) { glowOrigin(glowAlignment) }

    LaunchedEffect(Unit) {
        val startNanos = withFrameNanos { it }
        while (true) {
            withFrameNanos { frameNanos ->
                timeSeconds = (frameNanos - startNanos) / 1_000_000_000f
            }
        }
    }

    return Modifier.drawWithCache {
        shader.setFloatUniform("iResolution", size.width, size.height)
        shader.setFloatUniform("iOrigin", origin.x, origin.y)
        val brush = ShaderBrush(shader)
        onDrawBehind {
            shader.setFloatUniform("iTime", timeSeconds)
            drawRect(brush = brush)
        }
    }
}

/** UV-space (0..1) bias point for the glow, per screen corner. */
private fun glowOrigin(alignment: Alignment): Offset {
    val x = when (alignment) {
        Alignment.TopStart, Alignment.CenterStart, Alignment.BottomStart -> 0.18f
        Alignment.TopEnd, Alignment.CenterEnd, Alignment.BottomEnd -> 0.82f
        else -> 0.5f
    }
    val y = when (alignment) {
        Alignment.TopStart, Alignment.TopCenter, Alignment.TopEnd -> 0.18f
        Alignment.BottomStart, Alignment.BottomCenter, Alignment.BottomEnd -> 0.82f
        else -> 0.5f
    }
    return Offset(x, y)
}
