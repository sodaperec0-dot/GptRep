package ru.mesh.expressive.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.BuildConfig
import ru.mesh.expressive.R
import ru.mesh.expressive.data.remote.GitHubReleaseInfo
import ru.mesh.expressive.data.remote.GitHubUpdateManager
import ru.mesh.expressive.data.remote.bundledReleaseNotes
import ru.mesh.expressive.data.remote.isNewerRelease
import ru.mesh.expressive.data.remote.mergeReleaseNotes
import ru.mesh.expressive.data.remote.visibleReleaseNotes
import ru.mesh.expressive.data.remote.isMajorRelease
import ru.mesh.expressive.ui.components.MeshButton
import ru.mesh.expressive.ui.components.MeshCard
import ru.mesh.expressive.ui.components.MeshFilledTonalButton
import ru.mesh.expressive.ui.components.MeshOutlinedButton
import ru.mesh.expressive.ui.components.MeshTextButton
import ru.mesh.expressive.ui.components.ReMeshVisibility
import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel
import ru.mesh.expressive.ui.viewmodel.ReleaseCatalogState
import java.time.format.DateTimeFormatter
import java.util.Locale

private val releaseDateFormat = DateTimeFormatter.ofPattern("d MMMM uuuu", Locale("ru"))

@Composable
internal fun ReleaseUpdatesScreen(
    viewModel: MeshMainViewModel,
    showInstalledNotes: Boolean,
    onToggleInstalledNotes: () -> Unit
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val catalog by viewModel.releaseCatalog.collectAsState()
    val automatic by viewModel.isAutoUpdatesAndCounterEnabled.collectAsState()
    val hasUnseenRelease by viewModel.hasUnseenRelease.collectAsState()
    val installed = BuildConfig.VERSION_NAME
    val installedTag = "v$installed"
    val bundled = remember(context.resources, installed) {
        val markdown = context.resources.openRawResource(R.raw.remesh_release_notes)
            .bufferedReader().use { it.readText() }
        bundledReleaseNotes(markdown, installed)
    }
    val releases = remember(catalog.latest, catalog.history, bundled) {
        val published = (listOfNotNull(catalog.latest) + catalog.history).distinctBy { it.tagName }
        mergeReleaseNotes(published, bundled)
    }
    val installedRelease = releases.firstOrNull { it.tagName == installedTag }
    var expandedTag by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(viewModel) { viewModel.refreshReleaseCatalog() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp)
    ) {
        item(key = "release_status") {
            ReleaseStatusCard(catalog, installed, viewModel::refreshReleaseCatalog, viewModel::downloadLatestRelease)
        }
        item(key = "automatic_updates") {
            MeshCard {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Автоматически проверять обновления", style = MaterialTheme.typography.titleSmall)
                        Text("ReMesh напомнит о новой версии при запуске", style = MaterialTheme.typography.bodySmall)
                    }
                    androidx.compose.material3.Switch(automatic, viewModel::toggleAutoUpdatesAndCounter)
                }
            }
        }
        if (installedRelease != null) {
            item(key = "whats_new") {
                ReleaseNotesCard(
                    release = installedRelease,
                    title = "Что нового",
                    subtitle = if (installedRelease.isMajorRelease()) "Крупное обновление · $installed" else "Изменения в ReMesh $installed",
                    expanded = showInstalledNotes,
                    onExpand = onToggleInstalledNotes,
                    highlight = hasUnseenRelease,
                    onOpen = uriHandler::openUri
                )
            }
        }
        item(key = "history_header") {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.padding(top = 10.dp, start = 4.dp)) {
                Text("История релизов", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                if (catalog.historyFailed) {
                    Text(
                        if (catalog.history.isEmpty()) "Показана история из приложения. GitHub недоступен."
                        else "Показана ранее загруженная история. GitHub недоступен.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        items(releases.filter { it.tagName != installedTag || it.htmlUrl.isNotEmpty() }, key = { it.tagName }) { release ->
            val subtitle = listOfNotNull(
                when (release.tagName) {
                    installedTag -> "Установлен"
                    catalog.latest?.tagName -> if (catalog.latestFailed) "Последний найденный" else "Последний релиз"
                    else -> null
                },
                release.publishedOn?.format(releaseDateFormat)
            ).joinToString(" · ")
            ReleaseNotesCard(
                release = release,
                title = release.name,
                subtitle = subtitle,
                expanded = expandedTag == release.tagName,
                onExpand = { expandedTag = release.tagName.takeUnless { it == expandedTag } },
                onOpen = uriHandler::openUri
            )
        }
        item(key = "release_github") {
            MeshTextButton(
                onClick = { uriHandler.openUri(GitHubUpdateManager.RELEASES_URL) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Все релизы на GitHub") }
        }
    }
}

@Composable
private fun ReleaseStatusCard(
    catalog: ReleaseCatalogState,
    installed: String,
    onCheck: () -> Unit,
    onDownload: () -> Unit
) {
    val latest = catalog.latest
    val updateAvailable = latest != null && isNewerRelease(latest.tagName, installed)
    val installable = updateAvailable && latest?.apkDownloadUrl != null
    val message = when {
        catalog.checking -> "Проверяем релизы на GitHub…"
        catalog.latestFailed -> "Не удалось проверить обновления. Попробуйте ещё раз."
        latest == null -> "Проверка ещё не выполнялась"
        installable -> "Доступно обновление"
        updateAvailable -> "Для опубликованного релиза пока нет APK Android."
        isNewerRelease(installed, latest.tagName) -> "Установленная сборка новее опубликованной"
        else -> "Установлена актуальная версия"
    }
    MeshCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(ReMeshIcons.SystemUpdate, contentDescription = null, modifier = Modifier.size(28.dp))
                Text("Обновления ReMesh", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                VersionLabel("Установлена", installed, Modifier.weight(1f))
                VersionLabel(
                    if (catalog.latestFailed && latest != null) "Последняя найденная" else "Последний релиз",
                    latest?.tagName?.removePrefix("v") ?: "—",
                    Modifier.weight(1f)
                )
            }
            Text(
                message,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium
            )
            if (catalog.checking) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            if (installable && !catalog.checking) {
                MeshButton(onClick = onDownload, modifier = Modifier.fillMaxWidth()) { Text("Скачать обновление") }
            }
            MeshFilledTonalButton(
                onClick = onCheck,
                modifier = Modifier.fillMaxWidth(),
                enabled = !catalog.checking
            ) { Text(if (catalog.checking) "Проверка…" else "Проверить обновления") }
        }
    }
}

@Composable
private fun VersionLabel(label: String, version: String, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Text(version, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ReleaseNotesCard(
    release: GitHubReleaseInfo,
    title: String,
    subtitle: String,
    expanded: Boolean,
    onExpand: () -> Unit,
    onOpen: (String) -> Unit,
    highlight: Boolean = false
) {
    val context = LocalContext.current
    val notes = remember(release.body) { visibleReleaseNotes(release.body) }
    val colors = MaterialTheme.colorScheme
    MeshCard(containerColor = if (highlight) colors.secondaryContainer else colors.surfaceContainerLow) {
        MeshTextButton(
            onClick = onExpand,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.textButtonColors(contentColor = if (highlight) colors.onSecondaryContainer else colors.onSurface),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Icon(if (highlight) ReMeshIcons.Star else ReMeshIcons.History, contentDescription = null, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                if (release.isMajorRelease()) {
                    Text("Крупное обновление", color = colors.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall)
            }
            Icon(
                if (expanded) ReMeshIcons.ExpandLess else ReMeshIcons.ExpandMore,
                contentDescription = if (expanded) "Свернуть" else "Показать изменения"
            )
        }
        ReMeshVisibility(expanded) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (notes.isEmpty()) {
                    Text("Изменения можно посмотреть на странице релиза.", style = MaterialTheme.typography.bodyMedium)
                }
                notes.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                if (release.htmlUrl.isNotBlank()) {
                    MeshOutlinedButton(onClick = { onOpen(release.htmlUrl) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(ReMeshIcons.OpenInNew, contentDescription = null, Modifier.size(18.dp))
                        Text("Открыть на GitHub", Modifier.padding(start = 8.dp))
                    }
                    MeshTextButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, "${release.name}\n${release.htmlUrl}")
                            }
                            context.startActivity(Intent.createChooser(share, null))
                        }
                    ) {
                        Icon(ReMeshIcons.Send, contentDescription = null, Modifier.size(18.dp))
                        Text("Поделиться релизом", Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}
