package ru.mesh.expressive.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import ru.mesh.expressive.data.remote.GitHubReleaseInfo

@Composable
fun UpdateAvailableDialog(
    releaseInfo: GitHubReleaseInfo,
    onDismiss: () -> Unit,
    onFallbackOpenBrowser: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Обновление ReMesh") },
        text = { Text("Доступен выпуск ${releaseInfo.tagName}.") },
        confirmButton = {
            TextButton({ onFallbackOpenBrowser("https://github.com/sodaperec0-dot/GptRep/releases") }) {
                Text("Открыть релизы")
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("Закрыть") } }
    )
}
