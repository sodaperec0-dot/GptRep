package ru.mesh.expressive.ui.screens

import ru.mesh.expressive.ui.components.MeshScrollableTabs

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.ui.components.MeshCard
import ru.mesh.expressive.ui.components.PersonalNotesList
import ru.mesh.expressive.ui.components.MeshTextButton
import ru.mesh.expressive.ui.components.meshCardShape
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel
import ru.mesh.expressive.util.diarySearchMatches
import ru.mesh.expressive.util.homeworkDueDay
import ru.mesh.expressive.util.homeworkDeadline
import ru.mesh.expressive.util.roomLabel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class DiaryKind(val label: String) {
    LESSON("Уроки"), HOMEWORK("Задания"), MARK("Оценки"), FILE("Файлы"), NOTES("Заметки"), SETTINGS("Настройки"), CLUB("Кружки"), NAVIGATION("Разделы")
}

private data class DiaryHit(
    val kind: DiaryKind,
    val title: String,
    val subject: String,
    val date: String,
    val description: String,
    val open: () -> Unit
)

private val diaryDateFormat = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.forLanguageTag("ru"))
private val cacheDateFormat = DateTimeFormatter.ofPattern("dd.MM HH:mm", Locale.forLanguageTag("ru"))

@Composable
internal fun DiaryToolsScreen(viewModel: MeshMainViewModel) {
    val page by viewModel.diaryToolPage.collectAsState()
    val pages = listOf("Поиск", "Завтра", "Отметки", "Разборы")
    val pageState = rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize()) {
        MeshScrollableTabs(page, Modifier.padding(horizontal = 12.dp)) {
            pages.forEachIndexed { index, label ->
                Tab(selected = page == index, onClick = { viewModel.diaryToolPage.value = index }, text = { Text(label) })
            }
        }
        pageState.SaveableStateProvider(page) { when (page) {
            0 -> DiarySearch(viewModel)
            1 -> TomorrowBrief(viewModel)
            2 -> PersonalNotesList(viewModel)
            3 -> StudyReviewScreen(viewModel)
        } }
    }
}

