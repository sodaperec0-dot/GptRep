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
    Box(
        modifier.fillMaxWidth().clip(shape)
            .background(colors.surface.copy(alpha = if (glass) LocalMeshGlassOpacity.current else 1f))
            .border(1.dp, colors.outlineVariant, shape)
    ) {
        if (glass) {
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
