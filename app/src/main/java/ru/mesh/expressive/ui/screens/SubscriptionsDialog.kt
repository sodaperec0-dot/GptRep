package ru.mesh.expressive.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ru.mesh.expressive.data.remote.VipAccounts
import ru.mesh.expressive.data.remote.VipMember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.data.local.SessionManager
import ru.mesh.expressive.ui.components.MeshButton
import ru.mesh.expressive.ui.components.reMeshDialogEntrance
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel

private data class AiPlan(val name: String,val price:Int,val daily:Int,val subtitle:String)
private val aiPlans = listOf(AiPlan("Pro",299,28000,"Для учебных вопросов"),AiPlan("Ultra",699,68000,"Для регулярной учёбы"))

@Composable
internal fun SubscriptionsDialog(session: SessionManager, viewModel: MeshMainViewModel? = null, dismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var account by remember { mutableStateOf<VipMember?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }
    LaunchedEffect(revision) {
        loading = true
        try {
            account = if (session.vipInvite.isNotBlank()) VipAccounts.me(session.vipInvite) else null
            error = ""
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { account = null; error = e.localizedMessage ?: "Ошибка проверки доступа" }
        finally { loading = false }
    }
    var selected by remember { mutableIntStateOf(0) }
    var assistant by remember { mutableStateOf(false) }
    if(assistant) { VipAssistant(session,"",viewModel){assistant=false;revision++};return }
    val c=MaterialTheme.colorScheme
    AlertDialog(onDismissRequest=dismiss,modifier=Modifier.reMeshDialogEntrance(),title={Text("ReMesh AI",fontWeight=FontWeight.Bold)},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                if (loading) LinearProgressIndicator()
                if (error.isNotBlank()) Text(error)
                account?.let { member ->
                    Text("ID ReMesh: ${member.id}")
                    Text("${member.displayRole} · ${member.displayPlan}")
                    if (member.banned) Text("Аккаунт ReMesh заблокирован.", color = c.error)
                    if (member.unit == "remesh_tokens") Text("Остаток: ${vipNumber(member.dailyRemaining)} токенов сегодня")
                    TextButton(onClick = { clipboard.setText(AnnotatedString(member.id)) }) { Text("Скопировать ID") }
                }
                if (account == null && session.vipInvite.isBlank()) TextButton(enabled = !loading, onClick = {
                    loading = true
                    scope.launch {
                        try {
                            session.vipInvite = VipAccounts.register()
                            account = VipAccounts.me(session.vipInvite)
                            error = ""
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) { error = e.localizedMessage ?: "Не удалось создать ID" }
                        finally { loading = false }
                    }
                }) { Text("Создать ID ReMesh для выдачи подписки") }
            Text("Две модели. Один баланс.",style=MaterialTheme.typography.titleMedium)
            Text("DeepSeek V4 Pro и V4.1 Flash в обеих подписках",color=c.onSurfaceVariant)
            aiPlans.forEachIndexed { i, p ->
                val chosen=i==selected
                Surface(onClick={selected=i},shape=MaterialTheme.shapes.extraLarge,color=if(chosen)c.primaryContainer else c.surfaceContainerLow,border=BorderStroke(if(chosen)2.dp else 1.dp,if(chosen)c.primary else c.outlineVariant),modifier=Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment=Alignment.CenterVertically) {Text(p.name,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f));RadioButton(chosen,onClick={selected=i})}
                        Text("${p.price} ₽ / 30 дней",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
                        Text("${vipNumber(p.daily)} токенов ReMesh в сутки",style=MaterialTheme.typography.bodyMedium)
                        Text(p.subtitle,style=MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Text("В каждом плане: история, контекст, диктовка, озвучивание и режим агента с управляемыми разрешениями. Общий баланс: Pro — 1 токен ReMesh за входящий токен, 3 за выходящий; Flash — 0,25 и 1. Flash даёт в 3–4 раза больше реальных токенов. Дневной лимит обновляется в 00:00 UTC. При отсутствии данных usage после ошибки сохраняется предварительный резерв.",style=MaterialTheme.typography.bodySmall)
            Text("Закрытая бета: доступ по приглашениям. Цены для будущего запуска; оплаты и автопродления пока нет. План назначает сервер, а не выбор карточки.",style=MaterialTheme.typography.bodySmall,color=c.onSurfaceVariant)
        }
    },confirmButton={MeshButton(onClick={assistant=true},enabled=account?.banned != true){Text(if(session.vipInvite.isBlank())"Войти по приглашению" else "Открыть помощника")}},dismissButton={TextButton(onClick=dismiss){Text("Закрыть")}})
}
