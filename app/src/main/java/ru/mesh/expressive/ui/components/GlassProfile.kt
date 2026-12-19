package ru.mesh.expressive.ui.components

import ru.mesh.expressive.shared.MotionTuning
import ru.mesh.expressive.ui.theme.UiCustomization
import ru.mesh.expressive.ui.theme.UiOption
import ru.mesh.expressive.ui.theme.allowsGlassEffects
import kotlin.math.abs

/** In pixels, before downsampling. Leave the middle flat even on a very short control. */
internal data class GlassProfile(val bend: Float, val bevel: Float, val dispersion: Float)

internal fun glassProfile(shortSide: Float, bend: Float, bevel: Float, dispersion: Float): GlassProfile {
    val edge = minOf(shortSide * .45f, bevel)
    val displacement = minOf(edge * .85f, bend)
    return GlassProfile(displacement, edge, minOf(dispersion, displacement, edge - displacement))
}

internal fun glassSamplingScale(quality: Int): Float = when (quality) {
    4 -> 1f
    3 -> .60f
    0 -> .46f
    2 -> .40f
    else -> .34f
}

internal fun glassDispersionScale(quality: Int, isPrism: Boolean): Float = when (quality) {
    4 -> 1f
    3 -> if (isPrism) 1f else .65f
    0 -> if (isPrism) .75f else .40f
    else -> 0f
}

internal fun causticShoulderPhase(phase: Float?): Float =
    if (phase != null && phase.isFinite()) phase.coerceIn(0f, 1f) else .28f

internal fun insetCornerRadius(radius: Float, inset: Float): Float =
    if (!radius.isFinite() || !inset.isFinite()) 0f else (radius - inset).coerceAtLeast(0f)

internal fun clampSlotPosition(position: Float, count: Int): Float {
    if (count <= 1 || !position.isFinite()) return 0f
    return position.coerceIn(0f, (count - 1).toFloat())
}

/** Normalized optical ripple sample driving the caustic wave and specular rim pulse. */
internal data class RippleSample(
    val radiusFraction: Float,
    val ringAlpha: Float,
    val coreAlpha: Float,
    val rimAlpha: Float
)

internal fun rippleSample(expansion: Float, intensity: Float, strength: Float): RippleSample {
    val p = if (expansion.isFinite()) expansion.coerceIn(0f, 1f) else 0f
    val rawIntensity = if (intensity.isFinite()) intensity.coerceIn(0f, 1f) else 0f
    val power = if (strength.isFinite()) strength.coerceIn(0f, 1.35f) else 0f
    val energy = (rawIntensity * power).coerceIn(0f, 1f)
    if (energy <= .001f) return RippleSample(.10f, 0f, 0f, 0f)
    val inv = 1f - p
    val wave = 1f - inv * inv * inv
    val radiusFraction = .10f + wave * 1.08f
    val crest = (.48f + .52f * (1f - abs(p - .32f) / .68f)).coerceIn(0f, 1f)
    val ringAlpha = (energy * (1f - p * .58f) * crest).coerceIn(0f, 1f)
    val coreAlpha = (energy * (1f - p * .82f)).coerceIn(0f, 1f)
    val rimAlpha = (energy * (.45f + .55f * wave)).coerceIn(0f, 1f)
    return RippleSample(radiusFraction, ringAlpha, coreAlpha, rimAlpha)
}

/** Concentric crests emitted from one touch, like a drop on still water. */
internal const val WATER_CRESTS = 3

/** Each crest leaves the touch point slightly later than the previous one. */
internal fun crestProgress(index: Int, time: Float): Float {
    val t = if (time.isFinite()) time.coerceIn(0f, 1f) else 0f
    val delay = index.coerceIn(0, WATER_CRESTS - 1) * .15f
    return ((t - delay) / (1f - delay)).coerceIn(0f, 1f)
}

/** Viscous ease-out travel. Later crests carry less energy and travel a shorter distance. */
internal fun crestRadius(index: Int, time: Float): Float {
    val q = crestProgress(index, time)
    val inv = 1f - q
    val travel = 1f - inv * inv * inv
    return .04f + travel * (1f - index.coerceIn(0, WATER_CRESTS - 1) * .11f)
}

