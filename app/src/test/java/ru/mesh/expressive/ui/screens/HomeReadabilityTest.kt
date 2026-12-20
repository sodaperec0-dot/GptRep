package ru.mesh.expressive.ui.screens

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.mesh.expressive.shared.AuroraGlass
import ru.mesh.expressive.ui.theme.UiCustomization
import ru.mesh.expressive.ui.theme.UiOption

class HomeReadabilityTest {

    private fun contrastRatio(a: Color, b: Color): Float {
        val l1 = a.luminance() + 0.05f
        val l2 = b.luminance() + 0.05f
        return maxOf(l1, l2) / minOf(l1, l2)
    }

    private val auroraDark = darkColorScheme(
        primary = Color(AuroraGlass.accent),
        onPrimary = Color(0xFF291950),
        primaryContainer = Color(0xFF66538D),
        onPrimaryContainer = Color.White,
        background = Color(AuroraGlass.base),
        onBackground = Color.White,
        surface = Color(AuroraGlass.darkSurface),
        onSurface = Color.White,
        surfaceVariant = Color(0xFF514C72),
        onSurfaceVariant = Color(0xFFEAE3FF),
        surfaceContainerLow = Color(0xFF51466F),
        surfaceContainer = Color(0xFF443C64),
        surfaceContainerHigh = Color(0xFF625880),
        surfaceContainerHighest = Color(0xFF726791)
    )

    private val auroraLight = lightColorScheme(
        primary = Color(0xFF6650A4),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFDCEAFF),
        onPrimaryContainer = Color(0xFF123A70),
        background = Color(0xFFECE7FA),
        onBackground = Color(0xFF211A39),
        surface = Color(AuroraGlass.lightSurface),
        onSurface = Color(0xFF211A39),
        surfaceContainerLow = Color(0xFFF6F0FF),
        surfaceContainer = Color(0xFFF2F5F9),
        surfaceContainerHigh = Color(0xFFEAF0F7),
        surfaceContainerHighest = Color(0xFFE0E8F2)
    )

    @Test
    fun lessonRoomTimeAndDialStayLegibleOverBrightAndDarkWallpapers() {
        val wallpapers = listOf(Color.White, Color.Black, Color(0xFFFFF04A), Color(0xFF00E5FF))
        val schemes = listOf(auroraDark, auroraLight)
        val configs = listOf(
            UiCustomization(),
            UiCustomization().update(UiOption.HIGH_CONTRAST, 1)
        )
        for (scheme in schemes) {
            for (options in configs) {
                for (live in listOf(true, false)) {
                    val palette = homeFocusPalette(
                        colors = scheme,
                        options = options,
                        glass = true,
                        wallpaper = true,
                        liveLesson = live
                    )
                    for (bg in wallpapers) {
                        val stageOver = palette.stage.compositeOver(bg)
                        val dialOver = palette.dialCore.compositeOver(bg)
                        val roomOver = palette.roomContainer.compositeOver(stageOver)
                        val timeOver = palette.timeContainer.compositeOver(stageOver)
                        val statusOver = palette.statusContainer.compositeOver(stageOver)

                        assertTrue("subject contrast on $bg", contrastRatio(scheme.onSurface, stageOver) >= 4.5f)
                        assertTrue("dial clock contrast on $bg", contrastRatio(scheme.onSurface, dialOver) >= 4.5f)
                        assertTrue("dial caption contrast on $bg", contrastRatio(palette.captionInk, dialOver) >= 4.5f)
                        assertTrue("room pill contrast on $bg", contrastRatio(palette.roomInk, roomOver) >= 4.5f)
                        assertTrue("time pill contrast on $bg", contrastRatio(palette.timeInk, timeOver) >= 4.5f)
                        assertTrue("status pill contrast on $bg", contrastRatio(palette.statusInk, statusOver) >= 4.5f)
                    }
                }
            }
        }
    }

    @Test
    fun compactBellActivatesOnNarrowScreensAndLargeFonts() {
        // Normal phone width, default font scale, short subject -> circular GlassBellDial
        assertFalse(shouldUseCompactBell(availableWidthDp = 320f, fontScale = 1.0f, remainingSeconds = 1800L, subjectLength = 11))
        // Narrow phone width -> compact horizontal timer
        assertTrue(shouldUseCompactBell(availableWidthDp = 264f, fontScale = 1.0f, remainingSeconds = 1800L, subjectLength = 6))
        // Large accessibility font scale -> compact horizontal timer
        assertTrue(shouldUseCompactBell(availableWidthDp = 360f, fontScale = 1.3f, remainingSeconds = 1800L, subjectLength = 6))
        assertTrue(shouldUseCompactBell(availableWidthDp = 360f, fontScale = 2.0f, remainingSeconds = 900L, subjectLength = 6))
        // Long subject name -> compact horizontal timer so title is not squeezed
        assertTrue(shouldUseCompactBell(availableWidthDp = 340f, fontScale = 1.0f, remainingSeconds = 1800L, subjectLength = 25))
    }

    @Test
    fun transparentGlassCannotInvertContrastHalfwayThroughWallpaper() {
        // Mid-gray ink can pass against both white and black but disappear over gray.
        val ink = Color(0xFF767676)
        for (base in listOf(Color.Black, Color.White)) {
            val alpha = guaranteedGlassAlpha(base, ink, 0f)
            for (v in 0..255) {
                val panel = base.copy(alpha = alpha).compositeOver(Color(v, v, v))
                assertTrue("lost contrast at $v over $base", contrastRatio(ink, panel) >= 4.5f)
            }
        }
    }

    @Test
    fun focusTextRecoversWhenModHasUnusableForegroundColors() {
        for (theme in listOf(auroraLight, auroraDark)) {
            val bad = theme.copy(onSurface = theme.background, onPrimaryContainer = theme.primaryContainer)
            val palette = homeFocusPalette(bad, UiCustomization(), glass = true, wallpaper = true, liveLesson = true)
            for (frame in listOf(Color.White, Color.Black, Color.Magenta, Color.Yellow, Color.Gray)) {
                val stage = palette.stage.compositeOver(frame)
                val dial = palette.dialCore.compositeOver(stage)
                assertTrue(contrastRatio(palette.stageInk, stage) >= 4.5f)
                assertTrue(contrastRatio(palette.dialInk, dial) >= 4.5f)
                assertTrue(contrastRatio(palette.roomInk, palette.roomContainer.compositeOver(stage)) >= 4.5f)
                assertTrue(contrastRatio(palette.timeInk, palette.timeContainer.compositeOver(stage)) >= 4.5f)
                assertTrue(contrastRatio(palette.statusInk, palette.statusContainer.compositeOver(stage)) >= 4.5f)
            }
        }
    }
}
