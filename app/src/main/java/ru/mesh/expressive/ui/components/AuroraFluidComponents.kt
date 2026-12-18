package ru.mesh.expressive.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ru.mesh.expressive.shared.AuroraFluid
import ru.mesh.expressive.shared.AuroraPrism
import ru.mesh.expressive.shared.IslandMode
import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.ui.theme.LocalUiCustomization
import ru.mesh.expressive.ui.theme.UiOption
import ru.mesh.expressive.ui.theme.UiCustomization
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel
import ru.mesh.expressive.util.countdownAt
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

internal val LocalFluidEffectsAllowed = staticCompositionLocalOf { true }

internal data class RadialAction(
    val title: String,
    val icon: ImageVector,
    val onLongPress: (() -> Unit)? = null,
    val run: () -> Unit
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RadialActionsDialog(
    actions: List<RadialAction>,
    close: () -> Unit,
    more: (() -> Unit)? = null,
    configurable: Boolean = false
) {
    val haptic = LocalHapticFeedback.current
    val feedback = LocalHapticFeedbackEnabled.current
    val animate = reMeshMotionEnabled() && LocalFluidEffectsAllowed.current
    val options = LocalUiCustomization.current
    val forceList = options[UiOption.RADIAL_ACTIONS] == 1
    val requestedLayout = if (configurable) options[UiOption.RADIAL_SHAPE] else 0
    // A six-action semicircle would place touch targets too close together.
    val layout = if (actions.size >= 6 && requestedLayout in listOf(1, 3)) 0 else requestedLayout
    val showLabels = !configurable || options[UiOption.RADIAL_LABELS] == 0
    val spacing = if (configurable) options[UiOption.RADIAL_SPACING] else 0
    val phase = remember { Animatable(if (animate) 0f else 1f) }
    val tuning = options.motionTuning
    LaunchedEffect(animate, tuning) {
        if (animate) phase.animateTo(1f, reMeshSpring(tuning, enabled = true, fallbackDuration = 240))
        else phase.snapTo(1f)
    }
    var actionTaken by remember { mutableStateOf(false) }
    fun select(action: RadialAction, alternate: Boolean = false) {
        if (actionTaken) return
        actionTaken = true
        if (feedback) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        close()
        if (alternate) action.onLongPress?.invoke() else action.run()
    }
    fun openMore() {
        if (actionTaken) return
        actionTaken = true
        close(); more?.invoke()
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
            val font = LocalDensity.current.fontScale
            val radialSize = AuroraPrism.radialExtent(maxWidth.value,maxHeight.value)
            if (!forceList && actions.size in 1..6 && AuroraFluid.radialAvailable(maxWidth.value, font) && radialSize != null) {
                val extent = radialSize.dp
                val compactArc = actions.size >= 4 && (layout == 1 || layout == 3)
                val baseRadius = when (spacing) { 1 -> .278f; 2 -> .346f; else -> .316f }
                val radius = extent * if (compactArc) baseRadius.coerceAtLeast(.342f) else baseRadius
                val buttonWidth = when {
                    compactArc || layout == 2 -> 64.dp
                    actions.size == 6 -> 72.dp
                    else -> 82.dp
                }
                val buttonHeight = if (compactArc || layout == 2) 54.dp else 68.dp
                val points = remember(actions.size, layout) {
                    List(actions.size) { radialPlacement(it, actions.size, layout) }
                }
                var hovered by remember(actions.size, layout) { mutableIntStateOf(-1) }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(extent), contentAlignment = Alignment.Center) {
                    val color = MaterialTheme.colorScheme.primary
                    Canvas(Modifier.matchParentSize()) {
                        val p = AuroraPrism.reveal(phase.value)
                        drawCircle(color.copy(alpha=.10f * p), radius = size.minDimension*.39f * (.84f + .16f * p))
                        drawCircle(color.copy(alpha=.36f * p), radius = radius.toPx() * (.92f + .08f * p), style = Stroke(1.2.dp.toPx()))
                        drawCircle(Color.White.copy(alpha=.22f * p), radius = radius.toPx() * (.92f + .08f * p) + 1.5.dp.toPx(), style = Stroke(.8.dp.toPx()))
                        drawCircle(Brush.radialGradient(listOf(color.copy(alpha=.28f * p),color.copy(alpha=.06f * p),Color.Transparent)),radius=size.minDimension*.45f)
                    }
                    actions.forEachIndexed { index, action ->
                        val (x, y) = points[index]
                        val emphasis by animateFloatAsState(
                            if (hovered == index) 1.14f else 1f,
                            reMeshSpring(tuning, animate, fallbackDuration = 150), label = "radialFocus"
                        )
                        val shape = MaterialTheme.shapes.extraLarge
                        val itemPress = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                        Surface(modifier = Modifier.offset(radius*x*AuroraPrism.reveal(phase.value),radius*y*AuroraPrism.reveal(phase.value)).size(buttonWidth, buttonHeight).graphicsLayer {
                                val p = AuroraPrism.reveal(phase.value)
                                val bounce = phase.value.coerceIn(0f, 1.08f)
                                alpha = p; scaleX = (.70f + .30f * bounce) * emphasis; scaleY = scaleX
                            }.reMeshPress(itemPress, 0.92f, shape, color).auroraGlass(shape, raised = true),
                            shape = shape, color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha=if (ru.mesh.expressive.ui.theme.LocalMeshGlass.current && LocalUiCustomization.current[UiOption.HIGH_CONTRAST] == 0) .88f else 1f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, color.copy(alpha=.46f))) {
                            Column(Modifier.fillMaxSize()
                                .reactiveGlass(shape, ru.mesh.expressive.ui.theme.LocalMeshGlass.current)
                                .combinedClickable(
                                    enabled = !actionTaken && phase.value >= .95f,
                                    interactionSource = itemPress,
                                    indication = androidx.compose.foundation.LocalIndication.current,
                                    role = Role.Button,
                                    onLongClickLabel = if (action.onLongPress != null) "Новая заметка" else null,
                                    onLongClick = action.onLongPress?.let { { select(action, alternate = true) } },
                                    onClick = { select(action) }
                                ).padding(5.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                Icon(action.icon, if (showLabels) null else action.title, tint = color)
                                if (showLabels) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(action.title, style = MaterialTheme.typography.labelSmall, maxLines = 2,
                                        overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                }
                            }
                        }
                    }
                    FilledTonalIconButton(close, Modifier.size(56.dp).pointerInput(actions, radius, layout, animate, feedback) {
                        var finger = Offset.Zero
                        val radiusPx = radius.toPx()
                        val halfWidth = buttonWidth.toPx() / 2f
                        val halfHeight = buttonHeight.toPx() / 2f
                        detectDragGesturesAfterLongPress(
                            onDragStart = { finger = it - Offset(size.width / 2f, size.height / 2f) },
                            onDrag = { change, delta ->
                                change.consume()
                                finger += delta
                                val highlight = points.indexOfFirst { (x, y) ->
                                    abs(finger.x - x * radiusPx) <= halfWidth &&
                                        abs(finger.y - y * radiusPx) <= halfHeight
                                }
                                if (highlight != hovered) {
                                    hovered = highlight
                                    if (feedback && hovered >= 0) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            },
                            onDragCancel = { hovered = -1 },
                            onDragEnd = {
                                val chosen = actions.getOrNull(hovered)
                                hovered = -1
                                if (chosen != null) select(chosen)
                                else close()
                            }
                        )
                    }) { Icon(ReMeshIcons.Close, "Закрыть") }
                }
                if (more != null) FilledTonalButton(::openMore, enabled = !actionTaken) { Text("Ещё действия") }
                }
            } else {
                Surface(Modifier.widthIn(max=400.dp).fillMaxWidth(), shape=MaterialTheme.shapes.extraLarge) {
                    Column(Modifier.heightIn(max=maxHeight * .85f).verticalScroll(rememberScrollState()).padding(12.dp)) {
                        actions.forEach { action -> TextButton({ select(action) }, Modifier.fillMaxWidth().heightIn(min=48.dp), enabled = !actionTaken) { Icon(action.icon,null); Spacer(Modifier.width(10.dp)); Text(action.title) } }
                        actions.firstOrNull { it.onLongPress != null }?.let { action ->
                            TextButton({ select(action, alternate = true) }, Modifier.fillMaxWidth(), enabled = !actionTaken) {
                                Text("Новая заметка")
                            }
                        }
                        TextButton(close, Modifier.fillMaxWidth()) { Text("Закрыть") }
                        if (more != null) TextButton(::openMore, Modifier.fillMaxWidth(), enabled = !actionTaken) { Text("Ещё действия") }
                    }
                }
            }
        }
    }
}

