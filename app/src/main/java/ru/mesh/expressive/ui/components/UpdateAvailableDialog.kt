package ru.mesh.expressive.ui.components

import android.app.Activity
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.File
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ru.mesh.expressive.BuildConfig
import ru.mesh.expressive.data.remote.GitHubReleaseInfo
import ru.mesh.expressive.data.remote.InvalidReleaseApk
import ru.mesh.expressive.data.remote.ReleaseApkDownload
import ru.mesh.expressive.data.remote.isMajorRelease
import ru.mesh.expressive.data.remote.officialUpdateApk
import ru.mesh.expressive.data.remote.visibleReleaseNotes
import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.ui.theme.LocalMeshGlass
import ru.mesh.expressive.ui.theme.LocalMeshGlassOpacity
import ru.mesh.expressive.ui.theme.LocalUiCustomization
import ru.mesh.expressive.ui.theme.UiOption
import ru.mesh.expressive.ui.theme.allowsGlassEffects
import ru.mesh.expressive.ui.theme.readableOn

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

    fun takeInstallerIntent(): Intent? {
        if (stage != UpdateStage.LaunchInstaller) return null
        val file = apk ?: return null
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.updatefiles", file)
        stage = UpdateStage.InstallerOpen
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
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

private val updateDateFormat = DateTimeFormatter.ofPattern("d MMMM uuuu", Locale.forLanguageTag("ru"))

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UpdateAvailableDialog(
    releaseInfo: GitHubReleaseInfo,
    onDismiss: () -> Unit,
    onFallbackOpenBrowser: (String) -> Unit,
    downloadImmediately: Boolean = false,
    onSkipRelease: (() -> Unit)? = null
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
    val busy = stage in setOf(
        UpdateStage.Downloading, UpdateStage.Verifying, UpdateStage.SettingsOpen,
        UpdateStage.LaunchInstaller, UpdateStage.InstallerOpen
    )
    val needsPermission = stage == UpdateStage.PermissionNeeded
    fun dismiss() {
        if (needsPermission) updater.dismissPermissionExplanation() else onDismiss()
    }

    val colors = MaterialTheme.colorScheme
    val options = LocalUiCustomization.current
    val highContrast = options[UiOption.HIGH_CONTRAST] == 1
    val glass = LocalMeshGlass.current && !highContrast
    val liquid = glass && options.allowsGlassEffects
    val dark = colors.background.luminance() < 0.4f
    val shape = MaterialTheme.shapes.extraLarge

    // Translucent enough in Aurora Liquid Glass to clearly show 3D glass depth & bevels while staying legible.
    val baseFill = when {
        highContrast -> colors.surface
        liquid && dark -> lerp(colors.background, colors.surfaceContainerLow, 0.35f)
        liquid -> lerp(Color.White, colors.surfaceContainerLow, 0.38f)
        glass -> colors.surfaceContainerLow
        else -> colors.surfaceContainerHigh
    }
    val preferredAlpha = options.glassAlpha(UiOption.GLASS_CARD, LocalMeshGlassOpacity.current)
    val dialogAlpha = when {
        highContrast -> 1f
        liquid -> preferredAlpha.coerceIn(if (dark) 0.66f else 0.74f, if (dark) 0.78f else 0.84f)
        glass -> preferredAlpha.coerceAtLeast(0.86f)
        else -> 1f
    }
    val contentInk = if (highContrast) readableOn(baseFill) else colors.onSurface
    val mutedInk = if (highContrast) contentInk else colors.onSurfaceVariant
    val innerFill = when {
        highContrast -> colors.surfaceContainerHighest
        liquid && dark -> colors.background.copy(alpha = 0.56f)
        liquid -> Color.White.copy(alpha = 0.62f)
        else -> colors.surfaceContainer
    }
    val innerBorder = when {
        highContrast -> colors.outline
        liquid && dark -> Color.White.copy(alpha = 0.22f)
        liquid -> colors.primary.copy(alpha = 0.18f)
        else -> colors.outlineVariant.copy(alpha = 0.45f)
    }

    val auroraGlow = if (!liquid) Modifier else Modifier.drawWithCache {
        val topGlow = Brush.radialGradient(
            listOf(colors.primary.copy(alpha = if (dark) 0.30f else 0.20f), Color.Transparent),
            center = Offset(size.width * 0.88f, size.height * 0.08f),
            radius = size.width * 0.75f
        )
        val bottomGlow = Brush.radialGradient(
            listOf(colors.tertiary.copy(alpha = if (dark) 0.22f else 0.16f), Color.Transparent),
            center = Offset(size.width * 0.08f, size.height * 0.96f),
            radius = size.width * 0.68f
        )
        val sheen = Brush.linearGradient(
            0f to Color.White.copy(alpha = if (dark) 0.14f else 0.34f),
            0.35f to Color.Transparent,
            1f to colors.primary.copy(alpha = 0.07f),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
        onDrawBehind {
            drawRect(topGlow)
            drawRect(bottomGlow)
            drawRect(sheen)
        }
    }

    val notes = remember(releaseInfo.body) { visibleReleaseNotes(releaseInfo.body) }
    val isMajor = remember(releaseInfo) { releaseInfo.isMajorRelease() }
    val dateLabel = remember(releaseInfo.publishedOn) { releaseInfo.publishedOn?.format(updateDateFormat) }

    Dialog(
        onDismissRequest = { if (!busy) dismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = !busy,
            dismissOnClickOutside = !busy
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp)
                .widthIn(max = 420.dp)
                .reMeshDialogEntrance(releaseInfo.tagName, offsetDp = 22f)
                .reactiveGlass(shape, enabled = liquid)
                .auroraGlass(
                    shape = shape,
                    enabled = liquid,
                    raised = true,
                    rim = options[UiOption.OUTLINE] != 2,
                    sampleBackdrop = false
                ),
            shape = shape,
            color = baseFill.copy(alpha = dialogAlpha),
            contentColor = contentInk,
            shadowElevation = if (liquid) 14.dp else 6.dp,
            border = when {
                highContrast -> BorderStroke(1.5.dp, colors.outline)
                liquid && options[UiOption.OUTLINE] == 0 -> null
                else -> BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f))
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(auroraGlow)
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header with icon badge, title and version transition
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (highContrast) colors.primaryContainer else colors.primaryContainer.copy(alpha = if (liquid) 0.85f else 1f),
                        contentColor = colors.onPrimaryContainer,
                        border = BorderStroke(1.dp, innerBorder)
                    ) {
                        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isMajor) ReMeshIcons.NotificationsActive else ReMeshIcons.Download,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = if (isMajor) "Крупное обновление" else "Обновление ReMesh",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = contentInk,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = colors.primaryContainer.copy(alpha = if (liquid) 0.86f else 1f),
                                contentColor = colors.onPrimaryContainer
                            ) {
                                Text(
                                    text = "v${BuildConfig.VERSION_NAME} → ${releaseInfo.tagName}",
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                            if (dateLabel != null) {
                                Surface(
                                    shape = CircleShape,
                                    color = innerFill,
                                    contentColor = mutedInk
                                ) {
                                    Text(
                                        text = dateLabel,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                // Release notes preview
                if (notes.isNotEmpty() && !needsPermission) {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = innerFill,
                        contentColor = contentInk,
                        border = BorderStroke(1.dp, innerBorder)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 190.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = "Что нового",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = contentInk
                            )
                            notes.forEach { line ->
                                Text(
                                    text = "• $line",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = mutedInk
                                )
                            }
                        }
                    }
                }

                // Active download / verification / permission / installer stage card
                if (stage != UpdateStage.Idle && stage != UpdateStage.Retry) {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = innerFill,
                        contentColor = contentInk,
                        border = BorderStroke(1.dp, innerBorder)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            when (stage) {
                                UpdateStage.Downloading -> {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (updater.progress < 100) "Скачивание APK…" else "Проверка APK…",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = contentInk
                                        )
                                        ReMeshOdometerText(
                                            value = "${updater.progress}%",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = colors.primary
                                        )
                                    }
                                    val animatedProgress by animateReMeshProgress(updater.progress / 100f, label = "updateApkProgress")
                                    LinearProgressIndicator(
                                        progress = { animatedProgress },
                                        modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape),
                                        color = colors.primary,
                                        trackColor = contentInk.copy(alpha = 0.14f),
                                        strokeCap = StrokeCap.Round
                                    )
                                }
                                UpdateStage.Verifying -> {
                                    Text(
                                        text = "Проверка целостности APK…",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = contentInk
                                    )
                                    LinearProgressIndicator(
                                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                                        color = colors.primary,
                                        trackColor = contentInk.copy(alpha = 0.14f),
                                        strokeCap = StrokeCap.Round
                                    )
                                }
                                UpdateStage.PermissionNeeded -> {
                                    Text(
                                        text = "Разрешите установку из ReMesh",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = contentInk
                                    )
                                    Text(
                                        text = "Android просит разрешить установку из этого источника, чтобы открыть системное окно установки проверенного обновления.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = mutedInk
                                    )
                                }
                                UpdateStage.SettingsOpen, UpdateStage.LaunchInstaller, UpdateStage.InstallerOpen -> {
                                    Text(
                                        text = "Подтвердите установку в системном окне Android.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = contentInk
                                    )
                                }
                                UpdateStage.Idle, UpdateStage.Retry -> Unit
                            }
                        }
                    }
                }

                // Error notice
                updater.message?.let { errorText ->
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = colors.errorContainer,
                        contentColor = colors.onErrorContainer
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(ReMeshIcons.ErrorOutline, null, Modifier.size(18.dp))
                            Text(errorText, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                // Primary action button
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MeshButton(
                        onClick = {
                            when {
                                needsPermission -> launch(updater::openPermissionSettings) { settings.launch(it) }
                                !canDownload -> onFallbackOpenBrowser(releaseInfo.htmlUrl)
                                else -> updater.start(releaseInfo)
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = when {
                                needsPermission -> "Открыть настройки"
                                stage == UpdateStage.Retry -> "Установить обновление"
                                canDownload -> "Обновить сейчас"
                                else -> "Открыть релиз"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Secondary actions: Later, Skip version, GitHub link
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        MeshTextButton(onClick = ::dismiss, enabled = !busy) {
                            Text("Позже")
                        }
                        if (onSkipRelease != null && !needsPermission) {
                            MeshTextButton(onClick = onSkipRelease, enabled = !busy) {
                                Text("Пропустить версию")
                            }
                        }
                        if (canDownload) {
                            MeshTextButton(
                                onClick = { onFallbackOpenBrowser(releaseInfo.htmlUrl) },
                                enabled = !busy
                            ) {
                                Text("GitHub")
                            }
                        }
                    }
                }
            }
        }
    }
}
