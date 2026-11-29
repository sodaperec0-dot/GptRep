package ru.mesh.expressive.ui.components

import ru.mesh.expressive.ui.icons.ReMeshIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import ru.mesh.expressive.ui.components.MeshFilledTonalButton as FilledTonalButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.mesh.expressive.data.model.LessonMaterialItem
import ru.mesh.expressive.ui.theme.ExpressiveSheetCardShape
import ru.mesh.expressive.ui.theme.expressiveSheetSegmentShape
import ru.mesh.expressive.ui.theme.PillShape
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel
import ru.mesh.expressive.util.MeshFileDownloader

@Composable
fun TeacherAttachmentsSection(
    files: List<LessonMaterialItem>,
    viewModel: MeshMainViewModel,
    modifier: Modifier = Modifier
) {
    if (files.isEmpty()) return

    val context = LocalContext.current
    val downloadedFiles by viewModel.downloadedFileNames.collectAsState()
    val downloadingUrl by viewModel.currentlyDownloadingUrl.collectAsState()

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = ReMeshIcons.AttachFile,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "ФАЙЛЫ ОТ УЧИТЕЛЯ",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                letterSpacing = 1.sp
            )
            Spacer(modifier = Modifier.width(6.dp))
            Surface(
                shape = PillShape,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
            ) {
                Text(
                    text = "${files.size}",
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        files.forEachIndexed { idx, fileMat ->
            val ext = fileMat.title.substringAfterLast('.', "").lowercase()
            val (icon, tintColor) = getFileVisuals(ext)
            val isDownloaded = downloadedFiles.contains(fileMat.title) || MeshFileDownloader.isDownloaded(context, fileMat.title)
            val isCurrentDownloading = downloadingUrl == fileMat.url && !fileMat.url.isNullOrBlank()
            val segShape = expressiveSheetSegmentShape(idx, files.size)

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(segShape)
                    .clickable {
                        if (!fileMat.url.isNullOrBlank()) {
                            viewModel.openAttachment(context, fileMat.url, fileMat.title)
                        }
                    },
                shape = segShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(tintColor.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                            tint = tintColor
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = fileMat.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = fileMat.typeName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    if (isCurrentDownloading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.5.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else if (isDownloaded) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ExpressiveIconButton(
                                tooltipText = "Скачать",
                                shape = RoundedCornerShape(14.dp),
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                onClick = {
                                    if (!fileMat.url.isNullOrBlank()) {
                                        viewModel.downloadAttachment(context, fileMat.url, fileMat.title, openAfterDownload = false)
                                    }
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    ReMeshIcons.Download,
                                    contentDescription = "Скачать",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            FilledTonalButton(
                                onClick = {
                                    viewModel.openAttachment(context, fileMat.url.orEmpty(), fileMat.title)
                                },
                                shape = PillShape,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier.height(34.dp)
                            ) {
                                Icon(
                                    ReMeshIcons.Visibility,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Открыть", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    } else {
                        FilledTonalButton(
                            onClick = {
                                if (!fileMat.url.isNullOrBlank()) {
                                    viewModel.downloadAttachment(context, fileMat.url, fileMat.title, openAfterDownload = false)
                                }
                            },
                            shape = PillShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Icon(
                                ReMeshIcons.Download,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Скачать", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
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
