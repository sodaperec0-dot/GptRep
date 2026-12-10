package ru.mesh.expressive.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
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
import ru.mesh.expressive.util.schoolCountdown
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.platform.LocalLifecycleOwner
import kotlinx.coroutines.delay
import java.time.LocalDateTime

internal val LocalFluidEffectsAllowed = staticCompositionLocalOf { true }

/** Observe touch only; never consume it or replace the original click/scroll gesture. */
@Composable
internal fun Modifier.reactiveGlass(enabled: Boolean): Modifier {
    if (!enabled || !LocalFluidEffectsAllowed.current || !reMeshMotionEnabled()) return this
    var point by remember { mutableStateOf(Offset.Zero) }
    var down by remember { mutableStateOf(false) }
    val options = LocalUiCustomization.current
    val strength = (if (options[UiOption.REACTIVE_GLASS] == 2) .24f else .14f) * (options.motionTuning.depth/25f).coerceIn(0f,1.5f)
    val alpha = animateFloatAsState(if (down) strength else 0f, reMeshTween(AuroraFluid.duration(if (down) 100 else 240,options.motionSpeed)), label = "glassTouch")
    return pointerInput(enabled) {
        awaitEachGesture {
            val touch = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            point = touch.position; down = true
            try {
                do {
                    // Observe the next event at Initial (not the same down at Final, which a child button consumes).
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == touch.id }
                    if (change == null || !change.pressed || event.changes.count { it.pressed } > 1 ||
                        (change.position-touch.position).getDistance() > viewConfiguration.touchSlop) break
                    point = change.position
                } while (true)
            } finally { down = false }
        }
    }.drawBehind {
        if (alpha.value > .001f && size.width > 0f && size.height > 0f) {
            val center = Offset(point.x.coerceIn(0f,size.width), point.y.coerceIn(0f,size.height))
            val radius = (size.maxDimension * .65f).coerceAtLeast(1f)
            drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = alpha.value), Color.White.copy(alpha=0f)), center, radius))
            // A smaller bright core and a cool reflected halo add depth without blurring content.
            drawRect(Brush.radialGradient(listOf(Color(0xFFD8C9FF).copy(alpha=alpha.value*.45f), Color.Transparent), center, radius*.36f))
        }
    }
}

internal data class RadialAction(val title: String, val icon: ImageVector, val run: () -> Unit)

