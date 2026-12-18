package ru.mesh.expressive.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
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
import kotlin.math.hypot

/** Cached in the lens draw cache. Layered specular bevels, inner refraction, and shoulder caustics. */
internal class GlassEdge(
    size: Size, density: Float, material: GlassMaterial, dark: Boolean,
    accent: Color, private val raised: Boolean, private val simple: Boolean
) {
    private val light = (material.reflection + if (raised) .18f else .04f).coerceAtMost(1f)
    private val shade = material.depth * (if (dark) .56f else .24f)
    private val prismStrength = (material.dispersion / 2f).coerceIn(.12f, 1f)
    private val sky = lerp(accent, Color(0xFF8FF0FF), .68f)
    private val prismWarm = lerp(accent, Color(0xFFFFD8F2), .52f)
    private val pearl = lerp(accent, Color.White, if (dark) .66f else .80f)
    private val insetPx = density * if (raised) 1.7f else 1.4f
    private val lip = Stroke(density * if (raised) 1.9f else 1.5f)
    private val innerLip = Stroke(density * .95f)
    private val slope = Stroke(density * if (raised) 7.4f else 4.8f)
    private val soft = Stroke(density * if (raised) 15f else 10f)

    // Machined multi-stop chromatic-pearl outer bevel lip.
    private val edge = Brush.linearGradient(
        0f to Color.White.copy(alpha = light),
        .10f to pearl.copy(alpha = light * if (dark) .82f else .92f),
        .26f to sky.copy(alpha = light * .32f),
        .40f to prismWarm.copy(alpha = light * .16f * prismStrength),
        .54f to Color.Black.copy(alpha = shade * if (dark) .84f else .46f),
        .70f to accent.copy(alpha = light * .36f),
        .86f to sky.copy(alpha = light * .78f),
        1f to Color.White.copy(alpha = light * if (dark) .96f else 1f),
        end = Offset(size.width, size.height)
    )

    // Opposing inner edge refraction hairline mimicking secondary internal bounce.
    private val innerRefraction = if (simple) null else Brush.linearGradient(
        0f to pearl.copy(alpha = light * if (dark) .36f else .58f),
        .24f to sky.copy(alpha = light * .16f),
        .50f to Color.Black.copy(alpha = shade * if (dark) .30f else .14f),
        .76f to prismWarm.copy(alpha = light * .18f * prismStrength),
        1f to sky.copy(alpha = light * if (dark) .56f else .70f),
        start = Offset(0f, size.height * .08f),
        end = Offset(size.width, size.height * .92f)
    )

    // Curved vertical glass meniscus + deep bottom separation undercut.
    private val curve = if (simple) null else Brush.verticalGradient(
        0f to pearl.copy(alpha = light * if (dark) .38f else .64f),
        .14f to sky.copy(alpha = light * .09f),
        .42f to Color.Transparent,
        .78f to Color.Black.copy(alpha = shade * if (dark) .28f else .12f),
        .92f to Color.Black.copy(alpha = shade * if (dark) .54f else .24f),
        1f to sky.copy(alpha = light * if (dark) .18f else .28f)
    )

    // Soft internal ambient sheen wash for volumetric depth.
    private val reflection = if (simple) null else Brush.linearGradient(
        0f to Color.White.copy(alpha = light * if (raised) (if (dark) .17f else .26f) else (if (dark) .09f else .16f)),
        .20f to sky.copy(alpha = light * if (raised) .07f else .04f),
        .48f to Color.Transparent,
        .82f to accent.copy(alpha = light * if (raised) .10f else .05f),
        1f to sky.copy(alpha = light * if (raised) .16f else .08f),
        start = Offset(0f, size.height * .03f), end = Offset(size.width * .95f, size.height)
    )

    private val caustic = if (simple) null else Brush.radialGradient(
        0f to Color.White,
        .26f to pearl.copy(alpha = .70f),
        .62f to sky.copy(alpha = .24f),
        1f to sky.copy(alpha = 0f),
        center = Offset.Zero, radius = 1f
    )

    private val prismCaustic = if (simple) null else Brush.radialGradient(
        0f to prismWarm.copy(alpha = .58f * prismStrength + .12f),
        .48f to accent.copy(alpha = .24f * prismStrength),
        1f to accent.copy(alpha = 0f),
        center = Offset.Zero, radius = 1f
    )

    private fun insetOutline(outline: Outline): Outline? = when (outline) {
        is Outline.Rounded -> {
            val r = outline.roundRect
            if (r.width <= insetPx * 2.2f || r.height <= insetPx * 2.2f) null else {
                Outline.Rounded(
                    RoundRect(
                        left = r.left + insetPx,
                        top = r.top + insetPx,
                        right = r.right - insetPx,
                        bottom = r.bottom - insetPx,
                        topLeftCornerRadius = CornerRadius(insetCornerRadius(r.topLeftCornerRadius.x, insetPx), insetCornerRadius(r.topLeftCornerRadius.y, insetPx)),
                        topRightCornerRadius = CornerRadius(insetCornerRadius(r.topRightCornerRadius.x, insetPx), insetCornerRadius(r.topRightCornerRadius.y, insetPx)),
                        bottomRightCornerRadius = CornerRadius(insetCornerRadius(r.bottomRightCornerRadius.x, insetPx), insetCornerRadius(r.bottomRightCornerRadius.y, insetPx)),
                        bottomLeftCornerRadius = CornerRadius(insetCornerRadius(r.bottomLeftCornerRadius.x, insetPx), insetCornerRadius(r.bottomLeftCornerRadius.y, insetPx))
                    )
                )
            }
        }
        is Outline.Rectangle -> {
            val r = outline.rect
            if (r.width <= insetPx * 2.2f || r.height <= insetPx * 2.2f) null else {
                Outline.Rectangle(Rect(r.left + insetPx, r.top + insetPx, r.right - insetPx, r.bottom - insetPx))
            }
        }
        else -> null
    }

    fun draw(scope: DrawScope, outline: Outline, phase: Float?) = with(scope) {
        if (reflection != null) drawOutline(outline, reflection, style = soft)
        if (curve != null) drawOutline(outline, curve, style = slope)
        if (innerRefraction != null) {
            insetOutline(outline)?.let { drawOutline(it, innerRefraction, style = innerLip) }
        }
        drawOutline(outline, edge, style = lip)
        if (caustic != null) {
            val p = causticShoulderPhase(phase)
            val position = size.width * (.12f + p * .76f)
            val spread = minOf(size.width * (if (raised) .34f else .24f), (if (raised) 118 else 76).dp.toPx())
            val boost = if (raised) 1f else .46f
            fun ray(brush: Brush, x: Float, y: Float, width: Float, height: Float, opacity: Float) {
                if (width <= 0f || height <= 0f) return
                translate(x, y) {
                    scale(width, height, pivot = Offset.Zero) {
                        drawCircle(brush, radius = 1f, center = Offset.Zero, alpha = (light * opacity * boost).coerceIn(0f, 1f))
                    }
                }
            }
            // Top shoulder pearl specular + micro harmonic prism lobes.
            ray(caustic, position, 0f, spread, (if (raised) 7f else 4.5f).dp.toPx(), .64f)
            ray(caustic, position, 0f, spread * .68f, (if (raised) 2f else 1.4f).dp.toPx(), .94f)
            prismCaustic?.let {
                val shift = minOf(spread * .28f, 22.dp.toPx())
                ray(it, (position + shift).coerceAtMost(size.width), 0f, spread * .56f, 4.2.dp.toPx(), .36f * prismStrength + .14f)
                ray(it, (size.width - position - shift).coerceAtLeast(0f), size.height, spread * .52f, 3.6.dp.toPx(), .30f * prismStrength + .10f)
            }
            // Opposing bottom shoulder caustic bounce.
            ray(caustic, size.width - position, size.height, spread * .84f, (if (raised) 4.6f else 3f).dp.toPx(), .70f)
            ray(caustic, size.width - position, size.height, spread * .46f, 1.5.dp.toPx(), .60f)
        }
    }
}

