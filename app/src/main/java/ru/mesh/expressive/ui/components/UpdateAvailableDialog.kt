package ru.mesh.expressive.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
    onFallbackOpenBrowser: (String) -> Unit
) {
    val context = LocalContext.current.applicationContext
    val downloader = remember(context) { ReleaseApkDownload(context) }
    val scope = rememberCoroutineScope()
    val canDownload = officialUpdateApk(releaseInfo, BuildConfig.VERSION_NAME) != null
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(0) }
    var ready by rememberSaveable(releaseInfo.tagName) { mutableStateOf(false) }
    var saved by rememberSaveable(releaseInfo.tagName) { mutableStateOf(false) }
    var error by remember(releaseInfo.tagName) { mutableStateOf<String?>(null) }
    val saveApk = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.android.package-archive")
    ) { destination ->
        if (destination == null) return@rememberLauncherForActivityResult
        busy = true
        error = null
        scope.launch {
            try {
                downloader.save(releaseInfo, destination)
                ready = false
                saved = true
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: InvalidReleaseApk) {
                ready = false
                error = failure.message
            } catch (_: Exception) {
                error = "Не удалось сохранить APK. Выберите другое место."
            } finally {
                busy = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Обновление ReMesh") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Доступен выпуск ${releaseInfo.tagName}.")
                when {
                    saved -> Text("APK сохранён. Откройте файл через приложение «Файлы», чтобы установить обновление.")
                    ready -> Text("Сертификат APK совпадает. Выберите папку для сохранения.")
                    busy -> {
                        Text("Скачивание и проверка APK")
                        LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                    }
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
                        saved -> onDismiss()
                        ready -> saveApk.launch("ReMesh-${releaseInfo.tagName.removePrefix("v")}.apk")
                        !canDownload -> onFallbackOpenBrowser(releaseInfo.htmlUrl)
                        else -> {
                            busy = true
                            progress = 0
                            error = null
                            scope.launch {
                                try {
                                    downloader.download(releaseInfo) { progress = it }
                                    ready = true
                                } catch (cancellation: CancellationException) {
                                    throw cancellation
                                } catch (failure: InvalidReleaseApk) {
                                    error = failure.message
                                } catch (_: Exception) {
                                    error = "Не удалось скачать APK. Проверьте подключение и повторите попытку."
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    }
                }
            ) {
                Text(when {
                    saved -> "Готово"
                    ready -> "Сохранить APK"
                    canDownload -> "Скачать APK"
                    else -> "Открыть релиз"
                })
            }
        },
        dismissButton = { if (!saved) TextButton(onDismiss, enabled = !busy) { Text("Закрыть") } }
    )
}