/** Soft attack, long exponential-looking decay, damped amplitude for the trailing crests. */
internal fun crestAlpha(index: Int, time: Float, energy: Float): Float {
    val q = crestProgress(index, time)
    if (q <= 0f || q >= 1f) return 0f
    val e = if (energy.isFinite()) energy.coerceIn(0f, 1.35f) else 0f
    if (e <= .001f) return 0f
    val rise = (q / .14f).coerceAtMost(1f)
    val attack = rise * rise * (3f - 2f * rise)
    val inv = 1f - q
    val decay = inv * inv * (.35f + .65f * inv)
    val amplitude = when (index) { 0 -> 1f; 1 -> .62f; else -> .36f }
    return (e * attack * decay * amplitude).coerceIn(0f, 1f)
}

/** A held finger presses a shallow dimple into the glass; negative values describe the rebound bulge. */
internal fun dimpleRadius(hold: Float, minDimension: Float, density: Float): Float {
    val h = if (hold.isFinite()) kotlin.math.abs(hold).coerceIn(0f, 1.2f) else 0f
    val base = minOf(44f * density, (minDimension * .42f).coerceAtLeast(18f * density))
    return base * (.55f + .45f * h.coerceAtMost(1f))
}

/** Delicate refraction strength in dp for each glass quality. Only High/Ultra/Auto refract; Battery Saver and Balanced stay pure Canvas. */
internal fun waterRefractionDp(quality: Int): Float = when (quality) {
    4 -> 2.4f
    3 -> 1.9f
    0 -> 1.3f
    else -> 0f
}

/**
 * Depth transform for a HorizontalPager page.
 * Parallax peaks mid-swipe and returns strictly to 0 at rest (0 and +/-1) so adjacent pages never bleed past edges.
 * Alpha stays at 1f to avoid full-screen FBO offscreen compositing during swipes.
 */
internal data class PagerDepthTransform(
    val scale: Float,
    val alpha: Float,
    val parallaxFraction: Float
)

internal fun pagerDepthTransform(
    pageOffset: Float,
    depthFactor: Float,
    highContrast: Boolean
): PagerDepthTransform {
    val offset = if (pageOffset.isFinite()) pageOffset.coerceIn(-1f, 1f) else 0f
    val depth = if (depthFactor.isFinite()) depthFactor.coerceIn(0f, 1.5f) else 0f
    val distance = abs(offset)
    val envelope = (1f - distance).coerceIn(0f, 1f)
    val bell = 4f * distance * envelope
    val scale = (1f - (if (highContrast) .015f else .032f) * bell * depth).coerceIn(.955f, 1f)
    val parallax = offset * envelope * .10f * depth
    return PagerDepthTransform(scale, 1f, parallax)
}

/** Vertical rolling direction for an odometer digit: 1 rolls up (increment), -1 rolls down (decrement), 0 static. */
internal fun odometerDirection(oldChar: Char, newChar: Char, descendingHint: Boolean = false): Int {
    if (oldChar == newChar) return 0
    if (oldChar.isDigit() && newChar.isDigit()) {
        if (oldChar == '9' && newChar == '0' && !descendingHint) return 1
        if (oldChar == '0' && newChar == '9' && descendingHint) return -1
        return if (newChar > oldChar) 1 else -1
    }
    return if (descendingHint) -1 else 1
}

/** Spring parameters for tactile press-and-release physics. */
internal data class PressPhysics(
    val dampingRatio: Float,
    val stiffness: Float,
    val pressDipFraction: Float
)

internal fun pressPhysics(tuning: MotionTuning, pressing: Boolean): PressPhysics {
    val safe = tuning.sanitized()
    val speedFactor = safe.speed / 100f
    val speedSq = speedFactor * speedFactor
    val depthFactor = (safe.depth / 25f).coerceIn(0f, 2f)
    return if (pressing) {
        PressPhysics(
            dampingRatio = .88f,
            stiffness = (920f * speedSq).coerceIn(180f, 2400f),
            pressDipFraction = (.65f * depthFactor).coerceIn(0f, 1.4f)
        )
    } else {
        PressPhysics(
            dampingRatio = (0.94f - safe.spring * .0042f).coerceIn(.52f, .94f),
            stiffness = (540f * speedSq).coerceIn(120f, 1500f),
            pressDipFraction = 0f
        )
    }
}

internal val UiCustomization.movingGlass: Boolean
    get() = allowsGlassEffects && get(UiOption.FOCUS_MODE) == 0 && get(UiOption.GLASS_MOTION) != 2

internal val UiCustomization.glassResponse: Float
    get() {
        if (!movingGlass || get(UiOption.REACTIVE_GLASS) == 1) return 0f
        val intensity = if (get(UiOption.REACTIVE_GLASS) == 2) 1f else .65f
        return intensity * (motionTuning.depth / 25f).coerceAtMost(1.35f)
    }