@Composable
internal fun RadialActionsDialog(actions: List<RadialAction>, close: () -> Unit, more: (() -> Unit)? = null) {
    val haptic = LocalHapticFeedback.current
    val feedback = LocalHapticFeedbackEnabled.current
    val animate = reMeshMotionEnabled() && LocalFluidEffectsAllowed.current
    val speed = LocalUiCustomization.current.motionSpeed
    val forceList = LocalUiCustomization.current[UiOption.RADIAL_ACTIONS] == 1
    val phase = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(animate) { if (animate) phase.animateTo(1f, tween(AuroraFluid.duration(240,speed))) else phase.snapTo(1f) }
    var actionTaken by remember { mutableStateOf(false) }
    fun select(action: RadialAction) {
        if (actionTaken) return
        actionTaken = true
        if (feedback) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        close(); action.run()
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
            if (!forceList && actions.size in 2..4 && AuroraFluid.radialAvailable(maxWidth.value,font) && radialSize != null) {
                val extent = radialSize.dp
                val radius = extent * .29f
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(extent), contentAlignment = Alignment.Center) {
                    val color = MaterialTheme.colorScheme.primary
                    Canvas(Modifier.matchParentSize()) {
                        drawCircle(color.copy(alpha=.09f), radius = size.minDimension*.38f)
                        drawCircle(color.copy(alpha=.35f), radius = size.minDimension*.29f, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                        drawCircle(Brush.radialGradient(listOf(color.copy(alpha=.25f),color.copy(alpha=.05f),Color.Transparent)),radius=size.minDimension*.44f)
                    }
                    actions.forEachIndexed { index, action ->
                        val (x,y) = AuroraFluid.radialPoint(index,actions.size)
                        Surface(onClick = { select(action) }, enabled = !actionTaken && phase.value >= .95f, modifier = Modifier.offset(radius*x*AuroraPrism.reveal(phase.value),radius*y*AuroraPrism.reveal(phase.value)).size(100.dp,84.dp).graphicsLayer {
                                val p = AuroraPrism.reveal(phase.value)
                                alpha = p; scaleX = .72f + .28f*p; scaleY = scaleX
                            },
                            shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha=if (ru.mesh.expressive.ui.theme.LocalMeshGlass.current && LocalUiCustomization.current[UiOption.HIGH_CONTRAST] == 0) .88f else 1f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, color.copy(alpha=.5f))) {
                            Column(Modifier.fillMaxSize().padding(5.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                Icon(action.icon,null,tint=color); Spacer(Modifier.height(4.dp))
                                Text(action.title, style=MaterialTheme.typography.labelSmall, maxLines=2, overflow=TextOverflow.Ellipsis, textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                            }
                        }
                    }
                    FilledTonalIconButton(close, Modifier.size(56.dp)) { Icon(ReMeshIcons.Close,"Закрыть") }
                }
                if (more != null) FilledTonalButton(::openMore, enabled = !actionTaken) { Text("Ещё действия") }
                }
            } else {
                Surface(Modifier.widthIn(max=400.dp).fillMaxWidth(), shape=MaterialTheme.shapes.extraLarge) {
                    Column(Modifier.heightIn(max=maxHeight * .85f).verticalScroll(rememberScrollState()).padding(12.dp)) {
                        actions.forEach { action -> TextButton({ select(action) }, Modifier.fillMaxWidth().heightIn(min=48.dp), enabled = !actionTaken) { Icon(action.icon,null); Spacer(Modifier.width(10.dp)); Text(action.title) } }
                        TextButton(close, Modifier.fillMaxWidth()) { Text("Закрыть") }
                        if (more != null) TextButton(::openMore, Modifier.fillMaxWidth(), enabled = !actionTaken) { Text("Ещё действия") }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AuroraIsland(viewModel: MeshMainViewModel, modifier: Modifier = Modifier) {
    val schedule by viewModel.scheduleToday.collectAsState()
    val hideExtra by viewModel.hideExtraActivities.collectAsState()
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
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latestSchedule by rememberUpdatedState(schedule)
    LaunchedEffect(lifecycle, schedule.isEmpty(), hideExtra) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val current = LocalDateTime.now()
                now = current
                val date = current.toLocalDate().toString()
                val actual = latestSchedule.filter { (it.date.isBlank() || it.date.substringBefore('T') == date) && (!hideExtra || !it.isExtraActivity) }
                val running = schoolCountdown(actual,current.toLocalTime()) != null
                delay(if (running) (1000L-current.nano/1_000_000L).coerceIn(1L,1000L) else if (actual.isEmpty()) 30_000L else 5000L)
            }
        }
    }
    val today = now.toLocalDate().toString()
    val timer = schoolCountdown(schedule.filter { (it.date.isBlank() || it.date.substringBefore('T') == today) && (!hideExtra || !it.isExtraActivity) },now.toLocalTime())
    val mode = AuroraFluid.island(offline,refreshing,timer != null,activeMark != null)
    LaunchedEffect(mode) { expanded=false }
    if (mode == IslandMode.HIDDEN) return
    val title = when(mode) { IslandMode.OFFLINE -> "Офлайн"; IslandMode.SYNC -> "Обновление дневника"; IslandMode.MARK -> "Новая оценка"; IslandMode.TIMER -> if(timer?.duringLesson==true) timer.lesson.subject else "Перемена"; else -> "" }
    val detail = when(mode) { IslandMode.OFFLINE -> "Подключение отсутствует"; IslandMode.SYNC -> "Получаем актуальные данные"; IslandMode.MARK -> activeMark?.title.orEmpty(); IslandMode.TIMER -> timer?.let { if(it.duringLesson) it.label else "Далее: ${it.lesson.subject}" }.orEmpty(); else -> "" }
    val icon = when(mode) { IslandMode.OFFLINE -> ReMeshIcons.CloudOff; IslandMode.SYNC -> ReMeshIcons.Refresh; IslandMode.MARK -> ReMeshIcons.Star; else -> ReMeshIcons.AccessTime }
    val animation = reMeshMotionEnabled() && LocalFluidEffectsAllowed.current
    val options = LocalUiCustomization.current
    val ink = MaterialTheme.colorScheme.inverseOnSurface
    val showMarkDetails = options[UiOption.ISLAND_MARK_DETAILS] == 0
    IslandCapsule(options, expanded, { expanded = !expanded }, modifier) {
        Column(Modifier.padding(horizontal=16.dp,vertical=9.dp)) {
            Row(Modifier.heightIn(min=32.dp),verticalAlignment=Alignment.CenterVertically) {
                if (mode == IslandMode.TIMER && timer != null) {
                    Box(Modifier.size(30.dp), contentAlignment=Alignment.Center) {
                        val fraction = AuroraPrism.elapsedFraction(timer.remainingSeconds,timer.durationSeconds)
                        Canvas(Modifier.matchParentSize().padding(2.dp)) {
                            val stroke = Stroke(width=2.dp.toPx(),cap=StrokeCap.Round)
                            drawCircle(ink.copy(alpha=.20f),style=stroke)
                            drawArc(ink,startAngle=-90f,sweepAngle=360f*fraction,useCenter=false,style=stroke)
                        }
                        Icon(icon,null,Modifier.size(15.dp))
                    }
                } else Icon(icon,null,Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp)); Text(title,Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelLarge)
                if(mode==IslandMode.TIMER && timer!=null) Text(AuroraFluid.clock(timer.remainingSeconds),style=MaterialTheme.typography.titleMedium)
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
                    LinearProgressIndicator(progress={AuroraPrism.elapsedFraction(timer.remainingSeconds,timer.durationSeconds)},modifier=Modifier.fillMaxWidth().padding(top=8.dp))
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
    val glass = options[UiOption.ISLAND_FINISH] == 1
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
    Box(modifier, contentAlignment = Alignment.Center) {
        Surface(
            onClick = onClick,
            modifier = width.fillMaxWidth(),
            shape = if (expanded) MaterialTheme.shapes.large else MaterialTheme.shapes.extraLarge,
            color = background,
            contentColor = ink,
            border = androidx.compose.foundation.BorderStroke(1.dp, outline),
            content = content,
        )
    }
}
