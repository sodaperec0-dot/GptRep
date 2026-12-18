package ru.mesh.expressive.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import ru.mesh.expressive.ui.theme.LocalUiCustomization
import ru.mesh.expressive.ui.theme.UiOption

/** Cached in the lens draw cache. Only the first few dp carry the specular reflection. */
internal class GlassEdge(
    size: Size, density: Float, material: GlassMaterial, dark: Boolean,
    accent: Color, raised: Boolean, simple: Boolean
) {
    private val light = (material.reflection + if (raised) .17f else 0f).coerceAtMost(1f)
    private val shade = material.depth * (if (dark) .52f else .33f)
    private val sky = lerp(accent, Color(0xFF97EDFF), .66f)
    private val pearl = lerp(accent, Color.White, .68f)
    private val lip = Stroke(density * if (raised) 2.8f else 2f)
    private val slope = Stroke(density * if (raised) 6.4f else 4.3f)
    private val soft = Stroke(density * 13f)
    private val edge = Brush.linearGradient(
        0f to Color.White.copy(alpha = light),
        .12f to pearl.copy(alpha = light * .76f),
        .34f to sky.copy(alpha = light * .19f),
        .54f to Color.Black.copy(alpha = shade * .78f),
        .72f to accent.copy(alpha = light * .33f),
        .91f to sky.copy(alpha = light * .79f),
        1f to Color.White.copy(alpha = light),
        end = Offset(size.width, size.height)
    )
    private val curve = if (simple) null else Brush.verticalGradient(
        0f to pearl.copy(alpha = light * if (dark) .32f else .54f),
        .17f to sky.copy(alpha = light * .055f),
        .46f to Color.Transparent,
        .84f to Color.Black.copy(alpha = shade * .36f),
        1f to Color.Black.copy(alpha = shade * .68f)
    )
    private val reflection = if (!raised || simple) null else Brush.linearGradient(
        0f to Color.White.copy(alpha = light * .15f),
        .22f to sky.copy(alpha = light * .05f),
        .53f to Color.Transparent,
        .85f to accent.copy(alpha = light * .09f),
        1f to sky.copy(alpha = light * .14f),
        start = Offset(0f, size.height * .04f), end = Offset(size.width * .96f, size.height)
    )

    private val caustic = if (reflection == null) null else Brush.radialGradient(
        0f to Color.White, .30f to pearl.copy(alpha = .6f), .68f to sky.copy(alpha = .23f),
        1f to sky.copy(alpha = 0f), center = Offset.Zero, radius = 1f
    )

    fun draw(scope: DrawScope, outline: Outline, phase: Float?) = with(scope) {
        if (reflection != null) drawOutline(outline, reflection, style = soft)
        if (curve != null) drawOutline(outline, curve, style = slope)
        drawOutline(outline, edge, style = lip)
        if (caustic != null && phase != null) {
            val position = size.width * (.11f + phase * .78f)
            val spread = minOf(size.width * .30f, 104.dp.toPx())
            fun ray(x: Float, y: Float, width: Float, height: Float, opacity: Float) {
                translate(x, y) {
                    scale(width, height, pivot = Offset.Zero) {
                        drawCircle(caustic, radius = 1f, center = Offset.Zero, alpha = light * opacity)
                    }
                }
            }
            ray(position, 0f, spread, 6.dp.toPx(), .62f)
            ray(position, 0f, spread * .69f, 1.8.dp.toPx(), .90f)
            ray(size.width - position, size.height, spread * .8f, 4.dp.toPx(), .68f)
        }
    }
}

/** Observe the original gesture. A release completes the glint even for a very quick tap. */
@Composable
internal fun Modifier.reactiveGlass(shape: Shape, enabled: Boolean): Modifier {
    if (!enabled || !LocalFluidEffectsAllowed.current || !reMeshMotionEnabled()) return this
    val options = LocalUiCustomization.current
    val strength = options.glassResponse
    if (strength <= 0f) return this
    val showEdge = options[UiOption.OUTLINE] == 0
    val tuning = options.motionTuning
    val accent = MaterialTheme.colorScheme.primary
    var point by remember(tuning) { mutableStateOf(Offset.Unspecified) }
    val phase = remember(tuning) { Animatable(0f) }
    return pointerInput(tuning) {
        coroutineScope {
            var pulse: Job? = null
            awaitEachGesture {
                val touch = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                pulse?.cancel()
                point = touch.position
                pulse = launch { phase.animateTo(1f, reMeshTween(tuning.duration(130))) }
                var tap = false
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == touch.id } ?: break
                        if (event.changes.size != 1 ||
                            (change.position - touch.position).getDistance() > viewConfiguration.touchSlop) break
                        point = change.position
                        if (!change.pressed) {
                            tap = true
                            break
                        }
                    }
                } finally {
                    pulse?.cancel()
                    pulse = launch {
                        if (tap && phase.value < .6f) phase.animateTo(.6f, reMeshTween(tuning.duration(68)))
                        phase.animateTo(0f, reMeshTween(tuning.duration(if (tap) 350 else 100)))
                        point = Offset.Unspecified
                    }
                }
            }
        }
    }.drawWithCache {
        if (!point.isSpecified || size.minDimension <= 0f) return@drawWithCache onDrawWithContent { drawContent() }
        val center = Offset(point.x.coerceIn(0f, size.width), point.y.coerceIn(0f, size.height))
        val outline = shape.createOutline(size, layoutDirection, this)
        val mask = Path().apply { addOutline(outline) }
        val light = lerp(accent, Color(0xFFD4FBFF), .71f)
        val glint = Brush.radialGradient(
            0f to Color.White, .54f to light, 1f to light.copy(alpha = 0f),
            center = center, radius = maxOf(88.dp.toPx(), size.minDimension * .76f)
        )
        val halo = Brush.radialGradient(
            0f to light.copy(alpha = .10f), .36f to accent.copy(alpha = .06f), 1f to Color.Transparent,
            center = center, radius = 116.dp.toPx()
        )
        val bevel = Stroke(6.dp.toPx())
        val lip = Stroke(2.5.dp.toPx())
        onDrawWithContent {
            drawContent()
            val power = (phase.value * strength).coerceIn(0f, 1f)
            if (power > .001f) clipPath(mask) {
                drawRect(halo, alpha = power)
                if (showEdge) {
                    drawOutline(outline, glint, alpha = power * .34f, style = bevel)
                    drawOutline(outline, glint, alpha = power, style = lip)
                }
            }
        }
    }
}