private fun radialPlacement(index: Int, count: Int, layout: Int): Pair<Float, Float> {
    if (count == 1) return 0f to -1f
    if (layout == 0 || (layout == 4 && count > 3)) return AuroraFluid.radialPoint(index, count)
    val ratio = if (count > 1) index.toDouble() / (count - 1) else .5
    val angle = when (layout) {
        1 -> -PI + ratio * PI
        3, 4 -> -PI * .91 + ratio * PI * .82
        2 -> 2 * PI * index / count - PI / 2
        else -> -PI / 2
    }
    val radius = if (layout == 2 && index % 2 == 1) .88f else 1f
    return cos(angle).toFloat() * radius to sin(angle).toFloat() * radius
}

@Composable
internal fun AuroraIsland(viewModel: MeshMainViewModel, modifier: Modifier = Modifier, showTimer: Boolean = true) {
    val week by viewModel.weekSchedule.collectAsState()
    val offline by viewModel.isOffline.collectAsState()
    val refreshing by viewModel.isRefreshing.collectAsState()
    val mark by AuroraIslandEvents.mark.collectAsState()
    val profile by viewModel.studentProfile.collectAsState()
    val account = remember(profile.id,profile.profileId,viewModel.sessionManager.profileId,viewModel.sessionManager.studentId,viewModel.sessionManager.getActiveRegion().rgn) { AuroraIslandEvents.account(viewModel.sessionManager) }
    val markConfig by viewModel.marksNotifyConfig.collectAsState()
    val activeMark = mark?.takeIf { markConfig.enabled && AuroraFluid.recentMark(it.account,account,it.elapsed,android.os.SystemClock.elapsedRealtime()) }
    LaunchedEffect(mark,account) {
        val event = mark ?: return@LaunchedEffect
        if (event.account != account) AuroraIslandEvents.clear(event)
        else { delay((12_000L - (android.os.SystemClock.elapsedRealtime()-event.elapsed)).coerceIn(0L,12_000L)); AuroraIslandEvents.clear(event) }
    }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val now by rememberSchoolClock(week, showTimer)
    val timer = if (showTimer) week.countdownAt(now) else null
    val mode = AuroraFluid.island(offline,refreshing,showTimer && timer != null,activeMark != null)
    LaunchedEffect(mode) { expanded=false }
    if (mode == IslandMode.HIDDEN) return
    val title = when(mode) { IslandMode.OFFLINE -> "Офлайн"; IslandMode.SYNC -> "Обновление дневника"; IslandMode.MARK -> "Новая оценка"; IslandMode.TIMER -> if(timer?.duringLesson==true) timer.lesson.subject else "Перемена"; else -> "" }
    val detail = when(mode) { IslandMode.OFFLINE -> "Подключение отсутствует"; IslandMode.SYNC -> "Получаем актуальные данные"; IslandMode.MARK -> activeMark?.title.orEmpty(); IslandMode.TIMER -> timer?.let { if(it.duringLesson) it.label else "Далее: ${it.lesson.subject}" }.orEmpty(); else -> "" }
    val icon = when(mode) { IslandMode.OFFLINE -> ReMeshIcons.CloudOff; IslandMode.SYNC -> ReMeshIcons.Refresh; IslandMode.MARK -> ReMeshIcons.Star; else -> ReMeshIcons.AccessTime }
    val animation = reMeshMotionEnabled() && LocalFluidEffectsAllowed.current
    val options = LocalUiCustomization.current
    val ink = MaterialTheme.colorScheme.inverseOnSurface
    val showMarkDetails = options[UiOption.ISLAND_MARK_DETAILS] == 0
    val animatedTimerFraction by animateReMeshProgress(
        if (mode == IslandMode.TIMER && timer != null) {
            AuroraPrism.elapsedFraction(timer.remainingSeconds, timer.durationSeconds)
        } else 0f,
        label = "auroraIslandTimer"
    )
    IslandCapsule(options, expanded, { expanded = !expanded }, modifier) {
        Column(Modifier.padding(horizontal=16.dp,vertical=9.dp)) {
            Row(Modifier.heightIn(min=32.dp),verticalAlignment=Alignment.CenterVertically) {
                if (mode == IslandMode.TIMER && timer != null) {
                    Box(Modifier.size(30.dp), contentAlignment=Alignment.Center) {
                        Canvas(Modifier.matchParentSize().padding(2.dp)) {
                            val stroke = Stroke(width=2.dp.toPx(),cap=StrokeCap.Round)
                            drawCircle(ink.copy(alpha=.20f),style=stroke)
                            drawArc(ink,startAngle=-90f,sweepAngle=360f*animatedTimerFraction,useCenter=false,style=stroke)
                        }
                        Icon(icon,null,Modifier.size(15.dp))
                    }
                } else Icon(icon,null,Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp)); Text(title,Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelLarge)
                if(mode==IslandMode.TIMER && timer!=null) ReMeshOdometerText(
                    value = AuroraFluid.clock(timer.remainingSeconds),
                    style = MaterialTheme.typography.titleMedium,
                    color = ink,
                    descending = true
                )
                if(mode==IslandMode.MARK && showMarkDetails) Text(activeMark?.title?.substringAfterLast(" · ").orEmpty(),style=MaterialTheme.typography.titleMedium)
            }
            ReMeshVisibility(expanded, motionAllowed = animation) {
                Column {
                Text(
                    if (mode == IslandMode.MARK && !showMarkDetails) "Подробности в разделе оценок" else detail,
                    style = MaterialTheme.typography.bodySmall
                )
                if (mode == IslandMode.MARK) TextButton({ activeMark?.let(AuroraIslandEvents::clear); viewModel.selectTab(ru.mesh.expressive.ui.viewmodel.MainTab.MARKS) }, colors=ButtonDefaults.textButtonColors(contentColor=MaterialTheme.colorScheme.inverseOnSurface)) { Text("Открыть оценки") }
                if (mode == IslandMode.TIMER && timer != null) {
                    LinearProgressIndicator(progress={animatedTimerFraction},modifier=Modifier.fillMaxWidth().padding(top=8.dp))
                    Row {
                        TextButton({ expanded=false; viewModel.openLessonDetails(timer.lesson) }, colors=ButtonDefaults.textButtonColors(contentColor=MaterialTheme.colorScheme.inverseOnSurface)) { Text("Об уроке") }
                        TextButton({ viewModel.setUiCustomization(viewModel.uiCustomization.value.update(UiOption.FOCUS_MODE,1-options[UiOption.FOCUS_MODE])) }, colors=ButtonDefaults.textButtonColors(contentColor=MaterialTheme.colorScheme.inverseOnSurface)) { Text(if(options[UiOption.FOCUS_MODE]==1) "Обычный режим" else "Фокус") }
                    }
                }
                }
            }
        }
    }
}


