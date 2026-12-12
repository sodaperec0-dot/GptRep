package ru.mesh.expressive.ui.components

import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ru.mesh.expressive.BuildConfig
import ru.mesh.expressive.data.remote.GitHubReleaseInfo
import ru.mesh.expressive.data.remote.InvalidReleaseApk
import ru.mesh.expressive.data.remote.ReleaseApkDownload
import ru.mesh.expressive.data.remote.officialUpdateApk

@Composable
fun UpdateAvailableDialog(
    releaseInfo: GitHubReleaseInfo,
    onDismiss: () -> Unit,
    onFallbackOpenBrowser: (String) -> Unit,
    downloadImmediately: Boolean = false
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val downloader = remember(appContext) { ReleaseApkDownload(appContext) }
    val scope = rememberCoroutineScope()
    val canDownload = officialUpdateApk(releaseInfo, BuildConfig.VERSION_NAME) != null
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(0) }
    var savedName by rememberSaveable(releaseInfo.tagName) { mutableStateOf<String?>(null) }
    var error by remember(releaseInfo.tagName) { mutableStateOf<String?>(null) }
    val sharedDownloads = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    fun startDownload() {
        if (!canDownload || busy || savedName != null) return
        busy = true
        progress = 0
        error = null
        scope.launch {
            try {
                savedName = downloader.download(releaseInfo) { progress = it }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: InvalidReleaseApk) {
                error = failure.message
            } catch (_: Exception) {
                error = "Не удалось скачать или сохранить APK. Проверьте подключение и свободное место."
            } finally {
                busy = false
            }
        }
    }

    var automaticDownloadStarted by rememberSaveable(releaseInfo.tagName) { mutableStateOf(false) }
    LaunchedEffect(releaseInfo.tagName, downloadImmediately) {
        if (downloadImmediately && !automaticDownloadStarted) {
            automaticDownloadStarted = true
            startDownload()
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Обновление ReMesh") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Доступен выпуск ${releaseInfo.tagName}.")
                when {
                    busy -> {
                        Text(if (progress < 100) "Скачивание APK" else "Проверка и сохранение APK")
                        LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                    }
                    savedName != null && sharedDownloads -> {
                        val destination = savedName?.takeIf(String::isNotBlank)?.let { ": $it" }.orEmpty()
                        Text("Файл сохранён в «Загрузки»$destination")
                    }
                    savedName != null -> Text("Файл сохранён: Android/data/${context.packageName}/files/Download/$savedName")
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (canDownload) {
                    TextButton({ onFallbackOpenBrowser(releaseInfo.htmlUrl) }, enabled = !busy) {
                        Text("Страница релиза")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    when {
                        savedName != null && sharedDownloads -> {
                            try {
                                context.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
                                onDismiss()
                            } catch (_: ActivityNotFoundException) {
                                error = "Откройте «Загрузки» в приложении «Файлы»."
                            }
                        }
                        savedName != null -> onDismiss()
                        !canDownload -> onFallbackOpenBrowser(releaseInfo.htmlUrl)
                        else -> startDownload()
                    }
                }
            ) {
                Text(when {
                    savedName != null && sharedDownloads -> "Открыть загрузки"
                    savedName != null -> "Готово"
                    canDownload -> "Скачать APK"
                    else -> "Открыть релиз"
                })
            }
        },
        dismissButton = { TextButton(onDismiss, enabled = !busy) { Text(if (savedName == null) "Позже" else "Закрыть") } }
    )
}
