package ru.mesh.expressive.ui.components

import ru.mesh.expressive.ui.icons.ReMeshIcons
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ru.mesh.expressive.ui.screens.AuroraWallpaper
import ru.mesh.expressive.ui.screens.AuroraWallpaperStore
import ru.mesh.expressive.ui.theme.LocalMeshGlass
import ru.mesh.expressive.ui.theme.LocalMeshGlassOpacity
import ru.mesh.expressive.ui.theme.LocalUiCustomization
import ru.mesh.expressive.ui.theme.UiOption

internal fun LayoutCoordinates.onScreenPosition(view: android.view.View): Offset {
    val screen = IntArray(2)
    val window = IntArray(2)
    view.getLocationOnScreen(screen)
    view.getLocationInWindow(window)
    return positionInWindow() + Offset((screen[0] - window[0]).toFloat(), (screen[1] - window[1]).toFloat())
}

/** Captures LayoutCoordinates with zero State writes or JNI calls during scrolling; computes screen Offset only on click. */
internal class OriginAnchor {
    var coordinates: LayoutCoordinates? = null
    fun centerOnScreen(view: android.view.View): Offset? {
        val c = coordinates?.takeIf { it.isAttached } ?: return null
        return c.onScreenPosition(view) + Offset(c.size.width * .5f, c.size.height * .5f)
    }
    fun topLeftOnScreen(view: android.view.View): Offset? =
        coordinates?.takeIf { it.isAttached }?.onScreenPosition(view)
}

