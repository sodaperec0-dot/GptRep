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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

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
    content: @Composable () -> Unit
) {
    val baseColorScheme = when {
        classicStyle -> if (darkTheme) ClassicDark else ClassicLight
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    val colorScheme = if (darkTheme && amoledDark) {
        baseColorScheme.copy(
            background = Color.Black,
            surface = Color.Black,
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
        androidx.compose.material.ripple.LocalRippleTheme provides customRippleTheme
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}
