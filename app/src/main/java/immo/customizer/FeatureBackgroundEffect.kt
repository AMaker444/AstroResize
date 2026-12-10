package immo.customizer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun FeatureBackgroundEffect(
    dark: Boolean,
    surface: Color,
    accent: Color,
    modifier: Modifier = Modifier,
    animationEnabled: Boolean = true,
) {
    val time = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(animationEnabled) {
        if (!animationEnabled) return@LaunchedEffect
        var previous = System.nanoTime()
        while (isActive) {
            delay(33L)
            val now = System.nanoTime()
            time.floatValue += (now - previous) / 1_000_000_000f
            previous = now
        }
    }
    Canvas(modifier.fillMaxSize()) {
        drawRect(surface)
        val t = time.floatValue
        val w = size.width
        val h = size.height
        val intensity = if (dark) 0.28f else 0.18f
        fun glow(center: Offset, radius: Float, color: Color, alpha: Float) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(color.copy(alpha = alpha), color.copy(alpha = 0f)),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )
        }
        repeat(3) { i ->
            val phase = t * 0.14f + i * 2.1f
            val cx = w * (0.5f + 0.36f * sin(phase))
            val cy = h * (0.40f + 0.28f * cos(phase * 0.72f))
            glow(
                center = Offset(cx, cy),
                radius = w * 0.86f,
                color = if (i == 1) Color(0xFF9C78E8) else accent,
                alpha = intensity,
            )
        }
    }
}
