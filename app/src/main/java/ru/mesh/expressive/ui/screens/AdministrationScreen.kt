package ru.mesh.expressive.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ru.mesh.expressive.data.local.SessionManager
import ru.mesh.expressive.data.remote.*
import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.ui.theme.LocalUiCustomization
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private enum class AdminSection(val title: String, val icon: ImageVector) {
    Overview("Обзор", ReMeshIcons.Dashboard), People("Люди", ReMeshIcons.Groups),
    Support("Поддержка", ReMeshIcons.Inbox), Audit("Журнал", ReMeshIcons.History)
}

private enum class AdminAction(val key: String, val title: String, val icon: ImageVector) {
    Search("lookup", "Найти аккаунт", ReMeshIcons.Search),
    Grant("grant", "Выдать подписку", ReMeshIcons.CreditCard),
    Revoke("revoke", "Отозвать подписку", ReMeshIcons.CreditCard),
    Bonus("bonus_tokens", "Начислить токены", ReMeshIcons.CardGiftcard),
    Reset("reset_daily", "Сбросить лимит", ReMeshIcons.Sync),
    Ban("ban", "Заблокировать", ReMeshIcons.Shield),
    Unban("unban", "Разблокировать", ReMeshIcons.Shield),
    Promote("make_admin", "Назначить администратором", ReMeshIcons.Security),
    Demote("remove_admin", "Снять права администратора", ReMeshIcons.Security)
}

