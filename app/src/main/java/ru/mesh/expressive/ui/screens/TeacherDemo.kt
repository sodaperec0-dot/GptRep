package ru.mesh.expressive.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import ru.mesh.expressive.ui.components.MeshCard
import ru.mesh.expressive.ui.components.reMeshMotionEnabled
import ru.mesh.expressive.ui.components.reMeshTween
import ru.mesh.expressive.ui.icons.ReMeshIcons

private data class TeachingLesson(val group: String, val time: String, val subject: String, val room: String)
private val teachingDay = listOf(
    TeachingLesson("8 «Б»", "09:45", "Математика", "305"),
    TeachingLesson("9 «А»", "10:45", "Алгебра", "305"),
    TeachingLesson("8 «В»", "11:40", "Геометрия", "305")
)
private val lessonDays = listOf("Пн", "Вт", "Ср", "Чт", "Пт")
private val lessonWeek = listOf(
    listOf(teachingDay[0], teachingDay[2]), listOf(teachingDay[1]), teachingDay,
    listOf(teachingDay[2], teachingDay[1]), listOf(teachingDay[0])
)
private val journalRows = listOf(
    listOf("5", "4", "—", "5", "4"), listOf("4", "—", "5", "4", "5"), listOf("—", "5", "4", "Н", "5"),
    listOf("3", "4", "4", "—", "5"), listOf("4", "5", "5", "4", "—"), listOf("5", "5", "—", "4", "4")
)
private val teacherTemplates = listOf(
    "План урока" to "Тема\nЦель\nВводная часть\nОбъяснение\nПрактика\nПроверка понимания",
    "Контрольная работа" to "Тема\nПроверяемые навыки\nВариант 1\nВариант 2\nКритерии оценивания",
    "Карточки для практики" to "Тема\nБазовое задание\nЗадание повышенной сложности\nПодсказки\nОтветы",
    "Тест" to "Тема\nКласс\nВопросы с вариантами ответа\nОтветы и краткие пояснения"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TeacherDemo(openAssistant: ((String) -> Unit)? = null, dismiss: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var group by rememberSaveable { mutableStateOf(teachingDay.first().group) }
    var selectedDay by rememberSaveable { mutableIntStateOf(2) }
    var week by rememberSaveable { mutableStateOf(false) }
    val demoStart by rememberSaveable { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
    var template by rememberSaveable { mutableIntStateOf(-1) }
    var selectedLesson by remember { mutableStateOf<TeachingLesson?>(null) }
    val clipboard = LocalClipboardManager.current
    val colors = MaterialTheme.colorScheme
    val tabs = listOf("Главная", "Уроки", "Журнал", "Классы", "ИИ")
    val icons = listOf(ReMeshIcons.Home, ReMeshIcons.CalendarMonth, ReMeshIcons.MenuBook, ReMeshIcons.Groups, ReMeshIcons.School)
    fun openJournal(name: String) { group = name; tab = 2 }

    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = colors.surface) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                TopAppBar(
                    title = { Text("ReMesh Teacher", fontWeight = FontWeight.Bold) },
                    navigationIcon = { IconButton(onClick = dismiss) { Icon(ReMeshIcons.ArrowBack, "Назад") } },
                    actions = { Text("Демо", Modifier.padding(end = 16.dp), style = MaterialTheme.typography.labelMedium) },
                    windowInsets = WindowInsets(0, 0, 0, 0)
                )
                key(tab) {
                    LazyColumn(
                        Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        when (tab) {
                            0 -> {
                                item {
                                    Text("Учебный день", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                                    Text("Среда · 3 урока · демонстрационный сценарий", color = colors.onSurfaceVariant)
                                }
                                item { TeacherCountdown(teachingDay.first(), demoStart) }
                                item {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            TeacherMetric("12", "Работ на проверку", ReMeshIcons.AssignmentTurnedIn, Modifier.weight(1f)) { tab = 2 }
                                            TeacherMetric("2", "Урока без отметок", ReMeshIcons.MenuBook, Modifier.weight(1f)) { tab = 2 }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            TeacherMetric("3", "Мои классы", ReMeshIcons.Groups, Modifier.weight(1f)) { tab = 3 }
                                            TeacherMetric("45 мин", "Свободное окно", ReMeshIcons.AccessTime, Modifier.weight(1f)) { tab = 1 }
                                        }
                                    }
                                }
                                item { Text("Далее по расписанию", style = MaterialTheme.typography.titleLarge) }
                                items(teachingDay.drop(1)) { lesson -> TeacherLessonRow(lesson) { selectedLesson = lesson } }
                                item {
                                    TeacherLessonRow(TeachingLesson("", "12:35", "Свободное окно", ""), "45 минут") { tab = 1 }
                                }
                                item {
                                    Surface(onClick = { tab = 4 }, shape = MaterialTheme.shapes.large,
                                        color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer) {
                                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                            Icon(ReMeshIcons.School, null)
                                            Column(Modifier.weight(1f)) {
                                                Text("Подготовка к уроку", fontWeight = FontWeight.Bold)
                                                Text("Шаблоны для работы с ReMesh AI", style = MaterialTheme.typography.bodySmall)
                                            }
                                            Icon(ReMeshIcons.ChevronRight, null)
                                        }
                                    }
                                }
                            }
                            1 -> {
                                item {
                                    Text("Расписание", style = MaterialTheme.typography.headlineSmall)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilterChip(!week, { week = false }, label = { Text("День") })
                                        FilterChip(week, { week = true }, label = { Text("Неделя") })
                                    }
                                }
                                if (week) item { TeacherWeek { selectedLesson = it } }
                                else {
                                    item {
                                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            lessonDays.forEachIndexed { index, day ->
                                                FilterChip(selectedDay == index, { selectedDay = index }, label = { Text(day) })
                                            }
                                        }
                                    }
                                    items(lessonWeek[selectedDay]) { lesson -> TeacherLessonRow(lesson) { selectedLesson = lesson } }
                                    if (selectedDay == 2) item {
                                        TeacherLessonRow(TeachingLesson("", "12:35", "Свободное окно", ""), "45 минут") { week = true }
                                    }
                                }
                            }
                            2 -> item {
                                Text("Электронный журнал", style = MaterialTheme.typography.headlineSmall)
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    teachingDay.map { it.group }.forEach { option ->
                                        FilterChip(group == option, { group = option }, label = { Text(option) })
                                    }
                                }
                                TeacherJournal(group)
                            }
                            3 -> {
                                item { Text("Мои классы", style = MaterialTheme.typography.headlineSmall) }
                                items(teachingDay) { lesson -> TeacherLessonRow(lesson.copy(time = "", subject = lesson.group), lesson.subject) {
                                    openJournal(lesson.group)
                                } }
                            }
                            4 -> {
                                item {
                                    Text("Подготовка материалов", style = MaterialTheme.typography.headlineSmall)
                                    Text("Выберите шаблон, чтобы скопировать его в ReMesh AI.", color = colors.onSurfaceVariant)
                                }
                                items(teacherTemplates.size) { index ->
                                    TeacherLessonRow(TeachingLesson("", "", teacherTemplates[index].first, ""), "Открыть шаблон") { template = index }
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(color = colors.outlineVariant)
                NavigationBar(containerColor = colors.surfaceContainer, windowInsets = WindowInsets(0, 0, 0, 0)) {
                    tabs.forEachIndexed { index, title ->
                        NavigationBarItem(selected = tab == index, onClick = { tab = index },
                            icon = { Icon(icons[index], null) }, label = { Text(title, maxLines = 1) })
                    }
                }
            }
        }
    }
    selectedLesson?.let { lesson ->
        AlertDialog(onDismissRequest = { selectedLesson = null }, title = { Text(lesson.subject) },
            text = { Text("${lesson.time} · ${lesson.group} · Кабинет ${lesson.room}") },
            confirmButton = { TextButton(onClick = { selectedLesson = null; openJournal(lesson.group) }) { Text("Журнал класса") } },
            dismissButton = { TextButton(onClick = { selectedLesson = null }) { Text("Закрыть") } })
    }
    teacherTemplates.getOrNull(template)?.let { (title, body) ->
        AlertDialog(onDismissRequest = { template = -1 }, title = { Text(title) }, text = { Text(body) },
            confirmButton = {
                if (openAssistant != null) TextButton(onClick = {
                    openAssistant("Помоги учителю подготовить материал «$title». Спроси тему и класс. Структура:\n$body")
                    template = -1
                }) { Text("Открыть в ReMesh AI") }
                else TextButton(onClick = { clipboard.setText(AnnotatedString(body)); template = -1 }) { Text("Скопировать") }
            }, dismissButton = { TextButton(onClick = { template = -1 }) { Text("Закрыть") } })
    }
}