@Composable
internal fun DiarySearch(viewModel: MeshMainViewModel) {
    val focus = LocalFocusManager.current
    val context = LocalContext.current
    val schedule by viewModel.weekSchedule.collectAsState()
    val today by viewModel.scheduleToday.collectAsState()
    val tomorrow by viewModel.scheduleTomorrow.collectAsState()
    val homework by viewModel.homeworkList.collectAsState()
    val subjects by viewModel.subjectSummaries.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf<DiaryKind?>(null) }
    var filters by rememberSaveable { mutableStateOf(false) }
    var subjectFilter by rememberSaveable { mutableStateOf("") }
    var dateFilter by rememberSaveable { mutableStateOf("") }
    var untilFilter by rememberSaveable { mutableStateOf("") }
    val revision by viewModel.studyNotesRevision.collectAsState()
    val profile by viewModel.studentProfile.collectAsState()
    val notes = remember(revision, profile.id) { viewModel.sessionManager.studyNotes }

    val index = remember(profile.id, schedule, today, tomorrow, subjects, homework, context, notes) {
        buildList {
            val nav = listOf(
                Triple(ru.mesh.expressive.ui.viewmodel.MainTab.DASHBOARD, "Главная", "Карточки, виджеты, ближайший урок"),
                Triple(ru.mesh.expressive.ui.viewmodel.MainTab.SCHEDULE, "Расписание", "Календарь, уроки, пары, преподаватели"),
                Triple(ru.mesh.expressive.ui.viewmodel.MainTab.HOMEWORK, "Домашние задания", "ДЗ, ЦДЗ, сроки и выполнение"),
                Triple(ru.mesh.expressive.ui.viewmodel.MainTab.MARKS, "Оценки", "Успеваемость, средний балл, периоды"),
                Triple(ru.mesh.expressive.ui.viewmodel.MainTab.SETTINGS, "Настройки", "UI Studio, оформление, обои, темы, Liquid Glass, Motion Studio, подписки"),
                Triple(ru.mesh.expressive.ui.viewmodel.MainTab.MEALS, "Питание", "Москвёнок, баланс"),
                Triple(ru.mesh.expressive.ui.viewmodel.MainTab.ATTENDANCE, "Посещаемость", "Пропуски и отсутствия"),
                Triple(ru.mesh.expressive.ui.viewmodel.MainTab.CLASSMATES, "Мой класс", "Одноклассники"),
                Triple(ru.mesh.expressive.ui.viewmodel.MainTab.RATING, "Рейтинг", "Успеваемость и рейтинг"),
                Triple(ru.mesh.expressive.ui.viewmodel.MainTab.GIFTS, "Подарки", "Звёзды и достижения"),
                Triple(ru.mesh.expressive.ui.viewmodel.MainTab.PORTFOLIO, "Портфолио", "Достижения и экзамены"),
                Triple(ru.mesh.expressive.ui.viewmodel.MainTab.NOTES, "Заметки", "Напоминания личные отметки"),
                Triple(ru.mesh.expressive.ui.viewmodel.MainTab.TOMORROW, "Подготовка", "Завтра Следующий учебный день"),
                Triple(ru.mesh.expressive.ui.viewmodel.MainTab.EXAMS, "Экзамены", "ОГЭ ЕГЭ")
            )
            nav.forEach { (tab,title,keywords) -> add(DiaryHit(DiaryKind.NAVIGATION,title,"","",keywords,{viewModel.selectTab(tab)})) }
            studySettings(viewModel).forEach { option ->
                add(DiaryHit(DiaryKind.SETTINGS,option.title,"","",option.words,{
                    viewModel.settingTarget.value = option.title
                    viewModel.selectTab(ru.mesh.expressive.ui.viewmodel.MainTab.SETTINGS)
                }))
            }
            StudioSection.entries.forEach { section ->
                val extra = when(section) {
                    StudioSection.Motion -> "Radial Actions Reactive Glass Aurora Island снегопад Particle Studio метель"
                    StudioSection.Background -> "обои космос Space Flow фотография видео"
                    StudioSection.Glass -> "стекло прозрачность размытие"
                    else -> ""
                }
                add(DiaryHit(DiaryKind.SETTINGS,section.title,"","", "${section.detail} $extra",{viewModel.searchStudioSection.value = section}))
            }
            listOf("Безопасность" to "Восстановление ReMesh ID", "Подписки" to "PRO ULTRA AI").forEach { (title,words) ->
                add(DiaryHit(DiaryKind.SETTINGS,title,"","",words,{viewModel.settingTarget.value = title; viewModel.selectTab(ru.mesh.expressive.ui.viewmodel.MainTab.SETTINGS)}))
            }
            notes.forEach { note ->
                val day = note.target.lessonDate ?: note.remindAt?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate().toString() }.orEmpty()
                add(DiaryHit(DiaryKind.NOTES,note.target.subject,note.target.subject,day,note.text,{viewModel.noteTarget.value = note.target.key; viewModel.selectTab(ru.mesh.expressive.ui.viewmodel.MainTab.NOTES)}))
            }
            val lessons = (schedule.values.flatten() + today + tomorrow)
                .distinctBy { listOf(it.id, it.date, it.lessonNumber, it.subject) }
            lessons.forEach { lesson ->
                val date = lesson.date.substringBefore('T')
                val open = { viewModel.openLessonDetails(lesson) }
                val description = listOfNotNull(lesson.topic, lesson.homework, lesson.lessonFormName,
                    "Контрольная работа".takeIf { lesson.isControlWork }, lesson.room, lesson.teacherName, lesson.teacherSpecialty)
                    .filter(String::isNotBlank).joinToString(" · ")
                add(DiaryHit(if (lesson.isExtraActivity) DiaryKind.CLUB else DiaryKind.LESSON, lesson.subject, lesson.subject, date, description, open))
                lesson.fileMaterials.forEach { file ->
                    val url = file.url
                    add(DiaryHit(DiaryKind.FILE, file.title, lesson.subject, date, file.typeName,
                        if (url.isNullOrBlank()) open else ({ viewModel.openAttachment(context, url, file.title) })))
                }
            }
            homework.forEach { item ->
                val date = homeworkDueDay(item)?.toString().orEmpty()
                val open = { viewModel.openHomeworkDetails(item) }
                add(DiaryHit(DiaryKind.HOMEWORK, item.subject, item.subject, date, item.description, open))
                (item.attachments.map { it.name to it.url } + item.teacherFiles.map { it.title to it.url })
                    .filter { it.first.isNotBlank() }.distinct().forEach { (name, url) ->
                        add(DiaryHit(DiaryKind.FILE, name, item.subject, date, item.description,
                            if (url.isNullOrBlank()) open else ({ viewModel.openAttachment(context, url, name) })))
                    }
            }
            subjects.flatMap { it.marks }.forEach { mark ->
                val description = listOfNotNull(mark.topic, mark.controlFormName, mark.comment)
                    .filter(String::isNotBlank).joinToString(" · ")
                add(DiaryHit(DiaryKind.MARK, "${mark.subject} · ${mark.rawValue}", mark.subject,
                    mark.date.substringBefore('T'), description, { viewModel.openMarkDetails(mark) }))
            }
        }.sortedByDescending { it.date }
    }
    val results = remember(index, query, kind, subjectFilter, dateFilter, untilFilter) {
        index.filter { hit ->
            (kind == null || hit.kind == kind) &&
                (query.isBlank() || diarySearchMatches(query, "${hit.title} ${hit.subject} ${hit.description} ${hit.date}")) &&
                (subjectFilter.isBlank() || diarySearchMatches(subjectFilter, hit.subject)) &&
                ru.mesh.expressive.shared.matchesDiaryDate(hit.date, dateFilter, untilFilter)
        }.sortedBy { if (it.kind == DiaryKind.NAVIGATION) 0 else 1 }
    }
    val active = query.isNotBlank() || kind != null || subjectFilter.isNotBlank() || dateFilter.isNotBlank() || untilFilter.isNotBlank()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(),
                label = { Text("Aurora Search") }, placeholder = { Text("Раздел, предмет, тема или файл") },
                singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }))
        }
        item {
            val currentKind = kind
            MeshTextButton(onClick = { filters = !filters }) {
                val suffix = currentKind?.let { " · ${it.label}" }.orEmpty()
                Text(if (filters) "Скрыть фильтры$suffix" else "Фильтры$suffix")
            }
        }
        if (filters) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        MeshTextButton(onClick = { menu = true }) { Text(kind?.label ?: "Все типы") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            (listOf(null) + DiaryKind.entries).forEach { option ->
                                DropdownMenuItem(text = { Text(option?.label ?: "Все типы") }, onClick = {
                                    kind = option
                                    menu = false
                                })
                            }
                        }
                    }
                    OutlinedTextField(subjectFilter, { subjectFilter = it }, Modifier.fillMaxWidth(),
                        label = { Text("Предмет") }, singleLine = true)
                    OutlinedTextField(dateFilter, { dateFilter = it }, Modifier.fillMaxWidth(),
                        label = { Text("С даты, ГГГГ-ММ-ДД или ГГГГ-ММ") }, singleLine = true)
                    OutlinedTextField(untilFilter, { untilFilter = it }, Modifier.fillMaxWidth(), label = { Text("По дату (включительно)") }, singleLine = true)
                    MeshTextButton(onClick = { kind = null; subjectFilter = ""; dateFilter = ""; untilFilter = "" }) { Text("Сбросить фильтры") }
                }
            }
        }
        if (!active || results.isEmpty()) {
            item {
                Text(if (active) "В загруженных данных ничего не найдено"
                    else "Поиск по разделам ReMesh и уже загруженным данным дневника.", style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            item { Text("Найдено: ${results.size}", style = MaterialTheme.typography.labelLarge) }
            items(results) { hit ->
                DiaryResultCard(hit.title,
                    listOf(hit.kind.label, hit.subject.takeIf { hit.kind == DiaryKind.FILE }.orEmpty(), hit.date, hit.description)
                        .filter(String::isNotBlank).joinToString(" · "), query) {
                    focus.clearFocus()
                    hit.open()
                }
            }
        }
    }
}

