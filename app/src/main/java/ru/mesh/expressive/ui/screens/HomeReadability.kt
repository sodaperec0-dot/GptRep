package ru.mesh.expressive.ui.screens

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import ru.mesh.expressive.ui.theme.UiCustomization
import ru.mesh.expressive.ui.theme.UiOption
import ru.mesh.expressive.ui.theme.readableOn
import ru.mesh.expressive.ui.theme.readingAlpha

/**
 * Contrast-protected Aurora Liquid Glass tokens for the Home current-lesson hero,
 * room/time pills, and bell countdown so they remain scannable even over bright wallpapers.
 */
internal data class HomeFocusPalette(
    val stage: Color,
    val stageBorder: Color,
    val statusContainer: Color,
    val statusInk: Color,
    val statusDot: Color,
    val roomContainer: Color,
    val roomInk: Color,
    val timeContainer: Color,
    val timeInk: Color,
    val dialCore: Color,
    val dialTrack: Color,
    val captionInk: Color
)

internal fun shouldUseCompactBell(
    availableWidthDp: Float,
    fontScale: Float,
    remainingSeconds: Long,
    subjectLength: Int
): Boolean = availableWidthDp < 296f ||
    fontScale > 1.14f ||
    remainingSeconds >= 6000L ||
    subjectLength >= 22

private fun contrastRatio(a: Color, b: Color): Float {
    val l1 = a.luminance() + 0.05f
    val l2 = b.luminance() + 0.05f
    return maxOf(l1, l2) / minOf(l1, l2)
}

/**
 * Computes an opacity in [requested, 1f] that guarantees [minRatio] contrast for [ink]
 * when [fill] is composited over either pure white or pure black wallpaper pixels.
 */
internal fun guaranteedGlassAlpha(
    fill: Color,
    ink: Color,
    requested: Float,
    minRatio: Float = 4.5f
): Float {
    val start = requested.coerceIn(0f, 1f)
    if (start >= 1f) return 1f
    val worstFrame = if (ink.luminance() > fill.luminance()) Color.White else Color.Black
    fun passes(alpha: Float): Boolean {
        val over = fill.copy(alpha = alpha).compositeOver(worstFrame)
        return contrastRatio(ink, over) >= minRatio
    }
    if (passes(start)) return start
    if (!passes(1f)) return 1f
    var low = start
    var high = 1f
    repeat(8) {
        val mid = (low + high) * 0.5f
        if (passes(mid)) high = mid else low = mid
    }
    return high
}

