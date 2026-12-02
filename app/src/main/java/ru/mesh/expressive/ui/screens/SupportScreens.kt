package ru.mesh.expressive.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ru.mesh.expressive.data.local.SessionManager
import ru.mesh.expressive.data.remote.VipAccounts
import ru.mesh.expressive.data.remote.VipTicket
import ru.mesh.expressive.service.SupportNotifications
import ru.mesh.expressive.ui.icons.ReMeshIcons
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun UserSupportDialog(session: SessionManager, onIdentityChanged: () -> Unit, dismiss: () -> Unit) {
    val profileKey = session.vipHistoryScope
    var invite by remember(profileKey) { mutableStateOf(session.vipInvite) }
    var tickets by remember(profileKey) { mutableStateOf<List<VipTicket>>(emptyList()) }
    var draft by rememberSaveable(profileKey) { mutableStateOf("") }
    var error by remember(profileKey) { mutableStateOf("") }
    var sent by remember(profileKey) { mutableStateOf(false) }
    var sending by remember(profileKey) { mutableStateOf(false) }
    var refresh by remember(profileKey) { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(invite, refresh) {
        if (invite.isBlank()) return@LaunchedEffect
        try {
            tickets = VipAccounts.tickets(invite, admin = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.localizedMessage ?: "Не удалось загрузить обращения"
        }
    }

    AlertDialog(
        onDismissRequest = { if (!sending) dismiss() },
        title = { Text("Поддержка ReMesh") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Опишите проблему. В обращение попадут только ваш ID ReMesh и введённый текст.")
                OutlinedTextField(draft, { draft = it.take(1500); sent = false; error = "" },
                    label = { Text("Сообщение") }, supportingText = { Text("${draft.length} / 1500") },
                    minLines = 3, maxLines = 6, enabled = !sending, modifier = Modifier.fillMaxWidth())
                if (sending) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (sent) Text("Обращение отправлено", color = MaterialTheme.colorScheme.primary)
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                if (invite.isNotBlank()) {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Мои обращения", style = MaterialTheme.typography.titleMedium)
                        IconButton(onClick = { error = ""; refresh++ }) { Icon(ReMeshIcons.Refresh, "Обновить обращения") }
                    }
                    if (tickets.isEmpty()) Text("Обращений пока нет.")
                    tickets.forEach { SupportTicketCard(it, showMember = false) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !sending && draft.isNotBlank() && profileKey != null, onClick = {
                sending = true
                error = ""
                scope.launch {
                    try {
                        if (invite.isBlank()) {
                            val account = session.vipInvite.ifBlank { VipAccounts.register() }
                            check(session.vipHistoryScope == profileKey) { "Профиль изменился. Откройте поддержку заново." }
                            session.vipInvite = account
                            invite = account
                            onIdentityChanged()
                        }
                        VipAccounts.sendSupport(invite, draft.trim())
                        draft = ""
                        sent = true
                        refresh++
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        error = e.localizedMessage ?: "Не удалось отправить обращение"
                    } finally {
                        sending = false
                    }
                }
            }) { Text("Отправить") }
        },
        dismissButton = { TextButton(onClick = dismiss, enabled = !sending) { Text("Закрыть") } }
    )
}

@Composable
internal fun AdminSupportInbox(invite: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf(SupportNotifications.enabled(context)) }
    var notifyError by remember { mutableStateOf("") }
    var error by remember(invite) { mutableStateOf("") }
    var tickets by remember(invite) { mutableStateOf<List<VipTicket>?>(null) }
    var active by remember(invite) { mutableStateOf<VipTicket?>(null) }
    var refresh by remember(invite) { mutableIntStateOf(0) }

    fun enableNotifications() {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            notifyError = "Разрешите уведомления ReMesh в настройках Android."
            return
        }
        enabled = SupportNotifications.setEnabled(context, true)
        notifyError = if (enabled) "" else "Android не запустил фоновую проверку."
        if (enabled) scope.launch {
            try {
                SupportNotifications.check(context.applicationContext)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                notifyError = "Проверка недоступна. Android повторит её в фоне."
            }
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) enableNotifications()
        else notifyError = "Разрешите уведомления ReMesh в настройках Android."
    }

    LaunchedEffect(invite, refresh) {
        error = ""
        try {
            tickets = VipAccounts.tickets(invite, admin = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.localizedMessage ?: "Ошибка загрузки обращений"
        }
    }
    AdminCard {
        Text("Уведомления о новых обращениях", style = MaterialTheme.typography.titleSmall)
        Text("Фоновая проверка каждые 15 минут. Android может отложить её.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = {
            notifyError = ""
            if (enabled) {
                SupportNotifications.setEnabled(context, false)
                enabled = false
            } else if (Build.VERSION.SDK_INT >= 33 && !NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else enableNotifications()
        }) { Text(if (enabled) "Выключить уведомления" else "Включить уведомления") }
        if (notifyError.isNotBlank()) Text(notifyError, color = MaterialTheme.colorScheme.error)
    }
    TextButton(onClick = { refresh++ }) { Text("Обновить обращения") }
    if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
    else if (tickets == null) LinearProgressIndicator(Modifier.fillMaxWidth())
    else if (tickets?.isEmpty() == true) Text("Обращений пока нет.")
    tickets.orEmpty().forEach { ticket ->
        SupportTicketCard(ticket, showMember = true, onReply = { active = ticket })
    }
    active?.let { ticket ->
        SupportReplyDialog(invite, ticket, dismiss = { active = null }) {
            active = null
            refresh++
        }
    }
}

@Composable
private fun SupportTicketCard(ticket: VipTicket, showMember: Boolean, onReply: (() -> Unit)? = null) {
    AdminCard {
        val date = Instant.ofEpochSecond(ticket.created).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))
        Text("№ ${ticket.id} · $date", style = MaterialTheme.typography.labelMedium)
        SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                if (showMember) Text("ID ReMesh ${ticket.memberId}", style = MaterialTheme.typography.bodySmall)
                Text(ticket.message)
                ticket.reply?.let {
                    Text("Ответ поддержки", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(it)
                }
            }
        }
        if (ticket.reply == null) {
            if (onReply != null) TextButton(onClick = onReply) { Text("Ответить") }
            else Text("Ожидает ответа", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SupportReplyDialog(invite: String, ticket: VipTicket, dismiss: () -> Unit, sent: () -> Unit) {
    var draft by rememberSaveable(ticket.id) { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    AlertDialog(onDismissRequest = { if (!sending) dismiss() }, title = { Text("Ответ на обращение № ${ticket.id}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(draft, { draft = it.take(1500) }, label = { Text("Ответ") },
                    minLines = 2, maxLines = 6, enabled = !sending)
                if (sending) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(enabled = !sending && draft.isNotBlank(), onClick = {
            sending = true
            scope.launch {
                try {
                    VipAccounts.replySupport(invite, ticket.id, draft.trim())
                    sent()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    error = e.localizedMessage ?: "Не удалось отправить ответ"
                } finally {
                    sending = false
                }
            }
        }) { Text("Отправить ответ") } },
        dismissButton = { TextButton(onClick = dismiss, enabled = !sending) { Text("Отмена") } })
}
