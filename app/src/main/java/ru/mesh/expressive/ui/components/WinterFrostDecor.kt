package ru.mesh.expressive.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ru.mesh.expressive.data.model.InstalledReMeshMod
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

internal val LocalWinterFrostMod = staticCompositionLocalOf { 0f }
private val winterSessionSeed: Int = Random.nextInt(1, 999_999)

internal fun resolveWinterFrostIntensity(
    installedMods: List<InstalledReMeshMod>,
    readModStorage: (modId: String, key: String) -> String?
): Float {
    val active = installedMods.firstOrNull { entry ->
        if (!entry.enabled) return@firstOrNull false
        val id = entry.pkg.id
        val css = entry.pkg.themeOverride?.appCss.orEmpty()
        id.contains("winter", ignoreCase = true) ||
            id.contains("frost", ignoreCase = true) ||
            css.contains("winter-frost", ignoreCase = true)
    } ?: return 0f

    val enabledFlag = readModStorage(active.pkg.id, "snow_caps")
    if (enabledFlag.equals("false", ignoreCase = true) || enabledFlag == "0") return 0f
    val raw = readModStorage(active.pkg.id, "frost_intensity")?.toFloatOrNull()
        ?: active.pkg.shader?.defaultIntensity
        ?: 0.78f
    return raw.coerceIn(0f, 1f)
}

private data class FrostMeltSpot(val center: Offset, val createdAtMs: Long)

/**
 * Adds a wavy white snow cap along the top edge and wipeable crystalline window frost
 * on the corners/edges of buttons when a Winter Frost mod is active.
 * Observes PointerEventPass.Initial so normal clicks are never blocked.
 */
@Composable
internal fun Modifier.winterSnowCapAndFrost(
    shape: Shape,
    intensity: Float = LocalWinterFrostMod.current
): Modifier {
    if (intensity <= 0.01f) return this

    val spots = remember { mutableStateListOf<FrostMeltSpot>() }
    val buttonSeed = remember { Random(winterSessionSeed xor Random.nextInt()).nextInt(1, 999_999) }
    var tick by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // Gradually refreeze wiped frost spots over ~9 seconds
    LaunchedEffect(spots.size) {
        while (spots.isNotEmpty()) {
            delay(250L)
            val now = System.currentTimeMillis()
            tick = now
            spots.removeAll { now - it.createdAtMs > 9_000L }
        }
    }

    return this
        .pointerInput(intensity) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val now = System.currentTimeMillis()
                spots.add(FrostMeltSpot(down.position, now))
                if (spots.size > 18) spots.removeAt(0)
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    val last = spots.lastOrNull()?.center
                    if (last == null || (change.position - last).getDistance() > 14f) {
                        spots.add(FrostMeltSpot(change.position, System.currentTimeMillis()))
                        if (spots.size > 18) spots.removeAt(0)
                    }
                }
            }
        }
        .drawWithContent {
            drawContent()
            if (size.width < 24f || size.height < 16f) return@drawWithContent
            val outline = shape.createOutline(size, layoutDirection, this)
            val clip = Path().apply { addOutline(outline) }

            // 1. Wipeable corner crystalline frost inside button bounds
            val now = tick
            clipPath(clip) {
                val layerBounds = Rect(Offset.Zero, size)
                drawContext.canvas.saveLayer(layerBounds, Paint())
                drawCornerFrostCrystals(intensity, buttonSeed)
                for (spot in spots) {
                    val age = ((now - spot.createdAtMs).coerceAtLeast(0L) / 9_000f).coerceIn(0f, 1f)
                    val clearAlpha = (1f - age).coerceIn(0f, 1f)
                    if (clearAlpha > 0.02f) {
                        val radius = 26.dp.toPx() * (0.75f + 0.25f * clearAlpha)
                        drawCircle(
                            brush = Brush.radialGradient(
                                0f to Color.White.copy(alpha = clearAlpha),
                                0.65f to Color.White.copy(alpha = clearAlpha * 0.7f),
                                1f to Color.Transparent,
                                center = spot.center,
                                radius = radius
                            ),
                            radius = radius,
                            center = spot.center,
                            blendMode = BlendMode.Clear
                        )
                    }
                }
                drawContext.canvas.restore()
            }

            // 2. Organic randomized wavy snow cap resting along the top edge
            drawSnowCapAlongTop(intensity, buttonSeed)
        }
}

