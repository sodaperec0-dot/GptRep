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

internal val LocalWinterFrostMod = staticCompositionLocalOf { 0f }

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
                drawCornerFrostCrystals(intensity)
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

            // 2. Organic wavy snow cap resting along the top edge (like the reference UI)
            drawSnowCapAlongTop(intensity)
        }
}

private fun DrawScope.drawSnowCapAlongTop(intensity: Float) {
    val insetX = (size.height * 0.18f).coerceIn(4.dp.toPx(), 14.dp.toPx())
    val capWidth = size.width - insetX * 2f
    if (capWidth <= 8f) return
    val baseY = 1.dp.toPx()
    val maxBump = (5.5f.dp.toPx() * (0.65f + 0.35f * intensity)).coerceAtMost(size.height * 0.22f)
    val segments = (capWidth / 18.dp.toPx()).toInt().coerceIn(5, 16)
    val step = capWidth / segments

    val snowPath = Path().apply {
        moveTo(insetX, baseY + 1.2.dp.toPx())
        for (i in 0 until segments) {
            val x0 = insetX + i * step
            val x1 = x0 + step
            val midX = (x0 + x1) * 0.5f
            val wave = 0.55f + 0.45f * sin(i * 1.9f + 0.6f)
            val peakY = baseY - maxBump * wave
            quadraticBezierTo(midX, peakY, x1, baseY + 0.8.dp.toPx())
        }
        lineTo(insetX + capWidth, baseY + 2.2.dp.toPx())
        lineTo(insetX, baseY + 2.2.dp.toPx())
        close()
    }

    // Soft icy shadow right under snowdrift
    drawPath(
        path = snowPath,
        color = Color(0xFF7BB8E8).copy(alpha = 0.30f * intensity)
    )
    // Crisp white-to-ice snow cap
    drawPath(
        path = snowPath,
        brush = Brush.verticalGradient(
            0f to Color.White.copy(alpha = (0.94f * intensity).coerceAtMost(0.96f)),
            0.75f to Color(0xFFE6F4FF).copy(alpha = (0.88f * intensity).coerceAtMost(0.92f)),
            1f to Color(0xFFC5E3FA).copy(alpha = (0.65f * intensity).coerceAtMost(0.75f)),
            startY = baseY - maxBump,
            endY = baseY + 2.5.dp.toPx()
        )
    )
}

