package ru.mesh.expressive.ui.components

import androidx.compose.animation.core.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush

@Composable
internal fun Modifier.meshGlassBackdrop(animate: Boolean, duration: Int, strength: Float): Modifier {
    val colors = MaterialTheme.colorScheme
    val motion = if (animate) {
        rememberInfiniteTransition(label = "glassBackdrop").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(duration, easing = EaseInOutSine), RepeatMode.Reverse),
            label = "glassLight"
        )
    } else null
    return drawWithCache {
        val radius = (size.maxDimension * 0.75f).coerceAtLeast(1f)
        val tintTop = Brush.radialGradient(
            listOf(colors.primaryContainer.copy(alpha = (0.78f * strength).coerceAtMost(1f)), colors.primaryContainer.copy(alpha = 0f)),
            center = Offset(size.width * 0.1f, size.height * 0.13f),
            radius = radius
        )
        val tintBottom = Brush.radialGradient(
            listOf(colors.tertiaryContainer.copy(alpha = (0.66f * strength).coerceAtMost(1f)), colors.tertiaryContainer.copy(alpha = 0f)),
            center = Offset(size.width * 0.9f, size.height * 0.94f),
            radius = radius
        )
        onDrawBehind {
            drawRect(colors.background)
            val shift = motion?.value ?: 0.4f
            translate(left = size.width * shift * 0.45f) {
                drawRect(tintTop, topLeft = Offset(-size.width, 0f), size = size.copy(width = size.width * 2))
            }
            translate(left = -size.width * shift * 0.4f) {
                drawRect(tintBottom, size = size.copy(width = size.width * 2))
            }
        }
    }
}
