package ru.mesh.expressive.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
    track: GlassTrack?,
    selected: Int,
    count: Int,
    vertical: Boolean = false,
    livePosition: (() -> Float)? = null
): GlassSelection? {
    val options = LocalUiCustomization.current
    if (track == null || !options.allowsGlassEffects || selected !in 0 until count) return null

    val animated = options.movingGlass && LocalFluidEffectsAllowed.current && reMeshMotionEnabled()
    val tuning = options.motionTuning
    val speedFactor = tuning.speed / 100f
    val speedSq = speedFactor * speedFactor
    val frontSpec = if (animated && tuning.spring > 0) {
        spring<Float>(
            dampingRatio = (.86f - tuning.spring * .0016f).coerceIn(.70f, .90f),
            stiffness = (560f * speedSq).coerceIn(180f, 1400f)
        )
    } else reMeshTween(tuning.duration(246), animated)
    val backSpec = if (animated && tuning.spring > 0) {
        spring<Float>(
            dampingRatio = (.90f - tuning.spring * .0012f).coerceIn(.74f, .94f),
            stiffness = (330f * speedSq).coerceIn(120f, 920f)
        )
    } else reMeshTween(tuning.duration(336), animated)

    val slots = remember(count, vertical) { List(count) { mutableStateOf(Rect.Zero) } }
    val target = selected.toFloat()
    val front = animateFloatAsState(target, frontSpec, label = "glassFront")
    val back = animateFloatAsState(target, backSpec, label = "glassBack")
    val accent = MaterialTheme.colorScheme.primary
    val dark = track.dark
    val material = GlassMaterial.entries[options[UiOption.GLASS_MATERIAL]]
    val indicator = Modifier.drawWithCache {
        val reach = (14f + tuning.spring * .25f).dp.toPx() * (tuning.depth / 25f).coerceAtMost(1.4f)
        val reflective = material.reflection
        val prism = (material.dispersion / 2f).coerceIn(.15f, 1f)
        val sky = lerp(accent, Color(0xFF8DE8FA), .72f)
        val pearl = lerp(accent, Color.White, .74f)
        val prismTint = lerp(accent, Color(0xFFFFD8F2), .48f)
        val body = Brush.linearGradient(
            0f to track.lens, .48f to track.lens, 1f to track.reflected
        )
        val refraction = Brush.verticalGradient(
            0f to Color.White.copy(alpha = reflective * if (dark) .70f else .78f),
            .12f to pearl.copy(alpha = reflective * .22f),
            .34f to Color.Transparent,
            .70f to Color.Transparent,
            .88f to Color.Black.copy(alpha = material.depth * if (dark) .14f else .07f),
            1f to sky.copy(alpha = reflective * .58f)
        )
        val highlight = Brush.linearGradient(
            0f to Color.White,
            .22f to (if (dark) pearl else accent).copy(alpha = if (dark) .72f else .40f),
            .46f to accent.copy(alpha = if (dark) .30f else .52f),
            .66f to prismTint.copy(alpha = .24f * prism + .10f),
            .82f to sky.copy(alpha = .38f),
            1f to (if (dark) Color.White else accent.copy(alpha = .74f))
        )
        val innerRim = Brush.linearGradient(
            0f to Color.White.copy(alpha = reflective * if (dark) .42f else .56f),
            .50f to Color.Transparent,
            1f to sky.copy(alpha = reflective * .44f)
        )
        val glint = Brush.verticalGradient(listOf(Color.White, sky.copy(alpha = .12f), prismTint.copy(alpha = .28f * prism), Color.White))
        val lip = Stroke(1.3.dp.toPx())
        val innerStroke = Stroke(.85.dp.toPx())
        val bevel = Stroke(2.5.dp.toPx())
        val radius = options.radius?.dp?.toPx() ?: Float.POSITIVE_INFINITY
        val shadeDeep = Color.Black.copy(alpha = material.depth * if (dark) .38f else .22f)
        val shadeSoft = Color.Black.copy(alpha = material.depth * if (dark) .20f else .10f)
        val gap = 1.3.dp.toPx()
        val innerInset = 1.4.dp.toPx()
        var trail = Float.NaN
        onDrawBehind {
            fun slot(at: Float) = glassSlot(clampSlotPosition(at, count), count) { slots[it].value }
            val live = if (animated) livePosition?.invoke() else null
            val hasLive = live != null && live.isFinite() && live in 0f..(count - 1).toFloat()
            val headPos = if (hasLive) live!! else if (animated) front.value else target
            val tailPos = if (!animated) {
                target
            } else if (hasLive) {
                val activeDrag = abs(live!! - target) > .003f
                if (activeDrag) {
                    trail = if (trail.isNaN()) live else trail + (live - trail) * .32f
                    if (abs(live - trail) < .002f) live else trail
                } else {
                    trail = live
                    back.value
                }
            } else {
                trail = Float.NaN
                back.value
            }
            val head = slot(headPos) ?: return@onDrawBehind
            val tail = if (animated) slot(tailPos) ?: head else head
            val frame = stretchLens(head, tail, reach, vertical)
            if (frame.minDimension <= 2f * gap) return@onDrawBehind
            val energy = ((abs(frame.width - head.width) + abs(frame.height - head.height)) / maxOf(1f, reach)).coerceIn(0f, 1f)
            inset(frame.left + gap, frame.top + gap, size.width - frame.right + gap, size.height - frame.bottom + gap) {
                val corner = CornerRadius(minOf(radius, size.minDimension / 2f))
                drawRoundRect(shadeSoft, topLeft = Offset(0f, gap * 2f), cornerRadius = corner)
                drawRoundRect(shadeDeep, topLeft = Offset(0f, gap * .85f), cornerRadius = corner)
                drawRoundRect(body, cornerRadius = corner, alpha = .94f)
                drawRoundRect(refraction, cornerRadius = corner)
                if (options[UiOption.OUTLINE] != 2) {
                    if (size.minDimension > innerInset * 2.4f) {
                        inset(innerInset) {
                            val innerCorner = CornerRadius(insetCornerRadius(corner.x, innerInset))
                            drawRoundRect(innerRim, cornerRadius = innerCorner, style = innerStroke)
                        }
                    }
                    drawRoundRect(highlight, cornerRadius = corner, style = lip)
                    if (energy > .001f) drawRoundRect(glint, cornerRadius = corner, style = bevel, alpha = energy * .85f)
                }
            }
        }
    }
    return GlassSelection(indicator, slots)
}
