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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import ru.mesh.expressive.data.local.ReMeshModStore
import ru.mesh.expressive.data.model.InstalledReMeshMod
import ru.mesh.expressive.data.model.ModParseResult
import ru.mesh.expressive.data.model.ModPlacement
import ru.mesh.expressive.data.model.REMESH_MOD_EXTENSION
import ru.mesh.expressive.data.model.ReMeshModPackage
import ru.mesh.expressive.data.model.ReMeshModParser
import ru.mesh.expressive.data.remote.CatalogModEntry
import ru.mesh.expressive.data.remote.GitHubModsCatalog
import ru.mesh.expressive.data.remote.ModPublishResult
import ru.mesh.expressive.ui.components.*
import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.ui.viewmodel.MainTab
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ReMeshModsScreen(
    viewModel: MeshMainViewModel,
    onNavigate: (MainTab) -> Unit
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

    // 0 = Каталог (Modrinth-style), 1 = Установленные, 2 = Настройки и публикация
    var selectedTab by remember { mutableIntStateOf(0) }
    var pendingInstall by remember { mutableStateOf<ReMeshModPackage?>(null) }
    var parseError by remember { mutableStateOf<String?>(null) }
    var fullscreenMod by remember { mutableStateOf<ReMeshModPackage?>(null) }

    // Catalog & GitHub branch state
    var catalogRepo by remember { mutableStateOf(ReMeshModStore.getCatalogRepo(context)) }
    var catalogBranch by remember { mutableStateOf(ReMeshModStore.getCatalogBranch(context)) }
    var publishToken by remember { mutableStateOf(ReMeshModStore.getPublishToken(context)) }
    var repoInput by remember(catalogRepo) { mutableStateOf(catalogRepo) }
    var branchInput by remember(catalogBranch) { mutableStateOf(catalogBranch) }
    var tokenInput by remember(publishToken) { mutableStateOf(publishToken) }
    var publishCategory by remember { mutableStateOf("Сообщество") }
    var publishing by remember { mutableStateOf(false) }
    var publishFeedback by remember { mutableStateOf<String?>(null) }

    var catalogEntries by remember { mutableStateOf(GitHubModsCatalog.builtInStarterCatalog()) }
    var catalogLoading by remember { mutableStateOf(false) }
    var catalogRemoteOk by remember { mutableStateOf(false) }
    var catalogNote by remember { mutableStateOf<String?>(null) }
    var downloadingId by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("Все") }
    var selectedPlacement by remember { mutableStateOf<ModPlacement?>(null) }

    fun refreshCatalog(repo: String = catalogRepo, branch: String = catalogBranch) {
        scope.launch {
            catalogLoading = true
            val result = GitHubModsCatalog.fetchCatalog(repo, branch)
            catalogEntries = result.entries
            catalogRemoteOk = result.fromRemote
            catalogNote = if (result.fromRemote) {
                "GitHub: $repo ($branch)"
            } else {
                "Встроенная коллекция · ветка $branch (${result.remoteError ?: "офлайн"})"
            }
            catalogLoading = false
        }
    }

    LaunchedEffect(catalogRepo, catalogBranch) {
        if (!catalogRemoteOk && !catalogLoading) {
            refreshCatalog(catalogRepo, catalogBranch)
        }
    }

    val installPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            when (val res = readModFromUri(context, uri)) {
                is ModParseResult.Success -> pendingInstall = res.mod
                is ModParseResult.Error -> parseError = res.message
            }
        }
    }

    val publishPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            when (val res = readModFromUri(context, uri)) {
                is ModParseResult.Error -> parseError = res.message
                is ModParseResult.Success -> {
                    val cooldownSec = ReMeshModStore.remainingSubmitCooldownSeconds(context)
                    if (cooldownSec > 0L) {
                        val mins = (cooldownSec + 59) / 60
                        publishFeedback = "Анти-спам: следующая отправка на модерацию доступна через $mins мин."
                        return@rememberLauncherForActivityResult
                    }
                    val sha = GitHubModsCatalog.computeModSha256(res.mod)
                    if (ReMeshModStore.wasRecentlySubmittedSha(context, sha)) {
                        publishFeedback = "Этот файл уже был отправлен на модерацию ранее."
                        return@rememberLauncherForActivityResult
                    }
                    scope.launch {
                        publishing = true
                        publishFeedback = null
                        val out = GitHubModsCatalog.submitModForModeration(
                            repo = catalogRepo,
                            targetBranch = catalogBranch,
                            githubToken = publishToken,
                            mod = res.mod,
                            category = publishCategory
                        )
                        publishing = false
                        when (out) {
                            is ModPublishResult.Success -> {
                                ReMeshModStore.recordModSubmission(context, sha)
                                publishFeedback = out.message
                                Toast.makeText(context, out.message, Toast.LENGTH_LONG).show()
                                refreshCatalog(catalogRepo, catalogBranch)
                            }
                            is ModPublishResult.Error -> {
                                publishFeedback = out.message
                            }
                        }
                    }
                }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        MeshScrollableTabs(selectedTab, Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Каталог", maxLines = 1) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Установленные (${mods.size})", maxLines = 1) }
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text("Настройки", maxLines = 1) }
            )
        }

        when (selectedTab) {
            0 -> {
                val categories = remember(catalogEntries) {
                    listOf("Все") + catalogEntries.map { it.category }.distinct()
                }
                val filteredEntries = remember(catalogEntries, searchQuery, selectedCategory, selectedPlacement) {
                    val q = searchQuery.trim()
                    catalogEntries.filter { e ->
                        (selectedCategory == "Все" || e.category == selectedCategory) &&
                            (selectedPlacement == null || e.placement == selectedPlacement) &&
                            (q.isEmpty() ||
                                e.name.contains(q, true) ||
                                e.description.contains(q, true) ||
                                e.author.contains(q, true))
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(meshSectionGap)
                ) {
                    item(key = "modrinth_search") {
                        MeshCard(Modifier.fillMaxWidth()) {
                            Column(
                                Modifier.fillMaxWidth().padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = searchQuery,
                                        onValueChange = { searchQuery = it },
                                        placeholder = { Text("Поиск модов, тем, шейдеров…") },
                                        leadingIcon = { Icon(ReMeshIcons.Search, null) },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = { refreshCatalog() }, enabled = !catalogLoading) {
                                        Icon(ReMeshIcons.Refresh, contentDescription = "Обновить")
                                    }
                                }
                                if (catalogLoading) {
                                    LinearProgressIndicator(Modifier.fillMaxWidth())
                                }
                                catalogNote?.let { note ->
                                    Text(
                                        note,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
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
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    FilterChip(
                                        selected = selectedPlacement == null,
                                        onClick = { selectedPlacement = null },
                                        label = { Text("Все типы") }
                                    )
                                    ModPlacement.entries.forEach { place ->
                                        FilterChip(
                                            selected = selectedPlacement == place,
                                            onClick = { selectedPlacement = if (selectedPlacement == place) null else place },
                                            label = { Text(place.title) }
                                        )
                                    }
                                }
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    MeshOutlinedButton(
                                        onClick = { installPicker.launch(arrayOf("*/*")) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(ReMeshIcons.Add, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Файл .remeshmod", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    MeshFilledTonalButton(
                                        onClick = { selectedTab = 2 },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Загрузить мод", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }

                    if (filteredEntries.isEmpty()) {
                        item(key = "catalog_empty") {
                            ExpressiveEmptyState(
                                title = if (catalogEntries.isEmpty()) "Каталог модов пока пуст" else "Ничего не найдено",
                                subtitle = if (catalogEntries.isEmpty()) {
                                    "Здесь появятся проверенные модерацией модификации ReMesh. Вы можете установить файл $REMESH_MOD_EXTENSION с устройства или отправить свой мод на модерацию."
                                } else {
                                    "Измените поисковый запрос или сбросьте фильтры"
                                },
                                icon = if (catalogEntries.isEmpty()) ReMeshIcons.Widgets else ReMeshIcons.Search
                            )
                        }
                    } else {
                        items(filteredEntries, key = { "cat_${it.id}" }, contentType = { "catalog" }) { entry ->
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

            1 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(meshSectionGap)
                ) {
                    item(key = "installed_header") {
                        MeshButton(
                            onClick = { installPicker.launch(arrayOf("*/*")) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(ReMeshIcons.Add, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Установить файл $REMESH_MOD_EXTENSION")
                        }
                    }
                    if (mods.isEmpty()) {
                        item(key = "installed_empty") {
                            ExpressiveEmptyState(
                                title = "Модификаций пока нет",
                                subtitle = "Установите готовый мод из вкладки «Каталог» или откройте файл $REMESH_MOD_EXTENSION",
                                icon = ReMeshIcons.Widgets
                            )
                        }
                    } else {
                        items(mods, key = { it.pkg.id }, contentType = { "installed" }) { installed ->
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
                }
            }

            2 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(meshSectionGap)
                ) {
                    item(key = "mods_repo_settings") {
                        MeshCard(Modifier.fillMaxWidth()) {
                            Column(
                                Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    "Репозиторий и ветка каталога",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                OutlinedTextField(
                                    value = repoInput,
                                    onValueChange = { repoInput = it },
                                    label = { Text("GitHub репозиторий (owner/repo)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = branchInput,
                                    onValueChange = { branchInput = it },
                                    label = { Text("Ветка каталога модов") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    MeshButton(onClick = {
                                        val cleanRepo = repoInput.trim().ifEmpty { GitHubModsCatalog.DEFAULT_REPO }
                                        val cleanBranch = branchInput.trim().ifEmpty { GitHubModsCatalog.DEFAULT_BRANCH }
                                        ReMeshModStore.setCatalogRepo(context, cleanRepo)
                                        ReMeshModStore.setCatalogBranch(context, cleanBranch)
                                        catalogRepo = cleanRepo
                                        catalogBranch = cleanBranch
                                        refreshCatalog(cleanRepo, cleanBranch)
                                        Toast.makeText(context, "Источник обновлён: $cleanRepo ($cleanBranch)", Toast.LENGTH_SHORT).show()
                                    }) { Text("Сохранить и обновить") }
                                }
                            }
                        }
                    }

                    item(key = "mods_publish_card") {
                        MeshCard(Modifier.fillMaxWidth()) {
                            Column(
                                Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    "Отправить мод на модерацию ($catalogBranch)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "Анти-спам защита: моды не пушатся напрямую в каталог. ReMesh создаёт отдельную ветку и открывает Pull Request в $catalogRepo ($catalogBranch) для автопроверки и ручной модерации (лимит: 1 отправка раз в 10 минут).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedTextField(
                                    value = publishCategory,
                                    onValueChange = { publishCategory = it },
                                    label = { Text("Категория мода") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = tokenInput,
                                    onValueChange = {
                                        tokenInput = it
                                        publishToken = it.trim()
                                        ReMeshModStore.setPublishToken(context, it)
                                    },
                                    label = { Text("GitHub Token (contents:write, хранится локально)") },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                if (publishing) {
                                    LinearProgressIndicator(Modifier.fillMaxWidth())
                                }
                                publishFeedback?.let { msg ->
                                    Text(
                                        msg,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                MeshButton(
                                    onClick = { publishPicker.launch(arrayOf("*/*")) },
                                    enabled = !publishing,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(ReMeshIcons.Download, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Отправить .remeshmod на модерацию (PR)")
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    MeshOutlinedButton(onClick = {
                                        clipboard.setText(AnnotatedString(GitHubModsCatalog.sampleIndexJson(catalogRepo, catalogBranch)))
                                        Toast.makeText(context, "Шаблон index.json скопирован", Toast.LENGTH_SHORT).show()
                                    }) {
                                        Icon(ReMeshIcons.ContentCopy, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("index.json")
                                    }
                                    MeshOutlinedButton(onClick = {
                                        clipboard.setText(AnnotatedString(ReMeshModParser.toJsonString(ReMeshModParser.sampleEcoModeMod())))
                                        Toast.makeText(context, "Шаблон .remeshmod скопирован", Toast.LENGTH_SHORT).show()
                                    }) {
                                        Icon(ReMeshIcons.ContentCopy, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Шаблон мода")
                                    }
                                }
                            }
                        }
                    }

                    item(key = "mods_sdk_ref") {
                        MeshCard(Modifier.fillMaxWidth()) {
                            Column(
                                Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("ReMesh Mod SDK v2", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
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
                onNavigate(tab)
            },
            onDismiss = { fullscreenMod = null }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReMeshModsDialog(
    viewModel: MeshMainViewModel,
    onNavigate: (MainTab) -> Unit,
    onDismiss: () -> Unit
) {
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
                    title = { Text("Модификации") },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(ReMeshIcons.ArrowBack, contentDescription = "Назад")
                        }
                    },
                    windowInsets = WindowInsets(0, 0, 0, 0)
                )
                ReMeshModsScreen(
                    viewModel = viewModel,
                    onNavigate = { tab ->
                        onDismiss()
                        onNavigate(tab)
                    }
                )
            }
        }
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
