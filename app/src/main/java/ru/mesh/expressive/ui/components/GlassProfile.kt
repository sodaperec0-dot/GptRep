package ru.mesh.expressive.ui.components

import ru.mesh.expressive.ui.theme.UiCustomization
import ru.mesh.expressive.ui.theme.UiOption
import ru.mesh.expressive.ui.theme.allowsGlassEffects

/** In pixels, before downsampling. Leave the middle flat even on a very short control. */
internal data class GlassProfile(val bend: Float, val bevel: Float, val dispersion: Float)

internal fun glassProfile(shortSide: Float, bend: Float, bevel: Float, dispersion: Float): GlassProfile {
    val edge = minOf(shortSide * .45f, bevel)
    val displacement = minOf(edge * .85f, bend)
    return GlassProfile(displacement, edge, minOf(dispersion, displacement, edge - displacement))
}

internal val UiCustomization.movingGlass: Boolean
    get() = allowsGlassEffects && get(UiOption.FOCUS_MODE) == 0 && get(UiOption.GLASS_MOTION) != 2

internal val UiCustomization.glassResponse: Float
    get() {
        if (!movingGlass || get(UiOption.REACTIVE_GLASS) == 1) return 0f
        val intensity = if (get(UiOption.REACTIVE_GLASS) == 2) 1f else .65f
        return intensity * (motionTuning.depth / 25f).coerceAtMost(1.35f)
    }
