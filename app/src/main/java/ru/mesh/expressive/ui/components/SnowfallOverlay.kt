package ru.mesh.expressive.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import ru.mesh.expressive.shared.SnowAppearance
import ru.mesh.expressive.shared.SnowPhysics
import ru.mesh.expressive.shared.SnowProfile
import ru.mesh.expressive.shared.SnowParticleShape
import kotlin.math.*

typealias SnowMode = SnowProfile
typealias SnowShape = SnowParticleShape

/** Draw-only layer: does not intercept touch, layout or accessibility actions. */
@Composable
fun SnowfallOverlay(
    mode: SnowMode,
    modifier: Modifier = Modifier,
    shape: SnowShape = SnowShape.CIRCLE,
    customCount: Int = mode.count,
    customSpeed: Float = mode.speed,
    customWind: Float = mode.wind,
    customSizeScale: Float = mode.scale,
    alphaMultiplier: Float = 1f,
    appearance: SnowAppearance = SnowAppearance(),
    headerLayer: Boolean = mode == SnowMode.HEADER,
    preview: Boolean = false
) {
    val px = LocalDensity.current.density
    val colors = MaterialTheme.colorScheme
    val style = remember(appearance) { appearance.normalized() }
    val motion = LocalFluidEffectsAllowed.current && reMeshMotionEnabled()
    val seeds = remember(mode) { SnowPhysics.seeds(42 + mode.ordinal * 1337) }
    val speed = SnowPhysics.speed(customSpeed)
    val wind = SnowPhysics.wind(customWind)
    val scale = SnowPhysics.scale(customSizeScale)
    val count = SnowPhysics.activeCount(customCount, headerLayer, !motion).let { if (preview) it.coerceAtMost(150) else it }
    // Integrate distances rather than multiplying time by the latest slider value;
    // changes to speed or direction don't teleport the existing field.
    val currentSpeed by rememberUpdatedState(speed)
    val currentWind by rememberUpdatedState(wind)
    var travelY by remember(mode) { mutableDoubleStateOf(0.0) }
    var travelX by remember(mode) { mutableDoubleStateOf(0.0) }
    var elapsed by remember(mode) { mutableDoubleStateOf(0.0) }
    LaunchedEffect(motion, mode) {
        if (!motion) return@LaunchedEffect
        var previous = 0L
        // At high density, bound expensive draw passes to about 30 Hz.
        while (true) withFrameNanos { now ->
            if (previous == 0L) previous = now
            else if (now - previous >= 30_000_000L) {
                val dt = ((now - previous) / 1_000_000_000.0).coerceIn(0.0, .08)
                previous = now
                travelY += currentSpeed * dt
                travelX += currentWind * dt
                elapsed += dt
            }
        }
    }
    val autoColor = if (colors.surface.luminance() < .5f) lerp(Color.White, colors.primaryContainer, .12f) else lerp(Color(0xFF3879BA), colors.primary, .25f)
    val palette = remember(style.palette, autoColor) {
        when (style.palette) {
            "WHITE" -> listOf(Color.White)
            "ICE" -> listOf(Color(0xFFCBF3FF), Color(0xFF8FCAFF), Color.White)
            "AURORA" -> listOf(Color(0xFFDBC5FF), Color(0xFF89F0DD), Color(0xFFADD4FF))
            "GOLD" -> listOf(Color(0xFFFFDC91), Color(0xFFFFF1CA), Color(0xFFF9B66D))
            else -> listOf(autoColor)
        }
    }
    val mixedShapes = remember { SnowShape.entries.filter { it != SnowShape.MIXED } }
    Canvas(modifier.fillMaxSize().clipToBounds().graphicsLayer()) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        val w = size.width / px
        val h = size.height / px
        val t = elapsed
        val dx = travelX
        val dy = travelY
        for (i in 0 until count) {
            val seed = seeds[i]
            val pos = SnowPhysics.positionAtDistance(seed, t, w, h, dx, dy, style.sway)
            val center = Offset(pos.x * size.width, pos.y * size.height)
            val radius = seed.radius * scale * px
            val twinkle = if (mode == SnowMode.SPACE || mode == SnowMode.FIREFLIES) (.75f + .25f * sin(t.toFloat() * 1.8f + seed.phase)) else 1f
            val color = palette[i % palette.size].copy(alpha = (seed.alpha * style.opacity * alphaMultiplier * twinkle).coerceIn(0f, 1f))
            val actualShape = if (shape == SnowShape.MIXED) mixedShapes[i % mixedShapes.size] else shape
            val rotation = seed.phase + seed.rotation * t.toFloat() * style.spin
            if (style.glow && i % 2 == 0) drawCircle(color.copy(alpha = color.alpha * .16f), radius * 2.4f, center)
            val stroke = (radius * .34f).coerceAtLeast(.65f)
            fun arm(angle: Float, length: Float): Offset = Offset(cos(angle) * length, sin(angle) * length)
            when (actualShape) {
                SnowShape.CIRCLE, SnowShape.MIXED -> drawCircle(color, radius, center)
                SnowShape.SNOWFLAKE -> repeat(3) { axis ->
                    val a = rotation + axis * (PI / 3).toFloat()
                    val v = arm(a, radius * 1.6f)
                    drawLine(color, center - v, center + v, stroke, StrokeCap.Round)
                    // Branched crystals only at moderate particle counts.
                    if (count <= 180) repeat(2) { side ->
                        val angle = a + side * PI.toFloat()
                        val tip = center + arm(angle, radius * 1.12f)
                        drawLine(color, tip, tip + arm(angle + 2.5f, radius * .55f), stroke * .75f, StrokeCap.Round)
                        drawLine(color, tip, tip + arm(angle - 2.5f, radius * .55f), stroke * .75f, StrokeCap.Round)
                    }
                }
                SnowShape.STAR -> repeat(4) { axis ->
                    val a = rotation + axis * (PI / 4).toFloat()
                    val v = arm(a, radius * if (axis % 2 == 0) 1.8f else .85f)
                    drawLine(color, center - v, center + v, stroke, StrokeCap.Round)
                }
                SnowShape.DIAMOND -> repeat(4) { axis ->
                    val a = rotation + axis * (PI / 2).toFloat()
                    drawLine(color, center + arm(a, radius * 1.5f), center + arm(a + (PI / 2).toFloat(), radius * 1.5f), stroke, StrokeCap.Round)
                }
                SnowShape.SPARK -> {
                    drawCircle(color, radius * .65f, center)
                    val v = arm(rotation, radius * 1.8f)
                    drawLine(color, center - v, center + v, stroke, StrokeCap.Round)
                    val cross = arm(rotation + (PI / 2).toFloat(), radius * 1.1f)
                    drawLine(color, center - cross, center + cross, stroke, StrokeCap.Round)
                }
                SnowShape.STREAK -> {
                    val angle = atan2(speed, wind)
                    val v = arm(angle, radius * 2.6f)
                    drawLine(color, center - v, center + v, stroke, StrokeCap.Round)
                }
            }
        }
    }
}
