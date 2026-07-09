package io.github.debugjeff.deaddrop.ui.theme

import android.graphics.Bitmap
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntSize
import kotlin.math.ceil
import kotlin.random.Random

// Each noise block covers this many device pixels. Small enough to read as
// grain, large enough that generating it is cheap.
private const val BlockSizePx = 2

/**
 * Film grain overlay, generated procedurally per block rather than sampled
 * from a scaled asset, so it stays crisp instead of blurring at different
 * screen densities. Applied once at [AmbientBackground], not per screen.
 */
fun Modifier.grainOverlay(opacity: Float = 0.07f): Modifier = drawWithCache {
    val blockWidth = ceil(size.width / BlockSizePx).toInt().coerceAtLeast(1)
    val blockHeight = ceil(size.height / BlockSizePx).toInt().coerceAtLeast(1)
    val noise = noiseBitmap(blockWidth, blockHeight).asImageBitmap()
    val dstSize = IntSize(size.width.toInt(), size.height.toInt())

    onDrawWithContent {
        drawContent()
        drawImage(
            image = noise,
            dstSize = dstSize,
            alpha = opacity,
            blendMode = BlendMode.Overlay,
            // Nearest-neighbor upscale so blocks stay crisp squares instead
            // of a smoothed-out gradient.
            filterQuality = FilterQuality.None,
        )
    }
}

private fun noiseBitmap(width: Int, height: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val random = Random(seed = 7)
    val pixels = IntArray(width * height) {
        val value = random.nextInt(256)
        (0xFF shl 24) or (value shl 16) or (value shl 8) or value
    }
    bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
    return bitmap
}
