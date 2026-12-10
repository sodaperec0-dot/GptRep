package ru.mesh.expressive.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.data.model.LessonMaterialItem
import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel

@Composable
fun TeacherAttachmentsSection(
    files: List<LessonMaterialItem>,
    viewModel: MeshMainViewModel,
    modifier: Modifier = Modifier
) {
    if (files.isEmpty()) return
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val downloadingUrl by viewModel.currentlyDownloadingUrl.collectAsState()
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        MeshFilledTonalButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
            Text("Файлы от учителя · ${files.size}", modifier = Modifier.weight(1f))
            Icon(if (expanded) ReMeshIcons.ExpandLess else ReMeshIcons.ExpandMore,
                contentDescription = if (expanded) "Свернуть" else "Развернуть")
        }
        if (expanded) files.forEach { file ->
            val ext = file.title.substringAfterLast('.', "").lowercase().takeIf { it.length in 2..6 && it.all(Char::isLetterOrDigit) }.orEmpty()
            val link = !file.isFile && ext.isBlank() &&
                (file.url?.startsWith("https://", true) == true || file.url?.startsWith("http://", true) == true)
            val image = ext in setOf("png", "jpg", "jpeg", "webp", "gif")
            val (icon, tint) = if (link) ReMeshIcons.OpenInNew to MaterialTheme.colorScheme.primary else getFileVisuals(ext)
            val url = file.url?.takeIf(String::isNotBlank)
            val type = when {
                link -> "Ссылка"
                image -> "Изображение"
                ext == "pdf" -> "PDF"
                ext.isNotBlank() -> ext.uppercase()
                else -> file.typeName
            }
            AttachmentTile(
                title = file.title, type = listOfNotNull(type, file.sizeText?.takeIf { it.isNotBlank() }).joinToString(" · "),
                icon = icon, tint = tint,
                action = if (image) "Посмотреть" else "Открыть",
                enabled = url != null, loading = url != null && url == downloadingUrl,
                onOpen = {
                    if (url != null) {
                        if (link) uriHandler.openUri(url) else viewModel.openAttachment(context, url, file.title)
                    }
                },
                onDownload = if (url != null && !link) {
                    { viewModel.downloadAttachment(context, url, file.title, openAfterDownload = false) }
                } else null
            )
        }
    }
}

@Composable
internal fun TestAttachmentTile(file: LessonMaterialItem, onOpen: () -> Unit) {
    AttachmentTile(
        file.title, file.typeName.ifBlank { "Тест" }, ReMeshIcons.AssignmentTurnedIn, MaterialTheme.colorScheme.primary,
        action = "Пройти", enabled = !file.url.isNullOrBlank(), onOpen = onOpen
    )
}

@Composable
private fun AttachmentTile(
    title: String,
    type: String,
    icon: ImageVector,
    tint: Color,
    action: String,
    enabled: Boolean,
    loading: Boolean = false,
    onOpen: () -> Unit,
    onDownload: (() -> Unit)? = null
) {
    MeshCard(Modifier.fillMaxWidth(), level = MeshCardLevel.FLAT) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).background(tint.copy(alpha = .13f), MaterialTheme.shapes.small), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(21.dp), tint)
            }
            Column(Modifier.weight(1f)) {
                Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(type, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (loading) {
                CircularProgressIndicator(Modifier.size(21.dp), strokeWidth = 2.dp)
            } else {
                MeshTextButton(onClick = onOpen, enabled = enabled, contentPadding = PaddingValues(horizontal = 4.dp)) { Text(action) }
                if (onDownload != null) IconButton(onClick = onDownload, modifier = Modifier.size(48.dp)) {
                    Icon(ReMeshIcons.Download, "Скачать")
                }
            }
        }
    }
}

private fun getFileVisuals(extension: String): Pair<ImageVector, Color> {
    return when (extension.lowercase()) {
        "pdf" -> ReMeshIcons.PictureAsPdf to Color(0xFFE53935)
        "odt", "doc", "docx" -> ReMeshIcons.Description to Color(0xFF1E88E5)
        "xls", "xlsx", "csv" -> ReMeshIcons.TableChart to Color(0xFF43A047)
        "ppt", "pptx" -> ReMeshIcons.Slideshow to Color(0xFFFB8C00)
        "zip", "rar", "7z", "tar", "gz" -> ReMeshIcons.FolderZip to Color(0xFF8E24AA)
        "png", "jpg", "jpeg", "webp", "gif" -> ReMeshIcons.Image to Color(0xFF00ACC1)
        else -> ReMeshIcons.InsertDriveFile to Color(0xFF5C6BC0)
    }
}
