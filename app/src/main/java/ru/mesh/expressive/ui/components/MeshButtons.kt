package ru.mesh.expressive.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonElevation
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.ui.theme.LocalMeshGlass
import ru.mesh.expressive.ui.theme.PillShape

// Keep standard Material semantics, keyboard focus, disabled behavior and caller-specified colors.
@Composable
private fun meshShape(requested: Shape): Shape {
    return if (requested == PillShape || requested == CircleShape || requested == ButtonDefaults.shape) {
        if (LocalMeshGlass.current) RoundedCornerShape(24.dp) else MaterialTheme.shapes.medium
    } else requested
}

@Composable
private fun Modifier.meshPress(enabled: Boolean, source: MutableInteractionSource, minHeight: Int): Modifier {
    val pressed by source.collectIsPressedAsState()
    val animate = LocalSpringPhysicsEnabled.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && animate) 0.97f else 1f,
        animationSpec = tween(if (pressed) 100 else 160),
        label = "meshButtonPress"
    )
    return this.heightIn(min = minHeight.dp).graphicsLayer { scaleX = scale; scaleY = scale }
}

@Composable
fun MeshButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable RowScope.() -> Unit
) {
    Button(onClick = onClick, modifier = modifier.meshPress(enabled, interactionSource, 48),
        enabled = enabled, shape = meshShape(shape), colors = colors, elevation = elevation,
        border = border ?: if (LocalMeshGlass.current && enabled) BorderStroke(1.dp, MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.24f)) else null,
        contentPadding = contentPadding, interactionSource = interactionSource, content = content)
}

@Composable
fun MeshFilledTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape,
    colors: ButtonColors = ButtonDefaults.filledTonalButtonColors(),
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable RowScope.() -> Unit
) {
    FilledTonalButton(onClick = onClick, modifier = modifier.meshPress(enabled, interactionSource, 48),
        enabled = enabled, shape = meshShape(shape), colors = colors, elevation = elevation,
        border = border, contentPadding = contentPadding, interactionSource = interactionSource, content = content)
}

@Composable
fun MeshOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape,
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(),
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable RowScope.() -> Unit
) {
    OutlinedButton(onClick = onClick, modifier = modifier.meshPress(enabled, interactionSource, 48),
        enabled = enabled, shape = meshShape(shape), colors = colors, elevation = elevation,
        border = border ?: BorderStroke(1.dp, if (enabled) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
        contentPadding = contentPadding, interactionSource = interactionSource, content = content)
}

@Composable
fun MeshTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape,
    colors: ButtonColors = ButtonDefaults.textButtonColors(),
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable RowScope.() -> Unit
) {
    TextButton(onClick = onClick, modifier = modifier.meshPress(enabled, interactionSource, 40),
        enabled = enabled, shape = meshShape(shape), colors = colors, elevation = elevation, border = border,
        contentPadding = contentPadding, interactionSource = interactionSource, content = content)
}
