package ru.mesh.expressive.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.view.View
import android.widget.VideoView
import android.graphics.SurfaceTexture
import android.view.TextureView
import android.view.Surface as VideoSurface
import android.media.MediaPlayer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import ru.mesh.expressive.ui.components.MeshCard
import ru.mesh.expressive.ui.components.glassAnimationAllowed
import ru.mesh.expressive.shared.WallpaperPolicy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID

internal typealias WallpaperStyle = ru.mesh.expressive.shared.WallpaperStyle

internal object AuroraWallpaperStore {
    private val state = mutableStateMapOf<String, WallpaperStyle>()
    private fun prefs(context: Context) = context.getSharedPreferences("aurora_local_wallpaper", Context.MODE_PRIVATE)
    fun folder(context: Context) = File(context.noBackupFilesDir, "aurora-wallpaper").apply { mkdirs() }
    fun read(context: Context,key: String): WallpaperStyle = (state[key] ?: runCatching {
        prefs(context).run {
            WallpaperStyle(getString("$key/name", "").orEmpty(), getFloat("$key/dim", .42f), getFloat("$key/blur", 0f),
                getFloat("$key/zoom", 1f), getFloat("$key/x", 0f), getFloat("$key/y", 0f), getBoolean("$key/animated", true), getString("$key/preset", "").orEmpty())
        }
    }.getOrDefault(WallpaperStyle())).sanitized()
    fun save(context: Context,key: String,value: WallpaperStyle) {
        val prior = read(context,key)
        val safe = value.sanitized()
        require(value.name.isBlank() || (safe.name.isNotBlank() && File(folder(context), safe.name).isFile)) { "Файл фона недоступен" }
        val saved = prefs(context).edit().putString("$key/name",safe.name).putFloat("$key/dim",safe.dim)
            .putFloat("$key/blur",safe.blur).putFloat("$key/zoom",safe.zoom).putFloat("$key/x",safe.x)
            .putFloat("$key/y",safe.y).putBoolean("$key/animated",safe.animated).putString("$key/preset",safe.preset).commit()
        check(saved) { "Не удалось сохранить оформление" }
        state[key]=safe
        if(prior.name.isNotBlank() && prior.name != safe.name) erase(context,prior.name)
    }
    fun erase(context: Context, name: String) {
        if (!WallpaperPolicy.validName(name)) return
        val directory = folder(context)
        File(directory,name).delete()
        File(directory,"$name.jpg").delete()
    }
}

internal fun prepareWallpaper(context: Context, uri: Uri, video: Boolean, start: Float): String {
    require(uri.scheme == "content")
    val name = UUID.randomUUID().toString() + if(video) ".mp4" else ".jpg"
    val target = File(AuroraWallpaperStore.folder(context),name)
    val resolver = context.contentResolver
    try {
        if(!video) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,bounds) }
            require(bounds.outWidth in 1..18000 && bounds.outHeight in 1..18000) { "Размер фотографии не поддерживается" }
            var divisor = 1
            while (maxOf(bounds.outWidth,bounds.outHeight)/divisor > 1500) divisor *= 2
            val image = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply { inSampleSize=divisor })
            } ?: error("Файл фотографии не читается")
            try { target.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG,87,it)) } }
            finally { image.recycle() }
        } else {
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(context,uri,null)
                val track = (0 until extractor.trackCount).firstOrNull {
                    extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME) == "video/avc"
                } ?: error("Для видеофона нужен MP4 с H.264")
                val format=extractor.getTrackFormat(track)
                require(format.getInteger(MediaFormat.KEY_WIDTH) in 1..1920 && format.getInteger(MediaFormat.KEY_HEIGHT) in 1..1920) {
                    "Видео должно быть не больше 1920 пикселей по каждой стороне"
                }
                val duration=format.getLong(MediaFormat.KEY_DURATION)
                require(duration in 1..600_000_000L) { "Длительность исходника не поддерживается" }
                extractor.selectTrack(track)
                val fraction = if (start.isFinite()) start.coerceIn(0f, 1f) else 0f
                val chosen=((duration-12_000_000L).coerceAtLeast(0L)*fraction).toLong()
                extractor.seekTo(chosen, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                val base=extractor.sampleTime
                require(base>=0)
                val muxer=MediaMuxer(target.path,MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                try {
                    val rotation=if(format.containsKey(MediaFormat.KEY_ROTATION)) format.getInteger(MediaFormat.KEY_ROTATION) else 0
                    if(rotation in listOf(0,90,180,270)) muxer.setOrientationHint(rotation)
                    val output=muxer.addTrack(format)
                    muxer.start()
                    val data=ByteBuffer.allocate(4*1024*1024)
                    val info=android.media.MediaCodec.BufferInfo()
                    var worst=0L
                    while(extractor.sampleTime in base until base+11_950_000L) {
                        data.clear()
                        val bytes=extractor.readSampleData(data,0)
                        if(bytes<=0) break
                        worst+=bytes
                        require(worst<=12*1024*1024) { "Фрагмент превышает 12 МБ" }
                        info.set(0,bytes,extractor.sampleTime-base,
                            extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC)
                        muxer.writeSampleData(output,data,info)
                        extractor.advance()
                    }
                    muxer.stop()
                } finally { muxer.release() }
            } finally { extractor.release() }
            val decoder=MediaMetadataRetriever()
            try {
                decoder.setDataSource(target.path)
                val cut=decoder.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                require(cut != null && cut in 1..12000) { "Не удалось подготовить фрагмент до 12 секунд" }
                val poster = decoder.frameAtTime ?: error("Не удалось получить обложку")
                val scale = minOf(1f,900f/maxOf(poster.width,poster.height))
                val cover = Bitmap.createScaledBitmap(poster,(poster.width*scale).toInt().coerceAtLeast(1),
                    (poster.height*scale).toInt().coerceAtLeast(1),true)
                try { File(target.parentFile,"$name.jpg").outputStream().use { check(cover.compress(Bitmap.CompressFormat.JPEG,85,it)) } }
                finally { if(cover !== poster) cover.recycle(); poster.recycle() }
            } finally { decoder.release() }
        }
        return name
    } catch(e: Exception) {
        AuroraWallpaperStore.erase(context,name)
        throw e
    }
}

