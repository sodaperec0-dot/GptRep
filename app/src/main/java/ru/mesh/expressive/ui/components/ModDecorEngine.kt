package ru.mesh.expressive.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ru.mesh.expressive.data.model.InstalledReMeshMod
import ru.mesh.expressive.data.model.ModPermission
import ru.mesh.expressive.data.model.ReMeshModDecor
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

internal data class ActiveModDecor(
    val modId: String,
    val spec: ReMeshModDecor,
    val intensity: Float
)

internal val LocalModDecor = staticCompositionLocalOf<ActiveModDecor?> { null }
private val decorSessionSeed: Int = Random.nextInt(1, 999_999)

private fun parseDecorColor(hex: String?, fallback: Color): Color {
    if (hex.isNullOrBlank()) return fallback
    return runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(fallback)
}

internal fun resolveActiveModDecor(
    installedMods: List<InstalledReMeshMod>,
    readModStorage: (modId: String, key: String) -> String?
): ActiveModDecor? {
    for (entry in installedMods.asReversed()) {
        if (!entry.enabled) continue
        val pkg = entry.pkg
        val spec = pkg.decor ?: continue
        if (ModPermission.THEME_OVERRIDE !in pkg.permissions && ModPermission.SHADER_EFFECT !in pkg.permissions) {
            continue
        }
        val enabledKey = spec.enabledKey
        if (enabledKey != null) {
            val rawEnabled = readModStorage(pkg.id, enabledKey)
            if (rawEnabled.equals("false", ignoreCase = true) || rawEnabled == "0") continue
        }
        val intensity = spec.intensityKey?.let { key ->
            readModStorage(pkg.id, key)?.toFloatOrNull()
        } ?: spec.defaultIntensity
        val clamped = intensity.coerceIn(0f, 1f)
        if (clamped > 0.01f) {
            return ActiveModDecor(pkg.id, spec, clamped)
        }
    }
    return null
}

private data class WipeSpot(val center: Offset, val createdAtMs: Long)

/**
 * Universal Mod SDK v3 button decoration modifier.
 * Any .remeshmod can declare `decor` in manifest.json (snow caps, neon bars, glow rims,
 * crystalline frost, cyber brackets, sparkles, wipeable surface, or custom button AGSL shader)
 * without requiring APK updates.
 */
