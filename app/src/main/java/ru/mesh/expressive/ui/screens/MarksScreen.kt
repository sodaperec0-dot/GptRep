package ru.mesh.expressive.ui.screens

import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.ui.components.meshCardShape
import ru.mesh.expressive.ui.components.MeshCard
import ru.mesh.expressive.ui.components.ExpressiveIconButton

import ru.mesh.expressive.ui.components.ReMeshVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import ru.mesh.expressive.ui.components.MeshTextButton as TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.mesh.expressive.data.model.MarkItem
import ru.mesh.expressive.data.model.safeGradeWeight
import ru.mesh.expressive.data.model.RoundingLimits
import ru.mesh.expressive.data.model.StudyPeriodOption
import ru.mesh.expressive.data.model.SubjectPeriodInfo
import ru.mesh.expressive.data.model.SubjectSummary
import ru.mesh.expressive.ui.components.ExpressiveMarkPlaque
import ru.mesh.expressive.ui.components.ExpressivePullToRefreshBox
import ru.mesh.expressive.ui.components.LocalFluidEffectsAllowed
import ru.mesh.expressive.ui.components.M3ConnectedButtonGroup
import ru.mesh.expressive.ui.components.expressiveBounceClick
import ru.mesh.expressive.ui.components.OriginAnchor
import ru.mesh.expressive.ui.components.reMeshCascadeItem
import ru.mesh.expressive.ui.components.reMeshDepthTransition
import ru.mesh.expressive.ui.components.reMeshDialogEntrance
import ru.mesh.expressive.ui.components.reMeshMotionEnabled
import ru.mesh.expressive.ui.components.rememberReMeshCascade
import ru.mesh.expressive.ui.theme.*
import ru.mesh.expressive.ui.viewmodel.MarksViewMode
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel
import kotlin.math.ceil

