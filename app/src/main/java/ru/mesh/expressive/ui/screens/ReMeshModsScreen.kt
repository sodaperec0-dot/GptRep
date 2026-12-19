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
import ru.mesh.expressive.data.local.ReMeshModStore
import ru.mesh.expressive.data.model.InstalledReMeshMod
import ru.mesh.expressive.data.model.ModParseResult
import ru.mesh.expressive.data.model.REMESH_MOD_EXTENSION
import ru.mesh.expressive.data.model.ReMeshModPackage
import ru.mesh.expressive.data.model.ReMeshModParser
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

    var pendingInstall by remember { mutableStateOf<ReMeshModPackage?>(null) }
    var parseError by remember { mutableStateOf<String?>(null) }
    var fullscreenMod by remember { mutableStateOf<ReMeshModPackage?>(null) }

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
                    windowInsets = WindowInsets(0, 0, 0, 0)
                )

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
                                    "Гибкие моды на JavaScript + HTML/CSS",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "Откройте любой файл $REMESH_MOD_EXTENSION прямо из Telegram, загрузок или файлового менеджера, либо выберите его ниже. Каждый мод работает в изолированной песочнице без доступа к токенам МЭШ.",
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
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    MeshFilledTonalButton(
                                        onClick = {
                                            pendingInstall = ReMeshModParser.sampleFocusTrackerMod()
                                        }
                                    ) {
                                        Text("Пример: Помодоро (JS)")
                                    }
                                    MeshOutlinedButton(
                                        onClick = {
                                            val sampleJson = ReMeshModParser.toJsonString(ReMeshModParser.sampleFocusTrackerMod())
                                            clipboard.setText(AnnotatedString(sampleJson))
                                            Toast.makeText(
                                                context,
                                                "Шаблон .remeshmod скопирован в буфер",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    ) {
                                        Icon(ReMeshIcons.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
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
                                subtitle = "Установите файл $REMESH_MOD_EXTENSION или попробуйте встроенный пример на JavaScript",
                                icon = ReMeshIcons.Widgets
                            )
                        }
                    } else {
                        item(key = "mods_list_title") {
                            Text(
                                "Установленные (${mods.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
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
                                    "Справка ReMesh Mod SDK",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "Формат: JSON или ZIP с расширением $REMESH_MOD_EXTENSION.\n" +
                                        "Доступное JS API внутри песочницы:\n" +
                                        "• remesh.diary.getSnapshot() — оценки, ДЗ, уроки, баланс\n" +
                                        "• remesh.storage.get / set / remove — личное хранилище\n" +
                                        "• remesh.ui.toast(text), openTab(name), setHeight(dp)\n" +
                                        "• CSS-переменные: --remesh-primary, --remesh-surface, --remesh-on-surface",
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
                onDismiss()
                onNavigate(tab)
            },
            onDismiss = { fullscreenMod = null }
        )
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
