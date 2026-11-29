package ru.mesh.expressive.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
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
                Text("Включайте нужные блоки и меняйте порядок стрелками.", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                draft.order.forEachIndexed { i, id ->
                    key(id) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = id in draft.visible, onCheckedChange = { draft = draft.toggle(id) })
                            Text(layoutLabels[id] ?: id, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            IconButton(onClick = { draft = draft.move(id, -1) }, enabled = i > 0) {
                                Icon(Icons.Default.KeyboardArrowUp, "Выше: ${layoutLabels[id]}")
                            }
                            IconButton(onClick = { draft = draft.move(id, 1) }, enabled = i < draft.order.lastIndex) {
                                Icon(Icons.Default.KeyboardArrowDown, "Ниже: ${layoutLabels[id]}")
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
