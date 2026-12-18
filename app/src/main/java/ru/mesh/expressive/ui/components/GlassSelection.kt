package ru.mesh.expressive.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import ru.mesh.expressive.ui.theme.LocalUiCustomization
import ru.mesh.expressive.ui.theme.UiOption
import ru.mesh.expressive.ui.theme.allowsGlassEffects
import kotlin.math.abs

/** A single lens behind all the targets. The targets keep their own size, gesture and semantics. */
internal class GlassSelection(
    val indicator: Modifier,
    private val slots: List<MutableState<Rect>>
) {
    fun slot(index: Int) = Modifier.onPlaced { item ->
        slots[index].value = Rect(item.positionInParent(), item.size.toSize())
    }
}

@Composable
internal fun glassSelection(
    track: GlassTrack?, selected: Int, count: Int, vertical: Boolean = false
): GlassSelection? {
    val options = LocalUiCustomization.current
    if (track == null || !options.allowsGlassEffects || selected !in 0 until count) return null

    val animated = options.movingGlass && LocalFluidEffectsAllowed.current && reMeshMotionEnabled()
    val tuning = options.motionTuning
    val slots = remember(count, vertical) { List(count) { mutableStateOf(Rect.Zero) } }
    val target = selected.toFloat()
    val front = animateFloatAsState(target, reMeshTween(tuning.duration(246), animated), label = "glassFront")
    val back = animateFloatAsState(target, reMeshTween(tuning.duration(336), animated), label = "glassBack")
    val accent = MaterialTheme.colorScheme.primary
    val dark = track.dark
    val material = GlassMaterial.entries[options[UiOption.GLASS_MATERIAL]]
    val indicator = Modifier.drawWithCache {
        val reach = (12f + tuning.spring * .23f).dp.toPx() * (tuning.depth / 25f).coerceAtMost(1.4f)
        val reflective = material.reflection
        val sky = lerp(accent, Color(0xFF8DE8FA), .71f)
        val pearl = lerp(accent, Color.White, .7f)
        val body = Brush.linearGradient(
            0f to track.lens, .50f to track.lens, 1f to track.reflected
        )
        val refraction = Brush.verticalGradient(
            0f to Color.White.copy(alpha = reflective * .66f),
            .10f to pearl.copy(alpha = reflective * .20f),
            .34f to Color.Transparent,
            .70f to Color.Transparent,
            .89f to Color.Black.copy(alpha = material.depth * .11f),
            1f to sky.copy(alpha = reflective * .54f)
        )
        val highlight = Brush.linearGradient(
            0f to Color.White,
            .25f to (if (dark) pearl else accent).copy(alpha = if (dark) .66f else .38f),
            .47f to accent.copy(alpha = if (dark) .28f else .52f),
            .69f to sky.copy(alpha = .28f),
            1f to (if (dark) Color.White else accent.copy(alpha = .72f))
        )
        val glint = Brush.verticalGradient(listOf(Color.White, sky.copy(alpha = .07f), Color.White))
        val lip = Stroke(1.25.dp.toPx())
        val bevel = Stroke(2.4.dp.toPx())
        val radius = options.radius?.dp?.toPx() ?: Float.POSITIVE_INFINITY
        val shade = Color.Black.copy(alpha = material.depth * if (dark) .36f else .32f)
        val gap = 1.3.dp.toPx()
        onDrawBehind {
            fun slot(at: Float) = glassSlot(at, count) { slots[it].value }
            val head = slot(if (animated) front.value else target) ?: return@onDrawBehind
            val tail = if (animated) slot(back.value) ?: head else head
            val frame = stretchLens(head, tail, reach, vertical)
            if (frame.minDimension <= 2f * gap) return@onDrawBehind
            val energy = (abs(frame.width - head.width) + abs(frame.height - head.height)) / maxOf(1f, reach)
            inset(frame.left + gap, frame.top + gap, size.width - frame.right + gap, size.height - frame.bottom + gap) {
                val corner = CornerRadius(minOf(radius, size.minDimension / 2f))
                drawRoundRect(shade, topLeft = Offset(0f, gap), cornerRadius = corner)
                drawRoundRect(body, cornerRadius = corner, alpha = .93f)
                drawRoundRect(refraction, cornerRadius = corner)
                if (options[UiOption.OUTLINE] != 2) {
                    drawRoundRect(highlight, cornerRadius = corner, style = lip)
                    if (energy > .001f) drawRoundRect(glint, cornerRadius = corner, style = bevel, alpha = energy * .8f)
                }
            }
        }
    }
    return GlassSelection(indicator, slots)
}
