package ru.mesh.expressive.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import ru.mesh.expressive.data.model.InstalledReMeshMod
import ru.mesh.expressive.data.model.ModPermission
import ru.mesh.expressive.data.model.ReMeshModDecor
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

internal data class ActiveModDecor(
    val modId: String,
    val spec: ReMeshModDecor,
    val intensity: Float,
    val fogIntensity: Float = intensity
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
        val fogIntensity = readModStorage(pkg.id, "frost_fog")?.toFloatOrNull() ?: (intensity * 0.65f)
        val clamped = intensity.coerceIn(0f, 1f)
        if (clamped > 0.01f || fogIntensity > 0.01f) {
            return ActiveModDecor(pkg.id, spec, clamped, fogIntensity.coerceIn(0f, 1f))
        }
    }
    return null
}

private data class WipeSpot(
    val center: Offset,
    var strength: Float,
    var radiusScale: Float,
    var updatedAtMs: Long
)

private data class FrostSegment(val start: Offset, val end: Offset, val alphaScale: Float, val widthScale: Float)
private data class FrostSpeck(val pos: Offset, val radius: Float, val alpha: Float)
private data class MistPuff(val center: Offset, val radius: Float, val brush: Brush)

private fun buildSnowCapPath(width: Float, height: Float, density: Float, intensity: Float, seed: Int): Path {
    val rng = Random(seed)
    val dp = density
    val cornerInset = (height * 0.24f).coerceIn(14f * dp, 24f * dp).coerceAtMost(width * 0.18f)
    val span = width - cornerInset * 2f
    val maxHeight = ((4.8f + rng.nextFloat() * 2.0f) * dp * (0.7f + 0.3f * intensity)).coerceIn(3.2f * dp, 8.0f * dp)
    val phase1 = rng.nextFloat() * 6.28f
    val phase2 = rng.nextFloat() * 6.28f
    val freq1 = 2.0f + rng.nextFloat() * 2.2f
    val freq2 = 5.0f + rng.nextFloat() * 3.5f
    val steps = (span / (6f * dp)).toInt().coerceIn(16, 64)
    val baseY = 1.2f * dp

    return Path().apply {
        moveTo(cornerInset, baseY)
        for (i in 0..steps) {
            val u = i.toFloat() / steps
            val x = cornerInset + span * u
            val edgeTaper = sin(u * Math.PI).toFloat().let { it * it * (3f - 2f * it) }
            val organicWave = 0.62f + 0.24f * sin(u * freq1 * Math.PI.toFloat() + phase1) +
                0.14f * sin(u * freq2 * Math.PI.toFloat() + phase2)
            val y = baseY - maxHeight * edgeTaper * organicWave.coerceIn(0.30f, 1.05f)
            lineTo(x, y)
        }
        lineTo(cornerInset + span, baseY)
        close()
    }
}

/**
 * Builds Antigravity-style frosted corner rime (concentrated in top-right & bottom-left corners:
 * soft mist glow + crisp intersecting hairline ice scratches + fine crystalline speckle dust)
 * plus uneven patchy translucent frost fog across the card.
 */
