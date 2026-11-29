package ru.mesh.expressive.ui.components

import ru.mesh.expressive.ui.icons.ReMeshIcons
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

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
