package io.github.debugjeff.deaddrop.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

val GlassCardShape: Shape = RoundedCornerShape(20.dp)

/**
 * A frosted-glass surface: semi-transparent dark fill, a hairline gradient
 * border that's brighter at the top edge like light catching glass, rounded
 * corners instead of a drop shadow.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = GlassCardShape,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(SurfaceCard)
            .border(
                BorderStroke(1.dp, Brush.verticalGradient(listOf(BorderGlassTop, BorderGlassBottom))),
                shape,
            ),
    ) {
        content()
    }
}
