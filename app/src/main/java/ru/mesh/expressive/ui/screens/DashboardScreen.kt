package ru.mesh.expressive.ui.screens

import ru.mesh.expressive.util.forDay
import ru.mesh.expressive.util.lessonsOn
import ru.mesh.expressive.util.upcomingAt
import ru.mesh.expressive.util.restoredHomeDay
import ru.mesh.expressive.util.dashboardSelection
import ru.mesh.expressive.ui.components.currentDiaryDate
import ru.mesh.expressive.ui.components.rememberSchoolClock
import ru.mesh.expressive.util.HomeworkListState
import ru.mesh.expressive.util.listState
import ru.mesh.expressive.data.model.HomeworkCoverage
import ru.mesh.expressive.util.datesOn
import ru.mesh.expressive.data.model.HomeworkSync
import ru.mesh.expressive.ui.components.label
import ru.mesh.expressive.ui.components.completionAction
import ru.mesh.expressive.ui.components.auroraGlass
import ru.mesh.expressive.ui.components.reactiveGlass
import androidx.compose.ui.graphics.Brush
import ru.mesh.expressive.ui.icons.ReMeshIcons
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import ru.mesh.expressive.ui.components.onScreenPosition
import androidx.compose.ui.platform.LocalView
import ru.mesh.expressive.ui.components.meshCardShape
import ru.mesh.expressive.ui.components.MeshCard
import ru.mesh.expressive.ui.components.LocalFloatingDockClearance
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import ru.mesh.expressive.ui.components.RadialActionsDialog
import ru.mesh.expressive.ui.components.RadialAction
import ru.mesh.expressive.ui.components.reMeshPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import ru.mesh.expressive.ui.components.MeshTextButton as TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.mesh.expressive.data.model.*
import ru.mesh.expressive.ui.components.ExpressiveChipSegmentedToggle
import ru.mesh.expressive.ui.components.ExpressivePullToRefreshBox
import ru.mesh.expressive.ui.components.expressiveBounceClick
import ru.mesh.expressive.ui.theme.*
import ru.mesh.expressive.ui.viewmodel.DashboardDay
import ru.mesh.expressive.ui.viewmodel.MainTab
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel

@Composable
private fun DashboardBlockLook(style: ru.mesh.expressive.ui.layout.DashboardBlockStyle?, content: @Composable () -> Unit) {
    if (style == null) {
        content()
        return
    }
    val colors = MaterialTheme.colorScheme
    val background = style.rgb?.let { Color(0xFF000000 or it.toLong()) }
    val custom = background?.let {
        val foreground = readableOn(it)
        colors.copy(surfaceContainerLow = it, surfaceContainer = it, surface = it, primaryContainer = it,
            onSurface = foreground, onSurfaceVariant = foreground, onPrimaryContainer = foreground,
            primary = foreground, onPrimary = it)
    } ?: colors
    val options = LocalUiCustomization.current.update(UiOption.GLASS_CARD, 0)
    val requested = style.opacity / 100f * LocalMeshGlassOpacity.current
    val opacity = remember(options, background, requested) {
        if (background == null) requested else options.readingAlpha(
            background, readableOn(background), requested.coerceAtLeast(.5f), wallpaper = true)
    }
    CompositionLocalProvider(
        LocalMeshGlassOpacity provides opacity,
        LocalUiCustomization provides if (background == null) options else options.update(UiOption.GLASS_MATERIAL, 0)
    ) {
        MaterialTheme(colorScheme = custom) { content() }
    }
}

