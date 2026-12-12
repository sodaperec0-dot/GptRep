package ru.mesh.expressive.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.ui.theme.LocalMeshGlass
import ru.mesh.expressive.ui.theme.LocalMeshGlassOpacity
import ru.mesh.expressive.ui.theme.LocalUiCustomization
import ru.mesh.expressive.ui.theme.UiOption

@Composable
internal fun MeshScrollableTabs(
    selectedTabIndex: Int,
    modifier: Modifier = Modifier,
    tabs: @Composable () -> Unit
) {
    val glass = LocalMeshGlass.current
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large
    val options = LocalUiCustomization.current
    val contrast = options[UiOption.HIGH_CONTRAST] == 1
    val alpha = options.glassAlpha(UiOption.GLASS_TOP, LocalMeshGlassOpacity.current)
    val lens = glass && !contrast
    Box(
        modifier.fillMaxWidth().auroraGlass(shape, enabled = lens).clip(shape)
            .background(colors.surface.copy(alpha = if (lens) alpha else 1f))
            .then(if (lens) Modifier else Modifier.border(1.dp, colors.outlineVariant, shape))
    ) {
        if (lens && LocalAuroraBackdrop.current == null) {
            Box(Modifier.matchParentSize().blur(options.glassBlur.dp)
                .meshGlassBackdrop(animate = false, duration = options.glassSpeed,
                    strength = options.glassStrength, drawBase = false))
        }
        ScrollableTabRow(
            selectedTabIndex = selectedTabIndex, edgePadding = 4.dp, containerColor = Color.Transparent,
            divider = {},
            indicator = { positions ->
                positions.getOrNull(selectedTabIndex)?.let { position ->
                    Box(Modifier.tabIndicatorOffset(position).padding(horizontal = 14.dp)
                        .height(3.dp).background(colors.primary, CircleShape))
                }
            },
            tabs = tabs
        )
    }
}
