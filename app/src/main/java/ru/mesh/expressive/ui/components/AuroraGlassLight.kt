package ru.mesh.expressive.ui.components

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.mesh.expressive.ui.theme.LocalUiCustomization
import ru.mesh.expressive.ui.theme.UiOption
import kotlin.math.abs
import kotlin.math.hypot

/** Cached in the lens draw cache. Layered specular bevels, inner refraction, and shoulder caustics. */
internal class GlassEdge(
    size: Size, density: Float, material: GlassMaterial, dark: Boolean,
    accent: Color, private val raised: Boolean, private val simple: Boolean, outline: Outline? = null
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

    private val prismCaustic = if (simple || !raised) null else Brush.radialGradient(
        0f to prismWarm.copy(alpha = .58f * prismStrength + .12f),
        .48f to accent.copy(alpha = .24f * prismStrength),
        1f to accent.copy(alpha = 0f),
        center = Offset.Zero, radius = 1f
    )

    // Precomputed once in drawWithCache so scrolling cards allocate zero Outline/RoundRect per frame.
    private val cachedInnerOutline: Outline? = if (simple || outline == null) null else insetOutline(outline)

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

    private fun DrawScope.drawCausticRay(
        brush: Brush, x: Float, y: Float, width: Float, height: Float, opacity: Float, boost: Float
    ) {
        if (width <= 0f || height <= 0f) return
        translate(x, y) {
            scale(width, height, pivot = Offset.Zero) {
                drawCircle(brush, radius = 1f, center = Offset.Zero, alpha = (light * opacity * boost).coerceIn(0f, 1f))
            }
        }
    }

    fun draw(scope: DrawScope, outline: Outline, phase: Float?) = with(scope) {
        if (reflection != null && raised) drawOutline(outline, reflection, style = soft)
        if (curve != null) drawOutline(outline, curve, style = slope)
        if (innerRefraction != null && cachedInnerOutline != null) {
            drawOutline(cachedInnerOutline, innerRefraction, style = innerLip)
        }
        drawOutline(outline, edge, style = lip)
        if (caustic != null) {
            val p = causticShoulderPhase(phase)
            val position = size.width * (.12f + p * .76f)
            val spread = minOf(size.width * (if (raised) .34f else .24f), (if (raised) 118 else 76).dp.toPx())
            val boost = if (raised) 1f else .46f
            // Top shoulder pearl specular; full multi-lobe caustics reserved for raised lenses (dock/dialogs/featured).
            drawCausticRay(caustic, position, 0f, spread, (if (raised) 7f else 4.5f).dp.toPx(), .64f, boost)
            if (raised) {
                drawCausticRay(caustic, position, 0f, spread * .68f, 2f.dp.toPx(), .94f, boost)
                prismCaustic?.let {
                    val shift = minOf(spread * .28f, 22.dp.toPx())
                    drawCausticRay(it, (position + shift).coerceAtMost(size.width), 0f, spread * .56f, 4.2.dp.toPx(), .36f * prismStrength + .14f, boost)
                    drawCausticRay(it, (size.width - position - shift).coerceAtLeast(0f), size.height, spread * .52f, 3.6.dp.toPx(), .30f * prismStrength + .10f, boost)
                }
                drawCausticRay(caustic, size.width - position, size.height, spread * .84f, 4.6.dp.toPx(), .70f, boost)
                drawCausticRay(caustic, size.width - position, size.height, spread * .46f, 1.5.dp.toPx(), .60f, boost)
            }
        }
    }
}

/** Lazily allocated on first tap and reused across taps/recompositions so idle cards allocate zero brushes. */
private class ReactiveGlassBrushes(private val accent: Color, private val dark: Boolean) {
    private var initialized = false
    var light: Color = Color.Unspecified
    var prism: Color = Color.Unspecified
    lateinit var crestBrush: Brush
    lateinit var poolBrush: Brush
    lateinit var glintBrush: Brush
    lateinit var dimpleBrush: Brush
    lateinit var bulgeBrush: Brush