/** Observe the original gesture. An expanding caustic ripple + rim pulse settles smoothly even on a quick tap. */
@Composable
internal fun Modifier.reactiveGlass(shape: Shape, enabled: Boolean): Modifier {
    if (!enabled || !LocalFluidEffectsAllowed.current || !reMeshMotionEnabled()) return this
    val options = LocalUiCustomization.current
    val strength = options.glassResponse
    if (strength <= 0f) return this
    val showEdge = options[UiOption.OUTLINE] == 0
    val tuning = options.motionTuning
    val accent = MaterialTheme.colorScheme.primary
    val dark = MaterialTheme.colorScheme.background.luminance() < .4f
    var point by remember(tuning) { mutableStateOf(Offset.Unspecified) }
    val ripple = remember(tuning) { Animatable(0f) }
    val intensity = remember(tuning) { Animatable(0f) }
    return pointerInput(tuning) {
        coroutineScope {
            var pulse: Job? = null
            awaitEachGesture {
                val touch = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                pulse?.cancel()
                point = touch.position
                val releasePhysics = pressPhysics(tuning, pressing = false)
                pulse = launch {
                    launch {
                        ripple.snapTo(0f)
                        ripple.animateTo(1f, reMeshTween(tuning.duration(440)))
                    }
                    intensity.animateTo(1f, reMeshTween(tuning.duration(95)))
                }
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
                        if (tap) {
                            launch {
                                ripple.animateTo(1f, reMeshTween(tuning.duration(420)))
                            }
                            if (intensity.value < .72f) {
                                intensity.animateTo(.88f, reMeshTween(tuning.duration(62)))
                            }
                            val settleSpec = if (tuning.spring > 0) {
                                spring<Float>(
                                    dampingRatio = (releasePhysics.dampingRatio + .14f).coerceIn(.72f, .96f),
                                    stiffness = (releasePhysics.stiffness * .48f).coerceIn(110f, 520f)
                                )
                            } else {
                                reMeshTween(tuning.duration(380))
                            }
                            intensity.animateTo(0f, settleSpec)
                        } else {
                            intensity.animateTo(0f, reMeshTween(tuning.duration(140)))
                        }
                        if (intensity.value <= .01f) {
                            ripple.snapTo(0f)
                            point = Offset.Unspecified
                        }
                    }
                }
            }
        }
    }.drawWithCache {
        if (!point.isSpecified || size.minDimension <= 0f) return@drawWithCache onDrawWithContent { drawContent() }
        val center = Offset(point.x.coerceIn(0f, size.width), point.y.coerceIn(0f, size.height))
        val outline = shape.createOutline(size, layoutDirection, this)
        val mask = Path().apply { addOutline(outline) }
        val light = lerp(accent, Color(0xFFD4FBFF), if (dark) .72f else .58f)
        val prism = lerp(accent, Color(0xFFFFD8F2), .48f)
        val maxRadius = maxOf(96.dp.toPx(), hypot(size.width, size.height))
        val nearRadius = maxOf(76.dp.toPx(), size.minDimension * .68f)
        // Cached unit-radius brushes scaled smoothly per draw frame (zero per-frame allocation).
        val poolBrush = Brush.radialGradient(
            0f to Color.White.copy(alpha = if (dark) .22f else .30f),
            .28f to light.copy(alpha = if (dark) .14f else .18f),
            .62f to accent.copy(alpha = if (dark) .06f else .08f),
            1f to Color.Transparent,
            center = Offset.Zero, radius = 1f
        )
        val ringBrush = Brush.radialGradient(
            0f to Color.Transparent,
            .58f to Color.Transparent,
            .74f to accent.copy(alpha = if (dark) .14f else .12f),
            .85f to Color.White.copy(alpha = if (dark) .36f else .44f),
            .92f to light.copy(alpha = if (dark) .24f else .22f),
            .97f to prism.copy(alpha = if (dark) .09f else .07f),
            1f to Color.Transparent,
            center = Offset.Zero, radius = 1f
        )
        val glint = Brush.radialGradient(
            0f to Color.White,
            .48f to light.copy(alpha = .85f),
            1f to light.copy(alpha = 0f),
            center = center, radius = nearRadius
        )
        val rimSweep = Brush.radialGradient(
            0f to light.copy(alpha = .38f),
            .42f to Color.White.copy(alpha = .92f),
            .70f to light.copy(alpha = .66f),
            1f to accent.copy(alpha = .18f),
            center = center, radius = maxRadius
        )
        val bevel = Stroke(5.8.dp.toPx())
        val lip = Stroke(2.2.dp.toPx())
        onDrawWithContent {
            drawContent()
            val sample = rippleSample(ripple.value, intensity.value, strength)
            if (sample.rimAlpha > .001f || sample.ringAlpha > .001f || sample.coreAlpha > .001f) {
                val ringRadius = (maxRadius * sample.radiusFraction).coerceAtLeast(1f)
                val poolRadius = (nearRadius * (.55f + .65f * sample.radiusFraction)).coerceAtLeast(1f)
                clipPath(mask) {
                    if (sample.coreAlpha > .001f) {
                        translate(center.x, center.y) {
                            scale(poolRadius, poolRadius, pivot = Offset.Zero) {
                                drawCircle(poolBrush, radius = 1f, center = Offset.Zero, alpha = sample.coreAlpha)
                            }
                        }
                    }
                    if (sample.ringAlpha > .001f) {
                        translate(center.x, center.y) {
                            scale(ringRadius, ringRadius, pivot = Offset.Zero) {
                                drawCircle(ringBrush, radius = 1f, center = Offset.Zero, alpha = sample.ringAlpha)
                            }
                        }
                    }
                    if (showEdge && sample.rimAlpha > .001f) {
                        val sweepMix = ((sample.radiusFraction - .10f) / 1.08f).coerceIn(0f, 1f)
                        drawOutline(outline, glint, alpha = sample.rimAlpha * (1f - sweepMix * .55f) * .36f, style = bevel)
                        drawOutline(outline, glint, alpha = sample.rimAlpha * (1f - sweepMix * .45f), style = lip)
                        drawOutline(outline, rimSweep, alpha = sample.rimAlpha * (.25f + .55f * sweepMix) * .34f, style = bevel)
                        drawOutline(outline, rimSweep, alpha = sample.rimAlpha * (.25f + .75f * sweepMix), style = lip)
                    }
                }
            }
        }
    }
}
