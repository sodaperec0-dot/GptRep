package ru.mesh.expressive.ui.screens

import ru.mesh.expressive.ui.components.reMeshEntrance

import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.ui.components.meshCardShape
import ru.mesh.expressive.ui.components.MeshCard
import ru.mesh.expressive.ui.components.ExpressiveIconButton

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import ru.mesh.expressive.ui.components.RadialAction
import ru.mesh.expressive.ui.components.RadialActionsDialog
import ru.mesh.expressive.ui.components.reMeshPress
import ru.mesh.expressive.shared.AuroraPrism
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import ru.mesh.expressive.ui.components.MeshOutlinedButton as OutlinedButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import ru.mesh.expressive.ui.components.onScreenPosition
import ru.mesh.expressive.util.inProgressAt
import ru.mesh.expressive.util.applyScheduleAttendance
import ru.mesh.expressive.util.attendanceFromMark
import ru.mesh.expressive.util.parseLessonTime
import ru.mesh.expressive.util.roomLabel
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.mesh.expressive.data.model.AttendanceType
import ru.mesh.expressive.data.model.LessonScheduleItem
import ru.mesh.expressive.ui.components.ExpressivePullToRefreshBox
import ru.mesh.expressive.ui.components.expressiveBounceClick
import ru.mesh.expressive.ui.theme.*
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun ScheduleScreen(viewModel: MeshMainViewModel, active: Boolean = true) {
    val haptic = LocalHapticFeedback.current
    val weekSchedule by viewModel.weekSchedule.collectAsState()
    val scheduleToday by viewModel.scheduleToday.collectAsState()
    val scheduleTomorrow by viewModel.scheduleTomorrow.collectAsState()
    val scheduleTimeline by viewModel.scheduleTimeline.collectAsState()
    val attendance by viewModel.attendance.collectAsState()
    val attendanceByDate = remember(attendance.days) { attendance.days.associateBy { it.rawDate } }
    val now by produceState(initialValue = java.time.LocalDateTime.now(), active) {
        while (active) {
            value = java.time.LocalDateTime.now()
            kotlinx.coroutines.delay(20_000)
        }
    }
    val isCompactSchedule by viewModel.isCompactSchedule.collectAsState()
    val options by viewModel.uiCustomization.collectAsState()
    val preferredMode = options[UiOption.SCHEDULE_VIEW]
    val scheduleMode = if (preferredMode > 0) preferredMode - 1 else if (scheduleTimeline) 0 else 1
    val setScheduleMode: (Int) -> Unit = { viewModel.setUiCustomization(options.update(UiOption.SCHEDULE_VIEW, it + 1)) }
    fun emptyDay(day: String, hidden: Boolean) = when {
        hidden -> "Занятия скрыты фильтром"
        viewModel.isLoggedIn && viewModel.sessionManager.diaryCoverage("schedule", day) == null ->
            "Нет загруженных данных · обновите расписание"
        else -> "Нет занятий"
    }
    val listState = rememberLazyListState()
    var dayHeaderHeight by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val hideExtraActivities by viewModel.hideExtraActivities.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()

    data class DaySelectorItem(
        val dayIndex: Int,
        val dayName: String,
        val dayNumber: String,
        val dateStr: String,
        val isToday: Boolean
    )

    val sdf = remember { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()) }
    val todayCal = java.util.Calendar.getInstance()
    val todayDow = todayCal.get(java.util.Calendar.DAY_OF_WEEK)
    val todayDateStr = now.toLocalDate().toString()

    val isSunday = todayDow == java.util.Calendar.SUNDAY
    val isNextWeekAuto = remember(todayDateStr, weekSchedule) {
        if (isSunday) {
            true
        } else if (todayDow == java.util.Calendar.SATURDAY) {
            val saturdayLessons = weekSchedule[todayDateStr]
            saturdayLessons.isNullOrEmpty()
        } else {
            false
        }
    }

    var weekOffset by rememberSaveable { mutableIntStateOf(if (isNextWeekAuto) 1 else 0) }

    val weekDays = remember(weekOffset, todayDateStr) {
        val cal = java.util.Calendar.getInstance()
        val dow = cal.get(java.util.Calendar.DAY_OF_WEEK)
        // Точный математический сдвиг до понедельника текущей недели
        val daysSinceMonday = if (dow == java.util.Calendar.SUNDAY) 6 else dow - java.util.Calendar.MONDAY
        cal.add(java.util.Calendar.DAY_OF_MONTH, -daysSinceMonday)
        if (weekOffset != 0) {
            cal.add(java.util.Calendar.DAY_OF_MONTH, weekOffset * 7)
        }
        val dayNames = listOf("ПН", "ВТ", "СР", "ЧТ", "ПТ", "СБ", "ВС")
        val curDateStr = sdf.format(java.util.Calendar.getInstance().time)

        (0 until 7).map { i ->
            val dateStr = sdf.format(cal.time)
            val dayNum = cal.get(java.util.Calendar.DAY_OF_MONTH).toString()
            val item = DaySelectorItem(
                dayIndex = i,
                dayName = dayNames[i],
                dayNumber = dayNum,
                dateStr = dateStr,
                isToday = dateStr == curDateStr
            )
            cal.add(java.util.Calendar.DAY_OF_MONTH, 1)
            item
        }
    }

    val weekWithAttendance = remember(weekDays, weekSchedule, scheduleToday, scheduleTomorrow, attendanceByDate, todayDateStr) {
        val tomorrow = java.time.LocalDate.parse(todayDateStr).plusDays(1).toString()
        weekDays.associate { day ->
            val date = day.dateStr
            val lessons = weekSchedule[date] ?: when (date) {
                todayDateStr -> scheduleToday
                tomorrow -> scheduleTomorrow
                else -> emptyList()
            }
            date to applyScheduleAttendance(lessons, attendanceByDate[date])
        }
    }

    // Автоматическая подгрузка расписания уроков для выбранной недели, если данных еще нет в кэше
    LaunchedEffect(weekOffset, todayDateStr, active) {
        if (!active) return@LaunchedEffect
        val firstDate = weekDays.firstOrNull()?.dateStr ?: return@LaunchedEffect
        val lastDate = weekDays.lastOrNull()?.dateStr ?: return@LaunchedEffect
        val isAlreadyCached = weekDays.all { weekSchedule.containsKey(it.dateStr) }
        if (!isAlreadyCached) {
            viewModel.loadScheduleForDates(firstDate, lastDate)
        }
    }

    val currentMonthYear = remember(weekDays) {
        val firstDateStr = weekDays.firstOrNull()?.dateStr ?: ""
        val parsed = try { sdf.parse(firstDateStr) } catch (_: Exception) { null }
        if (parsed != null) {
            val month = java.text.SimpleDateFormat("LLLL", java.util.Locale("ru")).format(parsed)
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(java.util.Locale("ru")) else it.toString() }
            val year = java.text.SimpleDateFormat("yyyy", java.util.Locale.getDefault()).format(parsed)
            "$month $year"
        } else {
            val cal = java.util.Calendar.getInstance()
            val month = java.text.SimpleDateFormat("LLLL", java.util.Locale("ru")).format(cal.time)
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(java.util.Locale("ru")) else it.toString() }
            val year = cal.get(java.util.Calendar.YEAR)
            "$month $year"
        }
    }

    val hideEmptyScheduleDays by viewModel.hideEmptyScheduleDays.collectAsState()

    val displayedWeekDays = remember(weekDays, weekSchedule, hideEmptyScheduleDays) {
        if (!hideEmptyScheduleDays) weekDays
        else {
            weekDays.filter { day ->
                day.isToday || (weekSchedule[day.dateStr]?.isNotEmpty() == true)
            }.ifEmpty { weekDays }
        }
    }

    val daysDates = remember(weekDays) {
        weekDays.map { it.dateStr }
    }

    val todayDayOfWeekIndex = remember(todayDateStr) {
        val cal = java.util.Calendar.getInstance()
        val dow = cal.get(java.util.Calendar.DAY_OF_WEEK)
        when (dow) {
            java.util.Calendar.MONDAY -> 0
            java.util.Calendar.TUESDAY -> 1
            java.util.Calendar.WEDNESDAY -> 2
            java.util.Calendar.THURSDAY -> 3
            java.util.Calendar.FRIDAY -> 4
            java.util.Calendar.SATURDAY -> 5
            else -> 0
        }
    }

    val defaultSelectedDayIndex = remember(weekOffset, scheduleToday, isSunday, todayDayOfWeekIndex) {
        if (isSunday) {
            0 // В воскресенье всегда выбираем понедельник
        } else if (weekOffset == 0) {
            val isTomorrow = viewModel.computeSmartDefaultDay(scheduleToday) == ru.mesh.expressive.ui.viewmodel.DashboardDay.TOMORROW
            if (isTomorrow && todayDayOfWeekIndex < 5) {
                todayDayOfWeekIndex + 1
            } else {
                todayDayOfWeekIndex
            }
        } else {
            0
        }
    }

    var selectedDayIndex by rememberSaveable { mutableIntStateOf(defaultSelectedDayIndex) }
    var userManuallySelectedDay by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(todayDateStr, isNextWeekAuto) {
        if (!userManuallySelectedDay) weekOffset = if (isNextWeekAuto) 1 else 0
    }

    LaunchedEffect(defaultSelectedDayIndex) {
        if (!userManuallySelectedDay) {
            selectedDayIndex = defaultSelectedDayIndex
        }
    }

    ExpressivePullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = { viewModel.refreshData() },
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy((ru.mesh.expressive.ui.theme.LocalUiCustomization.current.spacing + 6).dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp)
        ) {
            item(key = "week_calendar") {
                val isCurrentWeek = weekOffset == (if (isNextWeekAuto) 1 else 0)
                val isCurrentDay = if (isSunday) selectedDayIndex == 0 else selectedDayIndex == todayDayOfWeekIndex
                val hapticsEnabled = ru.mesh.expressive.ui.components.LocalHapticFeedbackEnabled.current
                Surface(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(currentMonthYear.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 2)
                            IconButton(onClick = { weekOffset--; userManuallySelectedDay = true; selectedDayIndex = 0 }) { Icon(ReMeshIcons.ChevronLeft, contentDescription = "Предыдущая неделя") }
                            IconButton(onClick = { weekOffset++; userManuallySelectedDay = true; selectedDayIndex = 0 }) { Icon(ReMeshIcons.ChevronRight, contentDescription = "Следующая неделя") }
                        }
                        if (!isCurrentWeek || !isCurrentDay) {
                            OutlinedButton(onClick = { weekOffset = if (isNextWeekAuto) 1 else 0; userManuallySelectedDay = false; selectedDayIndex = defaultSelectedDayIndex }, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium) { Text(if (isSunday) "К следующему понедельнику" else "К сегодняшнему дню") }
                        }
                        ru.mesh.expressive.ui.components.ExpressiveChipSegmentedToggle(
                            items = listOf(0, 1, 2), selectedItem = scheduleMode, onItemSelected = setScheduleMode,
                            label = { listOf("Шкала", "Список", "Неделя")[it] },
                            icon = { listOf(ReMeshIcons.Schedule, ReMeshIcons.Subject, ReMeshIcons.CalendarMonth)[it] }
                        )
                        if (scheduleMode != 2) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            displayedWeekDays.forEach { day ->
                                val selected = day.dayIndex == selectedDayIndex
                                val colors = MaterialTheme.colorScheme
                                Surface(onClick = { if (!selected) { if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); userManuallySelectedDay = true; selectedDayIndex = day.dayIndex } },
                                    modifier = Modifier.weight(1f).heightIn(min = 60.dp), shape = RoundedCornerShape(12.dp),
                                    color = if (selected) colors.primary else if (day.isToday) colors.primaryContainer else colors.surfaceContainerHigh,
                                    contentColor = if (selected) colors.onPrimary else if (day.isToday) colors.onPrimaryContainer else colors.onSurface) {
                                    Column(Modifier.padding(horizontal = 2.dp, vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(day.dayName, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                        Text(day.dayNumber, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                                        Box(Modifier.size(4.dp).clip(CircleShape).background(if (day.isToday) LocalContentColor.current else Color.Transparent))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (scheduleMode == 2) {
                item(key = "weekly_schedule_grid") {
                    FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = 2,
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        weekDays.forEach { day ->
                            val entries = weekWithAttendance[day.dateStr].orEmpty()
                            val weekLessons = if (hideExtraActivities) entries.filterNot { it.isExtraActivity } else entries
                            MeshCard(Modifier.fillMaxWidth(.48f), containerColor = if (day.isToday) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerLow) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    TextButton(onClick = {
                                        selectedDayIndex = day.dayIndex
                                        userManuallySelectedDay = true
                                        setScheduleMode(1)
                                    }, contentPadding = PaddingValues(0.dp)) { Text("${day.dayName} ${day.dayNumber}") }
                                    if (weekLessons.isEmpty()) Text(emptyDay(day.dateStr, entries.isNotEmpty()), style = MaterialTheme.typography.bodySmall)
                                    weekLessons.forEach { lesson ->
                                        Column(Modifier.fillMaxWidth().clickable { viewModel.openLessonDetails(lesson) }.padding(start = 2.dp)) {
                                            Text("${lesson.startTime} ${lesson.subject}", maxLines = 2, overflow = TextOverflow.Ellipsis,
                                                style = MaterialTheme.typography.bodySmall)
                                            LessonStatusBadges(lesson, Modifier.padding(bottom = 3.dp), showChanges = false)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                return@LazyColumn
            }
            // Lessons List for Selected Day
            val selectedDateStr = daysDates.getOrNull(selectedDayIndex) ?: ""
            val rawLessons = weekWithAttendance[selectedDateStr].orEmpty()
            val visibleLessons = if (hideExtraActivities) rawLessons.filterNot { it.isExtraActivity } else rawLessons
            val lessons = if (scheduleMode == 0) visibleLessons.sortedWith(
                compareBy<LessonScheduleItem> { parseLessonTime(it.startTime) ?: java.time.LocalTime.MAX }.thenBy { it.lessonNumber }
            ) else visibleLessons

            stickyHeader(key = "selected_day_summary") {
                Surface(Modifier.fillMaxWidth().onSizeChanged { dayHeaderHeight = it.height }, shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha=.5f))) {
                Column(Modifier.padding(horizontal=12.dp, vertical=8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    val selected = weekDays.getOrNull(selectedDayIndex)
                    Text(selected?.let { "${it.dayName}, ${it.dayNumber} · Уроки" } ?: "Уроки на выбранный день", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    val canceled = lessons.count { it.isCanceled }
                    val dailyTotal = if (lessons.isEmpty()) emptyDay(selectedDateStr, rawLessons.isNotEmpty()) else "Уроков: ${lessons.size - canceled}"
                    val endTime = lessons.filterNot { it.isCanceled }.mapNotNull { parseLessonTime(it.endTime) }.maxOrNull()
                    val dayInfo = listOfNotNull(dailyTotal, endTime?.let { "до $it" }, "отменено: $canceled".takeIf { canceled > 0 })
                    Text(dayInfo.joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val count = lessons.count { it.isReplacement && !it.isCanceled }
                    if (count > 0) TextButton(onClick = {
                        val first = lessons.indexOfFirst { it.isReplacement && !it.isCanceled }
                        scope.launch { listState.animateScrollToItem(first + 2, scrollOffset = -dayHeaderHeight) }
                    }) { Text("Замен: $count", color = MaterialTheme.colorScheme.primary) }
                }
                }
            }
            if (lessons.isEmpty()) {
                item(key = "schedule_empty_$selectedDayIndex") {
                    ru.mesh.expressive.ui.components.ExpressiveEmptyState(
                        title = "Здесь ничего нет",
                        subtitle = emptyDay(selectedDateStr, rawLessons.isNotEmpty()),
                        icon = ReMeshIcons.CalendarToday
                    )
                }
            } else {
                itemsIndexed(
                    items = lessons,
                    key = { index, it -> "${index}_${it.id.ifBlank { "${selectedDayIndex}_${it.lessonNumber}_${it.startTime}_${it.subject}" }}" },
                    contentType = { _, _ -> "lesson" }
                ) { index, lesson ->
                    val ongoing = selectedDateStr == now.toLocalDate().toString() && lesson.inProgressAt(now.toLocalTime())
                    val displayed = if (lesson.isOngoing == ongoing) lesson else lesson.copy(isOngoing = ongoing)
                    val open: (Offset?) -> Unit = { viewModel.openLessonDetails(lesson, it) }
                    Box(Modifier.reMeshEntrance(selectedDateStr, index.coerceAtMost(3) * 30)) {
                        if (scheduleMode == 0) {
                            ScheduleTimelineRow(displayed, lessons.getOrNull(index - 1), isCompactSchedule, now.toLocalTime(), open)
                        } else {
                            DetailedLessonCard(displayed, preferredMode > 0 || isCompactSchedule, open)
                        }
                    }
                }
            }

            // Каникулы и график периодов внизу расписания
            item(key = "vacations_card") {
                Spacer(modifier = Modifier.height(6.dp))
                ru.mesh.expressive.ui.components.VacationsCard(
                    viewModel = viewModel,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun ScheduleTimelineRow(
    lesson: LessonScheduleItem,
    previous: LessonScheduleItem?,
    compact: Boolean,
    now: java.time.LocalTime,
    onClick: (Offset?) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val start = parseLessonTime(lesson.startTime)
    val previousEnd = previous?.takeUnless { it.isCanceled }?.let { parseLessonTime(it.endTime) }
    val gap = if (start != null && previousEnd != null && !lesson.isCanceled) {
        java.time.Duration.between(previousEnd, start).toMinutes()
    } else 0
    Row(
        modifier = Modifier.fillMaxWidth().drawBehind {
            val rail = 58.dp.toPx()
            drawLine(colors.outlineVariant, Offset(rail, 0f), Offset(rail, size.height + 8.dp.toPx()), 2.dp.toPx())
            drawCircle(
                if (lesson.isOngoing) colors.primary else colors.outline,
                radius = if (lesson.isOngoing) 5.dp.toPx() else 3.dp.toPx(),
                center = Offset(rail, if (gap > 0) 37.dp.toPx() else 15.dp.toPx())
            )
        }
    ) {
        Column(Modifier.width(53.dp).padding(top = if (gap > 0) 24.dp else 5.dp)) {
            Text(lesson.startTime.ifBlank { "—" }, style = MaterialTheme.typography.titleSmall,
                color = if (lesson.isOngoing) colors.primary else colors.onSurface)
            if (lesson.endTime.isNotBlank()) {
                Text(lesson.endTime, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (gap > 0) {
                Text("Перерыв · $gap мин", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
            if (lesson.isOngoing) {
                Text("Идёт сейчас", style = MaterialTheme.typography.labelLarge, color = colors.primary)
                val end = parseLessonTime(lesson.endTime)
                if (start != null && end != null && start < end && now >= start && now < end) {
                    val total = java.time.Duration.between(start,end).seconds
                    val remaining = java.time.Duration.between(now,end).seconds
                    LinearProgressIndicator(progress = { AuroraPrism.elapsedFraction(remaining,total) },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape))
                }
            }
            DetailedLessonCard(lesson, compact, onClick, showTime = false)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DetailedLessonCard(
    lesson: LessonScheduleItem,
    isCompact: Boolean = false,
    onClick: ((Offset?) -> Unit)? = null,
    showTime: Boolean = true
) {
    val view = LocalView.current
    var origin by remember(lesson.id) { mutableStateOf<Offset?>(null) }
    val trackTitle = Modifier.onGloballyPositioned { origin = it.onScreenPosition(view) }
    val clipboard = LocalClipboardManager.current
    var radialOpen by remember(lesson.id) { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    if (radialOpen && onClick != null) {
        val actions = buildList {
            add(RadialAction("Об уроке", ReMeshIcons.Info) { onClick(origin) })
            add(RadialAction("Копировать урок", ReMeshIcons.ContentCopy) { clipboard.setText(AnnotatedString(listOf(lesson.subject, "${lesson.startTime}–${lesson.endTime}", lesson.room).filter { it.isNotBlank() }.joinToString(" · "))) })
            if (lesson.teacherName.isNotBlank()) add(RadialAction("Копировать ФИО", ReMeshIcons.Person) { clipboard.setText(AnnotatedString(lesson.teacherName)) })
            if (!lesson.homework.isNullOrBlank()) add(RadialAction("Копировать ДЗ", ReMeshIcons.Assignment) { clipboard.setText(AnnotatedString(lesson.homework.orEmpty())) })
        }
        RadialActionsDialog(actions, { radialOpen = false })
    }
    val lessonClick = if (onClick != null) Modifier.reMeshPress(interaction, .985f).combinedClickable(
        interactionSource=interaction, indication=null, onClick={ onClick(origin) }, onLongClick={ radialOpen=true }) else Modifier
    val location = lesson.roomLabel().takeUnless { lesson.room.isBlank() || lesson.room == "—" }
    val gradeText = lesson.rawMark?.takeUnless { attendanceFromMark(it) != null }
    val timeAndRoom = listOfNotNull(
        "${lesson.startTime}–${lesson.endTime}".takeIf { showTime && lesson.startTime.isNotBlank() },
        location
    ).joinToString(" · ")
    if (isCompact) {
        val compactShape = if (LocalMeshModern.current) MaterialTheme.shapes.medium else RoundedCornerShape(14.dp)
        val compactColor = if (lesson.isOngoing)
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
            Column(modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 10.dp)) {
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
                            color = if (lesson.isOngoing) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.lerp(MaterialTheme.colorScheme.surfaceVariant, subjectAccent(lesson.subject), .22f),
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
                        if (timeAndRoom.isNotBlank()) {
                            Text(text = timeAndRoom, style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = lesson.subject,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = trackTitle.weight(1f, fill = false)
                        )
                    }

                    val hasMark = lesson.mark != null || lesson.isPoint || !gradeText.isNullOrBlank()
                    if (hasMark) {
                        val isPt = lesson.isPoint || lesson.rawMark?.endsWith(".") == true || lesson.rawMark == "."
                        val markText = when {
                            !gradeText.isNullOrBlank() -> gradeText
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
                                text = markText + ru.mesh.expressive.shared.gradeWeightSuperscript(lesson.markWeight),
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
    } else {
        // Full teacher information is available in the lesson detail pane.
        MeshCard(
            modifier = Modifier
                .fillMaxWidth()
                .clip(meshCardShape())
                .then(lessonClick),
            containerColor = if (lesson.isOngoing)
                MaterialTheme.colorScheme.primaryContainer
            else
                MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = CircleShape,
                            color = if (lesson.isOngoing) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.lerp(MaterialTheme.colorScheme.surfaceVariant, subjectAccent(lesson.subject), .22f),
                            modifier = Modifier.size(32.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "${lesson.lessonNumber}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (lesson.isOngoing) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = timeAndRoom,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    val hasDetailedMark = lesson.mark != null || lesson.isPoint || !gradeText.isNullOrBlank()
                    if (hasDetailedMark) {
                        val isPt = lesson.isPoint || lesson.rawMark?.endsWith(".") == true || lesson.rawMark == "."
                        val markText = when {
                            !gradeText.isNullOrBlank() -> gradeText
                            isPt -> if (lesson.mark != null) "${lesson.mark}." else "•"
                            lesson.mark != null -> "${lesson.mark}"
                            else -> "•"
                        }
                        val prefix = if (isPt) "Точка: " else "Оценка: "
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isPt) ScoreOrangeContainer else MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = "$prefix$markText${ru.mesh.expressive.shared.gradeWeightSuperscript(lesson.markWeight)}",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (isPt) ScoreOrange else MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = lesson.subject,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = trackTitle.weight(1f, fill = false)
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
                        shape = RoundedCornerShape(12.dp),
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
