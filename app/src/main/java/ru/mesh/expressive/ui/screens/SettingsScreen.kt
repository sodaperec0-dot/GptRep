package ru.mesh.expressive.ui.screens

import ru.mesh.expressive.ui.components.MeshScrollableTabs

import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.data.remote.bundledReleaseNotes
import ru.mesh.expressive.data.remote.isMajorRelease
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.material3.*
import ru.mesh.expressive.ui.components.MeshButton as Button
import ru.mesh.expressive.ui.components.MeshFilledTonalButton as FilledTonalButton
import ru.mesh.expressive.ui.components.MeshOutlinedButton as OutlinedButton
import ru.mesh.expressive.ui.components.MeshTextButton as TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ru.mesh.expressive.data.remote.VipAccounts
import ru.mesh.expressive.data.remote.VipMember
import ru.mesh.expressive.service.SupportNotifications
import ru.mesh.expressive.ui.theme.*
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: MeshMainViewModel,
    isMonetEnabled: Boolean,
    onToggleMonet: (Boolean) -> Unit,
    onNavigateToAuth: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val profile by viewModel.studentProfile.collectAsState()
    var accessRefresh by remember { mutableIntStateOf(0) }
    val vipSession = viewModel.sessionManager
    val vipCredential = vipSession.vipInvite
    val vipProfile = vipSession.vipHistoryScope
    var showRecovery by remember(vipProfile) { mutableStateOf(false) }
    if (showRecovery) ReMeshRecoveryDialog(vipSession, { accessRefresh++ }) { showRecovery = false }
    var identity by remember(vipCredential, vipProfile) { mutableStateOf<VipMember?>(null) }
    val adminIdentity = identity?.takeIf { it.canAdminister }
    val openAdminInbox by SupportNotifications.openInbox.collectAsState()
    var showSupport by remember(vipProfile) { mutableStateOf(false) }
    var registering by remember(vipProfile) { mutableStateOf(false) }
    val settingsScope = rememberCoroutineScope()
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) accessRefresh++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(vipCredential, vipProfile, accessRefresh) {
        if (vipCredential.isNotBlank()) {
            while (true) {
                try {
                    identity = VipAccounts.me(vipCredential)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Keep the last known ID available. Server operations always recheck rights.
                }
                kotlinx.coroutines.delay(30_000)
            }
        }
    }
    if (showSupport) UserSupportDialog(vipSession, { accessRefresh++ }) { showSupport = false }
    var teacherPreview by remember { mutableStateOf(false) }
    if (teacherPreview) TeacherPreview(viewModel.sessionManager) { teacherPreview = false }
    var showVip by remember { mutableStateOf(false) }
    if (showVip) SubscriptionsDialog(viewModel.sessionManager, viewModel) { showVip = false; accessRefresh++ }
    var showStudio by rememberSaveable { mutableStateOf(false) }
    var studioInitial by rememberSaveable { mutableStateOf<StudioSection?>(null) }
    if (showStudio) AuroraUiStudio(viewModel, isMonetEnabled, onToggleMonet, initial = studioInitial) { showStudio = false; studioInitial = null }
    var showModsDialog by rememberSaveable { mutableStateOf(false) }
    if (showModsDialog) {
        ReMeshModsDialog(
            viewModel = viewModel,
            onNavigate = { tab ->
                showModsDialog = false
                viewModel.selectTab(tab)
            },
            onDismiss = { showModsDialog = false }
        )
    }
    val scheduleTimeline by viewModel.scheduleTimeline.collectAsState()
    val fullScreenDetails by viewModel.fullScreenDetails.collectAsState()
    val isCompactSchedule by viewModel.isCompactSchedule.collectAsState()
    val showWeightedGpa by viewModel.showWeightedGpa.collectAsState()
    val hideCompletedQuests by viewModel.hideCompletedQuests.collectAsState()
    val enableSpringPhysics by viewModel.enableSpringPhysics.collectAsState()
    val hideEmptyScheduleDays by viewModel.hideEmptyScheduleDays.collectAsState()
    val hideExtraActivities by viewModel.hideExtraActivities.collectAsState()
    val gpaTargetScore by viewModel.gpaTargetScore.collectAsState()
    val autoRefreshMinutes by viewModel.autoRefreshMinutes.collectAsState()
    val gamification by viewModel.gamificationProfile.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val classicUiEnabled by viewModel.classicUiEnabled.collectAsState()
    val studyPeriodMode by viewModel.studyPeriodMode.collectAsState()
    val hideCompletedHomework by viewModel.hideCompletedHomework.collectAsState()
    val bypassVpnForNetwork by viewModel.bypassVpnForNetwork.collectAsState()
    val hasUnseenRelease by viewModel.hasUnseenRelease.collectAsState()
    val majorRelease = remember(context.resources) {
        val version = ru.mesh.expressive.BuildConfig.VERSION_NAME
        context.resources.openRawResource(ru.mesh.expressive.R.raw.remesh_release_notes).bufferedReader().use {
            bundledReleaseNotes(it.readText(), version).any { release -> release.tagName == "v$version" && release.isMajorRelease() }
        }
    }
    val notifyConfig by viewModel.marksNotifyConfig.collectAsState()

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.updateMarksNotifyConfig(context) { it.copy(enabled = true) }
        } else {
            Toast.makeText(context, "Разрешение на уведомления не выдано", Toast.LENGTH_SHORT).show()
        }
    }

    var showTokenDialog by remember { mutableStateOf(false) }
    var showResetConfirmDialog by remember { mutableStateOf(false) }
    var showClassInfoDialog by remember { mutableStateOf(false) }
    var showAvatarDialog by remember { mutableStateOf(false) }
    var isAvatarLoading by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            try {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                if (bytes != null && bytes.isNotEmpty()) {
                    isAvatarLoading = true
                    viewModel.uploadAvatar(bytes, "avatar.jpg") {
                        isAvatarLoading = false
                    }
                }
            } catch (_: Exception) {
                isAvatarLoading = false
            }
        }
    }

    val settingsTabs = remember(adminIdentity?.role) {
        listOf(
            "GENERAL" to "Общее",
            "UPDATES" to "Обновления",
            "APPEARANCE" to "Оформление",
            "STUDY" to "Учёба",
            "NOTIFICATIONS" to "Уведомления"
        ) + if (adminIdentity != null) listOf("ADMIN" to "Администрация ReMesh") else emptyList()
    }
    var selectedTabKey by rememberSaveable { mutableStateOf("GENERAL") }
    LaunchedEffect(openAdminInbox, adminIdentity?.id) {
        if (openAdminInbox && adminIdentity != null) selectedTabKey = "ADMIN"
    }
    var showInstalledNotes by rememberSaveable { mutableStateOf(false) }
    val selectedSettingsTab = settingsTabs.firstOrNull { it.first == selectedTabKey } ?: settingsTabs.first()

    var settingsQuery by rememberSaveable { mutableStateOf("") }
    val requested by viewModel.settingTarget.collectAsState()
    LaunchedEffect(requested) {
        requested?.let {
            when (it) {
                "Безопасность" -> if (vipProfile != null) showRecovery = true
                "Подписки" -> showVip = true
                else -> settingsQuery = it
            }
            viewModel.settingTarget.value = null
        }
    }
    val query = settingsQuery.trim()
    val switches = studySettings(viewModel).filter { (it.title + " " + it.words).contains(query,true) }
    val tabMatches = settingsTabs.filter { it.second.contains(query, ignoreCase = true) }
    val studioMatches = StudioSection.entries.filter { item ->
        (listOf(item.title, item.detail) + item.options.map { it.title }).any { it.contains(query, ignoreCase = true) }
    }
    Column(
        modifier = Modifier.fillMaxSize()
    ) {
        OutlinedTextField(settingsQuery, { settingsQuery = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            singleLine = true, label = { Text("Поиск разделов настроек") }, leadingIcon = { Icon(ReMeshIcons.Search, null) },
            trailingIcon = { if (query.isNotEmpty()) IconButton({ settingsQuery = "" }) { Icon(ReMeshIcons.Close, "Очистить") } })
        if (query.isNotEmpty()) {
            LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                switches.forEach { option -> item(key = option.title) {
                val checked by option.state.collectAsState()
                SettingsToggleRow(icon = ReMeshIcons.School, title = option.title, subtitle = option.words,
                    isChecked = checked, onCheckedChange = option.change)
            } }
            tabMatches.forEach { (key, name) -> item(key = "tab_$key") {
                    SettingsActionRow(icon = ReMeshIcons.Settings, title = name, subtitle = "Раздел настроек", onClick = { selectedTabKey = key; settingsQuery = "" })
                } }
                studioMatches.forEach { section -> item(key = "studio_${section.name}") {
                    SettingsActionRow(icon = section.icon, title = section.title, subtitle = section.detail, onClick = { studioInitial = section; showStudio = true; settingsQuery = "" })
                } }
                if (switches.isEmpty() && tabMatches.isEmpty() && studioMatches.isEmpty()) item { Text("Разделы не найдены") }
            }
            return@Column
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            MeshScrollableTabs(settingsTabs.indexOf(selectedSettingsTab).coerceAtLeast(0)) {
                settingsTabs.forEach { tab ->
                    Tab(selected = selectedSettingsTab == tab, onClick = { selectedTabKey = tab.first }, text = { Text(tab.second, maxLines = 1) })
                }
            }
        }

        if (selectedSettingsTab.first == "ADMIN" && adminIdentity != null) {
            AdministrationScreen(vipSession, adminIdentity, openAdminInbox) { SupportNotifications.openInbox.value = false }
        } else if (selectedSettingsTab.first == "UPDATES") {
            ReleaseUpdatesScreen(viewModel, showInstalledNotes) {
                showInstalledNotes = !showInstalledNotes
                if (showInstalledNotes) viewModel.markReleaseSeen()
            }
        } else LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(meshSectionGap),
            contentPadding = PaddingValues(top = 12.dp, bottom = 16.dp)
        ) {
        if (selectedSettingsTab.first == "GENERAL") {
        if (ru.mesh.expressive.BuildConfig.TEACHER_DIAGNOSTICS) item(key = "teacher_diagnostic") {
            SettingsActionRow(icon = ReMeshIcons.MenuBook, title = "ReMesh Teacher · диагностика",
                subtitle = "Проверка профилей и демо журнала", onClick = { teacherPreview = true })
        }
        if (hasUnseenRelease) {
            item(key = "whats_new_shortcut") {
                ExpressiveSegmentedCard(index = 0, count = 1) {
                    SettingsActionRow(
                        icon = ReMeshIcons.Star,
                        title = "Что нового",
                        subtitle = if (majorRelease) "Крупное обновление ReMesh" else "Изменения в ReMesh ${ru.mesh.expressive.BuildConfig.VERSION_NAME}",
                        accentIcon = true,
                        onClick = {
                            showInstalledNotes = true
                            selectedTabKey = "UPDATES"
                            viewModel.markReleaseSeen()
                        }
                    )
                }
            }
        }
        item(key = "appearance_shortcut") {
            MeshAppearanceShortcut(onClick = { showStudio = true })
        }
        // 1. Account & Profile Card (M3 Expressive Segmented Hero)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 6.dp, bottomEnd = 6.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .clickable { showAvatarDialog = true }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .align(Alignment.Center)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                if (!profile.avatarUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = profile.avatarUrl,
                                        contentDescription = "Аватар",
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                } else {
                                    val initials = "${profile.firstName.firstOrNull() ?: 'М'}${profile.lastName.firstOrNull() ?: 'Э'}"
                                    Text(
                                        text = initials,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                shadowElevation = 2.dp,
                                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.surfaceContainerHigh),
                                modifier = Modifier
                                    .size(22.dp)
                                    .align(Alignment.BottomEnd)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = ReMeshIcons.PhotoCamera,
                                        contentDescription = "Сменить аватар",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(14.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (viewModel.isLoggedIn) "${profile.firstName} ${profile.lastName}" else "Демо-режим",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (viewModel.isLoggedIn) "${profile.className} • ${profile.schoolName}" else "Локальные демо-данные",
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        ru.mesh.expressive.ui.components.ExpressiveIconButton(
                            tooltipText = if (viewModel.isLoggedIn) "Выйти из аккаунта" else "Войти",
                            onClick = {
                                if (viewModel.isLoggedIn) {
                                    viewModel.logout()
                                } else {
                                    onNavigateToAuth()
                                }
                            },
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(
                                imageVector = if (viewModel.isLoggedIn) ReMeshIcons.Logout else ReMeshIcons.Login,
                                contentDescription = if (viewModel.isLoggedIn) "Выйти" else "Войти",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // Нижний сегмент: быстрые действия профиля в стиле M3 Connected Group
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Surface(
                        onClick = { showAvatarDialog = true },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(
                            topStart = 6.dp,
                            topEnd = 6.dp,
                            bottomStart = 24.dp,
                            bottomEnd = if (viewModel.isLoggedIn) 6.dp else 24.dp
                        ),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(ReMeshIcons.PhotoCamera, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Аватар", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }

                    if (viewModel.isLoggedIn) {
                        Surface(
                            onClick = { showClassInfoDialog = true },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(ReMeshIcons.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Класс", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                        }

                        Surface(
                            onClick = { showTokenDialog = true },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 6.dp, bottomEnd = 24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(ReMeshIcons.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Токен", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        if (vipCredential.isNotBlank()) item(key = "remesh_id") {
            SettingsActionRow(icon = ReMeshIcons.AccountCircle, title = "ID ReMesh",
                subtitle = identity?.let { if (it.banned) "${it.id} · заблокирован" else "${it.id} · нажмите, чтобы скопировать" } ?: "Обновить ID ReMesh",
                onClick = {
                    val current = identity
                    if (current != null) {
                        clipboardManager.setText(AnnotatedString(current.id))
                        Toast.makeText(context, "ID ReMesh скопирован", Toast.LENGTH_SHORT).show()
                    } else accessRefresh++
                })
        }

        item(key = "remesh_recovery") {
            SettingsActionRow(icon = ReMeshIcons.Key, title = "Восстановление ReMesh ID",
                subtitle = if (vipCredential.isBlank()) "Подключить прежний аккаунт по коду"
                    else "Сохранить код на случай переустановки",
                onClick = { if (!registering && vipProfile != null) showRecovery = true })
        }

        item(key = "remesh_support") {
                SettingsActionRow(icon = ReMeshIcons.Comment, title = "Написать в поддержку",
                    subtitle = "Отправить обращение и прочитать ответ", onClick = { showSupport = true })
        }
        item(key = "general_mod_settings") {
            ru.mesh.expressive.ui.components.ModSettingsSection(
                section = "GENERAL",
                onOpenMod = { showModsDialog = true }
            )
        }

        } // end GENERAL top

        if (selectedSettingsTab.first == "APPEARANCE") {
            item(key = "appearance_studio") {
                SettingsActionRow(icon = ReMeshIcons.Palette, title = "ReMesh UI Studio",
                    subtitle = "Темы, навигация, фоны и виджеты",
                    onClick = { showStudio = true })
            }
            item(key = "appearance_mods") {
                SettingsActionRow(
                    icon = ReMeshIcons.Widgets,
                    title = "Пользовательские модификации",
                    subtitle = "Каталог GitHub и моды .remeshmod (JS, шейдеры, эко-режим)",
                    onClick = { showModsDialog = true }
                )
            }
            item(key = "appearance_mod_settings") {
                ru.mesh.expressive.ui.components.ModSettingsSection(
                    section = "APPEARANCE",
                    onOpenMod = { showModsDialog = true }
                )
            }
            item(key = "appearance_transitions") {
                val uiSpec by viewModel.uiCustomization.collectAsState()
                val currentStyle = uiSpec[ru.mesh.expressive.ui.theme.UiOption.TRANSITION_STYLE]
                val styleHint = when (currentStyle) {
                    1 -> "Мягкое растворение и лёгкий сдвиг без масштабирования"
                    2 -> "Короткие мгновенные переходы без пружинных хвостов"
                    3 -> "Переключение вкладок, дней и диалогов без анимации"
                    else -> "Глубина, параллакс, каскад и hero-раскрытие карточек"
                }
                ru.mesh.expressive.ui.components.MeshCard(Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(ReMeshIcons.TouchApp, null, tint = MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "Переходы экранов",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    styleHint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ru.mesh.expressive.ui.theme.UiOption.TRANSITION_STYLE.choices.forEachIndexed { idx, label ->
                                FilterChip(
                                    selected = currentStyle == idx,
                                    onClick = {
                                        viewModel.setUiCustomization(
                                            uiSpec.update(ru.mesh.expressive.ui.theme.UiOption.TRANSITION_STYLE, idx)
                                        )
                                    },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                }
            }
        }

        if (selectedSettingsTab.first == "STUDY") {
        item(key = "study_mod_settings") {
            ru.mesh.expressive.ui.components.ModSettingsSection(
                section = "STUDY",
                onOpenMod = { showModsDialog = true }
            )
        }
        // Section: Расписание и Домашние задания
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SettingsSectionHeader("Расписание и Задания")
                SettingsToggleRow(
                    icon = ReMeshIcons.Schedule,
                    title = "Шкала учебного дня",
                    subtitle = "Время начала, перемены и текущий урок",
                    isChecked = scheduleTimeline,
                    onCheckedChange = viewModel::setScheduleTimeline
                )
                ExpressiveSegmentedCard(index = 0, count = 4) {
                    SettingsToggleRow(
                        icon = ReMeshIcons.ViewAgenda,
                        title = "Компактный вид расписания",
                        subtitle = "Уменьшенные карточки уроков для плотного отображения",
                        isChecked = isCompactSchedule,
                        onCheckedChange = { viewModel.toggleCompactSchedule(it) }
                    )
                }
                ExpressiveSegmentedCard(index = 1, count = 4) {
                    SettingsToggleRow(
                        icon = ReMeshIcons.EventBusy,
                        title = "Скрывать пустые дни",
                        subtitle = "Не показывать в полоске дни без запланированных уроков",
                        isChecked = hideEmptyScheduleDays,
                        onCheckedChange = { viewModel.toggleHideEmptyScheduleDays(it) }
                    )
                }
                ExpressiveSegmentedCard(index = 2, count = 4) {
                    SettingsToggleRow(
                        icon = ReMeshIcons.FilterListOff,
                        title = "Скрывать кружки и внеурочку",
                        subtitle = "Скрыть доп. образование (AE) и внеурочную деятельность (EC)",
                        isChecked = hideExtraActivities,
                        onCheckedChange = { viewModel.toggleHideExtraActivities(it) }
                    )
                }
                ExpressiveSegmentedCard(index = 3, count = 4) {
                    SettingsToggleRow(
                        icon = ReMeshIcons.CheckCircleOutline,
                        title = "Скрывать сделанную домашку",
                        subtitle = "Не показывать уже выполненные домашние задания в списке",
                        isChecked = hideCompletedHomework,
                        onCheckedChange = { viewModel.toggleHideCompletedHomework(it) }
                    )
                }
            }
        }

        // 4. Section: Оценки и Успеваемость
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SettingsSectionHeader("Оценки и Цели успеваемости")
                ExpressiveSegmentedCard(index = 0, count = 3) {
                    SettingsToggleRow(
                        icon = ReMeshIcons.Calculate,
                        title = "Средневзвешенный балл",
                        subtitle = "Учитывать коэффициенты веса контрольных и экзаменов",
                        isChecked = showWeightedGpa,
                        accentIcon = true,
                        onCheckedChange = { viewModel.toggleShowWeightedGpa(it) }
                    )
                }
                ExpressiveSegmentedCard(index = 1, count = 3) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SettingsIconBadge(icon = ReMeshIcons.CalendarMonth)
                        Spacer(modifier = Modifier.width(14.dp))
                        Column {
                            Text("Оценочные периоды", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text("Автоопределение по API МЭШ или ручной выбор", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    val periodOptions = remember {
                        listOf(
                            "AUTO" to "Авто",
                            "SEMESTERS" to "Полугодия",
                            "QUARTERS" to "Четверти",
                            "TRIMESTERS" to "Триместры",
                            "MODULES" to "Модули"
                        )
                    }
                    val selectedPair = periodOptions.find { it.first == studyPeriodMode } ?: periodOptions.first()
                    ru.mesh.expressive.ui.components.M3ConnectedButtonGroup(
                        items = periodOptions,
                        selectedItem = selectedPair,
                        onItemSelected = { viewModel.setStudyPeriodMode(it.first) },
                        label = { it.second },
                        scrollable = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                ExpressiveSegmentedCard(index = 2, count = 3) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SettingsIconBadge(icon = ReMeshIcons.Grade)
                            Spacer(modifier = Modifier.width(14.dp))
                            Text("Целевой средний балл", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        }
                        Text(
                            text = String.format(java.util.Locale.US, "%.2f", gpaTargetScore),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = gpaTargetScore,
                        onValueChange = { viewModel.setGpaTargetScore((it * 100).roundToInt() / 100f) },
                        valueRange = 4.00f..5.00f,
                        steps = 9
                    )
                }
            }
        }

        // 5. Section: Звезды и Автоматизация
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SettingsSectionHeader("Звезды и Автоматизация")
                ExpressiveSegmentedCard(index = 0, count = 2) {
                    SettingsToggleRow(
                        icon = ReMeshIcons.Star,
                        title = "Режим бесконечных звезд",
                        subtitle = "Разблокирует все визуальные награды профиля (Dev)",
                        isChecked = gamification.infiniteStarsOverride,
                        onCheckedChange = { viewModel.toggleInfiniteStars(it) }
                    )
                }
                ExpressiveSegmentedCard(index = 1, count = 2) {
                    SettingsToggleRow(
                        icon = ReMeshIcons.CheckCircleOutline,
                        title = "Скрывать сданные задания",
                        subtitle = "Оставлять в списке только активные задания за звезды",
                        isChecked = hideCompletedQuests,
                        onCheckedChange = { viewModel.toggleHideCompletedQuests(it) }
                    )
                }
            }
        }

        } // end STUDY

        if (selectedSettingsTab.first == "NOTIFICATIONS") {
        // 5.5. Section: Уведомления об оценках
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SettingsSectionHeader("Уведомления об оценках")
                ExpressiveSegmentedCard(index = 0, count = 1) {
                    SettingsToggleRow(
                        icon = ReMeshIcons.NotificationsActive,
                        title = "Уведомления об оценках",
                        subtitle = "Фоновый мониторинг выставления, исправлений и точек",
                        isChecked = notifyConfig.enabled,
                        accentIcon = true,
                        onCheckedChange = { enable ->
                            if (enable && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                                !ru.mesh.expressive.util.MarksNotificationManager.hasNotificationPermission(context)
                            ) {
                                notifPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                viewModel.updateMarksNotifyConfig(context) { it.copy(enabled = enable) }
                            }
                        }
                    )
                }
            }
        }

        if (notifyConfig.enabled) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SettingsSectionHeader("События")
                    ExpressiveSegmentedCard(index = 0, count = 6) {
                        SettingsToggleRow(
                            icon = ReMeshIcons.AddTask,
                            title = "Новые оценки",
                            subtitle = "При выставлении новой оценки в журнал",
                            isChecked = notifyConfig.notifyNew,
                            onCheckedChange = { v -> viewModel.updateMarksNotifyConfig(context) { it.copy(notifyNew = v) } }
                        )
                    }
                    ExpressiveSegmentedCard(index = 1, count = 6) {
                        SettingsToggleRow(
                            icon = ReMeshIcons.EditNote,
                            title = "Исправления и изменения",
                            subtitle = "Когда оценка изменена или закрыта точка (2. → 5*)",
                            isChecked = notifyConfig.notifyChanged,
                            onCheckedChange = { v -> viewModel.updateMarksNotifyConfig(context) { it.copy(notifyChanged = v) } }
                        )
                    }
                    ExpressiveSegmentedCard(index = 2, count = 6) {
                        SettingsToggleRow(
                            icon = ReMeshIcons.FiberManualRecord,
                            title = "Выставление точки",
                            subtitle = "Уведомлять о новой точке и дате её сдачи",
                            isChecked = notifyConfig.notifyPoint,
                            onCheckedChange = { v -> viewModel.updateMarksNotifyConfig(context) { it.copy(notifyPoint = v) } }
                        )
                    }
                    ExpressiveSegmentedCard(index = 3, count = 6) {
                        SettingsToggleRow(
                            icon = ReMeshIcons.Alarm,
                            title = "Истекающие точки",
                            subtitle = "Напоминание за 2 дня до дедлайна сдачи",
                            isChecked = notifyConfig.notifyPointExpiring,
                            onCheckedChange = { v -> viewModel.updateMarksNotifyConfig(context) { it.copy(notifyPointExpiring = v) } }
                        )
                    }
                    ExpressiveSegmentedCard(index = 4, count = 6) {
                        SettingsToggleRow(
                            icon = ReMeshIcons.Verified,
                            title = "Итоговые оценки",
                            subtitle = "При выставлении оценки за четверть или год",
                            isChecked = notifyConfig.notifyFinal,
                            onCheckedChange = { v -> viewModel.updateMarksNotifyConfig(context) { it.copy(notifyFinal = v) } }
                        )
                    }
                    ExpressiveSegmentedCard(index = 5, count = 6) {
                        SettingsToggleRow(
                            icon = ReMeshIcons.Cake,
                            title = "Дни рождения одноклассников",
                            subtitle = "Уведомлять в день рождения учеников класса",
                            isChecked = notifyConfig.notifyBirthdays,
                            onCheckedChange = { v -> viewModel.updateMarksNotifyConfig(context) { it.copy(notifyBirthdays = v) } }
                        )
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SettingsSectionHeader("Фильтр по баллам")
                    ExpressiveSegmentedCard(index = 0, count = 1) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(5, 4, 3, 2).forEach { markVal ->
                                val selected = markVal in notifyConfig.notifyValues
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        viewModel.updateMarksNotifyConfig(context) { cfg ->
                                            val updated = if (selected) cfg.notifyValues - markVal else cfg.notifyValues + markVal
                                            cfg.copy(notifyValues = updated)
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = "$markVal",
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                    },
                                    shape = PillShape,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SettingsSectionHeader("Формат и расписание")
                    ExpressiveSegmentedCard(index = 0, count = 5) {
                        SettingsToggleRow(
                            icon = ReMeshIcons.Subject,
                            title = "Детали работы и вес",
                            subtitle = "Показывать форму контроля, тему и вес оценки",
                            isChecked = notifyConfig.showDetails,
                            onCheckedChange = { v -> viewModel.updateMarksNotifyConfig(context) { it.copy(showDetails = v) } }
                        )
                    }
                    ExpressiveSegmentedCard(index = 1, count = 5) {
                        SettingsToggleRow(
                            icon = ReMeshIcons.TrendingUp,
                            title = "Сдвиг среднего балла",
                            subtitle = "Показывать изменение балла предмета (4.33 → 4.50)",
                            isChecked = notifyConfig.showGpaDelta,
                            onCheckedChange = { v -> viewModel.updateMarksNotifyConfig(context) { it.copy(showGpaDelta = v) } }
                        )
                    }
                    ExpressiveSegmentedCard(index = 2, count = 5) {
                        SettingsToggleRow(
                            icon = ReMeshIcons.NightsStay,
                            title = "Тихие часы (22:00 – 08:00)",
                            subtitle = "Не присылать уведомления ночью",
                            isChecked = notifyConfig.quietHours,
                            onCheckedChange = { v -> viewModel.updateMarksNotifyConfig(context) { it.copy(quietHours = v) } }
                        )
                    }
                    ExpressiveSegmentedCard(index = 3, count = 5) {
                        Text(
                            text = "Частота проверки ленты событий МЭШ",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        val intervals = remember {
                            listOf(1 to "1 м", 5 to "5 м", 15 to "15 м", 30 to "30 м")
                        }
                        val selectedInterval = intervals.find { it.first == notifyConfig.intervalMin } ?: intervals[1]
                        ru.mesh.expressive.ui.components.M3ConnectedButtonGroup(
                            items = intervals,
                            selectedItem = selectedInterval,
                            onItemSelected = { opt ->
                                viewModel.updateMarksNotifyConfig(context) { it.copy(intervalMin = opt.first) }
                            },
                            label = { it.second },
                            showCheckmark = false,
                            scrollable = false
                        )
                    }
                    ExpressiveSegmentedCard(index = 4, count = 5) {
                        FilledTonalButton(
                            onClick = {
                                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                                    !ru.mesh.expressive.util.MarksNotificationManager.hasNotificationPermission(context)
                                ) {
                                    notifPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    viewModel.sendTestMarksNotification(context)
                                    Toast.makeText(context, "Тестовое уведомление отправлено", Toast.LENGTH_SHORT).show()
                                }
                            },
                            shape = PillShape,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(ReMeshIcons.Notifications, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Отправить тестовое уведомление")
                        }
                    }
                }
            }
        }

        } // end NOTIFICATIONS

        if (selectedSettingsTab.first == "GENERAL") {
        // 6. Section: Синхронизация и обновления
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SettingsSectionHeader("Обновления и синхронизация")
                ExpressiveSegmentedCard(index = 0, count = 2) {
                    SettingsActionRow(
                        icon = ReMeshIcons.SystemUpdate,
                        title = "Обновления ReMesh",
                        subtitle = "Версия приложения и история релизов",
                        accentIcon = true,
                        onClick = { selectedTabKey = "UPDATES" }
                    )
                }
                ExpressiveSegmentedCard(index = 1, count = 2) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SettingsIconBadge(icon = ReMeshIcons.Sync)
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text("Период авто-обновления", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text("Интервал актуализации данных", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }

                        Surface(
                            shape = PillShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Text(
                                text = "$autoRefreshMinutes мин",
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    FilledTonalButton(
                        onClick = { viewModel.refreshData() },
                        modifier = Modifier.fillMaxWidth(),
                        shape = PillShape,
                        enabled = !isRefreshing
                    ) {
                        Icon(ReMeshIcons.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (isRefreshing) "Обновление..." else "Обновить данные сейчас")
                    }
                }
            }
        }

        // 7. Section: Помощь
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SettingsSectionHeader("Помощь")
                ExpressiveSegmentedCard(index = 0, count = 1) {
                    SettingsActionRow(icon = ReMeshIcons.School, title = "Подписки",
                        subtitle = "Pro · 299 ₽, Ultra · 699 ₽ / 30 дней", onClick = { showVip = true })
                    SettingsActionRow(
                        icon = ReMeshIcons.School,
                        title = "Обучение и подсказки",
                        subtitle = "Пройти интерактивный гид по приложению заново",
                        onClick = {
                            viewModel.restartOnboardingGuide()
                            viewModel.selectTab(ru.mesh.expressive.ui.viewmodel.MainTab.DASHBOARD)
                            Toast.makeText(context, "Интерактивный гид запущен", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            }
        }

        // 8. Section: Система и о приложении
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SettingsSectionHeader("Система")
                ExpressiveSegmentedCard(index = 0, count = 4) {
                    SettingsToggleRow(
                        icon = ReMeshIcons.VpnLock,
                        title = "Обход VPN для МЭШ",
                        subtitle = "Пускать запросы напрямую, чтобы МЭШ и Госуслуги работали при включённом VPN",
                        isChecked = bypassVpnForNetwork,
                        onCheckedChange = { viewModel.toggleBypassVpn(context, it) }
                    )
                }
                ExpressiveSegmentedCard(
                    index = 1,
                    count = 4,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.secondaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = ReMeshIcons.BugReport,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = "Логи диагностики",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Ошибки сети и сессии (ФИО скрыто)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        FilledTonalButton(
                            onClick = {
                                val dump = ru.mesh.expressive.util.RegionDiagnosticsLog.dump(viewModel.sessionManager)
                                clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(dump))
                                Toast.makeText(context, "Логи скопированы (ФИО скрыто)", Toast.LENGTH_SHORT).show()
                            },
                            shape = PillShape
                        ) {
                            Text("Скопировать")
                        }
                    }
                }
                ExpressiveSegmentedCard(
                    index = 2,
                    count = 4,
                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.errorContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = ReMeshIcons.DeleteSweep,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = "Очистка данных",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Text(
                                    text = "Выход и кэш или полный сброс",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        OutlinedButton(
                            onClick = { showResetConfirmDialog = true },
                            shape = PillShape,
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            )
                        ) {
                            Text("Очистить")
                        }
                    }
                }
                ExpressiveSegmentedCard(
                    index = 3,
                    count = 4,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                ) {
                    Text(
                        text = "ReMesh • v${ru.mesh.expressive.BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Material Design 3 Expressive • Open Source • Без трекеров и рекламы",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "semi vibecoded by gemini",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                }
            }
        }
        } // end GENERAL bottom
    }
    } // end Column

    if (showClassInfoDialog) {
        AlertDialog(
            onDismissRequest = { showClassInfoDialog = false },
            icon = { Icon(ReMeshIcons.School, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp)) },
            title = { Text("Параметры класса", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Класс: ${profile.className}", fontWeight = FontWeight.SemiBold)
                    Text("Class Unit ID: ${profile.classUnitId}", fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    Text("Class UID: ${profile.classUid}", fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    Text("Contingent GUID: ${profile.contingentGuid}", fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        clipboardManager.setText(AnnotatedString(profile.classUid))
                        Toast.makeText(context, "Class UID скопирован", Toast.LENGTH_SHORT).show()
                        showClassInfoDialog = false
                    },
                    shape = PillShape
                ) {
                    Text("Скопировать Class UID")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClassInfoDialog = false }) {
                    Text("Закрыть")
                }
            }
        )
    }

    if (showTokenDialog) {
        val token = viewModel.currentAuthToken.orEmpty()
        AlertDialog(
            onDismissRequest = { showTokenDialog = false },
            icon = { Icon(ReMeshIcons.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp)) },
            title = { Text("Активный токен МЭШ", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("Используется для прямого доступа к API:", style = MaterialTheme.typography.bodySmall)
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (token.length > 80) "${token.take(40)}...${token.takeLast(30)}" else token,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        clipboardManager.setText(AnnotatedString(token))
                        Toast.makeText(context, "Токен скопирован в буфер обмена", Toast.LENGTH_SHORT).show()
                        showTokenDialog = false
                    },
                    shape = PillShape
                ) {
                    Icon(ReMeshIcons.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Скопировать")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTokenDialog = false }) {
                    Text("Закрыть")
                }
            }
        )
    }

    if (showResetConfirmDialog) {
        var erasePersonal by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showResetConfirmDialog = false },
            title = { Text(if (erasePersonal) "Удалить личные данные?" else "Выйти и очистить кэш?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("ReMesh завершит сеанс и очистит сохранённую копию дневника. Данные в МЭШ останутся без изменений.")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = erasePersonal, onCheckedChange = { erasePersonal = it })
                        Text("Также сбросить настройки и личные данные всех профилей",
                            modifier = Modifier.clickable { erasePersonal = !erasePersonal })
                    }
                    if (erasePersonal) {
                        Text("Будут удалены личные заметки, напоминания, шаги ДЗ, личные отметки, разборы, история ИИ, данные входа в Social и настройки оформления. Восстановить их из МЭШ нельзя.",
                            color = MaterialTheme.colorScheme.error)
                    } else if (viewModel.sessionManager.temporaryStorage) {
                        Text("Защищённое хранилище недоступно. Новые заметки и настройки останутся только до завершения приложения.",
                            color = MaterialTheme.colorScheme.error)
                    } else {
                        Text("Заметки, личные отметки, шаги ДЗ и оформление сохранятся на устройстве.")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirmDialog = false
                        if (erasePersonal) viewModel.resetLocalData() else viewModel.logout()
                    },
                    shape = PillShape,
                    colors = ButtonDefaults.buttonColors(containerColor =
                        if (erasePersonal) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                ) {
                    Text(if (erasePersonal) "Удалить и сбросить" else "Выйти и очистить кэш")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirmDialog = false }) { Text("Отмена") }
            }
        )
    }

    if (showAvatarDialog) {
        AlertDialog(
            onDismissRequest = { if (!isAvatarLoading) showAvatarDialog = false },
            icon = {
                Icon(
                    imageVector = ReMeshIcons.Face,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp)
                )
            },
            title = {
                Text(
                    text = "Аватар профиля",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(110.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!profile.avatarUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = profile.avatarUrl,
                                contentDescription = "Аватар",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            val initials = "${profile.firstName.firstOrNull() ?: 'М'}${profile.lastName.firstOrNull() ?: 'Э'}"
                            Text(
                                text = initials,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (isAvatarLoading) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.5f)),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    modifier = Modifier.size(36.dp),
                                    strokeWidth = 3.dp
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = if (profile.firstName.isNotBlank()) "${profile.firstName} ${profile.lastName}" else "Ученик МЭШ",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (profile.className.isNotBlank()) "${profile.className} класс" else "Московская электронная школа",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(20.dp))

                    Button(
                        onClick = { photoPicker.launch("image/*") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = PillShape,
                        enabled = !isAvatarLoading
                    ) {
                        Icon(
                            imageVector = ReMeshIcons.PhotoCamera,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (profile.avatarUrl.isNullOrBlank()) "Загрузить фото" else "Сменить аватарку")
                    }

                    if (!profile.avatarUrl.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                isAvatarLoading = true
                                viewModel.deleteAvatar {
                                    isAvatarLoading = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = PillShape,
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            enabled = !isAvatarLoading
                        ) {
                            Icon(
                                imageVector = ReMeshIcons.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Удалить аватарку")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showAvatarDialog = false },
                    enabled = !isAvatarLoading
                ) {
                    Text("Закрыть")
                }
            }
        )
    }
}

@Composable
private fun SettingsSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp)
    )
}