@Composable
internal fun AdministrationScreen(
    session: SessionManager,
    self: VipMember,
    openInbox: Boolean,
    onInboxOpened: () -> Unit
) {
    val invite = session.vipInvite
    var section by remember(self.id) { mutableStateOf(AdminSection.Overview) }
    var overview by remember(self.id) { mutableStateOf<VipOverview?>(null) }
    var member by remember(self.id) { mutableStateOf<VipMember?>(null) }
    var audit by remember(self.id) { mutableStateOf<List<VipAudit>?>(null) }
    var action by remember(self.id) { mutableStateOf<AdminAction?>(null) }
    var failure by remember(self.id) { mutableStateOf("") }
    var notice by remember(self.id) { mutableStateOf("") }
    var refresh by remember(self.id) { mutableIntStateOf(0) }
    val owner = self.role == "owner"
    val colors = MaterialTheme.colorScheme

    LaunchedEffect(openInbox) {
        if (openInbox) {
            section = AdminSection.Support
            onInboxOpened()
        }
    }
    LaunchedEffect(invite, section, refresh) {
        failure = ""
        try {
            when (section) {
                AdminSection.Overview -> overview = VipAccounts.overview(invite)
                AdminSection.Audit -> audit = VipAccounts.audit(invite)
                else -> Unit
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failure = e.localizedMessage ?: "Ошибка загрузки"
        }
    }

    action?.let { task ->
        AdminActionDialog(invite, task, if (task == AdminAction.Search) null else member.takeIf { section == AdminSection.People },
            dismiss = { action = null }) { result ->
            member = result
            action = null
            section = AdminSection.People
            notice = if (task == AdminAction.Search) "" else "Изменения сохранены"
        }
    }

    Column(Modifier.fillMaxSize()) {
        key(section) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(ReMeshIcons.Security, null, tint = colors.primary)
                    Column(Modifier.weight(1f)) {
                        Text("ReMesh Admin", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(self.displayRole, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    if (section == AdminSection.Overview || section == AdminSection.Audit) {
                        IconButton(onClick = { refresh++ }) { Icon(ReMeshIcons.Refresh, "Обновить данные") }
                    }
                }
                if (failure.isNotBlank()) Text(failure, color = colors.error)
                when (section) {
                    AdminSection.Overview -> {
                        overview?.let { data -> AdminMetrics(data) }
                            ?: if (failure.isBlank()) LinearProgressIndicator(Modifier.fillMaxWidth()) else Unit
                        Text("Быстрые действия", style = MaterialTheme.typography.titleMedium)
                        val actions = listOf(AdminAction.Grant, AdminAction.Search) +
                            if (owner) listOf(AdminAction.Bonus, AdminAction.Reset) else emptyList()
                        actions.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pair.forEach { task -> AdminButton(task, Modifier.weight(1f)) { action = task } }
                            }
                        }
                        overview?.let { data -> AdminUsage(data) }
                    }
                    AdminSection.People -> {
                        AdminButton(AdminAction.Search, Modifier.fillMaxWidth()) { action = AdminAction.Search }
                        if (notice.isNotBlank()) Text(notice, color = colors.primary)
                        member?.let { target ->
                            AdminCard {
                                Text(target.id, style = MaterialTheme.typography.titleLarge)
                                Text("${target.displayRole} · ${target.displayPlan}")
                                if (target.banned) Text("Аккаунт заблокирован", color = colors.error)
                                Text("${vipNumber(target.dailyRemaining)} из ${vipNumber(target.dailyLimit)} токенов в сутки")
                                if (target.expires > 0 && target.expires < 4102444800L) {
                                    Text("Подписка до ${adminDate(target.expires)}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            val canManage = target.role == "user" || (owner && target.role == "admin")
                            if (canManage) {
                                if (!target.banned) {
                                    AdminButton(AdminAction.Grant) { action = AdminAction.Grant }
                                    AdminButton(AdminAction.Revoke) { action = AdminAction.Revoke }
                                }
                                val moderation = if (target.banned) AdminAction.Unban else AdminAction.Ban
                                AdminButton(moderation) { action = moderation }
                            }
                            if (owner && !target.banned && target.role != "owner") {
                                val roleChange = if (target.role == "admin") AdminAction.Demote else AdminAction.Promote
                                AdminButton(roleChange) { action = roleChange }
                            }
                            if (owner && !target.banned && target.expires > System.currentTimeMillis() / 1000) {
                                AdminButton(AdminAction.Bonus) { action = AdminAction.Bonus }
                                AdminButton(AdminAction.Reset) { action = AdminAction.Reset }
                            }
                        } ?: Text("ID можно скопировать в настройках профиля ReMesh.", color = colors.onSurfaceVariant)
                    }
                    AdminSection.Support -> AdminSupportInbox(invite)
                    AdminSection.Audit -> {
                        val events = audit
                        if (events == null && failure.isBlank()) LinearProgressIndicator(Modifier.fillMaxWidth())
                        else if (events?.isEmpty() == true) Text("Действий пока нет.")
                        events.orEmpty().forEach {
                            AdminCard {
                                Text(AdminAction.entries.find { action -> action.key == it.action }?.title ?: it.action,
                                    style = MaterialTheme.typography.titleSmall)
                                Text("${it.actor} → ${it.target}", style = MaterialTheme.typography.bodyMedium)
                                Text(adminDate(it.at), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider()
        NavigationBar(containerColor = colors.surfaceContainer, windowInsets = WindowInsets(0, 0, 0, 0)) {
            AdminSection.entries.forEach { item ->
                NavigationBarItem(selected = section == item, onClick = { section = item },
                    icon = { Icon(item.icon, null) }, label = { Text(item.title, maxLines = 1) })
            }
        }
    }
}

private fun adminDate(epoch: Long) = Instant.ofEpochSecond(epoch).atZone(ZoneId.systemDefault())
    .format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))

@Composable
internal fun AdminCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape((LocalUiCustomization.current.radius ?: 20).dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp), content = content)
    }
}

@Composable
private fun AdminButton(action: AdminAction, modifier: Modifier = Modifier.fillMaxWidth(), run: () -> Unit) {
    FilledTonalButton(onClick = run, modifier = modifier.heightIn(min = 50.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
        shape = RoundedCornerShape((LocalUiCustomization.current.radius ?: 20).dp)) {
        Icon(action.icon, null, Modifier.size(17.dp))
        Spacer(Modifier.width(6.dp))
        Text(action.title, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun AdminMetrics(data: VipOverview) {
    val colors = MaterialTheme.colorScheme
    val tokens = data.days.lastOrNull()?.tokens
    val format = remember { java.text.NumberFormat.getIntegerInstance(java.util.Locale.forLanguageTag("ru-RU")) }
    val metrics = listOf(
        Triple(ReMeshIcons.Groups, vipNumber(data.accounts), "Аккаунты"),
        Triple(ReMeshIcons.CreditCard, vipNumber(data.subscriptions), "Активные подписки"),
        Triple(ReMeshIcons.Inbox, vipNumber(data.pending), "Ожидают ответа"),
        Triple(ReMeshIcons.TrendingUp, tokens?.let(format::format) ?: "—", "Токены сегодня")
    )
    metrics.chunked(2).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { (icon, value, label) ->
                Box(Modifier.weight(1f)) {
                    AdminCard {
                        Icon(icon, null, Modifier.size(19.dp), tint = colors.primary)
                        Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                        Text(label, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminUsage(data: VipOverview) {
    val colors = MaterialTheme.colorScheme
    val format = remember { java.text.NumberFormat.getIntegerInstance(java.util.Locale.forLanguageTag("ru-RU")) }
    AdminCard {
        Text("Использование ИИ", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("Токены DeepSeek за 7 дней · UTC", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        val peak = data.days.mapNotNull { it.tokens }.maxOrNull()?.coerceAtLeast(1) ?: 1
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            data.days.forEachIndexed { index, day ->
                val amount = day.tokens
                val description = "${day.date}, ${amount?.let(format::format) ?: "нет данных"}"
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = description },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.fillMaxWidth().height(94.dp), contentAlignment = Alignment.BottomCenter) {
                        Box(Modifier.fillMaxWidth().height(if (amount == null) 2.dp else (94 * amount.toFloat() / peak).coerceAtLeast(3f).dp)
                            .background(if (amount == null) colors.outlineVariant
                                else if (index == data.days.lastIndex) colors.primary else colors.primary.copy(alpha = .58f),
                                RoundedCornerShape(6.dp)))
                    }
                    Text(day.date.takeLast(2), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
            }
        }
        if (data.days.all { it.tokens == null }) Text("Данные появятся после первого запроса к ИИ.",
            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun AdminActionDialog(invite: String, action: AdminAction, existing: VipMember?, dismiss: () -> Unit, done: (VipMember) -> Unit) {
    var id by remember { mutableStateOf(existing?.id.orEmpty()) }
    var target by remember { mutableStateOf(existing) }
    var plan by remember { mutableStateOf("pro") }
    var tokens by remember { mutableStateOf("5000") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = { if (!busy) dismiss() },
        title = { Text(action.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (target == null) {
                    Text("Попросите пользователя скопировать ID в настройках профиля ReMesh.")
                    OutlinedTextField(id, { id = it.trim().lowercase().take(12); error = "" },
                        label = { Text("ID ReMesh") }, singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
                } else {
                    Text("${target?.id} · ${target?.displayPlan}", style = MaterialTheme.typography.titleSmall)
                    when (action) {
                        AdminAction.Grant -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(plan == "pro", { plan = "pro" }, { Text("Про") })
                                FilterChip(plan == "ultra", { plan = "ultra" }, { Text("Ультра") })
                            }
                            Text(if (plan == "pro") "30 дней · 28 000 токенов в сутки" else "30 дней · 68 000 токенов в сутки")
                            Text("Новая подписка заменит текущую.")
                        }
                        AdminAction.Bonus -> OutlinedTextField(tokens, { tokens = it.filter { c -> c in '0'..'9' }.take(7) },
                            label = { Text("Токены до дневного сброса") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        AdminAction.Reset -> Text("Восстановить базовый остаток на сегодня?")
                        AdminAction.Ban -> Text("Аккаунт потеряет доступ к ИИ и поддержке ReMesh. Данные профиля сохранятся.")
                        else -> Text("Применить действие к этому аккаунту?")
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && id.matches(Regex("[0-9a-f]{12}")) &&
                    (target == null || action != AdminAction.Bonus || (tokens.toIntOrNull() ?: 0) in 1..1000000),
                onClick = {
                    busy = true
                    error = ""
                    scope.launch {
                        try {
                            if (target == null) {
                                val found = VipAccounts.manage(invite, id, "lookup")
                                if (action == AdminAction.Search) done(found) else target = found
                            } else {
                                done(VipAccounts.manage(invite, id, action.key, plan, tokens = tokens.toIntOrNull() ?: 0))
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = e.localizedMessage ?: "Ошибка запроса"
                        } finally {
                            busy = false
                        }
                    }
                }
            ) { Text(if (target == null) "Найти" else "Подтвердить") }
        },
        dismissButton = { TextButton(onClick = dismiss, enabled = !busy) { Text("Отмена") } }
    )
}