@Composable
private fun DashboardHeading(tinted: Boolean = false, content: @Composable () -> Unit) {
    val options = LocalUiCustomization.current
    val protect = options[UiOption.HIGH_CONTRAST] == 1 ||
        (LocalHasWallpaper.current && options[UiOption.GLASS_AUTO_CONTRAST] == 0)
    if (tinted || protect) {
        MeshCard(Modifier.fillMaxWidth(), level = ru.mesh.expressive.ui.components.MeshCardLevel.FLAT) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) { content() }
        }
    } else content()
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: MeshMainViewModel,
    onNavigate: (MainTab) -> Unit,
    active: Boolean = true
) {
    val completions by viewModel.completion.collectAsState()
    val children by viewModel.linkedChildren.collectAsState()
    val adaptive by viewModel.adaptiveHome.collectAsState()
    val layoutSpec by viewModel.dashboardLayoutSpec.collectAsState()
    val profile by viewModel.studentProfile.collectAsState()
    val week by viewModel.weekSchedule.collectAsState()
    val today = currentDiaryDate()
    var manualDay by rememberSaveable(profile.id) { mutableStateOf<String?>(null) }
    val dashboardDay = restoredHomeDay(today, manualDay)
    val homeworkList by viewModel.homeworkList.collectAsState()
    val homeworkCoverage by viewModel.homeworkCoverage.collectAsState()
    val meals by viewModel.mealsBalance.collectAsState()
    val isCompactSchedule by viewModel.isCompactSchedule.collectAsState()
    val hideExtraActivities by viewModel.hideExtraActivities.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val activeGpa by viewModel.activeGpa.collectAsState()
    val recentSubjects by viewModel.subjectSummaries.collectAsState()
    val recentMarks = remember(recentSubjects) {
        recentSubjects.flatMap { subject -> subject.marks.map { subject.subject to it } }
            .sortedByDescending { (_, mark) -> mark.createdAt ?: mark.date }.take(8)
    }
    val epguSyncError by viewModel.epguSyncError.collectAsState()

    val filteredToday = week.lessonsOn(today, hideExtraActivities)
    val filteredTomorrow = week.lessonsOn(today.plusDays(1), hideExtraActivities)

    var gradePeriod by rememberSaveable(profile.id) { mutableStateOf("Текущий период") }
    var showGradePeriods by remember(profile.id) { mutableStateOf(false) }
    val periods by viewModel.periodsSchedules.collectAsState()
    val corePeriods by viewModel.corePeriods.collectAsState()
    val mode by viewModel.studyPeriodMode.collectAsState()
    val weighted by viewModel.showWeightedGpa.collectAsState()
    // Observe date changes while the screen stays open, and recalculate after refreshed marks.
    val options = remember(recentSubjects, periods, corePeriods, mode, weighted, profile.className, activeGpa, today) {
        fun average(from: java.time.LocalDate, until: java.time.LocalDate) =
            ru.mesh.expressive.util.dashboardPeriodAverage(recentSubjects, from, until, weighted)
        buildList {
            add("Текущий период" to activeGpa.takeIf { it.isFinite() && it in 2.0..5.0 })
            add("Последние 30 дней" to average(today.minusDays(29), today))
            ru.mesh.expressive.util.DateUtils.resolveStudyPeriods(periodsSchedules = periods,
                subjectSummaries = recentSubjects, periodMode = mode, className = profile.className, corePeriods = corePeriods)
                .filter { it.startDate.isNotBlank() && it.endDate.isNotBlank() }.forEach { period ->
                    val from = runCatching { java.time.LocalDate.parse(period.startDate) }.getOrNull()
                    val until = runCatching { java.time.LocalDate.parse(period.endDate) }.getOrNull()
                    if (from != null && until != null) add(period.title to average(from, minOf(until, today)))
                }
            val yearStart = today.withMonth(9).withDayOfMonth(1).let { if (it > today) it.minusYears(1) else it }
            add("Учебный год" to average(yearStart, today))
        }.distinctBy { it.first }
    }
    val selectedPeriod = options.firstOrNull { it.first == gradePeriod } ?: options.first()
    if (showGradePeriods) {
        ModalBottomSheet(onDismissRequest = { showGradePeriods = false }) {
            Column(Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Период среднего балла", style = MaterialTheme.typography.headlineSmall)
                Text("Расчёт по загруженным оценкам. При отсутствии данных — прочерк.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                options.forEach { (title, score) ->
                    val selected = selectedPeriod.first == title
                    val fill by animateColorAsState(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                        animationSpec = ru.mesh.expressive.ui.components.reMeshTween(200, ru.mesh.expressive.ui.components.reMeshMotionEnabled()), label = "gradePeriod")
                    Surface(onClick = { gradePeriod = title; showGradePeriods = false }, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = fill) {
                        Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            Text(score?.let { String.format(java.util.Locale.getDefault(), "%.2f", it) } ?: "—", fontWeight = FontWeight.Bold)
                            if (selected) { Spacer(Modifier.width(10.dp)); Icon(ReMeshIcons.Check, "Выбрано") }
                        }
                    }
                }
                TextButton({ showGradePeriods = false; onNavigate(MainTab.MARKS) }) { Text("Все оценки") }
            }
        }
    }

    val rangeReads by viewModel.scheduleReads.collectAsState()
    val covered = remember(week, isRefreshing, rangeReads, profile.id) {
        if (viewModel.isLoggedIn) viewModel.sessionManager.scheduleCoverageDates else week.keys
    }
    DashboardContent(
        active = active,
        coveredDays = covered,
        hiddenExtra = hideExtraActivities,
        completions = completions,
        adaptive = adaptive,
        parent = children.isNotEmpty(),
        switchMode = viewModel::setAdaptiveHome,
        week = week,
        profile = profile,
        scheduleToday = filteredToday,
        scheduleTomorrow = filteredTomorrow,
        homeworkList = homeworkList,
        homeworkCoverage = homeworkCoverage,
        meals = meals,
        dashboardDay = dashboardDay,
        isCompactSchedule = isCompactSchedule,
        isRefreshing = isRefreshing,
        activeGpa = selectedPeriod.second ?: 0.0,
        gradePeriod = selectedPeriod.first,
        recentMarks = recentMarks,
        openRecent = viewModel::openMarkDetails,
        onSelectGradePeriod = { showGradePeriods = true },
        epguSyncError = epguSyncError,
        isLoggedIn = viewModel.isLoggedIn,
        onRefresh = { viewModel.refreshData() },
        onNavigate = onNavigate,
        onSelectDashboardDay = { manualDay = "$today/${it.name}" },
        onOpenLessonDetails = { lesson, origin -> viewModel.openLessonDetails(lesson, origin) },
        onOpenHomeworkDetails = { viewModel.openHomeworkDetails(it) },
        onToggleHomework = { viewModel.toggleHomework(it) },
        layoutSpec = layoutSpec,
        onLayoutChanged = viewModel::setDashboardLayoutSpec,
        vacationsCard = { size ->
            ru.mesh.expressive.ui.components.VacationsCard(viewModel = viewModel, cardSize = size)
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardContent(
    profile: StudentProfile,
    scheduleToday: List<LessonScheduleItem>,
    scheduleTomorrow: List<LessonScheduleItem>,
    homeworkList: List<HomeworkItem>,
    meals: MealsBalance,
    dashboardDay: DashboardDay?,
    isCompactSchedule: Boolean,
    isRefreshing: Boolean,
    activeGpa: Double,
    epguSyncError: String? = null,
    isLoggedIn: Boolean,
    onRefresh: () -> Unit,
    onNavigate: (MainTab) -> Unit,
    onSelectDashboardDay: (DashboardDay) -> Unit,
    onOpenLessonDetails: (LessonScheduleItem, Offset?) -> Unit,
    onOpenHomeworkDetails: (HomeworkItem) -> Unit,
    onToggleHomework: (HomeworkItem) -> Unit,
    layoutSpec: String = "",
    onLayoutChanged: ((String) -> Unit)? = null,
    gradePeriod: String = "Текущий период",
    onSelectGradePeriod: (() -> Unit)? = null,
    recentMarks: List<Pair<String, MarkItem>> = emptyList(),
    week: Map<String,List<LessonScheduleItem>> = emptyMap(),
    completions: Map<String, HomeworkSync> = emptyMap(),
    homeworkCoverage: HomeworkCoverage = HomeworkCoverage(),
    adaptive: Boolean = false,
    active: Boolean = true,
    coveredDays: Set<String> = week.keys,
    hiddenExtra: Boolean = false,
    parent: Boolean = false,
    switchMode: ((Boolean) -> Unit)? = null,
    openRecent: (MarkItem) -> Unit = {},
    vacationsCard: @Composable (Int) -> Unit = {}
) {
    val focusMode = LocalUiCustomization.current[UiOption.FOCUS_MODE] == 1
    val dashboardLayout = remember(layoutSpec, adaptive) { ru.mesh.expressive.ui.layout.DashboardLayout.decode(if (adaptive) "" else layoutSpec) }
    var showLayoutEditor by rememberSaveable { mutableStateOf(false) }
    if (showLayoutEditor && onLayoutChanged != null) {
        DashboardLayoutEditor(layoutSpec, onLayoutChanged) { showLayoutEditor = false }
    }
    val clock = rememberSchoolClock(week, active)
    val now by remember(clock) { derivedStateOf { clock.value.withSecond(0).withNano(0) } }
    val today = now.toLocalDate()
    val visibleWeek = remember(week, hiddenExtra) {
        if (hiddenExtra) week.mapValues { (_, rows) -> rows.filterNot { it.isExtraActivity } } else week
    }
    val selectedDay = dashboardSelection(now, visibleWeek, dashboardDay)
    val actualToday = if (week.isNotEmpty()) visibleWeek.lessonsOn(today) else scheduleToday.filter {
        it.date.isBlank() || it.date.substringBefore('T') == today.toString()
    }
    val nextLesson = remember(week, now, hiddenExtra, scheduleToday, scheduleTomorrow) {
        if (week.isEmpty()) ru.mesh.expressive.util.upcomingLesson(actualToday, scheduleTomorrow, now.toLocalTime())
        else week.upcomingAt(now, hiddenExtra)?.upcoming
    }
    fun dayMessage(day: java.time.LocalDate): String = when {
        hiddenExtra && week[day.toString()].orEmpty().any { it.isExtraActivity } -> "Дополнительные занятия скрыты фильтром"
        day.toString() in coveredDays -> "На этот день уроков нет"
        isRefreshing -> "Загружаем расписание…"
        else -> "Расписание на эту дату не загружено"
    }
    val timerMode by remember(clock, actualToday, active) {
        derivedStateOf {
            if (!active) return@derivedStateOf null
            ru.mesh.expressive.util.schoolCountdown(actualToday, clock.value.toLocalTime())?.let {
                it.lesson to it.duringLesson
            }
        }
    }
    val dayBreak = timerMode?.takeUnless { it.second }?.first
    val endOfDay = remember(actualToday) {
        actualToday.filterNot { it.isCanceled || it.isExtraActivity }.mapNotNull {
            ru.mesh.expressive.util.parseLessonTime(it.endTime)
        }.maxOrNull()
    }
    val evening = endOfDay?.let { now.toLocalTime() >= it } == true
    val priorityLesson = actualToday.filter {
        !it.isCanceled && it != dayBreak && (it.isReplacement || it.isControlWork ||
            it.lessonFormName?.contains("контрольн", ignoreCase = true) == true) &&
            ru.mesh.expressive.util.parseLessonTime(it.endTime)?.let { end -> end > now.toLocalTime() } == true
    }.minByOrNull { it.startTime }
    val priorityHomework = homeworkList.firstOrNull {
        !it.isDone && ru.mesh.expressive.util.homeworkDeadline(it) == today
    }
    val feedState = androidx.compose.foundation.lazy.rememberLazyListState()
    val next = ru.mesh.expressive.util.nextLessonDate(today, week)
    val dayTitle = "к " + next.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM"))
    val tomorrowHw = homeworkList.filter { !it.isDone && it.forDay(next) }
    val homeworkState = homeworkCoverage.listState(today, homeworkList.isNotEmpty(), isRefreshing, !isLoggedIn)
    val nextState = homeworkCoverage.listState(today, tomorrowHw.isNotEmpty(), isRefreshing, !isLoggedIn, listOf(next))
    val preparation = when {
        nextState == HomeworkListState.READY -> "осталось ${tomorrowHw.size}"
        tomorrowHw.isNotEmpty() -> "известно заданий · ${tomorrowHw.size}"
        else -> nextState.hint
    }

    val order = when {
        !adaptive -> dashboardLayout.order
        parent && evening -> listOf("HOMEWORK", "RECENT_MARKS", "SERVICES", "SCHEDULE", "VACATIONS")
        parent && endOfDay != null -> listOf("SCHEDULE", "RECENT_MARKS", "HOMEWORK", "SERVICES", "VACATIONS")
        parent -> listOf("RECENT_MARKS", "HOMEWORK", "SERVICES", "SCHEDULE", "VACATIONS")
        evening || endOfDay == null -> listOf("HOMEWORK","RECENT_MARKS","SCHEDULE","SUMMARY","SERVICES","VACATIONS")
        else -> listOf("SCHEDULE","HOMEWORK","RECENT_MARKS","SUMMARY","SERVICES","VACATIONS")
    }
    val hasTomorrowHw = tomorrowHw.isNotEmpty()
    val sectionTitle = if (hasTomorrowHw) "Задания $dayTitle" else "Ближайшие задания"
    val displayedHw = if (hasTomorrowHw) tomorrowHw.take(3) else homeworkList.filter { !it.isDone }.take(3)

    ExpressivePullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            state = feedState,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy((ru.mesh.expressive.ui.theme.LocalUiCustomization.current.spacing + 2).dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 16.dp + LocalFloatingDockClearance.current)
        ) {
            if (switchMode != null) item(key = "mode") {
                val palette = MaterialTheme.colorScheme
                val shape = meshCardShape()
                val options = LocalUiCustomization.current
                val effects = options.allowsGlassEffects && ru.mesh.expressive.ui.components.LocalFluidEffectsAllowed.current
                val motion = effects && ru.mesh.expressive.ui.components.reMeshMotionEnabled()
                val glass = LocalMeshGlass.current && effects
                val accent by animateColorAsState(
                    when {
                        options[UiOption.HIGH_CONTRAST] == 1 -> palette.surface
                        evening -> palette.tertiaryContainer
                        else -> palette.primaryContainer
                    },
                    animationSpec = ru.mesh.expressive.ui.components.reMeshTween(480, motion), label = "daylight")
                Column(Modifier.fillMaxWidth().clip(shape).auroraGlass(shape, enabled = glass)
                    .reactiveGlass(glass && options[UiOption.REACTIVE_GLASS] != 1).background(Brush.linearGradient(listOf(
                        accent.copy(alpha = if (glass) .88f else 1f),
                        palette.surface.copy(alpha = if (glass) .93f else 1f))))
                    .padding(horizontal = 16.dp, vertical = 12.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(adaptive, { switchMode(true) }, { Text("По времени") })
                        FilterChip(!adaptive, { switchMode(false) }, { Text("Вручную") })
                    }
                    if (adaptive) {
                        val title = when {
                            parent -> "День · " + profile.firstName
                            evening -> "После уроков"
                            timerMode?.second == true -> "Сейчас на уроке"
                            else -> "План дня"
                        }
                        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        val lessons = actualToday.count { !it.isCanceled && !it.isExtraActivity }
                        if (lessons == 0) Text(when {
                            actualToday.any { it.isCanceled } -> "Уроки отменены"
                            actualToday.any { it.isExtraActivity } -> "Сегодня только дополнительные занятия"
                            else -> dayMessage(today)
                        }) else Text(listOfNotNull("Уроков в расписании · $lessons",endOfDay?.let { "до $it" },
                            "Замен · " + actualToday.count { it.isReplacement && !it.isCanceled }).joinToString("   "))
                        if (parent) TextButton({ onNavigate(MainTab.ATTENDANCE) }) { Text("Посещаемость и проходы") }
                    }
                    TextButton({ onNavigate(MainTab.TOMORROW) }) { Text("Подготовка $dayTitle · $preparation  ›") }
                }
            }
            val notices = completions.filterValues { it == HomeworkSync.SENDING || it == HomeworkSync.UNCONFIRMED }
            if (notices.isNotEmpty()) item(key = "completion") {
                Column {
                    homeworkList.filter { it.id in notices }.forEach { task ->
                        TextButton({ onOpenHomeworkDetails(task) }) { Text(task.subject + " · " + notices[task.id]?.label()) }
                    }
                }
            }
            if (timerMode != null) {
                item(key = "school_countdown") {
                    ru.mesh.expressive.util.schoolCountdown(actualToday, clock.value.toLocalTime())?.let { remaining ->
                        MeshCountdownHero(remaining) { onOpenLessonDetails(remaining.lesson, null) }
                    }
                }
            }
            if (priorityLesson != null || priorityHomework != null) {
                item(key = "today_priority") {
                    val label = priorityLesson?.let {
                        "${if (it.isReplacement) "Замена" else "Контрольная"} · ${it.startTime} · ${it.subject}"
                    } ?: "Сдать сегодня · ${priorityHomework?.subject.orEmpty()}"
                    MeshTodayPriority(label, red = priorityLesson?.isReplacement == false) {
                        if (priorityLesson != null) onOpenLessonDetails(priorityLesson, null)
                        else if (priorityHomework != null) onOpenHomeworkDetails(priorityHomework)
                    }
                }
            }
            if (!epguSyncError.isNullOrBlank()) {
                item(key = "epgu_sync_error") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = if (LocalMeshModern.current) MaterialTheme.shapes.medium else ExpressiveCardShape,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = epguSyncError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onRefresh) {
                                Text("Повторить")
                            }
                        }
                    }
                }
            }

            // Demo Mode Banner
            if (!isLoggedIn) {
                item(key = "demo_banner") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ExpressiveCardShape)
                            .clickable { onNavigate(MainTab.AUTH) },
                        shape = if (LocalMeshModern.current) MaterialTheme.shapes.medium else ExpressiveCardShape,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = ReMeshIcons.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "Демонстрационный режим",
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                    Text(
                                        text = "Данные вымышлены. Нажмите для входа через mos.ru",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
                                    )
                                }
                            }
                            Icon(
                                imageVector = ReMeshIcons.ArrowForward,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
            }

            if (!adaptive && onLayoutChanged != null) {
                item(key = "customize_dashboard") {
                    DashboardHeading {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("Моя главная", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            TextButton(onClick = { showLayoutEditor = true }) { Text("Настроить") }
                        }
                    }
                }
            }
            ru.mesh.expressive.shared.AuroraFluid.focusBlocks(order,focusMode).filter { adaptive || it in dashboardLayout.visible }.forEach { blockId ->
                val blockSize = dashboardLayout.size(blockId)
                when (blockId) {
                    "DAY" -> {
            if (dayBreak == null) item(key = "daily_overview") { DashboardBlockLook(dashboardLayout.style(blockId)) {
                MeshDailyHero(
                    name = profile.firstName,
                    date = today.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMMM", java.util.Locale("ru"))),
                    upcoming = nextLesson,
                    emptyLabel = when {
                        today.toString() !in coveredDays -> dayMessage(today)
                        today.plusDays(1).toString() !in coveredDays -> "Расписание на завтра ещё не загружено"
                        else -> "На сегодня и завтра больше нет уроков"
                    },
                    homeworkSummary = "Задания $dayTitle · $preparation",
                    size = blockSize,
                    onSchedule = { onNavigate(MainTab.SCHEDULE) },
                    onLesson = onOpenLessonDetails
                )
                if (evening && tomorrowHw.isNotEmpty()) {
                    Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        tomorrowHw.take(if (blockSize == 0) 1 else 2).forEach { task ->
                            TextButton(onClick = { onOpenHomeworkDetails(task) }) {
                                Text(task.subject, maxLines = 1)
                            }
                        }
                    }
                }
             }}
                    }
                    "SUMMARY" -> {
            item(key = "quick_summary") { DashboardBlockLook(dashboardLayout.style(blockId)) {
                val stats: @Composable (Modifier) -> Unit = { width ->
                    MeshQuickStat("Среднее · ReMesh", if (activeGpa > 0.0) String.format(java.util.Locale.getDefault(), "%.2f", activeGpa) else "—", gradePeriod, ReMeshIcons.Grade, width, compact = blockSize == 0) { onSelectGradePeriod?.invoke() ?: onNavigate(MainTab.MARKS) }
                    MeshQuickStat("Домашние задания", homeworkState.count(homeworkList.count { !it.isDone }),
                        homeworkState.hint.ifEmpty { "Не выполнено" }, ReMeshIcons.EditNote, width, compact = blockSize == 0) { onNavigate(MainTab.HOMEWORK) }
                }
                if (blockSize == 2) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    stats(Modifier.fillMaxWidth())
                } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    stats(Modifier.weight(1f))
                }
             }}
                    }
                    "RECENT_MARKS" -> {
                        item(key = "recent_marks") { DashboardBlockLook(dashboardLayout.style(blockId)) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                DashboardHeading(dashboardLayout.style(blockId)?.rgb != null) {
                                    MeshSectionTitle("Последние оценки", "Все") { onNavigate(MainTab.MARKS) }
                                    if (recentMarks.isEmpty()) Text("Пока нет загруженных оценок", style = MaterialTheme.typography.bodyMedium)
                                }
                                recentMarks.take(listOf(3, 5, 8)[blockSize]).forEach { (subject, mark) ->
                                    MeshCard(Modifier.fillMaxWidth().clickable { openRecent(mark) }) {
                                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text(subject, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(mark.rawValue, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge,
                                                color = if (dashboardLayout.style(blockId)?.rgb != null ||
                                                    LocalUiCustomization.current[UiOption.HIGH_CONTRAST] == 1)
                                                    MaterialTheme.colorScheme.onSurface else when (mark.rawValue) {
                                                    "5" -> if (MaterialTheme.colorScheme.surface.luminance() < .4f) Color(0xFFBDF7D9) else Color(0xFF196442)
                                                    "4" -> if (MaterialTheme.colorScheme.surface.luminance() < .4f) Color(0xFFFFD28A) else Color(0xFF835000)
                                                    else -> MaterialTheme.colorScheme.onSurface
                                                })
                                        }
                                    }
                                }
                            }
                        } }
                    }
                    "SCHEDULE" -> {
            item(key = "schedule_header") { DashboardBlockLook(dashboardLayout.style(blockId)) {
                DashboardHeading(dashboardLayout.style(blockId)?.rgb != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        MeshSectionTitle("Расписание", "Вся неделя") { onNavigate(MainTab.SCHEDULE) }
                        ExpressiveChipSegmentedToggle(
                            items = if (next > today.plusDays(1)) DashboardDay.entries.toList()
                                else listOf(DashboardDay.TODAY, DashboardDay.TOMORROW),
                            selectedItem = selectedDay,
                            onItemSelected = onSelectDashboardDay,
                            modifier = Modifier.align(Alignment.End),
                            label = { when (it) {
                                DashboardDay.TODAY -> "Сегодня"
                                DashboardDay.TOMORROW -> "Завтра"
                                DashboardDay.NEXT -> next.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM"))
                            } }
                        )
                    }
                }
             }}
            val selectedDate = when (selectedDay) {
                DashboardDay.TODAY -> today
                DashboardDay.TOMORROW -> today.plusDays(1)
                DashboardDay.NEXT -> next
            }
            val currentSchedule = if (week.isNotEmpty()) visibleWeek.lessonsOn(selectedDate)
                else if (selectedDay == DashboardDay.TODAY) actualToday else scheduleTomorrow
            if (currentSchedule.isEmpty()) {
                item(key = "schedule_empty") { DashboardBlockLook(dashboardLayout.style(blockId)) {
                    ru.mesh.expressive.ui.components.ExpressiveEmptyState(dayMessage(selectedDate),
                        if (selectedDate.toString() in coveredDays) "Можно выбрать другой день" else "Потяните вниз для обновления",
                        ReMeshIcons.EventBusy)
                 }}
            } else {
                itemsIndexed(items = currentSchedule, key = { index, lesson -> "lesson_${selectedDate}_${index}_${lesson.id}" }, contentType = { _, _ -> "lesson" }) { _, lesson ->
                    DashboardBlockLook(dashboardLayout.style(blockId)) {
                        LessonCard(lesson = lesson, isCompact = blockSize == 0 || (blockSize == 1 && isCompactSchedule),
                            emphasized = blockSize == 2, onClick = { origin -> onOpenLessonDetails(lesson, origin) })
                    }
                }
            }
                    }
                    "HOMEWORK" -> {
            item(key = "homework_header") { DashboardBlockLook(dashboardLayout.style(blockId)) {
                DashboardHeading(dashboardLayout.style(blockId)?.rgb != null) {
                    Column {
                        MeshSectionTitle(sectionTitle, "Все") { onNavigate(MainTab.HOMEWORK) }
                        if (displayedHw.isNotEmpty() && homeworkState != HomeworkListState.READY) {
                            Text(homeworkState.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
             }}
            if (displayedHw.isEmpty()) {
                item(key = "homework_empty") { DashboardBlockLook(dashboardLayout.style(blockId)) {
                    if (homeworkState != HomeworkListState.READY) {
                        MeshCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp)) {
                                Text(homeworkState.hint, style = MaterialTheme.typography.titleMedium)
                                if (!isRefreshing) TextButton(onRefresh) { Text("Обновить задания") }
                            }
                        }
                    } else {
                        ru.mesh.expressive.ui.components.ExpressiveEmptyState(
                            "Нет активных заданий", if (homeworkList.isEmpty()) "Домашних заданий не найдено" else "Все задания отмечены выполненными",
                            ReMeshIcons.CheckCircleOutline)
                    }
                 }}
            } else {
                itemsIndexed(items = if (blockSize == 0) displayedHw.take(1) else if (blockSize == 2) (if (hasTomorrowHw) tomorrowHw else homeworkList.filterNot { it.isDone }).take(5) else displayedHw, key = { index, hw -> "homework_${index}_${hw.id}" }, contentType = { _, _ -> "homework" }) { _, hw ->
                    DashboardBlockLook(dashboardLayout.style(blockId)) { HomeworkCard(
                        homework = hw, today = today, sync = completions[hw.id],
                        onClick = { onOpenHomeworkDetails(hw) }, onToggle = { onToggleHomework(hw) }
                    ) }
                }
            }
                    }
                    "SERVICES" -> {
            item(key = "services_header") { DashboardBlockLook(dashboardLayout.style(blockId)) {
                DashboardHeading(dashboardLayout.style(blockId)?.rgb != null) {
                    Text("Школьные сервисы", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
            }}
            item(key = "services") { DashboardBlockLook(dashboardLayout.style(blockId)) {
                val stats: @Composable (Modifier) -> Unit = { width ->
                    MeshQuickStat("Москвёнок", String.format(java.util.Locale.getDefault(), "%.2f ₽", meals.clientBalanceRub), "Баланс питания", ReMeshIcons.Restaurant, width, compact = blockSize == 0) { onNavigate(MainTab.MEALS) }
                    MeshQuickStat("Посещаемость", "Входы", "Проходы и пропуски", ReMeshIcons.CheckCircle, width, compact = blockSize == 0) { onNavigate(MainTab.ATTENDANCE) }
                }
                if (blockSize == 2) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    stats(Modifier.fillMaxWidth())
                } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    stats(Modifier.weight(1f))
                }
             }}
                    }
                    "VACATIONS" -> {
        // Каникулы и учебные периоды внизу экрана
        item(key = "vacations_card") { DashboardBlockLook(dashboardLayout.style(blockId)) {
            Spacer(modifier = Modifier.height(listOf(0.dp, 6.dp, 14.dp)[blockSize]))
            vacationsCard(blockSize)
         }}
                    }
                    else -> Unit
                }
            }
    }
}
}

