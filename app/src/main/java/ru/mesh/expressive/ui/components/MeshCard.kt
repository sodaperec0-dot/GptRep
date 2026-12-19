package ru.mesh.expressive.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.remember
import ru.mesh.expressive.ui.theme.LocalHasWallpaper
import ru.mesh.expressive.ui.theme.readingAlpha
import ru.mesh.expressive.ui.theme.readableOn
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.ui.theme.ExpressiveCardShape
import ru.mesh.expressive.ui.theme.LocalMeshGlass
import ru.mesh.expressive.ui.theme.LocalMeshGlassOpacity
import ru.mesh.expressive.ui.theme.LocalMeshModern
import ru.mesh.expressive.ui.theme.allowsGlassEffects

@Composable
internal fun meshCardShape(classicShape: Shape = ExpressiveCardShape): Shape =
    if (LocalMeshModern.current) MaterialTheme.shapes.medium else classicShape

internal enum class MeshCardLevel { FEATURED, STANDARD, FLAT }

@Composable
internal fun MeshCard(
    modifier: Modifier = Modifier,
    shape: Shape = meshCardShape(),
    containerColor: Color = Color.Unspecified,
    border: BorderStroke? = null,
    level: MeshCardLevel = MeshCardLevel.STANDARD,
    raisedGlass: Boolean = level == MeshCardLevel.FEATURED,
    content: @Composable ColumnScope.() -> Unit
) {
    val options = ru.mesh.expressive.ui.theme.LocalUiCustomization.current
    val outline = options[ru.mesh.expressive.ui.theme.UiOption.OUTLINE]
    val glass = LocalMeshGlass.current
    val transparency = options.glassAlpha(ru.mesh.expressive.ui.theme.UiOption.GLASS_CARD, LocalMeshGlassOpacity.current)
    val material = GlassMaterial.entries[options[ru.mesh.expressive.ui.theme.UiOption.GLASS_MATERIAL]]
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < .4f
    val tint = when {
        material == GlassMaterial.DEEP && dark -> Color(0xFF0B1020)
        material == GlassMaterial.PEARL && !dark -> Color(0xFFF9F2FD)
        else -> Color.Unspecified
    }
    val contrast = options[ru.mesh.expressive.ui.theme.UiOption.HIGH_CONTRAST] == 1
    val fill = if (containerColor != Color.Unspecified) containerColor else when (level) {
        MeshCardLevel.FEATURED -> colors.primaryContainer
        MeshCardLevel.STANDARD -> colors.surfaceContainerLow
        MeshCardLevel.FLAT -> colors.surface
    }
    val panel = if (glass && !contrast && containerColor == Color.Unspecified && tint != Color.Unspecified) tint else fill
    val ink = if (contrast) readableOn(fill) else contentColorFor(fill)
    val secondary = if (containerColor == Color.Unspecified && level != MeshCardLevel.FEATURED) colors.onSurfaceVariant else ink
    val wallpaper = LocalHasWallpaper.current
    val opacity = remember(panel, secondary, options, glass, wallpaper, transparency) {
        when {
            contrast -> 1f
            !glass -> fill.alpha
            else -> options.readingAlpha(panel, secondary, fill.alpha * transparency, wallpaper && fill.alpha == 1f)
        }
    }
    val lens = glass && opacity < 1f
    val bodySheen = if (lens && raisedGlass && !contrast && level != MeshCardLevel.FLAT && options.allowsGlassEffects) {
        val accent = colors.primary
        Modifier.drawWithCache {
            val lift = Brush.linearGradient(
                0f to Color.White.copy(alpha = if (raisedGlass) (if (dark) .09f else .18f) else (if (dark) .045f else .10f)),
                .36f to Color.Transparent,
                .74f to Color.Transparent,
                1f to (if (dark) Color.Black.copy(alpha = .09f) else accent.copy(alpha = .05f)),
                start = Offset.Zero,
                end = Offset(size.width * .85f, size.height)
            )
            onDrawBehind { drawRect(lift) }
        }
    } else Modifier
    Surface(
        modifier = modifier
            .reactiveGlass(shape, enabled = glass && !contrast)
            .auroraGlass(shape, enabled = lens, rim = border == null && outline == 0 && level != MeshCardLevel.FLAT,
                raised = raisedGlass)
            .applyModSurfaceDecor(
                shape = shape,
                decor = if (!contrast && level != MeshCardLevel.FLAT) LocalModDecor.current else null,
                minWidth = 180.dp
            ),
        shape = shape,
        color = panel.copy(alpha = opacity),
        contentColor = ink,
        border = border ?: if (!contrast && (outline == 2 || level == MeshCardLevel.FLAT)) null else if (lens && !contrast && outline == 0) null else BorderStroke(
            if (contrast) 1.5.dp else 1.dp,
            colors.outlineVariant.copy(alpha = if (contrast || outline == 1) 1f else 0.55f)
        )
    ) {
        Column(modifier = bodySheen, content = content)
    }
}
