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

private suspend fun packSocialVideo(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
    val name = prepareWallpaper(context, uri, video = true, start = 0f)
    try {
        val file = File(AuroraWallpaperStore.folder(context), name)
        require(file.length() in 1..maxVideoBytes.toLong()) { "Фрагмент должен занимать до 3 МБ" }
        Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
    } finally {
        AuroraWallpaperStore.erase(context, name)
    }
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
        if (uri != null && selectedSlot.isNotBlank()) submit {
            request(JSONObject().put("action","upload_video").put("slot",selectedSlot)
                .put("public",publicVideo).put("video",packSocialVideo(context,uri)))
            refresh()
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
                        Text("Для видео берётся фрагмент до 12 секунд с начала MP4, без звука.")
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
