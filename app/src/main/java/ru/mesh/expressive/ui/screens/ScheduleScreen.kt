package ru.mesh.expressive.ui.screens

import ru.mesh.expressive.ui.components.ExpressiveIconButton

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import ru.mesh.expressive.ui.components.MeshOutlinedButton as OutlinedButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

@Composable
fun ScheduleScreen(viewModel: MeshMainViewModel) {
    val haptic = LocalHapticFeedback.current
    val weekSchedule by viewModel.weekSchedule.collectAsState()
    val scheduleToday by viewModel.scheduleToday.collectAsState()
    val scheduleTomorrow by viewModel.scheduleTomorrow.collectAsState()
    val isCompactSchedule by viewModel.isCompactSchedule.collectAsState()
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
    val todayDateStr = remember { sdf.format(todayCal.time) }

    val isSunday = todayDow == java.util.Calendar.SUNDAY
    val isNextWeekAuto = remember(isSunday, weekSchedule) {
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

    val weekDays = remember(weekOffset) {
        val cal = java.util.Calendar.getInstance()
        val dow = cal.get(java.util.Calendar.DAY_OF_WEEK)
        // Точный математический сдвиг до понедельника текущей недели
        val daysSinceMonday = if (dow == java.util.Calendar.SUNDAY) 6 else dow - java.util.Calendar.MONDAY
        cal.add(java.util.Calendar.DAY_OF_MONTH, -daysSinceMonday)
        if (weekOffset != 0) {
            cal.add(java.util.Calendar.DAY_OF_MONTH, weekOffset * 7)
        }
        val dayNames = listOf("ПН", "ВТ", "СР", "ЧТ", "ПТ", "СБ")
        val curDateStr = sdf.format(java.util.Calendar.getInstance().time)

        (0 until 6).map { i ->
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

    // Автоматическая подгрузка расписания уроков для выбранной недели, если данных еще нет в кэше
    LaunchedEffect(weekOffset) {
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

    val todayDayOfWeekIndex = remember {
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

    val defaultSelectedDayIndex = remember(weekOffset, scheduleToday, isSunday) {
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
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 120.dp)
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
                            IconButton(onClick = { weekOffset--; userManuallySelectedDay = true; selectedDayIndex = 0 }) { Icon(Icons.Default.ChevronLeft, contentDescription = "Предыдущая неделя") }
                            IconButton(onClick = { weekOffset++; userManuallySelectedDay = true; selectedDayIndex = 0 }) { Icon(Icons.Default.ChevronRight, contentDescription = "Следующая неделя") }
                        }
                        if (!isCurrentWeek || !isCurrentDay) {
                            OutlinedButton(onClick = { weekOffset = if (isNextWeekAuto) 1 else 0; userManuallySelectedDay = false; selectedDayIndex = defaultSelectedDayIndex }, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium) { Text(if (isSunday) "К следующему понедельнику" else "К сегодняшнему дню") }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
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

            // Lessons List for Selected Day
            val selectedDateStr = daysDates.getOrNull(selectedDayIndex) ?: ""
            val rawLessons = weekSchedule[selectedDateStr]
                ?: if (weekOffset == 0 && !isSunday) {
                    when (selectedDayIndex) {
                        todayDayOfWeekIndex -> scheduleToday
                        todayDayOfWeekIndex + 1 -> scheduleTomorrow
                        else -> emptyList()
                    }
                } else {
                    emptyList()
                }
            val lessons = if (hideExtraActivities) rawLessons.filterNot { it.isExtraActivity } else rawLessons

            item(key = "selected_day_summary") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Уроки на выбранный день", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(if (lessons.isEmpty()) "Нет занятий" else "Всего уроков: ${lessons.size}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (lessons.isEmpty()) {
                item(key = "schedule_empty_$selectedDayIndex") {
                    ru.mesh.expressive.ui.components.ExpressiveEmptyState(
                        title = "Здесь ничего нет",
                        subtitle = "На выбранный день уроков в расписании нет",
                        icon = Icons.Default.CalendarToday
                    )
                }
            } else {
                itemsIndexed(
                    items = lessons,
                    key = { index, it -> "${index}_${it.id.ifBlank { "${selectedDayIndex}_${it.lessonNumber}_${it.startTime}_${it.subject}" }}" },
                    contentType = { _, _ -> "lesson" }
                ) { _, lesson ->
                    DetailedLessonCard(
                        lesson = lesson,
                        isCompact = isCompactSchedule,
                        onClick = { viewModel.openLessonDetails(lesson) }
                    )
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
fun DetailedLessonCard(
    lesson: LessonScheduleItem,
    isCompact: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val isControlWork = lesson.isControlWork ||
        lesson.lessonFormName?.contains("Контрольн", ignoreCase = true) == true
    if (isCompact) {
        val compactShape = if (LocalMeshModern.current) MaterialTheme.shapes.medium else RoundedCornerShape(14.dp)
        val compactColor = if (lesson.isOngoing)
            MaterialTheme.colorScheme.primaryContainer
        else
            MaterialTheme.colorScheme.surfaceContainerLow
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clip(compactShape)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
            shape = compactShape,
            colors = CardDefaults.cardColors(
                containerColor = if (lesson.isOngoing)
                    MaterialTheme.colorScheme.primaryContainer
                else
                    MaterialTheme.colorScheme.surfaceContainerLow
            )
        ) {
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
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isControlWork) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.errorContainer
                            ) {
                                Text(
                                    text = "КР",
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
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
        // Standard detailed view: room moved to time line, teacher removed
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clip(ExpressiveCardShape)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
            shape = if (LocalMeshModern.current) MaterialTheme.shapes.medium else ExpressiveCardShape,
            colors = CardDefaults.cardColors(
                containerColor = if (lesson.isOngoing)
                    MaterialTheme.colorScheme.primaryContainer
                else
                    MaterialTheme.colorScheme.surfaceContainerLow
            )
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
                            color = if (lesson.isOngoing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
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
                            Text(
                                text = "$prefix$markText${if (lesson.markWeight > 1.0) " (вес ${lesson.markWeight.toInt()})" else ""}",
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
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isControlWork) {
                        val badgeText = lesson.lessonFormName?.takeIf { it.isNotBlank() } ?: "КР"
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = PillShape,
                            color = MaterialTheme.colorScheme.errorContainer
                        ) {
                            Text(
                                text = badgeText,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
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