@Composable
internal fun AuroraWallpaper(
    style: WallpaperStyle,
    modifier: Modifier = Modifier,
    focused: Boolean = true,
    additionalBlur: Int = 0,
    sampleVideo: Boolean = false
) {
    val safe = style.sanitized()
    if (safe.preset.isNotBlank()) {
        Box(modifier.clipToBounds()) {
            AuroraBuiltInWallpaper(safe.preset, safe.animated && focused, Modifier.matchParentSize().blur(ru.mesh.expressive.shared.AuroraPrism.wallpaperBlur(safe.blur, additionalBlur).dp))
            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha=safe.dim)))
        }
        return
    }
    if(safe.name.isBlank()) return
    val context=LocalContext.current
    val video=safe.name.endsWith(".mp4")
    val file=remember(context, safe.name) { File(AuroraWallpaperStore.folder(context),safe.name) }
    val poster=remember(file, video) { if(video) File(file.parentFile,"${safe.name}.jpg") else file }
    if (!file.isFile || !poster.isFile) return
    val motion = ru.mesh.expressive.ui.components.reMeshMotionEnabled()
    val play = video && safe.animated && focused && motion && glassAnimationAllowed()
    Box(modifier.clipToBounds()) {
        Box(Modifier.matchParentSize().graphicsLayer {
            scaleX=safe.zoom;scaleY=safe.zoom
            translationX=size.width*safe.x*(safe.zoom-1)/2
            translationY=size.height*safe.y*(safe.zoom-1)/2
        }) {
            AsyncImage(poster,null,Modifier.fillMaxSize().blur(ru.mesh.expressive.shared.AuroraPrism.wallpaperBlur(safe.blur, additionalBlur).dp), contentScale=ContentScale.Crop)
            if (play) {
                if (sampleVideo) key(file) {
                    AndroidView(factory = { WallpaperTexture(it, file) }, modifier = Modifier.fillMaxSize())
                } else SilentWallpaperVideo(file, Modifier.fillMaxSize())
            }
        }
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha=safe.dim)))
    }
}

@Composable
internal fun SilentWallpaperVideo(file: File, modifier: Modifier = Modifier) {
    key(file) {
        AndroidView(factory = { host ->
            WallpaperVideoView(host).apply {
                setOnErrorListener { _, _, _ -> visibility = View.INVISIBLE; true }
                setOnPreparedListener { media ->
                    media.isLooping = true
                    media.setVolume(0f, 0f)
                    syncPlayback()
                }
                setVideoPath(file.path)
            }
        }, modifier = modifier)
    }
}

