package ru.mesh.expressive.ui.screens

import ru.mesh.expressive.util.buildHomeworkBoard
import ru.mesh.expressive.util.HomeworkFilter
import ru.mesh.expressive.util.lessonsOn
import ru.mesh.expressive.util.hasDayData
import ru.mesh.expressive.util.runningFraction
import ru.mesh.expressive.util.dayAgenda
import ru.mesh.expressive.util.withAttendance
import ru.mesh.expressive.ui.components.StudySwitch
import ru.mesh.expressive.util.upcomingAt
import ru.mesh.expressive.util.restoredHomeDay
import ru.mesh.expressive.util.dashboardSelection
import ru.mesh.expressive.ui.components.currentDiaryDate
import ru.mesh.expressive.ui.components.rememberSchoolClock
import ru.mesh.expressive.util.HomeworkListState
import ru.mesh.expressive.util.listState
import ru.mesh.expressive.data.model.HomeworkCoverage
import ru.mesh.expressive.data.model.HomeworkSync
import ru.mesh.expressive.ui.components.label
import ru.mesh.expressive.ui.icons.ReMeshIcons
import androidx.compose.ui.geometry.Offset
import ru.mesh.expressive.ui.components.MeshCard
import ru.mesh.expressive.ui.components.LocalFloatingDockClearance
import ru.mesh.expressive.ui.components.auroraGlass
import ru.mesh.expressive.ui.components.reactiveGlass
import ru.mesh.expressive.ui.components.reMeshPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import ru.mesh.expressive.ui.components.LocalFluidEffectsAllowed
import ru.mesh.expressive.ui.components.OriginAnchor
import ru.mesh.expressive.ui.components.reMeshCascadeItem
import ru.mesh.expressive.ui.components.reMeshDepthTransition
import ru.mesh.expressive.ui.components.reMeshMotionEnabled
import ru.mesh.expressive.ui.components.reMeshSpring
import ru.mesh.expressive.ui.components.rememberReMeshCascade
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import ru.mesh.expressive.data.model.*
import ru.mesh.expressive.ui.components.ExpressivePullToRefreshBox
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
        colors.copy(surfaceContainerLow = it, surfaceContainer = it, surfaceContainerHigh = it, surface = it, primaryContainer = it,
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
    val rawWeek by viewModel.weekSchedule.collectAsState()
    val attendance by viewModel.attendance.collectAsState()
    val week = remember(rawWeek, attendance.days) { rawWeek.withAttendance(attendance.days) }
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

    val filteredToday = remember(week, today, hideExtraActivities) { week.lessonsOn(today, hideExtraActivities) }
    val filteredTomorrow = remember(week, today, hideExtraActivities) { week.lessonsOn(today.plusDays(1), hideExtraActivities) }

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
        onScheduleDay = viewModel::openScheduleOn,
        onScheduleWeek = { viewModel.openScheduleOn(it, week = true) },
        onPreparation = viewModel::openPreparationOn,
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
        openRecentWithOrigin = { mark, origin -> viewModel.openMarkDetails(mark, origin) },
        onSelectGradePeriod = { showGradePeriods = true },
        epguSyncError = epguSyncError,
        isLoggedIn = viewModel.isLoggedIn,
        onRefresh = { viewModel.refreshData() },
        onNavigate = onNavigate,
        onSelectDashboardDay = { manualDay = "$today/${it.name}" },
        onOpenLessonDetails = { lesson, origin -> viewModel.openLessonDetails(lesson, origin) },
        onOpenHomeworkDetails = { viewModel.openHomeworkDetails(it) },
        onOpenHomeworkDetailsWithOrigin = { hw, origin -> viewModel.openHomeworkDetails(hw, origin = origin) },
        onToggleHomework = { viewModel.toggleHomework(it) },
        layoutSpec = layoutSpec,
        onLayoutChanged = viewModel::setDashboardLayoutSpec,
        vacationsCard = { size ->
            ru.mesh.expressive.ui.components.VacationsCard(viewModel = viewModel, cardSize = size)
        }
    )
}

