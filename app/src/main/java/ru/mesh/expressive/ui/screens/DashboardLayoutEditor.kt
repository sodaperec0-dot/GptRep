package ru.mesh.expressive.ui.screens

import ru.mesh.expressive.ui.icons.ReMeshIcons
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import ru.mesh.expressive.ui.components.MeshTextButton as TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.ui.layout.DashboardLayout

private val layoutLabels = mapOf("DAY" to "Сводка дня", "SUMMARY" to "Средний балл и задания", "SCHEDULE" to "Расписание", "HOMEWORK" to "Домашние задания", "SERVICES" to "Школьные сервисы", "VACATIONS" to "Каникулы")

@Composable
internal fun DashboardLayoutEditor(encoded: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var draft by remember(encoded) { mutableStateOf(DashboardLayout.decode(encoded)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Настроить главную") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                Text("Выберите блоки, их порядок и размер.", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                draft.order.forEachIndexed { i, id ->
                    key(id) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = id in draft.visible, onCheckedChange = { draft = draft.toggle(id) })
                            Column(Modifier.weight(1f)) {
                                Text(layoutLabels[id] ?: id, style = MaterialTheme.typography.bodyMedium)
                                TextButton(onClick = { draft = draft.resize(id) }) {
                                    Text(listOf("Компактный", "Обычный", "Крупный")[draft.size(id)])
                                }
                            }
                            IconButton(onClick = { draft = draft.move(id, -1) }, enabled = i > 0) {
                                Icon(ReMeshIcons.KeyboardArrowUp, "Выше: ${layoutLabels[id]}")
                            }
                            IconButton(onClick = { draft = draft.move(id, 1) }, enabled = i < draft.order.lastIndex) {
                                Icon(ReMeshIcons.KeyboardArrowDown, "Ниже: ${layoutLabels[id]}")
                            }
                        }
                    }
                }
                TextButton(onClick = { draft = DashboardLayout.decode("") }) { Text("Восстановить порядок") }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(draft.encode()); onDismiss() }) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}