private class WallpaperVideoView(context: Context) : VideoView(context) {
    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        syncPlayback()
    }
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        syncPlayback()
    }
    override fun onDetachedFromWindow() {
        stopPlayback()
        super.onDetachedFromWindow()
    }
    fun syncPlayback() {
        if (hasWindowFocus() && windowVisibility == View.VISIBLE) start()
        else pause()
    }
}

// TextureView exposes its GPU layer to the window compositor. One decoder feeds the backdrop
// RenderNode, which can be sampled by all lenses. The poster stays mounted on decoder failure.
private class WallpaperTexture(context: Context, private val file: File) :
    TextureView(context), TextureView.SurfaceTextureListener {
    private var player: MediaPlayer? = null
    private var output: VideoSurface? = null
    private var prepared = false

    init {
        isOpaque = false
        surfaceTextureListener = this
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        releasePlayer()
        val surface = VideoSurface(texture)
        output = surface
        val media = MediaPlayer()
        player = media
        try {
            media.setOnErrorListener { failed, _, _ ->
                if (player === failed) releasePlayer()
                true
            }
            media.setOnPreparedListener { ready ->
                if (player === ready) {
                    prepared = true
                    updateCrop()
                    updatePlayback()
                }
            }
            media.setOnVideoSizeChangedListener { _, _, _ -> updateCrop() }
            media.setDataSource(file.path)
            media.setSurface(surface)
            media.isLooping = true
            media.setVolume(0f, 0f)
            media.prepareAsync()
        } catch (_: Exception) {
            releasePlayer()
        }
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = updateCrop()
    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        releasePlayer()
        return true
    }

    override fun onDetachedFromWindow() {
        releasePlayer()
        super.onDetachedFromWindow()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        updatePlayback()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updatePlayback()
    }

    private fun updatePlayback() {
        if (!prepared) return
        val media = player ?: return
        if (hasWindowFocus() && windowVisibility == VISIBLE) media.start() else media.pause()
    }

    private fun updateCrop() {
        if (!prepared || width == 0 || height == 0) return
        val media = player ?: return
        if (media.videoWidth == 0 || media.videoHeight == 0) return
        val sourceAspect = media.videoWidth.toFloat() / media.videoHeight
        val viewAspect = width.toFloat() / height
        val matrix = android.graphics.Matrix()
        matrix.setScale(
            maxOf(1f, sourceAspect / viewAspect),
            maxOf(1f, viewAspect / sourceAspect),
            width * .5f,
            height * .5f
        )
        setTransform(matrix)
    }

    private fun releasePlayer() {
        prepared = false
        val media = player
        player = null
        media?.release()
        output?.release()
        output = null
    }
}

