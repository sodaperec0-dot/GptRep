package ru.mesh.expressive.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ru.mesh.expressive.data.local.SessionManager
import ru.mesh.expressive.data.remote.VipAccounts
import ru.mesh.expressive.data.remote.VipMember

@Composable
internal fun AdministrationScreen(session: SessionManager, self: VipMember, refreshRights: () -> Unit) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var id by remember { mutableStateOf("") }
    var member by remember { mutableStateOf<VipMember?>(null) }
    var plan by remember { mutableStateOf("pro") }
    var bonus by remember { mutableStateOf("5000") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf<String?>(null) }
    fun execute(action: String) {
        val target = id.trim().lowercase()
        busy = true
        message = ""
        scope.launch {
            try {
                val freshSelf = VipAccounts.me(session.vipInvite)
                check(freshSelf.canAdminister) { "Права администратора отозваны." }
                member = VipAccounts.manage(session.vipInvite, target, action, plan, 30, 20, bonus.toIntOrNull() ?: 0)
                message = if (action == "lookup") "" else "Изменения сохранены"
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { member = null; message = e.localizedMessage ?: "Ошибка запроса"; refreshRights() }
            finally { busy = false }
        }
    }
    confirm?.let { action ->
        AlertDialog(onDismissRequest = { confirm = null }, title = { Text("Подтвердите изменение") },
            text = { Text(when (action) {
                "grant" -> "Выдать ${if (plan == "pro") "Про" else "Ультра"} пользователю $id на 30 дней? Текущий баланс заменится новым."
                "bonus_tokens" -> "Добавить $bonus токенов до следующего дневного сброса?"
                "reset_daily" -> "Восстановить дневной остаток до базового лимита?"
                "revoke" -> "Отозвать подписку у $id?"
                "make_admin" -> "Разрешить $id выдавать и отзывать подписки?"
                else -> "Снять права администратора у $id?"
            }) },
            confirmButton = { TextButton(onClick = { confirm = null; execute(action) }) { Text("Подтвердить") } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Отмена") } })
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Администрация ReMesh", style = MaterialTheme.typography.headlineSmall)
        Text("${self.displayRole} · ID ${self.id}")
        TextButton(onClick = { clipboard.setText(AnnotatedString(self.id)) }) { Text("Скопировать мой ID") }
        OutlinedTextField(id, { id = it.take(12); member = null }, enabled = !busy, singleLine = true,
            label = { Text("ID пользователя ReMesh") }, modifier = Modifier.fillMaxWidth())
        Button(enabled = !busy && id.length == 12, onClick = { execute("lookup") }) { Text("Найти пользователя") }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message.isNotBlank()) Text(message)
        member?.let { target ->
            Text("${target.id} · ${target.displayRole} · ${target.displayPlan}", style = MaterialTheme.typography.titleMedium)
            Text("Остаток: ${vipNumber(target.dailyRemaining)} / ${vipNumber(target.dailyLimit)} в сутки")
            if(target.bonusTokens>0) Text("Дополнительный лимит: ${vipNumber(target.bonusTokens)}")
            Text(if (target.expires > 4102444800L) "Бессрочный доступ · баланс ограничен"
                else if (target.expires * 1000 <= System.currentTimeMillis()) "Подписка неактивна"
                else "До ${java.time.Instant.ofEpochSecond(target.expires).atZone(java.time.ZoneId.systemDefault()).toLocalDate()}")
            if (self.role == "owner" && target.expires > System.currentTimeMillis()/1000 && target.unit == "remesh_tokens") {
                OutlinedTextField(bonus,{ bonus=it.filter(Char::isDigit).take(7) },singleLine=true,label={Text("Дополнительные токены на сегодня")},modifier=Modifier.fillMaxWidth())
                OutlinedButton(enabled=!busy && (bonus.toIntOrNull() ?: 0) in 1..1000000,onClick={confirm="bonus_tokens"}){Text("Добавить токены")}
                OutlinedButton(enabled=!busy,onClick={confirm="reset_daily"}){Text("Восстановить дневной лимит")}
            }
            if (target.role != "owner" && (self.role == "owner" || target.role == "user")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = plan == "pro", onClick = { plan = "pro" }, label = { Text("Про") })
                    FilterChip(selected = plan == "ultra", onClick = { plan = "ultra" }, label = { Text("Ультра") })
                }
                Text(if (plan == "pro") "30 дней · 28 000 токенов в сутки" else "30 дней · 68 000 токенов в сутки")
                Button(enabled = !busy,
                    onClick = { confirm = "grant" }) { Text("Выдать / продлить подписку") }
                OutlinedButton(enabled = !busy, onClick = { confirm = "revoke" }) { Text("Отозвать подписку") }
                if (self.role == "owner") {
                    OutlinedButton(enabled = !busy, onClick = { confirm = if (target.role == "admin") "remove_admin" else "make_admin" }) {
                        Text(if (target.role == "admin") "Снять права администратора" else "Назначить администратором")
                    }
                }
            }
        }
    }
}
