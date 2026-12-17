package ru.mesh.expressive.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance

internal val LocalHasWallpaper = staticCompositionLocalOf { false }

internal val UiCustomization.allowsGlassEffects: Boolean
    get() = get(UiOption.HIGH_CONTRAST) == 0 && get(UiOption.GLASS_QUALITY) != 1

/** Bound contrast using the brightest or darkest possible frame, without reading back video pixels. */
internal fun UiCustomization.readingAlpha(
    fill: Color, ink: Color, requested: Float, wallpaper: Boolean
): Float {
    if (get(UiOption.HIGH_CONTRAST) == 1) return 1f
    if (!wallpaper || requested >= 1f || get(UiOption.GLASS_AUTO_CONTRAST) == 1 ||
        fill == Color.Unspecified || ink == Color.Unspecified) return requested

    val text = ink.luminance()
    val lightInk = text > fill.luminance()
    val frame = if (lightInk) Color.White else Color.Black
    fun readable(alpha: Float): Boolean {
        val background = fill.copy(alpha = alpha).compositeOver(frame).luminance()
        return if (lightInk) text + .05f >= 4.5f * (background + .05f)
            else background + .05f >= 4.5f * (text + .05f)
    }

    if (readable(requested)) return requested
    if (!readable(1f)) return 1f
    // Eight steps suffice for the 8-bit alpha channel. Keep the most transparent safe value.
    var low = requested
    var high = 1f
    repeat(8) {
        val mid = (low + high) / 2f
        if (readable(mid)) high = mid else low = mid
    }
    return high
}
