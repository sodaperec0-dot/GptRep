package ru.mesh.expressive.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.PersistableBundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.mesh.expressive.data.local.BiometricResult
import ru.mesh.expressive.data.local.PasswordManagerResult
import ru.mesh.expressive.data.local.SessionManager
import ru.mesh.expressive.data.local.SocialCredentialAuth
import ru.mesh.expressive.data.local.SocialKeyFileStore
import ru.mesh.expressive.data.remote.VipAccounts
import ru.mesh.expressive.data.remote.VipMember
import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.ui.components.reMeshDialogEntrance

internal enum class RecoveryStartMode {
    DEFAULT,
    IMPORT_PICKER,
    MANUAL_CODE,
}

@Composable
internal fun ReMeshRecoveryDialog(
    session: SessionManager,
    restored: () -> Unit,
    accountLabel: String = "",
    startMode: RecoveryStartMode = RecoveryStartMode.DEFAULT,
    onSignOut: (() -> Unit)? = null,
    close: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val originalScope = remember(session) { session.vipHistoryScope }
    val originalInvite = remember(session) { session.vipInvite }
    val recoveryCode = remember(originalInvite) { runCatching { VipAccounts.recoveryCode(originalInvite) }.getOrNull() }
    var importing by remember {
        mutableStateOf(recoveryCode == null || startMode != RecoveryStartMode.DEFAULT)
    }
    var showManualInput by remember { mutableStateOf(startMode == RecoveryStartMode.MANUAL_CODE) }
    var showTransferQr by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var verified by remember { mutableStateOf<Pair<String, VipMember>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    var pendingCaptureUri by remember { mutableStateOf<Uri?>(null) }

    val localKeyReadable = remember(importing) {
        if (importing) SocialKeyFileStore.tryReadLocalKey(context) else null
    }
    val hasLocalFileRecord = remember(originalInvite, message) {
        SocialKeyFileStore.hasLocalKeyRecord(context)
    }

    fun verifyCandidateInvite(candidateInvite: String) {
        if (busy) return
        busy = true
        message = ""
        error = false
        scope.launch {
            try {
                val invite = VipAccounts.inviteFromRecovery(candidateInvite)
                val member = VipAccounts.me(invite)
                require(!member.banned) { "Этот аккаунт ReMesh заблокирован." }
                verified = invite to member
                input = ""
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = true
                message = e.message ?: "Не удалось проверить ключ аккаунта."
            } finally {
                busy = false
            }
        }
    }

    val openKeyFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        message = ""
        error = false
        scope.launch {
            try {
                val payload = withContext(Dispatchers.IO) { SocialKeyFileStore.readFromUri(context, uri) }
                val member = VipAccounts.me(payload.invite)
                require(!member.banned) { "Этот аккаунт ReMesh заблокирован." }
                verified = payload.invite to member
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = true
                message = e.message ?: "Не удалось прочитать файл-ключ .remeshkey."
            } finally {
                busy = false
            }
        }
    }

    val pickQrImageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        message = ""
        error = false
        scope.launch {
            try {
                val invite = readAccountTransferQr(context, uri)
                val member = VipAccounts.me(invite)
                require(!member.banned) { "Этот аккаунт ReMesh заблокирован." }
                verified = invite to member
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = true
                message = e.message ?: "Не удалось распознать QR-код входа."
            } finally {
                busy = false
            }
        }
    }

    val captureQrLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = pendingCaptureUri
        pendingCaptureUri = null
        if (!ok || uri == null) return@rememberLauncherForActivityResult
        busy = true
        message = ""
        error = false
        scope.launch {
            try {
                val invite = readAccountTransferQr(context, uri)
                val member = VipAccounts.me(invite)
                require(!member.banned) { "Этот аккаунт ReMesh заблокирован." }
                verified = invite to member
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = true
                message = e.message ?: "QR-код не распознан. Попробуй сфотографировать ближе и ровнее."
            } finally {
                busy = false
            }
        }
    }

    fun restore() {
        val (invite, member) = verified ?: return
        if (busy) return
        busy = true
        scope.launch {
            try {
                val saved = withContext(Dispatchers.IO) {
                    val ok = session.restoreVipInvite(originalScope, originalInvite, invite)
                    if (ok) {
                        SocialKeyFileStore.syncActiveKey(
                            context,
                            invite,
                            accountId = member.id,
                            label = accountLabel.ifBlank { member.id },
                        )
                    }
                    ok
                }
                if (saved) {
                    restored()
                    close()
                } else {
                    error = true
                    message = "Активный профиль изменился. Открой восстановление ещё раз."
                    verified = null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = true
                message = "Не удалось сохранить аккаунт на устройстве."
            } finally {
                busy = false
            }
        }
    }

    fun triggerPasswordManagerSignIn() {
        if (busy) return
        busy = true
        message = ""
        error = false
        scope.launch {
            try {
                when (val res = SocialCredentialAuth.signInWithPasswordManager(context)) {
                    is PasswordManagerResult.Success -> {
                        val member = VipAccounts.me(res.invite)
                        require(!member.banned) { "Этот аккаунт ReMesh заблокирован." }
                        verified = res.invite to member
                    }
                    PasswordManagerResult.Cancelled -> Unit
                    PasswordManagerResult.NotAvailable -> {
                        error = true
                        message = "Системный менеджер паролей доступен на Android 14+. Используй файл-ключ или QR."
                    }
                    is PasswordManagerResult.Error -> {
                        error = true
                        message = res.message
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = true
                message = e.message ?: "Не удалось выполнить вход."
            } finally {
                busy = false
            }
        }
    }

    fun triggerBiometricLocalFileRestore() {
        val payload = localKeyReadable ?: return
        if (busy) return
        busy = true
        message = ""
        error = false
        scope.launch {
            try {
                when (val bio = SocialCredentialAuth.verifyBiometric(
                    context,
                    "Вход в ReMesh Social",
                    "Подтверди отпечатком или кодом устройства"
                )) {
                    BiometricResult.Verified, BiometricResult.NotEnrolled -> {
                        val member = VipAccounts.me(payload.invite)
                        require(!member.banned) { "Этот аккаунт ReMesh заблокирован." }
                        verified = payload.invite to member
                    }
                    BiometricResult.Cancelled -> Unit
                    is BiometricResult.Error -> {
                        error = true
                        message = bio.message
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = true
                message = e.message ?: "Не удалось восстановить аккаунт из локального файла."
            } finally {
                busy = false
            }
        }
    }

    fun shareKeyFile() {
        if (originalInvite.isBlank() || busy) return
        busy = true
        message = ""
        error = false
        scope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    SocialKeyFileStore.syncActiveKey(context, originalInvite, label = accountLabel)
                    SocialKeyFileStore.createShareableTempFile(context, originalInvite, label = accountLabel)
                }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "application/octet-stream"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "Ключ доступа ReMesh Social")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(share, "Сохранить или отправить .remeshkey"))
                message = "Файл-ключ сохранён в ${SocialKeyFileStore.DISPLAY_PATH} и готов к отправке."
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = true
                message = "Не удалось подготовить файл-ключ."
            } finally {
                busy = false
            }
        }
    }

    fun revealQrWithBiometric() {
        if (busy || originalInvite.isBlank()) return
        busy = true
        message = ""
        error = false
        scope.launch {
            try {
                when (val bio = SocialCredentialAuth.verifyBiometric(
                    context,
                    "Показать QR-код входа",
                    "Этот QR даёт полный доступ к твоему ReMesh Social"
                )) {
                    BiometricResult.Verified, BiometricResult.NotEnrolled -> showTransferQr = true
                    BiometricResult.Cancelled -> Unit
                    is BiometricResult.Error -> {
                        error = true
                        message = bio.message
                    }
                }
            } finally {
                busy = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        modifier = Modifier.reMeshDialogEntrance(),
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = {
            Text(
                when {
                    confirmSignOut -> "Выйти из ReMesh Social?"
                    showTransferQr -> "QR-код переноса аккаунта"
                    importing -> "Вход в ReMesh Social"
                    else -> "Ключ и перенос ReMesh ID"
                }
            )
        },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val account = verified?.second
                when {
                    confirmSignOut -> {
                        Text("Текущая сессия Social будет отключена на этом устройстве, а файл-ключ в ${SocialKeyFileStore.DISPLAY_PATH} будет удалён.")
                        Text("Если хочешь вернуться в этот аккаунт позже — убедись, что сохранил ключ в менеджер паролей или отдельный файл .remeshkey.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    showTransferQr && originalInvite.isNotBlank() -> {
                        Text("Отсканируй этот QR-код на новом устройстве через «Войти по QR-коду». Никому не показывай его — он работает как пароль.",
                            style = MaterialTheme.typography.bodySmall)
                        Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                            AccountTransferQr(originalInvite)
                        }
                    }

                    !importing -> {
                        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    if (hasLocalFileRecord) "Файл-ключ сохранён на телефоне"
                                    else "Файл-ключ ещё не записан",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    "${SocialKeyFileStore.DISPLAY_PATH} — переживает переустановку приложения, удаляется при выходе и перезаписывается при смене аккаунта.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (SocialCredentialAuth.isPasswordManagerSupported() && originalInvite.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    if (busy) return@OutlinedButton
                                    busy = true
                                    message = ""
                                    error = false
                                    scope.launch {
                                        try {
                                            when (val res = SocialCredentialAuth.saveToPasswordManager(
                                                context,
                                                accountLabel.ifBlank { "ReMesh Social" },
                                                originalInvite
                                            )) {
                                                is PasswordManagerResult.Success -> {
                                                    error = false
                                                    message = "Ключ сохранён в менеджер паролей — после переустановки войдёшь по отпечатку."
                                                }
                                                PasswordManagerResult.Cancelled -> Unit
                                                PasswordManagerResult.NotAvailable -> {
                                                    error = true
                                                    message = "Менеджер паролей недоступен на этой версии Android."
                                                }
                                                is PasswordManagerResult.Error -> {
                                                    error = true
                                                    message = res.message
                                                }
                                            }
                                        } finally {
                                            busy = false
                                        }
                                    }
                                },
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(ReMeshIcons.Key, null); Spacer(Modifier.width(8.dp))
                                Text("Сохранить в менеджер паролей")
                            }
                        }

                        OutlinedButton(
                            onClick = ::shareKeyFile,
                            enabled = !busy && originalInvite.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(ReMeshIcons.Download, null); Spacer(Modifier.width(8.dp))
                            Text("Сохранить / отправить .remeshkey")
                        }

                        OutlinedButton(
                            onClick = ::revealQrWithBiometric,
                            enabled = !busy && originalInvite.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(ReMeshIcons.Widgets, null); Spacer(Modifier.width(8.dp))
                            Text("Показать QR-код для переноса")
                        }

                        if (recoveryCode != null) {
                            TextButton(
                                onClick = {
                                    val clip = ClipData.newPlainText("ReMesh recovery code", recoveryCode)
                                    clip.description.extras = PersistableBundle().apply {
                                        putBoolean("android.content.extra.IS_SENSITIVE", true)
                                    }
                                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
                                    error = false
                                    message = "Код скопирован в буфер обмена."
                                },
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Копировать код вручную") }
                        }

                        if (onSignOut != null) {
                            HorizontalDivider()
                            TextButton(
                                onClick = { confirmSignOut = true; message = "" },
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Выйти из Social и удалить ключ", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }

                    account != null -> {
                        Text("ID ${account.id} · ${account.displayRole}", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (originalInvite.isBlank()) "Этот аккаунт будет подключён на устройстве, а файл-ключ сохранится в ${SocialKeyFileStore.DISPLAY_PATH}."
                            else "Этот аккаунт заменит текущее подключение на устройстве и перезапишет локальный файл-ключ."
                        )
                    }

                    else -> {
                        Text(
                            "Выбери удобный способ входа в уже созданный аккаунт:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (localKeyReadable != null) {
                            OutlinedButton(
                                onClick = ::triggerBiometricLocalFileRestore,
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(ReMeshIcons.Shield, null); Spacer(Modifier.width(8.dp))
                                Text("Войти по отпечатку (найден ключ)")
                            }
                        }

                        if (SocialCredentialAuth.isPasswordManagerSupported()) {
                            OutlinedButton(
                                onClick = ::triggerPasswordManagerSignIn,
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(ReMeshIcons.Key, null); Spacer(Modifier.width(8.dp))
                                Text("Менеджер паролей / отпечаток")
                            }
                        }

                        OutlinedButton(
                            onClick = { openKeyFileLauncher.launch(arrayOf("*/*")) },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(ReMeshIcons.FolderOpen, null); Spacer(Modifier.width(8.dp))
                            Text("Выбрать файл-ключ (.remeshkey)")
                        }

                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        val uri = createQrCaptureUri(context)
                                        pendingCaptureUri = uri
                                        captureQrLauncher.launch(uri)
                                    }.onFailure {
                                        error = true
                                        message = "Не удалось открыть камеру для QR."
                                    }
                                },
                                enabled = !busy,
                                modifier = Modifier.weight(1f)
                            ) { Text("Камера QR") }
                            OutlinedButton(
                                onClick = { pickQrImageLauncher.launch("image/*") },
                                enabled = !busy,
                                modifier = Modifier.weight(1f)
                            ) { Text("Фото QR") }
                        }

                        if (!showManualInput) {
                            TextButton(
                                onClick = { showManualInput = true },
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Ввести код восстановления вручную") }
                        } else {
                            OutlinedTextField(
                                value = input,
                                onValueChange = { input = it.take(160); message = "" },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Код восстановления") },
                                enabled = !busy,
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                            )
                        }
                    }
                }
                if (message.isNotBlank()) {
                    Text(
                        message,
                        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            when {
                confirmSignOut -> TextButton(
                    enabled = !busy,
                    onClick = {
                        session.clearSocialAccount()
                        onSignOut?.invoke()
                        close()
                    }
                ) { Text("Выйти", color = MaterialTheme.colorScheme.error) }

                showTransferQr -> TextButton(onClick = { showTransferQr = false }) { Text("Скрыть QR") }

                verified != null -> TextButton(::restore, enabled = !busy) { Text("Подключить") }

                importing && showManualInput -> TextButton(
                    onClick = { verifyCandidateInvite(input) },
                    enabled = !busy && input.isNotBlank()
                ) { Text(if (busy) "Проверяем…" else "Проверить код") }

                !importing -> TextButton(
                    enabled = !busy,
                    onClick = {
                        if (originalInvite.isBlank()) {
                            close()
                        } else {
                            val ok = SocialKeyFileStore.syncActiveKey(context, originalInvite, label = accountLabel)
                            error = !ok
                            message = if (ok) "Файл-ключ обновлён в ${SocialKeyFileStore.DISPLAY_PATH}."
                            else "Не удалось записать файл-ключ."
                        }
                    }
                ) { Text("Обновить файл") }

                else -> TextButton(onClick = close, enabled = !busy) { Text("Закрыть") }
            }
        },
        dismissButton = {
            when {
                confirmSignOut -> TextButton(onClick = { confirmSignOut = false }) { Text("Отмена") }
                showTransferQr -> Unit
                !importing -> TextButton({ importing = true; message = ""; verified = null }) { Text("Другой аккаунт") }
                else -> TextButton(
                    onClick = {
                        if (recoveryCode != null && startMode == RecoveryStartMode.DEFAULT) {
                            importing = false
                            verified = null
                            input = ""
                            message = ""
                        } else {
                            close()
                        }
                    },
                    enabled = !busy
                ) { Text("Назад") }
            }
        }
    )
}