private fun DrawScope.drawSnowCapAlongTop(intensity: Float, seed: Int) {
    val rng = Random(seed)
    val insetX = (size.height * (0.14f + rng.nextFloat() * 0.12f)).coerceIn(4.dp.toPx(), 16.dp.toPx())
    val capWidth = size.width - insetX * 2f
    if (capWidth <= 8f) return
    val baseY = 1.dp.toPx()
    val maxBump = ((4.2f + rng.nextFloat() * 3.0f).dp.toPx() * (0.65f + 0.35f * intensity)).coerceAtMost(size.height * 0.24f)
    val segments = (capWidth / (14f + rng.nextFloat() * 10f).dp.toPx()).toInt().coerceIn(4, 15)
    val step = capWidth / segments
    val phase = rng.nextFloat() * 6.28f

    val snowPath = Path().apply {
        moveTo(insetX, baseY + 1.1.dp.toPx())
        for (i in 0 until segments) {
            val x0 = insetX + i * step
            val x1 = x0 + step
            val midX = x0 + step * (0.35f + rng.nextFloat() * 0.30f)
            val wave = 0.35f + 0.65f * (0.5f + 0.5f * sin(i * 1.7f + phase)) * (0.6f + rng.nextFloat() * 0.6f)
            val peakY = baseY - maxBump * wave.coerceIn(0.25f, 1.15f)
            quadraticBezierTo(midX, peakY, x1, baseY + (0.4f + rng.nextFloat() * 0.8f).dp.toPx())
        }
        lineTo(insetX + capWidth, baseY + 2.0.dp.toPx())
        lineTo(insetX, baseY + 2.0.dp.toPx())
        close()
    }

    drawPath(
        path = snowPath,
        color = Color(0xFF7BB8E8).copy(alpha = 0.26f * intensity)
    )
    drawPath(
        path = snowPath,
        brush = Brush.verticalGradient(
            0f to Color.White.copy(alpha = (0.94f * intensity).coerceAtMost(0.96f)),
            0.75f to Color(0xFFE6F4FF).copy(alpha = (0.86f * intensity).coerceAtMost(0.90f)),
            1f to Color(0xFFC5E3FA).copy(alpha = (0.58f * intensity).coerceAtMost(0.70f)),
            startY = baseY - maxBump,
            endY = baseY + 2.2.dp.toPx()
        )
    )
}

private fun DrawScope.drawCornerFrostCrystals(intensity: Float, seed: Int) {
    val rng = Random(seed + 17)
    val alpha = (0.36f * intensity).coerceIn(0f, 0.46f)
    val r = (size.minDimension * 0.72f).coerceIn(16.dp.toPx(), 52.dp.toPx())

    val corners = listOf(
        Offset(0f, 0f) to 45f,
        Offset(size.width, 0f) to 135f,
        Offset(0f, size.height) to -45f,
        Offset(size.width, size.height) to -135f
    )
    val strokeW = 0.9.dp.toPx()
    val reach = (size.minDimension * 0.44f).coerceIn(12.dp.toPx(), 34.dp.toPx())

    for ((origin, baseDeg) in corners) {
        if (rng.nextFloat() < 0.22f) continue // Randomly skip some corners for natural look
        drawCircle(
            brush = Brush.radialGradient(
                0f to Color.White.copy(alpha = alpha * 0.34f),
                0.6f to Color(0xFFD8F0FF).copy(alpha = alpha * 0.14f),
                1f to Color.Transparent,
                center = origin,
                radius = r
            ),
            radius = r,
            center = origin
        )
        val count = 3 + rng.nextInt(3)
        for (i in 0 until count) {
            val angle = Math.toRadians((baseDeg + (rng.nextFloat() - 0.5f) * 58f).toDouble())
            val len = reach * (0.45f + rng.nextFloat() * 0.65f)
            val end = origin + Offset(cos(angle).toFloat() * len, sin(angle).toFloat() * len)
            drawLine(Color.White.copy(alpha = alpha * 0.95f), origin, end, strokeW, StrokeCap.Round)
            for (t in listOf(0.45f, 0.72f)) {
                val mid = Offset(origin.x + (end.x - origin.x) * t, origin.y + (end.y - origin.y) * t)
                val bLen = len * (0.20f + rng.nextFloat() * 0.16f)
                for (dir in listOf(-0.62, 0.62)) {
                    val ba = angle + dir
                    drawLine(
                        Color(0xFFE3F5FF).copy(alpha = alpha * 0.78f),
                        mid,
                        mid + Offset(cos(ba).toFloat() * bLen, sin(ba).toFloat() * bLen),
                        strokeW * 0.75f,
                        StrokeCap.Round
                    )
                }
            }
        }
    }
}