@Composable
internal fun LessonDetailTitle(title: String, origin: Offset?, accent: Color, modifier: Modifier = Modifier) {
    val view = LocalView.current
    val options = LocalUiCustomization.current
    val style = options[UiOption.TRANSITION_STYLE]
    val animate = reMeshMotionEnabled() && LocalFluidEffectsAllowed.current && origin != null && options[UiOption.MOTION_MORPH] == 0 && style == 0
    var destination by remember { mutableStateOf<Offset?>(null) }
    val progress = remember(title, origin, animate) { Animatable(if (animate) 0f else 1f) }
    val measured = destination != null
    LaunchedEffect(measured, progress) {
        if (animate && measured) {
            val tuning = options.motionTuning
            val speed = tuning.speed / 100f
            val spec: FiniteAnimationSpec<Float> = if (tuning.spring > 0) {
                spring(
                    dampingRatio = (.86f - tuning.spring * .0016f).coerceIn(.72f, .90f),
                    stiffness = (360f * speed * speed).coerceIn(150f, 980f)
                )
            } else {
                reMeshTween(tuning.duration(340))
            }
            progress.animateTo(1f, spec)
        }
    }
    val ink = MaterialTheme.colorScheme.onSurface
    Text(
        title,
        modifier.onGloballyPositioned { destination = it.onScreenPosition(view) }.graphicsLayer {
            if (animate) {
                val p = progress.value
                val inv = 1f - p
                val delta = destination?.let { origin!! - it } ?: Offset.Zero
                val limit = 300.dp.toPx()
                translationX = delta.x.coerceIn(-limit, limit) * inv
                translationY = delta.y.coerceIn(-limit, limit) * inv
                val s = 1f - .06f * inv
                scaleX = s
                scaleY = s
                alpha = if (measured) (.58f + .42f * p).coerceIn(0f, 1f) else 0f
            }
        },
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        color = lerp(ink, accent, .55f * (1f - progress.value.coerceIn(0f, 1f)))
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MeshDetailPane(
    title: String,
    fullScreen: Boolean,
    onClose: () -> Unit,
    origin: Offset? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    if (fullScreen) {
        val options = LocalUiCustomization.current
        val style = options[UiOption.TRANSITION_STYLE]
        val animate = reMeshMotionEnabled() && LocalFluidEffectsAllowed.current && style != 3
        val morph = animate && options[UiOption.MOTION_MORPH] == 0 && style == 0
        val glass = LocalMeshGlass.current
        val contrast = options[UiOption.HIGH_CONTRAST] == 1
        val wallpaper = AuroraWallpaperStore.read(LocalContext.current, "app")
        val bar = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = if (glass && !contrast) options.glassAlpha(UiOption.GLASS_TOP, LocalMeshGlassOpacity.current) else 1f)
        val tuning = options.motionTuning
        val speed = tuning.speed / 100f
        var closing by remember { mutableStateOf(false) }
        val progress = remember { Animatable(if (animate) 0f else 1f) }
        val onCloseCurrent by rememberUpdatedState(onClose)
        val close = { if (animate) closing = true else onCloseCurrent() }
        LaunchedEffect(closing, animate) {
            if (!animate) {
                progress.snapTo(if (closing) 0f else 1f)
            } else if (closing) {
                progress.animateTo(0f, reMeshTween(tuning.duration(if (style == 2) 115 else 190), true))
            } else {
                val openSpec: FiniteAnimationSpec<Float> = when {
                    style == 2 -> reMeshTween(tuning.duration(135), true)
                    tuning.spring > 0 && morph -> spring(
                        dampingRatio = (.86f - tuning.spring * .0016f).coerceIn(.74f, .90f),
                        stiffness = (420f * speed * speed).coerceIn(180f, 1120f)
                    )
                    else -> reMeshTween(tuning.duration(240), true)
                }
                progress.animateTo(1f, openSpec)
            }
            if (closing) onCloseCurrent()
        }
        Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            val dialogView = LocalView.current
            var position by remember { mutableStateOf<Offset?>(null) }
            Surface(
                Modifier.fillMaxSize().onGloballyPositioned {
                    val location = IntArray(2)
                    dialogView.getLocationOnScreen(location)
                    position = Offset(location[0].toFloat(), location[1].toFloat())
                }.graphicsLayer {
                    val p = progress.value
                    val inv = (1f - p).coerceAtLeast(0f)
                    val depth = (tuning.depth / 25f).coerceIn(.35f, 1.5f)
                    alpha = p.coerceIn(0f, 1f)
                    if (morph) {
                        val delta = origin?.let { point -> position?.let { point - it } }
                        val hasOrigin = delta != null && size.width > 0f && size.height > 0f
                        val scaleSpan = (if (hasOrigin) .11f else .055f) * depth
                        val s = (1f - scaleSpan * inv).coerceIn(.84f, 1.02f)
                        scaleX = s
                        scaleY = s
                        if (hasOrigin) {
                            val px = (delta!!.x / size.width).coerceIn(.08f, .92f)
                            val py = (delta.y / size.height).coerceIn(.06f, .94f)
                            transformOrigin = TransformOrigin(px, py)
                            val maxShiftX = 28.dp.toPx() * depth
                            val maxShiftY = 54.dp.toPx() * depth
                            translationX = (delta.x - size.width * .5f).coerceIn(-maxShiftX, maxShiftX) * inv * .55f
                            translationY = (delta.y - size.height * .45f).coerceIn(-maxShiftY, maxShiftY) * inv * .65f
                        } else {
                            translationY = 22.dp.toPx() * depth * inv
                        }
                        if (inv > .01f && !contrast) {
                            shape = RoundedCornerShape((28f * inv).dp)
                            clip = true
                        }
                    } else {
                        translationY = 14.dp.toPx() * inv
                    }
                },
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Box(Modifier.fillMaxSize()) {
                    if (!contrast) {
                        if (glass) Box(Modifier.matchParentSize().meshGlassBackdrop(options.glassStrength))
                        // Reuse the user's wallpaper. Use the poster in detail dialogs, not a second video decoder.
                        AuroraWallpaper(wallpaper, Modifier.matchParentSize(), focused = false, additionalBlur = if (glass) options.glassBlur else 0)
                    }
                Column(Modifier.fillMaxSize().systemBarsPadding()) {
                    TopAppBar(
                        title = { Text(title) },
                        navigationIcon = {
                            IconButton(onClick = close) { Icon(ReMeshIcons.ArrowBack, "Назад") }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = bar),
                        windowInsets = WindowInsets(0, 0, 0, 0)
                    )
                    content()
                }
                }
            }
        }
    } else {
        val options = LocalUiCustomization.current
        val style = options[UiOption.TRANSITION_STYLE]
        val tuning = options.motionTuning
        val animate = reMeshMotionEnabled() && LocalFluidEffectsAllowed.current && options[UiOption.HIGH_CONTRAST] == 0 && style != 3
        val morph = animate && options[UiOption.MOTION_MORPH] == 0 && style == 0
        var sheetSettled by remember(title, origin) { mutableStateOf(!animate) }
        val sheetPhase = remember(title, origin) { Animatable(if (animate) 0f else 1f) }
        LaunchedEffect(sheetPhase, animate) {
            if (!animate) {
                sheetPhase.snapTo(1f)
                sheetSettled = true
            } else {
                val speed = tuning.speed / 100f
                val spec: FiniteAnimationSpec<Float> = when {
                    style == 2 -> reMeshTween(tuning.duration(130), true)
                    tuning.spring > 0 && morph -> spring(
                        dampingRatio = (.86f - tuning.spring * .0016f).coerceIn(.74f, .90f),
                        stiffness = (430f * speed * speed).coerceIn(180f, 1150f)
                    )
                    else -> reMeshTween(tuning.duration(220), true)
                }
                sheetPhase.animateTo(1f, spec)
                sheetSettled = true
            }
        }
        val sheetView = LocalView.current
        var sheetPosition by remember { mutableStateOf<Offset?>(null) }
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
            }
        ) {
            val contentMod = if (animate && !sheetSettled) {
                Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned {
                        val loc = IntArray(2)
                        sheetView.getLocationOnScreen(loc)
                        sheetPosition = Offset(loc[0].toFloat(), loc[1].toFloat())
                    }
                    .graphicsLayer {
                        val p = sheetPhase.value
                        val inv = (1f - p).coerceAtLeast(0f)
                        val depth = (tuning.depth / 25f).coerceIn(.35f, 1.3f)
                        alpha = (.25f + .75f * p).coerceIn(0f, 1f)
                        if (morph) {
                            val scaleSpan = (if (origin != null) .048f else .028f) * depth
                            val s = (1f - scaleSpan * inv).coerceIn(.93f, 1.01f)
                            scaleX = s
                            scaleY = s
                            if (origin != null && size.width > 0f) {
                                val relX = ((origin.x - (sheetPosition?.x ?: 0f)) / size.width).coerceIn(.12f, .88f)
                                transformOrigin = TransformOrigin(relX, .15f)
                            }
                        }
                        translationY = 16.dp.toPx() * depth * inv
                    }
            } else Modifier.fillMaxWidth()
            Column(modifier = contentMod, content = content)
        }
    }
}
