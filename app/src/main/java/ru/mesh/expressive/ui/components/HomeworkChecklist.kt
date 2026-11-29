package ru.mesh.expressive.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.data.model.HomeworkStep
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel
import java.util.UUID

@Composable
internal fun HomeworkChecklist(viewModel: MeshMainViewModel, id: String) {
    if (id.isBlank()) return
    val session = viewModel.sessionManager
    var steps by remember(id) { mutableStateOf(session.homeworkSteps[id].orEmpty()) }
    var input by rememberSaveable(id) { mutableStateOf("") }
    fun save(value: List<HomeworkStep>) {
        val all = session.homeworkSteps
        session.homeworkSteps = if (value.isEmpty()) all - id else all + (id to value)
        steps = value
    }
    MeshCard(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Мои шаги", style = MaterialTheme.typography.titleMedium)
            if (steps.isNotEmpty()) Text("Готово ${steps.count { it.done }} из ${steps.size}")
            steps.forEach { step ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(step.done, { done -> save(steps.map { if (it.id == step.id) it.copy(done = done) else it }) })
                    Text(step.text, Modifier.weight(1f))
                    IconButton(onClick = { save(steps.filterNot { it.id == step.id }) }) {
                        Icon(Icons.Default.Delete, "Удалить шаг")
                    }
                }
            }
            if (steps.size < 30) {
                OutlinedTextField(input, { input = it.take(160) }, Modifier.fillMaxWidth(), label = { Text("Новый шаг") }, singleLine = true)
                MeshTextButton(enabled = input.isNotBlank(), onClick = {
                    save(steps + HomeworkStep(UUID.randomUUID().toString(), input.trim()))
                    input = ""
                }) { Text("Добавить шаг") }
            }
        }
    }
}
