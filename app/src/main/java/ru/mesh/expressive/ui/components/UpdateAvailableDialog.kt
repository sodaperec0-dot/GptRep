package ru.mesh.expressive.ui.components

import android.app.Activity
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ru.mesh.expressive.BuildConfig
import ru.mesh.expressive.data.remote.GitHubReleaseInfo
import ru.mesh.expressive.data.remote.InvalidReleaseApk
import ru.mesh.expressive.data.remote.ReleaseApkDownload
import ru.mesh.expressive.data.remote.officialUpdateApk

internal enum class UpdateStage { Idle, Downloading, Verifying, PermissionNeeded, SettingsOpen, LaunchInstaller, InstallerOpen, Retry }

internal class ApkUpdateViewModel(private val app: Application) : AndroidViewModel(app) {
    private val downloader = ReleaseApkDownload(app)
    private var apk: File? = null
    var stage by mutableStateOf(UpdateStage.Idle)
        private set
    var progress by mutableIntStateOf(0)
        private set
    var message by mutableStateOf<String?>(null)
        private set

    fun start(release: GitHubReleaseInfo) {
        if (stage != UpdateStage.Idle && stage != UpdateStage.Retry) return
        val cached = apk
        stage = if (cached == null) UpdateStage.Downloading else UpdateStage.Verifying
        message = null
        progress = 0
        viewModelScope.launch {
            try {
                if (cached == null) {
                    apk = downloader.download(release) { progress = it }
                } else {
                    downloader.verifyForInstall(release, cached)
                }
                stage = if (app.packageManager.canRequestPackageInstalls()) UpdateStage.LaunchInstaller
                    else UpdateStage.PermissionNeeded
            } catch (e: CancellationException) {
                throw e
            } catch (e: InvalidReleaseApk) {
                cached?.delete()
                apk = null
                message = e.message
                stage = UpdateStage.Idle
            } catch (_: Exception) {
                message = "Не удалось подготовить обновление. Проверьте подключение и свободное место."
                stage = if (apk == null) UpdateStage.Idle else UpdateStage.Retry
            }
        }
    }

    fun openPermissionSettings(): Intent? {
        if (stage != UpdateStage.PermissionNeeded) return null
        stage = UpdateStage.SettingsOpen
        return Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", app.packageName, null))
    }

    fun dismissPermissionExplanation() {
        if (stage == UpdateStage.PermissionNeeded) stage = UpdateStage.Retry
    }

    fun permissionSettingsReturned(release: GitHubReleaseInfo) {
        if (stage != UpdateStage.SettingsOpen) return
        stage = UpdateStage.Retry
        if (app.packageManager.canRequestPackageInstalls()) start(release)
        else message = "Разрешение не выдано. APK уже скачан."
    }

    @Suppress("DEPRECATION")
    fun takeInstallerIntent(): Intent? {
        if (stage != UpdateStage.LaunchInstaller) return null
        val file = apk ?: return null
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.updatefiles", file)
        stage = UpdateStage.InstallerOpen
        return Intent(Intent.ACTION_INSTALL_PACKAGE, uri)
            .setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .putExtra(Intent.EXTRA_RETURN_RESULT, true)
    }

    fun externalLaunchFailed() {
        stage = UpdateStage.Retry
        message = "Системное окно не открылось. Повторите попытку или откройте страницу релиза."
    }

    fun installerReturned(success: Boolean) {
        if (stage != UpdateStage.InstallerOpen) return
        if (success) {
            apk?.delete()
            apk = null
            stage = UpdateStage.Idle
        } else {
            stage = UpdateStage.Retry
            message = "Установка не завершена. APK уже скачан."
        }
    }
}

@Composable
fun UpdateAvailableDialog(
    releaseInfo: GitHubReleaseInfo,
    onDismiss: () -> Unit,
    onFallbackOpenBrowser: (String) -> Unit,
    downloadImmediately: Boolean = false
) {
    val updater = viewModel<ApkUpdateViewModel>(key = "apk-update-" + releaseInfo.tagName)
    val canDownload = officialUpdateApk(releaseInfo, BuildConfig.VERSION_NAME) != null
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        updater.permissionSettingsReturned(releaseInfo)
    }
    val installer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val success = it.resultCode == Activity.RESULT_OK
        updater.installerReturned(success)
        if (success) onDismiss()
    }

    fun launch(intent: () -> Intent?, open: (Intent) -> Unit) {
        try {
            intent()?.let(open)
        } catch (_: ActivityNotFoundException) {
            updater.externalLaunchFailed()
        } catch (_: SecurityException) {
            updater.externalLaunchFailed()
        } catch (_: IllegalArgumentException) {
            updater.externalLaunchFailed()
        }
    }

    var automaticDownloadStarted by rememberSaveable(releaseInfo.tagName) { mutableStateOf(false) }
    LaunchedEffect(releaseInfo.tagName, downloadImmediately) {
        if (downloadImmediately && canDownload && !automaticDownloadStarted) {
            automaticDownloadStarted = true
            updater.start(releaseInfo)
        }
    }
    LaunchedEffect(updater.stage) {
        if (updater.stage == UpdateStage.LaunchInstaller) {
            launch(updater::takeInstallerIntent) { installer.launch(it) }
        }
    }

    val stage = updater.stage
    val busy = stage in setOf(UpdateStage.Downloading, UpdateStage.Verifying, UpdateStage.SettingsOpen,
        UpdateStage.LaunchInstaller, UpdateStage.InstallerOpen)
    val needsPermission = stage == UpdateStage.PermissionNeeded
    fun dismiss() {
        if (needsPermission) updater.dismissPermissionExplanation() else onDismiss()
    }
    AlertDialog(
        onDismissRequest = { if (!busy) dismiss() },
        title = { Text("Обновление ReMesh") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Доступен выпуск ${releaseInfo.tagName}.")
                when {
                    stage == UpdateStage.Downloading -> {
                        Text(if (updater.progress < 100) "Скачивание APK" else "Проверка APK")
                        LinearProgressIndicator(progress = { updater.progress / 100f }, modifier = Modifier.fillMaxWidth())
                    }
                    stage == UpdateStage.Verifying -> Text("Проверка скачанного APK")
                    needsPermission -> Text("Android просит разрешить установку из ReMesh, чтобы открыть системное окно установки проверенного обновления. Вы сможете подтвердить установку в этом окне.")
                    stage == UpdateStage.InstallerOpen -> Text("Подтвердите установку в системном окне Android.")
                    else -> Unit
                }
                updater.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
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
                        needsPermission -> launch(updater::openPermissionSettings) { settings.launch(it) }
                        !canDownload -> onFallbackOpenBrowser(releaseInfo.htmlUrl)
                        else -> updater.start(releaseInfo)
                    }
                }
            ) {
                Text(when {
                    needsPermission -> "Открыть настройки"
                    stage == UpdateStage.Retry -> "Установить обновление"
                    canDownload -> "Обновить"
                    else -> "Открыть релиз"
                })
            }
        },
        dismissButton = { TextButton(::dismiss, enabled = !busy) { Text("Позже") } }
    )
}