@Composable
internal fun Modifier.applyModButtonDecor(
    shape: Shape,
    decor: ActiveModDecor? = LocalModDecor.current
): Modifier {
    if (decor == null || decor.intensity <= 0.01f) return this
    val spec = decor.spec
    val intensity = decor.intensity
    val hasVisual = spec.topCapStyle != "none" || spec.cornerPattern != "none" || spec.buttonAgsl.isNotEmpty()
    if (!hasVisual) return this

    val seedBase = if (spec.randomizePerSession) decorSessionSeed else 42_137
    val buttonSeed = remember(decor.modId, seedBase) {
        Random(seedBase xor Random.nextInt()).nextInt(1, 999_999)
    }

    val spots = remember(decor.modId, spec.wipeable) { mutableStateListOf<WipeSpot>() }
    var tick by remember { mutableLongStateOf(System.currentTimeMillis()) }

    if (spec.wipeable) {
        LaunchedEffect(spots.size) {
            while (spots.isNotEmpty()) {
                delay(250L)
                val now = System.currentTimeMillis()
                tick = now
                spots.removeAll { now - it.createdAtMs > 9_000L }
            }
        }
    }

    val buttonShaderMod = if (spec.buttonAgsl.isNotEmpty() && Build.VERSION.SDK_INT >= 33) {
        val shader = remember(decor.modId, spec.buttonAgsl) {
            runCatching { RuntimeShader(spec.buttonAgsl) }.getOrNull()
        }
        if (shader != null) {
            Modifier.graphicsLayer {
                if (size.width >= 1f && size.height >= 1f) {
                    runCatching {
                        shader.setFloatUniform("resolution", size.width, size.height)
                        shader.setFloatUniform("intensity", intensity)
                        renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
                    }
                }
            }
        } else Modifier
    } else Modifier

    val wipePointerMod = if (spec.wipeable) {
        Modifier.pointerInput(decor.modId, intensity) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                spots.add(WipeSpot(down.position, System.currentTimeMillis()))
                if (spots.size > 18) spots.removeAt(0)
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    val last = spots.lastOrNull()?.center
                    if (last == null || (change.position - last).getDistance() > 14f) {
                        spots.add(WipeSpot(change.position, System.currentTimeMillis()))
                        if (spots.size > 18) spots.removeAt(0)
                    }
                }
            }
        }
    } else Modifier

    val capColor = parseDecorColor(spec.topCapColorHex, Color.White)
    val capAccent = parseDecorColor(spec.topCapAccentHex, Color(0xFF7BB8E8))
    val cornerColor = parseDecorColor(spec.cornerColorHex, Color.White)

    return this
        .then(buttonShaderMod)
        .then(wipePointerMod)
        .drawWithContent {
            drawContent()
            if (size.width < 24f || size.height < 16f) return@drawWithContent
            val outline = shape.createOutline(size, layoutDirection, this)
            val clip = Path().apply { addOutline(outline) }

            if (spec.cornerPattern != "none") {
                val now = tick
                clipPath(clip) {
                    if (spec.wipeable) {
                        drawContext.canvas.saveLayer(Rect(Offset.Zero, size), Paint())
                    }
                    when (spec.cornerPattern) {
                        "frost" -> drawCornerFrostCrystals(intensity, buttonSeed, cornerColor)
                        "cyber_brackets" -> drawCyberBrackets(intensity, cornerColor)
                        "sparkles" -> drawCornerSparkles(intensity, buttonSeed, cornerColor)
                    }
                    if (spec.wipeable) {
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
                }
            }

            when (spec.topCapStyle) {
                "snow" -> drawSnowCapAlongTop(intensity, buttonSeed, capColor, capAccent)
                "neon_bar" -> drawNeonTopBar(intensity, capColor, capAccent)
                "glow_rim" -> drawGlowRim(outline, intensity, capColor, capAccent)
            }
        }
}

private fun DrawScope.drawSnowCapAlongTop(intensity: Float, seed: Int, primary: Color, shadowTint: Color) {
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

    drawPath(snowPath, color = shadowTint.copy(alpha = 0.28f * intensity))
    drawPath(
        path = snowPath,
        brush = Brush.verticalGradient(
            0f to primary.copy(alpha = (0.94f * intensity).coerceAtMost(0.96f)),
            0.75f to lerp(primary, shadowTint, 0.18f).copy(alpha = (0.86f * intensity).coerceAtMost(0.90f)),
            1f to lerp(primary, shadowTint, 0.42f).copy(alpha = (0.58f * intensity).coerceAtMost(0.70f)),
            startY = baseY - maxBump,
            endY = baseY + 2.2.dp.toPx()
        )
    )
}

private fun DrawScope.drawNeonTopBar(intensity: Float, primary: Color, accent: Color) {
    val pad = 14.dp.toPx().coerceAtMost(size.width * 0.25f)
    val y = 1.5.dp.toPx()
    val brush = Brush.horizontalGradient(listOf(Color.Transparent, primary, accent, Color.Transparent))
    drawLine(brush, Offset(pad, y), Offset(size.width - pad, y), strokeWidth = 5.dp.toPx(), alpha = 0.28f * intensity, cap = StrokeCap.Round)
    drawLine(brush, Offset(pad, y), Offset(size.width - pad, y), strokeWidth = 2.dp.toPx(), alpha = 0.9f * intensity, cap = StrokeCap.Round)
}

private fun DrawScope.drawGlowRim(outline: Outline, intensity: Float, primary: Color, accent: Color) {
    val brush = Brush.linearGradient(listOf(primary.copy(alpha = 0.85f * intensity), accent.copy(alpha = 0.55f * intensity)))
    drawOutline(outline, brush, style = Stroke(width = 1.6.dp.toPx()))
}

