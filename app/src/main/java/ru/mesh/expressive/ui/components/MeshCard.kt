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
    val outline = ru.mesh.expressive.ui.theme.LocalUiCustomization.current[ru.mesh.expressive.ui.theme.UiOption.OUTLINE]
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
        color = if (glass) fill.copy(alpha = fill.alpha * LocalMeshGlassOpacity.current) else fill,
        contentColor = contentColorFor(fill),
        border = border ?: if (!contrast && (outline == 2 || level == MeshCardLevel.FLAT)) null else BorderStroke(
            if (contrast) 1.5.dp else 1.dp,
            colors.outlineVariant.copy(alpha = if (contrast || outline == 1) 1f else if (glass) 0.8f else 0.55f)
        )
    ) {
        Column(content = content)
    }
}