@Composable
private fun ExpressiveSegmentedCard(
    index: Int,
    count: Int,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = if (LocalMeshModern.current) MaterialTheme.shapes.medium else segmentedItemShape(index, count),
        color = containerColor,
        border = if (LocalMeshModern.current) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)) else null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

@Composable
private fun SettingsIconBadge(
    icon: ImageVector,
    accent: Boolean = false
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (accent) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHighest
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (accent) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun SnowSettingsCard(
    viewModel: MeshMainViewModel,
    index: Int,
    count: Int
) {
    val isSnowEnabled by viewModel.isSnowEnabled.collectAsState()
    val snowMode by viewModel.snowMode.collectAsState()
    val snowOverCards by viewModel.snowOverCards.collectAsState()
    val snowShape by viewModel.snowShape.collectAsState()
    val snowCustomCount by viewModel.snowCustomCount.collectAsState()
    val snowCustomSpeed by viewModel.snowCustomSpeed.collectAsState()
    val snowCustomWind by viewModel.snowCustomWind.collectAsState()
    val snowCustomSize by viewModel.snowCustomSize.collectAsState()
    val snowAppearance by viewModel.snowAppearance.collectAsState()

    ExpressiveSegmentedCard(index = index, count = count) {
        SettingsToggleRow(
            icon = ReMeshIcons.AcUnit,
            title = "Снегопад",
            subtitle = "Снег, звёздная пыль и светящиеся частицы",
            isChecked = isSnowEnabled,
            accentIcon = true,
            onCheckedChange = { viewModel.toggleSnowEnabled(it) }
        )
        AnimatedVisibility(
            visible = isSnowEnabled,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Preview remains visible even when the main screen uses opaque cards.
                Box(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                    ru.mesh.expressive.ui.components.SnowfallOverlay(
                        mode = ru.mesh.expressive.shared.SnowProfile.fromKey(snowMode),
                        shape = ru.mesh.expressive.shared.SnowParticleShape.fromKey(snowShape),
                        customCount = snowCustomCount, customSpeed = snowCustomSpeed,
                        customWind = snowCustomWind, customSizeScale = snowCustomSize,
                        appearance = snowAppearance, preview = true,
                        modifier = Modifier.matchParentSize()
                    )
                    Text("Живой предпросмотр", Modifier.align(Alignment.BottomCenter).padding(10.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("До 500 частиц на основном экране, до 160 в шапке и до 150 в предпросмотре. В режиме фокуса, энергосбережения и при отключённых анимациях — статично, до 64 частиц.", style = MaterialTheme.typography.bodySmall)
                val snowOptions = remember { ru.mesh.expressive.shared.SnowProfile.entries.map { it.key to it.title } }
                val selectedSnowOption = snowOptions.find { it.first == snowMode } ?: snowOptions.first()
                ru.mesh.expressive.ui.components.M3ConnectedButtonGroup(
                    items = snowOptions,
                    selectedItem = selectedSnowOption,
                    onItemSelected = { viewModel.setSnowMode(it.first) },
                    label = { it.second },
                    showCheckmark = true,
                    scrollable = false,
                    vertical = true
                )
                val shapeOptions = remember { ru.mesh.expressive.shared.SnowParticleShape.entries.map { it.key to it.title } }
                val selectedShapeOption = shapeOptions.find { it.first == snowShape } ?: shapeOptions.first()
                ru.mesh.expressive.ui.components.M3ConnectedButtonGroup(
                    items = shapeOptions,
                    selectedItem = selectedShapeOption,
                    onItemSelected = { viewModel.setSnowShape(it.first) },
                    label = { it.second },
                    icon = { if (it.first == "SNOWFLAKE") ReMeshIcons.AcUnit else ReMeshIcons.Circle },
                    showCheckmark = true,
                    scrollable = false,
                    vertical = true
                )
                Text("Точная настройка выбранного режима", style = MaterialTheme.typography.titleSmall)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SnowSliderRow(
                            title = "Количество (до 500)",
                            valueText = "$snowCustomCount",
                            value = snowCustomCount.toFloat(),
                            valueRange = 10f..500f,
                            valueLabel = { "${it.roundToInt()}" },
                            onValueChange = { viewModel.setSnowCustomCount(it.roundToInt(), persist = false) },
                            onValueChangeFinished = { viewModel.persistSnowCustomSettings() }
                        )
                        SnowSliderRow(
                            title = "Скорость (минус — вверх)",
                            valueText = "${snowCustomSpeed.roundToInt()}",
                            value = snowCustomSpeed,
                            valueRange = -260f..260f,
                            valueLabel = { "${it.roundToInt()}" },
                            onValueChange = { viewModel.setSnowCustomSpeed(it, persist = false) },
                            onValueChangeFinished = { viewModel.persistSnowCustomSettings() }
                        )
                        SnowSliderRow(
                            title = "Ветер",
                            valueText = "${snowCustomWind.roundToInt()}",
                            value = snowCustomWind,
                            valueRange = -200f..200f,
                            valueLabel = { "${it.roundToInt()}" },
                            onValueChange = { viewModel.setSnowCustomWind(it, persist = false) },
                            onValueChangeFinished = { viewModel.persistSnowCustomSettings() }
                        )
                        SnowSliderRow(
                            title = "Размер частиц",
                            valueText = String.format(java.util.Locale.US, "%.1fx", snowCustomSize),
                            value = snowCustomSize,
                            valueRange = 0.3f..3.0f,
                            valueLabel = { String.format(java.util.Locale.US, "%.1fx", it) },
                            onValueChange = { viewModel.setSnowCustomSize((it * 10f).roundToInt() / 10f, persist = false) },
                            onValueChangeFinished = { viewModel.persistSnowCustomSettings() }
                        )
                        SnowSliderRow("Прозрачность", "${(snowAppearance.opacity * 100).roundToInt()}%", snowAppearance.opacity * 100, 10f..100f, { "${it.roundToInt()}%" }, { viewModel.setSnowAppearance(snowAppearance.copy(opacity = it / 100), false) }, viewModel::persistSnowCustomSettings)
                        SnowSliderRow("Покачивание", "${snowAppearance.sway.roundToInt()} dp", snowAppearance.sway, 0f..60f, { "${it.roundToInt()} dp" }, { viewModel.setSnowAppearance(snowAppearance.copy(sway = it), false) }, viewModel::persistSnowCustomSettings)
                        SnowSliderRow("Вращение", "${(snowAppearance.spin * 100).roundToInt()}%", snowAppearance.spin * 100, 0f..300f, { "${it.roundToInt()}%" }, { viewModel.setSnowAppearance(snowAppearance.copy(spin = it / 100), false) }, viewModel::persistSnowCustomSettings)
                }
                val palettes = remember { listOf("AUTO" to "По теме", "WHITE" to "Белый", "ICE" to "Лёд", "AURORA" to "Aurora", "GOLD" to "Золото") }
                ru.mesh.expressive.ui.components.M3ConnectedButtonGroup(
                    items = palettes, selectedItem = palettes.first { it.first == snowAppearance.palette },
                    onItemSelected = { viewModel.setSnowAppearance(snowAppearance.copy(palette = it.first)) },
                    label = { it.second }, showCheckmark = true, scrollable = false, vertical = true
                )
                SettingsToggleRow(icon = ReMeshIcons.AcUnit, title = "Свечение частиц", subtitle = "Мягкий свет вокруг частиц", isChecked = snowAppearance.glow, onCheckedChange = { viewModel.setSnowAppearance(snowAppearance.copy(glow = it)) })
                TextButton(onClick = { viewModel.resetSnowMode() }) { Text("Сбросить параметры режима") }
                AnimatedVisibility(
                    visible = snowMode != "HEADER",
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    SettingsToggleRow(
                        icon = ReMeshIcons.Layers,
                        title = "Перекрывать карточки",
                        subtitle = "Показывать частицы поверх карточек, даже непрозрачных",
                        isChecked = snowOverCards,
                        onCheckedChange = { viewModel.toggleSnowOverCards(it) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SnowSliderRow(
    title: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    valueLabel: (Float) -> String,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        ru.mesh.expressive.ui.components.M3ExpressiveSlider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange,
            valueLabel = valueLabel
        )
    }
}

@Composable
internal fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isChecked: Boolean,
    accentIcon: Boolean = false,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onCheckedChange(!isChecked) }
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            SettingsIconBadge(icon = icon, accent = accentIcon)
            Spacer(modifier = Modifier.width(14.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        ru.mesh.expressive.ui.components.ExpressiveSwitch(
            checked = isChecked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accentIcon: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            SettingsIconBadge(icon = icon, accent = accentIcon)
            Spacer(modifier = Modifier.width(14.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Icon(
            imageVector = ReMeshIcons.ArrowForward,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

private fun segmentedItemShape(index: Int, count: Int): RoundedCornerShape {
    val outer = 20.dp
    val inner = 6.dp
    return when {
        count <= 1 -> RoundedCornerShape(outer)
        index == 0 -> RoundedCornerShape(topStart = outer, topEnd = outer, bottomStart = inner, bottomEnd = inner)
        index == count - 1 -> RoundedCornerShape(topStart = inner, topEnd = inner, bottomStart = outer, bottomEnd = outer)
        else -> RoundedCornerShape(inner)
    }
}

@Composable
private fun ExpressiveSegmentedToggleRow(
    index: Int,
    count: Int,
    icon: ImageVector,
    title: String,
    subtitle: String,
    isChecked: Boolean,
    accentIcon: Boolean = false
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = if (LocalMeshModern.current) MaterialTheme.shapes.medium else segmentedItemShape(index, count),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (accentIcon) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHighest
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (accentIcon) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(modifier = Modifier.width(10.dp))
            ru.mesh.expressive.ui.components.ExpressiveSwitch(checked = isChecked, onCheckedChange = {})
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview(showBackground = true, widthDp = 412, heightDp = 900)
@Composable
fun SettingsRedesignGreenMonetPreview() {
    val greenMonet = darkColorScheme(
        primary = Color(0xFF8CD6A4),
        onPrimary = Color(0xFF00391D),
        primaryContainer = Color(0xFF0A522D),
        onPrimaryContainer = Color(0xFFA7F3BF),
        secondary = Color(0xFFB5CCB9),
        onSecondary = Color(0xFF213527),
        secondaryContainer = Color(0xFF284D37),
        onSecondaryContainer = Color(0xFFC6EBD0),
        background = Color(0xFF111411),
        onBackground = Color(0xFFE1E3DF),
        surface = Color(0xFF111411),
        onSurface = Color(0xFFE1E3DF),
        surfaceVariant = Color(0xFF414942),
        onSurfaceVariant = Color(0xFFC1C9C0),
        surfaceContainerLowest = Color(0xFF0C0F0C),
        surfaceContainerLow = Color(0xFF191D19),
        surfaceContainer = Color(0xFF1D211D),
        surfaceContainerHigh = Color(0xFF272B27),
        surfaceContainerHighest = Color(0xFF323632)
    )
    MaterialTheme(colorScheme = greenMonet) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Настройки",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "ИА",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Иван Алексеев",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "ГБОУ Школа № 315 • 8В",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                            )
                        }
                        Icon(
                            imageVector = ReMeshIcons.ArrowForward,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Внешний вид",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 12.dp, bottom = 6.dp)
                    )
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = segmentedItemShape(0, 4),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(ReMeshIcons.DarkMode, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                }
                                Spacer(modifier = Modifier.width(14.dp))
                                Column {
                                    Text("Тема оформления", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text("Системная, тёмная или светлая", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            val opts = listOf("SYS" to "Системная", "DARK" to "Тёмная", "LIGHT" to "Светлая")
                            ru.mesh.expressive.ui.components.M3ConnectedButtonGroup(
                                items = opts,
                                selectedItem = opts[1],
                                onItemSelected = {},
                                label = { it.second },
                                showCheckmark = true,
                                scrollable = false
                            )
                        }
                    }
                    ExpressiveSegmentedToggleRow(
                        index = 1, count = 4,
                        icon = ReMeshIcons.Palette,
                        title = "Monet Dynamic Color",
                        subtitle = "Цвета под обои устройства",
                        isChecked = true,
                        accentIcon = true
                    )
                    ExpressiveSegmentedToggleRow(
                        index = 2, count = 4,
                        icon = ReMeshIcons.Contrast,
                        title = "AMOLED чёрный",
                        subtitle = "Чистый чёрный фон (#000000)",
                        isChecked = false
                    )
                    ExpressiveSegmentedToggleRow(
                        index = 3, count = 4,
                        icon = ReMeshIcons.TouchApp,
                        title = "Пружинная физика",
                        subtitle = "Упругие переходы Material Expressive",
                        isChecked = true
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Учёба и уведомления",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 12.dp, bottom = 6.dp)
                    )
                    ExpressiveSegmentedToggleRow(
                        index = 0, count = 2,
                        icon = ReMeshIcons.NotificationsActive,
                        title = "Уведомления об оценках",
                        subtitle = "Мгновенный пуш о новых баллах",
                        isChecked = true,
                        accentIcon = true
                    )
                    ExpressiveSegmentedToggleRow(
                        index = 1, count = 2,
                        icon = ReMeshIcons.Calculate,
                        title = "Учитывать просроченные точки",
                        subtitle = "Строгий расчёт GPA по формуле МЭШ",
                        isChecked = true
                    )
                }
            }
        }
    }
}


@Composable
internal fun StudioSystemOptions(section: StudioSection, viewModel: MeshMainViewModel, isMonetEnabled: Boolean, onToggleMonet: (Boolean) -> Unit, change: (() -> Unit) -> Unit) {
    val context = LocalContext.current
    val glassUiEnabled by viewModel.glassUiEnabled.collectAsState()
    val classicUiEnabled by viewModel.classicUiEnabled.collectAsState()
    val meshThemeCss by viewModel.meshThemeCss.collectAsState()
    val themeMode by viewModel.themeMode.collectAsState()
    val isAmoledDark by viewModel.isAmoledDark.collectAsState()
    val enableSpringPhysics by viewModel.enableSpringPhysics.collectAsState()
    val hapticFeedbackEnabled by viewModel.hapticFeedbackEnabled.collectAsState()
    val fullScreenDetails by viewModel.fullScreenDetails.collectAsState()
    val startTab by viewModel.startTab.collectAsState()
    when (section) {
        StudioSection.Theme -> {
    MeshAppearancePicker(
        selected = if (glassUiEnabled) "GLASS" else if (classicUiEnabled) "CLASSIC" else "EXPRESSIVE",
        onSelected = { selection -> change { viewModel.setMeshAppearance(selection) } },
        css = meshThemeCss,
        onCssChanged = { css -> change { viewModel.setMeshThemeCss(css) } }
    )
    ExpressiveSegmentedCard(index = 1, count = 7) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SettingsIconBadge(icon = ReMeshIcons.DarkMode)
            Spacer(modifier = Modifier.width(14.dp))
            Column {
                Text("Тема оформления", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("Светлый, тёмный или системный режим", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val themeOptions = remember {
            listOf("SYSTEM" to "Системная", "DARK" to "Тёмная", "LIGHT" to "Светлая")
        }
        val selectedThemeOption = themeOptions.find { it.first == themeMode } ?: themeOptions.first()
        ru.mesh.expressive.ui.components.M3ConnectedButtonGroup(
            items = themeOptions,
            selectedItem = selectedThemeOption,
            onItemSelected = { selected -> change { viewModel.setThemeMode(selected.first) } },
            label = { it.second },
            showCheckmark = true,
            scrollable = false
        )
    }
    ExpressiveSegmentedCard(index = 2, count = 7) {
        SettingsToggleRow(
            icon = ReMeshIcons.Contrast,
            title = "AMOLED чёрный",
            subtitle = "Чистый чёрный фон (#000000) для OLED-экранов в тёмной теме",
            isChecked = isAmoledDark,
            onCheckedChange = { enabled -> change { viewModel.toggleAmoledDark(enabled) } }
        )
    }
    ExpressiveSegmentedCard(index = 3, count = 7) {
        SettingsToggleRow(
            icon = ReMeshIcons.Palette,
            title = "Monet Dynamic Color",
            subtitle = if (classicUiEnabled) "Применяется в режиме Material Expressive" else "Цвета под обои устройства (Material You)",
            isChecked = isMonetEnabled,
            accentIcon = true,
            onCheckedChange = onToggleMonet
        )
    }
        }
        StudioSection.Motion -> {
    ExpressiveSegmentedCard(index = 4, count = 7) {
        SettingsToggleRow(
            icon = ReMeshIcons.TouchApp,
            title = "Плавные анимации",
            subtitle = "Переходы, раскрытие карточек и отклик на нажатие",
            isChecked = enableSpringPhysics,
            onCheckedChange = { viewModel.toggleEnableSpringPhysics(it) }
        )
    }
    ExpressiveSegmentedCard(index = 5, count = 7) {
        SettingsToggleRow(
            icon = ReMeshIcons.Vibration,
            title = "Тактильный отклик (Вибрация)",
            subtitle = "Мягкий виброотклик при переключении экранов и действий",
            isChecked = hapticFeedbackEnabled,
            onCheckedChange = { viewModel.toggleHapticFeedback(it) }
        )
    }
            SnowSettingsCard(viewModel, index = 0, count = 1)
        }
        StudioSection.Navigation -> {
    SettingsToggleRow(
        icon = ReMeshIcons.OpenInFull,
        title = "Детали на весь экран",
        subtitle = "Открывать уроки, задания и оценки отдельным экраном",
        isChecked = fullScreenDetails,
        onCheckedChange = viewModel::setFullScreenDetails
    )
    ExpressiveSegmentedCard(index = 0, count = 1) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SettingsIconBadge(icon = ReMeshIcons.Home)
            Spacer(modifier = Modifier.width(14.dp))
            Column {
                Text("Стартовый экран", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("Какой раздел открывать первым при входе в приложение", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val startTabOptions = remember {
            listOf(
                "DASHBOARD" to "Главная",
                "SCHEDULE" to "Расписание",
                "HOMEWORK" to "Задания",
                "MARKS" to "Оценки"
            )
        }
        val selectedStartTabOption = startTabOptions.find { it.first == startTab } ?: startTabOptions.first()
        ru.mesh.expressive.ui.components.M3ConnectedButtonGroup(
            items = startTabOptions,
            selectedItem = selectedStartTabOption,
            onItemSelected = { viewModel.setStartTab(it.first) },
            label = { it.second },
            showCheckmark = true,
            scrollable = true
        )
    }
        }
        StudioSection.Widgets -> {
    listOf(
        "Следующий урок" to ru.mesh.expressive.service.NextLessonWidget::class.java,
        "Таймер урока и перемены" to ru.mesh.expressive.service.BreakWidget::class.java
    ).forEach { (label, widget) ->
        SettingsActionRow(
            icon = ReMeshIcons.Widgets, title = "Виджет «$label»",
            subtitle = "Добавить на главный экран Android",
            onClick = {
                val manager = android.appwidget.AppWidgetManager.getInstance(context)
                val provider = android.content.ComponentName(context, widget)
                if (!manager.isRequestPinAppWidgetSupported || !manager.requestPinAppWidget(provider, null, null)) {
                    android.widget.Toast.makeText(context, "Выберите ReMesh в меню виджетов лаунчера", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        )
    }
        }
        else -> Unit
    }
}

internal data class StudySetting(
    val title: String, val words: String,
    val state: kotlinx.coroutines.flow.StateFlow<Boolean>, val change: (Boolean) -> Unit
)

internal fun studySettings(vm: MeshMainViewModel) = listOf(
    StudySetting("Скрывать выполненные ДЗ", "сделанную домашку задания", vm.hideCompletedHomework, vm::toggleHideCompletedHomework),
    StudySetting("Компактное расписание", "вид уроков", vm.isCompactSchedule, vm::toggleCompactSchedule),
    StudySetting("Скрывать кружки и внеурочку", "дополнительные занятия", vm.hideExtraActivities, vm::toggleHideExtraActivities),
    StudySetting("Скрывать пустые дни", "неделя", vm.hideEmptyScheduleDays, vm::toggleHideEmptyScheduleDays),
    StudySetting("Средневзвешенный балл", "вес оценок", vm.showWeightedGpa, vm::toggleShowWeightedGpa),
    StudySetting("Скрывать полученные награды", "задания за звёзды", vm.hideCompletedQuests, vm::toggleHideCompletedQuests),
    StudySetting("Шкала расписания", "время урока", vm.scheduleTimeline, vm::setScheduleTimeline)
)
