package ru.mesh.expressive.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/** The moving lens may pass under any label, so both inks must work on both surfaces. */
internal data class GlassTrack(
    val base: Color, val ink: Color, val inactive: Color, val lens: Color, val reflected: Color, val dark: Boolean
)

@Composable
internal fun rememberGlassTrack(): GlassTrack {
    val colors = MaterialTheme.colorScheme
    return remember(colors.background, colors.onBackground, colors.primary) {
        glassTrack(colors.background, colors.onBackground, colors.primary)
    }
}

internal fun glassTrack(background: Color, ink: Color, accent: Color): GlassTrack {
    val dark = background.luminance() < ink.luminance()
    val sky = lerp(accent, Color(0xFF87E8FF), .64f)
    fun contrast(a: Color, b: Color): Float {
        val light = a.luminance() + .05f
        val surface = b.luminance() + .05f
        return maxOf(light, surface) / minOf(light, surface)
    }
    val muted = ink.copy(alpha = .86f).compositeOver(background)
    val inactive = if (contrast(muted, background) >= 6f) muted else ink
    fun tint(color: Color, amount: Float): Color {
        var opacity = amount
        repeat(8) {
            val candidate = color.copy(alpha = opacity).compositeOver(background)
            if (contrast(inactive, candidate) >= 4.8f) return candidate
            opacity *= .78f
        }
        return background
    }
    val track = if (dark) background else tint(accent, .15f)
    val lens = if (dark) tint(accent, .39f) else tint(Color.White, .87f)
    val reflection = if (dark) tint(sky, .33f) else tint(lerp(sky, Color.White, .76f), .8f)
    return GlassTrack(track, ink, inactive, lens, reflection, dark)
}
