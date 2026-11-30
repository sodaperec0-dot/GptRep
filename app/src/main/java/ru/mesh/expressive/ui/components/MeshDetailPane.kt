package ru.mesh.expressive.ui.components

import ru.mesh.expressive.ui.icons.ReMeshIcons
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

internal fun LayoutCoordinates.onScreenPosition(view: android.view.View): Offset {
    val screen = IntArray(2)
    val window = IntArray(2)
    view.getLocationOnScreen(screen)
    view.getLocationInWindow(window)
    return positionInWindow() + Offset((screen[0] - window[0]).toFloat(), (screen[1] - window[1]).toFloat())
}

@Composable
internal fun LessonDetailTitle(title: String, origin: Offset?, accent: Color, modifier: Modifier = Modifier) {
    val view = LocalView.current
    val animate = reMeshMotionEnabled() && origin != null
    var destination by remember { mutableStateOf<Offset?>(null) }
    val progress = remember(title, origin, animate) { Animatable(if (animate) 0f else 1f) }
    val measured = destination != null
    LaunchedEffect(measured, progress) {
        if (animate && measured) progress.animateTo(1f, reMeshTween(340))
    }
    val ink = MaterialTheme.colorScheme.onSurface
    Text(
        title,
        modifier.onGloballyPositioned { destination = it.onScreenPosition(view) }.graphicsLayer {
            if (animate) {
                val delta = destination?.let { origin!! - it } ?: Offset.Zero
                val limit = 300.dp.toPx()
                translationX = delta.x.coerceIn(-limit, limit) * (1f - progress.value)
                translationY = delta.y.coerceIn(-limit, limit) * (1f - progress.value)
                alpha = if (measured) .65f + .35f * progress.value else 0f
            }
        },
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        color = lerp(ink, accent, .55f * (1f - progress.value))
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MeshDetailPane(
    title: String,
    fullScreen: Boolean,
    onClose: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    if (fullScreen) {
        val animate = reMeshMotionEnabled()
        var closing by remember { mutableStateOf(false) }
        val progress = remember { Animatable(if (animate) 0f else 1f) }
        val onCloseCurrent by rememberUpdatedState(onClose)
        val close = { if (animate) closing = true else onCloseCurrent() }
        LaunchedEffect(closing, animate) {
            progress.animateTo(if (closing) 0f else 1f, reMeshTween(if (closing) 170 else 260, animate))
            if (closing) onCloseCurrent()
        }
        Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            Surface(
                Modifier.fillMaxSize().graphicsLayer {
                    alpha = progress.value
                    translationY = (1f - progress.value) * 12.dp.toPx()
                },
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(Modifier.fillMaxSize().systemBarsPadding()) {
                    TopAppBar(
                        title = { Text(title) },
                        navigationIcon = {
                            IconButton(onClick = close) { Icon(ReMeshIcons.ArrowBack, "Назад") }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        windowInsets = WindowInsets(0, 0, 0, 0)
                    )
                    content()
                }
            }
        }
    } else {
        ModalBottomSheet(
            onDismissRequest = onClose,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            windowInsets = WindowInsets(0, 0, 0, 0),
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            dragHandle = {
                BottomSheetDefaults.DragHandle(
                    width = 36.dp,
                    height = 4.dp,
                    color = MaterialTheme.colorScheme.outlineVariant
                )
            },
            content = content
        )
    }
}