private fun DrawScope.drawCornerFrostCrystals(intensity: Float, seed: Int, color: Color) {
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
        if (rng.nextFloat() < 0.22f) continue
        drawCircle(
            brush = Brush.radialGradient(
                0f to color.copy(alpha = alpha * 0.34f),
                0.6f to color.copy(alpha = alpha * 0.14f),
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
            drawLine(color.copy(alpha = alpha * 0.95f), origin, end, strokeW, StrokeCap.Round)
            for (t in listOf(0.45f, 0.72f)) {
                val mid = Offset(origin.x + (end.x - origin.x) * t, origin.y + (end.y - origin.y) * t)
                val bLen = len * (0.20f + rng.nextFloat() * 0.16f)
                for (dir in listOf(-0.62, 0.62)) {
                    val ba = angle + dir
                    drawLine(
                        color.copy(alpha = alpha * 0.78f),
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

private fun DrawScope.drawCyberBrackets(intensity: Float, color: Color) {
    val len = 10.dp.toPx().coerceAtMost(size.minDimension * 0.32f)
    val m = 3.dp.toPx()
    val w = size.width
    val h = size.height
    val c = color.copy(alpha = 0.85f * intensity)
    val sw = 1.6.dp.toPx()
    drawLine(c, Offset(m, m + len), Offset(m, m), sw, StrokeCap.Square)
    drawLine(c, Offset(m, m), Offset(m + len, m), sw, StrokeCap.Square)
    drawLine(c, Offset(w - m - len, m), Offset(w - m, m), sw, StrokeCap.Square)
    drawLine(c, Offset(w - m, m), Offset(w - m, m + len), sw, StrokeCap.Square)
    drawLine(c, Offset(m, h - m - len), Offset(m, h - m), sw, StrokeCap.Square)
    drawLine(c, Offset(m, h - m), Offset(m + len, h - m), sw, StrokeCap.Square)
    drawLine(c, Offset(w - m - len, h - m), Offset(w - m, h - m), sw, StrokeCap.Square)
    drawLine(c, Offset(w - m, h - m - len), Offset(w - m, h - m), sw, StrokeCap.Square)
}

private fun DrawScope.drawCornerSparkles(intensity: Float, seed: Int, color: Color) {
    val rng = Random(seed + 53)
    val alpha = 0.75f * intensity
    repeat(6) {
        val x = if (it % 2 == 0) rng.nextFloat() * size.width * 0.25f else size.width * (0.75f + rng.nextFloat() * 0.25f)
        val y = rng.nextFloat() * size.height
        val r = (2.2f + rng.nextFloat() * 2.5f).dp.toPx()
        drawLine(color.copy(alpha = alpha), Offset(x - r, y), Offset(x + r, y), 1.dp.toPx(), StrokeCap.Round)
        drawLine(color.copy(alpha = alpha), Offset(x, y - r), Offset(x, y + r), 1.dp.toPx(), StrokeCap.Round)
    }
}

/**
 * Universal non-interactive Mod SDK v3 screen border & top bokeh overlay.
 */
@Composable
internal fun ModScreenDecorOverlay(decor: ActiveModDecor? = LocalModDecor.current) {
    if (decor == null || decor.intensity <= 0.01f) return
    val spec = decor.spec
    if (spec.screenBorderPattern == "none" && spec.topLightsHex.isEmpty()) return
    val intensity = decor.intensity
    val seedBase = if (spec.randomizePerSession) decorSessionSeed else 42_137
    val borderColor = parseDecorColor(spec.screenBorderColorHex, Color.White)
    val lights = remember(spec.topLightsHex) {
        spec.topLightsHex.map { parseDecorColor(it, Color.White) }
    }

    Canvas(Modifier.fillMaxSize()) {
        val rng = Random(seedBase)
        val w = size.width
        val h = size.height

        when (spec.screenBorderPattern) {
            "frost_lace" -> {
                val frostAlpha = (0.22f * intensity).coerceIn(0f, 0.28f)
                val stroke = 1.0.dp.toPx()
                fun drawLacyFern(origin: Offset, baseDeg: Float, maxLen: Float, branches: Int) {
                    for (i in 0 until branches) {
                        val deg = baseDeg + (rng.nextFloat() - 0.5f) * 64f
                        val rad = Math.toRadians(deg.toDouble())
                        val len = maxLen * (0.42f + rng.nextFloat() * 0.68f)
                        val tip = origin + Offset(cos(rad).toFloat() * len, sin(rad).toFloat() * len)
                        drawLine(borderColor.copy(alpha = frostAlpha * 1.9f), origin, tip, stroke, StrokeCap.Round)
                        for (step in listOf(0.32f, 0.58f, 0.80f)) {
                            val p = Offset(origin.x + (tip.x - origin.x) * step, origin.y + (tip.y - origin.y) * step)
                            val bLen = len * (0.18f + (1f - step) * 0.22f)
                            for (side in listOf(-0.58, 0.58)) {
                                val bRad = rad + side + (rng.nextFloat() - 0.5f) * 0.14
                                drawLine(
                                    borderColor.copy(alpha = frostAlpha * 1.55f),
                                    p,
                                    p + Offset(cos(bRad).toFloat() * bLen, sin(bRad).toFloat() * bLen),
                                    stroke * 0.72f,
                                    StrokeCap.Round
                                )
                            }
                        }
                    }
                }
                val cornerReach = 68.dp.toPx() * (0.65f + 0.35f * intensity)
                drawLacyFern(Offset(rng.nextFloat() * 24.dp.toPx(), rng.nextFloat() * 24.dp.toPx()), 45f, cornerReach, 6)
                drawLacyFern(Offset(w - rng.nextFloat() * 24.dp.toPx(), rng.nextFloat() * 24.dp.toPx()), 135f, cornerReach, 6)
                drawLacyFern(Offset(rng.nextFloat() * 24.dp.toPx(), h - rng.nextFloat() * 24.dp.toPx()), -45f, cornerReach, 5)
                drawLacyFern(Offset(w - rng.nextFloat() * 24.dp.toPx(), h - rng.nextFloat() * 24.dp.toPx()), -135f, cornerReach, 5)

                val sideReach = 42.dp.toPx() * (0.65f + 0.35f * intensity)
                repeat(4) {
                    drawLacyFern(Offset(0f, h * (0.16f + rng.nextFloat() * 0.68f)), 0f, sideReach, 3)
                    drawLacyFern(Offset(w, h * (0.16f + rng.nextFloat() * 0.68f)), 180f, sideReach, 3)
                }
                repeat(3) {
                    drawLacyFern(Offset(w * (0.18f + rng.nextFloat() * 0.64f), 0f), 90f, sideReach * 0.85f, 3)
                    drawLacyFern(Offset(w * (0.18f + rng.nextFloat() * 0.64f), h), -90f, sideReach * 0.85f, 3)
                }
            }
            "cyber_hud" -> {
                val m = 10.dp.toPx()
                val arm = 26.dp.toPx()
                val c = borderColor.copy(alpha = 0.55f * intensity)
                val sw = 2.dp.toPx()
                drawLine(c, Offset(m, m + arm), Offset(m, m), sw)
                drawLine(c, Offset(m, m), Offset(m + arm, m), sw)
                drawLine(c, Offset(w - m - arm, m), Offset(w - m, m), sw)
                drawLine(c, Offset(w - m, m), Offset(w - m, m + arm), sw)
                drawLine(c, Offset(m, h - m - arm), Offset(m, h - m), sw)
                drawLine(c, Offset(m, h - m), Offset(m + arm, h - m), sw)
                drawLine(c, Offset(w - m - arm, h - m), Offset(w - m, h - m), sw)
                drawLine(c, Offset(w - m, h - m - arm), Offset(w - m, h - m), sw)
            }
            "vignette_glow" -> {
                val edge = 36.dp.toPx()
                val a = 0.22f * intensity
                drawRect(Brush.verticalGradient(listOf(borderColor.copy(alpha = a), Color.Transparent), 0f, edge), size = androidx.compose.ui.geometry.Size(w, edge))
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, borderColor.copy(alpha = a)), h - edge, h), topLeft = Offset(0f, h - edge), size = androidx.compose.ui.geometry.Size(w, edge))
            }
        }

        if (lights.isNotEmpty()) {
            for (i in 0 until 6) {
                val bx = w * (0.10f + i * 0.16f + (rng.nextFloat() - 0.5f) * 0.04f)
                val by = 16.dp.toPx() + rng.nextFloat() * 14.dp.toPx()
                val br = (18f + rng.nextFloat() * 8f).dp.toPx()
                val c = lights[i % lights.size]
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
}
