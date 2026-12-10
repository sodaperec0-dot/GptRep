package ru.mesh.expressive.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import ru.mesh.expressive.ui.components.MeshTextButton
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel

private val categories = listOf(
    "marks" to "Оценки (предмет и балл)",
    "lessons" to "Уроки (названия предметов, без расписания)",
    "clubs" to "Кружки и секции (названия)",
    "diary" to "Дневник (число заданий и выполненных)"
)

private fun safeSubject(raw: String): String? = raw.trim().takeIf {
    it.isNotBlank() && it.length <= 120 && it.none { c -> c.isISOControl() } && !Regex("https?://|www\\.|@", RegexOption.IGNORE_CASE).containsMatchIn(it)
}

private fun buildSnapshot(viewModel: MeshMainViewModel, selected: Set<String>): JSONObject = JSONObject().apply {
    val lessons = (viewModel.weekSchedule.value.values.flatten() + viewModel.scheduleToday.value + viewModel.scheduleTomorrow.value)
        .filterNot { it.isCanceled }
    if ("marks" in selected) put("marks", JSONArray().apply {
        viewModel.subjectSummaries.value.flatMap { it.marks }.sortedByDescending { it.date }.asSequence()
            .filter { it.effectiveValue in 2..5 }.mapNotNull { mark ->
                safeSubject(mark.subject)?.let { JSONObject().put("subject",it).put("value",mark.effectiveValue) }
            }.take(100).forEach { put(it) }
    })
    fun names(extra: Boolean) = JSONArray().apply {
        lessons.filter { it.isExtraActivity == extra }.mapNotNull { safeSubject(it.subject) }.distinct().take(100).forEach { put(it) }
    }
    if ("lessons" in selected) put("lessons", names(false))
    if ("clubs" in selected) put("clubs", names(true))
    if ("diary" in selected) {
        val homework = viewModel.homeworkList.value.take(10000)
        put("diary", JSONObject().put("homework", homework.size).put("completed", homework.count { it.isDone }))
    }
}

@Composable
internal fun DiaryShareDialog(viewModel: MeshMainViewModel, request: suspend (String, JSONObject) -> JSONObject, close: () -> Unit) {
    val verifiedOwnDiary by viewModel.verifiedOwnDiary.collectAsState()
    val session = viewModel.sessionManager
    val scopeAtOpen = remember { session.vipHistoryScope }
    val canPublish = verifiedOwnDiary && scopeAtOpen != null && scopeAtOpen == session.vipHistoryScope && session.isLoggedIn
    var loaded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        try {
            val state = request("diary_get", JSONObject()).optJSONObject("sections") ?: JSONObject()
            selected = categories.map { it.first }.filter { state.has(it) }.toSet()
            loaded = true
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = "Не удалось загрузить параметры доступа. Закройте окно и повторите попытку." }
    }
    fun save(revoke: Boolean) {
        if (busy || !loaded || (!revoke && !canPublish)) return
        if (scopeAtOpen != session.vipHistoryScope) { error = "Аккаунт изменился. Откройте настройки заново."; return }
        busy = true
        scope.launch {
            try {
                val sections = if (revoke) JSONObject() else buildSnapshot(viewModel, selected)
                request("diary_save", JSONObject().put("sections", sections))
                close()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = "Изменения не сохранены. Проверьте подключение." }
            finally { busy = false }
        }
    }
    AlertDialog(onDismissRequest = { if (!busy) close() }, title = { Text("Видимость дневника") }, text = {
        Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Только подтверждённым друзьям. Публикуется выбранный снимок загруженных данных, не живой доступ к МЭШ. По умолчанию ничего не открыто.")
            Text("Не передаются токены, время уроков, кабинеты, имена преподавателей, комментарии, файлы и личные заметки.", style = MaterialTheme.typography.bodySmall)
            if (!canPublish) Text("Публикация доступна только после подтверждения собственного ученического профиля; дневники детей из родительского аккаунта не публикуются.", color = MaterialTheme.colorScheme.error)
            if (!loaded && error.isBlank()) LinearProgressIndicator(Modifier.fillMaxWidth())
            categories.forEach { (key,title) ->
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f))
                    Switch(checked = key in selected, onCheckedChange = { on -> selected = if (on) selected + key else selected - key }, enabled = canPublish && loaded && !busy)
                }
            }
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            MeshTextButton(onClick = { save(true) }, enabled = loaded && !busy) { Text("Закрыть доступ ко всем разделам") }
        }
    }, confirmButton = { MeshTextButton(onClick = { save(false) }, enabled = loaded && canPublish && !busy) { Text("Сохранить доступ") } },
        dismissButton = { MeshTextButton(onClick = close, enabled = !busy) { Text("Отмена") } })
}

@Composable
internal fun FriendDiarySnapshot(data: JSONObject) {
    if (data.length() == 0) return
    Text("Дневник · открытые разделы", style = MaterialTheme.typography.titleMedium)
    Text("Снимок, предоставленный пользователем", style = MaterialTheme.typography.bodySmall)
    data.optJSONArray("marks")?.let { values ->
        Text("Оценки", style = MaterialTheme.typography.titleSmall)
        for (i in 0 until values.length()) values.optJSONObject(i)?.let { row ->
            Text("${row.optString("subject")} · ${row.optInt("value")}")
        }
    }
    listOf("lessons" to "Уроки", "clubs" to "Кружки").forEach { (key, title) ->
        data.optJSONArray(key)?.let { values ->
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text((0 until values.length()).map { values.optString(it) }.filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Нет данных" })
        }
    }
    data.optJSONObject("diary")?.let { state ->
        Text("Домашние задания: ${state.optInt("completed")} из ${state.optInt("homework")} выполнено")
    }
}
