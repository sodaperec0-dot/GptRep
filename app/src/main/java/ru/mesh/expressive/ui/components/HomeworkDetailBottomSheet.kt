package ru.mesh.expressive.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import ru.mesh.expressive.ui.components.MeshButton as Button
import ru.mesh.expressive.ui.components.MeshFilledTonalButton as FilledTonalButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import ru.mesh.expressive.ui.theme.ExpressiveBottomSheetShape
import ru.mesh.expressive.ui.theme.ExpressiveSheetCardShape
import ru.mesh.expressive.ui.theme.PillShape
import ru.mesh.expressive.ui.theme.expressiveSheetSegmentShape
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel
import ru.mesh.expressive.util.DateUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeworkDetailBottomSheet(viewModel: MeshMainViewModel) {
    val selectedHw by viewModel.selectedHomeworkForDetails.collectAsState()
    val isLoadingMaterials by viewModel.isLoadingHomeworkMaterials.collectAsState()

    if (selectedHw != null) {
        val hw = selectedHw!!
        ModalBottomSheet(
            onDismissRequest = { viewModel.closeHomeworkDetails() },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            windowInsets = WindowInsets(0, 0, 0, 0),
            shape = ExpressiveBottomSheetShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            dragHandle = {
                BottomSheetDefaults.DragHandle(
                    width = 32.dp,
                    height = 4.dp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                )
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            ) {
                val noteKey = hw.id.takeIf(String::isNotBlank)?.let { "homework:$it" }.orEmpty()
                PersonalNoteAction(viewModel, ru.mesh.expressive.data.model.PersonalNoteTarget(noteKey, hw.subject, hw.subjectId))
                // Hero Header (M3 Expressive)
                Surface(
                    shape = ExpressiveSheetCardShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (hw.isDone) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Assignment,
                                        contentDescription = null,
                                        tint = if (hw.isDone) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }

                            Text(
                                text = hw.subject,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        val targetDisplay = if (hw.targetDate.isNotBlank()) hw.targetDate else hw.dueDate
                        val dueDisplay = if (hw.dueDate.isNotBlank()) hw.dueDate else targetDisplay
                        val hasDiff = hw.rawTargetDate.isNotBlank() && hw.rawDueDate.isNotBlank() && hw.rawTargetDate != hw.rawDueDate
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = PillShape,
                                color = if (hw.isDone) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (hw.isDone) Icons.Default.Check else Icons.Default.Schedule,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                        tint = if (hw.isDone) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Text(
                                        text = if (hw.isDone) "Выполнено" else "Не выполнено",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (hw.isDone) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                            if (targetDisplay.isNotBlank()) {
                                Surface(
                                    shape = PillShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest
                                ) {
                                    Text(
                                        text = if (hasDiff) "На $targetDisplay • до $dueDisplay" else "Срок: $targetDisplay",
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Сегментированная группа: описание задания + даты (M3 Expressive: зазор 2.dp, 20.dp / 6.dp)
                val assignedRaw = hw.assignedDate.ifBlank { hw.date }
                val assignedFormatted = DateUtils.formatRelativeDateTime(assignedRaw)
                val targetText = if (hw.targetDate.isNotBlank()) hw.targetDate else hw.rawTargetDate
                val dueText = if (hw.dueDate.isNotBlank()) hw.dueDate else hw.rawDueDate
                val hasDateInfo = targetText.isNotBlank() || (dueText.isNotBlank() && dueText != targetText) || assignedFormatted.isNotBlank()
                val segCount = if (hasDateInfo) 2 else 1

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = expressiveSheetSegmentShape(0, segCount),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.EditNote,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Задание",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = hw.description.ifBlank { "Описание задания отсутствует" },
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Normal,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    if (hasDateInfo) {
                        Surface(
                            shape = expressiveSheetSegmentShape(1, segCount),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (targetText.isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.School,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Задано на урок: $targetText",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        if (dueText.isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.Timer,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.tertiary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Срок сдачи (истекает): $dueText",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        if (assignedFormatted.isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.AccessTime,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Выдано учителем: $assignedFormatted",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Normal,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        }
                    }
                    }
                }

                val (normalizedTeacherFiles, normalizedTestMaterials) = remember(hw.teacherFiles, hw.testMaterials) {
                    ru.mesh.expressive.data.repository.partitionTestAndFileMaterials(
                        hw.teacherFiles,
                        hw.testMaterials
                    )
                }

                // Прикрепленные тесты (ЦДЗ) из деталей урока
                if (normalizedTestMaterials.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = ExpressiveSheetCardShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.Quiz,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.tertiary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Прикрепленные тесты (ЦДЗ)",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            normalizedTestMaterials.forEach { testMat ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = testMat.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = testMat.typeName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (!testMat.url.isNullOrBlank()) {
                                        Button(
                                            onClick = {
                                                viewModel.openTestExecution(testMat.url, "${hw.subject}: ${testMat.title}")
                                            },
                                            shape = PillShape,
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                                        ) {
                                            Text("Выполнить", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else if (hw.hasDigitalTest || !hw.digitalTestUrl.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = ExpressiveSheetCardShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(
                                        Icons.Default.Quiz,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                        tint = MaterialTheme.colorScheme.tertiary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = "Цифровой тест",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = when {
                                                !hw.digitalTestUrl.isNullOrBlank() -> "Задание из библиотеки МЭШ"
                                                isLoadingMaterials -> "Загружаем ссылку на задание..."
                                                else -> "Не удалось получить ссылку на тест"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                val directUrl = hw.digitalTestUrl?.takeIf { it.isNotBlank() }
                                when {
                                    directUrl != null -> {
                                        Button(
                                            onClick = {
                                                viewModel.openTestExecution(directUrl, "${hw.subject}: Тест")
                                            },
                                            shape = PillShape
                                        ) {
                                            Text("Выполнить", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                    isLoadingMaterials -> {
                                        FilledTonalButton(
                                            onClick = {},
                                            enabled = false,
                                            shape = PillShape
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(14.dp),
                                                strokeWidth = 2.dp
                                            )
                                        }
                                    }
                                    else -> {
                                        FilledTonalButton(
                                            onClick = { viewModel.openHomeworkDetails(hw, forceRefresh = true) },
                                            shape = PillShape
                                        ) {
                                            Text("Повторить", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Файлы от учителя
                val allTeacherFiles = (normalizedTeacherFiles + hw.attachments.map { att ->
                    val cleanTitle = att.name.ifBlank { "Файл задания" }
                    val ext = cleanTitle.substringAfterLast('.', "").lowercase()
                    val cleanTypeName = when (ext) {
                        "pdf" -> "PDF документ"
                        "odt" -> "Документ ODT"
                        "doc", "docx" -> "Документ Word"
                        "ppt", "pptx" -> "Презентация PowerPoint"
                        "xls", "xlsx" -> "Таблица Excel"
                        "zip", "rar", "7z" -> "Архив"
                        "png", "jpg", "jpeg" -> "Изображение"
                        else -> "Файл задания"
                    }
                    ru.mesh.expressive.data.model.LessonMaterialItem(
                        title = cleanTitle,
                        typeName = cleanTypeName,
                        url = att.url,
                        isFile = true
                    )
                }).distinctBy { it.url ?: it.title }

                if (allTeacherFiles.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    TeacherAttachmentsSection(
                        files = allTeacherFiles,
                        viewModel = viewModel
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Status toggle button
                Button(
                    onClick = {
                        viewModel.toggleHomework(hw.id)
                        viewModel.closeHomeworkDetails()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = PillShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (hw.isDone) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primary,
                        contentColor = if (hw.isDone) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(
                        if (hw.isDone) Icons.Default.Close else Icons.Default.Check,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (hw.isDone) "Вернуть в невыполненные" else "Отметить выполненным",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