@Composable
internal fun WallpaperEditor(storageKey:String, title:String, close:()->Unit) {
    val context=LocalContext.current
    val previous=remember(storageKey) { AuroraWallpaperStore.read(context,storageKey) }
    var style by remember { mutableStateOf(previous) }
    var temporary by remember { mutableStateOf("") }
    var video by remember { mutableStateOf<Uri?>(null) }
    var start by remember { mutableFloatStateOf(0f) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope=rememberCoroutineScope()
    fun process(uri:Uri, isVideo:Boolean) {
        busy=true;error=""
        scope.launch {
            var prepared: String? = null
            try {
                val name=withContext(Dispatchers.IO) { prepareWallpaper(context,uri,isVideo,start).also { prepared=it } }
                AuroraWallpaperStore.erase(context,temporary)
                temporary=name;style=style.copy(name=name,preset="");video=null
            } catch(e: CancellationException) { prepared?.let { AuroraWallpaperStore.erase(context,it) }; throw e }
            catch(e: Exception) { error=e.message ?: "Не удалось открыть файл" }
            finally { busy=false }
        }
    }
    val pickImage=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { it?.let { process(it,false) } }
    val pickVideo=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { video=it;start=0f }
    fun dismiss() { if(!busy) { AuroraWallpaperStore.erase(context,temporary);close() } }
    var previewSize by remember { mutableStateOf(IntSize.Zero) }
    val transform = rememberTransformableState { zoom, pan, _ ->
        if (!busy && style.name.isNotEmpty()) {
            val updatedZoom = (style.zoom * zoom).coerceIn(1f, 2.5f)
            val scale = (updatedZoom - 1f).coerceAtLeast(.1f)
            style = style.copy(zoom = updatedZoom,
                x = (style.x + 2f * pan.x / (previewSize.width.coerceAtLeast(1) * scale)).coerceIn(-1f, 1f),
                y = (style.y + 2f * pan.y / (previewSize.height.coerceAtLeast(1) * scale)).coerceIn(-1f, 1f))
        }
    }
    var tool by remember { mutableStateOf("Затемнение") }
    AuroraEditor(title, ::dismiss, actions = {
        TextButton({
            val chosen = style
            busy = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        AuroraWallpaperStore.save(context, storageKey, chosen)
                        if (temporary != chosen.name) AuroraWallpaperStore.erase(context, temporary)
                    }
                    close()
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { error = e.message ?: "Не удалось сохранить фон" }
                finally { busy = false }
            }
        }, enabled = !busy) { Text("Сохранить") }
    }) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.fillMaxWidth().weight(1f).clip(MaterialTheme.shapes.extraLarge)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .onSizeChanged { previewSize = it }.transformable(transform)
            ) {
                AuroraWallpaper(style, Modifier.matchParentSize())
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = .86f)) {
                        Text(if (storageKey == "app") "ReMesh" else "Профиль ReMesh",
                            Modifier.fillMaxWidth().padding(14.dp), style = MaterialTheme.typography.titleLarge)
                    }
                    MeshCard(Modifier.fillMaxWidth()) {
                        Text(if (storageKey == "app") "Предпросмотр карточки дневника" else "Предпросмотр оформления профиля",
                            Modifier.padding(14.dp), style = MaterialTheme.typography.titleMedium)
                    }
                }
                Text(if (style.preset.isNotBlank()) "Встроенные живые обои" else if (style.name.isBlank()) "Выбери фото, видео или живые обои" else "Перемещай фон и меняй масштаб двумя пальцами",
                    Modifier.align(Alignment.BottomCenter).padding(12.dp),
                    color = if (style.name.isBlank() && style.preset.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else Color.White,
                    style = MaterialTheme.typography.labelMedium)
            }
            Column(Modifier.fillMaxWidth().heightIn(max = 240.dp).verticalScroll(rememberScrollState())) {
                Row {
                    TextButton({ pickImage.launch("image/*") }, enabled = !busy) { Text("Фото") }
                    TextButton({ pickVideo.launch("video/mp4") }, enabled = !busy) { Text("Видео") }
                    TextButton({ style = WallpaperStyle(); video = null }, enabled = !busy) { Text("Сбросить") }
                }
                if (storageKey == "app") {
                    Text("Коллекция Aurora", style = MaterialTheme.typography.titleSmall)
                    listOf(listOf("space" to "Space", "flow" to "Flow"),listOf("waves" to "Waves", "ambient" to "Ambient")).forEach { pair ->
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            pair.forEach { (id,label) ->
                                Surface(onClick = { style = WallpaperStyle(dim=.16f,preset=id); video=null; tool="Затемнение" }, modifier=Modifier.weight(1f).height(72.dp), enabled=!busy,
                                    shape=MaterialTheme.shapes.large,border=if(style.preset==id) androidx.compose.foundation.BorderStroke(2.dp,MaterialTheme.colorScheme.primary) else null) {
                                    Box(contentAlignment=Alignment.BottomCenter) {
                                        AuroraBuiltInWallpaper(id,false,Modifier.matchParentSize())
                                        Text(label,Modifier.background(Color.Black.copy(alpha=.42f)).padding(horizontal=10.dp,vertical=4.dp),color=Color.White)
                                    }
                                }
                            }
                        }
                    }
                }
                if (video != null) {
                    Text("Начало фрагмента · ${(start * 100).toInt()}%")
                    Slider(start, { start = it }, enabled = !busy)
                    TextButton({ video?.let { process(it, true) } }, enabled = !busy) { Text("Подготовить до 12 секунд") }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (if (style.preset.isNotBlank()) listOf("Затемнение", "Размытие") else listOf("Затемнение", "Размытие", "Кадр")).forEach { name ->
                            FilterChip(tool == name, { tool = name }, { Text(name) }, enabled = !busy)
                        }
                    }
                    when (tool) {
                        "Затемнение" -> Slider(style.dim, { style = style.copy(dim = it) }, enabled = !busy, valueRange = 0f..0.85f)
                        "Размытие" -> Slider(style.blur, { style = style.copy(blur = it) }, enabled = !busy, valueRange = 0f..20f)
                        else -> Slider(style.zoom, { style = style.copy(zoom = it) }, enabled = !busy, valueRange = 1f..2.5f)
                    }
                    if (style.name.endsWith(".mp4") || style.preset.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (style.preset.isNotBlank()) "Анимировать фон" else "Воспроизводить видео", Modifier.weight(1f))
                        Switch(style.animated, { style = style.copy(animated = it) }, enabled = !busy)
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
