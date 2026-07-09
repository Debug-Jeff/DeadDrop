package io.github.debugjeff.deaddrop.ui.theme

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/**
 * Shared animation specs so every screen moves at the same pace instead of
 * each one picking its own durations and easing.
 */
object Motion {
    const val EnterDurationMs = 600
    const val TransitionDurationMs = 300

    val Easing = FastOutSlowInEasing

    fun <T> enterTween() = tween<T>(durationMillis = EnterDurationMs, easing = Easing)
    fun <T> transitionTween() = tween<T>(durationMillis = TransitionDurationMs, easing = Easing)

    /** Used for press feedback on buttons and tappable cards. */
    val PressSpring = spring<Float>(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMedium,
    )

    const val PressedScale = 0.97f
}
