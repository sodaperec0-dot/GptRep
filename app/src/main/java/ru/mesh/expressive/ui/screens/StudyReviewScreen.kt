package ru.mesh.expressive.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import ru.mesh.expressive.data.model.StudyReview
import ru.mesh.expressive.data.model.StudyReviewPoint
import ru.mesh.expressive.ui.components.MeshCard
import ru.mesh.expressive.ui.components.MeshTextButton
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel
import java.util.UUID

@Composable
internal fun StudyReviewScreen(viewModel: MeshMainViewModel) {
    val session = viewModel.sessionManager
    val profile by viewModel.studentProfile.collectAsState()
    val context = LocalContext.current
    var reviews by remember(profile.id) { mutableStateOf(session.studyReviews) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var title by rememberSaveable { mutableStateOf("") }
    var training by rememberSaveable { mutableStateOf(false) }
    var trainerTopic by rememberSaveable { mutableStateOf("") }
    var reveal by rememberSaveable { mutableStateOf<String?>(null) }
    var photoError by rememberSaveable { mutableStateOf(false) }
    var pointPosition by remember { mutableStateOf<Offset?>(null) }
    var removing by rememberSaveable { mutableStateOf(false) }
    val selected = reviews.firstOrNull { it.id == selectedId }

    fun save(value: List<StudyReview>) {
        session.studyReviews = value
        reviews = value
    }
    fun update(value: StudyReview) {
        save(reviews.map { if (it.id == value.id) value else it })
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || selected == null) return@rememberLauncherForActivityResult
        photoError = runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            update(selected.copy(photo = uri.toString(), points = if (selected.photo == null || selected.photo == uri.toString()) selected.points else emptyList()))
        }.isFailure
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (selected == null && !training) {
            item {
                Text("Разбор контрольной", style = MaterialTheme.typography.headlineSmall)
                OutlinedTextField(title, { title = it.take(100) }, Modifier.fillMaxWidth(),
                    label = { Text("Предмет или название работы") }, singleLine = true)
                MeshTextButton(enabled = title.isNotBlank(), onClick = {
                    val review = StudyReview(UUID.randomUUID().toString(), title.trim())
                    save(reviews + review)
                    selectedId = review.id
                    title = ""
                }) { Text("Создать разбор") }
                MeshTextButton(onClick = { training = true }) { Text("Тренажёр ошибок") }
            }
            items(reviews, key = { it.id }) { review ->
                DiaryResultCard(review.title, "Пометок: ${review.points.size}") { selectedId = review.id }
            }
        } else if (training) {
            val cards = reviews.flatMap { review -> review.points.map { review to it } }
                .filter { !it.second.practiced && it.second.topic.contains(trainerTopic.trim(), ignoreCase = true) }
            item {
                MeshTextButton(onClick = { training = false; reveal = null }) { Text("К разборам") }
                Text("Тренажёр ошибок", style = MaterialTheme.typography.headlineSmall)
                OutlinedTextField(trainerTopic, { trainerTopic = it }, Modifier.fillMaxWidth(),
                    label = { Text("Фильтр по теме") }, singleLine = true)
                if (cards.isEmpty()) Text("Нет пометок для повторения")
            }
            items(cards, key = { it.second.id }) { (review, point) ->
                MeshCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text(point.topic, style = MaterialTheme.typography.titleMedium)
                        Text(review.title, style = MaterialTheme.typography.bodySmall)
                        if (reveal == point.id) {
                            Text(point.mistake)
                            if (point.question.isNotBlank()) Text("Вопрос учителю · ${point.question}")
                            MeshTextButton(onClick = {
                                update(review.copy(points = review.points.map {
                                    if (it.id == point.id) it.copy(practiced = true) else it
                                }))
                                reveal = null
                            }) { Text("Повторил") }
                        } else {
                            MeshTextButton(onClick = { reveal = point.id }) { Text("Показать разбор") }
                        }
                    }
                }
            }
        } else if (selected != null) {
            item {
                MeshTextButton(onClick = { selectedId = null }) { Text("К разборам") }
                Text(selected.title, style = MaterialTheme.typography.headlineSmall)
                if (selected.photo == null) {
                    MeshTextButton(onClick = { photoPicker.launch(arrayOf("image/*")) }) { Text("Прикрепить фото") }
                }
                if (photoError) Text("Фото недоступно. Выберите копию из памяти устройства.")
                if (selected.photo != null) Text("Коснитесь места на фото, где сняли баллы")
                else MeshTextButton(onClick = { pointPosition = Offset(0.5f, 0.5f) }) { Text("Добавить пометку без фото") }
            }
            selected.photo?.let { photo ->
                item {
                    val mint = MaterialTheme.colorScheme.primary
                    val onMint = MaterialTheme.colorScheme.onPrimary
                    var photoRatio by remember(photo) { mutableFloatStateOf(4f / 5f) }
                    Box(Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 440.dp)
                        .aspectRatio(photoRatio).pointerInput(selected.id, photo) {
                        detectTapGestures { p ->
                            pointPosition = Offset(p.x / size.width, p.y / size.height)
                        }
                    }) {
                        AsyncImage(
                            model = Uri.parse(photo),
                            contentDescription = "Фото проверенной работы",
                            modifier = Modifier.matchParentSize(),
                            contentScale = ContentScale.Fit,
                            onSuccess = { state ->
                                val drawable = state.result.drawable
                                if (drawable.intrinsicWidth > 0 && drawable.intrinsicHeight > 0) {
                                    photoRatio = (drawable.intrinsicWidth.toFloat() / drawable.intrinsicHeight).coerceIn(0.4f, 3f)
                                }
                            },
                            onError = { photoError = true }
                        )
                        Canvas(Modifier.matchParentSize()) {
                            selected.points.forEach { point ->
                                val center = Offset(point.x * size.width, point.y * size.height)
                                drawCircle(onMint, 10.dp.toPx(), center)
                                drawCircle(mint, 7.dp.toPx(), center)
                            }
                        }
                    }
                }
            }
            items(selected.points, key = { it.id }) { point ->
                MeshCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text(point.topic, style = MaterialTheme.typography.titleMedium)
                        Text(point.mistake)
                        if (point.question.isNotBlank()) Text("Вопрос учителю · ${point.question}")
                        if (point.practiced) MeshTextButton(onClick = {
                            update(selected.copy(points = selected.points.map {
                                if (it.id == point.id) it.copy(practiced = false) else it
                            }))
                        }) { Text("Вернуть в тренажёр") }
                        MeshTextButton(onClick = {
                            update(selected.copy(points = selected.points.filterNot { it.id == point.id }))
                        }) { Text("Удалить пометку") }
                    }
                }
            }
            item { MeshTextButton(onClick = { removing = true }) { Text("Удалить разбор") } }
        }
    }

    val position = pointPosition
    if (selected != null && position != null) {
        ReviewPointDialog(close = { pointPosition = null }) { topic, mistake, question ->
            update(selected.copy(points = selected.points + StudyReviewPoint(
                UUID.randomUUID().toString(), position.x, position.y, topic, mistake, question
            )))
            pointPosition = null
        }
    }
    if (selected != null && removing) {
        AlertDialog(onDismissRequest = { removing = false }, title = { Text("Удалить разбор?") },
            text = { Text("Пометки этой работы также будут удалены.") },
            confirmButton = { MeshTextButton(onClick = {
                save(reviews.filterNot { it.id == selected.id })
                selectedId = null
                removing = false
            }) { Text("Удалить") } },
            dismissButton = { MeshTextButton(onClick = { removing = false }) { Text("Отмена") } })
    }
}

@Composable
private fun ReviewPointDialog(close: () -> Unit, save: (String, String, String) -> Unit) {
    var topic by rememberSaveable { mutableStateOf("") }
    var mistake by rememberSaveable { mutableStateOf("") }
    var question by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Где сняли баллы") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(topic, { topic = it.take(100) }, label = { Text("Тема") }, singleLine = true)
                OutlinedTextField(mistake, { mistake = it.take(500) }, label = { Text("Что пошло не так") }, maxLines = 3)
                OutlinedTextField(question, { question = it.take(300) }, label = { Text("Вопрос учителю") }, maxLines = 2)
            }
        },
        confirmButton = { MeshTextButton(enabled = topic.isNotBlank() && mistake.isNotBlank(),
            onClick = { save(topic.trim(), mistake.trim(), question.trim()) }) { Text("Сохранить") } },
        dismissButton = { MeshTextButton(onClick = close) { Text("Отмена") } }
    )
}
