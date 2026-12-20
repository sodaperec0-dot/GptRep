package ru.mesh.expressive.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ru.mesh.expressive.data.model.InstalledReMeshMod
import ru.mesh.expressive.data.model.ModPermission
import ru.mesh.expressive.data.model.ReMeshModDecor
import ru.mesh.expressive.ui.theme.LocalUiCustomization
import ru.mesh.expressive.ui.theme.UiOption
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private val DEFAULT_GARLAND_LIGHTS = listOf(
    Color(0xFFFFD166), Color(0xFF7DD3FC), Color(0xFFFF7B9C), Color(0xFF8CE6C3), Color(0xFFFFFFFF)
)

internal data class ActiveModDecor(
    val modId: String,
    val spec: ReMeshModDecor,
    val intensity: Float,
    val fogIntensity: Float = intensity,
    val backdropEnabled: Boolean = true
) {
    val topCapColor: Color = parseModColorHex(spec.topCapColorHex) ?: Color.White
    val topCapAccent: Color = parseModColorHex(spec.topCapAccentHex) ?: Color(0xFF7BB8E8)
    val cornerColor: Color = parseModColorHex(spec.cornerColorHex) ?: Color.White
    val screenBorderColor: Color = parseModColorHex(spec.screenBorderColorHex) ?: Color.White
    val topLights: List<Color> = if (spec.topLightsHex.isNotEmpty()) {
        spec.topLightsHex.map { parseModColorHex(it) ?: Color.White }
    } else DEFAULT_GARLAND_LIGHTS
}

internal val LocalModDecor = staticCompositionLocalOf<ActiveModDecor?> { null }
private val decorSessionSeed: Int = Random.nextInt(1, 999_999)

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
        val fogIntensity = readModStorage(pkg.id, "frost_fog")?.toFloatOrNull() ?: (intensity * 0.45f)
        val backdropRaw = spec.backdropKey?.let { readModStorage(pkg.id, it) }
        val backdropEnabled = !(backdropRaw.equals("false", ignoreCase = true) || backdropRaw == "0")
        val clamped = intensity.coerceIn(0f, 1f)
        if (clamped > 0.01f || fogIntensity > 0.01f || (backdropEnabled && spec.backdropStyle != "none")) {
            return ActiveModDecor(pkg.id, spec, clamped, fogIntensity.coerceIn(0f, 1f), backdropEnabled)
        }
    }
    return null
}

private data class FrostSegment(val start: Offset, val end: Offset, val alphaScale: Float, val widthScale: Float)
private data class FrostSpeck(val pos: Offset, val radius: Float, val alpha: Float)
private data class MistPuff(val center: Offset, val radius: Float, val brush: Brush)

private data class BurstFlake(
    val origin: Offset,
    val vx: Float,
    val vy: Float,
    val sizePx: Float,
    val createdAtMs: Long
)

private data class CachedSparkle(val x: Float, val y: Float, val r: Float)

private data class GarlandBulb(
    val pos: Offset,
    val highlightPos: Offset,
    val color: Color,
    val glowBrush: Brush
)

private class SurfaceDecorCacheHolder {
    var modId: String = ""
    var spec: ReMeshModDecor? = null
    var shape: Shape? = null
    var layoutDirection: LayoutDirection? = null
    var size: androidx.compose.ui.geometry.Size = androidx.compose.ui.geometry.Size.Unspecified
    var density: Float = -1f
    var intensity: Float = -1f
    var fogIntensity: Float = -1f
    var minWidthPx: Float = -1f
    var itemSeed: Int = 0

