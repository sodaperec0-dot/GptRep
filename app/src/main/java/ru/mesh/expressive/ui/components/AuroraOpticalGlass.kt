package ru.mesh.expressive.ui.components

import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.ui.theme.LocalMeshGlass
import ru.mesh.expressive.ui.theme.LocalUiCustomization
import ru.mesh.expressive.ui.theme.UiOption
import kotlin.math.ceil
import kotlin.math.roundToInt

internal enum class GlassMaterial(
    val label: String,
    val bend: Float,
    val bevel: Float,
    val diffusion: Float,
    val dispersion: Float,
    val reflection: Float,
    val depth: Float
) {
    ADAPTIVE("Adaptive", 7f, 16f, 1f, 0.6f, .55f, .65f),
    CRYSTAL("Crystal", 12f, 18f, .5f, .9f, .72f, .42f),
    FROSTED("Frosted", 4f, 23f, 1.6f, .2f, .45f, .55f),
    DEEP("Deep Glass", 9f, 20f, .9f, .5f, .48f, .98f),
    PEARL("Pearl Glass", 5f, 22f, 1.25f, .65f, .76f, .30f),
    PRISM("Aurora Prism", 13f, 24f, .78f, 2f, .92f, .68f),
    CUSTOM("Custom Glass", 10f, 22f, .8f, 1.2f, .72f, .70f)
}

@Stable
internal class AuroraBackdrop internal constructor(internal val node: BackdropNode) {
    var position by mutableStateOf(Offset.Unspecified)
        internal set
    var root by mutableStateOf<LayoutCoordinates?>(null, referentialEqualityPolicy())
        internal set
}

internal val LocalAuroraContentBackdrop = staticCompositionLocalOf<AuroraBackdrop?> { null }
internal val LocalFloatingDockClearance = compositionLocalOf { 0.dp }
internal val LocalAuroraBackdrop = staticCompositionLocalOf<AuroraBackdrop?> { null }
/** Returns true while HorizontalPager is actively sliding between tabs so glass lenses reuse their cached GPU RenderNode. */
internal val LocalGlassMotionFreeze = staticCompositionLocalOf<() -> Boolean> { { false } }

@Composable
internal fun rememberAuroraBackdrop(enabled: Boolean): AuroraBackdrop? {
    if (!enabled || Build.VERSION.SDK_INT < 31) return null
    val backdrop = remember { AuroraBackdrop(BackdropNode()) }
    DisposableEffect(backdrop) {
        onDispose { backdrop.node.release() }
    }
    return backdrop
}

internal fun Modifier.auroraBackdropSource(
    source: AuroraBackdrop?,
    freezeWhile: (() -> Boolean)? = null
): Modifier {
    if (source == null) return this
    return onGloballyPositioned {
        if (source.root == null) source.root = it.findRootCoordinates()
        source.position = it.positionInRoot()
    }.drawWithCache {
        onDrawWithContent {
            val canvas = drawContext.canvas
            val frozen = freezeWhile?.invoke() == true
            if (!frozen && canvas.nativeCanvas.isHardwareAccelerated && size.width >= 1 && size.height >= 1) {
                val recording = source.node.begin(size.width.roundToInt(), size.height.roundToInt())
                try {
                    drawContext.canvas = Canvas(recording)
                    drawContent()
                } finally {
                    drawContext.canvas = canvas
                    source.node.end()
                }
                source.node.draw(canvas.nativeCanvas)
            } else {
                drawContent()
            }
        }
    }
}

@RequiresApi(31)
internal class BackdropNode {
    private val layer = RenderNode("ReMesh backdrop").apply {
        // Retain a common GPU layer instead of replaying the wallpaper for each visible lens.
        setUseCompositingLayer(true, null)
    }

    fun begin(width: Int, height: Int): android.graphics.Canvas {
        layer.setPosition(0, 0, width, height)
        return layer.beginRecording()
    }

    fun end() = layer.endRecording()
    fun release() = layer.discardDisplayList()

    fun draw(canvas: android.graphics.Canvas) {
        if (layer.hasDisplayList()) canvas.drawRenderNode(layer)
    }
}

