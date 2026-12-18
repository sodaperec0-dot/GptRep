package ru.mesh.expressive.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import ru.mesh.expressive.ui.components.reMeshDialogEntrance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.mesh.expressive.data.local.SessionManager
import ru.mesh.expressive.data.remote.VipAccounts
import ru.mesh.expressive.data.remote.VipMember

@Composable
internal fun ReMeshRecoveryDialog(session: SessionManager, restored: () -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val originalScope = remember(session) { session.vipHistoryScope }
    val originalInvite = remember(session) { session.vipInvite }
    val recoveryCode = remember(originalInvite) { runCatching { VipAccounts.recoveryCode(originalInvite) }.getOrNull() }
    var importing by remember { mutableStateOf(recoveryCode == null) }
    var input by remember { mutableStateOf("") }
    var verified by remember { mutableStateOf<Pair<String, VipMember>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }

    fun checkCode() {
        if (busy || input.isBlank()) return
        val candidate = input
        busy = true
        message = ""
        scope.launch {
            try {
                val invite = VipAccounts.inviteFromRecovery(candidate)
                val member = VipAccounts.me(invite)
                require(!member.banned) { "Этот аккаунт ReMesh заблокирован." }
                verified = invite to member
                input = ""
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = true
                message = e.message ?: "Не удалось проверить код."
            } finally {
                busy = false
            }
        }
    }

    fun restore() {
        val invite = verified?.first ?: return
        if (busy) return
        busy = true
        scope.launch {
            try {
                val saved = withContext(Dispatchers.IO) { session.restoreVipInvite(originalScope, originalInvite, invite) }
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

    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        modifier = Modifier.reMeshDialogEntrance(),
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(if (importing) "Восстановить ReMesh ID" else "Сохранить доступ к ReMesh ID") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val account = verified?.second
                when {
                    !importing -> Text("Сохрани код в менеджере паролей до удаления приложения. Он даёт доступ к аккаунту, как пароль.")
                    account != null -> {
                        Text("ID ${account.id} · ${account.displayRole}", style = MaterialTheme.typography.titleMedium)
                        Text(if (originalInvite.isBlank()) "Этот аккаунт будет подключён на устройстве."
                        else "Этот аккаунт заменит текущее подключение на устройстве. Оба аккаунта сохранятся на сервере.")
                    }
                    else -> OutlinedTextField(
                        value = input, onValueChange = { input = it.take(160); message = "" },
                        modifier = Modifier.fillMaxWidth(), label = { Text("Код восстановления") },
                        enabled = !busy, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                    )
                }
                if (message.isNotBlank()) Text(message, color = if (error) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.primary)
            }
        },
        confirmButton = {
            if (!importing && recoveryCode != null) TextButton({
                val clip = ClipData.newPlainText("ReMesh recovery code", recoveryCode)
                clip.description.extras = PersistableBundle().apply {
                    putBoolean("android.content.extra.IS_SENSITIVE", true)
                }
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
                error = false
                message = "Код скопирован. Сохрани его в безопасном месте."
            }) { Text("Копировать код") }
            else if (verified != null) TextButton(::restore, enabled = !busy) { Text("Подключить") }
            else TextButton(::checkCode, enabled = !busy && input.isNotBlank()) {
                Text(if (busy) "Проверяем…" else "Проверить код")
            }
        },
        dismissButton = {
            if (!importing) TextButton({ importing = true; message = "" }) { Text("Восстановить другой ID") }
            else TextButton({ if (recoveryCode != null) { importing = false; verified = null; input = ""; message = "" }
            else close() }, enabled = !busy) { Text("Отмена") }
        }
    )
}
