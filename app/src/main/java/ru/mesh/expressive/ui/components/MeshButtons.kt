package ru.mesh.expressive.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.ui.theme.LocalMeshGlass
import ru.mesh.expressive.ui.theme.LocalUiCustomization
import ru.mesh.expressive.ui.theme.PillShape
import ru.mesh.expressive.ui.theme.UiOption
import ru.mesh.expressive.ui.theme.allowsGlassEffects

// Keep standard Material semantics, keyboard focus, disabled behavior and caller-specified colors.
@Composable
private fun meshShape(requested: Shape): Shape {
    val contrast = LocalUiCustomization.current[UiOption.HIGH_CONTRAST] == 1
    val modRadius = if (contrast) null else LocalModSkin.current?.button?.radiusDp
    if (requested == PillShape || requested == CircleShape || requested == ButtonDefaults.shape) {
        return if (modRadius != null) RoundedCornerShape(modRadius.dp) else MaterialTheme.shapes.medium
    }
    return requested
}

@Composable
private fun modButtonBorder(contrast: Boolean): BorderStroke? {
    if (contrast) return null
    val btnSkin = LocalModSkin.current?.button ?: return null
    val c = parseModColorHex(btnSkin.borderHex) ?: return null
    val w = (btnSkin.borderWidthDp ?: 1f).coerceIn(0f, 8f)
    return if (w > 0f) BorderStroke(w.dp, c) else null
}

@Composable
private fun applyModButtonColors(
    requested: ButtonColors,
    defaults: ButtonColors,
    contrast: Boolean
): ButtonColors {
    if (contrast || requested != defaults) return requested
    val btnSkin = LocalModSkin.current?.button ?: return requested
    val c = parseModColorHex(btnSkin.containerHex)
    val ink = parseModColorHex(btnSkin.contentHex)
    if (c == null && ink == null) return requested
    return defaults.copy(
        containerColor = c ?: defaults.containerColor,
        contentColor = ink ?: defaults.contentColor
    )
}

@Composable
private fun Modifier.meshPress(
    enabled: Boolean,
    source: MutableInteractionSource,
    minHeight: Int,
    shape: Shape,
    glowColor: Color,
    pressedScale: Float = 0.96f,
    reactive: Boolean = true
): Modifier {
    val options = LocalUiCustomization.current
    val glassActive = enabled && LocalMeshGlass.current && options.allowsGlassEffects
    return heightIn(min = minHeight.dp)
        .reMeshPress(
            source = source,
            pressedScale = if (enabled) pressedScale else 1f,
            glowShape = if (enabled && options[UiOption.HIGH_CONTRAST] == 0) shape else null,
            glowColor = glowColor
        )
        .reactiveGlass(shape, enabled = reactive && glassActive)
        .applyModSurfaceDecor(shape = shape, decor = if (enabled) LocalModDecor.current else null, minWidth = 150.dp)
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
    val options = LocalUiCustomization.current
    val contrast = options[UiOption.HIGH_CONTRAST] == 1
    val resolvedShape = meshShape(shape)
    val effectiveColors = applyModButtonColors(colors, ButtonDefaults.buttonColors(), contrast)
    val glassActive = LocalMeshGlass.current && enabled && options.allowsGlassEffects
    val resolvedBorder = border ?: modButtonBorder(contrast) ?: if (glassActive && options[UiOption.OUTLINE] != 2) {
        val rim = MaterialTheme.colorScheme.onPrimary
        BorderStroke(1.dp, Brush.verticalGradient(listOf(rim.copy(alpha = 0.42f), rim.copy(alpha = 0.14f))))
    } else null
    val resolvedElevation = elevation ?: if (glassActive) {
        ButtonDefaults.buttonElevation(
            defaultElevation = 2.dp,
            pressedElevation = 0.dp,
            hoveredElevation = 4.dp,
            focusedElevation = 3.dp,
            disabledElevation = 0.dp
        )
    } else null
    Button(
        onClick = onClick,
        modifier = modifier.meshPress(enabled, interactionSource, 48, resolvedShape, MaterialTheme.colorScheme.onPrimary, pressedScale = 0.955f),
        enabled = enabled,
        shape = resolvedShape,
        colors = effectiveColors,
        elevation = resolvedElevation,
        border = resolvedBorder,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content
    )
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
    val options = LocalUiCustomization.current
    val contrast = options[UiOption.HIGH_CONTRAST] == 1
    val resolvedShape = meshShape(shape)
    val effectiveColors = applyModButtonColors(colors, ButtonDefaults.filledTonalButtonColors(), contrast)
    val glassActive = LocalMeshGlass.current && enabled && options.allowsGlassEffects
    val resolvedBorder = border ?: modButtonBorder(contrast) ?: if (glassActive && options[UiOption.OUTLINE] == 0) {
        BorderStroke(
            1.dp,
            Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.34f),
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                )
            )
        )
    } else null
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.meshPress(enabled, interactionSource, 48, resolvedShape, MaterialTheme.colorScheme.primary, pressedScale = 0.96f),
        enabled = enabled,
        shape = resolvedShape,
        colors = effectiveColors,
        elevation = elevation,
        border = resolvedBorder,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content
    )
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
    val contrast = LocalUiCustomization.current[UiOption.HIGH_CONTRAST] == 1
    val resolvedShape = meshShape(shape)
    val effectiveColors = applyModButtonColors(colors, ButtonDefaults.outlinedButtonColors(), contrast)
    val accent = MaterialTheme.colorScheme.primary
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.meshPress(enabled, interactionSource, 48, resolvedShape, accent, pressedScale = 0.96f),
        enabled = enabled,
        shape = resolvedShape,
        colors = effectiveColors,
        elevation = elevation,
        border = border ?: modButtonBorder(contrast) ?: BorderStroke(1.dp, if (enabled) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content
    )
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
    val resolvedShape = meshShape(shape)
    TextButton(
        onClick = onClick,
        modifier = modifier.meshPress(enabled, interactionSource, 48, resolvedShape, MaterialTheme.colorScheme.primary, pressedScale = 0.965f, reactive = false),
        enabled = enabled,
        shape = resolvedShape,
        colors = colors,
        elevation = elevation,
        border = border,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content
    )
}