@Composable
internal fun Modifier.auroraGlass(
    shape: Shape,
    enabled: Boolean = LocalMeshGlass.current,
    rim: Boolean = true,
    raised: Boolean = false,
    sampleBackdrop: Boolean = true
): Modifier {
    val spec = LocalUiCustomization.current
    if (!enabled || spec[UiOption.HIGH_CONTRAST] == 1) return this

    val material = GlassMaterial.entries[spec[UiOption.GLASS_MATERIAL]]
    val custom = material == GlassMaterial.CUSTOM
    val bend = if (custom) spec[UiOption.GLASS_BEND] * 5f else material.bend
    val quality = spec[UiOption.GLASS_QUALITY]
    val samplingScale = glassSamplingScale(quality)
    val source = LocalAuroraBackdrop.current.takeIf { sampleBackdrop && quality != 1 }
    val contentSource = LocalAuroraContentBackdrop.current.takeIf { quality != 1 }
    val freezeBackdrop = LocalGlassMotionFreeze.current
    val dark = MaterialTheme.colorScheme.background.luminance() < .4f
    val accent = MaterialTheme.colorScheme.primary
    val light = if (raised) LocalAuroraLight.current else null
    val contrast = if (spec[UiOption.GLASS_AUTO_CONTRAST] == 1) 0f else if (dark) -1f else 1f
    var position by remember { mutableStateOf(Offset.Unspecified) }
    var root by remember { mutableStateOf<LayoutCoordinates?>(null, referentialEqualityPolicy()) }
    val positioned = if (source == null) this else onGloballyPositioned {
        if (root == null) root = it.findRootCoordinates()
        position = it.positionInRoot()
    }
    return positioned.drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val mask = Path().apply { addOutline(outline) }
        val rounded = (outline as? Outline.Rounded)?.roundRect
        val radii = if (rounded == null) FloatArray(4) else floatArrayOf(
            rounded.topLeftCornerRadius.x, rounded.topRightCornerRadius.x,
            rounded.bottomRightCornerRadius.x, rounded.bottomLeftCornerRadius.x
        )
        val blur = spec.glassBlur.dp.toPx() * material.diffusion * .62f
        val dispersionScale = glassDispersionScale(quality, material == GlassMaterial.PRISM)
        val dispersion = material.dispersion.dp.toPx() * dispersionScale
        val profile = glassProfile(size.minDimension, bend.dp.toPx(), material.bevel.dp.toPx(), dispersion)
        val optics = if (source != null && Build.VERSION.SDK_INT >= 31 && size.minDimension >= 1f) {
            GlassOptics(
                size.width.roundToInt(), size.height.roundToInt(), radii, blur,
                profile.bend, profile.bevel, profile.dispersion, contrast, dark, samplingScale
            )
        } else null
        val edge = if (rim && size.minDimension > 0f) {
            GlassEdge(size, density, material, dark, accent, raised, simple = quality == 1, outline = outline)
        } else null
        onDrawWithContent {
            val canvas = drawContext.canvas.nativeCanvas
            if (source != null && optics != null && Build.VERSION.SDK_INT >= 31 &&
                canvas.isHardwareAccelerated && root === source.root && position != Offset.Unspecified &&
                source.position != Offset.Unspecified
            ) {
                val extra = contentSource?.takeIf { it.root === root && it.position != Offset.Unspecified }
                val extraOffset = extra?.let { it.position - position } ?: Offset.Unspecified
                clipPath(mask) {
                    optics.draw(
                        canvas, source.node, source.position - position,
                        extra?.node, extraOffset, frozen = freezeBackdrop()
                    )
                }
            }
            drawContent()
            if (edge != null) clipPath(mask) { edge.draw(this, outline, light?.value) }
        }
    }
}

@RequiresApi(31)
private class GlassOptics(
    width: Int, height: Int, radii: FloatArray, blur: Float, bend: Float, bevel: Float, dispersion: Float,
    contrast: Float, dark: Boolean, private val scale: Float
) {
    private val margin = ceil((2 * blur + bend + dispersion + 2) * scale).toInt()
    private val sampleWidth = ceil(width * scale).toInt()
    private val sampleHeight = ceil(height * scale).toInt()
    private val sampling = RenderNode("ReMesh glass").apply {
        setPosition(-margin, -margin, sampleWidth + margin, sampleHeight + margin)
        val blurRadius = blur * scale
        val diffusion = if (blurRadius >= .6f) RenderEffect.createBlurEffect(blurRadius, blurRadius, Shader.TileMode.CLAMP) else null
        val refraction = if (Build.VERSION.SDK_INT >= 33) {
            try {
                glassRefraction(sampleWidth, sampleHeight, margin, FloatArray(4) { radii[it] * scale },
                    bend * scale, bevel * scale, dispersion * scale, contrast, if (dark) 1f else 0f)
            } catch (_: IllegalArgumentException) {
                null
            }
        } else null
        val effect = when {
            diffusion != null && refraction != null -> RenderEffect.createChainEffect(refraction, diffusion)
            else -> refraction ?: diffusion
        }
        setRenderEffect(effect)
    }
    private var recordedOffset = Offset.Unspecified
    private var recordedContentOffset = Offset.Unspecified
    private var recordedContent: BackdropNode? = null

    fun draw(
        canvas: android.graphics.Canvas, backdrop: BackdropNode, offset: Offset,
        content: BackdropNode?, contentOffset: Offset, frozen: Boolean = false
    ) {
        val hasCache = sampling.hasDisplayList()
        val needsRecord = !hasCache || (!frozen && (
            recordedOffset != offset || recordedContent !== content || recordedContentOffset != contentOffset
        ))
        if (needsRecord) {
            val target = sampling.beginRecording()
            try {
                target.translate(margin.toFloat(), margin.toFloat())
                target.scale(scale, scale)
                target.save()
                target.translate(offset.x, offset.y)
                backdrop.draw(target)
                target.restore()
                if (content != null) {
                    target.translate(contentOffset.x, contentOffset.y)
                    content.draw(target)
                }
            } finally {
                sampling.endRecording()
            }
            recordedOffset = offset
            recordedContentOffset = contentOffset
            recordedContent = content
        }
        val restore = canvas.save()
        try {
            canvas.scale(1f / scale, 1f / scale)
            canvas.drawRenderNode(sampling)
        } finally {
            canvas.restoreToCount(restore)
        }
    }
}