@Composable
private fun TeacherCountdown(lesson: TeachingLesson, demoStart: Long) {
    val elapsed by produceState(0L, demoStart) {
        do {
            value = ((android.os.SystemClock.elapsedRealtime() - demoStart) / 1_000).coerceAtLeast(0)
            if (value < 2022) delay(1_000)
        } while (value < 2022)
    }
    val lessonRemaining = 1122 - elapsed
    val onBreak = lessonRemaining <= 0
    val remaining = if (onBreak) (900 + lessonRemaining).coerceAtLeast(0) else lessonRemaining
    val progress by androidx.compose.animation.core.animateFloatAsState(
        1f - remaining / if (onBreak) 900f else 2700f,
        reMeshTween(320, reMeshMotionEnabled()), label = "teacherDemoCountdown"
    )
    val displayed = if (onBreak) teachingDay[1] else lesson
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.large, color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(when { remaining == 0L -> "Следующий урок"; onBreak -> "Сейчас перемена · далее"; else -> "Сейчас идёт урок" }, style = MaterialTheme.typography.labelLarge)
            Text("${displayed.subject} · ${displayed.group}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("Кабинет ${displayed.room}")
            Text("%02d:%02d".format(remaining / 60, remaining % 60),
                style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold)
            Text(if (onBreak) "До конца перемены" else "До конца урока", style = MaterialTheme.typography.labelMedium)
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(),
                color = colors.onPrimaryContainer, trackColor = colors.onPrimaryContainer.copy(alpha = .2f))
        }
    }
}

