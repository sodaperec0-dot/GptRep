package ru.mesh.expressive.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.data.model.*
import ru.mesh.expressive.ui.components.*
import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.ui.theme.LocalUiCustomization
import ru.mesh.expressive.ui.theme.UiOption
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel
import ru.mesh.expressive.util.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dayMonth = DateTimeFormatter.ofPattern("d MMMM", Locale.forLanguageTag("ru"))
private val dayYear = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("ru"))
private val shortDate = DateTimeFormatter.ofPattern("dd.MM")
private val quickFilters = listOf(HomeworkFilter.NEXT, HomeworkFilter.ACTIVE, HomeworkFilter.ALL)
private val extraFilters = listOf(HomeworkFilter.DONE, HomeworkFilter.TODAY, HomeworkFilter.WEEK,
    HomeworkFilter.DEADLINE, HomeworkFilter.OVERDUE, HomeworkFilter.DIGITAL)

private fun HomeworkFilter.title(next: LocalDate) = when (this) {
    HomeworkFilter.NEXT -> "К ${next.format(dayMonth)}"
    HomeworkFilter.ACTIVE -> "Активные"
    HomeworkFilter.ALL -> "Все задания"
    HomeworkFilter.DONE -> "Выполненные"
    HomeworkFilter.TODAY -> "Сегодня"
    HomeworkFilter.WEEK -> "Ближайшие 7 дней"
    HomeworkFilter.OVERDUE -> "Просроченные"
    HomeworkFilter.DEADLINE -> "По сроку"
    HomeworkFilter.DIGITAL -> "С ЦДЗ"
    HomeworkFilter.PENDING -> "Синхронизация"
}