@Composable
internal fun IslandCapsule(
    options: UiCustomization,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val glass = options[UiOption.ISLAND_FINISH] == 1 && options[UiOption.HIGH_CONTRAST] == 0
    val shape = if (expanded) MaterialTheme.shapes.large else MaterialTheme.shapes.extraLarge
    val ink = colors.inverseOnSurface
    val background = if (glass) colors.inverseSurface.copy(alpha = .93f) else colors.inverseSurface
    val outline = when (options[UiOption.ISLAND_FINISH]) {
        1 -> colors.primary.copy(alpha = .45f)
        2 -> ink.copy(alpha = .50f)
        else -> ink.copy(alpha = .20f)
    }
    val width = when (options[UiOption.ISLAND_WIDTH]) {
        1 -> Modifier.widthIn(max = 300.dp)
        2 -> Modifier.widthIn(max = 240.dp)
        else -> Modifier
    }
    val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(modifier, contentAlignment = Alignment.Center) {
        Surface(
            onClick = onClick,
            interactionSource = press,
            modifier = width.fillMaxWidth()
                .reMeshPress(press, 0.965f, shape, colors.primary)
                .reactiveGlass(shape, glass)
                .auroraGlass(shape, enabled = glass, raised = true, rim = options[UiOption.OUTLINE] != 2),
            shape = shape,
            color = background,
            contentColor = ink,
            shadowElevation = if (glass) 8.dp else 0.dp,
            border = if (glass) null else androidx.compose.foundation.BorderStroke(1.dp, outline),
            content = content,
        )
    }
}