private class CachedCardFrost(
    width: Float,
    height: Float,
    density: Float,
    intensity: Float,
    fogIntensity: Float,
    color: Color,
    seed: Int
) {
    val fogPuffs: List<MistPuff>
    val cornerGlows: List<MistPuff>
    val scratches: List<FrostSegment>
    val specks: List<FrostSpeck>

    init {
        val rng = Random(seed + 31)
        val fogBase = (0.36f * fogIntensity).coerceIn(0f, 0.44f)

        // 1. Uneven patchy translucent window fog across the entire card (thicker in some spots, clearer in others)
        fogPuffs = if (fogBase > 0.01f) {
            val count = 9
            List(count) { i ->
                val cx = width * (0.06f + (i / (count - 1f)) * 0.88f + (rng.nextFloat() - 0.5f) * 0.16f)
                val cy = height * (0.15f + rng.nextFloat() * 0.70f)
                val r = maxOf(width * (0.24f + rng.nextFloat() * 0.24f), height * (0.65f + rng.nextFloat() * 0.45f))
                val patchAlpha = fogBase * (0.38f + rng.nextFloat() * 0.72f)
                MistPuff(
                    center = Offset(cx, cy),
                    radius = r,
                    brush = Brush.radialGradient(
                        0f to color.copy(alpha = patchAlpha),
                        0.55f to color.copy(alpha = patchAlpha * 0.52f),
                        1f to Color.Transparent,
                        center = Offset(cx, cy),
                        radius = r
                    )
                )
            }
        } else emptyList()

        // 2. Signature diagonal corner frost (top-right & bottom-left, matching the reference photo!)
        val tr = Offset(width, 0f)
        val bl = Offset(0f, height)
        val cornerAlpha = (0.48f * intensity).coerceIn(0f, 0.56f)
        val trRadius = maxOf(width * 0.34f, height * 0.95f).coerceIn(48f * density, 150f * density)
        val blRadius = maxOf(width * 0.24f, height * 0.72f).coerceIn(36f * density, 110f * density)

        cornerGlows = listOf(
            MistPuff(
                tr, trRadius,
                Brush.radialGradient(
                    0f to color.copy(alpha = cornerAlpha * 0.85f),
                    0.45f to color.copy(alpha = cornerAlpha * 0.36f),
                    1f to Color.Transparent,
                    center = tr,
                    radius = trRadius
                )
            ),
            MistPuff(
                bl, blRadius,
                Brush.radialGradient(
                    0f to color.copy(alpha = cornerAlpha * 0.65f),
                    0.45f to color.copy(alpha = cornerAlpha * 0.26f),
                    1f to Color.Transparent,
                    center = bl,
                    radius = blRadius
                )
            )
        )

        // 3. Delicate intersecting ice scratches in top-right and bottom-left corners
        val scratchList = ArrayList<FrostSegment>(28)
        fun addCornerScratches(origin: Offset, reach: Float, dirX: Float, dirY: Float, count: Int) {
            repeat(count) {
                val ox = origin.x + dirX * rng.nextFloat() * reach * 0.48f
                val oy = origin.y + dirY * rng.nextFloat() * reach * 0.42f
                val angle = Math.toRadians((rng.nextFloat() * 180f).toDouble())
                val len = reach * (0.28f + rng.nextFloat() * 0.52f)
                val p1 = Offset(ox - cos(angle).toFloat() * len * 0.5f, oy - sin(angle).toFloat() * len * 0.5f)
                val p2 = Offset(ox + cos(angle).toFloat() * len * 0.5f, oy + sin(angle).toFloat() * len * 0.5f)
                scratchList.add(FrostSegment(p1, p2, cornerAlpha * (0.45f + rng.nextFloat() * 0.55f), 0.7f + rng.nextFloat() * 0.5f))
            }
        }
        addCornerScratches(tr, trRadius * 0.72f, -1f, 1f, 14)
        addCornerScratches(bl, blRadius * 0.68f, 1f, -1f, 8)
        scratches = scratchList

        // 4. Fine crystalline white rime speckles (dense near top-right & bottom-left, sparse dust across card)
        val speckList = ArrayList<FrostSpeck>(96)
        fun addSpeckCluster(origin: Offset, reach: Float, dirX: Float, dirY: Float, count: Int) {
            repeat(count) {
                val d = rng.nextFloat().let { it * it } * reach
                val spreadX = dirX * d * (0.4f + rng.nextFloat() * 0.9f)
                val spreadY = dirY * d * (0.3f + rng.nextFloat() * 0.85f)
                val px = (origin.x + spreadX).coerceIn(0f, width)
                val py = (origin.y + spreadY).coerceIn(0f, height)
                val falloff = (1f - d / reach).coerceIn(0.15f, 1f)
                speckList.add(
                    FrostSpeck(
                        pos = Offset(px, py),
                        radius = (0.55f + rng.nextFloat() * 1.15f) * density,
                        alpha = cornerAlpha * falloff * (0.55f + rng.nextFloat() * 0.75f)
                    )
                )
            }
        }
        addSpeckCluster(tr, trRadius * 0.92f, -1f, 1f, 52)
        addSpeckCluster(bl, blRadius * 0.85f, 1f, -1f, 28)
        if (fogBase > 0.02f) {
            repeat(18) {
                speckList.add(
                    FrostSpeck(
                        pos = Offset(rng.nextFloat() * width, rng.nextFloat() * height),
                        radius = (0.5f + rng.nextFloat() * 0.9f) * density,
                        alpha = fogBase * (0.45f + rng.nextFloat() * 0.65f)
                    )
                )
            }
        }
        specks = speckList
    }
}