@Composable
fun HomeworkScreen(viewModel: MeshMainViewModel) {
    val tasks by viewModel.homeworkList.collectAsState()
    val refreshing by viewModel.isRefreshing.collectAsState()
    val sync by viewModel.completion.collectAsState()
    val schedule by viewModel.weekSchedule.collectAsState()
    val hidden by viewModel.hideCompletedHomework.collectAsState()
    val coverage by viewModel.homeworkCoverage.collectAsState()
    val revision by viewModel.studyNotesRevision.collectAsState()
    val today = currentDiaryDate()
    val session = viewModel.sessionManager
    val steps = remember(revision, session.vipHistoryScope, tasks) { session.homeworkSteps }
    val nextDay = remember(today, schedule) { nextLessonDate(today, schedule) }
    HomeworkContent(
        tasks, today, nextDay, coverage, sync, hidden, refreshing, !viewModel.isLoggedIn,
        steps = steps, onRefresh = { viewModel.refreshData() },
        onOpen = { hw, origin -> viewModel.openHomeworkDetails(hw, origin = origin) }, onToggle = viewModel::toggleHomework
    )
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun HomeworkContent(
    tasks: List<HomeworkItem>, today: LocalDate, next: LocalDate,
    coverage: HomeworkCoverage, sync: Map<String, HomeworkSync>,
    hideCompleted: Boolean, refreshing: Boolean, demo: Boolean,
    steps: Map<String, List<HomeworkStep>>,
    onRefresh: () -> Unit, onOpen: (HomeworkItem, Offset?) -> Unit, onToggle: (HomeworkItem) -> Unit
) {
    val options = LocalUiCustomization.current
    val initial = HomeworkFilter.initial(options[UiOption.HOMEWORK_START])
    var filter by rememberSaveable(initial) { mutableStateOf(initial) }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var subject by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var reveal by rememberSaveable(filter, hideCompleted) { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val requester = remember { FocusRequester() }
    var focusSearch by remember { mutableStateOf(false) }
    val changed = subject.isNotBlank() || query.isNotBlank() || filter != initial || reveal
    val subjects = remember(tasks) { tasks.asSequence().map { it.subject }.filter(String::isNotBlank).distinct().sorted().toList() }
    val pending = remember(tasks) { tasks.count { it.pendingCompletion != null } }
    val board = remember(tasks, today, next, filter, subject, query, hideCompleted, reveal) {
        buildHomeworkBoard(tasks, today, next, filter, subject, query, hideCompleted && !reveal)
    }
    val keyedRows = remember(board.rows) {
        val seen = HashMap<String, Int>(board.rows.size)
        board.rows.map { row ->
            val count = seen[row.task.id] ?: 0
            seen[row.task.id] = count + 1
            val key = if (count == 0) "task_${row.task.id}" else "task_${row.task.id}_$count"
            key to row
        }
    }
    val motion = reMeshMotionEnabled()
    val fluid = LocalFluidEffectsAllowed.current && options[UiOption.FOCUS_MODE] == 0
    val highContrast = options[UiOption.HIGH_CONTRAST] == 1
    val hwCascade = rememberReMeshCascade(remember(filter, subject, reveal) { Triple(filter, subject, reveal) })
    val state = coverage.listState(today, board.total > 0, refreshing, demo, board.days)
    val complete = state == HomeworkListState.READY
    fun choose(choice: HomeworkFilter) {
        focus.clearFocus()
        filter = choice
        expanded = false
        reveal = false
    }
    fun clear(choice: HomeworkFilter) {
        query = ""
        subject = ""
        searching = false
        choose(choice)
    }
    val homeworkMods by ru.mesh.expressive.data.local.ReMeshModStore.mods.collectAsState()
    val hasHomeworkTopMods = remember(homeworkMods) {
        homeworkMods.any {
            it.enabled &&
                it.pkg.targetsSlot(ru.mesh.expressive.data.model.ModSlot.HOMEWORK_TOP) &&
                (it.pkg.html.isNotEmpty() || it.pkg.script.isNotEmpty())
        }
    }
    ExpressivePullToRefreshBox(refreshing, onRefresh, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().imePadding(),
            contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 16.dp + LocalFloatingDockClearance.current),
            verticalArrangement = Arrangement.spacedBy(meshSectionGap)
        ) {
            if (hasHomeworkTopMods) item(key = "mod_slot_homework_top", contentType = "remesh_mod_slot") {
                ru.mesh.expressive.ui.components.ModSlotCards(ru.mesh.expressive.data.model.ModSlot.HOMEWORK_TOP)
            }
            item(key = "homework_header", contentType = "homework_header") {
                StudyPanel {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        AnimatedContent(
                            targetState = filter,
                            transitionSpec = {
                                reMeshDepthTransition(
                                    direction = if (targetState.ordinal >= initialState.ordinal) 1 else -1,
                                    vertical = false,
                                    tuning = options.motionTuning,
                                    enabled = motion,
                                    fluid = fluid,
                                    highContrast = highContrast,
                                    transitionStyle = options[UiOption.TRANSITION_STYLE]
                                )
                            },
                            modifier = Modifier.weight(1f),
                            label = "homeworkFilterTitle"
                        ) { activeFilter ->
                            Text(activeFilter.title(next), Modifier.semantics { heading() },
                                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        }
                        IconButton(onClick = {
                            searching = !searching
                            focusSearch = searching
                            if (!searching) query = ""
                        }) {
                            Icon(if (searching) ReMeshIcons.Close else ReMeshIcons.Search,
                                if (searching) "Закрыть поиск и очистить запрос" else "Поиск заданий")
                        }
                        FilledTonalIconButton({ expanded = !expanded }) {
                            Icon(if (expanded) ReMeshIcons.ExpandLess else ReMeshIcons.Tune,
                                if (expanded) "Свернуть фильтры" else "Фильтры и предметы")
                        }
                    }
                    if (searching) {
                        OutlinedTextField(query, { query = it }, modifier = Modifier.fillMaxWidth().focusRequester(requester),
                            singleLine = true, label = { Text("Предмет или задание") },
                            shape = MaterialTheme.shapes.medium, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                            trailingIcon = if (query.isEmpty()) null else ({
                                IconButton({ query = "" }) { Icon(ReMeshIcons.Clear, "Очистить запрос") }
                            }))
                        LaunchedEffect(focusSearch) {
                            if (focusSearch) {
                                requester.requestFocus()
                                focusSearch = false
                            }
                        }
                    }
                    if (board.total > 0) {
                        when (filter) {
                            HomeworkFilter.ACTIVE, HomeworkFilter.OVERDUE, HomeworkFilter.DEADLINE,
                            HomeworkFilter.PENDING, HomeworkFilter.DONE ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Заданий · ", style = MaterialTheme.typography.titleSmall)
                                    ReMeshOdometerText(board.total.toString(), style = MaterialTheme.typography.titleSmall)
                                }
                            else -> HomeworkProgress(board.marked, board.total, complete)
                        }
                    }
                    StudySwitch(quickFilters, filter, {
                        when (it) {
                            HomeworkFilter.NEXT -> "К ${next.format(shortDate)}"
                            HomeworkFilter.ALL -> "Все"
                            else -> it.title(next)
                        }
                    }, ::choose)
                    ReMeshVisibility(expanded) {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            var menu by remember { mutableStateOf(false) }
                            Box {
                                MeshOutlinedButton({ menu = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text(subject.ifBlank { "Все предметы" }, Modifier.weight(1f))
                                    Icon(ReMeshIcons.ExpandMore, null)
                                }
                                DropdownMenu(menu, { menu = false }) {
                                    (listOf("") + subjects).forEach { option ->
                                        DropdownMenuItem(text = { Text(option.ifBlank { "Все предметы" }) },
                                            onClick = { subject = option; menu = false; expanded = false })
                                    }
                                }
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                extraFilters.forEach { choice ->
                                    FilterChip(filter == choice, { choose(choice) }, label = { Text(choice.title(next)) })
                                }
                            }
                        }
                    }
                    if (changed) {
                        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            if (subject.isNotEmpty() && !expanded) {
                                InputChip(true, { subject = "" }, label = { Text(subject) },
                                    trailingIcon = { Icon(ReMeshIcons.Close, "Убрать предмет", Modifier.size(18.dp)) })
                            }
                            MeshTextButton({ clear(initial) }, colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.onSurface)) { Text("Сбросить фильтры") }
                        }
                    }
                    if (!complete) {
                        CoverageNotice(state.hint, refreshing, "Обновить задания", onRefresh)
                    }
                    if (board.hidden > 0) {
                        MeshTextButton({ reveal = true }, colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurface)) { Text("Показать отмеченные · ${board.hidden}") }
                    }
                }
            }
            if (pending > 0 && filter != HomeworkFilter.PENDING) item(key = "pending", contentType = "pending_banner") {
                StudyLink(ReMeshIcons.Sync, "Синхронизация · $pending",
                    if (sync.values.any { it == HomeworkSync.UNCONFIRMED }) "Есть неподтверждённые отметки" else "Отправляем отметки") {
                    clear(HomeworkFilter.PENDING)
                }
            }
            if (board.total == 0 && complete) item(key = "empty", contentType = "empty_state") {
                val search = subject.isNotBlank() || query.isNotBlank()
                val empty = when {
                    search -> "Совпадений нет"
                    filter == HomeworkFilter.ACTIVE -> "Активных заданий нет"
                    filter == HomeworkFilter.PENDING -> "Нет ожидающих отметок"
                    filter == HomeworkFilter.OVERDUE -> "Просроченных заданий нет"
                    filter == HomeworkFilter.DONE -> "Отмеченных заданий нет"
                    else -> "Заданий нет"
                }
                ExpressiveEmptyState(empty, if (search) "Измените запрос или сбросьте фильтры" else filter.title(next),
                    if (search) ReMeshIcons.Search else ReMeshIcons.CheckCircleOutline)
            }
            itemsIndexed(keyedRows, key = { _, pair -> pair.first }, contentType = { _, _ -> "task" }) { index, (_, row) ->
                val date = row.date
                val hw = row.task
                Column(
                    Modifier
                        .fillMaxWidth()
                        .animateItemPlacement(reMeshSpring(options.motionTuning, motion, fallbackDuration = 280))
                        .reMeshCascadeItem(hwCascade, index, stepMillis = 30, maxItems = 7)
                ) {
                    if (board.days.size != 1 && (index == 0 || date != board.rows[index - 1].date)) {
                        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.padding(bottom = 6.dp).semantics { heading() }) {
                            Text(date?.format(if (date.year == today.year) dayMonth else dayYear) ?: "Без даты",
                                Modifier.padding(horizontal = 14.dp, vertical = 7.dp), style = MaterialTheme.typography.titleSmall)
                        }
                    }
                    HomeworkCard(
                        homework = hw, today = today, sync = sync[hw.id], steps = steps[hw.id].orEmpty(),
                        lines = 3, showDate = false,
                        onClick = { onOpen(hw, null) },
                        onOpenWithOrigin = { origin -> onOpen(hw, origin) },
                        onToggle = { onToggle(hw) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeworkProgress(marked: Int, total: Int, complete: Boolean) {
    val fraction by animateReMeshProgress(if (total == 0) 0f else marked.toFloat() / total, label = "checkedTasks")
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (complete) "Отмечено " else "Из загруженных отмечено ", style = MaterialTheme.typography.titleSmall)
                ReMeshOdometerText(marked.toString(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(" из $total", style = MaterialTheme.typography.titleSmall)
            }
            if (complete && marked < total) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Осталось ", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    ReMeshOdometerText(
                        value = (total - marked).toString(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        descending = true
                    )
                }
            }
        }
        LinearProgressIndicator(progress = { fraction }, Modifier.fillMaxWidth().height(7.dp).clip(MaterialTheme.shapes.small),
            color = colors.primary, trackColor = colors.onSurface.copy(alpha = .13f))
    }
}

@Composable
internal fun CoverageNotice(hint: String, refreshing: Boolean, action: String, onRefresh: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        if (!refreshing) MeshOutlinedButton(onRefresh,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)) {
            Icon(ReMeshIcons.Refresh, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(action)
        }
    }
}