@RequiresApi(33)
private object GlassRefractionShader {
    private var shader: RuntimeShader? = null
    private var failed = false

    private const val SOURCE = """
        uniform shader backdrop;
        uniform float2 halfExtent;
        uniform float margin;
        uniform float4 radii;
        uniform float bend;
        uniform float bevel;
        uniform float dispersion;
        uniform float contrast;
        uniform float isDark;

        half4 main(float2 p) {
            float2 centered = p - halfExtent - margin;
            float radius = centered.y < 0.0
                ? (centered.x < 0.0 ? radii.x : radii.y)
                : (centered.x < 0.0 ? radii.w : radii.z);
            float corner = min(radius, min(halfExtent.x, halfExtent.y));
            float2 q = abs(centered) - halfExtent + corner;
            float distance = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - corner;
            // A convex shoulder with a flat centre. Fade before adjacent corner normals meet.
            float shoulder = corner > 0.0 ? min(bevel, corner) : bevel;
            float edge = clamp(1.0 + distance / max(shoulder, 0.001), 0.0, 1.0);
            float2 face = q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0);
            float2 rounded = max(q, 0.0);
            float2 normal = sign(centered) * (length(rounded) > 0.001 ? normalize(rounded) : face);
            float slope = edge * edge;
            float rimCurve = slope * (3.0 - 2.0 * edge);
            float lip = slope * slope;
            float2 bent = p - normal * (slope * min(bend, shoulder));
            half4 color = backdrop.eval(bent);
            if (dispersion > 0.0 && slope > 0.14) {
                float prismWeight = edge * (0.45 + 0.55 * edge);
                float2 spread = normal * (prismWeight * dispersion);
                color.r = min(backdrop.eval(bent + spread).r, color.a);
                color.b = min(backdrop.eval(bent - spread).b, color.a);
                // Delicate caustic band along the steepest curved shoulder.
                float shoulderBand = smoothstep(0.38, 0.88, edge) * (1.0 - smoothstep(0.88, 1.0, edge));
                float causticAngle = 0.5 + 0.5 * dot(normal, float2(-0.5407, -0.8412));
                color.rgb += float3(0.03, 0.075, 0.095) * color.a * shoulderBand * causticAngle * min(dispersion * 0.45, 0.85);
            }
            float keyLight = dot(normal, float2(-0.5407, -0.8412));
            float bounceLight = dot(normal, float2(0.5588, 0.8293));
            float3 rgb = color.rgb;
            float luma = dot(rgb, float3(0.2126, 0.7152, 0.0722));
            // Top-left specular catch + thin lip glint.
            float specularLift = mix(0.24, 0.19, isDark) + mix(0.16, 0.28, isDark) * (1.0 - luma);
            rgb += (color.a - rgb) * (rimCurve * 0.55 + lip * 0.45) * max(keyLight, 0.0) * specularLift;
            // Internal exit reflection along the opposing lower bevel.
            rgb += (color.a - rgb) * lip * max(bounceLight, 0.0) * mix(0.12, 0.15, isDark);
            // Volumetric depth trough just inside the outer bevel for physical separation.
            float innerDepth = smoothstep(0.08, 0.44, edge) * (1.0 - smoothstep(0.50, 0.90, edge));
            rgb *= 1.0 - innerDepth * mix(0.045, 0.11, isDark);
            rgb *= 1.0 - lip * max(-keyLight, 0.0) * mix(0.14, 0.30, isDark);
            if (contrast > 0.0) {
                rgb = mix(rgb, float3(color.a), .42 * (1.0 - smoothstep(.16, .64, luma)));
            } else if (contrast < 0.0) {
                rgb *= 1.0 - .41 * smoothstep(.29, .86, luma);
            }
            return half4(clamp(rgb, 0.0, color.a), color.a);
        }
    """