@Composable
internal fun TomorrowBrief(viewModel: MeshMainViewModel) {
    val schedule by viewModel.weekSchedule.collectAsState()
    val tomorrowLessons by viewModel.scheduleTomorrow.collectAsState()
    val homework by viewModel.homeworkList.collectAsState()
    val isOffline by viewModel.isOffline.collectAsState()
    val coverage by viewModel.homeworkCoverage.collectAsState()
    val next = ru.mesh.expressive.util.nextLessonDate(ru.mesh.expressive.ui.components.currentDiaryDate(), schedule)
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val date = picked?.let { LocalDate.parse(it) } ?: next
    val revision by viewModel.studyNotesRevision.collectAsState()
    val notes = remember(revision, date, viewModel.sessionManager.vipHistoryScope) {
        viewModel.sessionManager.studyNotes.filter { it.target.lessonDate == date.toString() }
    }
    val day = date.toString()
    val lessons = (schedule[day] ?: tomorrowLessons.filter { it.date.substringBefore('T') == day })
        .sortedBy { it.lessonNumber }
    val steps = remember(revision, viewModel.sessionManager.vipHistoryScope, homework) { viewModel.sessionManager.homeworkSteps }
    val assignments = homework.filter { homeworkDueDay(it) == date || homeworkDeadline(it) == date }
    val session = viewModel.sessionManager
    val zone = ZoneId.systemDefault()
    val scheduleSaved = session.diaryCoverage("schedule", day)
    val homeworkSaved = session.diaryCoverage("homework", day)
    fun timestamp(value: Long?) = if (value != null && value > 0) {
        Instant.ofEpochMilli(value).atZone(zone).format(cacheDateFormat)
    } else "нет отметки"
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Text("Подготовка", style = MaterialTheme.typography.headlineMedium)
            Row {
                TextButton({ picked = date.minusDays(1).toString() }) { Text("‹ День") }
                TextButton({ picked = null }) { Text("Ближайший урок") }
                TextButton({ picked = date.plusDays(1).toString() }) { Text("День ›") }
            }
            Text(date.format(diaryDateFormat).replaceFirstChar { it.titlecase() },
                style = MaterialTheme.typography.headlineSmall)
            Text(if (isOffline) "Офлайн · сохранённые данные" else "Сохранённые данные",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (session.isLoggedIn) {
                Text("На эту дату · уроки: ${timestamp(scheduleSaved)} · задания: ${timestamp(homeworkSaved)}",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            Text("Уроки", style = MaterialTheme.typography.titleMedium)
            if (lessons.isEmpty()) Text(if (scheduleSaved != null || (!session.isLoggedIn && schedule.containsKey(day))) "Занятий нет"
                else "Расписание на эту дату ещё не загружено")
        }
        items(notes) { note ->
            DiaryResultCard(note.target.subject, note.text) {
                viewModel.noteTarget.value = note.target.key
                viewModel.selectTab(ru.mesh.expressive.ui.viewmodel.MainTab.NOTES)
            }
        }
        items(lessons) { lesson ->
            val subtitle = listOfNotNull(lesson.startTime.takeIf(String::isNotBlank),
                lesson.roomLabel().takeIf(String::isNotBlank),
                "Отменён".takeIf { lesson.isCanceled }, lesson.teacherName.takeIf(String::isNotBlank)
            ).joinToString(" · ")
            DiaryResultCard("${lesson.lessonNumber}. ${lesson.subject}", subtitle) { viewModel.openLessonDetails(lesson) }
        }
        item {
            Text("Задания к этому дню", style = MaterialTheme.typography.titleMedium)
            if (assignments.isEmpty()) Text(when {
                coverage.covers(date) -> "Заданий нет"
                homeworkSaved != null -> "В сохранённом списке заданий нет"
                else -> "Задания на эту дату ещё не загружены"
            })
        }
        items(assignments) { item ->
            val description = listOfNotNull(
                if (item.isDone) "Выполнено" else null,
                steps[item.id]?.takeIf { it.isNotEmpty() }?.let { list -> "Шаги ${list.count { it.done }}/${list.size}" },
                if (homeworkDeadline(item) == date) "Срок сдачи" else "К уроку",
                item.description
            ).joinToString(" · ")
            DiaryResultCard(item.subject, description) { viewModel.openHomeworkDetails(item) }
        }
    }
}

@Composable
internal fun DiaryResultCard(title: String, subtitle: String, query: String = "", onClick: () -> Unit) {
    val shape = meshCardShape()
    Surface(onClick = onClick, shape = shape, color = androidx.compose.ui.graphics.Color.Transparent) {
        MeshCard(modifier = Modifier.fillMaxWidth(), shape = shape) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(highlightDiaryText(title, query), style = MaterialTheme.typography.titleMedium)
                if (subtitle.isNotBlank()) Text(highlightDiaryText(subtitle, query), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun highlightDiaryText(value: String, query: String): androidx.compose.ui.text.AnnotatedString {
    val colors = MaterialTheme.colorScheme
    val terms = Regex("[\\p{L}\\p{N}]+").findAll(query).map { it.value }.filter { it.length > 1 }.distinct().toList()
    if (terms.isEmpty()) return androidx.compose.ui.text.AnnotatedString(value)
    val pattern = Regex(terms.sortedByDescending(String::length).joinToString("|") { Regex.escape(it) }, RegexOption.IGNORE_CASE)
    return buildAnnotatedString {
        var end = 0
        pattern.findAll(value).forEach { match ->
            append(value.substring(end, match.range.first))
            withStyle(SpanStyle(background = colors.primaryContainer, color = colors.onPrimaryContainer)) { append(match.value) }
            end = match.range.last + 1
        }
        append(value.substring(end))
    }
}