internal fun homeFocusPalette(
    colors: ColorScheme,
    options: UiCustomization,
    glass: Boolean,
    wallpaper: Boolean,
    liveLesson: Boolean
): HomeFocusPalette {
    val highContrast = options[UiOption.HIGH_CONTRAST] == 1
    val dark = colors.background.luminance() < 0.4f

    val stageBase = when {
        highContrast -> colors.surface
        glass && dark -> lerp(colors.background, colors.surfaceContainerLow, 0.35f)
        glass -> lerp(Color.White, colors.surfaceContainerLowest, 0.45f)
        else -> colors.surfaceContainerHigh
    }
    val stageInk = if (highContrast) readableOn(stageBase) else colors.onSurface
    val stageAlpha = when {
        highContrast -> 1f
        !glass -> 1f
        wallpaper -> guaranteedGlassAlpha(
            stageBase,
            stageInk,
            options.readingAlpha(stageBase, stageInk, if (dark) 0.78f else 0.84f, wallpaper = true),
            minRatio = 7.0f
        )
        else -> guaranteedGlassAlpha(stageBase, stageInk, if (dark) 0.62f else 0.72f, minRatio = 6.0f)
    }
    val stage = stageBase.copy(alpha = stageAlpha)
    val stageBorder = when {
        highContrast -> colors.outline
        glass && dark -> Color.White.copy(alpha = 0.24f)
        glass -> colors.primary.copy(alpha = 0.20f)
        else -> colors.outlineVariant.copy(alpha = 0.55f)
    }

    val roomBase = when {
        highContrast -> colors.primaryContainer
        dark -> lerp(colors.primaryContainer, colors.primary, 0.24f)
        else -> lerp(colors.primaryContainer, Color.White, 0.12f)
    }
    val roomInk = if (contrastRatio(colors.onPrimaryContainer, roomBase) >= 5.0f) {
        colors.onPrimaryContainer
    } else {
        readableOn(roomBase)
    }
    val roomAlpha = if (highContrast || !glass) 1f else {
        guaranteedGlassAlpha(roomBase, roomInk, if (wallpaper) 0.92f else 0.86f, minRatio = 5.5f)
    }

    val timeBase = when {
        highContrast -> colors.surfaceContainerHighest
        dark -> lerp(colors.surfaceContainerHigh, colors.background, 0.28f)
        else -> lerp(colors.surfaceContainerHigh, Color.White, 0.35f)
    }
    val timeInk = if (contrastRatio(colors.onSurface, timeBase) >= 5.0f) {
        colors.onSurface
    } else {
        readableOn(timeBase)
    }
    val timeAlpha = if (highContrast || !glass) 1f else {
        guaranteedGlassAlpha(timeBase, timeInk, if (wallpaper) 0.90f else 0.82f, minRatio = 5.5f)
    }

    val statusBase = when {
        highContrast -> colors.surfaceContainerHighest
        liveLesson && dark -> lerp(colors.primary, colors.background, 0.58f)
        liveLesson -> lerp(colors.primary, Color.White, 0.80f)
        dark -> lerp(colors.tertiaryContainer, colors.background, 0.35f)
        else -> lerp(colors.secondaryContainer, Color.White, 0.25f)
    }
    val statusInk = if (contrastRatio(colors.onSurface, statusBase) >= 5.0f) {
        colors.onSurface
    } else {
        readableOn(statusBase)
    }
    val statusAlpha = if (highContrast || !glass) 1f else {
        guaranteedGlassAlpha(statusBase, statusInk, if (wallpaper) 0.92f else 0.84f, minRatio = 5.0f)
    }
    val statusDot = when {
        highContrast -> statusInk
        liveLesson && dark -> Color(0xFF7CF4C2)
        liveLesson -> Color(0xFF0E8A5F)
        else -> colors.primary
    }

    val dialBase = when {
        highContrast -> colors.surface
        dark -> lerp(colors.background, Color(0xFF0C1022), 0.35f)
        else -> lerp(Color.White, colors.surface, 0.30f)
    }
    val dialAlpha = when {
        highContrast -> 1f
        !glass -> 1f
        wallpaper -> guaranteedGlassAlpha(dialBase, stageInk, if (dark) 0.88f else 0.90f, minRatio = 7.0f)
        else -> guaranteedGlassAlpha(dialBase, stageInk, if (dark) 0.78f else 0.84f, minRatio = 6.5f)
    }

    val captionCandidate = colors.onSurface.copy(alpha = if (highContrast) 1f else 0.86f)
        .compositeOver(stageBase)
    val captionInk = if (contrastRatio(captionCandidate, dialBase) >= 5.0f) {
        captionCandidate
    } else {
        stageInk
    }

    return HomeFocusPalette(
        stage = stage,
        stageBorder = stageBorder,
        statusContainer = statusBase.copy(alpha = statusAlpha),
        statusInk = statusInk,
        statusDot = statusDot,
        roomContainer = roomBase.copy(alpha = roomAlpha),
        roomInk = roomInk,
        timeContainer = timeBase.copy(alpha = timeAlpha),
        timeInk = timeInk,
        dialCore = dialBase.copy(alpha = dialAlpha),
        dialTrack = stageInk.copy(alpha = if (highContrast) 0.28f else 0.16f),
        captionInk = captionInk
    )
}