    fun ensureInitialized() {
        if (initialized) return
        initialized = true
        light = lerp(accent, Color(0xFFD4FBFF), if (dark) .72f else .58f)
        prism = lerp(accent, Color(0xFFFFD8F2), .48f)
        crestBrush = Brush.radialGradient(
            0f to Color.Transparent,
            .80f to Color.Transparent,
            .865f to Color.Black.copy(alpha = if (dark) .14f else .05f),
            .91f to accent.copy(alpha = if (dark) .10f else .08f),
            .938f to Color.White.copy(alpha = if (dark) .48f else .58f),
            .962f to light.copy(alpha = if (dark) .32f else .28f),
            .984f to prism.copy(alpha = .11f),
            1f to Color.Transparent,
            center = Offset.Zero, radius = 1f
        )
        poolBrush = Brush.radialGradient(
            0f to Color.White.copy(alpha = if (dark) .18f else .26f),
            .36f to light.copy(alpha = if (dark) .11f else .14f),
            .72f to accent.copy(alpha = if (dark) .04f else .05f),
            1f to Color.Transparent,
            center = Offset.Zero, radius = 1f
        )
        glintBrush = Brush.radialGradient(
            0f to Color.White,
            .42f to light.copy(alpha = .50f),
            1f to light.copy(alpha = 0f),
            center = Offset.Zero, radius = 1f
        )
        dimpleBrush = Brush.radialGradient(
            0f to Color.Black.copy(alpha = if (dark) .18f else .08f),
            .55f to Color.Black.copy(alpha = if (dark) .06f else .03f),
            .78f to Color.Transparent,
            .90f to Color.White.copy(alpha = if (dark) .32f else .44f),
            .96f to light.copy(alpha = .16f),
            1f to Color.Transparent,
            center = Offset.Zero, radius = 1f
        )
        bulgeBrush = Brush.radialGradient(
            0f to Color.White.copy(alpha = if (dark) .20f else .28f),
            .65f to light.copy(alpha = .07f),
            1f to Color.Transparent,
            center = Offset.Zero, radius = 1f
        )
    }
}

/**
 * Water on Aurora Liquid Glass. The gesture is observed on the Initial pass and never consumed, so clicks,
 * scrolling and long presses keep working. Three damped crests leave the exact touch point and travel for
 * roughly 880 ms; a held finger presses a shallow dimple that rebounds on release with a second, softer wave.
 * API 33+ refracts the content along the travelling crests; API 26-32 draws cached multi-ring caustics.
 * Nothing is allocated per frame: brushes, strokes and paths live in the draw cache.
 */