/**
 * High-performance Mod SDK v3 surface decoration modifier:
 * - Cached uneven window-frost fog + Antigravity-style top-right/bottom-left rime crystals
 * - Progressive hold-to-melt wiping (the longer you hold/rub, the deeper and wider the frost melts!)
 * - Smooth unclipped snow cap along the top edge of large cards & wide buttons
 * - Zero per-frame allocations; saveLayer used ONLY while wiped spots exist.
 */
@Composable
internal fun Modifier.applyModSurfaceDecor(
    shape: Shape,
    decor: ActiveModDecor? = LocalModDecor.current,
    minWidth: Dp = 150.dp
): Modifier {
    if (decor == null || (decor.intensity <= 0.01f && decor.fogIntensity <= 0.01f)) return this
    val spec = decor.spec
    val intensity = decor.intensity
    val fogIntensity = decor.fogIntensity
    val hasVisual = spec.topCapStyle != "none" || spec.cornerPattern != "none" || spec.buttonAgsl.isNotEmpty()
    if (!hasVisual) return this

    val seedBase = if (spec.randomizePerSession) decorSessionSeed else 42_137
    val itemSeed = remember(decor.modId, seedBase) {
        Random(seedBase xor Random.nextInt()).nextInt(1, 999_999)
    }

    val spots = remember(decor.modId, spec.wipeable) { mutableStateListOf<WipeSpot>() }
    var tick by remember { mutableLongStateOf(0L) }

    if (spec.wipeable) {
        LaunchedEffect(spots.size) {
            while (spots.isNotEmpty()) {
                delay(280L)
                val now = System.currentTimeMillis()
                tick = now
                spots.removeAll { now - it.updatedAtMs > 12_000L }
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

    // Progressive hold-to-melt gesture: holding longer melts deeper (strength 0.16 -> 1.0) & wider (0.65 -> 1.45)!
    val wipePointerMod = if (spec.wipeable) {
        Modifier.pointerInput(decor.modId, intensity, fogIntensity) {
            coroutineScope {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var currentSpot = WipeSpot(
                        center = down.position,
                        strength = 0.18f,
                        radiusScale = 0.65f,
                        updatedAtMs = System.currentTimeMillis()
                    )
                    tick = currentSpot.updatedAtMs
                    spots.add(currentSpot)
                    if (spots.size > 16) spots.removeAt(0)

                    var pressed = true
                    val meltJob = launch {
                        while (isActive && pressed) {
                            delay(65L)
                            val now = System.currentTimeMillis()
                            currentSpot.strength = (currentSpot.strength + 0.085f).coerceAtMost(1f)
                            currentSpot.radiusScale = (currentSpot.radiusScale + 0.065f).coerceAtMost(1.48f)
                            currentSpot.updatedAtMs = now
                            tick = now
                        }
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            if ((change.position - currentSpot.center).getDistance() > 20f) {
                                val next = WipeSpot(
                                    center = change.position,
                                    strength = (currentSpot.strength * 0.65f).coerceIn(0.22f, 0.72f),
                                    radiusScale = (currentSpot.radiusScale * 0.85f).coerceIn(0.75f, 1.25f),
                                    updatedAtMs = System.currentTimeMillis()
                                )
                                currentSpot = next
                                tick = next.updatedAtMs
                                spots.add(next)
                                if (spots.size > 16) spots.removeAt(0)
                            }
                        }
                    } finally {
                        pressed = false
                        meltJob.cancel()
                    }
                }
            }
        }
    } else Modifier

    val capColor = remember(spec.topCapColorHex) { parseDecorColor(spec.topCapColorHex, Color.White) }
    val capAccent = remember(spec.topCapAccentHex) { parseDecorColor(spec.topCapAccentHex, Color(0xFF7BB8E8)) }
    val cornerColor = remember(spec.cornerColorHex) { parseDecorColor(spec.cornerColorHex, Color.White) }

    return this
        .then(buttonShaderMod)
        .then(wipePointerMod)
        .drawWithCache {
            val minW = minWidth.toPx()
            val eligible = size.width >= minW && size.height >= 40.dp.toPx()
            if (!eligible) {
                return@drawWithCache onDrawWithContent { drawContent() }
            }
            val outline = shape.createOutline(size, layoutDirection, this)
            val clip = Path().apply { addOutline(outline) }
            val snowPath = if (spec.topCapStyle == "snow") {
                buildSnowCapPath(size.width, size.height, density, intensity, itemSeed)
            } else null
            val snowBrush = if (snowPath != null) {
                Brush.verticalGradient(
                    0f to capColor.copy(alpha = (0.95f * intensity).coerceAtMost(0.96f)),
                    0.72f to lerp(capColor, capAccent, 0.16f).copy(alpha = (0.88f * intensity).coerceAtMost(0.92f)),
                    1f to lerp(capColor, capAccent, 0.36f).copy(alpha = (0.58f * intensity).coerceAtMost(0.70f)),
                    startY = -8.dp.toPx(),
                    endY = 2.dp.toPx()
                )
            } else null
            val cachedFrost = if (spec.cornerPattern == "frost") {
                CachedCardFrost(size.width, size.height, density, intensity, fogIntensity, cornerColor, itemSeed)
            } else null
            val strokeW = 0.85.dp.toPx()
            val wipeRadiusBase = 30.dp.toPx()
            val neonBrush = if (spec.topCapStyle == "neon_bar") {
                Brush.horizontalGradient(listOf(Color.Transparent, capColor, capAccent, Color.Transparent))
            } else null
            val rimBrush = if (spec.topCapStyle == "glow_rim") {
                Brush.linearGradient(listOf(capColor.copy(alpha = 0.85f * intensity), capAccent.copy(alpha = 0.55f * intensity)))
            } else null

            onDrawWithContent {
                drawContent()

                // 1. Clipped frost fog + corner rime (saveLayer ONLY while actively wiped!)
                if (spec.cornerPattern != "none") {
                    val hasWipes = spec.wipeable && spots.isNotEmpty()
                    val now = tick
                    clipPath(clip) {
                        if (hasWipes) {
                            drawContext.canvas.saveLayer(Rect(Offset.Zero, size), Paint())
                        }
                        when (spec.cornerPattern) {
                            "frost" -> if (cachedFrost != null) {
                                // Uneven patchy window fog across card
                                for (puff in cachedFrost.fogPuffs) {
                                    drawCircle(brush = puff.brush, radius = puff.radius, center = puff.center)
                                }
                                // Top-right & bottom-left Antigravity-style corner frost glow
                                for (glow in cachedFrost.cornerGlows) {
                                    drawCircle(brush = glow.brush, radius = glow.radius, center = glow.center)
                                }
                                // Fine intersecting ice scratches
                                for (seg in cachedFrost.scratches) {
                                    drawLine(
                                        color = cornerColor.copy(alpha = seg.alphaScale.coerceAtMost(0.75f)),
                                        start = seg.start,
                                        end = seg.end,
                                        strokeWidth = strokeW * seg.widthScale,
                                        cap = StrokeCap.Round
                                    )
                                }
                                // Crystalline rime dust speckles
                                for (sp in cachedFrost.specks) {
                                    drawCircle(
                                        color = cornerColor.copy(alpha = sp.alpha.coerceAtMost(0.85f)),
                                        radius = sp.radius,
                                        center = sp.pos
                                    )
                                }
                            }
                            "cyber_brackets" -> drawCyberBrackets(intensity, cornerColor)
                            "sparkles" -> drawCornerSparkles(intensity, itemSeed, cornerColor)
                        }
                        if (hasWipes) {
                            for (spot in spots) {
                                val age = ((now - spot.updatedAtMs).coerceAtLeast(0L) / 12_000f).coerceIn(0f, 1f)
                                val clearAlpha = (spot.strength * (1f - age)).coerceIn(0f, 1f)
                                if (clearAlpha > 0.02f) {
                                    val radius = wipeRadiusBase * spot.radiusScale * (0.85f + 0.15f * (1f - age))
                                    drawCircle(
                                        brush = Brush.radialGradient(
                                            0f to Color.White.copy(alpha = clearAlpha),
                                            0.58f to Color.White.copy(alpha = clearAlpha * 0.72f),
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

                // 2. Top cap (drawn OUTSIDE clip so snowdrift rises smoothly above the top border)
                when (spec.topCapStyle) {
                    "snow" -> if (snowPath != null && snowBrush != null) {
                        drawPath(snowPath, color = capAccent.copy(alpha = 0.24f * intensity))
                        drawPath(snowPath, brush = snowBrush)
                    }
                    "neon_bar" -> if (neonBrush != null) {
                        val pad = 16.dp.toPx().coerceAtMost(size.width * 0.22f)
                        val y = 1.5.dp.toPx()
                        drawLine(neonBrush, Offset(pad, y), Offset(size.width - pad, y), strokeWidth = 5.dp.toPx(), alpha = 0.26f * intensity, cap = StrokeCap.Round)
                        drawLine(neonBrush, Offset(pad, y), Offset(size.width - pad, y), strokeWidth = 2.dp.toPx(), alpha = 0.9f * intensity, cap = StrokeCap.Round)
                    }
                    "glow_rim" -> if (rimBrush != null) {
                        drawOutline(outline, rimBrush, style = Stroke(width = 1.6.dp.toPx()))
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
 * Cached, zero-allocation non-interactive Mod SDK v3 screen border & top bokeh overlay.
 */
@Composable
internal fun ModScreenDecorOverlay(decor: ActiveModDecor? = LocalModDecor.current) {
    if (decor == null || decor.intensity <= 0.01f) return
    val spec = decor.spec
    if (spec.screenBorderPattern == "none" && spec.topLightsHex.isEmpty()) return
    val intensity = decor.intensity
    val seedBase = if (spec.randomizePerSession) decorSessionSeed else 42_137
    val borderColor = remember(spec.screenBorderColorHex) { parseDecorColor(spec.screenBorderColorHex, Color.White) }
    val lights = remember(spec.topLightsHex) { spec.topLightsHex.map { parseDecorColor(it, Color.White) } }

    Spacer(
        Modifier.fillMaxSize().drawWithCache {
            val rng = Random(seedBase)
            val w = size.width
            val h = size.height
            val stroke = 0.95.dp.toPx()
            val frostAlpha = (0.24f * intensity).coerceIn(0f, 0.30f)

            val fernSegments = ArrayList<FrostSegment>(140)
            val screenSpecks = ArrayList<FrostSpeck>(110)
            val cornerGlows = ArrayList<MistPuff>(4)

            if (spec.screenBorderPattern == "frost_lace") {
                // Soft crystalline glow & speckle rime in top-right and bottom-left screen corners (like reference photo)
                val trR = w * 0.42f
                val blR = w * 0.36f
                cornerGlows.add(
                    MistPuff(
                        Offset(w, 0f), trR,
                        Brush.radialGradient(
                            0f to borderColor.copy(alpha = frostAlpha * 1.15f),
                            0.5f to borderColor.copy(alpha = frostAlpha * 0.42f),
                            1f to Color.Transparent,
                            center = Offset(w, 0f),
                            radius = trR
                        )
                    )
                )
                cornerGlows.add(
                    MistPuff(
                        Offset(0f, h), blR,
                        Brush.radialGradient(
                            0f to borderColor.copy(alpha = frostAlpha * 0.95f),
                            0.5f to borderColor.copy(alpha = frostAlpha * 0.32f),
                            1f to Color.Transparent,
                            center = Offset(0f, h),
                            radius = blR
                        )
                    )
                )

                fun addRimeDust(origin: Offset, reach: Float, dirX: Float, dirY: Float, count: Int) {
                    repeat(count) {
                        val d = rng.nextFloat().let { it * it } * reach
                        val px = (origin.x + dirX * d * (0.4f + rng.nextFloat() * 0.9f)).coerceIn(0f, w)
                        val py = (origin.y + dirY * d * (0.4f + rng.nextFloat() * 0.9f)).coerceIn(0f, h)
                        val falloff = (1f - d / reach).coerceIn(0.15f, 1f)
                        screenSpecks.add(FrostSpeck(Offset(px, py), (0.6f + rng.nextFloat() * 1.4f) * density, frostAlpha * falloff * 1.8f))
                    }
                }
                addRimeDust(Offset(w, 0f), trR * 0.9f, -1f, 1f, 60)
                addRimeDust(Offset(0f, h), blR * 0.85f, 1f, -1f, 44)

                fun addFern(origin: Offset, baseDeg: Float, maxLen: Float, branches: Int) {
                    for (i in 0 until branches) {
                        val deg = baseDeg + (rng.nextFloat() - 0.5f) * 64f
                        val rad = Math.toRadians(deg.toDouble())
                        val len = maxLen * (0.42f + rng.nextFloat() * 0.68f)
                        val tip = origin + Offset(cos(rad).toFloat() * len, sin(rad).toFloat() * len)
                        fernSegments.add(FrostSegment(origin, tip, 1.8f, 1.0f))
                        for (step in listOf(0.35f, 0.65f)) {
                            val p = Offset(origin.x + (tip.x - origin.x) * step, origin.y + (tip.y - origin.y) * step)
                            val bLen = len * (0.18f + (1f - step) * 0.20f)
                            for (side in listOf(-0.58, 0.58)) {
                                val bRad = rad + side + (rng.nextFloat() - 0.5f) * 0.14
                                fernSegments.add(FrostSegment(p, p + Offset(cos(bRad).toFloat() * bLen, sin(bRad).toFloat() * bLen), 1.45f, 0.72f))
                            }
                        }
                    }
                }
                val cornerReach = 64.dp.toPx() * (0.65f + 0.35f * intensity)
                addFern(Offset(w - rng.nextFloat() * 18.dp.toPx(), rng.nextFloat() * 18.dp.toPx()), 135f, cornerReach, 6)
                addFern(Offset(rng.nextFloat() * 18.dp.toPx(), h - rng.nextFloat() * 18.dp.toPx()), -45f, cornerReach, 5)
                addFern(Offset(rng.nextFloat() * 24.dp.toPx(), rng.nextFloat() * 24.dp.toPx()), 45f, cornerReach * 0.72f, 4)
                addFern(Offset(w - rng.nextFloat() * 24.dp.toPx(), h - rng.nextFloat() * 24.dp.toPx()), -135f, cornerReach * 0.72f, 4)

                val sideReach = 38.dp.toPx() * (0.65f + 0.35f * intensity)
                repeat(3) {
                    addFern(Offset(0f, h * (0.18f + rng.nextFloat() * 0.64f)), 0f, sideReach, 3)
                    addFern(Offset(w, h * (0.18f + rng.nextFloat() * 0.64f)), 180f, sideReach, 3)
                }
            }

            val bokehList = if (lights.isNotEmpty()) {
                List(6) { i ->
                    val bx = w * (0.10f + i * 0.16f + (rng.nextFloat() - 0.5f) * 0.04f)
                    val by = 16.dp.toPx() + rng.nextFloat() * 14.dp.toPx()
                    val br = (18f + rng.nextFloat() * 8f).dp.toPx()
                    val c = lights[i % lights.size]
                    Triple(Offset(bx, by), br, Brush.radialGradient(0f to c.copy(alpha = 0.22f * intensity), 1f to Color.Transparent, center = Offset(bx, by), radius = br))
                }
            } else emptyList()

            onDrawBehind {
                when (spec.screenBorderPattern) {
                    "frost_lace" -> {
                        for (g in cornerGlows) drawCircle(brush = g.brush, radius = g.radius, center = g.center)
                        for (sp in screenSpecks) drawCircle(color = borderColor.copy(alpha = sp.alpha.coerceAtMost(0.7f)), radius = sp.radius, center = sp.pos)
                        for (seg in fernSegments) {
                            drawLine(
                                color = borderColor.copy(alpha = (frostAlpha * seg.alphaScale).coerceAtMost(0.60f)),
                                start = seg.start,
                                end = seg.end,
                                strokeWidth = stroke * seg.widthScale,
                                cap = StrokeCap.Round
                            )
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
                for ((center, radius, brush) in bokehList) {
                    drawCircle(brush = brush, radius = radius, center = center)
                }
            }
        }
    )
}
