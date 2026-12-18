package ru.mesh.expressive.ui.screens

import ru.mesh.expressive.ui.icons.ReMeshIcons
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import ru.mesh.expressive.ui.components.ExpressiveMarkPlaque
import ru.mesh.expressive.ui.components.onScreenPosition
import ru.mesh.expressive.ui.components.reMeshCascadeItem
import ru.mesh.expressive.ui.components.rememberReMeshCascade
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.mesh.expressive.data.model.MarkItem
import ru.mesh.expressive.data.model.SubjectSummary
import ru.mesh.expressive.ui.components.ExpressiveChipSegmentedToggle
import ru.mesh.expressive.ui.components.ExpressiveEmptyState
import ru.mesh.expressive.ui.components.ExpressivePullToRefreshBox
import ru.mesh.expressive.ui.components.MeshCard
import ru.mesh.expressive.ui.components.MeshCardLevel
import ru.mesh.expressive.ui.components.MeshTextButton
import ru.mesh.expressive.ui.theme.LocalUiCustomization
import ru.mesh.expressive.ui.viewmodel.MarksViewMode
import ru.mesh.expressive.util.mondayOfWeek
import ru.mesh.expressive.util.weeklyMarksIndex
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val marksLocale = Locale.forLanguageTag("ru")
private val marksMonthDay = DateTimeFormatter.ofPattern("d MMMM", marksLocale)
private val marksDate = DateTimeFormatter.ofPattern("EEEE, d MMMM", marksLocale)
private val marksDayLetters = listOf("ПН", "ВТ", "СР", "ЧТ", "ПТ", "СБ", "ВС")