@OptIn(ExperimentalFoundationApi::class)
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
    openRecentWithOrigin: ((MarkItem, Offset?) -> Unit)? = null,
    onOpenHomeworkDetailsWithOrigin: ((HomeworkItem, Offset?) -> Unit)? = null,
    onScheduleDay: (java.time.LocalDate) -> Unit = { onNavigate(MainTab.SCHEDULE) },
    onScheduleWeek: (java.time.LocalDate) -> Unit = onScheduleDay,
    onPreparation: (java.time.LocalDate) -> Unit = { onNavigate(MainTab.TOMORROW) },
    clock: State<java.time.LocalDateTime> = rememberSchoolClock(week, active),
    vacationsCard: @Composable (Int) -> Unit = {}
) {
    val dashOptions = LocalUiCustomization.current
    val dashMotion = reMeshMotionEnabled()
    val dashFluid = LocalFluidEffectsAllowed.current && dashOptions[UiOption.FOCUS_MODE] == 0
    val dashHighContrast = dashOptions[UiOption.HIGH_CONTRAST] == 1
    val dashView = LocalView.current
    val focusMode = dashOptions[UiOption.FOCUS_MODE] == 1
    val dashboardLayout = remember(layoutSpec, adaptive) { ru.mesh.expressive.ui.layout.DashboardLayout.decode(if (adaptive) "" else layoutSpec) }
    var showLayoutEditor by rememberSaveable { mutableStateOf(false) }
    if (showLayoutEditor && onLayoutChanged != null) {
        DashboardLayoutEditor(layoutSpec, onLayoutChanged) { showLayoutEditor = false }
    }
    val now by remember(clock) { derivedStateOf { clock.value.withSecond(0).withNano(0) } }
    val today = now.toLocalDate()
    val visibleWeek = remember(week, hiddenExtra) {
        if (hiddenExtra) week.mapValues { (_, rows) -> rows.filterNot { it.isExtraActivity } } else week
    }
    val selectedDay = remember(now, visibleWeek, dashboardDay) {
        dashboardSelection(now, visibleWeek, dashboardDay)
    }
    val actualToday = remember(week, visibleWeek, scheduleToday, today) {
        if (week.isNotEmpty()) visibleWeek.lessonsOn(today) else scheduleToday.filter {
            it.date.isBlank() || it.date.substringBefore('T') == today.toString()
        }
    }
    val nextLesson = remember(week, now, hiddenExtra, scheduleToday, scheduleTomorrow, actualToday) {
        if (week.isEmpty()) ru.mesh.expressive.util.upcomingLesson(actualToday, scheduleTomorrow, now.toLocalTime())
        else week.upcomingAt(now, hiddenExtra)?.upcoming
    }
    fun known(day: java.time.LocalDate) = day.toString() in coveredDays && week.hasDayData(day)
    fun dayMessage(day: java.time.LocalDate): String = when {
        hiddenExtra && week.lessonsOn(day).any { it.isExtraActivity } -> "Дополнительные занятия скрыты фильтром"
        known(day) -> "На этот день уроков нет"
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
    val agenda = remember(actualToday, now, timerMode) {
        dayAgenda(actualToday, now, if (timerMode != null) ru.mesh.expressive.util.schoolCountdown(actualToday, clock.value.toLocalTime()) else null)
    }
    val endOfDay = agenda.lastBell
    val evening = endOfDay?.let { now.toLocalTime() >= it } == true
    val priorityLesson = remember(actualToday, adaptive, timerMode, agenda, now) {
        actualToday.filter {
            !it.isCanceled && (!(adaptive || timerMode != null) || (it != agenda.focus && it != agenda.following)) &&
                (it.isReplacement || it.isControlWork ||
                it.lessonFormName?.contains("контрольн", ignoreCase = true) == true) &&
                ru.mesh.expressive.util.parseLessonTime(it.endTime)?.let { end -> end > now.toLocalTime() } == true
        }.minByOrNull { it.startTime }
    }
    val priorityHomework = remember(homeworkList, today) {
        homeworkList.firstOrNull {
            !it.isDone && ru.mesh.expressive.util.homeworkDeadline(it) == today
        }
    }
    val feedState = androidx.compose.foundation.lazy.rememberLazyListState()
    val next = remember(today, week) { ru.mesh.expressive.util.nextLessonDate(today, week) }
    val dayTitle = remember(next) { "к " + next.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM")) }
    val nextBoard = remember(homeworkList, today, next) {
        buildHomeworkBoard(homeworkList, today, next, HomeworkFilter.NEXT)
    }
    val tomorrowHw = remember(nextBoard) { nextBoard.rows.map { it.task }.filterNot { it.isDone } }
    val homeworkState = homeworkCoverage.listState(today, homeworkList.isNotEmpty(), isRefreshing, !isLoggedIn)
    val nextState = homeworkCoverage.listState(today, nextBoard.total > 0, isRefreshing, !isLoggedIn, listOf(next))
    val preparation = when {
        nextState != HomeworkListState.READY -> nextState.hint
        nextBoard.total == 0 -> "заданий нет"
        nextBoard.rows.any { it.task.pendingCompletion != null } -> "проверьте синхронизацию отметок"
        tomorrowHw.isEmpty() -> "все задания отмечены"
        else -> "осталось ${tomorrowHw.size} из ${nextBoard.total}"
    }

    val order = remember(adaptive, dashboardLayout, parent, evening, endOfDay) {
        when {
            !adaptive -> dashboardLayout.order
            parent && evening -> listOf("HOMEWORK", "RECENT_MARKS", "SERVICES", "SCHEDULE", "VACATIONS")
            parent && endOfDay != null -> listOf("SCHEDULE", "RECENT_MARKS", "HOMEWORK", "SERVICES", "VACATIONS")
            parent -> listOf("RECENT_MARKS", "HOMEWORK", "SERVICES", "SCHEDULE", "VACATIONS")
            evening || endOfDay == null -> listOf("HOMEWORK","RECENT_MARKS","SCHEDULE","SUMMARY","SERVICES","VACATIONS")
            else -> listOf("SCHEDULE","HOMEWORK","RECENT_MARKS","SUMMARY","SERVICES","VACATIONS")
        }
    }
    val hasTomorrowHw = tomorrowHw.isNotEmpty()
    val sectionTitle = if (hasTomorrowHw) "Задания $dayTitle" else "Ближайшие задания"
    val displayedHw = remember(homeworkList, today, next, hasTomorrowHw, tomorrowHw) {
        if (hasTomorrowHw) tomorrowHw else {
            val rows = buildHomeworkBoard(homeworkList, today, next, HomeworkFilter.DEADLINE).rows
            rows.sortedBy { row -> when {
                row.date == null -> 2
                row.date < today -> 1
                else -> 0
            } }.map { it.task }
        }
    }
    val scheduleCascade = rememberReMeshCascade(selectedDay to adaptive)
    val modeCascade = rememberReMeshCascade(adaptive)
    val installedMods by ru.mesh.expressive.data.local.ReMeshModStore.mods.collectAsState()
    val dashboardMods = remember(installedMods) {
        installedMods.filter {
            it.enabled &&
                it.pkg.targetsSlot(ru.mesh.expressive.data.model.ModSlot.DASHBOARD_CARD) &&
                (it.pkg.html.isNotEmpty() || it.pkg.script.isNotEmpty())
        }
    }
    val hasDashboardTopMods = remember(installedMods) {
        installedMods.any {
            it.enabled &&
                it.pkg.targetsSlot(ru.mesh.expressive.data.model.ModSlot.DASHBOARD_TOP) &&
                (it.pkg.html.isNotEmpty() || it.pkg.script.isNotEmpty())
        }
    }
    var fullscreenMod by remember { mutableStateOf<ru.mesh.expressive.data.model.ReMeshModPackage?>(null) }
    val activeHomeworkCount = remember(homeworkList) { homeworkList.count { !it.isDone } }
    val modSnapshot = remember(profile, activeGpa, meals, homeworkList, activeHomeworkCount, actualToday, dashboardMods.isNotEmpty()) {
        if (dashboardMods.isEmpty()) null else ru.mesh.expressive.ui.components.ModDiarySnapshot(
            firstName = profile.firstName,
            className = profile.className,
            gpa = activeGpa,
            mealsBalanceRub = meals.clientBalanceRub,
            homeworkActiveCount = activeHomeworkCount,
            homeworkTotalCount = homeworkList.size,
            todayLessons = actualToday,
            homeworkItems = homeworkList
        )
    }
    val notices = remember(completions) {
        completions.filterValues { it == HomeworkSync.SENDING || it == HomeworkSync.UNCONFIRMED }
    }
    val noticeTasks = remember(homeworkList, notices) {
        if (notices.isEmpty()) emptyList() else homeworkList.filter { it.id in notices }
    }
    val visibleBlocks = remember(order, focusMode, adaptive, dashboardLayout) {
        ru.mesh.expressive.shared.AuroraFluid.focusBlocks(order, focusMode)
            .filter { adaptive || it in dashboardLayout.visible }
    }
    val selectedDate = remember(selectedDay, today, next) {
        when (selectedDay) {
            DashboardDay.TODAY -> today
            DashboardDay.TOMORROW -> today.plusDays(1)
            DashboardDay.NEXT -> next
        }
    }
    val currentSchedule = remember(week, visibleWeek, selectedDay, selectedDate, actualToday, scheduleTomorrow) {
        if (week.isNotEmpty()) visibleWeek.lessonsOn(selectedDate)
        else if (selectedDay == DashboardDay.TODAY) actualToday else scheduleTomorrow
    }
    val homeworkBlockSize = dashboardLayout.size("HOMEWORK")
    val keyedHw = remember(displayedHw, homeworkBlockSize) {
        if (displayedHw.isEmpty()) emptyList() else {
            val limit = when (homeworkBlockSize) { 0 -> 1; 2 -> 5; else -> 3 }
            val visibleHw = displayedHw.take(limit)
            val seenHw = HashMap<String, Int>(visibleHw.size)
            visibleHw.map { hw ->
                val n = seenHw[hw.id] ?: 0
                seenHw[hw.id] = n + 1
                (if (n == 0) "homework_${hw.id}" else "homework_${hw.id}_$n") to hw
            }
        }
    }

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
            if (hasDashboardTopMods) item(key = "mod_slot_dashboard_top", contentType = "remesh_mod_slot") {
                ru.mesh.expressive.ui.components.ModSlotCards(ru.mesh.expressive.data.model.ModSlot.DASHBOARD_TOP)
            }
            if (switchMode != null) item(key = "mode", contentType = "mode_switch") {
                val modeOptions = LocalUiCustomization.current
                val glassMode = LocalMeshGlass.current && modeOptions.allowsGlassEffects
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudySwitch(listOf(true, false), adaptive, { if (it) "По времени" else "Вручную" },
                        switchMode, Modifier.weight(1f), icon = { if (it) ReMeshIcons.Schedule else ReMeshIcons.Dashboard })
                    if (!adaptive && onLayoutChanged != null) {
                        if (glassMode) {
                            val track = ru.mesh.expressive.ui.components.rememberGlassTrack()
                            val buttonShape = MaterialTheme.shapes.large
                            val alpha = modeOptions.readingAlpha(
                                track.base,
                                track.ink,
                                modeOptions.glassAlpha(UiOption.GLASS_CARD, LocalMeshGlassOpacity.current),
                                LocalHasWallpaper.current
                            )
                            Surface(
                                onClick = { showLayoutEditor = true },
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                    .reactiveGlass(buttonShape, true)
                                    .auroraGlass(buttonShape, enabled = true, rim = modeOptions[UiOption.OUTLINE] != 2, sampleBackdrop = false),
                                shape = buttonShape,
                                color = track.base.copy(alpha = alpha),
                                contentColor = track.ink
                            ) {
                                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                    Icon(ReMeshIcons.Tune, "Настроить карточки главной")
                                }
                            }
                        } else {
                            FilledTonalIconButton({ showLayoutEditor = true }) {
                                Icon(ReMeshIcons.Tune, "Настроить карточки главной")
                            }
                        }
                    }
                }
            }
            if (switchMode != null || timerMode != null) item(key = "day_agenda", contentType = "day_agenda") {
                val timer = if (timerMode != null) ru.mesh.expressive.util.schoolCountdown(actualToday, clock.value.toLocalTime()) else null
                HomeAgenda(
                    today, agenda, timer, nextLesson,
                    emptyText = when {
                        actualToday.isNotEmpty() && actualToday.all { it.isCanceled } -> "Уроки отменены"
                        actualToday.any { !it.isCanceled && it.isExtraActivity } && agenda.lessons.isEmpty() -> "Только дополнительные занятия"
                        agenda.lessons.isNotEmpty() -> "Уточните время уроков"
                        else -> dayMessage(today)
                    },
                    adaptive = adaptive, childName = profile.firstName.takeIf { parent },
                    preparationTitle = "Подготовка $dayTitle", preparation = preparation.replaceFirstChar { it.titlecase() },
                    onOpen = { onOpenLessonDetails(it, null) },
                    onOpenWithOrigin = { lesson, origin -> onOpenLessonDetails(lesson, origin) },
                    onSchedule = { onScheduleDay(today) },
                    onPrepare = { onPreparation(next) },
                    onAttendance = { onNavigate(MainTab.ATTENDANCE) }
                )
            }
            if (noticeTasks.isNotEmpty()) item(key = "completion", contentType = "completion_notices") {
                Column {
                    noticeTasks.forEach { task ->
                        TextButton({ onOpenHomeworkDetails(task) }) { Text(task.subject + " · " + notices[task.id]?.label()) }
                    }
                }
            }
            if (priorityLesson != null || priorityHomework != null) {
                item(key = "today_priority", contentType = "today_priority") {
                    val label = priorityLesson?.let {
                        "${if (it.isReplacement) "Замена" else "Контрольная"} · ${it.startTime} · ${it.subject}"
                    } ?: "Срок сегодня · ${priorityHomework?.subject.orEmpty()}"
                    MeshTodayPriority(label, red = priorityLesson?.isReplacement == false) {
                        if (priorityLesson != null) onOpenLessonDetails(priorityLesson, null)
                        else if (priorityHomework != null) onOpenHomeworkDetails(priorityHomework)
                    }
                }
            }
            if (!epguSyncError.isNullOrBlank()) {
                item(key = "epgu_sync_error", contentType = "banner_error") {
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
                item(key = "demo_banner", contentType = "banner_demo") {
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

            visibleBlocks.forEach { blockId ->
                val blockSize = dashboardLayout.size(blockId)
                when (blockId) {
                    "DAY" -> {
            if (timerMode == null) item(key = "daily_overview", contentType = "daily_overview") { DashboardBlockLook(dashboardLayout.style(blockId)) {
                MeshDailyHero(
                    name = profile.firstName,
                    date = today.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMMM", java.util.Locale("ru"))),
                    upcoming = nextLesson,
                    emptyLabel = when {
                        !known(today) -> dayMessage(today)
                        !known(today.plusDays(1)) -> "Расписание на завтра ещё не загружено"
                        else -> "На сегодня и завтра больше нет уроков"
                    },
                    homeworkSummary = "Задания $dayTitle · $preparation",
                    size = blockSize,
                    onSchedule = { onScheduleDay(today) },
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
            item(key = "quick_summary", contentType = "quick_summary") { DashboardBlockLook(dashboardLayout.style(blockId)) {
                val stats: @Composable (Modifier) -> Unit = { width ->
                    MeshQuickStat("Среднее · ReMesh", if (activeGpa > 0.0) String.format(java.util.Locale.getDefault(), "%.2f", activeGpa) else "—", gradePeriod, ReMeshIcons.Grade, width, compact = blockSize == 0) { onSelectGradePeriod?.invoke() ?: onNavigate(MainTab.MARKS) }
                    MeshQuickStat("Домашние задания", homeworkState.count(activeHomeworkCount),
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
                        item(key = "recent_marks", contentType = "recent_marks") { DashboardBlockLook(dashboardLayout.style(blockId)) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                DashboardHeading(dashboardLayout.style(blockId)?.rgb != null) {
                                    MeshSectionTitle("Последние оценки", "Все") { onNavigate(MainTab.MARKS) }
                                    if (recentMarks.isEmpty()) Text("Пока нет загруженных оценок", style = MaterialTheme.typography.bodyMedium)
                                }
                                recentMarks.take(listOf(3, 5, 8)[blockSize]).forEachIndexed { markIndex, (subject, mark) ->
                                    val press = remember { MutableInteractionSource() }
                                    val markShape = ru.mesh.expressive.ui.components.meshCardShape()
                                    val markAnchor = remember { OriginAnchor() }
                                    MeshCard(
                                        Modifier.fillMaxWidth()
                                            .reMeshCascadeItem(modeCascade, markIndex, stepMillis = 28, maxItems = 5)
                                            .onGloballyPositioned { markAnchor.coordinates = it }
                                            .reMeshPress(press, .982f, markShape, MaterialTheme.colorScheme.primary)
                                            .clickable(interactionSource = press, indication = androidx.compose.foundation.LocalIndication.current) {
                                                openRecentWithOrigin?.invoke(mark, markAnchor.centerOnScreen(dashView)) ?: openRecent(mark)
                                            },
                                        shape = markShape
                                    ) {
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
            item(key = "schedule_header", contentType = "section_header") { DashboardBlockLook(dashboardLayout.style(blockId)) {
                DashboardHeading(dashboardLayout.style(blockId)?.rgb != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        MeshSectionTitle("Расписание", "Вся неделя") { onScheduleWeek(selectedDate) }
                        StudySwitch(
                            values = if (next > today.plusDays(1)) DashboardDay.entries.toList()
                                else listOf(DashboardDay.TODAY, DashboardDay.TOMORROW),
                            selected = selectedDay,
                            onSelect = onSelectDashboardDay,
                            label = { when (it) {
                                DashboardDay.TODAY -> "Сегодня"
                                DashboardDay.TOMORROW -> "Завтра"
                                DashboardDay.NEXT -> next.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM"))
                            } }
                        )
                    }
                }
             }}
            if (currentSchedule.isEmpty()) {
                item(key = "schedule_empty", contentType = "empty_state") { DashboardBlockLook(dashboardLayout.style(blockId)) {
                    AnimatedContent(
                        targetState = selectedDate,
                        transitionSpec = {
                            reMeshDepthTransition(
                                direction = if (targetState >= initialState) 1 else -1,
                                vertical = false,
                                tuning = dashOptions.motionTuning,
                                enabled = dashMotion,
                                fluid = dashFluid,
                                highContrast = dashHighContrast,
                                transitionStyle = dashOptions[UiOption.TRANSITION_STYLE]
                            )
                        },
                        label = "dashboardScheduleEmpty"
                    ) { emptyDate ->
                        ru.mesh.expressive.ui.components.ExpressiveEmptyState(dayMessage(emptyDate),
                            if (known(emptyDate)) "Можно выбрать другой день" else "Потяните вниз для обновления",
                            ReMeshIcons.EventBusy)
                    }
                 }}
            } else {
                itemsIndexed(items = currentSchedule, key = { index, lesson -> "lesson_${selectedDate}_${index}_${lesson.id}" }, contentType = { _, _ -> "lesson" }) { index, lesson ->
                    Box(
                        Modifier
                            .animateItemPlacement(reMeshSpring(dashOptions.motionTuning, dashMotion, fallbackDuration = 260))
                            .reMeshCascadeItem(scheduleCascade, index, stepMillis = 30, maxItems = 6)
                    ) {
                        DashboardBlockLook(dashboardLayout.style(blockId)) {
                            val elapsed by remember(clock, selectedDate, lesson) {
                                derivedStateOf {
                                    val instant = clock.value
                                    lesson.runningFraction(selectedDate, instant.withSecond(instant.second / 10 * 10).withNano(0))
                                }
                            }
                            LessonCard(lesson = lesson, elapsed = elapsed, isCompact = blockSize == 0 || (blockSize == 1 && isCompactSchedule),
                                emphasized = blockSize == 2, onClick = { origin -> onOpenLessonDetails(lesson, origin) })
                        }
                    }
                }
            }
                    }
                    "HOMEWORK" -> {
            item(key = "homework_header", contentType = "section_header") { DashboardBlockLook(dashboardLayout.style(blockId)) {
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
                item(key = "homework_empty", contentType = "empty_state") { DashboardBlockLook(dashboardLayout.style(blockId)) {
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
                itemsIndexed(items = keyedHw, key = { _, pair -> pair.first }, contentType = { _, _ -> "homework" }) { index, (_, hw) ->
                    Box(
                        Modifier
                            .animateItemPlacement(reMeshSpring(dashOptions.motionTuning, dashMotion, fallbackDuration = 280))
                            .reMeshCascadeItem(modeCascade, index, stepMillis = 30, maxItems = 5)
                    ) {
                        DashboardBlockLook(dashboardLayout.style(blockId)) {
                            HomeworkCard(
                                homework = hw, today = today, sync = completions[hw.id],
                                onClick = { onOpenHomeworkDetails(hw) },
                                onOpenWithOrigin = { origin ->
                                    onOpenHomeworkDetailsWithOrigin?.invoke(hw, origin) ?: onOpenHomeworkDetails(hw)
                                },
                                onToggle = { onToggleHomework(hw) }
                            )
                        }
                    }
                }
            }
                    }
                    "SERVICES" -> {
            item(key = "services_header", contentType = "section_header") { DashboardBlockLook(dashboardLayout.style(blockId)) {
                DashboardHeading(dashboardLayout.style(blockId)?.rgb != null) {
                    Text("Школьные сервисы", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
            }}
            item(key = "services", contentType = "services_card") { DashboardBlockLook(dashboardLayout.style(blockId)) {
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
        item(key = "vacations_card", contentType = "vacations_card") { DashboardBlockLook(dashboardLayout.style(blockId)) {
            Spacer(modifier = Modifier.height(listOf(0.dp, 6.dp, 14.dp)[blockSize]))
            vacationsCard(blockSize)
         }}
                    }
                    else -> Unit
                }
            }
            if (dashboardMods.isNotEmpty() && modSnapshot != null) {
                items(items = dashboardMods, key = { "remesh_mod_${it.pkg.id}" }, contentType = { "remesh_mod" }) { installed ->
                    ru.mesh.expressive.ui.components.ReMeshModDashboardCard(
                        mod = installed.pkg,
                        diarySnapshot = modSnapshot,
                        onNavigate = onNavigate,
                        onOpenFullscreen = { fullscreenMod = installed.pkg }
                    )
                }
            }
    }
    fullscreenMod?.let { pkg ->
        modSnapshot?.let { snap ->
            ru.mesh.expressive.ui.components.ReMeshModFullscreenDialog(
                mod = pkg,
                diarySnapshot = snap,
                onNavigate = { tab ->
                    fullscreenMod = null
                    onNavigate(tab)
                },
                onDismiss = { fullscreenMod = null }
            )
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
