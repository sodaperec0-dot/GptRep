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

@Composable
internal fun MeshCard(
    modifier: Modifier = Modifier,
    shape: Shape = meshCardShape(),
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val outline = ru.mesh.expressive.ui.theme.LocalUiCustomization.current[ru.mesh.expressive.ui.theme.UiOption.OUTLINE]
    val glass = LocalMeshGlass.current
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = shape,
        color = if (glass) containerColor.copy(alpha = containerColor.alpha * LocalMeshGlassOpacity.current) else containerColor,
        contentColor = contentColorFor(containerColor),
        border = border ?: if (outline == 2) null else BorderStroke(
            1.dp,
            colors.outlineVariant.copy(alpha = if (outline == 1) 1f else if (glass) 0.8f else 0.55f)
        )
    ) {
        Column(content = content)
    }
}
