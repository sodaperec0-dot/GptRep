package ru.mesh.expressive.ui.components

import android.Manifest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import ru.mesh.expressive.data.model.saveDraftTarget
import ru.mesh.expressive.data.model.restoreDraftTarget
import ru.mesh.expressive.data.model.hasUnsavedChanges
import ru.mesh.expressive.service.lessonKey
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.data.model.PersonalNoteKind
import ru.mesh.expressive.data.model.PersonalNoteTarget
import ru.mesh.expressive.data.model.PersonalStudyNote
import ru.mesh.expressive.service.StudyReminderJob
import ru.mesh.expressive.ui.screens.DiaryResultCard
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel
import ru.mesh.expressive.util.MarksNotificationManager
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
private fun notesFor(viewModel: MeshMainViewModel): List<PersonalStudyNote> {
    val revision by viewModel.studyNotesRevision.collectAsState()
    val profile by viewModel.studentProfile.collectAsState()
    val session = viewModel.sessionManager
    return remember(revision, profile, session.isLoggedIn, session.studentId, session.profileId) { session.studyNotes }
}

@Composable
internal fun PersonalNoteAction(viewModel: MeshMainViewModel, target: PersonalNoteTarget) {
    if (target.key.isBlank()) return
    val existing = notesFor(viewModel).firstOrNull { it.target.key == target.key }
    var editing by rememberSaveable(target.key) { mutableStateOf(false) }
    MeshTextButton(onClick = { editing = true }) {
        Text(existing?.kind?.label ?: "Добавить личную отметку")
    }
    if (editing) PersonalNoteEditor(viewModel, target, existing) { editing = false }
}

private val draftTargetSaver = listSaver<PersonalNoteTarget?, String>(
    save = { it?.saveDraftTarget().orEmpty() }, restore = ::restoreDraftTarget
)

@Composable
internal fun PersonalNotesList(viewModel: MeshMainViewModel) {
    val notes = notesFor(viewModel)
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val requested by viewModel.noteTarget.collectAsState()
    androidx.compose.runtime.LaunchedEffect(requested) {
        requested?.let { editing = it; viewModel.noteTarget.value = null }
    }
    val selected = notes.firstOrNull { it.target.key == editing }
    var creating by rememberSaveable { mutableStateOf(false) }
    val week by viewModel.weekSchedule.collectAsState()
    val today by viewModel.scheduleToday.collectAsState()
    val tomorrow by viewModel.scheduleTomorrow.collectAsState()
    val context = LocalContext.current
    var date by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    val lessons = remember(week, today, tomorrow, date) {
        (week.values.flatten() + today + tomorrow).filter { !it.isCanceled && it.date.substringBefore('T') == date }
            .distinctBy { listOf(it.id, it.subject, it.startTime, it.lessonNumber) }.sortedBy { it.startTime }
    }
    LaunchedEffect(creating, date) { if (creating && viewModel.isLoggedIn) viewModel.loadScheduleForDates(date, date) }
    var chosen by rememberSaveable(date) { mutableStateOf<String?>(null) }
    val chosenLesson = chosen?.let { key -> lessons.singleOrNull { lessonKey("draft", it) == key } }
    var newTarget by rememberSaveable(stateSaver = draftTargetSaver) { mutableStateOf<PersonalNoteTarget?>(null) }
    var initialReminder by rememberSaveable { mutableStateOf<Long?>(null) }
    if (creating) AlertDialog(onDismissRequest = { creating = false }, title = { Text("Новая заметка") }, text = {
        Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
            MeshTextButton(onClick = {
                val d = LocalDate.parse(date)
                android.app.DatePickerDialog(context, { _, y, m, day -> date = LocalDate.of(y,m+1,day).toString() }, d.year,d.monthValue-1,d.dayOfMonth).show()
            }) { Text("Дата: $date") }
            FilterChip(selected = chosen == null, onClick = { chosen = null }, label = { Text("Без урока") })
            if (chosen != null && chosenLesson == null) Text("Проверьте выбранный урок или выберите «Без урока».")
            lessons.forEach { lesson -> FilterChip(selected = chosenLesson == lesson, onClick = { chosen = lessonKey("draft", lesson) }, label = { Text("${lesson.startTime} · ${lesson.subject}") }) }
            if (lessons.isEmpty()) Text("На выбранную дату нет загруженных уроков. Можно создать обычную заметку.")
        }
    }, confirmButton = { MeshTextButton(enabled = chosen == null || chosenLesson != null, onClick = {
        val lesson = chosenLesson
        newTarget = PersonalNoteTarget("manual:${java.util.UUID.randomUUID()}", lesson?.subject ?: "Заметка · $date", lesson?.subjectId ?: 0L, date, lesson?.id, lesson?.startTime)
        val time = lesson?.let { ru.mesh.expressive.util.parseLessonTime(it.startTime) } ?: java.time.LocalTime.of(8,0)
        initialReminder = LocalDate.parse(date).atTime(time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli().takeIf { it > System.currentTimeMillis() }
        creating = false
    }) { Text("Продолжить") } }, dismissButton = { MeshTextButton(onClick = { creating = false }) { Text("Отмена") } })
    newTarget?.let { target -> PersonalNoteEditor(viewModel, target, null, initialReminder = initialReminder) { newTarget = null } }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item { MeshButton(onClick = { chosen = null; creating = true }, modifier = Modifier.fillMaxWidth()) { Text("Новая заметка") } }
        if (notes.isEmpty()) {
            item { Text("Создайте заметку или добавьте личную отметку к оценке или заданию.") }
        }
        items(notes, key = { it.target.key }) { note ->
            val details = listOfNotNull(note.target.lessonDate, note.target.lessonStart, note.text.takeIf(String::isNotBlank), note.remindAt?.let {
                "Напоминание ${formatReminder(it)}"
            }).joinToString(" · ")
            DiaryResultCard("${note.target.subject} · ${note.kind.label}", details) { editing = note.target.key }
        }
    }
    if (selected != null) PersonalNoteEditor(viewModel, selected.target, selected) { editing = null }
}

