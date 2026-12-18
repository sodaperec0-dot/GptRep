package ru.mesh.expressive.ui.components

import ru.mesh.expressive.ui.icons.ReMeshIcons
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import ru.mesh.expressive.ui.components.MeshButton as Button
import ru.mesh.expressive.ui.components.MeshFilledTonalButton as FilledTonalButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import ru.mesh.expressive.data.model.AcademicClassRankItem
import ru.mesh.expressive.data.model.LessonScheduleItem
import ru.mesh.expressive.util.remoteLessonId
import ru.mesh.expressive.data.model.MarkDateFormatter
import ru.mesh.expressive.ui.theme.*
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LessonDetailBottomSheet(viewModel: MeshMainViewModel) {
    val selectedLesson by viewModel.selectedLessonForDetails.collectAsState()
    val isLoading by viewModel.isLessonDetailsLoading.collectAsState()
    val isUploadingWorkPhoto by viewModel.isUploadingWorkPhoto.collectAsState()
    val uploadedWorkPhotosMap by viewModel.uploadedWorkPhotos.collectAsState()
    val workPhotoUploadError by viewModel.workPhotoUploadError.collectAsState()
    val context = LocalContext.current

    var pendingCameraUriStr by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }

    val photoPickerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        viewModel.finishPhotoPicker(uri, context)
    }

    val cameraLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.TakePicture()
    ) { success ->
        viewModel.finishPhotoPicker(pendingCameraUriStr?.takeIf { success }?.let(Uri::parse), context)
        pendingCameraUriStr = null
    }

    if (selectedLesson != null) {
        val lesson = selectedLesson!!
        val fullScreen by viewModel.fullScreenDetails.collectAsState()
        var detailTab by androidx.compose.runtime.saveable.rememberSaveable(lesson.id) { mutableIntStateOf(0) }
        val aboutScroll = rememberScrollState()
        val homeworkScroll = rememberScrollState()
        val marksScroll = rememberScrollState()
        val homeworkList by viewModel.homeworkList.collectAsState()
        val eventId = lesson.remoteLessonId()
        val linkedHomework = homeworkList.filter { eventId != null && it.lessonId == eventId }
        MeshDetailPane(
            title = lesson.subject,
            fullScreen = ru.mesh.expressive.ui.theme.LocalUiCustomization.current.fullScreen(ru.mesh.expressive.ui.theme.UiOption.LESSON_DETAIL, fullScreen),
            onClose = { viewModel.closeLessonDetails() },
            origin = viewModel.lessonTransitionOrigin
        ) {
            Column {
            MeshScrollableTabs(detailTab, Modifier.padding(horizontal = 12.dp)) {
                listOf("Об уроке", "Домашнее задание", "Оценки").forEachIndexed { index, label ->
                    Tab(selected = index == detailTab, onClick = { detailTab = index }, text = { Text(label, maxLines = 1) })
                }
            }
            val detailOptions = ru.mesh.expressive.ui.theme.LocalUiCustomization.current
            val detailMotion = reMeshMotionEnabled()
            val detailFluid = LocalFluidEffectsAllowed.current && detailOptions[ru.mesh.expressive.ui.theme.UiOption.FOCUS_MODE] == 0
            val detailHighContrast = detailOptions[ru.mesh.expressive.ui.theme.UiOption.HIGH_CONTRAST] == 1
            val detailTransitionStyle = detailOptions[ru.mesh.expressive.ui.theme.UiOption.TRANSITION_STYLE]
            androidx.compose.animation.AnimatedContent(
                targetState = detailTab,
                transitionSpec = {
                    reMeshDepthTransition(
                        direction = if (targetState >= initialState) 1 else -1,
                        vertical = false,
                        tuning = detailOptions.motionTuning,
                        enabled = detailMotion,
                        fluid = detailFluid,
                        highContrast = detailHighContrast,
                        transitionStyle = detailTransitionStyle
                    )
                },
                label = "lessonDetailTab"
            ) { activeTab ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(listOf(aboutScroll, homeworkScroll, marksScroll)[activeTab])
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            ) {
                val (normalizedLessonFiles, normalizedLessonTests) = remember(lesson.fileMaterials, lesson.testMaterials) {
                    ru.mesh.expressive.data.repository.partitionTestAndFileMaterials(
                        lesson.fileMaterials,
                        lesson.testMaterials
                    )
                }

                if (activeTab == 0) {
                // Aurora hero: respects the same glass opacity, outline and radius as the dashboard.
                MeshCard(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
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
                                color = androidx.compose.ui.graphics.lerp(MaterialTheme.colorScheme.primaryContainer, ru.mesh.expressive.ui.screens.subjectAccent(lesson.subject), .22f),
                                modifier = Modifier.size(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = ReMeshIcons.MenuBook,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            LessonDetailTitle(lesson.subject, viewModel.lessonTransitionOrigin,
                                ru.mesh.expressive.ui.screens.subjectAccent(lesson.subject), Modifier.weight(1f))

                            val hasMarkOrPoint = lesson.mark != null || lesson.isPoint || !lesson.rawMark.isNullOrBlank()
                            if (hasMarkOrPoint) {
                                val isPoint = lesson.isPoint || lesson.rawMark?.endsWith(".") == true || lesson.rawMark == "."
                                val markText = when {
                                    !lesson.rawMark.isNullOrBlank() -> lesson.rawMark!!
                                    lesson.isPoint -> if (lesson.mark != null) "${lesson.mark}." else "•"
                                    lesson.mark != null -> "${lesson.mark}"
                                    else -> "•"
                                }
                                val (markBg, markFg) = when {
                                    isPoint -> ScoreOrangeContainer to ScoreOrange
                                    (lesson.mark ?: 0) >= 4 -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
                                    else -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
                                }

                                Surface(
                                    shape = M3Cookie7Shape(points = 8),
                                    color = markBg,
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(M3Cookie7Shape(points = 8))
                                        .clickable {
                                            viewModel.openMarkDetails(lesson)
                                        }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = markText,
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = markFg
                                        )
                                    }
                                }
                            }
                        }

                        val hasTime = lesson.startTime.isNotBlank() && lesson.endTime.isNotBlank()
                        val hasRoom = lesson.room.isNotBlank()
                        val teacher = ru.mesh.expressive.shared.LessonTeacher(lesson.teacherName, lesson.teacherSpecialty)
                        ru.mesh.expressive.ui.screens.LessonStatusBadges(lesson, Modifier.padding(top = 10.dp))
                        if (hasTime || hasRoom) {
                            Spacer(modifier = Modifier.height(12.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (hasTime) {
                                    item {
                                        Surface(
                                            shape = PillShape,
                                            color = MaterialTheme.colorScheme.surfaceContainerHighest
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                Icon(
                                                    ReMeshIcons.Schedule,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(14.dp),
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                                Text(
                                                    text = "${lesson.startTime} – ${lesson.endTime}",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                    }
                                }
                                if (hasRoom) {
                                    item {
                                        Surface(
                                            shape = PillShape,
                                            color = MaterialTheme.colorScheme.surfaceContainerHighest
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                Icon(
                                                    ReMeshIcons.MeetingRoom,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(14.dp),
                                                    tint = MaterialTheme.colorScheme.secondary
                                                )
                                                Text(
                                                    text = lesson.room,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Medium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }

                            }
                        }
                        if (teacher.visibleName != null || teacher.visibleSpecialty != null) {
                            Spacer(Modifier.height(12.dp))
                            LessonTeacherCard(teacher)
                        }
                    }
                }

                if (isLoading) {
                    Spacer(modifier = Modifier.height(12.dp))
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                }
                if (activeTab == 1) {
                    linkedHomework.forEachIndexed { index, task ->
                        FilledTonalButton(onClick = { viewModel.openHomeworkDetails(task) }) {
                            val title = if (linkedHomework.size == 1) "Открыть задание"
                                else "Задание ${index + 1} · ${task.description.take(64)}"
                            Text(title, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                    }
                // Сегментированная группа: Тема урока + Домашнее задание (M3 Expressive: зазор 2.dp)
                val hasTopic = !lesson.topic.isNullOrBlank()
                val lessonSegCount = if (hasTopic) 2 else 1
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (hasTopic) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = expressiveSheetSegmentShape(0, lessonSegCount),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        ReMeshIcons.MenuBook,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Тема урока",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = lesson.topic!!,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    val hwShape = expressiveSheetSegmentShape(if (hasTopic) 1 else 0, lessonSegCount)
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(hwShape)
                            .then(
                                if (!lesson.homework.isNullOrBlank()) {
                                    Modifier.clickable {
                                        val linked = linkedHomework.singleOrNull { it.description.trim() == lesson.homework.trim() }
                                        viewModel.openHomeworkDetails(
                                            linked ?: ru.mesh.expressive.data.model.HomeworkItem(
                                                id = lesson.id,
                                                lessonId = eventId,
                                                subject = lesson.subject,
                                                subjectId = lesson.subjectId,
                                                description = lesson.homework,
                                                date = lesson.date,
                                                dueDate = lesson.date,
                                                teacherFiles = normalizedLessonFiles,
                                                testMaterials = normalizedLessonTests,
                                                hasDigitalTest = normalizedLessonTests.isNotEmpty(),
                                                materialsCount = normalizedLessonFiles.size + normalizedLessonTests.size
                                            )
                                        )
                                    }
                                } else Modifier
                            ),
                        shape = hwShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        ReMeshIcons.EditNote,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.secondary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Заданное на этот урок задание",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                                if (!lesson.homework.isNullOrBlank()) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                ReMeshIcons.ChevronRight,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            if (!lesson.homework.isNullOrBlank()) {
                                Text(
                                    text = lesson.homework,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            } else {
                                Text(
                                    text = "Домашнее задание на этот урок не задано",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                }
                if (activeTab != 2) {
                // Teacher Files Card
                if (normalizedLessonFiles.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    TeacherAttachmentsSection(
                        files = normalizedLessonFiles,
                        viewModel = viewModel
                    )
                }

                }
                if (activeTab == 0 && eventId != null && !lesson.isCanceled && viewModel.isLoggedIn) {
                // Student Work Photo Attachment Card
                Spacer(modifier = Modifier.height(12.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = ExpressiveSheetCardShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    ReMeshIcons.AddAPhoto,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Фото работы к уроку",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (isUploadingWorkPhoto) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                            }
                        }

                        val uploadedForLesson = uploadedWorkPhotosMap[eventId].orEmpty()
                        if (uploadedForLesson.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            uploadedForLesson.forEach { fileName ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(vertical = 2.dp)
                                ) {
                                    Icon(
                                        ReMeshIcons.CheckCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = ScoreGreen
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = fileName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        if (!workPhotoUploadError.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = workPhotoUploadError!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    viewModel.startPhotoPicker(lesson) {
                                        photoPickerLauncher.launch(
                                            androidx.activity.result.PickVisualMediaRequest(
                                                androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
                                            )
                                        )
                                    }
                                },
                                enabled = !isUploadingWorkPhoto,
                                shape = PillShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Icon(
                                    ReMeshIcons.PhotoLibrary,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(if (isUploadingWorkPhoto) "Загрузка..." else "Прикрепить фото")
                            }

                            ExpressiveIconButton(
                                tooltipText = "Сделать фото",
                                onClick = {
                                    viewModel.startPhotoPicker(lesson) {
                                        val tempFile = java.io.File(
                                            context.cacheDir,
                                            "IMG_${System.currentTimeMillis()}.jpg"
                                        )
                                        val uri = androidx.core.content.FileProvider.getUriForFile(
                                            context,
                                            "${context.packageName}.fileprovider",
                                            tempFile
                                        )
                                        pendingCameraUriStr = uri.toString()
                                        cameraLauncher.launch(uri)
                                    }
                                },
                                enabled = !isUploadingWorkPhoto,
                                shape = RoundedCornerShape(16.dp),
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    ReMeshIcons.CameraAlt,
                                    contentDescription = "Сделать фото",
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            ExpressiveIconButton(
                                tooltipText = "Ломанный файл",
                                onClick = {
                                    val lessonId = lesson.id.replace("ev_", "").substringBefore("_").toLongOrNull()
                                    if (lessonId != null) {
                                        val brokenUri = ru.mesh.expressive.util.FakeCameraJpegGenerator
                                            .createBrokenCameraJpegUri(context)
                                        viewModel.uploadLessonWorkPhoto(lessonId, brokenUri, context)
                                    }
                                },
                                enabled = !isUploadingWorkPhoto,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.size(48.dp),
                                border = BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                                ),
                                contentColor = MaterialTheme.colorScheme.error
                            ) {
                                Icon(
                                    ReMeshIcons.BrokenImage,
                                    contentDescription = "Ломанный файл",
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                }
                if (activeTab == 1) {
                // Test Materials Card (Only Tests!)
                if (normalizedLessonTests.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = ExpressiveSheetCardShape,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    ReMeshIcons.Quiz,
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
                            normalizedLessonTests.forEach { testMat ->
                                TestAttachmentTile(testMat) {
                                    testMat.url?.let { viewModel.openTestExecution(it, "${lesson.subject}: ${testMat.title}") }
                                }
                            }
                        }
                    }
                }

                }
                if (activeTab == 2) {
                // If Mark exists or is point, card to view Mark details and class statistics
                val hasMarkCard = lesson.mark != null || lesson.isPoint || !lesson.rawMark.isNullOrBlank()
                if (hasMarkCard) {
                    Spacer(modifier = Modifier.height(12.dp))
                    val isPt = lesson.isPoint || lesson.rawMark?.endsWith(".") == true || lesson.rawMark == "."
                    val displayMark = when {
                        !lesson.rawMark.isNullOrBlank() -> lesson.rawMark!!
                        isPt -> if (lesson.mark != null) "${lesson.mark}." else "•"
                        lesson.mark != null -> "${lesson.mark}"
                        else -> "•"
                    }
                    val formattedPtDate = if (isPt && !lesson.pointDate.isNullOrBlank()) {
                        ru.mesh.expressive.util.DateUtils.formatPointDate(lesson.pointDate)
                    } else null

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                viewModel.openMarkDetails(lesson)
                            },
                        shape = ExpressiveSheetCardShape,
                        colors = CardDefaults.cardColors(
                            containerColor = if (isPt) ScoreOrangeContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = if (isPt) "Точка: $displayMark" else "Оценка: $displayMark",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isPt) ScoreOrange else MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    if (isPt) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Surface(
                                            shape = PillShape,
                                            color = ScoreOrange
                                        ) {
                                            Text(
                                                text = "Временная",
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White
                                            )
                                        }
                                    }
                                }
                                val form = lesson.markControlForm ?: "Ответ на уроке"
                                Text(
                                    text = "Форма: $form • Вес: ${lesson.markWeight}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (!formattedPtDate.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Выставляется до $formattedPtDate",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = ScoreOrange
                                    )
                                }
                            }
                            FilledTonalButton(
                                onClick = { viewModel.openMarkDetails(lesson) },
                                shape = PillShape
                            ) {
                                Text("Статистика", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                } else Text("За этот урок оценок пока нет.", Modifier.padding(vertical = 16.dp))
                }
            }
            }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MarkDetailBottomSheet(viewModel: MeshMainViewModel) {
    val selectedMarkLesson by viewModel.selectedMarkLesson.collectAsState()
    val detailedMark by viewModel.selectedMarkDetailed.collectAsState()
    val isDetailedLoading by viewModel.isMarkDetailedLoading.collectAsState()

    if (selectedMarkLesson != null) {
        val lesson = selectedMarkLesson!!
        val isDark = isSystemInDarkTheme()
        val isPoint = lesson.isPoint || (detailedMark?.isPoint == true) || lesson.rawMark?.endsWith(".") == true || (detailedMark?.value?.endsWith(".") == true) || lesson.rawMark == "."
        val isPointCorrected = detailedMark?.isPointCorrected == true || lesson.isPointCorrected || (detailedMark?.history.orEmpty().any { it.before?.isPoint == true || it.before?.value == "." })
        val markHistory = detailedMark?.history.orEmpty()
        val pointDateRaw = detailedMark?.pointDate ?: lesson.pointDate
        val formattedPointDate = ru.mesh.expressive.util.DateUtils.formatPointDate(pointDateRaw)
        val isExpired = lesson.isPointExpired || (detailedMark?.isPointExpired == true)
        val weightVal = detailedMark?.weight ?: lesson.markWeight

        val rawVal = detailedMark?.value ?: lesson.rawMark
        val displayVal = when {
            isPoint && isExpired -> if (lesson.mark != null && lesson.mark in 2..5) "${lesson.mark}" else "2"
            !rawVal.isNullOrBlank() -> rawVal
            isPoint -> if (lesson.mark != null) "${lesson.mark}." else "•"
            lesson.mark != null -> "${lesson.mark}"
            else -> "—"
        }
        val displayValFormatted = if (isPointCorrected && !isPoint && !displayVal.contains("*")) "$displayVal*" else displayVal

        val myMarkNumeric = when {
            isPoint && isExpired -> if (lesson.mark != null && lesson.mark in 2..5) lesson.mark else 2
            else -> lesson.mark ?: displayVal.removeSuffix(".").toIntOrNull()
        }

        val (markBadgeBg, markBadgeFg) = when {
            isPoint && isExpired -> (if (isDark) ScoreRedContainerDark else ScoreRedContainerLight) to (if (isDark) ScoreRedDark else ScoreRedLight)
            isPoint -> (if (isDark) Color(0xFF2C2218) else Color(0xFFFFF3E0)) to (if (isDark) Color(0xFFFFB74D) else Color(0xFFE65100))
            (myMarkNumeric ?: 0) >= 5 -> (if (isDark) ScoreGreenContainerDark else ScoreGreenContainerLight) to (if (isDark) ScoreGreenDark else ScoreGreenLight)
            (myMarkNumeric ?: 0) == 4 -> (if (isDark) ScoreBlueContainerDark else ScoreBlueContainerLight) to (if (isDark) ScoreBlueDark else ScoreBlueLight)
            (myMarkNumeric ?: 0) == 3 -> (if (isDark) ScoreOrangeContainerDark else ScoreOrangeContainerLight) to (if (isDark) ScoreOrangeDark else ScoreOrangeLight)
            else -> (if (isDark) ScoreRedContainerDark else ScoreRedContainerLight) to (if (isDark) ScoreRedDark else ScoreRedLight)
        }

        val fullScreen by viewModel.fullScreenDetails.collectAsState()
        MeshDetailPane(
            title = "Оценка",
            fullScreen = ru.mesh.expressive.ui.theme.LocalUiCustomization.current.fullScreen(ru.mesh.expressive.ui.theme.UiOption.MARK_DETAIL, fullScreen),
            onClose = { viewModel.closeMarkDetails() },
            origin = viewModel.markTransitionOrigin
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            ) {
                val noteId = lesson.markId?.toString() ?: lesson.id.takeIf(String::isNotBlank)
                val noteKey = noteId?.let { "mark:$it" }.orEmpty()
                PersonalNoteAction(viewModel, ru.mesh.expressive.data.model.PersonalNoteTarget(noteKey, lesson.subject, lesson.subjectId))
                // Grade & Subject header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = M3Cookie7Shape(points = 8),
                        color = markBadgeBg,
                        modifier = Modifier.size(60.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            val weightSuper = formatWeightSuperscript(weightVal)
                            Text(
                                text = "$displayValFormatted$weightSuper",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = markBadgeFg
                            )
                            if (isPoint) {
                                val dotColor = if (isExpired) {
                                    if (isDark) Color(0xFFFF5252) else Color(0xFFD32F2F)
                                } else {
                                    if (isDark) Color(0xFFFFB74D) else Color(0xFFE65100)
                                }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 6.dp, y = (-2).dp)
                                        .size(6.5.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = lesson.subject,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (isPoint) {
                                Spacer(modifier = Modifier.width(8.dp))
                                if (isExpired) {
                                    Surface(
                                        shape = PillShape,
                                        color = if (isDark) ScoreRedContainerDark else ScoreRedContainerLight
                                    ) {
                                        Text(
                                            text = "Точка истекла",
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isDark) ScoreRedDark else ScoreRedLight
                                        )
                                    }
                                } else {
                                    Surface(
                                        shape = PillShape,
                                        color = if (isDark) Color(0xFF2C2218) else Color(0xFFFFF3E0)
                                    ) {
                                        Text(
                                            text = if (!formattedPointDate.isNullOrBlank()) "Точка до $formattedPointDate" else "Точка",
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isDark) Color(0xFFFFB74D) else Color(0xFFE65100)
                                        )
                                    }
                                }
                            } else if (isPointCorrected) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    shape = PillShape,
                                    color = if (isDark) ScoreBlueContainerDark else ScoreBlueContainerLight
                                ) {
                                    Text(
                                        text = "Точка исправлена на $displayVal",
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isDark) ScoreBlueDark else ScoreBlueLight
                                    )
                                }
                            }
                        }
                        val form = detailedMark?.controlFormName ?: lesson.markControlForm ?: "Ответ на уроке"
                        Text(
                            text = "Форма контроля: $form",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Вес оценки: $weightVal",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // If it is an active point, display info card with point expiration date
                if (isPoint && !isExpired) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isDark) Color(0xFF2C2218) else Color(0xFFFFF3E0)
                        ),
                        border = BorderStroke(1.dp, if (isDark) Color(0xFFFB843D).copy(alpha = 0.45f) else Color(0xFFFFCC80))
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                ReMeshIcons.HourglassTop,
                                contentDescription = null,
                                tint = if (isDark) Color(0xFFFFB74D) else Color(0xFFE65100),
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = if (!formattedPointDate.isNullOrBlank()) "Будет выставлена: $formattedPointDate" else "Временная отметка (точка)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isDark) Color(0xFFFFB74D) else Color(0xFFE65100)
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Пока оценка не выставлена окончательно, есть возможность сдать работу или улучшить оценку.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                // Teacher comment if present
                val commentText = detailedMark?.comment ?: lesson.markComment
                if (!commentText.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                ReMeshIcons.Comment,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = commentText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // Date and time
                Spacer(modifier = Modifier.height(12.dp))
                val lessonDate = ru.mesh.expressive.util.DateUtils.formatRelativeDate(lesson.date)
                if (lessonDate.isNotBlank()) Text("Дата урока: $lessonDate", style = MaterialTheme.typography.bodyMedium)
                val rawCreatedAt = detailedMark?.createdAt ?: lesson.markCreatedAt.orEmpty()
                val formattedDate = ru.mesh.expressive.util.DateUtils.formatRelativeDateTime(rawCreatedAt)
                if (formattedDate.isNotBlank()) {
                    Surface(
                        shape = ExpressiveSheetCardShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                ReMeshIcons.AccessTime,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Дата выставления: $formattedDate",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // Прикрепленные учителем сканы/фото работы («Результаты»)
                val resultFiles = detailedMark?.allResultFiles.orEmpty()
                if (resultFiles.isNotEmpty()) {
                    val context = LocalContext.current
                    var previewImageUrl by remember { mutableStateOf<String?>(null) }

                    Spacer(modifier = Modifier.height(14.dp))
                    Surface(
                        shape = ExpressiveSheetCardShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    ReMeshIcons.PhotoLibrary,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Результаты",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(resultFiles.size) { index ->
                                    val file = resultFiles[index]
                                    val url = file.fileUrl.orEmpty()
                                    val ext = (file.type ?: url.substringAfterLast('.', "")).lowercase()
                                    val displayFileName = file.fileName?.takeIf { it.isNotBlank() }
                                        ?: "Файл ${file.ordinal ?: (index + 1)}${if (ext.isNotBlank()) ".$ext" else ""}"
                                    val isImage = ext in listOf("jpg", "jpeg", "png", "webp", "gif", "bmp") ||
                                        url.contains(".jpg", ignoreCase = true) ||
                                        url.contains(".jpeg", ignoreCase = true) ||
                                        url.contains(".png", ignoreCase = true) ||
                                        url.contains(".webp", ignoreCase = true)
                                    Box(
                                        modifier = Modifier
                                            .size(width = 144.dp, height = 104.dp)
                                            .clip(ExpressiveSheetInnerShape)
                                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                            .clickable {
                                                if (isImage) {
                                                    previewImageUrl = url
                                                } else {
                                                    viewModel.openAttachment(context, url, displayFileName)
                                                }
                                            }
                                    ) {
                                        if (isImage) {
                                            AsyncImage(
                                                model = ImageRequest.Builder(context)
                                                    .data(url)
                                                    .crossfade(true)
                                                    .build(),
                                                contentDescription = displayFileName,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(10.dp),
                                                verticalArrangement = Arrangement.Center,
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                Icon(
                                                    ReMeshIcons.InsertDriveFile,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                                Spacer(modifier = Modifier.height(4.dp))
                                                Text(
                                                    text = displayFileName,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 2,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                        Surface(
                                            shape = CircleShape,
                                            color = Color.Black.copy(alpha = 0.62f),
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(8.dp)
                                                .size(28.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = if (isImage) ReMeshIcons.ZoomIn else ReMeshIcons.OpenInNew,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (previewImageUrl != null) {
                        var zoomScale by remember(previewImageUrl) { mutableFloatStateOf(1f) }
                        var zoomOffset by remember(previewImageUrl) { mutableStateOf(Offset.Zero) }
                        Dialog(
                            onDismissRequest = { previewImageUrl = null },
                            properties = DialogProperties(usePlatformDefaultWidth = false)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .reMeshDialogEntrance(previewImageUrl!!, offsetDp = 10f)
                                    .background(Color.Black.copy(alpha = 0.94f))
                                    .pointerInput(previewImageUrl) {
                                        detectTransformGestures { _, pan, zoom, _ ->
                                            val newScale = (zoomScale * zoom).coerceIn(1f, 4f)
                                            zoomScale = newScale
                                            zoomOffset = if (newScale > 1f) zoomOffset + pan else Offset.Zero
                                        }
                                    }
                            ) {
                                AsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(previewImageUrl)
                                        .crossfade(true)
                                        .build(),
                                    contentDescription = "Скан работы",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            scaleX = zoomScale
                                            scaleY = zoomScale
                                            translationX = zoomOffset.x
                                            translationY = zoomOffset.y
                                        }
                                )
                                ExpressiveIconButton(
                                    onClick = { previewImageUrl = null },
                                    tooltipText = "Закрыть",
                                    containerColor = Color.Black.copy(alpha = 0.6f),
                                    contentColor = Color.White,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .statusBarsPadding()
                                        .padding(16.dp)
                                ) {
                                    Icon(ReMeshIcons.Close, contentDescription = "Закрыть")
                                }
                            }
                        }
                    }
                }

                // History of mark corrections (matching original MESH getFlatMarksHistory)
                if (markHistory.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Surface(
                        shape = ExpressiveSheetCardShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    ReMeshIcons.History,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "История изменений",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                            markHistory.forEachIndexed { idx, hItem ->
                                val beforeVal = when {
                                    hItem.before?.isPoint == true || hItem.before?.value == "." -> "• Точка"
                                    !hItem.before?.value.isNullOrBlank() -> hItem.before?.value!!
                                    else -> "• Точка"
                                }
                                val afterVal = when {
                                    hItem.after?.isPoint == true || hItem.after?.value == "." -> "• Точка"
                                    !hItem.after?.value.isNullOrBlank() -> hItem.after?.value!!
                                    else -> displayVal
                                }
                                val dateBeforeStr = hItem.before?.createdAt ?: hItem.date ?: ""
                                val dateAfterStr = hItem.after?.createdAt ?: hItem.date ?: ""
                                val formattedDateBefore = if (dateBeforeStr.isNotBlank()) ru.mesh.expressive.util.DateUtils.formatRelativeDateTime(dateBeforeStr) else ""
                                val formattedDateAfter = if (dateAfterStr.isNotBlank()) ru.mesh.expressive.util.DateUtils.formatRelativeDateTime(dateAfterStr) else ""

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    // Before Node
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Surface(
                                            shape = PillShape,
                                            color = if (beforeVal.contains("Точка"))
                                                (if (isDark) Color(0xFF2C2218) else Color(0xFFFFF3E0))
                                            else
                                                MaterialTheme.colorScheme.surfaceContainerHighest
                                        ) {
                                            Text(
                                                text = beforeVal,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = if (beforeVal.contains("Точка"))
                                                    (if (isDark) Color(0xFFFFB74D) else Color(0xFFE65100))
                                                else
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (formattedDateBefore.isNotBlank()) {
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = formattedDateBefore,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    // Arrow Connector
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier
                                            .padding(horizontal = 8.dp)
                                            .size(28.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = ReMeshIcons.ArrowForward,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }

                                    // After Node
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        val afterNum = afterVal.removeSuffix("*").toIntOrNull()
                                        val (afterBg, afterFg) = when {
                                            afterVal.contains("Точка") -> (if (isDark) Color(0xFF2C2218) else Color(0xFFFFF3E0)) to (if (isDark) Color(0xFFFFB74D) else Color(0xFFE65100))
                                            (afterNum ?: 0) >= 5 -> (if (isDark) ScoreGreenContainerDark else ScoreGreenContainerLight) to (if (isDark) ScoreGreenDark else ScoreGreenLight)
                                            (afterNum ?: 0) == 4 -> (if (isDark) ScoreBlueContainerDark else ScoreBlueContainerLight) to (if (isDark) ScoreBlueDark else ScoreBlueLight)
                                            (afterNum ?: 0) == 3 -> (if (isDark) ScoreOrangeContainerDark else ScoreOrangeContainerLight) to (if (isDark) ScoreOrangeDark else ScoreOrangeLight)
                                            else -> (if (isDark) ScoreRedContainerDark else ScoreRedContainerLight) to (if (isDark) ScoreRedDark else ScoreRedLight)
                                        }
                                        Surface(
                                            shape = PillShape,
                                            color = afterBg
                                        ) {
                                            Text(
                                                text = if (afterVal.contains("Точка") || afterVal.contains("*")) afterVal else "$afterVal*",
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = afterFg
                                            )
                                        }
                                        if (formattedDateAfter.isNotBlank()) {
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = formattedDateAfter,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                                if (idx < markHistory.size - 1) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(vertical = 8.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                OfficialClassResults(detailedMark?.classResults, myMarkNumeric, isDetailedLoading)
            }
        }
    }
}

@Composable
private fun OfficialClassResults(
    results: ru.mesh.expressive.data.model.ClassResultsDTO?,
    ownMark: Int?,
    loading: Boolean
) {
    val rows = results?.marksDistributions.orEmpty().filter { it.markValue?.five in 1..5 }
        .sortedByDescending { it.markValue?.five }
    var expanded by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val total = results?.totalStudents ?: rows.sumOf { it.numberOfStudents ?: 0 }
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Результаты класса", style = MaterialTheme.typography.titleMedium)
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if (rows.isEmpty()) Text("МЭШ не предоставил распределение по этой работе.", color = colors.onSurfaceVariant)
            else {
                val own = rows.firstOrNull { it.markValue?.five == ownMark }
                val ownPercent = own?.percentageOfStudents
                if (ownPercent != null) Text("$ownPercent% получили такую же оценку")
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Свернуть" else "Показать распределение")
                }
                if (expanded) {
                    if (total > 0) Text("Получили оценку: $total")
                    val counts = rows.mapNotNull { it.numberOfStudents }
                    if (counts.size == rows.size && counts.sum() > 0 && counts.sum() == total) {
                        val average = rows.sumOf { (it.markValue?.five ?: 0) * (it.numberOfStudents ?: 0) }.toDouble() / total
                        Text("Средний балл: %.2f".format(average))
                    }
                    val motion = reMeshMotionEnabled()
                    for (row in rows) {
                        val mark = row.markValue?.five
                        val pct = row.percentageOfStudents ?: row.numberOfStudents?.takeIf { total > 0 }?.let { it * 100 / total }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("$mark", style = MaterialTheme.typography.titleLarge)
                            Column(Modifier.weight(1f)) {
                                if (pct != null) {
                                    val animation = remember { androidx.compose.animation.core.Animatable(0f) }
                                    LaunchedEffect(pct, motion) {
                                        animation.animateTo((pct / 100f).coerceIn(0f, 1f), reMeshTween(350, motion))
                                    }
                                    LinearProgressIndicator(progress = { animation.value }, modifier = Modifier.fillMaxWidth(),
                                        color = if (mark == ownMark) colors.primary else colors.secondary)
                                }
                                Text(listOfNotNull(pct?.let { "$it%" }, row.numberOfStudents?.let { "$it уч." },
                                    "Ваша оценка".takeIf { mark == ownMark }).joinToString(" · "))
                            }
                        }
                    }
                }
            }
        }
    }
}


/** A separate, wrapping row keeps long teacher names accessible without horizontal scrolling. */
@Composable
private fun LessonTeacherCard(teacher: ru.mesh.expressive.shared.LessonTeacher) {
    MeshCard(modifier = Modifier.fillMaxWidth(), containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.size(40.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(ReMeshIcons.Person, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(20.dp))
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Преподаватель", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                teacher.visibleName?.let { Text(it, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface) }
                teacher.visibleSpecialty?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}
