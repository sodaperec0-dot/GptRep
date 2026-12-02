package ru.mesh.expressive.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ru.mesh.expressive.ui.components.MeshCard

private data class DemoTeachingLesson(val group: String, val time: String, val subject: String, val room: String)
private val demoTeachingDay = listOf(
    DemoTeachingLesson("7 «А»", "08:30–09:15", "Математика", "204"),
    DemoTeachingLesson("8 «Б»", "09:30–10:15", "Алгебра", "204"),
    DemoTeachingLesson("7 «А»", "10:35–11:20", "Геометрия", "204")
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TeacherDemo(dismiss: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var group by rememberSaveable { mutableStateOf(demoTeachingDay.first().group) }
    var advanced by rememberSaveable { mutableStateOf(false) }
    val tabs = listOf("Главная", "Расписание", "Журнал", "Классы")
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                TopAppBar(title = { Text("ReMesh Teacher") }, navigationIcon = {
                    IconButton(onClick = dismiss) {
                        Icon(ru.mesh.expressive.ui.icons.ReMeshIcons.ArrowBack, contentDescription = "Назад")
                    }
                })
                ScrollableTabRow(tab, edgePadding = 12.dp) {
                    tabs.forEachIndexed { index, title ->
                        Tab(index == tab, { tab = index }, text = { Text(title) })
                    }
                }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item {
                        Text("Демонстрационный режим · вымышленные данные", style = MaterialTheme.typography.labelLarge)
                    }
                    when (tab) {
                        0 -> {
                            item {
                                MeshCard {
                                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("Три урока сегодня", style = MaterialTheme.typography.headlineSmall)
                                        Text("Первый урок · ${demoTeachingDay.first().time}")
                                        FilledTonalButton(onClick = { tab = 1 }) { Text("Открыть расписание") }
                                        TextButton(onClick = { tab = 2 }) { Text("Перейти в журнал") }
                                    }
                                }
                            }
                            item {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Расширенный режим")
                                    Switch(advanced, { advanced = it })
                                }
                                if (advanced) Text("Учебная нагрузка за день — 135 минут.")
                            }
                        }
                        1 -> items(demoTeachingDay) { lesson ->
                            MeshCard {
                                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(lesson.subject, style = MaterialTheme.typography.titleLarge)
                                    Text("${lesson.time} · ${lesson.group} · Кабинет ${lesson.room}")
                                    TextButton(onClick = { group = lesson.group; tab = 2 }) { Text("Журнал класса") }
                                }
                            }
                        }
                        2 -> {
                            item {
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    demoTeachingDay.map { it.group }.distinct().forEach { option ->
                                        FilterChip(group == option, { group = option }, label = { Text(option) })
                                    }
                                }
                                Text("Ученик", style = MaterialTheme.typography.titleMedium)
                            }
                            items(6) { index ->
                                MeshCard {
                                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Ученик ${index + 1}")
                                        Text(if (group == "7 «А»") listOf("5", "4", "—", "3", "4", "5")[index]
                                            else listOf("4", "—", "5", "4", "3", "4")[index])
                                    }
                                }
                            }
                        }
                        3 -> items(demoTeachingDay.groupBy { it.group }.entries.toList()) { (name, lessons) ->
                            MeshCard {
                                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                                    Text(name, style = MaterialTheme.typography.titleLarge)
                                    Text(lessons.joinToString { it.subject })
                                    TextButton(onClick = { group = name; tab = 2 }) { Text("Открыть журнал класса") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
