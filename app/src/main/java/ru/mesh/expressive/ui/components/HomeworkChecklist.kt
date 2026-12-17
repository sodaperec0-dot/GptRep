package ru.mesh.expressive.ui.components

import ru.mesh.expressive.ui.icons.ReMeshIcons
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.data.model.HomeworkStep
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun HomeworkChecklist(viewModel: MeshMainViewModel, id: String) {
    if (id.isBlank()) return
    val session = viewModel.sessionManager
    val owner = remember(id) { session.vipHistoryScope }
    val scope = rememberCoroutineScope()
    var steps by remember(id, owner) { mutableStateOf(session.homeworkSteps[id].orEmpty()) }
    var input by rememberSaveable(id) { mutableStateOf("") }
    var deleteTarget by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var saving by remember(id) { mutableStateOf(false) }
    var failed by remember(id) { mutableStateOf(false) }
    fun save(value: List<HomeworkStep>, clearInput: Boolean = false) {
        if (saving) return
        saving = true
        failed = false
        val expected = steps
        scope.launch {
            val saved = withContext(Dispatchers.IO) { session.editSteps(owner, id, expected, value) }
            saving = false
            failed = !saved
            if (saved) {
                steps = value
                if (clearInput) input = ""
                viewModel.studyNotesRevision.value++
            } else if (owner == session.vipHistoryScope) {
                steps = session.homeworkSteps[id].orEmpty()
            }
        }
    }
    steps.singleOrNull { it.id == deleteTarget }?.let { step ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Удалить шаг?") },
            text = { Text(step.text) },
            confirmButton = { MeshTextButton(onClick = {
                deleteTarget = null
                save(steps.filterNot { it.id == step.id })
            }) { Text("Удалить") } },
            dismissButton = { MeshTextButton(onClick = { deleteTarget = null }) { Text("Отмена") } }
        )
    }
    MeshCard(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Мои шаги", style = MaterialTheme.typography.titleMedium)
            if (failed) Text("Шаги изменились или не удалось сохранить. Проверьте список и повторите.",
                color = MaterialTheme.colorScheme.error)
            if (session.temporaryStorage) Text("Шаги доступны только до закрытия приложения.",
                color = MaterialTheme.colorScheme.error)
            if (steps.isNotEmpty()) Text("Готово ${steps.count { it.done }} из ${steps.size}")
            steps.forEach { step ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(step.done, { done -> save(steps.map { if (it.id == step.id) it.copy(done = done) else it }) }, enabled = !saving)
                    Text(step.text, Modifier.weight(1f))
                    IconButton(enabled = !saving, onClick = { deleteTarget = step.id }) {
                        Icon(ReMeshIcons.Delete, "Удалить шаг")
                    }
                }
            }
            if (steps.size < 30) {
                OutlinedTextField(input, { input = it.take(160) }, Modifier.fillMaxWidth(), enabled = !saving, label = { Text("Новый шаг") }, singleLine = true)
                MeshTextButton(enabled = !saving && input.isNotBlank(), onClick = {
                    save(steps + HomeworkStep(UUID.randomUUID().toString(), input.trim()), clearInput = true)
                }) { Text("Добавить шаг") }
            }
        }
    }
}