@Composable
internal fun PersonalNoteEditor(
    viewModel: MeshMainViewModel,
    target: PersonalNoteTarget,
    existing: PersonalStudyNote?,
    initialReminder: Long? = null,
    close: () -> Unit
) {
    val session = viewModel.sessionManager
    val noteScope = remember(target.key) { session.vipHistoryScope }
    val context = LocalContext.current
    val schedule by viewModel.weekSchedule.collectAsState()
    val today by viewModel.scheduleToday.collectAsState()
    val tomorrow by viewModel.scheduleTomorrow.collectAsState()
    val zone = ZoneId.systemDefault()
    var kind by rememberSaveable(target.key) { mutableStateOf(existing?.kind ?: if (target.key.startsWith("manual:")) PersonalNoteKind.REMINDER else PersonalNoteKind.RETAKE) }
    var text by rememberSaveable(target.key) { mutableStateOf(existing?.text.orEmpty()) }
    var remindAt by rememberSaveable(target.key) { mutableStateOf(existing?.remindAt ?: initialReminder) }
    var followNextLesson by rememberSaveable(target.key) { mutableStateOf(existing?.followNextLesson == true) }
    val nextLesson = remember(schedule, today, tomorrow, target) {
        ru.mesh.expressive.util.nextStudyReminder(target, schedule.values.flatten() + today + tomorrow, zone = zone)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) StudyReminderJob.schedule(context, session)
        close()
    }
    val scope = rememberCoroutineScope()
    var saving by remember(target.key) { mutableStateOf(false) }
    var failed by remember(target.key) { mutableStateOf(false) }
    var confirmingDelete by rememberSaveable(target.key) { mutableStateOf(false) }
    var confirmingDiscard by rememberSaveable(target.key) { mutableStateOf(false) }
    fun requestClose() {
        if (saving) return
        if (existing.hasUnsavedChanges(target.key.startsWith("manual:"), initialReminder,
            kind, text, remindAt, followNextLesson)) confirmingDiscard = true else close()
    }
    fun update(note: PersonalStudyNote?) {
        if (saving) return
        saving = true
        failed = false
        scope.launch {
            val saved = withContext(Dispatchers.IO) { session.editNote(noteScope, existing, note) }
            saving = false
            if (!saved) {
                failed = true
                return@launch
            }
            viewModel.studyNotesRevision.value++
            StudyReminderJob.schedule(context, session)
            if (note?.remindAt != null && !MarksNotificationManager.hasNotificationPermission(context) &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                close()
            }
        }
    }

    AlertDialog(
        onDismissRequest = ::requestClose,
        title = { Text(target.subject) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (failed) Text("Сохранить не удалось. Запись изменилась или хранилище недоступно. Текст остался в редакторе.",
                    color = MaterialTheme.colorScheme.error)
                if (session.temporaryStorage) {
                    Text("Защищённое хранилище недоступно. Заметка останется только до завершения приложения.",
                        color = MaterialTheme.colorScheme.error)
                }
                PersonalNoteKind.entries.forEach { option ->
                    FilterChip(selected = kind == option, onClick = { kind = option }, label = { Text(option.label) })
                }
                OutlinedTextField(text, { text = it.take(500) }, enabled = !saving, label = { Text("Личная заметка") }, maxLines = 3)
                Text(remindAt?.let { "Напоминание ${formatReminder(it)}" } ?: "Без напоминания")
                if (nextLesson != null) {
                    MeshTextButton(onClick = { remindAt = nextLesson; followNextLesson = true }) { Text("За 15 минут до урока") }
                }
                MeshTextButton(onClick = {
                    followNextLesson = false
                    remindAt = LocalDate.now().plusDays(1).atTime(8, 0).atZone(zone).toInstant().toEpochMilli()
                }) { Text("Завтра в 08:00") }
                MeshTextButton(onClick = {
                    val initial = remindAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime() } ?: java.time.LocalDateTime.now().plusMinutes(1)
                    android.app.DatePickerDialog(context, { _, y, m, d ->
                        val day = LocalDate.of(y, m + 1, d)
                        android.app.TimePickerDialog(context, { _, hour, minute ->
                            remindAt = day.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
                            followNextLesson = false
                        }, initial.hour, initial.minute, true).show()
                    }, initial.year, initial.monthValue - 1, initial.dayOfMonth).show()
                }) { Text("Выбрать дату и время") }
                if (remindAt?.let { it <= System.currentTimeMillis() } == true && remindAt != existing?.remindAt) Text("Выберите будущее время", color = MaterialTheme.colorScheme.error)
                if (remindAt != null || followNextLesson) MeshTextButton(onClick = { remindAt = null; followNextLesson = false }) { Text("Отключить напоминание") }
            }
        },
        confirmButton = {
            MeshTextButton(enabled = !saving && (text.isNotBlank() || !target.key.startsWith("manual:")) && (remindAt == null || remindAt == existing?.remindAt || remindAt!! > System.currentTimeMillis()), onClick = {
                update(PersonalStudyNote(target, kind, text.trim(), remindAt, followNextLesson = followNextLesson))
            }) { Text(if (saving) "Сохраняем…" else "Сохранить") }
        },
        dismissButton = {
            if (existing != null) MeshTextButton(enabled = !saving, onClick = { confirmingDelete = true }) { Text("Удалить") }
            else MeshTextButton(enabled = !saving, onClick = ::requestClose) { Text("Отмена") }
        }
    )
    if (confirmingDelete || confirmingDiscard) {
        fun keepEditing() { confirmingDelete = false; confirmingDiscard = false }
        AlertDialog(
            onDismissRequest = ::keepEditing,
            title = { Text(if (confirmingDelete) "Удалить заметку?" else "Закрыть без сохранения?") },
            text = { Text(if (confirmingDelete) "Заметка и связанное напоминание будут удалены."
                else "Несохранённые изменения будут потеряны.") },
            confirmButton = {
                MeshTextButton(onClick = {
                    if (confirmingDelete) {
                        keepEditing()
                        update(null)
                    } else close()
                }) { Text(if (confirmingDelete) "Удалить" else "Закрыть") }
            },
            dismissButton = { MeshTextButton(onClick = ::keepEditing) { Text("Продолжить правку") } }
        )
    }
}

private fun formatReminder(time: Long): String =
    Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd.MM · HH:mm"))
