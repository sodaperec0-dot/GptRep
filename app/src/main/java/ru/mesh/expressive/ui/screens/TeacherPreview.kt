package ru.mesh.expressive.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import ru.mesh.expressive.data.local.SessionManager
import ru.mesh.expressive.data.remote.TeacherAccessCheck
import ru.mesh.expressive.data.remote.checkTeacherAccess
import ru.mesh.expressive.ui.icons.ReMeshIcons
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val introSteps = listOf(
    "Проверьте доступ" to "ReMesh показывает, какие профили доступны после входа через mos.ru. Доступ к классам проверяется отдельно.",
    "Посмотрите рабочий день" to "В примере собраны расписание, классы и журнал с вымышленными данными.",
    "Подготовьтесь к занятию" to "Сохраните план на нужную дату или откройте шаблон для ReMesh AI."
)

@Composable
internal fun TeacherPreview(session: SessionManager, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val browser = LocalUriHandler.current
    val colors = MaterialTheme.colorScheme
    var check by remember { mutableStateOf<TeacherAccessCheck?>(null) }
    var busy by remember { mutableStateOf(false) }
    var demo by remember { mutableStateOf(false) }
    var intro by remember { mutableIntStateOf(if (session.teacherIntroSeen) -1 else 0) }
    var planner by remember { mutableStateOf(false) }
    var assistantPrompt by remember { mutableStateOf<String?>(null) }
    Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(close) { Icon(ReMeshIcons.ChevronLeft,"Назад") }
                    Text("ReMesh Teacher", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.fillMaxWidth().background(Brush.linearGradient(
                    listOf(colors.primaryContainer, colors.surfaceContainer)), MaterialTheme.shapes.extraLarge).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text("Рабочее пространство", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("Закрытая проверка · только чтение", color = colors.onSurfaceVariant)
                }
                if (intro >= 0) {
                    val (title, detail) = introSteps[intro]
                    LinearProgressIndicator(progress = { (intro + 1f) / introSteps.size },modifier = Modifier.fillMaxWidth())
                    Text(title,style = MaterialTheme.typography.titleLarge)
                    Text(detail, color = colors.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            if (intro == introSteps.lastIndex) { session.teacherIntroSeen = true; intro = -1 } else intro++
                        }) { Text(if (intro == introSteps.lastIndex) "Начать" else "Далее") }
                        TextButton(onClick = { session.teacherIntroSeen = true; intro = -1 }) { Text("Пропустить") }
                    }
                }
                Text("Профили МЭШ",style = MaterialTheme.typography.titleLarge)
                Text("Проверка показывает только количество типов профилей. Результат можно скопировать.")
                Button(onClick = {
                    busy = true
                    scope.launch {
                        try { check = checkTeacherAccess(session) }
                        finally { busy = false }
                    }
                },enabled = !busy) { Text("Проверить доступ") }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                check?.let { result ->
                    Text(result.report(), color = colors.onSurfaceVariant)
                    OutlinedButton(onClick = { clipboard.setText(AnnotatedString(result.report())) }) { Text("Скопировать результат") }
                }
                OutlinedButton(onClick = { browser.openUri("https://dnevnik.mos.ru/") }) { Text("Официальный журнал МЭШ") }
                HorizontalDivider()
                Text("Рабочие инструменты",style = MaterialTheme.typography.titleLarge)
                Button(onClick = { demo = true },modifier = Modifier.fillMaxWidth()) { Text("Посмотреть демо журнала") }
                OutlinedButton(onClick = { planner = true },modifier = Modifier.fillMaxWidth()) { Text("Мой план уроков") }
                TextButton(onClick = { intro = 0 }) { Text("Повторить обучение") }
            }
        }
    }
    if (demo) TeacherDemo(openAssistant = if (session.vipInvite.isNotBlank()) {
        { prompt -> assistantPrompt = prompt }
    } else null) { demo = false }
    if (planner) TeacherLocalPlanner(session) { planner = false }
    assistantPrompt?.let { VipAssistant(session, it) { assistantPrompt = null } }
}

@Composable
private fun TeacherLocalPlanner(session: SessionManager, close: () -> Unit) {
    var date by remember { mutableStateOf(LocalDate.now()) }
    var plans by remember { mutableStateOf(session.teacherLocalPlans) }
    var text by remember(date) { mutableStateOf(plans[date.toString()].orEmpty()) }
    val label = date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("ru")))
    AlertDialog(close, title = { Text("План уроков") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ date = date.minusDays(1) }) { Icon(ReMeshIcons.ChevronLeft,"Предыдущий день") }
                Text(label, Modifier.weight(1f),style = MaterialTheme.typography.titleMedium)
                IconButton({ date = date.plusDays(1) }) { Icon(ReMeshIcons.ChevronRight,"Следующий день") }
            }
            TextButton(onClick = { date = LocalDate.now() }) { Text("Сегодня") }
            OutlinedTextField(text, { text = it.take(2000) },modifier = Modifier.fillMaxWidth(), minLines = 4,maxLines = 6,
                label = { Text("План и заметки") })
            Text("Хранится в ReMesh на устройстве.",style = MaterialTheme.typography.bodySmall)
        }
    },confirmButton = { TextButton(onClick = {
        val key = date.toString()
        plans = if (text.isBlank()) plans - key else plans + (key to text.trim())
        session.teacherLocalPlans = plans
        close()
    }) { Text("Сохранить") } }, dismissButton = { TextButton(close) { Text("Отмена") } })
}