@Composable
fun MarksScreen(viewModel: MeshMainViewModel) {
    val viewMode by viewModel.marksViewMode.collectAsState()
    val uiOptions = LocalUiCustomization.current
    val motion = reMeshMotionEnabled()
    val fluid = LocalFluidEffectsAllowed.current && uiOptions[UiOption.FOCUS_MODE] == 0
    val highContrast = uiOptions[UiOption.HIGH_CONTRAST] == 1
    val transitionStyle = uiOptions[UiOption.TRANSITION_STYLE]
    val marksMods by ru.mesh.expressive.data.local.ReMeshModStore.mods.collectAsState()
    val hasMarksTopMods = remember(marksMods) {
        marksMods.any {
            it.enabled &&
                it.pkg.targetsSlot(ru.mesh.expressive.data.model.ModSlot.MARKS_TOP) &&
                (it.pkg.html.isNotEmpty() || it.pkg.script.isNotEmpty())
        }
    }
    val renderMarksContent: @Composable (Modifier) -> Unit = { mod ->
        AnimatedContent(
            targetState = viewMode,
            modifier = mod,
            transitionSpec = {
                reMeshDepthTransition(
                    direction = if (targetState == MarksViewMode.BY_DATE) 1 else -1,
                    vertical = false,
                    tuning = uiOptions.motionTuning,
                    enabled = motion,
                    fluid = fluid,
                    highContrast = highContrast,
                    transitionStyle = transitionStyle
                )
            },
            label = "marksViewMode"
        ) { mode ->
            if (mode == MarksViewMode.BY_DATE) {
                val subjectSummaries by viewModel.subjectSummaries.collectAsState()
                val isRefreshing by viewModel.isRefreshing.collectAsState()
                val offline by viewModel.isOffline.collectAsState()
                val options by viewModel.uiCustomization.collectAsState()
                WeeklyMarksScreen(
                    summaries = subjectSummaries,
                    refreshing = isRefreshing,
                    offline = offline,
                    compact = options[UiOption.WEEKLY_MARK_STYLE] == 0,
                    onCompactChange = { viewModel.setUiCustomization(options.update(UiOption.WEEKLY_MARK_STYLE, if (it) 0 else 1)) },
                    onRefresh = { viewModel.refreshData() },
                    onModeChanged = viewModel::setMarksViewMode,
                    onMarkClick = { mark, origin -> viewModel.openMarkDetails(mark, origin) }
                )
            } else {
                MarksBySubjectScreen(viewModel)
            }
        }
    }
    if (hasMarksTopMods) {
        Column(Modifier.fillMaxSize()) {
            ru.mesh.expressive.ui.components.ModSlotCards(
                slot = ru.mesh.expressive.data.model.ModSlot.MARKS_TOP,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            renderMarksContent(Modifier.weight(1f))
        }
    } else {
        renderMarksContent(Modifier)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MarksBySubjectScreen(viewModel: MeshMainViewModel) {
    val roundingLimits by viewModel.roundingLimits.collectAsState()
    val subjectSummaries by viewModel.subjectSummaries.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val target by viewModel.gpaTargetScore.collectAsState()
    val showWeightedGpa by viewModel.showWeightedGpa.collectAsState()

    val periodsSchedules by viewModel.periodsSchedules.collectAsState()
    val corePeriods by viewModel.corePeriods.collectAsState()
    val studyPeriodMode by viewModel.studyPeriodMode.collectAsState()
    val studentProfile by viewModel.studentProfile.collectAsState()

    // 1. Вычисляем список учебных периодов (четверти / триместры / полугодия / модули) из API или настройки
    val studyPeriods = remember(periodsSchedules, corePeriods, subjectSummaries, studyPeriodMode, studentProfile.className) {
        ru.mesh.expressive.util.DateUtils.resolveStudyPeriods(
            periodsSchedules = periodsSchedules,
            subjectSummaries = subjectSummaries,
            periodMode = studyPeriodMode,
            className = studentProfile.className,
            corePeriods = corePeriods
        )
    }

    val allPeriodsOption = remember {
        StudyPeriodOption(id = "all", title = "Весь год", shortTitle = "Все", startDate = "", endDate = "", isCurrent = false)
    }

    val periodOptions = remember(studyPeriods) {
        studyPeriods + allPeriodsOption
    }

    val todayDateStr = remember {
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date())
    }
    val latestCompletedPeriod = remember(studyPeriods, todayDateStr) {
        studyPeriods.filter { it.endDate.isNotBlank() && it.endDate < todayDateStr }.maxByOrNull { it.endDate }
    }

    // Автоопределение активного периода при запуске или загрузке расписания:
    // если текущая четверть еще не началась (и в ней 0 оценок), открываем последнюю завершенную
    var selectedPeriod by remember(studyPeriods, studentProfile.id) {
        val current = studyPeriods.firstOrNull { it.isCurrent }
        val isCurrentActiveToday = current != null &&
            current.startDate.isNotBlank() &&
            current.endDate.isNotBlank() &&
            todayDateStr in current.startDate..current.endDate
        val currentHasMarks = current != null && subjectSummaries.any { subj ->
            val hasPeriodData = subj.periods.any { p ->
                (p.title.contains(current.title, ignoreCase = true) ||
                    current.title.contains(p.title, ignoreCase = true)) &&
                    (p.marks.isNotEmpty() || p.average > 0.0 || !p.fixedValue.isNullOrBlank())
            }
            val hasDateMarks = current.startDate.isNotBlank() && current.endDate.isNotBlank() &&
                subj.marks.any { m ->
                    val d = m.date.substringBefore("T").trim()
                    d.isNotBlank() && d in current.startDate..current.endDate
                }
            hasPeriodData || hasDateMarks
        }
        val initial = if (current != null && (currentHasMarks || isCurrentActiveToday)) {
            current
        } else {
            latestCompletedPeriod ?: current ?: studyPeriods.firstOrNull() ?: allPeriodsOption
        }
        mutableStateOf(initial)
    }

    // Фильтрация предметов и пересчет среднего балла и итоговых оценок под выбранный период
    val displaySubjectSummaries = remember(subjectSummaries, selectedPeriod, showWeightedGpa) {
        val today = todayDateStr

        if (selectedPeriod.id == "all") {
            subjectSummaries
        } else {
            subjectSummaries.map { subj ->
                val matchingPeriod = subj.periods.firstOrNull { p ->
                    p.title.contains(selectedPeriod.title, ignoreCase = true) ||
                    selectedPeriod.title.contains(p.title, ignoreCase = true)
                }

                val periodMarksByDate = if (selectedPeriod.startDate.isNotBlank() && selectedPeriod.endDate.isNotBlank()) {
                    subj.marks.filter { m ->
                        val mDate = m.date.substringBefore("T").trim()
                        mDate.isNotBlank() && mDate in selectedPeriod.startDate..selectedPeriod.endDate
                    }
                } else {
                    emptyList()
                }
                val rawBasePeriodMarks = matchingPeriod?.marks.orEmpty()
                val basePeriodMarks = if (selectedPeriod.startDate.isNotBlank() && selectedPeriod.endDate.isNotBlank()) {
                    rawBasePeriodMarks.filter { m ->
                        val mDate = m.date.substringBefore("T").trim()
                        mDate.isBlank() || mDate in selectedPeriod.startDate..selectedPeriod.endDate
                    }
                } else {
                    rawBasePeriodMarks
                }
                val periodMarks = if (basePeriodMarks.isNotEmpty() && periodMarksByDate.isNotEmpty()) {
                    val baseIds = basePeriodMarks.mapNotNull { it.id.takeIf(String::isNotBlank) }.toHashSet()
                    val extraFromAll = periodMarksByDate.filter { it.id.isBlank() || it.id !in baseIds }
                    (extraFromAll + basePeriodMarks).sortedWith(
                        compareByDescending<MarkItem> { it.createdAt ?: it.date }
                            .thenByDescending { it.id.toLongOrNull() ?: 0L }
                    )
                } else if (basePeriodMarks.isNotEmpty()) {
                    basePeriodMarks
                } else {
                    periodMarksByDate
                }

                val hasExtraFromMarks = basePeriodMarks.isNotEmpty() && periodMarks.size > basePeriodMarks.size
                val periodAvg = if (!hasExtraFromMarks && (matchingPeriod?.average ?: 0.0) > 0.0) {
                    matchingPeriod!!.average
                } else if (periodMarks.isNotEmpty()) {
                    val valid = periodMarks.filter { (!it.isPoint || it.isPointExpired) && it.effectiveValue in 2..5 }
                    if (valid.isNotEmpty()) {
                        if (showWeightedGpa) {
                            val wSum = valid.sumOf { it.effectiveValue * safeGradeWeight(it.weight) }
                            val wTotal = valid.sumOf { safeGradeWeight(it.weight) }
                            if (wTotal > 0.0) wSum / wTotal else 0.0
                        } else {
                            valid.map { it.effectiveValue }.average()
                        }
                    } else 0.0
                } else 0.0

                // Финальная аттестационная оценка:
                // 1) Из конкретного периода в API (matchingPeriod.fixedValue)
                // 2) Либо, если periods не возвращены API, финальная оценка принадлежит последней завершенной четверти
                val isCompletedPeriod = selectedPeriod.endDate.isNotBlank() && selectedPeriod.endDate < today
                val periodFinalMark = matchingPeriod?.fixedValue
                    ?: if (isCompletedPeriod && (latestCompletedPeriod == null || selectedPeriod.id == latestCompletedPeriod.id)) {
                        subj.finalMark
                    } else null

                subj.copy(
                    averageMark = periodAvg,
                    finalMark = periodFinalMark,
                    marks = periodMarks
                )
            }
        }
    }

    // Оценки, требующие исправления (только активные точки с неистекшим сроком сдачи)
    val fixableMarks = remember(displaySubjectSummaries) {
        displaySubjectSummaries.flatMap { it.marks }
            .filter { mark ->
                val hasPoint = mark.isPoint || !mark.pointDate.isNullOrBlank() || mark.rawValue.endsWith(".") || mark.rawValue == "."
                hasPoint && !mark.isPointExpired
            }
            .distinctBy { if (it.id.isNotBlank()) it.id else "${it.subject}_${it.date}_${it.value}" }
            .sortedWith(
                compareBy<MarkItem> { it.pointDate ?: "9999-99-99" }
                    .thenByDescending { it.date }
            )
    }

    var showGpaInfoDialog by remember { mutableStateOf(false) }


    val subjectMean = remember(displaySubjectSummaries) {
        displaySubjectSummaries.map { it.averageMark }
            .filter { it > 0.0 }.takeIf { it.isNotEmpty() }?.average() ?: 0.0
    }
    // Локальный расчёт строго по оценкам выбранного периода (четверти / всего года)
    val localGpa = remember(displaySubjectSummaries, showWeightedGpa) {
        val subjAverages = displaySubjectSummaries.mapNotNull { subj ->
            val validMarks = subj.marks.filter { (!it.isPoint || it.isPointExpired) && it.effectiveValue in 2..5 }
            if (validMarks.isEmpty()) null
            else if (showWeightedGpa) {
                val wTotal = validMarks.sumOf { safeGradeWeight(it.weight) }
                if (wTotal > 0.0) validMarks.sumOf { it.effectiveValue * safeGradeWeight(it.weight) } / wTotal else null
            } else {
                validMarks.map { it.effectiveValue }.average()
            }
        }.filter { it > 0.0 }
        if (subjAverages.isNotEmpty()) subjAverages.average() else 0.0
    }

    val periodSubtitle = remember(selectedPeriod) {
        if (selectedPeriod.id == "all") {
            "Все учебные периоды ${ru.mesh.expressive.util.DateUtils.getAcademicYearLabel()} учебного года"
        } else {
            val startFormatted = ru.mesh.expressive.util.DateUtils.formatPointDate(selectedPeriod.startDate)
            val endFormatted = ru.mesh.expressive.util.DateUtils.formatPointDate(selectedPeriod.endDate)
            if (startFormatted.isNotBlank() && endFormatted.isNotBlank()) {
                "${selectedPeriod.title} ($startFormatted — $endFormatted)"
            } else {
                selectedPeriod.title
            }
        }
    }

    val gpaLabel = if (showWeightedGpa) "Средневзвешенный балл" else "Средний балл (арифм.)"
    val periodCascade = rememberReMeshCascade(selectedPeriod.id)
    val marksView = LocalView.current

    ExpressivePullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = { viewModel.refreshData() },
        modifier = Modifier.fillMaxSize()
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy((ru.mesh.expressive.ui.theme.LocalUiCustomization.current.spacing + 6).dp),
                contentPadding = PaddingValues(top = 16.dp, bottom = 16.dp + ru.mesh.expressive.ui.components.LocalFloatingDockClearance.current)
            ) {
                item(key = "marks_mode", contentType = "marks_mode") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        MarksModeSelector(MarksViewMode.BY_SUBJECT, viewModel::setMarksViewMode)
                    }
                }
                // 2. Плашка выбора четверти / семестра (Material 3 Expressive Chips с автоопределением)
                item(key = "study_period_selector", contentType = "period_selector") {
                    StudyPeriodSelectorRow(
                        periods = periodOptions,
                        selectedPeriod = selectedPeriod,
                        onPeriodSelected = { selectedPeriod = it }
                    )
                }

                item(key = "gpa_hero_card", contentType = "gpa_hero") {
                    MeshProgressHero(
                        title = "ReMesh · среднее по предметам",
                        value = if (subjectMean > 0.0) String.format(java.util.Locale.getDefault(), "%.2f", subjectMean) else "—",
                        subtitle = periodSubtitle,
                        progress = (subjectMean / 5.0).toFloat().coerceIn(0f, 1f)
                    )
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (localGpa > 0.0) "По оценкам: ${String.format(java.util.Locale.getDefault(), "%.2f", localGpa)}" else "По оценкам: —", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { showGpaInfoDialog = true }) { Text("Почему отличается?") }
                    }
                }

                item(key = "subject_header", contentType = "section_header") {
                    Text("Предметов: ${displaySubjectSummaries.size}", style = MaterialTheme.typography.titleMedium)
                }
                if (fixableMarks.isNotEmpty()) {
                    item(key = "fixable_marks_top", contentType = "fixable_marks") {
                        val fixableAnchor = remember { OriginAnchor() }
                        Box(
                            Modifier
                                .animateItemPlacement()
                                .onGloballyPositioned { fixableAnchor.coordinates = it }
                        ) {
                            FixableMarksGroupCard(fixableMarks, onMarkClick = { viewModel.openMarkDetails(it, fixableAnchor.centerOnScreen(marksView)) })
                        }
                    }
                }

                if (displaySubjectSummaries.isEmpty()) {
                    item(key = "marks_empty", contentType = "empty_state") {
                        Box(Modifier.reMeshCascadeItem(periodCascade, 0, stepMillis = 28, maxItems = 1)) {
                            ru.mesh.expressive.ui.components.ExpressiveEmptyState(
                                title = "Здесь ничего нет",
                                subtitle = "В выбранном учебном периоде выставленных оценок нет",
                                icon = ReMeshIcons.Inbox
                            )
                        }
                    }
                } else {
                    itemsIndexed(
                        items = displaySubjectSummaries,
                        key = { index, it -> "${index}_${it.subjectId}_${it.subject}" },
                        contentType = { _, _ -> "subject" }
                    ) { index, subject ->
                        val cardAnchor = remember { OriginAnchor() }
                        Column(
                            modifier = Modifier
                                .animateItemPlacement()
                                .reMeshCascadeItem(periodCascade, index, stepMillis = 28, maxItems = 7)
                                .onGloballyPositioned { cardAnchor.coordinates = it },
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (viewModel.isLoggedIn && viewModel.sessionManager.getActiveRegion() == ru.mesh.expressive.data.remote.RegionRegistry.MOSCOW &&
                                selectedPeriod.id != "all" && selectedPeriod.startDate.isNotBlank()) {
                                subject.periods.singleOrNull { it.startDate == selectedPeriod.startDate &&
                                    it.endDate == selectedPeriod.endDate }?.average?.takeIf { it > 0 }?.let { official ->
                                    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                        Text("${subject.subject} · МЭШ за период  " + String.format("%.2f", official),
                                            Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }
                            SubjectMarksCard(
                                roundingLimits = roundingLimits,
                                subjectSummary = subject,
                                target = target,
                                selectedPeriod = selectedPeriod,
                                showWeightedGpa = showWeightedGpa,
                                onOpenCalculator = {
                                    viewModel.openMarkCalculator(subject)
                                },
                                onMarkClick = { viewModel.openMarkDetails(it, cardAnchor.centerOnScreen(marksView)) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showGpaInfoDialog) {
        AlertDialog(
            onDismissRequest = { showGpaInfoDialog = false },
            modifier = Modifier.reMeshDialogEntrance(),
            icon = {
                Icon(
                    imageVector = ReMeshIcons.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
            },
            title = {
                Text(
                    text = "Обновление данных МЭШ",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Локальный расчёт",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = if (localGpa > 0.0) {
                            "Мелкий балл сверху (${String.format(java.util.Locale.US, "%.2f", localGpa)}) рассчитывается локально по выставленным оценкам за выбранный период в реальном времени."
                        } else {
                            "Мелкий балл сверху рассчитывается локально по выставленным оценкам за выбранный период в реальном времени."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Text(
                        text = "ReMesh усредняет показатели предметов. Для расчёта по оценкам учитываются только доступные отметки и выбранный режим веса. Официальные итоги МЭШ смотрите в карточках предметов.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showGpaInfoDialog = false },
                    shape = PillShape
                ) {
                    Text("Понятно")
                }
            },
            shape = ExpressiveCardShape
        )
    }
}



/**
 * Селектор учебных периодов (четвертей/семестров)
 * на базе официальной спецификации Material 3 Connected Button Groups (https://m3.material.io/components/button-groups/overview)
 */
@Composable
fun StudyPeriodSelectorRow(
    periods: List<StudyPeriodOption>,
    selectedPeriod: StudyPeriodOption,
    onPeriodSelected: (StudyPeriodOption) -> Unit,
    modifier: Modifier = Modifier
) {
    M3ConnectedButtonGroup(
        items = periods,
        selectedItem = selectedPeriod,
        onItemSelected = onPeriodSelected,
        label = { it.title },
        showCheckmark = true,
        showIndicatorDot = { it.isCurrent },
        scrollable = true,
        modifier = modifier
    )
}

@Composable
fun FixableMarksGroupCard(
    fixableMarks: List<MarkItem>,
    onMarkClick: ((MarkItem) -> Unit)? = null
) {
    var isExpanded by remember { mutableStateOf(true) }
    val arrowRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 600f),
        label = "fixable_arrow_rotation"
    )

    val isDark = isSystemInDarkTheme()
    val cardBg = if (isDark) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerLow
    val itemBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface
    val redContent = if (isDark) Color(0xFFFF7C83) else Color(0xFFC62828)
    val redPillBg = if (isDark) Color(0xFFE94255).copy(alpha = 0.22f) else Color(0xFFFFEBEE)

    MeshCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = cardBg,
        border = BorderStroke(1.dp, redContent.copy(alpha = if (isDark) 0.3f else 0.2f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .expressiveBounceClick(scaleDown = 0.985f) { isExpanded = !isExpanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = ReMeshIcons.PriorityHigh,
                        contentDescription = null,
                        tint = redContent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Можно исправить",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = PillShape,
                        color = redPillBg
                    ) {
                        Text(
                            text = "${fixableMarks.size} ${if (fixableMarks.size == 1) "оценка" else "оценок"}",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = redContent
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    ExpressiveIconButton(tooltipText = if (isExpanded) "Свернуть подробности" else "Развернуть подробности", onClick = { isExpanded = !isExpanded },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = ReMeshIcons.KeyboardArrowDown,
                            contentDescription = if (isExpanded) "Свернуть" else "Развернуть",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.rotate(arrowRotation)
                        )
                    }
                }
            }

            ReMeshVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    fixableMarks.forEach { mark ->
                        val formattedPointDate = if (!mark.pointDate.isNullOrBlank()) ru.mesh.expressive.util.DateUtils.formatPointDate(mark.pointDate) else null
                        val markRelativeDate = ru.mesh.expressive.util.DateUtils.formatRelativeDate(mark.date)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(itemBg)
                                .then(if (onMarkClick != null) Modifier.clickable { onMarkClick(mark) } else Modifier)
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                Text(
                                    text = mark.subject,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                if (mark.topic.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = mark.topic,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    val pointBadgeBg = if (isDark) Color(0xFF2C2218) else Color(0xFFFFF3E0)
                                    val pointBadgeFg = if (isDark) Color(0xFFFFB74D) else Color(0xFFE65100)
                                    val pointBadgeText = if (!formattedPointDate.isNullOrBlank()) "Точка до $formattedPointDate" else "Точка"
                                    Surface(
                                        shape = PillShape,
                                        color = pointBadgeBg
                                    ) {
                                        Text(
                                            text = pointBadgeText,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = pointBadgeFg
                                        )
                                    }
                                    if (markRelativeDate.isNotBlank()) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = markRelativeDate,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {

                                ExpressiveMarkPlaque(
                                    mark = mark,
                                    size = 40.dp,
                                    fontSize = 16.sp,
                                    cornerRadius = 12.dp,
                                    onClick = if (onMarkClick != null) { { onMarkClick(mark) } } else null
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DateMarksGroupCard(
    date: String,
    marks: List<MarkItem>,
    onMarkClick: ((MarkItem) -> Unit)? = null,
    title: String = ru.mesh.expressive.util.DateUtils.formatRelativeDate(date)
) {
    MeshCard(
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = ReMeshIcons.CalendarMonth,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                Surface(
                    shape = PillShape,
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = "Оценок: ${marks.size}",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                marks.forEach { mark ->
                    val isPoint = mark.isPoint || !mark.pointDate.isNullOrBlank() || mark.rawValue.endsWith(".") || mark.rawValue == "."
                    val isExpired = mark.isPointExpired
                    val formattedPointDate = if (isPoint && !mark.pointDate.isNullOrBlank()) ru.mesh.expressive.util.DateUtils.formatPointDate(mark.pointDate) else null
                    val isDark = isSystemInDarkTheme()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .then(if (onMarkClick != null) Modifier.clickable { onMarkClick(mark) } else Modifier)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = mark.subject,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                if (mark.isExam) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Surface(
                                        shape = PillShape,
                                        color = MaterialTheme.colorScheme.errorContainer
                                    ) {
                                        Text(
                                            text = "КР",
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                }
                            }
                            if (mark.topic.isNotBlank()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = mark.topic,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2
                                )
                            }
                            if (isPoint) {
                                Spacer(modifier = Modifier.height(4.dp))
                                val badgeBg = if (isExpired) {
                                    if (isDark) Color(0xFF3E1E22) else Color(0xFFFFEBEE)
                                } else {
                                    if (isDark) Color(0xFF2C2218) else Color(0xFFFFF3E0)
                                }
                                val badgeFg = if (isExpired) {
                                    if (isDark) Color(0xFFFF7C83) else Color(0xFFC62828)
                                } else {
                                    if (isDark) Color(0xFFFFB74D) else Color(0xFFE65100)
                                }
                                val badgeText = when {
                                    isExpired -> "Точка истекла"
                                    !formattedPointDate.isNullOrBlank() -> "Точка до $formattedPointDate"
                                    else -> "Точка"
                                }
                                Surface(
                                    shape = PillShape,
                                    color = badgeBg
                                ) {
                                    Text(
                                        text = badgeText,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = badgeFg
                                    )
                                }
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {

                            // Expressive M3 Plaque с пружинным откликом и суперскриптом веса
                            ExpressiveMarkPlaque(
                                mark = mark,
                                size = 40.dp,
                                fontSize = 16.sp,
                                cornerRadius = 12.dp,
                                onClick = if (onMarkClick != null) { { onMarkClick(mark) } } else null
                            )
                        }
                    }
                }
            }
        }
    }
}

private val ATTESTATION_PASS_VALUES = setOf("5", "А", "З", "ЗАЧЕТ", "ЗАЧТЕНО", "АТТЕСТОВАН", "АТТ")
private val ATTESTATION_FAIL_VALUES = setOf("2", "1", "Н/А", "Н/З", "НЕАТТЕСТОВАН", "НЕЗАЧЕТ", "НЕ АТТЕСТОВАН", "НЕ ЗАЧТЕНО")
private val ATTESTATION_EXEMPT_VALUES = setOf("ОСВ", "ОСВОБОЖДЕН", "ОСВОБОЖДЕНА", "ОСВ.")

fun getAttestationColors(value: String?, isDark: Boolean): Pair<Color, Color> {
    val clean = value?.trim()?.uppercase() ?: return (Color.Transparent to Color.Unspecified)
    val num = clean.toIntOrNull()
    return when {
        clean in ATTESTATION_PASS_VALUES || (num != null && num >= 5) ->
            (if (isDark) ScoreGreenContainerDark else ScoreGreenContainerLight) to (if (isDark) ScoreGreenDark else ScoreGreenLight)
        clean == "4" || (num == 4) ->
            (if (isDark) ScoreBlueContainerDark else ScoreBlueContainerLight) to (if (isDark) ScoreBlueDark else ScoreBlueLight)
        clean == "3" || (num == 3) ->
            (if (isDark) ScoreOrangeContainerDark else ScoreOrangeContainerLight) to (if (isDark) ScoreOrangeDark else ScoreOrangeLight)
        clean in ATTESTATION_FAIL_VALUES || (num != null && num <= 2) ->
            (if (isDark) ScoreRedContainerDark else ScoreRedContainerLight) to (if (isDark) ScoreRedDark else ScoreRedLight)
        clean in ATTESTATION_EXEMPT_VALUES ->
            (if (isDark) Color(0xFF33383F) else Color(0xFFE0E3E8)) to (if (isDark) Color(0xFFB0B8C4) else Color(0xFF5A606A))
        else ->
            (if (isDark) ScoreBlueContainerDark else ScoreBlueContainerLight) to (if (isDark) ScoreBlueDark else ScoreBlueLight)
    }
}

@Composable
fun SubjectMarksCard(
    subjectSummary: SubjectSummary,
    selectedPeriod: StudyPeriodOption? = null,
    showWeightedGpa: Boolean = true,
    onOpenCalculator: () -> Unit,
    onMarkClick: ((MarkItem) -> Unit)? = null,
    roundingLimits: RoundingLimits = RoundingLimits(),
    target: Float = 4.5f
) {
    var isExpanded by remember { mutableStateOf(false) }

    val effAvg = subjectSummary.getEffectiveAverage(showWeightedGpa)
    val validMarks = remember(subjectSummary.marks) {
        subjectSummary.marks.filter { (!it.isPoint || it.isPointExpired) && it.effectiveValue in 2..5 }
    }
    val localAvg = remember(validMarks, showWeightedGpa) {
        if (validMarks.isNotEmpty()) {
            if (showWeightedGpa) {
                val wSum = validMarks.sumOf { it.effectiveValue * safeGradeWeight(it.weight) }
                val wTotal = validMarks.sumOf { safeGradeWeight(it.weight) }
                if (wTotal > 0.0) wSum / wTotal else 0.0
            } else {
                validMarks.map { it.effectiveValue }.average()
            }
        } else 0.0
    }
    val recent = remember(validMarks) {
        validMarks.filter { it.date.isNotBlank() }.sortedBy { it.date }.takeLast(8)
    }
    val breakdownText = remember(validMarks, showWeightedGpa) {
        if (validMarks.isEmpty()) "" else {
            "В расчёте ReMesh · " + validMarks.groupBy { it.effectiveValue }
                .toSortedMap(compareByDescending { it }).entries.joinToString("   ") { (value, marks) ->
                    "$value × " + if (showWeightedGpa) marks.sumOf { safeGradeWeight(it.weight) }.toString() else marks.size.toString()
                }
        }
    }
    val hasFinalMark = !subjectSummary.finalMark.isNullOrBlank()
    val finalVal = subjectSummary.finalMark.orEmpty()

    val isDark = isSystemInDarkTheme()

    val markColor = when {
        effAvg <= 0.0 -> MaterialTheme.colorScheme.onSurfaceVariant
        effAvg >= 4.5 -> if (isDark) ScoreGreenDark else ScoreGreenLight
        effAvg >= 3.6 -> if (isDark) ScoreBlueDark else ScoreBlueLight
        effAvg >= 2.7 -> if (isDark) ScoreOrangeDark else ScoreOrangeLight
        else -> if (isDark) ScoreRedDark else ScoreRedLight
    }

    val markBgColor = when {
        effAvg <= 0.0 -> MaterialTheme.colorScheme.surfaceVariant
        effAvg >= 4.5 -> if (isDark) ScoreGreenContainerDark else ScoreGreenContainerLight
        effAvg >= 3.6 -> if (isDark) ScoreBlueContainerDark else ScoreBlueContainerLight
        effAvg >= 2.7 -> if (isDark) ScoreOrangeContainerDark else ScoreOrangeContainerLight
        else -> if (isDark) ScoreRedContainerDark else ScoreRedContainerLight
    }

    val (finalBgColor, finalFgColor) = getAttestationColors(finalVal, isDark)

    MeshCard(
        modifier = Modifier
            .fillMaxWidth()
            .clip(meshCardShape())
            .expressiveBounceClick(scaleDown = 0.985f) { isExpanded = !isExpanded }
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            if (recent.isNotEmpty()) {
                if (breakdownText.isNotEmpty()) {
                    Text(breakdownText, style = MaterialTheme.typography.bodySmall)
                }
                SubjectTrend(recent, target, subjectAccent(subjectSummary.subject))
                Spacer(Modifier.height(12.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = subjectSummary.subject,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    val predictedMark = roundingLimits.resolveFinalMark(effAvg)
                    val finalMarkLabel = remember(selectedPeriod) {
                        val t = selectedPeriod?.title?.lowercase().orEmpty()
                        val id = selectedPeriod?.id?.lowercase().orEmpty()
                        when {
                            id == "all" || t.contains("год") || t.contains("весь") -> "Годовая оценка выставлена"
                            t.contains("па") || t.contains("аттест") || t.contains("итог") || t.contains("экз") -> "Итоговая оценка выставлена"
                            t.contains("полугод") || t.contains("семестр") -> "Полугодовая оценка выставлена"
                            t.contains("триместр") -> "Триместровая оценка выставлена"
                            t.contains("модул") -> "Модульная оценка выставлена"
                            t.contains("четверт") -> "Четвертная оценка выставлена"
                            else -> "Итоговая оценка выставлена"
                        }
                    }
                    val subtitleText = when {
                        hasFinalMark -> "${subjectSummary.marks.size} оценок • $finalMarkLabel"
                        effAvg > 0.0 -> "${subjectSummary.marks.size} оценок • Прогноз: $predictedMark"
                        else -> "Оценок пока нет"
                    }
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!hasFinalMark && predictedMark in 2..4) {
                        val nextMark = predictedMark + 1
                        val gap = (roundingLimits.thresholdFor(nextMark) - effAvg).coerceAtLeast(0.01)
                        val gapLabel = String.format(java.util.Locale.getDefault(), "%.2f", gap)
                        Text("До «$nextMark» · $gapLabel балла",
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (hasFinalMark) {
                        // Механика итоговой аттестационной оценки с иконкой Verified
                        Surface(
                            shape = PillShape,
                            color = finalBgColor,
                            modifier = Modifier.padding(end = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = ReMeshIcons.Verified,
                                    contentDescription = null,
                                    tint = finalFgColor,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Итог: $finalVal",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = finalFgColor
                                )
                            }
                        }

                        if (effAvg > 0.0) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(end = 8.dp)
                            ) {
                                if (localAvg > 0.0) {
                                    Text(
                                        text = String.format(java.util.Locale.US, "%.2f", localAvg),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                    )
                                }
                                Surface(
                                    shape = PillShape,
                                    color = MaterialTheme.colorScheme.surfaceVariant
                                ) {
                                    Text(
                                        text = String.format(java.util.Locale.US, "%.2f", effAvg),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        // Текущий средний балл + локально рассчитанный балл сверху
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            if (localAvg > 0.0) {
                                Text(
                                    text = String.format(java.util.Locale.US, "%.2f", localAvg),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                )
                            }
                            Surface(
                                shape = PillShape,
                                color = markBgColor
                            ) {
                                Text(
                                    text = if (effAvg > 0.0) String.format(java.util.Locale.US, "%.2f", effAvg) else "—",
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = markColor
                                )
                            }
                        }
                    }

                    Icon(
                        imageVector = if (isExpanded) ReMeshIcons.ExpandLess else ReMeshIcons.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            ReMeshVisibility(visible = isExpanded) {
                Column(modifier = Modifier.padding(top = 16.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "История оценок",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )

                        TextButton(
                            onClick = onOpenCalculator,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(ReMeshIcons.Calculate, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Что, если…")
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val sortedSubjectMarks = remember(subjectSummary.marks) {
                            subjectSummary.marks.sortedWith(
                                compareByDescending<MarkItem> { it.isPoint || !it.pointDate.isNullOrBlank() || it.rawValue.endsWith(".") }
                                    .thenByDescending { it.createdAt ?: it.date }
                            )
                        }
                        sortedSubjectMarks.forEach { mark ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainer)
                                    .then(if (onMarkClick != null) Modifier.clickable { onMarkClick(mark) } else Modifier)
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                val isPoint = mark.isPoint || !mark.pointDate.isNullOrBlank() || mark.rawValue.endsWith(".") || mark.rawValue == "."
                                val isExpired = mark.isPointExpired
                                val formattedPointDate = if (isPoint && !mark.pointDate.isNullOrBlank()) ru.mesh.expressive.util.DateUtils.formatPointDate(mark.pointDate) else null

                                val redPillBg = if (isDark) Color(0xFFE94255).copy(alpha = 0.22f) else Color(0xFFFFEBEE)
                                val redContent = if (isDark) Color(0xFFFF7C83) else Color(0xFFC62828)

                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = mark.topic.ifBlank { if (mark.isExam) "Контрольная работа" else "Оценка за урок" },
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    val markTimeStr = if (!mark.createdAt.isNullOrBlank()) ru.mesh.expressive.util.DateUtils.formatRelativeDateTime(mark.createdAt) else ru.mesh.expressive.util.DateUtils.formatRelativeDate(mark.date)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (isPoint) {
                                            val ptBg = if (isExpired) redPillBg else (if (isDark) Color(0xFF2C2218) else Color(0xFFFFF3E0))
                                            val ptFg = if (isExpired) redContent else (if (isDark) Color(0xFFFFB74D) else Color(0xFFE65100))
                                            val ptText = when {
                                                isExpired -> "Точка истекла"
                                                !formattedPointDate.isNullOrBlank() -> "Точка до $formattedPointDate"
                                                else -> "Точка"
                                            }
                                            Surface(
                                                shape = PillShape,
                                                color = ptBg,
                                                modifier = Modifier.padding(end = 6.dp)
                                            ) {
                                                Text(
                                                    text = ptText,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = ptFg
                                                )
                                            }
                                        }
                                        Text(
                                            text = "$markTimeStr${if (mark.weight > 1.0) " • Вес ${mark.weight}" else ""}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                ExpressiveMarkPlaque(
                                    mark = mark,
                                    size = 36.dp,
                                    fontSize = 15.sp,
                                    cornerRadius = 10.dp,
                                    onClick = if (onMarkClick != null) { { onMarkClick(mark) } } else null
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun SubjectTrend(marks: List<MarkItem>, target: Float, accent: Color) {
    val goalColor = MaterialTheme.colorScheme.outline
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Canvas(Modifier.weight(1f).height(29.dp).semantics {
            contentDescription = "Последние оценки: ${marks.joinToString { it.effectiveValue.toString() }}"
        }) {
            fun y(value: Float) = 3.dp.toPx() + (5f - value.coerceIn(2f, 5f)) / 3f * (size.height - 6.dp.toPx())
            val targetY = y(target)
            drawLine(goalColor.copy(alpha = .7f), Offset(0f, targetY), Offset(size.width, targetY), strokeWidth = 1.dp.toPx())
            val inset = 4.dp.toPx()
            val points = marks.mapIndexed { index, mark ->
                val x = if (marks.size == 1) size.width / 2 else inset + (size.width - 2 * inset) * index / (marks.size - 1)
                Offset(x, y(mark.effectiveValue.toFloat()))
            }
            points.zipWithNext().forEach { (from, to) -> drawLine(accent, from, to, strokeWidth = 2.dp.toPx()) }
            points.forEach { drawCircle(accent, radius = 3.dp.toPx(), center = it) }
        }
        Text("Цель ${"%.1f".format(java.util.Locale.forLanguageTag("ru"), target)}", style = MaterialTheme.typography.labelSmall)
    }
}