@Composable
private fun TeacherMetric(value: String, title: String, icon: ImageVector, modifier: Modifier, open: () -> Unit) {
    Surface(onClick = open, modifier = modifier.heightIn(min = 100.dp),
        color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.primary)
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(title, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun TeacherLessonRow(lesson: TeachingLesson, subtitle: String = "${lesson.group} · Каб. ${lesson.room}", open: () -> Unit) {
    Surface(onClick = open, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (lesson.time.isNotBlank()) Text(lesson.time, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            Column(Modifier.weight(1f)) {
                Text(lesson.subject, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(ReMeshIcons.ChevronRight, null, Modifier.size(18.dp))
        }
    }
}

@Composable
private fun TeacherWeek(open: (TeachingLesson) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        lessonWeek.forEachIndexed { index, lessons ->
            Column(Modifier.width(124.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(lessonDays[index], style = MaterialTheme.typography.titleMedium)
                lessons.forEach { lesson ->
                    Surface(onClick = { open(lesson) }, shape = MaterialTheme.shapes.medium,
                        color = if (index == 2) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                        Column(Modifier.fillMaxWidth().padding(10.dp)) {
                            Text(lesson.time, style = MaterialTheme.typography.labelSmall)
                            Text(lesson.subject, style = MaterialTheme.typography.titleSmall)
                            Text(lesson.group, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TeacherJournal(group: String) {
    val colors = MaterialTheme.colorScheme
    val groupIndex = teachingDay.indexOfFirst { it.group == group }.coerceAtLeast(0)
    MeshCard {
        Row(Modifier.fillMaxWidth().padding(8.dp)) {
            Column(Modifier.width(110.dp)) {
                JournalCell("Ученик", 110)
                journalRows.indices.forEach { JournalCell("Ученик ${it + 1}", 110) }
            }
            Column(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                Row { lessonDays.forEach { JournalCell(it, 54) } }
                journalRows.indices.forEach { index ->
                    Row {
                        journalRows[(index + groupIndex) % journalRows.size].forEach { value ->
                            JournalCell(value, 54, value == "Н")
                        }
                    }
                }
            }
        }
        Text("Н — отсутствие", Modifier.padding(start = 12.dp, bottom = 10.dp),
            style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun JournalCell(value: String, width: Int, absence: Boolean = false) {
    Column(Modifier.width(width.dp)) {
        Box(Modifier.fillMaxWidth().height(44.dp), contentAlignment = Alignment.Center) {
            Text(value, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (absence) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyMedium)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}
