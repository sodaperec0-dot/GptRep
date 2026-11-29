package ru.mesh.expressive.ui.components

import android.Manifest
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

@Composable
internal fun PersonalNotesList(viewModel: MeshMainViewModel) {
    val notes = notesFor(viewModel)
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = notes.firstOrNull { it.target.key == editing }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 116.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (notes.isEmpty()) {
            item { Text("Откройте оценку или задание, чтобы добавить личную отметку.") }
        }
        items(notes, key = { it.target.key }) { note ->
            val details = listOfNotNull(note.text.takeIf(String::isNotBlank), note.remindAt?.let {
                "Напоминание ${formatReminder(it)}"
            }).joinToString(" · ")
            DiaryResultCard("${note.target.subject} · ${note.kind.label}", details) { editing = note.target.key }
        }
    }
    if (selected != null) PersonalNoteEditor(viewModel, selected.target, selected) { editing = null }
}

@Composable
private fun PersonalNoteEditor(
    viewModel: MeshMainViewModel,
    target: PersonalNoteTarget,
    existing: PersonalStudyNote?,
    close: () -> Unit
) {
    val session = viewModel.sessionManager
    val context = LocalContext.current
    val schedule by viewModel.weekSchedule.collectAsState()
    val today by viewModel.scheduleToday.collectAsState()
    val tomorrow by viewModel.scheduleTomorrow.collectAsState()
    val zone = ZoneId.systemDefault()
    var kind by rememberSaveable(target.key) { mutableStateOf(existing?.kind ?: PersonalNoteKind.RETAKE) }
    var text by rememberSaveable(target.key) { mutableStateOf(existing?.text.orEmpty()) }
    var remindAt by rememberSaveable(target.key) { mutableStateOf(existing?.remindAt) }
    var followNextLesson by rememberSaveable(target.key) { mutableStateOf(existing?.followNextLesson == true) }
    val nextLesson = remember(schedule, today, tomorrow, target) {
        ru.mesh.expressive.util.nextStudyReminder(target, schedule.values.flatten() + today + tomorrow, zone = zone)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) StudyReminderJob.schedule(context, session)
        close()
    }
    fun update(note: PersonalStudyNote?) {
        // Read the current list so a completed notification cannot be overwritten by a stale screen.
        val latest = session.studyNotes
        session.studyNotes = latest.filterNot { it.target.key == target.key } + listOfNotNull(note)
        viewModel.studyNotesRevision.value++
        StudyReminderJob.schedule(context, session)
        if (note?.remindAt != null && !MarksNotificationManager.hasNotificationPermission(context) &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            close()
        }
    }

    AlertDialog(
        onDismissRequest = close,
        title = { Text(target.subject) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PersonalNoteKind.entries.forEach { option ->
                    FilterChip(selected = kind == option, onClick = { kind = option }, label = { Text(option.label) })
                }
                OutlinedTextField(text, { text = it.take(500) }, label = { Text("Личная заметка") }, maxLines = 3)
                Text(remindAt?.let { "Напоминание ${formatReminder(it)}" } ?: "Без напоминания")
                if (nextLesson != null) {
                    MeshTextButton(onClick = { remindAt = nextLesson; followNextLesson = true }) { Text("За 15 минут до урока") }
                }
                MeshTextButton(onClick = {
                    followNextLesson = false
                    remindAt = LocalDate.now().plusDays(1).atTime(8, 0).atZone(zone).toInstant().toEpochMilli()
                }) { Text("Завтра в 08:00") }
                MeshTextButton(onClick = {
                    val initial = java.time.LocalDateTime.now().plusMinutes(1)
                    android.app.TimePickerDialog(context, { _, hour, minute ->
                        val now = java.time.LocalDateTime.now()
                        val candidate = now.toLocalDate().atTime(hour, minute)
                        val chosen = if (candidate.isAfter(now)) candidate else candidate.plusDays(1)
                        remindAt = chosen.atZone(zone).toInstant().toEpochMilli()
                        followNextLesson = false
                    }, initial.hour, initial.minute, true).show()
                }) { Text("Выбрать время") }
                if (remindAt != null || followNextLesson) MeshTextButton(onClick = { remindAt = null; followNextLesson = false }) { Text("Отключить напоминание") }
            }
        },
        confirmButton = {
            MeshTextButton(onClick = {
                val latest = session.studyNotes.firstOrNull { it.target.key == target.key }
                update(PersonalStudyNote(target, kind, text.trim(), remindAt,
                    notified = latest?.remindAt == remindAt && latest?.notified == true,
                    followNextLesson = followNextLesson))
            }) { Text("Сохранить") }
        },
        dismissButton = {
            if (existing != null) MeshTextButton(onClick = { update(null) }) { Text("Удалить") }
            else MeshTextButton(onClick = close) { Text("Отмена") }
        }
    )
}

private fun formatReminder(time: Long): String =
    Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd.MM · HH:mm"))