/**
 * Non-interactive, lacy, randomly scattered white frost patterns along the screen edges
 * (changes layout on every app launch) plus subtle New Year bokeh lights along the top edge.
 */
@Composable
internal fun WinterScreenFrostOverlay(intensity: Float = LocalWinterFrostMod.current) {
    if (intensity <= 0.01f) return
    val layoutSeed = remember { winterSessionSeed }
    Canvas(Modifier.fillMaxSize()) {
        val rng = Random(layoutSeed)
        val w = size.width
        val h = size.height
        val frostAlpha = (0.22f * intensity).coerceIn(0f, 0.28f)
        val stroke = 1.0.dp.toPx()

        fun drawLacyFern(origin: Offset, baseDeg: Float, maxLen: Float, branches: Int) {
            for (i in 0 until branches) {
                val deg = baseDeg + (rng.nextFloat() - 0.5f) * 64f
                val rad = Math.toRadians(deg.toDouble())
                val len = maxLen * (0.42f + rng.nextFloat() * 0.68f)
                val tip = origin + Offset(cos(rad).toFloat() * len, sin(rad).toFloat() * len)
                drawLine(Color.White.copy(alpha = frostAlpha * 1.9f), origin, tip, stroke, StrokeCap.Round)
                for (step in listOf(0.32f, 0.58f, 0.80f)) {
                    val p = Offset(origin.x + (tip.x - origin.x) * step, origin.y + (tip.y - origin.y) * step)
                    val bLen = len * (0.18f + (1f - step) * 0.22f)
                    for (side in listOf(-0.58, 0.58)) {
                        val bRad = rad + side + (rng.nextFloat() - 0.5f) * 0.14
                        drawLine(
                            Color(0xFFEAF7FF).copy(alpha = frostAlpha * 1.55f),
                            p,
                            p + Offset(cos(bRad).toFloat() * bLen, sin(bRad).toFloat() * bLen),
                            stroke * 0.72f,
                            StrokeCap.Round
                        )
                    }
                }
            }
        }

        // Randomly scattered lacy frost clusters around all 4 edges (new positions every launch!)
        val cornerReach = 68.dp.toPx() * (0.65f + 0.35f * intensity)
        drawLacyFern(Offset(rng.nextFloat() * 24.dp.toPx(), rng.nextFloat() * 24.dp.toPx()), 45f, cornerReach, 6)
        drawLacyFern(Offset(w - rng.nextFloat() * 24.dp.toPx(), rng.nextFloat() * 24.dp.toPx()), 135f, cornerReach, 6)
        drawLacyFern(Offset(rng.nextFloat() * 24.dp.toPx(), h - rng.nextFloat() * 24.dp.toPx()), -45f, cornerReach, 5)
        drawLacyFern(Offset(w - rng.nextFloat() * 24.dp.toPx(), h - rng.nextFloat() * 24.dp.toPx()), -135f, cornerReach, 5)

        // Random side-edge frost sprigs along left, right, top, and bottom borders
        val sideReach = 42.dp.toPx() * (0.65f + 0.35f * intensity)
        repeat(4) {
            drawLacyFern(Offset(0f, h * (0.16f + rng.nextFloat() * 0.68f)), 0f, sideReach, 3)
            drawLacyFern(Offset(w, h * (0.16f + rng.nextFloat() * 0.68f)), 180f, sideReach, 3)
        }
        repeat(3) {
            drawLacyFern(Offset(w * (0.18f + rng.nextFloat() * 0.64f), 0f), 90f, sideReach * 0.85f, 3)
            drawLacyFern(Offset(w * (0.18f + rng.nextFloat() * 0.64f), h), -90f, sideReach * 0.85f, 3)
        }

        // Soft New Year bokeh lights along the top edge
        val bokehColors = listOf(Color(0xFFFFE08A), Color(0xFF9BE8FF), Color(0xFFFFFFFF), Color(0xFFFFB6C1))
        for (i in 0 until 6) {
            val bx = w * (0.10f + i * 0.16f + (rng.nextFloat() - 0.5f) * 0.04f)
            val by = 16.dp.toPx() + rng.nextFloat() * 14.dp.toPx()
            val br = (18f + rng.nextFloat() * 8f).dp.toPx()
            val c = bokehColors[i % bokehColors.size]
            drawCircle(
                brush = Brush.radialGradient(
                    0f to c.copy(alpha = 0.22f * intensity),
                    1f to Color.Transparent,
                    center = Offset(bx, by),
                    radius = br
                ),
                radius = br,
                center = Offset(bx, by)
            )
        }
    }
}