    fun create(
        width: Int, height: Int, margin: Int, radii: FloatArray, bend: Float, bevel: Float, dispersion: Float,
        contrast: Float, isDark: Float
    ): RenderEffect? {
        if (failed) return null
        val runtime = shader ?: try {
            RuntimeShader(SOURCE).also { shader = it }
        } catch (_: Throwable) {
            failed = true
            return null
        }
        return try {
            runtime.setFloatUniform("halfExtent", width * .5f, height * .5f)
            runtime.setFloatUniform("margin", margin.toFloat())
            runtime.setFloatUniform("radii", radii[0], radii[1], radii[2], radii[3])
            runtime.setFloatUniform("contrast", contrast)
            runtime.setFloatUniform("bend", bend)
            runtime.setFloatUniform("bevel", bevel)
            runtime.setFloatUniform("dispersion", dispersion)
            runtime.setFloatUniform("isDark", isDark)
            RenderEffect.createRuntimeShaderEffect(runtime, "backdrop")
        } catch (_: Throwable) {
            failed = true
            null
        }
    }
}

@RequiresApi(33)
private fun glassRefraction(
    width: Int, height: Int, margin: Int, radii: FloatArray, bend: Float, bevel: Float, dispersion: Float,
    contrast: Float, isDark: Float
): RenderEffect? = GlassRefractionShader.create(width, height, margin, radii, bend, bevel, dispersion, contrast, isDark)


/**
 * Water-drop refraction for reactive glass on API 33+. One shader instance is shared by every element:
 * a RenderEffect snapshots the uniforms when created, and all of this happens on the UI thread.
 */
@RequiresApi(33)
internal object WaterRefraction {
    private var shader: RuntimeShader? = null
    private var failed = false

    private const val SOURCE = """
        uniform shader content;
        uniform float2 center;
        uniform float3 radii;
        uniform float3 amps;
        uniform float3 widths;
        uniform float2 dimple;

        // Derivative of a gaussian: the slope of one travelling crest. Positive inside, negative outside.
        float crest(float dist, float radius, float amp, float width) {
            if (amp <= 0.0) return 0.0;
            float x = (dist - radius) / max(width, 1.0);
            return -2.0 * x * exp(-x * x) * amp;
        }

        half4 main(float2 p) {
            float2 d = p - center;
            float dist = length(d);
            float2 dir = dist > 0.5 ? d / dist : float2(0.0, 0.0);
            float shift = crest(dist, radii.x, amps.x, widths.x)
                + crest(dist, radii.y, amps.y, widths.y)
                + crest(dist, radii.z, amps.z, widths.z);
            if (dimple.x > 0.5) {
                float k = clamp(1.0 - dist / dimple.x, 0.0, 1.0);
                // A shallow concave lens: pixels near the finger are pulled outward (minified).
                shift += k * k * (3.0 - 2.0 * k) * dimple.y * (dist / dimple.x);
            }
            float2 samplePos = p - dir * shift;
            half4 col = content.eval(samplePos);
            float slopeMag = abs(shift);
            if (slopeMag > 0.25) {
                float lightCatch = max(dot(dir * sign(shift), float2(-0.5407, -0.8412)), 0.0);
                col.rgb += (col.a - col.rgb) * min(slopeMag * 0.028, 0.12) * (0.35 + 0.65 * lightCatch);
            }
            return col;
        }
    """

    fun effect(
        cx: Float, cy: Float,
        r0: Float, r1: Float, r2: Float,
        a0: Float, a1: Float, a2: Float,
        w0: Float, w1: Float, w2: Float,
        dimpleRadius: Float, dimpleDepth: Float
    ): androidx.compose.ui.graphics.RenderEffect? {
        if (failed) return null
        val runtime = shader ?: try {
            RuntimeShader(SOURCE).also { shader = it }
        } catch (_: Throwable) {
            failed = true
            return null
        }
        return try {
            runtime.setFloatUniform("center", cx, cy)
            runtime.setFloatUniform("radii", r0, r1, r2)
            runtime.setFloatUniform("amps", a0, a1, a2)
            runtime.setFloatUniform("widths", w0, w1, w2)
            runtime.setFloatUniform("dimple", dimpleRadius, dimpleDepth)
            RenderEffect.createRuntimeShaderEffect(runtime, "content").asComposeRenderEffect()
        } catch (_: Throwable) {
            failed = true
            null
        }
    }
}