@Composable
fun SegmentedPill(
    title: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val bgColor by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 400f),
        label = "pillBg"
    )
    val textColor by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "pillText"
    )

    Box(
        modifier = Modifier
            .clip(PillShape)
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = textColor
        )
    }
}

private fun isLessonCurrentlyOngoing(lesson: LessonScheduleItem): Boolean {
    if (lesson.isCanceled) return false
    if (lesson.isOngoing) return true
    return try {
        val now = java.util.Calendar.getInstance()
        if (lesson.date.isNotBlank()) {
            val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(now.time)
            if (lesson.date != today) return false
        }
        val currentSeconds = now.get(java.util.Calendar.HOUR_OF_DAY) * 3600 +
            now.get(java.util.Calendar.MINUTE) * 60 +
            now.get(java.util.Calendar.SECOND)
        val startParts = lesson.startTime.split(":")
        val endParts = lesson.endTime.split(":")
        if (startParts.size >= 2 && endParts.size >= 2) {
            val startSeconds = (startParts[0].trim().toInt() * 60 + startParts[1].trim().toInt()) * 60
            val endSeconds = (endParts[0].trim().toInt() * 60 + endParts[1].trim().toInt()) * 60
            currentSeconds in startSeconds until endSeconds
        } else {
            false
        }
    } catch (_: Exception) {
        false
    }
}

