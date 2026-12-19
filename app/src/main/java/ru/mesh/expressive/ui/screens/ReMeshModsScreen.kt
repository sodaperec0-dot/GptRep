package ru.mesh.expressive.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import ru.mesh.expressive.data.local.ReMeshModStore
import ru.mesh.expressive.data.model.InstalledReMeshMod
import ru.mesh.expressive.data.model.ModParseResult
import ru.mesh.expressive.data.model.REMESH_MOD_EXTENSION
import ru.mesh.expressive.data.model.ReMeshModPackage
import ru.mesh.expressive.data.model.ReMeshModParser
import ru.mesh.expressive.data.remote.CatalogModEntry
import ru.mesh.expressive.data.remote.GitHubModsCatalog
import ru.mesh.expressive.ui.components.*
import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.ui.viewmodel.MainTab
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ReMeshModsDialog(
    viewModel: MeshMainViewModel,
    onNavigate: (MainTab) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { ReMeshModStore.ensureLoaded(context) }

    val mods by ReMeshModStore.mods.collectAsState()
    val profile by viewModel.studentProfile.collectAsState()
    val gpa by viewModel.activeGpa.collectAsState()
    val meals by viewModel.mealsBalance.collectAsState()
    val homework by viewModel.homeworkList.collectAsState()
    val todaySchedule by viewModel.scheduleToday.collectAsState()

    val diarySnapshot = remember(profile, gpa, meals, homework, todaySchedule) {
        ModDiarySnapshot(
            firstName = profile.firstName,
            className = profile.className,
            gpa = gpa,
            mealsBalanceRub = meals.clientBalanceRub,
            homeworkActiveCount = homework.count { !it.isDone },
            homeworkTotalCount = homework.size,
            todayLessons = todaySchedule,
            homeworkItems = homework
        )
    }

    var selectedTab by remember { mutableIntStateOf(if (mods.isEmpty()) 1 else 0) }
    var pendingInstall by remember { mutableStateOf<ReMeshModPackage?>(null) }
    var parseError by remember { mutableStateOf<String?>(null) }
    var fullscreenMod by remember { mutableStateOf<ReMeshModPackage?>(null) }

    // GitHub Catalog state
    var catalogRepo by remember { mutableStateOf(ReMeshModStore.getCatalogRepo(context)) }
    var editingRepo by remember { mutableStateOf(false) }
    var repoInput by remember(catalogRepo) { mutableStateOf(catalogRepo) }
    var catalogEntries by remember { mutableStateOf(GitHubModsCatalog.builtInStarterCatalog()) }
    var catalogLoading by remember { mutableStateOf(false) }
    var catalogRemoteOk by remember { mutableStateOf(false) }
    var catalogNote by remember { mutableStateOf<String?>(null) }
    var downloadingId by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("Все") }

    fun refreshCatalog(repo: String = catalogRepo) {
        scope.launch {
            catalogLoading = true
            val result = GitHubModsCatalog.fetchCatalog(repo)
            catalogEntries = result.entries
            catalogRemoteOk = result.fromRemote
            catalogNote = if (result.fromRemote) {
                "Синхронизировано с GitHub ($repo)"
            } else {
                "Показана встроенная коллекция (GitHub: ${result.remoteError ?: "недоступен"})"
            }
            catalogLoading = false
        }
    }

    LaunchedEffect(selectedTab, catalogRepo) {
        if (selectedTab == 1 && !catalogRemoteOk && !catalogLoading) {
            refreshCatalog(catalogRepo)
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            when (val res = readModFromUri(context, uri)) {
                is ModParseResult.Success -> pendingInstall = res.mod
                is ModParseResult.Error -> parseError = res.message
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().reMeshDialogEntrance("remesh_mods_manager"),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                TopAppBar(
                    title = { Text("Модификации ReMesh") },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(ReMeshIcons.ArrowBack, contentDescription = "Назад")
                        }
                    },
                    actions = {
                        IconButton(onClick = { picker.launch(arrayOf("*/*")) }) {
                            Icon(ReMeshIcons.Add, contentDescription = "Установить файл .remeshmod")
                        }
                    },
                    windowInsets = WindowInsets(0, 0, 0, 0)
                )

                MeshScrollableTabs(selectedTab, Modifier.padding(horizontal = 12.dp)) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("Установленные (${mods.size})", maxLines = 1) }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("Каталог GitHub", maxLines = 1) }
                    )
                }

                if (selectedTab == 0) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item(key = "mods_actions") {
                            MeshCard(Modifier.fillMaxWidth()) {
                                Column(
                                    Modifier.fillMaxWidth().padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        "Моды .remeshmod · SDK v2",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        "Открывайте файлы $REMESH_MOD_EXTENSION напрямую из Telegram/загрузок или ставьте из каталога GitHub. Моды могут менять тему/CSS, добавлять пункты в Настройки, включать AGSL-шейдеры и добавлять JS-виджеты.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    MeshButton(
                                        onClick = { picker.launch(arrayOf("*/*")) },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(ReMeshIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Установить файл $REMESH_MOD_EXTENSION")
                                    }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        MeshFilledTonalButton(onClick = { selectedTab = 1 }) {
                                            Text("Открыть каталог")
                                        }
                                        MeshOutlinedButton(
                                            onClick = {
                                                val sampleJson = ReMeshModParser.toJsonString(ReMeshModParser.sampleEcoModeMod())
                                                clipboard.setText(AnnotatedString(sampleJson))
                                                Toast.makeText(context, "Шаблон .remeshmod скопирован", Toast.LENGTH_SHORT).show()
                                            }
                                        ) {
                                            Icon(ReMeshIcons.ContentCopy, null, Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Шаблон")
                                        }
                                    }
                                }
                            }
                        }

                        if (mods.isEmpty()) {
                            item(key = "mods_empty") {
                                ExpressiveEmptyState(
                                    title = "Модификаций пока нет",
                                    subtitle = "Откройте вкладку «Каталог GitHub» (Эко-режим, AGSL-шейдер, Помодоро) или выберите файл $REMESH_MOD_EXTENSION",
                                    icon = ReMeshIcons.Widgets
                                )
                            }
                        } else {
                            items(mods, key = { it.pkg.id }) { installed ->
                                InstalledModRow(
                                    installed = installed,
                                    onToggle = { enabled ->
                                        ReMeshModStore.setEnabled(context, installed.pkg.id, enabled)
                                    },
                                    onOpen = { fullscreenMod = installed.pkg },
                                    onDelete = {
                                        ReMeshModStore.uninstall(context, installed.pkg.id)
                                        Toast.makeText(context, "Удалено: ${installed.pkg.name}", Toast.LENGTH_SHORT).show()
                                    }
                                )
                            }
                        }

                        item(key = "mods_sdk_guide") {
                            MeshCard(Modifier.fillMaxWidth()) {
                                Column(
                                    Modifier.fillMaxWidth().padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        "Возможности ReMesh Mod SDK v2",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        "• theme: цвета, appCss, disableGlass, disableAnimations, uiOptions\n" +
                                            "• shader: AGSL RuntimeShader (API 33+) + Canvas-фильтр (API 26–32)\n" +
                                            "• settingsItems: toggle / choice / slider / action в Настройки\n" +
                                            "• JS API: remesh.diary.getSnapshot(), remesh.storage.*, remesh.ui.*",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                } else {
                    val categories = remember(catalogEntries) {
                        listOf("Все") + catalogEntries.map { it.category }.distinct()
                    }
                    val filteredEntries = remember(catalogEntries, searchQuery, selectedCategory) {
                        val q = searchQuery.trim()
                        catalogEntries.filter { e ->
                            (selectedCategory == "Все" || e.category == selectedCategory) &&
                                (q.isEmpty() ||
                                    e.name.contains(q, true) ||
                                    e.description.contains(q, true) ||
                                    e.author.contains(q, true))
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item(key = "catalog_source") {
                            MeshCard(Modifier.fillMaxWidth()) {
                                Column(
                                    Modifier.fillMaxWidth().padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text("Источник GitHub", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                            Text(
                                                catalogRepo,
                                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(onClick = { refreshCatalog(catalogRepo) }, enabled = !catalogLoading) {
                                            Icon(ReMeshIcons.Refresh, contentDescription = "Обновить каталог")
                                        }
                                    }
                                    if (catalogLoading) {
                                        LinearProgressIndicator(Modifier.fillMaxWidth())
                                    }
                                    catalogNote?.let { note ->
                                        Text(note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (editingRepo) {
                                        OutlinedTextField(
                                            value = repoInput,
                                            onValueChange = { repoInput = it },
                                            label = { Text("owner/repo или https://.../index.json") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            MeshButton(onClick = {
                                                val clean = repoInput.trim().ifEmpty { GitHubModsCatalog.DEFAULT_REPO }
                                                ReMeshModStore.setCatalogRepo(context, clean)
                                                catalogRepo = clean
                                                editingRepo = false
                                                refreshCatalog(clean)
                                            }) { Text("Сохранить") }
                                            MeshTextButton(onClick = { editingRepo = false }) { Text("Отмена") }
                                        }
                                    } else {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            MeshOutlinedButton(onClick = { editingRepo = true }) {
                                                Text("Сменить репозиторий")
                                            }
                                            MeshTextButton(onClick = {
                                                clipboard.setText(AnnotatedString(GitHubModsCatalog.sampleIndexJson(catalogRepo)))
                                                Toast.makeText(context, "Шаблон index.json скопирован", Toast.LENGTH_SHORT).show()
                                            }) {
                                                Icon(ReMeshIcons.ContentCopy, null, Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("index.json")
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "catalog_filter") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    placeholder = { Text("Поиск модов…") },
                                    leadingIcon = { Icon(ReMeshIcons.Search, null) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    categories.forEach { cat ->
                                        FilterChip(
                                            selected = selectedCategory == cat,
                                            onClick = { selectedCategory = cat },
                                            label = { Text(cat) }
                                        )
                                    }
                                }
                            }
                        }

                        items(filteredEntries, key = { "cat_${it.id}" }) { entry ->
                            val existing = mods.firstOrNull { it.pkg.id == entry.id }
                            CatalogModRow(
                                entry = entry,
                                installedVersion = existing?.pkg?.version,
                                busy = downloadingId == entry.id,
                                onInstall = {
                                    scope.launch {
                                        downloadingId = entry.id
                                        when (val res = GitHubModsCatalog.downloadMod(entry)) {
                                            is ModParseResult.Success -> pendingInstall = res.mod
                                            is ModParseResult.Error -> parseError = res.message
                                        }
                                        downloadingId = null
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    pendingInstall?.let { pkg ->
        ReMeshModInstallDialog(
            mod = pkg,
            alreadyInstalled = mods.any { it.pkg.id == pkg.id },
            onConfirm = {
                ReMeshModStore.install(context, pkg)
                pendingInstall = null
                Toast.makeText(context, "Модификация «${pkg.name}» установлена", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { pendingInstall = null }
        )
    }

    parseError?.let { err ->
        AlertDialog(
            onDismissRequest = { parseError = null },
            modifier = Modifier.reMeshDialogEntrance(),
            title = { Text("Не удалось загрузить мод") },
            text = { Text(err) },
            confirmButton = {
                MeshTextButton(onClick = { parseError = null }) { Text("Понятно") }
            }
        )
    }

    fullscreenMod?.let { pkg ->
        ReMeshModFullscreenDialog(
            mod = pkg,
            diarySnapshot = diarySnapshot,
            onNavigate = { tab ->
                fullscreenMod = null
                onDismiss()
                onNavigate(tab)
            },
            onDismiss = { fullscreenMod = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CatalogModRow(
    entry: CatalogModEntry,
    installedVersion: String?,
    busy: Boolean,
    onInstall: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    MeshCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(entry.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "v${entry.version} · ${entry.author} · ${entry.category}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                }
                if (installedVersion != null) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = colors.secondaryContainer,
                        contentColor = colors.onSecondaryContainer
                    ) {
                        Text(
                            if (installedVersion == entry.version) "Установлен" else "v$installedVersion → ${entry.version}",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            if (entry.description.isNotBlank()) {
                Text(entry.description, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    entry.placement.title,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.primary,
                    fontWeight = FontWeight.SemiBold
                )
                MeshFilledTonalButton(onClick = onInstall, enabled = !busy) {
                    Icon(ReMeshIcons.Download, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        when {
                            busy -> "Загрузка…"
                            installedVersion != null -> "Переустановить"
                            else -> "Установить"
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InstalledModRow(
    installed: InstalledReMeshMod,
    onToggle: (Boolean) -> Unit,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    val pkg = installed.pkg
    val colors = MaterialTheme.colorScheme
    MeshCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = pkg.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "v${pkg.version} · ${pkg.author} · ${pkg.placement.title}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                }
                Switch(checked = installed.enabled, onCheckedChange = onToggle)
            }
            if (pkg.description.isNotBlank()) {
                Text(
                    text = pkg.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (pkg.html.isNotEmpty() || pkg.script.isNotEmpty()) {
                    MeshFilledTonalButton(onClick = onOpen) {
                        Icon(ReMeshIcons.OpenInFull, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Открыть")
                    }
                }
                MeshTextButton(
                    onClick = onDelete,
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.error)
                ) {
                    Icon(ReMeshIcons.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Удалить")
                }
            }
        }
    }
}