@Composable
internal fun Modifier.reactiveGlass(shape: Shape, enabled: Boolean, refract: Boolean = true): Modifier {
    if (!enabled || !LocalFluidEffectsAllowed.current || !reMeshMotionEnabled()) return this
    val options = LocalUiCustomization.current
    val strength = options.glassResponse
    if (strength <= 0f) return this
    val showEdge = options[UiOption.OUTLINE] == 0
    val tuning = options.motionTuning
    val refractionDp = if (refract && Build.VERSION.SDK_INT >= 33) waterRefractionDp(options[UiOption.GLASS_QUALITY]) else 0f
    val accent = MaterialTheme.colorScheme.primary
    val dark = MaterialTheme.colorScheme.background.luminance() < .4f
    var point by remember(tuning) { mutableStateOf(Offset.Unspecified) }
    var surfaceActive by remember(tuning) { mutableStateOf(false) }
    val wave = remember(tuning) { Animatable(1f) }
    val energy = remember(tuning) { Animatable(0f) }
    val hold = remember(tuning) { Animatable(0f) }
    val power = strength.coerceAtMost(1f)
    val policy = LocalModRenderPolicy.current
    val gestures = pointerInput(tuning, policy) {
        val waveMillis = tuning.duration(820)
        val springs = tuning.spring > 0
        val speed = tuning.speed / 100f
        coroutineScope {
            var ripple: Job? = null
            var press: Job? = null
            fun settleIfIdle() {
                if (energy.value <= .002f && abs(hold.value) < .004f) {
                    surfaceActive = false
                    point = Offset.Unspecified
                }
            }
            fun emit(level: Float) {
                surfaceActive = true
                ripple?.cancel()
                ripple = launch {
                    energy.snapTo(level)
                    wave.snapTo(0f)
                    wave.animateTo(1f, tween(waveMillis, easing = LinearEasing))
                    energy.snapTo(0f)
                    settleIfIdle()
                }
            }
            awaitEachGesture {
                val touch = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (policy?.busy == true) return@awaitEachGesture
                val startPos = touch.position
                var emitted = false
                press?.cancel()
                press = launch {
                    // Defer starting ripple/refraction briefly so fast list scrolls never spawn GPU waves.
                    delay(60L)
                    if (policy?.busy == true) return@launch
                    point = startPos
                    emitted = true
                    emit(1f)
                    delay(tuning.duration(100).toLong())
                    hold.animateTo(
                        1f,
                        if (springs) spring(dampingRatio = .92f, stiffness = (75f * speed * speed).coerceIn(35f, 165f))
                        else tween(tuning.duration(420), easing = LinearOutSlowInEasing)
                    )
                }
                var tap = false
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == touch.id } ?: break
                        if (event.changes.size != 1 ||
                            (change.position - startPos).getDistance() > viewConfiguration.touchSlop) break
                        if (!change.pressed) {
                            tap = true
                            break
                        }
                    }
                } finally {
                    press?.cancel()
                    val held = hold.value
                    press = launch {
                        if (tap && policy?.busy != true) {
                            point = startPos
                            if (!emitted) {
                                emit(1f)
                            } else if (held > .3f) {
                                emit((.5f + .45f * held).coerceAtMost(.95f))
                            }
                            if (abs(held) >= .004f) {
                                hold.animateTo(
                                    0f,
                                    if (springs) spring(
                                        dampingRatio = (.62f - tuning.spring * .0026f).coerceIn(.38f, .62f),
                                        stiffness = (220f * speed * speed).coerceIn(95f, 540f)
                                    ) else tween(tuning.duration(300))
                                )
                            }
                            settleIfIdle()
                        } else {
                            // Scrolling or multi-touch: immediately calm down with zero lingering GPU layers.
                            ripple?.cancel()
                            energy.snapTo(0f)
                            wave.snapTo(1f)
                            hold.snapTo(0f)
                            surfaceActive = false
                            point = Offset.Unspecified
                        }
                    }
                }
            }
        }
    }
    val depthFactor = (tuning.depth / 25f).coerceIn(0f, 1.5f)
    val surfaceLayer = if (!surfaceActive) Modifier else Modifier.graphicsLayer {
        val p = point
        val t = wave.value
        val e = energy.value * power
        val h = hold.value
        val waving = e > .004f && t < 1f
        if (abs(h) >= .004f && depthFactor > 0f) {
            val sag = (1f - .014f * h * depthFactor).coerceIn(.965f, 1.012f)
            scaleX = sag
            scaleY = sag
        }
        if (refractionDp > 0f && Build.VERSION.SDK_INT >= 33) {
            renderEffect = if (!p.isSpecified || size.minDimension <= 0f || (!waving && abs(h) < .012f)) null else {
                val reach = maxOf(110.dp.toPx(), hypot(size.width, size.height) * .96f)
                val amp = refractionDp.dp.toPx()
                val r0 = reach * crestRadius(0, t)
                val r1 = reach * crestRadius(1, t)
                val r2 = reach * crestRadius(2, t)
                val band = 6.dp.toPx()
                val dimple = if (abs(h) >= .012f) dimpleRadius(h, size.minDimension, density) else 0f
                WaterRefraction.effect(
                    p.x.coerceIn(0f, size.width), p.y.coerceIn(0f, size.height),
                    r0, r1, r2,
                    if (waving) crestAlpha(0, t, e) * amp else 0f,
                    if (waving) crestAlpha(1, t, e) * amp else 0f,
                    if (waving) crestAlpha(2, t, e) * amp else 0f,
                    band + r0 * .06f, band + r1 * .06f, band + r2 * .06f,
                    dimple, h.coerceIn(-.5f, 1.1f) * amp * 1.3f * power
                )
            }
        }
    }
    val cachedBrushes = remember(accent, dark) { ReactiveGlassBrushes(accent, dark) }
    val overlay = if (!surfaceActive) Modifier else Modifier.drawWithCache {
        if (size.minDimension <= 0f) return@drawWithCache onDrawWithContent { drawContent() }
        cachedBrushes.ensureInitialized()
        val outline = shape.createOutline(size, layoutDirection, this)
        val mask = Path().apply { addOutline(outline) }
        val reach = maxOf(110.dp.toPx(), hypot(size.width, size.height) * .96f)
        val pool = maxOf(64.dp.toPx(), size.minDimension * .52f)
        val glintBase = 7.dp.toPx()
        // Unit-radius brushes reused from cachedBrushes; only size-dependent rimBrush/mask built here.
        val crestBrush = cachedBrushes.crestBrush
        val poolBrush = cachedBrushes.poolBrush
        val glintBrush = cachedBrushes.glintBrush
        val dimpleBrush = cachedBrushes.dimpleBrush
        val bulgeBrush = cachedBrushes.bulgeBrush
        val rimBrush = Brush.linearGradient(
            0f to Color.White.copy(alpha = .88f),
            .35f to cachedBrushes.light.copy(alpha = .72f),
            .72f to cachedBrushes.prism.copy(alpha = .32f),
            1f to Color.White.copy(alpha = .84f),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
        val lip = Stroke(1.8.dp.toPx())
        onDrawWithContent {
            drawContent()
            val p = point
            if (!p.isSpecified) return@onDrawWithContent
            val t = wave.value
            val e = energy.value * strength
            val h = hold.value
            val waving = e > .004f && t < 1f
            if (!waving && abs(h) < .005f) return@onDrawWithContent
            val cx = p.x.coerceIn(0f, size.width)
            val cy = p.y.coerceIn(0f, size.height)
            clipPath(mask) {
                if (waving) {
                    val fade = 1f - t
                    val core = (e * fade * fade * .85f).coerceIn(0f, 1f)
                    if (core > .015f) {
                        val r = pool * (.5f + .65f * crestRadius(0, t))
                        translate(cx, cy) {
                            scale(r, r, pivot = Offset.Zero) {
                                drawCircle(poolBrush, radius = 1f, center = Offset.Zero, alpha = core)
                            }
                        }
                    }
                    for (i in 0 until WATER_CRESTS) {
                        val a = crestAlpha(i, t, e)
                        if (a <= .014f) continue
                        val r = reach * crestRadius(i, t)
                        translate(cx, cy) {
                            scale(r, r, pivot = Offset.Zero) {
                                drawCircle(crestBrush, radius = 1f, center = Offset.Zero, alpha = a)
                            }
                        }
                        if (i == 0 && a > .04f) {
                            val g = glintBase + r * .07f
                            translate(cx - .5407f * r * .938f, cy - .8412f * r * .938f) {
                                scale(g, g, pivot = Offset.Zero) {
                                    drawCircle(glintBrush, radius = 1f, center = Offset.Zero, alpha = (a * .82f).coerceAtMost(1f))
                                }
                            }
                        }
                    }
                    if (showEdge) {
                        val rim = (e * fade * (.30f + .70f * crestRadius(0, t)) * .72f).coerceIn(0f, 1f)
                        if (rim > .015f) drawOutline(outline, rimBrush, alpha = rim, style = lip)
                    }
                }
                if (abs(h) >= .005f) {
                    val r = dimpleRadius(h, size.minDimension, density)
                    translate(cx, cy) {
                        scale(r, r, pivot = Offset.Zero) {
                            drawCircle(
                                if (h > 0f) dimpleBrush else bulgeBrush, radius = 1f, center = Offset.Zero,
                                alpha = (abs(h) * strength).coerceIn(0f, 1f)
                            )
                        }
                    }
                    if (showEdge && h > .03f) {
                        drawOutline(outline, rimBrush, alpha = (h * strength * .42f).coerceIn(0f, .55f), style = lip)
                    }
                }
            }
        }
    }
    return this.then(gestures).then(surfaceLayer).then(overlay)
}
