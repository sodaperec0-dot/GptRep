package ru.mesh.expressive.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.ui.components.MeshTextButton
import ru.mesh.expressive.ui.layout.*
import ru.mesh.expressive.ui.viewmodel.MainTab

internal val dockLabels = mapOf(
    MainTab.DASHBOARD to "Главная", MainTab.SCHEDULE to "Уроки", MainTab.HOMEWORK to "Задания",
    MainTab.MARKS to "Оценки", MainTab.TOMORROW to "Завтра", MainTab.DIARY_TOOLS to "Поиск",
    MainTab.ATTENDANCE to "Пропуски", MainTab.PORTFOLIO to "Портфолио", MainTab.MEALS to "Питание",
    MainTab.SETTINGS to "Настройки"
)

@Composable
internal fun DockLayoutEditor(spec: String, save: (String) -> Unit, close: () -> Unit) {
    var draft by rememberSaveable(spec) { mutableStateOf(spec) }
    val tabs = decodeDockTabs(draft)
    fun move(index: Int, delta: Int) {
        val adjusted = tabs.toMutableList()
        adjusted.add(index + delta, adjusted.removeAt(index))
        draft = adjusted.encodeDockTabs()
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Нижняя панель") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                tabs.forEachIndexed { index, tab ->
                    var expanded by remember { mutableStateOf(false) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Box(Modifier.weight(1f)) {
                            MeshTextButton(onClick = { expanded = true }) {
                                Text("${index + 1}. ${dockLabels.getValue(tab)}")
                            }
                            DropdownMenu(expanded, { expanded = false }) {
                                availableDockTabs.filter { it !in tabs }.forEach { option ->
                                    DropdownMenuItem(text = { Text(dockLabels.getValue(option)) }, onClick = {
                                        val updated = tabs.toMutableList()
                                        updated[index] = option
                                        draft = updated.encodeDockTabs()
                                        expanded = false
                                    })
                                }
                            }
                        }
                        IconButton(onClick = { move(index, -1) }, enabled = index > 0) {
                            Text("↑", modifier = Modifier.semantics { contentDescription = "Переместить вверх" })
                        }
                        IconButton(onClick = { move(index, 1) }, enabled = index < tabs.lastIndex) {
                            Text("↓", modifier = Modifier.semantics { contentDescription = "Переместить вниз" })
                        }
                    }
                }
                MeshTextButton(onClick = { draft = "" }) { Text("Восстановить порядок") }
            }
        },
        confirmButton = { MeshTextButton(onClick = { save(tabs.encodeDockTabs()); close() }) { Text("Сохранить") } },
        dismissButton = { MeshTextButton(onClick = close) { Text("Отмена") } }
    )
}
