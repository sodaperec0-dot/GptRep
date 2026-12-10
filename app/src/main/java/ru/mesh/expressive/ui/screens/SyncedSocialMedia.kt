package ru.mesh.expressive.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

private val slots = listOf("avatar" to "Аватар", "banner" to "Баннер", "profile" to "Фон профиля")
private const val maxVideoBytes = 3 * 1024 * 1024

internal suspend fun decodeSocialMedia(result: JSONObject, maxSide: Int = 1280): ImageBitmap? = withContext(Dispatchers.Default) {
    val packed = result.optString("image").takeIf { it.length in 1..524288 } ?: return@withContext null
    val bytes = Base64.decode(packed, Base64.NO_WRAP)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
    if (bounds.outWidth !in 1..1280 || bounds.outHeight !in 1..1280) return@withContext null
    var sample = 1
    while (maxOf(bounds.outWidth,bounds.outHeight) / sample > maxSide) sample *= 2
    BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
}

private suspend fun packSocialPhoto(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
    require(uri.scheme == "content")
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,bounds) }
    require(bounds.outWidth in 1..16000 && bounds.outHeight in 1..16000) { "Некорректный размер изображения" }
    var sample = 1
    while (maxOf(bounds.outWidth,bounds.outHeight) / sample > 1200) sample *= 2
    val bitmap = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: error("Фото не читается")
    try {
        val bytes = ByteArrayOutputStream()
        check(bitmap.compress(Bitmap.CompressFormat.JPEG, 79, bytes))
        require(bytes.size() <= 384*1024) { "Выбери фотографию меньшего размера" }
        Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
    } finally { bitmap.recycle() }
}

private suspend fun packSocialVideo(context: Context, name: String): String = withContext(Dispatchers.IO) {
    val file = File(AuroraWallpaperStore.folder(context), name)
    require(file.length() in 1..maxVideoBytes.toLong()) { "Фрагмент должен занимать до 3 МБ" }
    Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
}

private data class SocialVideoDraft(val slot: String, val source: Uri, val isPublic: Boolean)

@Composable
private fun SocialVideoClipDialog(
    source: Uri,
    uploading: Boolean,
    uploadError: String,
    onDismiss: () -> Unit,
    onUpload: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var start by remember(source) { mutableFloatStateOf(0f) }
    var preview by remember(source) { mutableStateOf<Pair<Float, String>?>(null) }
    var preparing by remember { mutableStateOf(false) }
    var preparationError by remember { mutableStateOf("") }
    val ready = preview?.takeIf { it.first == start }?.second
    val currentPreview = preview?.second
    DisposableEffect(context, currentPreview) {
        onDispose { currentPreview?.let { AuroraWallpaperStore.erase(context, it) } }
    }
    val busy = preparing || uploading
    val dismiss = { if (!busy) onDismiss() }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Фрагмент видео") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Выбери начало фрагмента до 12 секунд. Звук удаляется.")
                Slider(start, { start = it }, enabled = !busy)
                ready?.let {
                    AuroraWallpaper(
                        WallpaperStyle(name = it, dim = 0f),
                        Modifier.fillMaxWidth().height(164.dp),
                    )
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                val error = preparationError.ifBlank { uploadError }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                TextButton(
                    enabled = !busy,
                    onClick = {
                        preparing = true
                        preparationError = ""
                        val requestedStart = start
                        scope.launch {
                            var draft: String? = null
                            try {
                                val name = withContext(Dispatchers.IO) {
                                    prepareWallpaper(context, source, video = true, start = requestedStart)
                                        .also { draft = it }
                                }
                                check(withContext(Dispatchers.IO) {
                                    File(AuroraWallpaperStore.folder(context), name).length() in 1..maxVideoBytes.toLong()
                                }) { "Фрагмент должен занимать до 3 МБ" }
                                preview = requestedStart to name
                                draft = null
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                preparationError = e.message ?: "Не удалось открыть видео"
                            } finally {
                                draft?.let { AuroraWallpaperStore.erase(context, it) }
                                preparing = false
                            }
                        }
                    },
                ) { Text("Подготовить предпросмотр") }
            }
        },
        confirmButton = {
            TextButton({ ready?.let(onUpload) }, enabled = ready != null && !busy) {
                Text("Отправить на проверку")
            }
        },
        dismissButton = { TextButton(dismiss, enabled = !busy) { Text("Отмена") } },
    )
}

@Composable
internal fun SyncedSocialVideo(
    mediaId: String, request: suspend () -> JSONObject, modifier: Modifier = Modifier,
    play: Boolean = true, onReady: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    var clip by remember(mediaId, play) { mutableStateOf<File?>(null) }
    val notifyReady by rememberUpdatedState(onReady)
    LaunchedEffect(mediaId, play) {
        notifyReady(false)
        if (!play) return@LaunchedEffect
        var temporary: File? = null
        try {
            val result = request()
            if (result.optString("id") != mediaId) return@LaunchedEffect
            val file = withContext(Dispatchers.IO) {
                val packed = result.optString("video")
                require(packed.length in 1..((maxVideoBytes + 2) / 3) * 4)
                val bytes = Base64.decode(packed, Base64.NO_WRAP)
                require(bytes.size in 1..maxVideoBytes)
                File.createTempFile("social-", ".mp4", context.cacheDir).also {
                    temporary = it
                    it.writeBytes(bytes)
                }
            }
            clip = file
            notifyReady(true)
            kotlinx.coroutines.awaitCancellation()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            notifyReady(false)
        } finally {
            withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { temporary?.delete() }
        }
    }
    clip?.let { SilentWallpaperVideo(it, modifier) }
}

