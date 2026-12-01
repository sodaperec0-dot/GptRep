package ru.mesh.expressive.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.data.local.SessionManager

@Composable
internal fun SubscriptionsDialog(session: SessionManager, dismiss: () -> Unit) {
    var selected by remember { mutableIntStateOf(0) }
    var assistant by remember { mutableStateOf(false) }
    if (assistant) {
        VipAssistant(session, "") { assistant = false }
        return
    }
    AlertDialog(onDismissRequest = dismiss,
        title = { Text("Подписки ReMesh") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("Выберите план для учёбы")
                listOf("Про" to "450 ₽/мес", "Ультра" to "1 000 ₽/мес").forEachIndexed { index, (name, price) ->
                    Surface(onClick = { selected = index }, shape = MaterialTheme.shapes.large,
                        color = if (selected == index) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer) {
                        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text(name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                Text(price, style = MaterialTheme.typography.bodyLarge)
                            }
                            RadioButton(selected == index, onClick = { selected = index })
                        }
                    }
                }
                Text(if (selected == 0) "Возможности Про" else "Возможности Ультра",
                    style = MaterialTheme.typography.titleMedium)
                Text("• Пошаговый разбор заданий с DeepSeek")
                Text("• Диктовка вопросов")
                Text("• Чтение ответов вслух")
                if (selected == 1) Text("Для Ультра планируем повышенный лимит обращений. Точный лимит появится до начала продаж.")
                Text("Сейчас доступна закрытая бета по приглашениям. Цены указаны для будущего запуска продаж. Покупка и автопродление пока недоступны.",
                    style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = { assistant = true }) { Text("Войти по приглашению") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Закрыть") } })
}