    var eligible: Boolean = false
    var outline: Outline? = null
    var clip: Path? = null
    var snowPath: Path? = null
    var snowBrush: Brush? = null
    var cachedFrost: CachedCardFrost? = null
    var neonBrush: Brush? = null
    var rimBrush: Brush? = null
    var rimStroke: Stroke? = null
    var strokeW: Float = 0f
    var sparkles: List<CachedSparkle> = emptyList()
}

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
        val fogBase = (0.28f * fogIntensity).coerceIn(0f, 0.34f)

        fogPuffs = if (fogBase > 0.01f) {
            val count = 8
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
                        0.55f to color.copy(alpha = patchAlpha * 0.50f),
                        1f to Color.Transparent,
                        center = Offset(cx, cy),
                        radius = r
                    )
                )
            }
        } else emptyList()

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

        val scratchList = ArrayList<FrostSegment>(22)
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

        val speckList = ArrayList<FrostSpeck>(88)
        fun addSpeckCluster(origin: Offset, reach: Float, dirX: Float, dirY: Float, count: Int) {
            repeat(count) {
                val d = rng.nextFloat().let { it * it } * reach
                val px = (origin.x + dirX * d * (0.4f + rng.nextFloat() * 0.9f)).coerceIn(0f, width)
                val py = (origin.y + dirY * d * (0.3f + rng.nextFloat() * 0.85f)).coerceIn(0f, height)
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
        addSpeckCluster(tr, trRadius * 0.92f, -1f, 1f, 50)
        addSpeckCluster(bl, blRadius * 0.85f, 1f, -1f, 26)
        if (fogBase > 0.02f) {
            repeat(12) {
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
 * Lightweight, 0-saveLayer Mod SDK v3 surface decoration modifier:
 * - Cached non-wipeable crystalline corner rime + subtle frost mist
 * - Smooth unclipped snow caps on large cards & wide buttons
 * - Optional crisp 5-snowflake tap burst on button/card taps (0% overhead when idle!)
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
    val hasVisual = spec.topCapStyle != "none" || spec.cornerPattern != "none" || spec.buttonAgsl.isNotEmpty() || spec.tapBurst
    if (!hasVisual) return this

    val seedBase = if (spec.randomizePerSession) decorSessionSeed else 42_137
    val itemSeed = remember(decor.modId, seedBase) {
        Random(seedBase xor Random.nextInt()).nextInt(1, 999_999)
    }

    // Lightweight 5-snowflake burst on tap (zero saveLayer, stops loop automatically after 550ms!)
    val burstFlakes = remember(decor.modId, spec.tapBurst) { ArrayList<BurstFlake>(20) }
    var burstActive by remember(decor.modId, spec.tapBurst) { mutableStateOf(false) }
    val burstTickState = remember(decor.modId, spec.tapBurst) { mutableLongStateOf(0L) }
    // Clear stale burst particles whenever active mod changes or is removed
    LaunchedEffect(decor.modId, spec.tapBurst) {
        burstFlakes.clear()
        burstActive = false
    }
    if (spec.tapBurst) {
        LaunchedEffect(burstActive) {
            if (!burstActive) return@LaunchedEffect
            while (burstFlakes.isNotEmpty()) {
                val now = System.currentTimeMillis()
                burstFlakes.removeAll { now - it.createdAtMs > 560L }
                burstTickState.longValue = now
                if (burstFlakes.isEmpty()) break
                delay(24L)
            }
            burstActive = false
        }
    }

    val tapBurstMod = if (spec.tapBurst) {
        Modifier.pointerInput(decor.modId) {
            val dp = density
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val now = System.currentTimeMillis()
                repeat(5) { idx ->
                    val angle = Math.toRadians((idx * 72.0) + Random.nextDouble(-24.0, 24.0))
                    val speed = (36f + Random.nextFloat() * 36f) * dp
                    burstFlakes.add(
                        BurstFlake(
                            origin = down.position,
                            vx = cos(angle).toFloat() * speed,
                            vy = sin(angle).toFloat() * speed - 12f * dp,
                            sizePx = (2.6f + Random.nextFloat() * 2.0f) * dp,
                            createdAtMs = now
                        )
                    )
                }
                if (burstFlakes.size > 20) burstFlakes.subList(0, burstFlakes.size - 20).clear()
                burstTickState.longValue = now
                burstActive = true
            }
        }
    } else Modifier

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

    val capColor = decor.topCapColor
    val capAccent = decor.topCapAccent
    val cornerColor = decor.cornerColor
    val cache = remember { SurfaceDecorCacheHolder() }

    return this
        .then(buttonShaderMod)
        .then(tapBurstMod)
        .drawWithCache {
            val minW = minWidth.toPx()
            if (cache.modId != decor.modId ||
                cache.spec != spec ||
                cache.shape != shape ||
                cache.layoutDirection != layoutDirection ||
                cache.size != size ||
                cache.density != density ||
                cache.intensity != intensity ||
                cache.fogIntensity != fogIntensity ||
                cache.minWidthPx != minW ||
                cache.itemSeed != itemSeed
            ) {
                cache.modId = decor.modId
                cache.spec = spec
                cache.shape = shape
                cache.layoutDirection = layoutDirection
                cache.size = size
                cache.density = density
                cache.intensity = intensity
                cache.fogIntensity = fogIntensity
                cache.minWidthPx = minW
                cache.itemSeed = itemSeed

                val eligible = size.width >= minW && size.height >= 40.dp.toPx()
                cache.eligible = eligible
                if (eligible) {
                    val builtOutline = shape.createOutline(size, layoutDirection, this)
                    cache.outline = builtOutline
                    cache.clip = Path().apply { addOutline(builtOutline) }
                    val builtSnow = if (spec.topCapStyle == "snow") {
                        buildSnowCapPath(size.width, size.height, density, intensity, itemSeed)
                    } else null
                    cache.snowPath = builtSnow
                    cache.snowBrush = if (builtSnow != null) {
                        Brush.verticalGradient(
                            0f to capColor.copy(alpha = (0.95f * intensity).coerceAtMost(0.96f)),
                            0.72f to lerp(capColor, capAccent, 0.16f).copy(alpha = (0.88f * intensity).coerceAtMost(0.92f)),
                            1f to lerp(capColor, capAccent, 0.36f).copy(alpha = (0.58f * intensity).coerceAtMost(0.70f)),
                            startY = -8.dp.toPx(),
                            endY = 2.dp.toPx()
                        )
                    } else null
                    cache.cachedFrost = if (spec.cornerPattern == "frost") {
                        CachedCardFrost(size.width, size.height, density, intensity, fogIntensity, cornerColor, itemSeed)
                    } else null
                    cache.strokeW = 0.85.dp.toPx()
                    cache.neonBrush = if (spec.topCapStyle == "neon_bar") {
                        Brush.horizontalGradient(listOf(Color.Transparent, capColor, capAccent, Color.Transparent))
                    } else null
                    cache.rimBrush = if (spec.topCapStyle == "glow_rim") {
                        Brush.linearGradient(listOf(capColor.copy(alpha = 0.85f * intensity), capAccent.copy(alpha = 0.55f * intensity)))
                    } else null
                    cache.rimStroke = if (spec.topCapStyle == "glow_rim") Stroke(width = 1.6.dp.toPx()) else null
                    cache.sparkles = if (spec.cornerPattern == "sparkles") {
                        val rng = Random(itemSeed + 53)
                        List(6) {
                            val x = if (it % 2 == 0) rng.nextFloat() * size.width * 0.25f else size.width * (0.75f + rng.nextFloat() * 0.25f)
                            val y = rng.nextFloat() * size.height
                            val r = (2.2f + rng.nextFloat() * 2.5f).dp.toPx()
                            CachedSparkle(x, y, r)
                        }
                    } else emptyList()
                } else {
                    cache.outline = null
                    cache.clip = null
                    cache.snowPath = null
                    cache.snowBrush = null
                    cache.cachedFrost = null
                    cache.neonBrush = null
                    cache.rimBrush = null
                    cache.rimStroke = null
                    cache.sparkles = emptyList()
                }
            }

            if (!cache.eligible) {
                return@drawWithCache onDrawWithContent { drawContent() }
            }
            val outline = cache.outline!!
            val clip = cache.clip!!
            val snowPath = cache.snowPath
            val snowBrush = cache.snowBrush
            val cachedFrost = cache.cachedFrost
            val strokeW = cache.strokeW
            val neonBrush = cache.neonBrush
            val rimBrush = cache.rimBrush
            val rimStroke = cache.rimStroke
            val cachedSparkles = cache.sparkles
            val isSnowStyle = spec.topCapStyle == "snow" || spec.cornerPattern == "frost"

            onDrawWithContent {
                drawContent()

                // 1. Clipped non-wipeable frost & corner rime (zero saveLayer!)
                if (spec.cornerPattern != "none") {
                    clipPath(clip) {
                        when (spec.cornerPattern) {
                            "frost" -> if (cachedFrost != null) {
                                for (puff in cachedFrost.fogPuffs) {
                                    drawCircle(brush = puff.brush, radius = puff.radius, center = puff.center)
                                }
                                for (glow in cachedFrost.cornerGlows) {
                                    drawCircle(brush = glow.brush, radius = glow.radius, center = glow.center)
                                }
                                for (seg in cachedFrost.scratches) {
                                    drawLine(
                                        color = cornerColor.copy(alpha = seg.alphaScale.coerceAtMost(0.75f)),
                                        start = seg.start,
                                        end = seg.end,
                                        strokeWidth = strokeW * seg.widthScale,
                                        cap = StrokeCap.Round
                                    )
                                }
                                for (sp in cachedFrost.specks) {
                                    drawCircle(
                                        color = cornerColor.copy(alpha = sp.alpha.coerceAtMost(0.85f)),
                                        radius = sp.radius,
                                        center = sp.pos
                                    )
                                }
                            }
                            "cyber_brackets" -> drawCyberBrackets(intensity, cornerColor)
                            "sparkles" -> drawCachedSparkles(cachedSparkles, intensity, cornerColor)
                        }
                    }
                }

                // 2. Top cap (drawn OUTSIDE clip)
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
                    "glow_rim" -> if (rimBrush != null && rimStroke != null) {
                        drawOutline(outline, rimBrush, style = rimStroke)
                    }
                }

                // 3. Style-aware tap-burst particles (snowflakes ONLY for snow/frost mods; neon cyber sparks for gaming/neon mods!)
                if (spec.tapBurst && burstFlakes.isNotEmpty()) {
                    val now = burstTickState.longValue
                    for (i in burstFlakes.indices) {
                        val f = burstFlakes[i]
                        val p = ((now - f.createdAtMs).coerceAtLeast(0L) / 560f).coerceIn(0f, 1f)
                        val ease = 1f - (1f - p) * (1f - p)
                        val alpha = (1f - p) * 0.92f
                        val cx = f.origin.x + f.vx * ease
                        val cy = f.origin.y + f.vy * ease + (if (isSnowStyle) 18f else 6f) * p * p
                        val r = f.sizePx * (1f - 0.3f * p)
                        if (isSnowStyle) {
                            val c = Color.White.copy(alpha = alpha)
                            drawLine(c, Offset(cx - r, cy), Offset(cx + r, cy), 1.1.dp.toPx(), StrokeCap.Round)
                            drawLine(c, Offset(cx, cy - r), Offset(cx, cy + r), 1.1.dp.toPx(), StrokeCap.Round)
                            val d = r * 0.7f
                            drawLine(c, Offset(cx - d, cy - d), Offset(cx + d, cy + d), 0.9.dp.toPx(), StrokeCap.Round)
                            drawLine(c, Offset(cx - d, cy + d), Offset(cx + d, cy - d), 0.9.dp.toPx(), StrokeCap.Round)
                        } else {
                            // Crisp neon cyber pixel-spark / energy shard in mod's own capColor / capAccent
                            val sparkColor = if ((f.createdAtMs.toInt() + r.toInt()) % 2 == 0) capColor else capAccent
                            drawCircle(sparkColor.copy(alpha = alpha * 0.35f), r * 1.45f, Offset(cx, cy))
                            drawLine(
                                sparkColor.copy(alpha = alpha),
                                Offset(cx - f.vx * 0.04f, cy - f.vy * 0.04f),
                                Offset(cx + f.vx * 0.04f, cy + f.vy * 0.04f),
                                strokeWidth = 2.dp.toPx(),
                                cap = StrokeCap.Square
                            )
                        }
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

private fun DrawScope.drawCachedSparkles(sparkles: List<CachedSparkle>, intensity: Float, color: Color) {
    val c = color.copy(alpha = 0.75f * intensity)
    val sw = 1.dp.toPx()
    for (i in sparkles.indices) {
        val sp = sparkles[i]
        drawLine(c, Offset(sp.x - sp.r, sp.y), Offset(sp.x + sp.r, sp.y), sw, StrokeCap.Round)
        drawLine(c, Offset(sp.x, sp.y - sp.r), Offset(sp.x, sp.y + sp.r), sw, StrokeCap.Round)
    }
}

/**
 * Cozy winter aurora backdrop when user has no wallpaper (can be toggled off in mod settings),
 * or a subtle festive ambient aurora vibe when a wallpaper is already set.
 */
@Composable
internal fun ModBackdropOverlay(
    decor: ActiveModDecor? = LocalModDecor.current,
    hasWallpaper: Boolean = false
) {
    if (decor == null || !decor.backdropEnabled || decor.spec.backdropStyle == "none") return
    val style = decor.spec.backdropStyle
    val intensity = decor.intensity.coerceAtLeast(0.45f)

    Spacer(
        Modifier.fillMaxSize().drawWithCache {
            val w = size.width
            val h = size.height
            val rng = Random(decorSessionSeed + 777)

            val nightSky = if (!hasWallpaper && style == "winter_aurora") {
                Brush.verticalGradient(
                    0f to Color(0xFF061124),
                    0.45f to Color(0xFF0C203C),
                    0.82f to Color(0xFF0A1B30),
                    1f to Color(0xFF050D1A)
                )
            } else null

            val aurora1 = Brush.radialGradient(
                0f to Color(0xFF38BDF8).copy(alpha = (if (hasWallpaper) 0.10f else 0.24f) * intensity),
                0.55f to Color(0xFF2DD4BF).copy(alpha = (if (hasWallpaper) 0.05f else 0.12f) * intensity),
                1f to Color.Transparent,
                center = Offset(w * 0.78f, h * 0.16f),
                radius = w * 0.85f
            )
            val aurora2 = Brush.radialGradient(
                0f to Color(0xFF818CF8).copy(alpha = (if (hasWallpaper) 0.08f else 0.20f) * intensity),
                0.6f to Color(0xFF38BDF8).copy(alpha = (if (hasWallpaper) 0.03f else 0.08f) * intensity),
                1f to Color.Transparent,
                center = Offset(w * 0.18f, h * 0.62f),
                radius = w * 0.78f
            )
            val stars = if (style == "winter_aurora") {
                List(if (hasWallpaper) 18 else 42) {
                    FrostSpeck(
                        pos = Offset(rng.nextFloat() * w, rng.nextFloat() * h * 0.75f),
                        radius = (0.7f + rng.nextFloat() * 1.4f) * density,
                        alpha = (if (hasWallpaper) 0.22f else 0.45f) * (0.4f + rng.nextFloat() * 0.6f)
                    )
                }
            } else emptyList()

            onDrawBehind {
                if (nightSky != null) drawRect(nightSky)
                drawRect(aurora1)
                drawRect(aurora2)
                for (st in stars) {
                    drawCircle(Color.White.copy(alpha = st.alpha), st.radius, st.pos)
                }
            }
        }
    )
}

/**
 * Cached, zero-allocation non-interactive Mod SDK v3 screen border + festive hanging garland overlay.
 */
@Composable
internal fun ModScreenDecorOverlay(decor: ActiveModDecor? = LocalModDecor.current) {
    if (decor == null || decor.intensity <= 0.01f) return
    val spec = decor.spec
    if (spec.screenBorderPattern == "none" && spec.topLightsHex.isEmpty() && !spec.garland) return
    val intensity = decor.intensity
    val seedBase = if (spec.randomizePerSession) decorSessionSeed else 42_137
    val borderColor = decor.screenBorderColor
    val lights = decor.topLights

    // Pause/disable garland twinkle when fluid effects are disabled or FOCUS_MODE is active.
    // Keep State<Float>? and read .value strictly in onDrawBehind so drawWithCache NEVER invalidates per frame!
    val focusMode = LocalUiCustomization.current[UiOption.FOCUS_MODE] == 1
    val twinkleEnabled = spec.garland && reMeshMotionEnabled() && LocalFluidEffectsAllowed.current && !focusMode
    val twinkleState: State<Float>? = if (twinkleEnabled) {
        val transition = rememberInfiniteTransition(label = "modGarland")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 6.2831855f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "garlandPhase"
        )
    } else null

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

            // Pre-cache vignette brushes (zero per-frame allocations)
            val vignetteEdge = 36.dp.toPx()
            val vignetteTopBrush = if (spec.screenBorderPattern == "vignette_glow") {
                Brush.verticalGradient(listOf(borderColor.copy(alpha = 0.22f * intensity), Color.Transparent), 0f, vignetteEdge)
            } else null
            val vignetteBottomBrush = if (spec.screenBorderPattern == "vignette_glow") {
                Brush.verticalGradient(listOf(Color.Transparent, borderColor.copy(alpha = 0.22f * intensity)), h - vignetteEdge, h)
            } else null

            // Pre-build festive hanging garland catenary wire, bulb positions, and unit-alpha radial glow brushes
            val garlandTopY = 30.dp.toPx()
            val garlandSag = 18.dp.toPx()
            val glowR = 14.dp.toPx()
            val bulbR = 3.2.dp.toPx()
            val wireStroke = if (spec.garland) Stroke(width = 1.2.dp.toPx()) else null
            val wireColor = Color(0xFF94A3B8).copy(alpha = 0.45f * intensity)
            val garlandPath = if (spec.garland) {
                Path().apply {
                    moveTo(0f, garlandTopY)
                    quadraticBezierTo(w * 0.25f, garlandTopY + garlandSag, w * 0.5f, garlandTopY + garlandSag * 0.35f)
                    quadraticBezierTo(w * 0.75f, garlandTopY + garlandSag, w, garlandTopY)
                }
            } else null
            val garlandBulbs = if (spec.garland) {
                List(9) { i ->
                    val u = (i + 0.5f) / 9f
                    val bx = w * u
                    val localU = if (u < 0.5f) u * 2f else (u - 0.5f) * 2f
                    val sag = sin(localU * Math.PI).toFloat() * garlandSag * 0.68f + garlandSag * 0.16f
                    val pos = Offset(bx, garlandTopY + sag + 4.dp.toPx())
                    val c = lights[i % lights.size]
                    GarlandBulb(
                        pos = pos,
                        highlightPos = Offset(pos.x - 1f, pos.y - 1f),
                        color = c,
                        glowBrush = Brush.radialGradient(
                            0f to c,
                            1f to Color.Transparent,
                            center = pos,
                            radius = glowR
                        )
                    )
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
                        if (vignetteTopBrush != null && vignetteBottomBrush != null) {
                            drawRect(vignetteTopBrush, size = androidx.compose.ui.geometry.Size(w, vignetteEdge))
                            drawRect(vignetteBottomBrush, topLeft = Offset(0f, h - vignetteEdge), size = androidx.compose.ui.geometry.Size(w, vignetteEdge))
                        }
                    }
                }

                // Hanging festive garland with softly twinkling glowing bulbs (zero per-frame allocations)
                if (spec.garland && garlandPath != null && wireStroke != null) {
                    val phase = twinkleState?.value ?: 0f
                    drawPath(garlandPath, color = wireColor, style = wireStroke)
                    for (idx in garlandBulbs.indices) {
                        val b = garlandBulbs[idx]
                        val wave = 0.55f + 0.45f * sin(phase + idx * 0.9f)
                        drawCircle(
                            brush = b.glowBrush,
                            radius = glowR,
                            center = b.pos,
                            alpha = (0.42f * wave * intensity).coerceIn(0f, 1f)
                        )
                        drawCircle(
                            color = b.color,
                            radius = bulbR,
                            center = b.pos,
                            alpha = ((0.72f + 0.28f * wave) * intensity).coerceIn(0f, 1f)
                        )
                        drawCircle(
                            color = Color.White,
                            radius = bulbR * 0.45f,
                            center = b.highlightPos,
                            alpha = (0.75f * wave * intensity).coerceIn(0f, 1f)
                        )
                    }
                }
            }
        }
    )
}
