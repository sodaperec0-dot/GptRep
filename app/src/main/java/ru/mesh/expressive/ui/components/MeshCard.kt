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
import androidx.compose.ui.graphics.Brush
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
    val colors = MaterialTheme.colorScheme
    val contrast = ru.mesh.expressive.ui.theme.LocalUiCustomization.current[ru.mesh.expressive.ui.theme.UiOption.HIGH_CONTRAST] == 1
    val fill = if (containerColor != Color.Unspecified) containerColor else when (level) {
        MeshCardLevel.FEATURED -> colors.primaryContainer
        MeshCardLevel.STANDARD -> colors.surfaceContainerLow
        MeshCardLevel.FLAT -> colors.surface
    }
    Surface(
        modifier = modifier,
        shape = shape,
        color = if (contrast) fill.copy(alpha = 1f) else if (glass) fill.copy(alpha = fill.alpha * options.glassAlpha(ru.mesh.expressive.ui.theme.UiOption.GLASS_CARD, LocalMeshGlassOpacity.current)) else fill,
        contentColor = if (contrast) (if (AuroraGlass.useDarkText(fill.luminance())) Color.Black else Color.White) else contentColorFor(fill),
        border = border ?: if (!contrast && (outline == 2 || level == MeshCardLevel.FLAT)) null else if (glass && !contrast && outline == 0) BorderStroke(1.dp, Brush.linearGradient(listOf(
            colors.onSurface.copy(alpha = if (level == MeshCardLevel.FEATURED) .38f else .24f),
            colors.outlineVariant.copy(alpha = .16f), colors.outlineVariant.copy(alpha = .34f)
        ))) else BorderStroke(
            if (contrast) 1.5.dp else 1.dp,
            colors.outlineVariant.copy(alpha = if (contrast || outline == 1) 1f else 0.55f)
        )
    ) {
        Column(modifier = Modifier.reactiveGlass(glass && !contrast && options[ru.mesh.expressive.ui.theme.UiOption.REACTIVE_GLASS] != 1), content = content)
    }
}