@Composable
internal fun SyncedSocialMedia(
    request: suspend (JSONObject)->JSONObject, admin: Boolean = false, videoEnabled: Boolean = false, close: ()->Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var entries by remember { mutableStateOf(emptyList<JSONObject>()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var selectedSlot by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<JSONObject?>(null) }
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    var videoReady by remember { mutableStateOf(false) }
    var publicVideo by remember { mutableStateOf(false) }
    var videoDraft by remember { mutableStateOf<SocialVideoDraft?>(null) }
    suspend fun refresh() {
        entries = request(JSONObject().put("action", if (admin) "queue" else "manifest")).objects("media")
    }
    fun submit(block: suspend ()->Unit) {
        if (busy) return
        busy = true
        error = ""
        scope.launch {
            try { block() }
            catch(e: CancellationException) { throw e }
            catch(e: Exception) { error = e.message ?: "Оформление недоступно" }
            finally { busy = false }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && selectedSlot.isNotBlank()) submit {
            request(JSONObject().put("action","upload").put("slot",selectedSlot).put("image",packSocialPhoto(context,uri)))
            refresh()
        }
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && selectedSlot.isNotBlank()) {
            error = ""
            videoDraft = SocialVideoDraft(selectedSlot, uri, publicVideo)
        }
    }
    LaunchedEffect(Unit) { submit { refresh() } }
    AlertDialog(close, title = { Text(if (admin) "Модерация оформления" else "Синхронизация оформления") },
        text = {
            Column(Modifier.heightIn(max=420.dp).verticalScroll(rememberScrollState()), verticalArrangement=Arrangement.spacedBy(7.dp)) {
                if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if(error.isNotBlank()) Text(error,color=MaterialTheme.colorScheme.error)
                if(admin) {
                    if(entries.isEmpty() && !busy) Text("Очередь пуста")
                    entries.forEach { item ->
                        TextButton(onClick = { submit {
                            image=decodeSocialMedia(request(JSONObject().put("action","inspect").put("media",item.getString("id"))))
                            videoReady=false
                            selected=item
                        } }, enabled=!busy) {
                            Text("${slots.firstOrNull { it.first == item.optString("slot") }?.second} · " +
                                if(item.optString("state")=="pending") "на проверке" else "жалоб: ${item.optInt("reports")}")
                        }
                    }
                } else {
                    Text("После проверки оформление увидят подтверждённые друзья.")
                    if (videoEnabled) {
                        Row {
                            Checkbox(publicVideo, { publicVideo = it }, enabled = !busy)
                            Text("Показывать новые видео всем пользователям ReMesh, пока профиль открыт")
                        }
                        Text("Выбери фрагмент MP4 до 12 секунд и проверь его перед отправкой.")
                    }
                    slots.forEach { (slot,title) ->
                        val found=entries.filter { it.optString("slot")==slot }
                        Text(title, style=MaterialTheme.typography.titleSmall)
                        if(found.isNotEmpty()) Text(found.joinToString(" · ") {
                            when {
                                it.optString("state") == "pending" -> "На проверке"
                                it.optBoolean("public") -> "Видимость по настройкам профиля"
                                else -> "Доступно друзьям"
                            }
                        })
                        Row {
                            TextButton({selectedSlot=slot;picker.launch("image/*")},enabled=!busy){Text("Выбрать фото")}
                            if(videoEnabled) TextButton(
                                {selectedSlot=slot;videoPicker.launch("video/mp4")},enabled=!busy){Text("MP4")}
                            if(found.isNotEmpty()) TextButton({submit {
                                request(JSONObject().put("action","remove").put("slot",slot));refresh()
                            }},enabled=!busy){Text("Снять")}
                        }
                    }
                }
            }
        }, confirmButton={TextButton(close){Text("Готово")}})
    videoDraft?.let { draft ->
        SocialVideoClipDialog(draft.source, busy, error, onDismiss = {
            error = ""
            videoDraft = null
        }) { name ->
            submit {
                val body = JSONObject().put("action", "upload_video").put("slot", draft.slot)
                    .put("public", draft.isPublic).put("video", packSocialVideo(context, name))
                try {
                    request(body)
                } catch (e: IOException) {
                    throw IOException("Подтверждение не получено. Проверь очередь оформления перед повторной отправкой.", e)
                }
                videoDraft = null
                refresh()
            }
        }
    }
    selected?.let { entry ->
        fun decision(action: String) = submit {
            request(JSONObject().put("action",action).put("media",entry.getString("id")))
            selected=null
            image=null
            refresh()
        }
        val isVideo = entry.optBoolean("video")
        AlertDialog({ selected=null;image=null },title={Text(if (isVideo) "Просмотр видео" else "Просмотр фотографии")},text={
            Column {
                Box(Modifier.fillMaxWidth().height(210.dp)) {
                    image?.let { Image(it,"Обложка оформления",Modifier.fillMaxSize(),contentScale=ContentScale.Fit) }
                    if (isVideo) SyncedSocialVideo(entry.getString("id"), {
                        request(JSONObject().put("action","inspect_video").put("media",entry.getString("id")))
                    }, Modifier.fillMaxSize(), onReady = { videoReady = it })
                }
                if(error.isNotBlank()) Text(error,color=MaterialTheme.colorScheme.error)
                TextButton({decision("remove")},enabled=!busy){Text("Удалить")}
            }
        },confirmButton={
            val pending=entry.optString("state")=="pending"
            TextButton({decision(if(pending)"approve" else "dismiss_reports")},enabled=!busy && image!=null && (!isVideo || videoReady || !pending)) {
                Text(if(pending)"Одобрить" else "Закрыть жалобы")
            }
        },dismissButton={TextButton({selected=null;image=null}){Text("Отмена")}})
    }
}
