package ru.mesh.expressive.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.ui.theme.UiCustomization
import ru.mesh.expressive.ui.theme.readableOn
import ru.mesh.expressive.ui.theme.readingAlpha

class GlassTrackTest {
    @Test fun movingLensKeepsBothLabelsLegibleAcrossLightDarkAndCustomThemes() {
        val backgrounds = listOf(Color(0xFF20254B), Color(0xFFECE7FA), Color(0xFF205022), Color(0xFFBA6243))
        for (base in backgrounds) {
            for (accent in listOf(Color.White, Color.Black, Color.Red, Color.Cyan, Color(0xFFC4AEFF))) {
                val track = glassTrack(base, readableOn(base), accent)
                val alpha = UiCustomization().readingAlpha(track.base, track.inactive, .5f, true)
                for (frame in listOf(Color.Black, Color.White)) {
                    val plain = track.base.copy(alpha = alpha).compositeOver(frame)
                    for (layer in listOf(plain, track.lens, track.reflected)) {
                        for (ink in listOf(track.ink, track.inactive)) {
                            val a = ink.luminance() + .05f
                            val b = layer.luminance() + .05f
                            val ratio = maxOf(a, b) / minOf(a, b)
                            assertTrue("ratio $ratio with $base, $accent on $layer", ratio >= 4.5f)
                        }
                    }
                }
            }
        }
    }

    @Test fun lensLiftsOffTheTrackInBothAuroraPalettes() {
        val dark = glassTrack(Color(0xFF20254B), Color.White, Color(0xFFC4AEFF))
        val light = glassTrack(Color(0xFFECE7FA), Color(0xFF211A39), Color(0xFF6650A4))
        assertTrue(dark.lens.luminance() > dark.base.luminance() + .05f)
        assertTrue(light.lens.luminance() > light.base.luminance() + .15f)
    }
}
