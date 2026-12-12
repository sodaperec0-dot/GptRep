package ru.mesh.expressive.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import ru.mesh.expressive.shared.AuroraGlass
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.ui.theme.ExpressiveCardShape
import ru.mesh.expressive.ui.theme.LocalMeshGlass
import ru.mesh.expressive.ui.theme.LocalMeshGlassOpacity
import ru.mesh.expressive.ui.theme.LocalMeshModern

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
    content: @Composable ColumnScope.() -> Unit
) {
    val options = ru.mesh.expressive.ui.theme.LocalUiCustomization.current
    val outline = options[ru.mesh.expressive.ui.theme.UiOption.OUTLINE]
    val glass = LocalMeshGlass.current
    val transparency = options.glassAlpha(ru.mesh.expressive.ui.theme.UiOption.GLASS_CARD, LocalMeshGlassOpacity.current)
    val lens = glass && transparency < 1f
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
    Surface(
        modifier = modifier.auroraGlass(shape, enabled = lens, rim = border == null && outline == 0 && level != MeshCardLevel.FLAT),
        shape = shape,
        color = if (contrast) fill.copy(alpha = 1f) else if (glass) (if (containerColor == Color.Unspecified && tint != Color.Unspecified) tint else fill).copy(alpha = fill.alpha * transparency) else fill,
        contentColor = if (contrast) (if (AuroraGlass.useDarkText(fill.luminance())) Color.Black else Color.White) else contentColorFor(fill),
        border = border ?: if (!contrast && (outline == 2 || level == MeshCardLevel.FLAT)) null else if (lens && !contrast && outline == 0) null else BorderStroke(
            if (contrast) 1.5.dp else 1.dp,
            colors.outlineVariant.copy(alpha = if (contrast || outline == 1) 1f else 0.55f)
        )
    ) {
        Column(modifier = Modifier.reactiveGlass(glass && !contrast && options[ru.mesh.expressive.ui.theme.UiOption.REACTIVE_GLASS] != 1), content = content)
    }
}
