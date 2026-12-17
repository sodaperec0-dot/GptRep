package ru.mesh.expressive.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ru.mesh.expressive.data.model.*
import ru.mesh.expressive.ui.components.*
import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.ui.theme.LocalUiCustomization
import ru.mesh.expressive.ui.viewmodel.MainTab
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel
import ru.mesh.expressive.util.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val savedTime = DateTimeFormatter.ofPattern("dd.MM HH:mm", Locale.forLanguageTag("ru"))

@Composable
internal fun TomorrowBrief(viewModel: MeshMainViewModel, acceptTarget: Boolean = false) {
    val schedule by viewModel.weekSchedule.collectAsState()
    val fallback by viewModel.scheduleTomorrow.collectAsState()
    val attendance by viewModel.attendance.collectAsState()
    val tasks by viewModel.homeworkList.collectAsState()
    val sync by viewModel.completion.collectAsState()
    val refreshing by viewModel.isRefreshing.collectAsState()
    val offline by viewModel.isOffline.collectAsState()
    val coverage by viewModel.homeworkCoverage.collectAsState()
    val reads by viewModel.scheduleReads.collectAsState()
    val today = currentDiaryDate()
    val next = remember(today, schedule) { nextLessonDate(today, schedule) }
    val revision by viewModel.studyNotesRevision.collectAsState()
    val session = viewModel.sessionManager
    val owner = session.vipHistoryScope
    val target by viewModel.preparationTarget.collectAsState()
    var pinned by rememberSaveable(owner) { mutableStateOf<String?>(null) }
    val date = preparationDate(next, pinned, target, acceptTarget)
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // The same screen can be embedded in diary tools. Only the active direct destination consumes a jump.
    LaunchedEffect(acceptTarget, target) {
        val jump = target ?: return@LaunchedEffect
        if (acceptTarget) {
            pinned = jump
            list.scrollToItem(0)
            viewModel.preparationTarget.compareAndSet(jump, null)
        }
    }
    val zone = ZoneId.systemDefault()
    val notes = remember(revision, owner, date, zone) { session.studyNotes.notesOn(date, zone) }
    val steps = remember(revision, owner, tasks) { session.homeworkSteps }
    val lessons = remember(date, schedule, fallback, attendance.days) {
        val day = date.toString()
        val rows = if (day in schedule) schedule.lessonsOn(date)
            else fallback.filter { it.date.substringBefore('T') == day }
        applyScheduleAttendance(rows, attendance.days.firstOrNull { it.rawDate == day })
            .sortedBy { it.lessonNumber }
    }
    val assignments = remember(date, tasks) { tasks.filter { it.forDay(date) } }
    val saved = remember(owner, date, schedule, tasks, reads, refreshing, coverage) {
        session.diaryCoverage("schedule", date.toString()) to session.diaryCoverage("homework", date.toString())
    }
    val demo = !session.isLoggedIn
    val covered = saved.first != null || (demo && date.toString() in schedule)
    val state = coverage.listState(today, assignments.isNotEmpty(), refreshing,
        demo && (covered || assignments.isNotEmpty()), listOf(date))
    PreparationContent(
        list, date, today, pinned == null && (!acceptTarget || target == null), offline, lessons,
        assignments, sync, steps, notes, covered, state, if (demo) null else saved,
        onPick = {
            pinned = it?.toString()
            scope.launch { list.scrollToItem(0) }
        },
        onSchedule = viewModel::openScheduleOn,
        onOpen = viewModel::openHomeworkDetails,
        onToggle = viewModel::toggleHomework,
        onLesson = { viewModel.openLessonDetails(it) },
        onNote = {
            viewModel.noteTarget.value = it.target.key
            viewModel.selectTab(MainTab.NOTES)
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PreparationContent(
    list: LazyListState, date: LocalDate, today: LocalDate, automatic: Boolean, offline: Boolean,
    lessons: List<LessonScheduleItem>, assignments: List<HomeworkItem>, sync: Map<String, HomeworkSync>,
    steps: Map<String, List<HomeworkStep>>, notes: List<PersonalStudyNote>, scheduleKnown: Boolean,
    state: HomeworkListState, saved: Pair<Long?, Long?>?,
    onPick: (LocalDate?) -> Unit, onSchedule: (LocalDate) -> Unit, onOpen: (HomeworkItem) -> Unit,
    onToggle: (HomeworkItem) -> Unit, onLesson: (LessonScheduleItem) -> Unit, onNote: (PersonalStudyNote) -> Unit
) {
    val options = LocalUiCustomization.current
    val colors = MaterialTheme.colorScheme
    val summary = when {
        lessons.isNotEmpty() -> {
            val actual = lessons.filterNot { it.isCanceled }
            when {
                actual.isEmpty() -> "Уроки отменены"
                else -> listOfNotNull(actual.size.lessonCountLabel(),
                    actual.lastLessonEnd()?.let { "${actual.first().startTime}–$it" }).joinToString(" · ")
            }
        }
        scheduleKnown -> "Занятий нет"
        else -> "Расписание ещё не загружено"
    }
    LazyColumn(state = list, modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy((options.spacing + 2).dp)) {
        item(key = "prepare") {
            StudyPanel {
                DiaryDateControl(date, weeks = false, move = { onPick(date.plusDays(it)) }, onPick = onPick)
                if (!automatic || date != today) {
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        if (date != today) MeshTextButton({ onPick(today) },
                            colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurface)) { Text("Сегодня") }
                        if (!automatic) MeshTextButton({ onPick(null) },
                            colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurface)) { Text("Автовыбор") }
                    }
                }
                if (offline) Text("Офлайн · сохранённые данные", style = MaterialTheme.typography.bodyMedium)
                if (assignments.isNotEmpty()) {
                    HomeworkProgress(assignments.count { it.isDone }, assignments.size, state == HomeworkListState.READY)
                }
                val message = when {
                    state == HomeworkListState.LOADING -> state.hint
                    assignments.isEmpty() && state == HomeworkListState.READY -> "Заданий к этому дню нет"
                    assignments.isEmpty() && saved?.second != null -> "В сохранённом списке заданий нет"
                    else -> state.hint
                }
                if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodyMedium)
                StudyLink(ReMeshIcons.CalendarMonth, "Открыть расписание", summary) { onSchedule(date) }
            }
        }
        if (assignments.isNotEmpty()) item(key = "tasks") { DiarySection("Задания к этому дню") }
        itemsIndexed(assignments, key = { i, hw -> "task_${date}_${i}_${hw.id}" }) { _, hw ->
            HomeworkCard(hw, today, sync[hw.id], steps[hw.id].orEmpty(), lines = 3, showDate = false,
                onClick = { onOpen(hw) }, onToggle = { onToggle(hw) })
        }
        if (notes.isNotEmpty()) item(key = "notes") { DiarySection("Личные заметки") }
        items(notes) { note ->
            DiaryResultCard(note.target.subject.ifBlank { note.kind.label }, note.text) { onNote(note) }
        }
        if (lessons.isNotEmpty()) item(key = "lessons") { DiarySection("Уроки") }
        itemsIndexed(lessons, key = { index, row -> "lesson_${date}_${index}_${row.id}" }) { _, lesson ->
            LessonCard(lesson, isCompact = true, preparation = true, onClick = { onLesson(lesson) })
        }
        if (saved != null) item(key = "cache") {
            fun stamp(millis: Long?) = millis?.takeIf { it > 0 }
                ?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(savedTime) } ?: "нет отметки"
            MeshCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Сохранено на устройстве", style = MaterialTheme.typography.titleSmall)
                    Text("Уроки · ${stamp(saved.first)}", style = MaterialTheme.typography.bodySmall)
                    Text("Задания · ${stamp(saved.second)}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
internal fun DiarySection(title: String) {
    Surface(modifier = Modifier.padding(top = 4.dp).semantics { heading() }, shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface) {
        Text(title, Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    }
}