private fun DrawScope.drawCornerFrostCrystals(intensity: Float) {
    val alpha = (0.58f * intensity).coerceIn(0f, 0.72f)
    val r = (size.minDimension * 0.85f).coerceIn(20.dp.toPx(), 64.dp.toPx())

    // Soft frosted corner mist
    val corners = listOf(
        Offset(0f, 0f),
        Offset(size.width, 0f),
        Offset(0f, size.height),
        Offset(size.width, size.height)
    )
    for (c in corners) {
        drawCircle(
            brush = Brush.radialGradient(
                0f to Color.White.copy(alpha = alpha * 0.55f),
                0.55f to Color(0xFFD8F0FF).copy(alpha = alpha * 0.24f),
                1f to Color.Transparent,
                center = c,
                radius = r
            ),
            radius = r,
            center = c
        )
    }

    // Delicate crystalline frost needles radiating from corners
    val strokeW = 1.dp.toPx()
    fun drawNeedleCluster(origin: Offset, baseAngleDeg: Float, count: Int, reach: Float) {
        for (i in 0 until count) {
            val angle = Math.toRadians((baseAngleDeg + (i - count / 2f) * 16f).toDouble())
            val len = reach * (0.55f + 0.45f * ((i * 37 % 10) / 10f))
            val end = origin + Offset(cos(angle).toFloat() * len, sin(angle).toFloat() * len)
            drawLine(
                color = Color.White.copy(alpha = alpha * 0.85f),
                start = origin,
                end = end,
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
            // Small crystal side-branches
            val mid = Offset((origin.x + end.x) * 0.55f, (origin.y + end.y) * 0.55f)
            val bLen = len * 0.28f
            for (dir in listOf(-0.65, 0.65)) {
                val ba = angle + dir
                drawLine(
                    color = Color(0xFFE3F5FF).copy(alpha = alpha * 0.65f),
                    start = mid,
                    end = mid + Offset(cos(ba).toFloat() * bLen, sin(ba).toFloat() * bLen),
                    strokeWidth = strokeW * 0.8f,
                    cap = StrokeCap.Round
                )
            }
        }
    }

    val reach = (size.minDimension * 0.42f).coerceIn(12.dp.toPx(), 32.dp.toPx())
    drawNeedleCluster(Offset(0f, 0f), 45f, 4, reach)
    drawNeedleCluster(Offset(size.width, 0f), 135f, 4, reach)
    drawNeedleCluster(Offset(0f, size.height), -45f, 4, reach)
    drawNeedleCluster(Offset(size.width, size.height), -135f, 4, reach)
}

/**
 * Non-interactive white crystalline frost border around the screen edges (like a frosted window)
 * plus subtle New Year bokeh lights along the top edge.
 */
@Composable
internal fun WinterScreenFrostOverlay(intensity: Float = LocalWinterFrostMod.current) {
    if (intensity <= 0.01f) return
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val edge = 44.dp.toPx() * (0.7f + 0.3f * intensity)
        val frostAlpha = (0.34f * intensity).coerceIn(0f, 0.42f)

        // Subtle white frost vignette along all 4 edges
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.White.copy(alpha = frostAlpha),
                1f to Color.Transparent,
                startY = 0f,
                endY = edge * 1.4f
            ),
            size = androidx.compose.ui.geometry.Size(w, edge * 1.4f)
        )
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.Transparent,
                1f to Color.White.copy(alpha = frostAlpha * 0.85f),
                startY = h - edge * 1.3f,
                endY = h
            ),
            topLeft = Offset(0f, h - edge * 1.3f),
            size = androidx.compose.ui.geometry.Size(w, edge * 1.3f)
        )
        drawRect(
            brush = Brush.horizontalGradient(
                0f to Color.White.copy(alpha = frostAlpha * 0.8f),
                1f to Color.Transparent,
                startX = 0f,
                endX = edge
            ),
            size = androidx.compose.ui.geometry.Size(edge, h)
        )
        drawRect(
            brush = Brush.horizontalGradient(
                0f to Color.Transparent,
                1f to Color.White.copy(alpha = frostAlpha * 0.8f),
                startX = w - edge,
                endX = w
            ),
            topLeft = Offset(w - edge, 0f),
            size = androidx.compose.ui.geometry.Size(edge, h)
        )

        // Corner crystalline fern/rime patterns
        val cornerReach = 74.dp.toPx() * (0.7f + 0.3f * intensity)
        val stroke = 1.2.dp.toPx()
        fun cornerFern(origin: Offset, baseDeg: Float) {
            for (i in 0 until 7) {
                val deg = baseDeg + (i - 3) * 14f
                val rad = Math.toRadians(deg.toDouble())
                val len = cornerReach * (0.5f + 0.5f * ((i * 29 % 10) / 10f))
                val tip = origin + Offset(cos(rad).toFloat() * len, sin(rad).toFloat() * len)
                drawLine(
                    color = Color.White.copy(alpha = frostAlpha * 1.6f),
                    start = origin,
                    end = tip,
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
                for (step in listOf(0.4f, 0.7f)) {
                    val p = Offset(origin.x + (tip.x - origin.x) * step, origin.y + (tip.y - origin.y) * step)
                    val bLen = len * 0.24f
                    for (side in listOf(-0.6, 0.6)) {
                        val bRad = rad + side
                        drawLine(
                            color = Color(0xFFE6F6FF).copy(alpha = frostAlpha * 1.3f),
                            start = p,
                            end = p + Offset(cos(bRad).toFloat() * bLen, sin(bRad).toFloat() * bLen),
                            strokeWidth = stroke * 0.8f,
                            cap = StrokeCap.Round
                        )
                    }
                }
            }
        }
        cornerFern(Offset(0f, 0f), 45f)
        cornerFern(Offset(w, 0f), 135f)
        cornerFern(Offset(0f, h), -45f)
        cornerFern(Offset(w, h), -135f)

        // Soft New Year bokeh lights along the top edge
        val bokehColors = listOf(Color(0xFFFFE08A), Color(0xFF9BE8FF), Color(0xFFFFFFFF), Color(0xFFFFB6C1))
        for (i in 0 until 7) {
            val bx = w * (0.08f + i * 0.14f)
            val by = 18.dp.toPx() + (i % 2) * 10.dp.toPx()
            val br = 22.dp.toPx()
            val c = bokehColors[i % bokehColors.size]
            drawCircle(
                brush = Brush.radialGradient(
                    0f to c.copy(alpha = 0.26f * intensity),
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
