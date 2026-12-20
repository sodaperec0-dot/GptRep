package ru.mesh.expressive.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ru.mesh.expressive.data.model.LessonScheduleItem
import ru.mesh.expressive.ui.components.*
import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.ui.theme.LocalUiCustomization
import ru.mesh.expressive.ui.theme.UiOption
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel
import ru.mesh.expressive.util.*
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

private val scheduleModes = listOf(0, 1, 2)
private val scheduleModeLabels = listOf("Шкала", "Список", "Неделя")

@Composable
fun ScheduleScreen(viewModel: MeshMainViewModel, active: Boolean = true) {
    val rawWeek by viewModel.weekSchedule.collectAsState()
    val attendance by viewModel.attendance.collectAsState()
    val week = remember(rawWeek, attendance.days) { rawWeek.withAttendance(attendance.days) }
    val timeline by viewModel.scheduleTimeline.collectAsState()
    val compact by viewModel.isCompactSchedule.collectAsState()
    val options by viewModel.uiCustomization.collectAsState()
    val hideExtra by viewModel.hideExtraActivities.collectAsState()
    val hideEmpty by viewModel.hideEmptyScheduleDays.collectAsState()
    val refreshing by viewModel.isRefreshing.collectAsState()
    val reads by viewModel.scheduleReads.collectAsState()
    val target by viewModel.scheduleTarget.collectAsState()
    val loggedIn = viewModel.isLoggedIn
    val owner = viewModel.sessionManager.vipHistoryScope
    val covered = remember(week, reads, refreshing, loggedIn, owner) {
        if (loggedIn) viewModel.sessionManager.scheduleCoverageDates.intersect(week.keys) else week.keys
    }
    val clock = rememberSchoolClock(week, active)
    val now by remember(clock) {
        derivedStateOf { clock.value.let { it.withSecond(it.second / 10 * 10).withNano(0) } }
    }
    ScheduleContent(
        now = now, week = week, covered = covered, appearance = scheduleAppearance(options[UiOption.SCHEDULE_VIEW], timeline, compact),
        hideExtra = hideExtra, hideEmpty = hideEmpty, active = active, loggedIn = loggedIn,
        reads = reads, refreshing = refreshing, target = target,
        onConsume = { viewModel.scheduleTarget.compareAndSet(it, null) },
        onMode = { mode ->
            if (mode == 2) viewModel.setUiCustomization(options.update(UiOption.SCHEDULE_VIEW, 3))
            else viewModel.setScheduleTimeline(mode == 0)
        },
        onLoad = viewModel::loadScheduleForDates, onRefresh = { viewModel.refreshData() },
        onOpen = viewModel::openLessonDetails, onPrepare = viewModel::openPreparationOn
    ) {
        VacationsCard(viewModel = viewModel, modifier = Modifier.padding(vertical = 4.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun ScheduleContent(
    now: LocalDateTime, week: DiarySchedule, covered: Set<String>, appearance: ScheduleAppearance,
    hideExtra: Boolean, hideEmpty: Boolean, active: Boolean, loggedIn: Boolean,
    reads: Set<Pair<String, String>>, refreshing: Boolean, target: ScheduleTarget?,
    onConsume: (ScheduleTarget) -> Unit, onMode: (Int) -> Unit, onLoad: (String, String) -> Unit,
    onRefresh: () -> Unit, onOpen: (LessonScheduleItem, Offset?) -> Unit, onPrepare: (LocalDate) -> Unit,
    vacations: @Composable () -> Unit = {}
) {
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val motion = reMeshMotionEnabled()
    val colors = MaterialTheme.colorScheme
    val today = now.toLocalDate()
    var pinned by rememberSaveable { mutableStateOf<String?>(null) }
    var temporaryMode by rememberSaveable(appearance.mode) { mutableStateOf<Int?>(null) }
    var headerHeight by remember { mutableIntStateOf(0) }
    // A retained pager page or a predictive back preview must not consume the destination.
    val jump = target.takeIf { active }
    val selected = jump?.date ?: remember(now, week, hideExtra, pinned) {
        selectedScheduleDate(now, week, hideExtra, pinned)
    }
    val mode = jump?.mode(appearance.mode) ?: temporaryMode ?: appearance.mode
    LaunchedEffect(jump) {
        if (jump != null) {
            pinned = jump.date.toString()
            temporaryMode = jump.mode(appearance.mode).takeIf { it != appearance.mode }
            list.scrollToItem(0)
            onConsume(jump)
        }
    }
    val monday = selected.with(DayOfWeek.MONDAY)
    val range = monday.toString() to monday.plusDays(6).toString()
    val loading = range in reads || refreshing
    val page = remember(selected, today, week, covered, hideEmpty, hideExtra, mode) {
        week.weekPage(selected, today, covered, hideEmpty, hideExtra, mode == 0)
    }
    val day = remember(page, selected) { page.first { it.date == selected } }
    val missing = remember(page) { page.any { !it.known } }
    fun reload() = onLoad(range.first, range.second)
    LaunchedEffect(range, active, loggedIn) {
        if (active && loggedIn && missing && range !in reads) reload()
    }
    fun pick(date: LocalDate?, openDay: Boolean = false) {
        pinned = date?.toString()
        if (openDay && mode == 2) temporaryMode = ScheduleTarget(date ?: today).mode(appearance.mode)
        scope.launch { list.scrollToItem(0) }
    }
    fun changeMode(choice: Int) {
        temporaryMode = null
        if (choice != appearance.mode) onMode(choice)
        scope.launch { list.scrollToItem(0) }
    }
    val uiOptions = LocalUiCustomization.current
    val spacing = meshSectionGap
    val density = LocalDensity.current
    val fluid = LocalFluidEffectsAllowed.current && uiOptions[UiOption.FOCUS_MODE] == 0
    val highContrast = uiOptions[UiOption.HIGH_CONTRAST] == 1
    val dayCascade = rememberReMeshCascade(remember(selected, mode) { selected to mode })
    val buttonColors = ButtonDefaults.textButtonColors(contentColor = colors.onSurface)
    ExpressivePullToRefreshBox(loading, onRefresh = {
        val currentMonday = today.with(DayOfWeek.MONDAY)
        if (monday in currentMonday..currentMonday.plusWeeks(2)) onRefresh() else reload()
    }, modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            val columns = if (maxWidth >= 560.dp && density.fontScale <= 1.2f) 2 else 1
            val narrow = maxWidth < 320.dp || density.fontScale > 1.2f
            val weekRows = remember(page, columns) { page.chunked(columns) }
            LazyColumn(state = list, modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(spacing),
                contentPadding = PaddingValues(top = 12.dp, bottom = 16.dp + LocalFloatingDockClearance.current)) {
                item(key = "week_calendar", contentType = "week_calendar") {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
                        ru.mesh.expressive.ui.components.ModSlotCards(ru.mesh.expressive.data.model.ModSlot.SCHEDULE_TOP)
                        StudyPanel {
                            DiaryDateControl(selected, weeks = true, move = { shift ->
                                pick(moveScheduleWeek(selected, shift, today, covered, week, hideEmpty))
                            }, onPick = { pick(it, openDay = true) })
                            StudySwitch(scheduleModes, mode, { scheduleModeLabels[it] },
                                ::changeMode, icon = { when (it) { 0 -> ReMeshIcons.Schedule; 1 -> ReMeshIcons.Subject; else -> ReMeshIcons.CalendarMonth } })
                            if (selected != today || pinned != null || (mode != 2 && day.replacements > 0)) {
                                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    if (selected != today) MeshTextButton({ pick(today) }, colors = buttonColors) { Text("Сегодня") }
                                    if (pinned != null) MeshTextButton({ pick(null) }, colors = buttonColors) { Text("Автовыбор") }
                                    if (mode != 2 && day.replacements > 0) {
                                        MeshTextButton({
                                            val first = day.lessons.indexOfFirst { it.isReplacement && !it.isCanceled }
                                            scope.launch {
                                                // The calendar and the sticky summary precede the first lesson.
                                                if (motion) list.animateScrollToItem(first + 2, -headerHeight)
                                                else list.scrollToItem(first + 2, -headerHeight)
                                            }
                                        }, colors = buttonColors) { Text("Замен · ${day.replacements}") }
                                    }
                                }
                            }
                            if (loggedIn && missing && !loading) {
                                MeshTextButton(::reload, colors = buttonColors) {
                                    Icon(ReMeshIcons.Refresh, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Загрузить пропущенные дни")
                                }
                            }
                        }
                        if (mode != 2) WeekStrip(page, selected, today, loading) { pick(it) }
                    }
                }
                if (mode == 2) {
                    itemsIndexed(weekRows, key = { _, it -> "week_${it.first().date}" }, contentType = { _, _ -> "week_row" }) { rowIndex, row ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .animateItemPlacement()
                                .reMeshCascadeItem(dayCascade, rowIndex, stepMillis = 32, maxItems = 5),
                            horizontalArrangement = Arrangement.spacedBy(spacing)
                        ) {
                            row.forEach { entry ->
                                WeekDayCard(entry, today, selected, loading, { pick(it, openDay = true) },
                                    { onOpen(it, null) }, Modifier.weight(1f))
                            }
                            if (row.size < columns) Spacer(Modifier.weight(1f))
                        }
                    }
                    return@LazyColumn
                }
                stickyHeader(key = "selected_day_summary", contentType = "day_summary") {
                    Surface(Modifier.fillMaxWidth().onSizeChanged { headerHeight = it.height },
                        shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerHigh) {
                        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            AnimatedContent(
                                targetState = selected,
                                transitionSpec = {
                                    reMeshDepthTransition(
                                        direction = if (targetState >= initialState) 1 else -1,
                                        vertical = false,
                                        tuning = uiOptions.motionTuning,
                                        enabled = motion,
                                        fluid = fluid,
                                        highContrast = highContrast,
                                        transitionStyle = uiOptions[UiOption.TRANSITION_STYLE]
                                    )
                                },
                                modifier = Modifier.align(Alignment.CenterVertically),
                                label = "scheduleDayHeader"
                            ) { headerDate ->
                                val headerDay = page.firstOrNull { it.date == headerDate } ?: day
                                Column {
                                    Text(headerDate.format(weekdayCaption).replaceFirstChar { it.titlecase() },
                                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    if (headerDay.lessons.isNotEmpty()) Text(headerDay.description(loading),
                                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                                }
                            }
                            MeshFilledTonalButton({ onPrepare(selected) }, Modifier.align(Alignment.CenterVertically),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                                Icon(ReMeshIcons.AssignmentTurnedIn, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Подготовка")
                            }
                        }
                    }
                }
                if (day.lessons.isEmpty()) item(key = "no_lessons_$selected", contentType = "empty_state") {
                    Box(Modifier.reMeshCascadeItem(dayCascade, 0, stepMillis = 30, maxItems = 1)) {
                        ExpressiveEmptyState(day.description(loading), when {
                            day.filtered -> "Проверьте фильтр дополнительных занятий"
                            day.known -> "Можно выбрать другую дату"
                            loading -> "Проверяем выбранную неделю"
                            else -> "Потяните вниз для обновления"
                        }, ReMeshIcons.CalendarToday)
                    }
                }
                itemsIndexed(day.lessons, key = { index, lesson -> "lesson_${selected}_${index}_${lesson.id}" },
                    contentType = { _, _ -> "lesson" }) { index, lesson ->
                    val elapsed = lesson.runningFraction(selected, now)
                    val open: (Offset?) -> Unit = { onOpen(lesson, it) }
                    Box(Modifier.animateItemPlacement().reMeshCascadeItem(dayCascade, index, stepMillis = 30, maxItems = 7)) {
                        if (mode == 0) {
                            ScheduleTimelineRow(lesson, day.lessons.getOrNull(index - 1), appearance.compact, narrow, elapsed, open)
                        } else LessonCard(lesson, appearance.compact, elapsed = elapsed, onClick = open)
                    }
                }
                item(key = "vacations_card", contentType = "vacations_card") { vacations() }
            }
        }
    }
}

@Composable
private fun ScheduleTimelineRow(
    lesson: LessonScheduleItem, previous: LessonScheduleItem?, compact: Boolean,
    narrow: Boolean, elapsed: Float?, onClick: (Offset?) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val start = parseLessonTime(lesson.startTime)
    val previousEnd = previous?.takeUnless { it.isCanceled }?.let { parseLessonTime(it.endTime) }
    val gap = if (start != null && previousEnd != null && !lesson.isCanceled)
        Duration.between(previousEnd, start).toMinutes() else 0
    val active = elapsed != null
    val separateTime = !narrow && lesson.startTime.length <= 5 && lesson.endTime.length <= 5
    val railX = if (separateTime) 70.dp else 6.dp
    Row(Modifier.fillMaxWidth().drawBehind {
        val rail = railX.toPx()
        drawLine(colors.outlineVariant, Offset(rail, 0f), Offset(rail, size.height + 8.dp.toPx()), 2.dp.toPx())
        drawCircle(if (active) colors.primary else colors.outline, radius = if (active) 5.dp.toPx() else 3.dp.toPx(),
            center = Offset(rail, 17.dp.toPx()))
    }) {
        if (separateTime) {
            Surface(Modifier.width(62.dp), shape = MaterialTheme.shapes.small,
                color = if (active) colors.primary else colors.surfaceContainerHigh,
                contentColor = if (active) colors.onPrimary else colors.onSurface) {
                Column(Modifier.padding(vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(lesson.startTime.ifBlank { "—" }, style = MaterialTheme.typography.titleSmall)
                    if (lesson.endTime.isNotBlank()) Text(lesson.endTime, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            if (gap > 0) Surface(shape = MaterialTheme.shapes.small, color = colors.surfaceContainerHigh) {
                Text("Перерыв · $gap мин", Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium)
            }
            LessonCard(lesson, compact, elapsed = elapsed, showTime = !separateTime, onClick = onClick)
        }
    }
}
