package ru.mesh.expressive.ui.theme

import ru.mesh.expressive.shared.AuroraGlass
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp


import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

val LocalMeshGlass = staticCompositionLocalOf { false }
val LocalMeshGlassOpacity = staticCompositionLocalOf { AuroraGlass.defaultOpacity }
val LocalMeshModern = staticCompositionLocalOf { false }

internal fun readableOn(color: Color): Color = if (AuroraGlass.useDarkText(color.luminance())) Color.Black else Color.White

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

private val OpenBookLight = lightColorScheme(
    primary = Color(0xFF19624C), onPrimary = Color.White,
    primaryContainer = Color(0xFFBFEBD6), onPrimaryContainer = Color(0xFF0C3529),
    secondary = Color(0xFF76603B), secondaryContainer = Color(0xFFF4E0B8),
    onSecondaryContainer = Color(0xFF302309),
    tertiary = Color(0xFF4D725E), tertiaryContainer = Color(0xFFC9E8D2), onTertiaryContainer = Color(0xFF193A29),
    background = Color(0xFFF6F0E3), onBackground = Color(0xFF172A22),
    surface = Color(0xFFFFFAEF), onSurface = Color(0xFF172A22), onSurfaceVariant = Color(0xFF475B51),
    surfaceVariant = Color(0xFFE1E9D9), surfaceContainerLow = Color(0xFFFBF7EA),
    surfaceContainer = Color(0xFFF0ECDD), surfaceContainerHigh = Color(0xFFE9E9D9), surfaceContainerHighest = Color(0xFFE1E5D7),
    outline = Color(0xFF697B6F), outlineVariant = Color(0xFFC5D1C5)
)

private val OpenBookDark = darkColorScheme(
    primary = Color(0xFF9CE1C1), onPrimary = Color(0xFF062D21),
    primaryContainer = Color(0xFF235743), onPrimaryContainer = Color(0xFFC4F2DB),
    secondary = Color(0xFFDBC49C), secondaryContainer = Color(0xFF483A25),
    onSecondaryContainer = Color(0xFFF5E1BA),
    tertiary = Color(0xFFAAD4BB), tertiaryContainer = Color(0xFF2E4F3D), onTertiaryContainer = Color(0xFFD3EDDB),
    background = Color(0xFF101F19), onBackground = Color(0xFFEBEFE4),
    surface = Color(0xFF182C23), onSurface = Color(0xFFEBEFE4), onSurfaceVariant = Color(0xFFBDCCC1),
    surfaceVariant = Color(0xFF2E453A), surfaceContainerLow = Color(0xFF192D24),
    surfaceContainer = Color(0xFF20352B), surfaceContainerHigh = Color(0xFF283E33), surfaceContainerHighest = Color(0xFF344C3F),
    outline = Color(0xFF9AADA0), outlineVariant = Color(0xFF425A4E)
)

