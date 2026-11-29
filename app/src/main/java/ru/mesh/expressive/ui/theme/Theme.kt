package ru.mesh.expressive.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp


import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

val LocalMeshGlass = staticCompositionLocalOf { false }
val LocalMeshGlassOpacity = staticCompositionLocalOf { 0.88f }
val LocalMeshModern = staticCompositionLocalOf { false }

private fun readableOn(color: Color): Color = if (color.luminance() > 0.179f) Color.Black else Color.White

private val LightColorScheme = lightColorScheme(
    primary = MdPrimaryLight,
    onPrimary = MdOnPrimaryLight,
    primaryContainer = MdPrimaryContainerLight,
    onPrimaryContainer = MdOnPrimaryContainerLight,
    secondary = MdSecondaryLight,
    onSecondary = MdOnSecondaryLight,
    secondaryContainer = MdSecondaryContainerLight,
    onSecondaryContainer = MdOnSecondaryContainerLight,
    tertiary = MdTertiaryLight,
    onTertiary = MdOnTertiaryLight,
    tertiaryContainer = MdTertiaryContainerLight,
    onTertiaryContainer = MdOnTertiaryContainerLight,
    surface = MdSurfaceLight,
    onSurface = MdOnSurfaceLight,
    surfaceVariant = MdSurfaceVariantLight,
    onSurfaceVariant = MdOnSurfaceVariantLight,
    surfaceContainer = MdSurfaceContainerLight,
    surfaceContainerHigh = MdSurfaceContainerHighLight,
    surfaceContainerHighest = MdSurfaceContainerHighestLight,
    surfaceContainerLow = MdSurfaceContainerLowLight,
    surfaceContainerLowest = MdSurfaceContainerLowestLight
)

private val DarkColorScheme = darkColorScheme(
    primary = MdPrimaryDark,
    onPrimary = MdOnPrimaryDark,
    primaryContainer = MdPrimaryContainerDark,
    onPrimaryContainer = MdOnPrimaryContainerDark,
    secondary = MdSecondaryDark,
    onSecondary = MdOnSecondaryDark,
    secondaryContainer = MdSecondaryContainerDark,
    onSecondaryContainer = MdOnSecondaryContainerDark,
    tertiary = MdTertiaryDark,
    onTertiary = MdOnTertiaryDark,
    tertiaryContainer = MdTertiaryContainerDark,
    onTertiaryContainer = MdOnTertiaryContainerDark,
    surface = MdSurfaceDark,
    onSurface = MdOnSurfaceDark,
    surfaceVariant = MdSurfaceVariantDark,
    onSurfaceVariant = MdOnSurfaceVariantDark,
    surfaceContainer = MdSurfaceContainerDark,
    surfaceContainerHigh = MdSurfaceContainerHighDark,
    surfaceContainerHighest = MdSurfaceContainerHighestDark,
    surfaceContainerLow = MdSurfaceContainerLowDark,
    surfaceContainerLowest = MdSurfaceContainerLowestDark
)

private val ClassicLight = lightColorScheme(
    primary = Color(0xFF245DA7), onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEAFF), onPrimaryContainer = Color(0xFF123A70),
    secondary = Color(0xFF526581), secondaryContainer = Color(0xFFE3EAF5),
    onSecondaryContainer = Color(0xFF23354C),
    background = Color(0xFFF2F5F9), onBackground = Color(0xFF202B3D),
    surface = Color.White, onSurface = Color(0xFF202B3D),
    surfaceVariant = Color(0xFFE6EBF2), onSurfaceVariant = Color(0xFF526071),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF8FAFD),
    surfaceContainer = Color(0xFFF2F5F9), surfaceContainerHigh = Color(0xFFEAF0F7),
    surfaceContainerHighest = Color(0xFFE0E8F2), outline = Color(0xFF788698),
    outlineVariant = Color(0xFFDCE3ED)
)

private val ClassicDark = darkColorScheme(
    primary = Color(0xFFA9C7FF), onPrimary = Color(0xFF10396C),
    primaryContainer = Color(0xFF203E66), onPrimaryContainer = Color(0xFFDCEAFF),
    secondary = Color(0xFFB6C6DD), secondaryContainer = Color(0xFF293A50),
    onSecondaryContainer = Color(0xFFDCE7F8),
    background = Color(0xFF101722), onBackground = Color(0xFFE8EDF5),
    surface = Color(0xFF182331), onSurface = Color(0xFFE8EDF5),
    surfaceVariant = Color(0xFF303E50), onSurfaceVariant = Color(0xFFBAC8D9),
    surfaceContainerLowest = Color(0xFF0D141E), surfaceContainerLow = Color(0xFF141E2A),
    surfaceContainer = Color(0xFF1A2635), surfaceContainerHigh = Color(0xFF233244),
    surfaceContainerHighest = Color(0xFF2D3D50), outline = Color(0xFF899AB0),
    outlineVariant = Color(0xFF3D4B5D)
)