@Composable
internal fun MarksModeSelector(mode: MarksViewMode, onModeChanged: (MarksViewMode) -> Unit) {
    ExpressiveChipSegmentedToggle(
        items = listOf(MarksViewMode.BY_DATE, MarksViewMode.BY_SUBJECT),
        selectedItem = mode,
        onItemSelected = onModeChanged,
        label = { if (it == MarksViewMode.BY_DATE) "Неделя" else "Предметы" },
        icon = { if (it == MarksViewMode.BY_DATE) ReMeshIcons.CalendarMonth else ReMeshIcons.Subject }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun WeeklyMarksScreen(
    summaries: List<SubjectSummary>,
    refreshing: Boolean,
    offline: Boolean,
    compact: Boolean,
    onCompactChange: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onModeChanged: (MarksViewMode) -> Unit,
    onMarkClick: (MarkItem, Offset?) -> Unit
) {
    val today by produceState(LocalDate.now()) {
        while (true) {
            value = LocalDate.now()
            delay(60_000)
        }
    }
    val byDay = remember(summaries, today) { weeklyMarksIndex(summaries, today) }
    val currentWeek = today.mondayOfWeek()
    val yearStart = LocalDate.of(if (today.monthValue >= 8) today.year else today.year - 1, 8, 1)
    val firstWeek = minOf(yearStart, byDay.keys.minOrNull() ?: yearStart).mondayOfWeek()
    val lastPage = ChronoUnit.WEEKS.between(firstWeek, currentWeek).toInt()
    var startedOnWeek by rememberSaveable { mutableStateOf(currentWeek.toString()) }
    val pager = key(firstWeek) {
        val previousWeek = LocalDate.parse(startedOnWeek)
        val initialPage = ChronoUnit.WEEKS.between(firstWeek, previousWeek).toInt().coerceIn(0, lastPage)
        rememberPagerState(initialPage = initialPage, pageCount = { lastPage + 1 })
    }
    val scope = rememberCoroutineScope()
    LaunchedEffect(pager, firstWeek) {
        snapshotFlow { pager.settledPage }.collect { startedOnWeek = firstWeek.plusWeeks(it.toLong()).toString() }
    }
    val gap = LocalUiCustomization.current.spacing.dp
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.Center) {
            MarksModeSelector(MarksViewMode.BY_DATE, onModeChanged)
        }
        ExpressivePullToRefreshBox(refreshing, onRefresh, Modifier.weight(1f)) {
            HorizontalPager(
                state = pager,
                key = { firstWeek.plusWeeks(it.toLong()).toString() },
                verticalAlignment = Alignment.Top,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val monday = firstWeek.plusWeeks(page.toLong())
                var dayNumber by rememberSaveable(monday.toString()) { mutableIntStateOf(-1) }
                val days = remember(monday) { List(7) { monday.plusDays(it.toLong()) } }
                var filter by rememberSaveable(monday.toString()) { mutableIntStateOf(0) }
                val shown = if (dayNumber in days.indices) listOf(days[dayNumber]) else days
                val weekMarks = days.flatMap { byDay[it].orEmpty() }
                fun shownMarks(day: LocalDate) = byDay[day].orEmpty().filter {
                    when (filter) {
                        1 -> it.isControlMark()
                        2 -> it.isPointMark()
                        else -> true
                    }
                }
                val withMarks = shown.filter { shownMarks(it).isNotEmpty() }
                val weekCascade = rememberReMeshCascade(Triple(monday, dayNumber, filter))
                val weekView = LocalView.current
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(gap)
                ) {
                    item(key = "week_picker") {
                        MeshCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(enabled = page > 0, onClick = { scope.launch { pager.animateScrollToPage(page - 1) } }) {
                                        Icon(ReMeshIcons.ChevronLeft, "Предыдущая неделя")
                                    }
                                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(weekLabel(monday), style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold)
                                        val count = days.sumOf { byDay[it].orEmpty().size }
                                        Text("Оценок за неделю: $count", style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        if (offline) Text("Сохранённые данные", style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(enabled = page < lastPage, onClick = { scope.launch { pager.animateScrollToPage(page + 1) } }) {
                                        Icon(ReMeshIcons.ChevronRight, "Следующая неделя")
                                    }
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    days.forEachIndexed { index, day ->
                                        val count = byDay[day].orEmpty().size
                                        val selected = dayNumber == index
                                        Surface(
                                            selected = selected,
                                            onClick = { dayNumber = if (selected) -1 else index },
                                            modifier = Modifier.weight(1f).heightIn(min = 54.dp).semantics {
                                                contentDescription = "${day.format(marksDate)}, оценок: $count"
                                            },
                                            shape = MaterialTheme.shapes.medium,
                                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
                                        ) {
                                            Column(Modifier.padding(vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                                Text(marksDayLetters[index], style = MaterialTheme.typography.labelSmall)
                                                Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = if (day == today) FontWeight.Bold else FontWeight.Normal,
                                                    color = if (day == today && !selected) MaterialTheme.colorScheme.primary else LocalContentColor.current)
                                                Text(if (count > 0) count.toString() else " ", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                }
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(
                                        "Все · ${weekMarks.size}",
                                        "Контрольные · ${weekMarks.count { it.isControlMark() }}",
                                        "Точки · ${weekMarks.count { it.isPointMark() }}"
                                    ).forEachIndexed { index, title ->
                                        FilterChip(selected = filter == index, onClick = { filter = index; dayNumber = -1 }, label = { Text(title) })
                                    }
                                }
                                MeshTextButton(onClick = { onCompactChange(!compact) }) {
                                    Text(if (compact) "Вид: компактная лента" else "Вид: карточки")
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically) {
                                    MeshTextButton(onClick = { dayNumber = -1 }, enabled = dayNumber != -1) { Text("Вся неделя") }
                                    if (dayNumber in days.indices) {
                                        Row {
                                            IconButton(enabled = dayNumber > 0, onClick = { dayNumber-- }) {
                                                Icon(ReMeshIcons.ChevronLeft, "Предыдущий день")
                                            }
                                            IconButton(enabled = dayNumber < days.lastIndex, onClick = { dayNumber++ }) {
                                                Icon(ReMeshIcons.ChevronRight, "Следующий день")
                                            }
                                        }
                                    } else if (page != lastPage) {
                                        MeshTextButton(onClick = { scope.launch { pager.animateScrollToPage(lastPage) } }) {
                                            Text("К текущей")
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (withMarks.isEmpty() && !compact) {
                        item(key = "no_week_marks") {
                            ExpressiveEmptyState(
                                title = if (dayNumber == -1) "Нет оценок за неделю" else "Нет оценок за день",
                                subtitle = if (offline) "В сохранённых данных за этот период оценок нет"
                                    else if (dayNumber == -1) "Листайте недели, чтобы посмотреть другие даты" else "Нажмите «Вся неделя», чтобы увидеть другие дни",
                                icon = ReMeshIcons.CalendarMonth
                            )
                        }
                    }
                    val visibleDates = if (compact) shown else withMarks
                    itemsIndexed(visibleDates, key = { _, it -> it.toString() }) { index, date ->
                        var cardOrigin by remember { mutableStateOf<Offset?>(null) }
                        Box(
                            Modifier
                                .animateItemPlacement()
                                .reMeshCascadeItem(weekCascade, index, stepMillis = 30, maxItems = 6)
                                .onGloballyPositioned {
                                    cardOrigin = it.onScreenPosition(weekView) + Offset(it.size.width * .5f, it.size.height * .5f)
                                }
                        ) {
                            if (compact) CompactMarkDay(date, shownMarks(date), onMarkClick)
                            else DateMarksGroupCard(
                                date = date.toString(),
                                marks = shownMarks(date),
                                onMarkClick = { onMarkClick(it, cardOrigin) },
                                title = date.format(marksDate).replaceFirstChar { it.uppercase() }
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun weekLabel(start: LocalDate): String {
    val end = start.plusDays(6)
    return if (start.month == end.month) "${start.dayOfMonth}–${end.format(marksMonthDay)}"
    else if (start.year == end.year) "${start.format(marksMonthDay)} – ${end.format(marksMonthDay)}"
    else "${start.format(marksMonthDay)} ${start.year} – ${end.format(marksMonthDay)} ${end.year}"
}


private fun MarkItem.isControlMark() = controlFormName?.contains("контрольн", ignoreCase = true) == true

private fun MarkItem.isPointMark() = isPoint || !pointDate.isNullOrBlank() || rawValue.endsWith(".")

@Composable
private fun CompactMarkDay(date: LocalDate, marks: List<MarkItem>, onMarkClick: (MarkItem, Offset?) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    MeshCard(Modifier.fillMaxWidth(), level = MeshCardLevel.FLAT) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp, horizontal = 11.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.width(42.dp).padding(top = 9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(marksDayLetters[date.dayOfWeek.value - 1], style = MaterialTheme.typography.labelSmall)
                Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.titleMedium)
            }
            Column(Modifier.weight(1f)) {
                if (marks.isEmpty()) Text("Нет оценок", Modifier.padding(vertical = 12.dp),
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                marks.forEachIndexed { index, mark ->
                    if (index > 0) HorizontalDivider(color = colors.outlineVariant)
                    var rowOrigin by remember { mutableStateOf<Offset?>(null) }
                    Row(Modifier.fillMaxWidth()
                        .onGloballyPositioned { rowOrigin = it.onScreenPosition(view) + Offset(it.size.width * .5f, it.size.height * .5f) }
                        .clickable { onMarkClick(mark, rowOrigin) }.heightIn(min = 48.dp)
                        .padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.width(3.dp).height(26.dp).background(subjectAccent(mark.subject), MaterialTheme.shapes.small))
                        Column(Modifier.weight(1f)) {
                            Text(mark.subject.ifBlank { "Оценка" }, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val work = mark.controlFormName?.takeUnless { it.isBlank() } ?: mark.topic
                            if (work.isNotBlank()) Text(work, style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        ExpressiveMarkPlaque(mark, size = 34.dp, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}