@Composable
fun MeshExpressiveTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true, // Monet Dynamic Color enabled by default on Android 12+
    amoledDark: Boolean = false,
    classicStyle: Boolean = false,
    glassStyle: Boolean = false,
    customCss: String = "",
    preferredGlassOpacity: Float = AuroraGlass.defaultOpacity,
    modTypography: ru.mesh.expressive.data.model.ModTypographySkin? = null,
    content: @Composable () -> Unit
) {
    val tokens = remember(customCss) { MeshThemeTokens.parse(customCss).getOrDefault(MeshThemeTokens()) }
    val options = LocalUiCustomization.current
    val highContrast = options[UiOption.HIGH_CONTRAST] == 1
    val glassOpacity = if (highContrast) 1f else AuroraGlass.opacity(tokens.glassOpacity ?: preferredGlassOpacity)
    val selectedScheme = when {
        options[UiOption.BOOK_STYLE] == 1 -> if (darkTheme) OpenBookDark else OpenBookLight
        glassStyle -> if (darkTheme) darkColorScheme(
            primary = Color(AuroraGlass.accent), onPrimary = Color(0xFF291950),
            primaryContainer = Color(0xFF66538D), onPrimaryContainer = Color.White,
            background = Color(AuroraGlass.base), onBackground = Color.White,
            surface = Color(AuroraGlass.darkSurface), onSurface = Color.White,
            surfaceVariant = Color(0xFF514C72), onSurfaceVariant = Color(0xFFEAE3FF),
            surfaceContainerLow = Color(0xFF51466F), surfaceContainer = Color(0xFF443C64),
            surfaceContainerHigh = Color(0xFF625880), surfaceContainerHighest = Color(0xFF726791),
            outline = Color(0xFFC3B4DF), outlineVariant = Color(0xFFB5A5D4)
        ) else ClassicLight.copy(primary = Color(0xFF6650A4), background = Color(0xFFECE7FA),
            surface = Color(AuroraGlass.lightSurface), surfaceContainerLow = Color(0xFFF6F0FF),
            onSurface = Color(0xFF211A39), onBackground = Color(0xFF211A39))
        classicStyle -> if (darkTheme) ClassicDark else ClassicLight
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    val customAccent = options.customColor(AppColorRole.PRIMARY) ?: tokens.accent ?: options.accent
    val customSecondary = options.customColor(AppColorRole.SECONDARY)
    val customBackground = options.customColor(AppColorRole.BACKGROUND) ?: tokens.background
    val customSurface = options.customColor(AppColorRole.SURFACE) ?: tokens.surface
    val radiusOverride = tokens.cardRadius ?: options.radius
    val accent = customAccent?.let { Color(it) } ?: selectedScheme.primary
    val secondary = customSecondary?.let { Color(it) } ?: selectedScheme.secondary
    val bg = customBackground?.let { Color(it) } ?: selectedScheme.background
    val surface = customSurface?.let { Color(it) } ?: selectedScheme.surface
    val surfaceText = if (customSurface != null || highContrast) readableOn(surface) else selectedScheme.onSurface
    val fill = if (surfaceText == Color.White) Color.Black else Color.White
    fun tier(level: Float, fallback: Color) = if (customSurface != null) lerp(surface, fill, level) else fallback
    val accentContainer = if (customAccent != null) lerp(surface, accent, 0.23f) else selectedScheme.primaryContainer
    val secondaryContainer = if (customSecondary != null) lerp(surface, secondary, 0.23f) else selectedScheme.secondaryContainer
    val baseColorScheme = selectedScheme.copy(
        primary = accent, onPrimary = if (customAccent != null) readableOn(accent) else selectedScheme.onPrimary,
        primaryContainer = accentContainer, onPrimaryContainer = if (customAccent != null || highContrast) readableOn(accentContainer) else selectedScheme.onPrimaryContainer,
        secondary = secondary, onSecondary = if (customSecondary != null) readableOn(secondary) else selectedScheme.onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = if (customSecondary != null || highContrast) readableOn(secondaryContainer) else selectedScheme.onSecondaryContainer,
        background = bg, onBackground = if (customBackground != null || highContrast) readableOn(bg) else selectedScheme.onBackground,
        surface = surface, onSurface = surfaceText,
        onSurfaceVariant = if (highContrast || customSurface != null) surfaceText else selectedScheme.onSurfaceVariant,
        surfaceVariant = tier(.18f, selectedScheme.surfaceVariant),
        surfaceContainerLowest = tier(.18f, selectedScheme.surfaceContainerLowest),
        surfaceContainerLow = tier(.10f, selectedScheme.surfaceContainerLow),
        surfaceContainer = tier(.06f, selectedScheme.surfaceContainer),
        surfaceContainerHigh = tier(.03f, selectedScheme.surfaceContainerHigh),
        surfaceContainerHighest = tier(0f, selectedScheme.surfaceContainerHighest),
        outline = if (highContrast) surfaceText else selectedScheme.outline,
        outlineVariant = if (highContrast) surfaceText.copy(alpha = .72f) else selectedScheme.outlineVariant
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
                val spacingDelta = if (highContrast) 0f else (modTypography?.letterSpacingDelta ?: 0f)
                val boldHeadings = !highContrast && (modTypography?.boldHeadings == true)
                fun androidx.compose.ui.text.TextStyle.applyMod(isHeading: Boolean): androidx.compose.ui.text.TextStyle {
                    var s = this
                    if (spacingDelta != 0f) {
                        val currentSp = if (s.letterSpacing.isSp) s.letterSpacing.value else 0f
                        s = s.copy(letterSpacing = (currentSp + spacingDelta).sp)
                    }
                    if (boldHeadings && isHeading) {
                        s = s.copy(fontWeight = FontWeight.Bold)
                    }
                    return s
                }
                base.copy(
                    displayLarge = base.displayLarge.applyMod(true),
                    displayMedium = base.displayMedium.applyMod(true),
                    displaySmall = base.displaySmall.applyMod(true),
                    headlineLarge = base.headlineLarge.applyMod(true),
                    headlineMedium = base.headlineMedium.applyMod(true),
                    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp).applyMod(true),
                    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp).applyMod(true),
                    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp).applyMod(true),
                    titleSmall = base.titleSmall.applyMod(true),
                    bodyLarge = base.bodyLarge.applyMod(false),
                    bodyMedium = base.bodyMedium.copy(lineHeight = 21.sp).applyMod(false),
                    bodySmall = base.bodySmall.applyMod(false),
                    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp).applyMod(false),
                    labelMedium = base.labelMedium.applyMod(false),
                    labelSmall = base.labelSmall.applyMod(false)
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
