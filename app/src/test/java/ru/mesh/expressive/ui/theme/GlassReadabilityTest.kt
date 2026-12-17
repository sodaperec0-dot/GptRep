package ru.mesh.expressive.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.*
import org.junit.Test

class GlassReadabilityTest {
    private val options = UiCustomization()

    @Test fun contrastAndBatterySaverDisableLiveGlassWithoutChangingTheChosenStyle() {
        val glass = options.update(UiOption.GLASS_MATERIAL, 4)
        assertTrue(glass.allowsGlassEffects)
        assertFalse(glass.update(UiOption.GLASS_QUALITY, 1).allowsGlassEffects)
        val high = glass.update(UiOption.HIGH_CONTRAST, 1)
        assertFalse(high.allowsGlassEffects)
        assertEquals(glass, high.update(UiOption.HIGH_CONTRAST, 0))
    }

    @Test fun customPreviewChoosesReadableTextAfterBlending() {
        val tint = Color(0xFF271355)
        val blended = tint.copy(alpha = .5f).compositeOver(Color.White)
        assertEquals(Color.White, readableOn(tint))
        assertEquals(Color.Black, readableOn(blended))
        assertEquals(Color.White, readableOn(tint.copy(alpha = .5f).compositeOver(Color.Black)))
    }

    @Test fun contrastsLightAndDarkTextAgainstChangingWallpaper() {
        val pairs = listOf(
            Color(0xFF51466F) to Color(0xFFEAE3FF),
            Color(0xFFF6F0FF) to Color(0xFF211A39),
            Color(0xFF7A3898) to Color.White,
            Color(0xFFFFB52C) to Color.Black
        )
        for ((fill, ink) in pairs) {
            val alpha = options.readingAlpha(fill, ink, .50f, wallpaper = true)
            assertTrue(alpha in .50f..<1f)
            for (frame in listOf(Color.White, Color.Black, Color.Red, Color.Blue, Color.Green)) {
                val background = fill.copy(alpha = alpha).compositeOver(frame).luminance()
                val text = ink.luminance()
                val ratio = (maxOf(text, background) + .05f) / (minOf(text, background) + .05f)
                assertTrue("ratio $ratio for $fill over $frame with alpha $alpha", ratio >= 4.5f)
            }
        }
    }

    @Test fun honorsOpaqueHighContrastAndOptOutWhileKeepingReadableTransparency() {
        val deep = Color(0xFF51466F)
        assertEquals(.5f, options.readingAlpha(deep, Color.White, .5f, false))
        val manual = options.update(UiOption.GLASS_AUTO_CONTRAST, 1)
        assertEquals(.5f, manual.readingAlpha(deep, Color.White, .5f, true))
        val high = manual.update(UiOption.HIGH_CONTRAST, 1)
        assertEquals(1f, high.readingAlpha(deep, Color.White, .5f, true))
        assertEquals(.88f, options.readingAlpha(Color.Black, Color.White, .88f, true))
        assertEquals(1f, options.readingAlpha(deep, Color.White, 1f, true))
    }
}