private fun calculateLessonProgress(startTime: String, endTime: String): Float {
    return try {
        val now = java.util.Calendar.getInstance()
        val currentSeconds = now.get(java.util.Calendar.HOUR_OF_DAY) * 3600 +
            now.get(java.util.Calendar.MINUTE) * 60 +
            now.get(java.util.Calendar.SECOND)
        val startParts = startTime.split(":")
        val endParts = endTime.split(":")
        if (startParts.size >= 2 && endParts.size >= 2) {
            val startSeconds = (startParts[0].trim().toInt() * 60 + startParts[1].trim().toInt()) * 60
            val endSeconds = (endParts[0].trim().toInt() * 60 + endParts[1].trim().toInt()) * 60
            if (endSeconds > startSeconds) {
                return ((currentSeconds - startSeconds).toFloat() / (endSeconds - startSeconds).toFloat())
                    .coerceIn(0f, 1f)
            }
        }
        0f
    } catch (_: Exception) {
        0f
    }
}

@Composable
private fun rememberLessonProgress(startTime: String, endTime: String): Float {
    var rawProgress by remember(startTime, endTime) {
        mutableFloatStateOf(calculateLessonProgress(startTime, endTime))
    }
    LaunchedEffect(startTime, endTime) {
        while (true) {
            rawProgress = calculateLessonProgress(startTime, endTime)
            kotlinx.coroutines.delay(10_000L)
        }
    }
    val animatedProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = spring(
            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy,
            stiffness = androidx.compose.animation.core.Spring.StiffnessLow
        ),
        label = "lesson_progress"
    )
    return animatedProgress
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LessonCard(
    lesson: LessonScheduleItem,
    isCompact: Boolean = false,
    emphasized: Boolean = false,
    onClick: ((Offset?) -> Unit)? = null
) {
    val view = LocalView.current
    var origin by remember(lesson.id) { mutableStateOf<Offset?>(null) }
    val clipboard = LocalClipboardManager.current
    var radialOpen by remember(lesson.id) { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    if (radialOpen && onClick != null) {
        val actions = buildList {
            add(RadialAction("Об уроке", ReMeshIcons.Info) { onClick(origin) })
            add(RadialAction("Копировать урок", ReMeshIcons.ContentCopy) { clipboard.setText(AnnotatedString(listOf(lesson.subject, "${lesson.startTime}–${lesson.endTime}", lesson.room).filter{it.isNotBlank()}.joinToString(" · "))) })
            if (lesson.teacherName.isNotBlank()) add(RadialAction("Копировать ФИО", ReMeshIcons.Person) { clipboard.setText(AnnotatedString(lesson.teacherName)) })
            if (!lesson.homework.isNullOrBlank()) add(RadialAction("Копировать ДЗ", ReMeshIcons.Assignment) { clipboard.setText(AnnotatedString(lesson.homework.orEmpty())) })
        }
        RadialActionsDialog(actions, { radialOpen = false })
    }
    val lessonClick = if(onClick != null) Modifier.reMeshPress(interaction,.985f).combinedClickable(interactionSource=interaction,indication=null,
        onClick={ onClick(origin) }, onLongClick={ radialOpen=true }) else Modifier
    val trackTitle = Modifier.onGloballyPositioned { origin = it.onScreenPosition(view) }
    var isOngoing by remember(lesson.id, lesson.date, lesson.startTime, lesson.endTime, lesson.isOngoing, lesson.isCanceled) {
        mutableStateOf(isLessonCurrentlyOngoing(lesson))
    }
    LaunchedEffect(lesson.id, lesson.date, lesson.startTime, lesson.endTime, lesson.isOngoing, lesson.isCanceled) {
        while (true) {
            isOngoing = isLessonCurrentlyOngoing(lesson)
            kotlinx.coroutines.delay(10_000L)
        }
    }
    if (isCompact) {
        val compactShape = if (LocalMeshModern.current) MaterialTheme.shapes.medium else RoundedCornerShape(14.dp)
        val compactColor = if (isOngoing)
            MaterialTheme.colorScheme.primaryContainer
        else
            MaterialTheme.colorScheme.surfaceContainerLow
        MeshCard(
            modifier = Modifier
                .fillMaxWidth()
                .clip(compactShape)
                .then(lessonClick),
            shape = compactShape,
            containerColor = compactColor
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                if (isOngoing) {
                    val progress = rememberLessonProgress(lesson.startTime, lesson.endTime)
                    Box(modifier = Modifier.matchParentSize()) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(fraction = progress)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                        )
                    }
                    Box(
                        modifier = Modifier.matchParentSize(),
                        contentAlignment = Alignment.BottomStart
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .background(MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.12f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(fraction = progress)
                                    .background(
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                                        shape = RoundedCornerShape(topEnd = 2.dp, bottomEnd = 2.dp)
                                    )
                            )
                        }
                    }
                }
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (lesson.isOngoing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.size(24.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "${lesson.lessonNumber}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (lesson.isOngoing) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${lesson.startTime}–${lesson.endTime}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (lesson.room.isNotBlank() && lesson.room != "—") {
                            Text(
                                text = " • ${lesson.room}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = lesson.subject,
                            modifier = trackTitle,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    val hasMark = lesson.mark != null || lesson.isPoint || !lesson.rawMark.isNullOrBlank()
                    if (hasMark) {
                        val isPt = lesson.isPoint || lesson.rawMark?.endsWith(".") == true || lesson.rawMark == "."
                        val markText = when {
                            !lesson.rawMark.isNullOrBlank() -> lesson.rawMark!!
                            isPt -> if (lesson.mark != null) "${lesson.mark}." else "•"
                            lesson.mark != null -> "${lesson.mark}"
                            else -> "•"
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isPt) ScoreOrangeContainer else MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = markText,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isPt) ScoreOrange else MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }

                LessonStatusBadges(lesson, Modifier.padding(top = 6.dp))
                if (!lesson.homework.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "ДЗ: ${lesson.homework}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
    } else {
        // Standard view: cabinet moved to time row, teacher removed completely
        MeshCard(
            modifier = Modifier
                .fillMaxWidth()
                .clip(meshCardShape())
                .then(lessonClick),
            containerColor = if (isOngoing)
                MaterialTheme.colorScheme.primaryContainer
            else
                MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                if (isOngoing) {
                    val progress = rememberLessonProgress(lesson.startTime, lesson.endTime)
                    Box(modifier = Modifier.matchParentSize()) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(fraction = progress)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                        )
                    }
                    Box(
                        modifier = Modifier.matchParentSize(),
                        contentAlignment = Alignment.BottomStart
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.5.dp)
                                .background(MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.12f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(fraction = progress)
                                    .background(
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                                        shape = RoundedCornerShape(topEnd = 2.dp, bottomEnd = 2.dp)
                                    )
                            )
                        }
                    }
                }
                Column(modifier = Modifier.padding(if (emphasized) 21.dp else 16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = CircleShape,
                            color = if (lesson.isOngoing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.size(30.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "${lesson.lessonNumber}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (lesson.isOngoing) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        val timeAndRoom = buildString {
                            append("${lesson.startTime} – ${lesson.endTime}")
                            if (lesson.room.isNotBlank() && lesson.room != "—") {
                                append(" • ${lesson.room}")
                            }
                        }
                        Text(
                            text = timeAndRoom,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    val hasDetailedMark = lesson.mark != null || lesson.isPoint || !lesson.rawMark.isNullOrBlank()
                    if (hasDetailedMark) {
                        val isPt = lesson.isPoint || lesson.rawMark?.endsWith(".") == true || lesson.rawMark == "."
                        val markText = when {
                            !lesson.rawMark.isNullOrBlank() -> lesson.rawMark!!
                            isPt -> if (lesson.mark != null) "${lesson.mark}." else "•"
                            lesson.mark != null -> "${lesson.mark}"
                            else -> "•"
                        }
                        val prefix = if (isPt) "Точка: " else "Оценка: "
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isPt) ScoreOrangeContainer else MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "$prefix$markText${if (lesson.markWeight > 1.0) " (вес ${lesson.markWeight.toInt()})" else ""}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isPt) ScoreOrange else MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = lesson.subject,
                            modifier = trackTitle,
                        style = if (emphasized) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (lesson.isOngoing) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = PillShape,
                            color = MaterialTheme.colorScheme.primary
                        ) {
                            Text(
                                text = "ИДЕТ СЕЙЧАС",
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 9.sp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }
                }

                LessonStatusBadges(lesson, Modifier.padding(top = 8.dp))
                if (!lesson.homework.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "ДЗ: ",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = lesson.homework,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeworkCard(
    homework: HomeworkItem,
    today: java.time.LocalDate = java.time.LocalDate.now(),
    sync: HomeworkSync? = null,
    onClick: () -> Unit = {},
    onToggle: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val dates = homework.datesOn(today)
    var radialOpen by remember(homework.id) { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    if(radialOpen) RadialActionsDialog(buildList {
        add(RadialAction("Открыть", ReMeshIcons.Assignment, run = onClick))
        if(homework.description.isNotBlank()) add(RadialAction("Копировать ДЗ", ReMeshIcons.ContentCopy) { clipboard.setText(AnnotatedString(homework.description)) })
        if (sync != HomeworkSync.SENDING) add(RadialAction(homework.completionAction(), ReMeshIcons.Check, run = onToggle))
        val deadline = dates.due
        if(deadline.isNotBlank()) add(RadialAction("Копировать срок", ReMeshIcons.CalendarMonth) { clipboard.setText(AnnotatedString(deadline)) })
    }, { radialOpen=false })
    MeshCard(
        modifier = Modifier
            .fillMaxWidth()
            .reMeshPress(interaction,.98f).combinedClickable(interactionSource=interaction,indication=null,onClick=onClick,onLongClick={radialOpen=true}),
        containerColor = if (homework.isDone)
            MaterialTheme.colorScheme.surfaceContainerLowest
        else
            MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = homework.isDone,
                enabled = sync != HomeworkSync.SENDING,
                onCheckedChange = { onToggle() },
                colors = CheckboxDefaults.colors(
                    checkedColor = MaterialTheme.colorScheme.primary
                )
            )

            Spacer(modifier = Modifier.width(8.dp))

            Column(modifier = Modifier.weight(1f)) {
                if (sync == HomeworkSync.LOCAL) Text(sync.label(), style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.width(3.dp).height(18.dp).background(subjectAccent(homework.subject), MaterialTheme.shapes.small))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = homework.subject,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    val dateBadgeText = dates.badge
                    if (dateBadgeText.isNotBlank()) {
                        val isUrgent = dates.urgent
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = PillShape,
                            color = if (isUrgent) ScoreOrangeContainer else MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = dateBadgeText,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isUrgent) ScoreOrange else MaterialTheme.colorScheme.onSurfaceVariant,
                                softWrap = false,
                                maxLines = 1
                            )
                        }
                    }
                }
                Text(
                    text = homework.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (homework.isDone) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f) else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (homework.hasDigitalTest) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        shape = PillShape,
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = "Цифровой тест ЦДЗ",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true, device = "id:pixel_8")
@Composable
fun DashboardScreenPreview() {
    MeshExpressiveTheme(dynamicColor = false) {
        DashboardContent(
            profile = StudentProfile(
                firstName = "Александр",
                lastName = "Смирнов",
                className = "10 \"А\"",
                schoolName = "Школа № 1502",
                gpa = 4.82
            ),
            scheduleToday = listOf(
                LessonScheduleItem(
                    id = "1",
                    subject = "Алгебра и начала анализа",
                    room = "304",
                    startTime = "08:30",
                    endTime = "09:15",
                    teacherName = "Иванова Е. В.",
                    isOngoing = false
                ),
                LessonScheduleItem(
                    id = "2",
                    subject = "Информатика",
                    room = "214",
                    startTime = "09:30",
                    endTime = "10:15",
                    teacherName = "Петров С. А.",
                    isOngoing = true
                ),
                LessonScheduleItem(
                    id = "3",
                    subject = "Физика",
                    room = "108",
                    startTime = "10:30",
                    endTime = "11:15",
                    teacherName = "Сидорова М. Н.",
                    isOngoing = false
                )
            ),
            scheduleTomorrow = emptyList(),
            homeworkList = listOf(
                HomeworkItem(
                    id = "101",
                    subject = "Алгебра",
                    description = "Параграф 14, № 14.1 - 14.8 решить в тетради",
                    dueDate = "Завтра",
                    isDone = false
                ),
                HomeworkItem(
                    id = "102",
                    subject = "Физика",
                    description = "Подготовиться к лабораторной работе №3",
                    dueDate = "Завтра",
                    isDone = false
                )
            ),
            meals = MealsBalance(
                clientBalanceRub = 450.50
            ),
            dashboardDay = DashboardDay.TODAY,
            isCompactSchedule = false,
            isRefreshing = false,
            activeGpa = 4.82,
            isLoggedIn = true,
            onRefresh = {},
            onNavigate = {},
            onSelectDashboardDay = {},
            onOpenLessonDetails = { _, _ -> },
            onOpenHomeworkDetails = {},
            onToggleHomework = {},
            vacationsCard = {}
        )
    }
}
