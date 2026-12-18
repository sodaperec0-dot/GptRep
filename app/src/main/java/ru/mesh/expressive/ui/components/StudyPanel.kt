package ru.mesh.expressive.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.ui.theme.LocalMeshGlass
import ru.mesh.expressive.ui.theme.LocalHasWallpaper
import ru.mesh.expressive.ui.theme.LocalMeshGlassOpacity
import ru.mesh.expressive.ui.theme.allowsGlassEffects
import ru.mesh.expressive.ui.theme.readingAlpha
import ru.mesh.expressive.ui.theme.LocalUiCustomization
import ru.mesh.expressive.ui.theme.UiOption

/** Use the theme's glass and contrast rules. The light stays behind the content. */
@Composable
internal fun StudyPanel(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = MaterialTheme.colorScheme
    val shape = meshCardShape()
    val contrast = LocalUiCustomization.current[UiOption.HIGH_CONTRAST] == 1
    val liquid = LocalMeshGlass.current && LocalUiCustomization.current.allowsGlassEffects
    val strength = if (liquid) .30f else if (LocalMeshGlass.current) .21f else .09f
    val light = if (contrast) Modifier else Modifier.drawWithCache {
        val sky = Brush.radialGradient(
            listOf(palette.primary.copy(alpha = strength), palette.primary.copy(alpha = 0f)),
            center = Offset(size.width * .89f, size.height * .14f), radius = size.width * .70f
        )
        val glint = Brush.radialGradient(
            listOf(palette.tertiary.copy(alpha = strength * .68f), palette.tertiary.copy(alpha = 0f)),
            center = Offset(size.width * .04f, size.height), radius = size.width * .61f
        )
        val shade = if (liquid) Brush.linearGradient(
            listOf(palette.background.copy(alpha = .48f), palette.background.copy(alpha = .12f),
                palette.primary.copy(alpha = .06f)), end = Offset(size.width, size.height * .45f)
        ) else null
        onDrawBehind {
            drawRect(sky)
            drawRect(glint)
            if (shade != null) drawRect(shade)
        }
    }
    MeshCard(modifier.fillMaxWidth(), shape = shape, raisedGlass = true) {
        Column(Modifier.fillMaxWidth().then(light).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

/** Full-width targets keep every choice visible, even if a large font needs a second line. */
@Composable
internal fun <T> StudySwitch(
    values: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit,
    modifier: Modifier = Modifier, icon: ((T) -> ImageVector)? = null
) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large
    val feedback = LocalHapticFeedbackEnabled.current
    val haptic = LocalHapticFeedback.current
    if (values.isEmpty()) return
    val sizeLabel = rememberTextMeasurer()
    val density = LocalDensity.current
    val style = MaterialTheme.typography.labelLarge
    val motion = reMeshMotionEnabled()
    val options = LocalUiCustomization.current
    val glass = LocalMeshGlass.current && options.allowsGlassEffects
    val alpha = options.glassAlpha(UiOption.GLASS_CARD, LocalMeshGlassOpacity.current)
    val track = if (glass) rememberGlassTrack() else null
    val fill = if (track != null) track.base.copy(alpha = options.readingAlpha(
        track.base, track.inactive, alpha, LocalHasWallpaper.current
    )) else colors.surfaceContainerHigh
    Surface(modifier = modifier.selectableGroup().reactiveGlass(shape, glass)
        .auroraGlass(shape, enabled = glass, rim = options[UiOption.OUTLINE] != 2, sampleBackdrop = false),
        color = fill, shape = shape) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(3.dp)) {
            val cell = constraints.maxWidth / values.size
            val names = values.map(label)
            val widths = remember(names, style, sizeLabel, density) {
                names.map {
                    val text = sizeLabel.measure(it, style.copy(fontWeight = FontWeight.Bold)).size.width
                    with(density) { maxOf(text + 14.dp.roundToPx(), 48.dp.roundToPx()) }
                }
            }
            val widest = widths.max()
            val withIcons = icon != null && widest + with(density) { 24.dp.roundToPx() } <= cell
            val stack = widths.sum() > constraints.maxWidth
            val lens = glassSelection(track, values.indexOf(selected), values.size, vertical = stack)
            val button: @Composable (Int, T, Modifier) -> Unit = { index, option, width ->
                val picked = option == selected
                val ink = when {
                    !picked -> track?.inactive ?: colors.onSurfaceVariant
                    track != null -> track.ink
                    else -> colors.onPrimary
                }
                val interaction = remember { MutableInteractionSource() }
                val scale by animateFloatAsState(
                    if (picked) 1.02f else .95f,
                    reMeshSpring(options.motionTuning, motion, fallbackDuration = 195),
                    label = "studyChoice"
                )
                Row(
                    width.then(lens?.slot(index) ?: Modifier).heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium)
                        .then(if (picked && lens == null) Modifier.background(colors.primary) else Modifier)
                        .selectable(selected = picked, role = Role.Tab, interactionSource = interaction,
                            indication = androidx.compose.foundation.LocalIndication.current, onClick = {
                                if (!picked) {
                                    if (feedback) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelect(option)
                                }
                            }).reMeshPress(interaction, .96f, MaterialTheme.shapes.medium, colors.primary).padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (withIcons) Icon(icon(option), null, Modifier.size(18.dp).graphicsLayer { scaleX = scale; scaleY = scale }, tint = ink)
                    Text(names[index], style = style, modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale },
                        fontWeight = if (picked) FontWeight.Bold else FontWeight.Medium,
                        textAlign = TextAlign.Center, color = ink)
                }
            }
            val indicator = lens?.indicator ?: Modifier
            if (stack) Column(indicator) {
                values.forEachIndexed { index, value -> button(index, value, Modifier.fillMaxWidth()) }
            } else Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).then(indicator)) {
                values.forEachIndexed { index, value ->
                    val weight = if (widest <= cell) 1f else widths[index].toFloat()
                    button(index, value, Modifier.weight(weight).fillMaxHeight())
                }
            }
        }
    }
}

@Composable
internal fun StudyLink(
    icon: ImageVector, title: String, detail: String, onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(MaterialTheme.shapes.medium)
            .background(colors.surfaceContainerHigh).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(21.dp), tint = colors.onSurface)
        Column(Modifier.weight(1f)) {
            Text(title, color = colors.onSurface, style = MaterialTheme.typography.titleSmall)
            if (detail.isNotBlank()) Text(detail, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        Icon(ReMeshIcons.ChevronRight, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
    }
}
