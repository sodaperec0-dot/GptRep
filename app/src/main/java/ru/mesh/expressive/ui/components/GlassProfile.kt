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
    3 -> .72f
    0 -> .60f
    2 -> .50f
    else -> .42f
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
