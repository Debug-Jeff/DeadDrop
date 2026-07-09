package io.github.debugjeff.deaddrop.ui.splash

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.tooling.preview.Preview
import io.github.debugjeff.deaddrop.ui.theme.AmbientBackground
import io.github.debugjeff.deaddrop.ui.theme.DeadDropTheme
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private const val AppName = "DeadDrop"
private const val StaggerMs = 45L
private const val HoldDurationMs = 400L
private val SettleSpring = spring<Float>(
    dampingRatio = Spring.DampingRatioMediumBouncy,
    stiffness = 380f,
)

private data class LetterStart(val offset: Offset, val rotationDegrees: Float)

/**
 * Runs once on cold start while initial Keystore/DB checks happen. Each
 * letter starts scaled down and rotated at a random point around the edges,
 * then springs inward to assemble the wordmark, settling with a slight
 * bounce rather than stopping dead.
 */
@Composable
fun SplashScreen(onFinished: suspend () -> Unit) {
    val letters = remember { AppName.toList() }
    val starts = remember {
        List(letters.size) {
            val angle = Random.nextFloat() * (2f * PI.toFloat())
            val radius = 220f + Random.nextFloat() * 180f
            LetterStart(
                offset = Offset(cos(angle) * radius, sin(angle) * radius),
                rotationDegrees = (Random.nextFloat() - 0.5f) * 300f,
            )
        }
    }

    val offsetX = remember { starts.map { Animatable(it.offset.x) } }
    val offsetY = remember { starts.map { Animatable(it.offset.y) } }
    val scale = remember { letters.map { Animatable(0.35f) } }
    val rotation = remember { starts.map { Animatable(it.rotationDegrees) } }
    val alpha = remember { letters.map { Animatable(0.15f) } }

    LaunchedEffect(Unit) {
        coroutineScope {
            letters.indices.forEach { i ->
                launch {
                    delay(i * StaggerMs)
                    launch { offsetX[i].animateTo(0f, SettleSpring) }
                    launch { offsetY[i].animateTo(0f, SettleSpring) }
                    launch { scale[i].animateTo(1f, SettleSpring) }
                    launch { rotation[i].animateTo(0f, SettleSpring) }
                    launch { alpha[i].animateTo(1f, SettleSpring) }
                }
            }
        }
        delay(HoldDurationMs)
        onFinished()
    }

    AmbientBackground(glowAlignment = Alignment.TopStart) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Row {
                letters.forEachIndexed { i, letter ->
                    Text(
                        text = letter.toString(),
                        style = MaterialTheme.typography.headlineLarge,
                        modifier = Modifier.graphicsLayer {
                            translationX = offsetX[i].value
                            translationY = offsetY[i].value
                            scaleX = scale[i].value
                            scaleY = scale[i].value
                            rotationZ = rotation[i].value
                            this.alpha = alpha[i].value
                        },
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun SplashScreenPreview() {
    DeadDropTheme {
        SplashScreen(onFinished = {})
    }
}