@Composable
fun MeshExpressiveTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true, // Monet Dynamic Color enabled by default on Android 12+
    amoledDark: Boolean = false,
    classicStyle: Boolean = false,
    glassStyle: Boolean = false,
    customCss: String = "",
    preferredGlassOpacity: Float = 0.88f,
    content: @Composable () -> Unit
) {
    val tokens = remember(customCss) { MeshThemeTokens.parse(customCss).getOrDefault(MeshThemeTokens()) }
    val glassOpacity = tokens.glassOpacity ?: preferredGlassOpacity
    val selectedScheme = when {
        classicStyle || glassStyle -> if (darkTheme) ClassicDark else ClassicLight
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    val options = LocalUiCustomization.current
    val customAccent = tokens.accent ?: options.accent
    val radiusOverride = tokens.cardRadius ?: options.radius
    val accent = customAccent?.let { Color(it) } ?: selectedScheme.primary
    val bg = tokens.background?.let { Color(it) } ?: selectedScheme.background
    val surface = tokens.surface?.let { Color(it) } ?: selectedScheme.surface
    // Shared text colors must remain legible on every derived surface.
    val surfaceText = tokens.surface?.let { readableOn(surface) } ?: selectedScheme.onSurface
    val muted = if (tokens.surface != null) surfaceText.copy(alpha = 0.86f) else selectedScheme.onSurfaceVariant
    val customSurface = tokens.surface != null
    val accentContainer = if (customAccent != null) androidx.compose.ui.graphics.lerp(surface, accent, 0.23f) else selectedScheme.primaryContainer
    val baseColorScheme = selectedScheme.copy(
        primary = accent, onPrimary = if (customAccent != null) readableOn(accent) else selectedScheme.onPrimary,
        primaryContainer = accentContainer, onPrimaryContainer = if (customAccent != null) readableOn(accentContainer) else selectedScheme.onPrimaryContainer,
        background = bg, onBackground = if (tokens.background != null) readableOn(bg) else selectedScheme.onBackground,
        surface = surface, onSurface = surfaceText,
        onSurfaceVariant = muted,
        surfaceVariant = if (customSurface) surface else selectedScheme.surfaceVariant,
        surfaceContainerLowest = if (customSurface) surface else selectedScheme.surfaceContainerLowest,
        surfaceContainerLow = if (glassStyle) surface.copy(alpha = glassOpacity) else if (classicStyle || customSurface) surface else selectedScheme.surfaceContainerLow,
        surfaceContainer = if (customSurface) surface else selectedScheme.surfaceContainer,
        surfaceContainerHigh = if (glassStyle) surface.copy(alpha = glassOpacity) else if (customSurface) surface else selectedScheme.surfaceContainerHigh,
        surfaceContainerHighest = if (customSurface) surface else selectedScheme.surfaceContainerHighest
    )
    val colorScheme = if (darkTheme && amoledDark) {
        baseColorScheme.copy(
            background = Color.Black,
            surface = Color.Black,
            onSurface = Color(0xFFF3F4F6),
            onSurfaceVariant = Color(0xFFBDC5D0),
            onBackground = Color(0xFFF3F4F6),
            surfaceDim = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0A0A0A),
            surfaceContainer = Color(0xFF121212),
            surfaceContainerHigh = Color(0xFF1A1A1A),
            surfaceContainerHighest = Color(0xFF222222),
            surfaceVariant = Color(0xFF161616)
        )
    } else {
        baseColorScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                window.statusBarColor = android.graphics.Color.TRANSPARENT
                window.navigationBarColor = android.graphics.Color.TRANSPARENT
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
                WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    @Suppress("DEPRECATION")
    val customRippleTheme = androidx.compose.runtime.remember(colorScheme) {
        object : androidx.compose.material.ripple.RippleTheme {
            @Composable
            override fun defaultColor() = colorScheme.primary

            @Composable
            override fun rippleAlpha() = androidx.compose.material.ripple.RippleAlpha(
                draggedAlpha = 0.08f,
                focusedAlpha = 0.08f,
                hoveredAlpha = 0.06f,
                pressedAlpha = 0.10f
            )
        }
    }

    @Suppress("DEPRECATION")
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.material.ripple.LocalRippleTheme provides customRippleTheme,
        LocalMeshGlass provides glassStyle,
        LocalMeshGlassOpacity provides glassOpacity,
        LocalMeshModern provides (classicStyle || glassStyle || radiusOverride != null)
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography().let { base ->
                base.copy(
                    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
                    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
                    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
                    bodyMedium = base.bodyMedium.copy(lineHeight = 21.sp),
                    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp)
                )
            },
            shapes = if (classicStyle || glassStyle || radiusOverride != null) {
                val radius = radiusOverride ?: if (glassStyle) 24 else 16
                Shapes(
                    extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(10.dp),
                    medium = RoundedCornerShape(radius.dp), large = RoundedCornerShape((radius + 4).dp),
                    extraLarge = RoundedCornerShape((radius + 8).dp)
                )
            } else Shapes(),
            content = content
        )
    }
}
