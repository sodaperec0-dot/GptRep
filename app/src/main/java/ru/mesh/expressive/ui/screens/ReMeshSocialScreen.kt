package ru.mesh.expressive.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import ru.mesh.expressive.ui.components.MeshTextButton as TextButton
import ru.mesh.expressive.ui.components.MeshOutlinedButton as OutlinedButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject
import ru.mesh.expressive.data.local.SessionManager
import ru.mesh.expressive.data.remote.StableSocial
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.mesh.expressive.ui.components.MeshButton
import ru.mesh.expressive.ui.components.MeshScrollableTabs
import ru.mesh.expressive.ui.components.reMeshEntrance
import ru.mesh.expressive.ui.components.reMeshMotionEnabled
import ru.mesh.expressive.ui.components.reMeshTween
import ru.mesh.expressive.ui.icons.ReMeshIcons

private data class SocialProfile(
    val id: String = "",
    val alias: String = "",
    val nickname: String = "",
    val discoverable: Boolean = false,
    val avatar: Int = 0,
    val cover: Int = 0,
    val frame: Int = 0,
    val mood: Int = 0,
    val publicProfile: Boolean = false
) {
    companion object {
        fun read(json: JSONObject) = SocialProfile(
            json.optString("id"), json.optString("alias"),
            if (json.isNull("nickname")) "" else json.optString("nickname"),
            json.optBoolean("discoverable"), json.optInt("avatar"), json.optInt("cover"), json.optInt("frame"), json.optInt("mood"),
            json.optBoolean("public_profile")
        )
    }
}

private data class SocialLink(val profile: SocialProfile, val status: String)

internal fun JSONObject.objects(key: String): List<JSONObject> =
    optJSONArray(key)?.let { array -> List(array.length()) { array.getJSONObject(it) } }.orEmpty()

private val socialReactions = listOf("thanks" to "Спасибо", "support" to "Поддерживаю", "congrats" to "Поздравляю")
private val socialReports = listOf("name" to "Недопустимое имя", "spam" to "Спам", "other" to "Другая причина")
private val socialMoods = listOf("Пользователь ReMesh", "В фокусе", "Открыт к общению", "На перемене")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReMeshSocialScreen(
    session: SessionManager, local: Boolean, viewModel: ru.mesh.expressive.ui.viewmodel.MeshMainViewModel, dismiss: () -> Unit
) {
    val api = remember(session, local) { StableSocial(session, local) }
    var hasAccount by remember(api) { mutableStateOf(api.hasAccount()) }
    var showRecovery by remember { mutableStateOf(false) }
    var recoveryStartMode by remember { mutableStateOf(RecoveryStartMode.DEFAULT) }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var profile by remember { mutableStateOf(SocialProfile()) }
    var draft by remember { mutableStateOf(SocialProfile()) }
    var links by remember { mutableStateOf(emptyList<SocialLink>()) }
    var blocked by remember { mutableStateOf(emptyList<SocialLink>()) }
    var reactions by remember { mutableStateOf(emptyList<JSONObject>()) }
    var tab by remember { mutableStateOf(0) }
    var editing by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var wallet by remember { mutableStateOf(false) }
    var market by remember { mutableStateOf<AuroraMarketData?>(null) }
    var marketPage by remember { mutableStateOf<AuroraMarketPage?>(null) }
    var giftRecipient by remember { mutableStateOf<String?>(null) }
    var friendGifts by remember { mutableStateOf(emptyList<AuroraGift>()) }
    var qrOpen by remember { mutableStateOf(false) }
    var qrError by remember { mutableStateOf("") }
    var wallpaperEditor by remember { mutableStateOf("") }
    var mediaEnabled by remember { mutableStateOf(false) }
    var diaryShareEnabled by remember { mutableStateOf(false) }
    var shareEditor by remember { mutableStateOf(false) }
    var friendDiary by remember { mutableStateOf(JSONObject()) }
    var friendDiaryOwner by remember { mutableStateOf<String?>(null) }
    var mediaEditor by remember { mutableStateOf(false) }
    var mediaRevision by remember { mutableIntStateOf(0) }
    var selfMedia by remember { mutableStateOf(emptyMap<String, ProfileMedia>()) }
    var friendMedia by remember { mutableStateOf(emptyMap<String, ProfileMedia>()) }
    var videoEnabled by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val qrPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            qrError = ""
            try { target = readSocialQr(context, uri) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { qrError = e.message ?: "Не удалось прочитать QR-код" }
        }
    }
    var selected by remember { mutableStateOf<SocialLink?>(null) }
    var reporting by remember { mutableStateOf<SocialLink?>(null) }
    var blocking by remember { mutableStateOf<SocialLink?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    val motion = reMeshMotionEnabled()
    var visible by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    val reveal by animateFloatAsState(if (visible) 1f else 0f, reMeshTween(290, motion), label = "socialReveal",
        finishedListener = { if (it == 0f && leaving) dismiss() })
    LaunchedEffect(Unit) { visible = true }
    fun close() {
        if (!motion || reveal == 0f) dismiss()
        else { leaving = true; visible = false }
    }

    suspend fun request(action: String, body: JSONObject = JSONObject()): JSONObject = api.call(action, body)

    suspend fun mediaRequest(body: JSONObject): JSONObject = api.media(body)

    if (shareEditor) DiaryShareDialog(viewModel, ::request) { shareEditor = false }

    suspend fun loadMedia(id: String, previous: Map<String, ProfileMedia> = emptyMap()): Map<String, ProfileMedia> {
        val manifest = mediaRequest(JSONObject().put("action","manifest").put("id",id)).objects("media")
        return buildMap {
            manifest.filter { it.optString("state") == "approved" }.forEach { entry ->
                val slot = entry.getString("slot")
                val cached = previous[slot]
                if (cached != null && cached.id == entry.getString("id")) put(slot, cached)
                else {
                    val result = mediaRequest(JSONObject().put("action","get").put("id",id).put("slot",slot))
                    decodeSocialMedia(result, if (slot == "avatar") 256 else 1280)?.let { put(slot, ProfileMedia(result.getString("id"), it, entry.optBoolean("video"))) }
                }
            }
        }
    }

    suspend fun refreshLists() {
        links = request("list").objects("links").map { SocialLink(SocialProfile.read(it), it.optString("status")) }
        blocked = request("blocked").objects("links").map { SocialLink(SocialProfile.read(it), "blocked") }
        reactions = request("inbox").objects("reactions")
    }
    fun showOverview(state: JSONObject) {
        profile = SocialProfile.read(state.getJSONObject("profile"))
        links = state.getJSONObject("friends").objects("links").map { SocialLink(SocialProfile.read(it), it.optString("status")) }
        blocked = state.getJSONObject("blocked").objects("links").map { SocialLink(SocialProfile.read(it), "blocked") }
        reactions = state.getJSONObject("events").objects("reactions")
        market = state.optJSONObject("market")?.let(AuroraMarketData::read)
        diaryShareEnabled = state.optBoolean("diary_share_enabled")
        mediaEnabled = state.optBoolean("media_enabled")
        videoEnabled = state.optBoolean("video_enabled")
        mediaRevision++
    }
    suspend fun refreshMarket() {
        market = AuroraMarketData.read(request("market_get"))
    }

    fun launchAction(task: suspend () -> Unit) {
        if (busy) return
        scope.launch {
            error = ""
            message = ""
            busy = true
            try { task() }
            catch (e: CancellationException) { throw e }
            catch (_: java.io.IOException) {
                error = if (local) "Локальный сервис Social недоступен. Проверь его запуск и перенаправление порта."
                else "Сеть недоступна. Попробуй обновить Social."
            }
            catch (e: Exception) { error = e.message ?: "ReMesh Social недоступен" }
            finally { busy = false }
        }
    }

    fun changeLink(action: String, link: SocialLink, metadata: Pair<String, String>? = null) = launchAction {
        val body = JSONObject().put("id", link.profile.id)
        metadata?.let { body.put(it.first, it.second) }
        request(action, body)
        refreshLists()
        if (action == "react") message = "Реакция отправлена"
        if (action == "report") message = "Жалоба сохранена"
        selected = null
    }

    fun load() = launchAction {
        val overview = try { request("overview") }
        catch (e: CancellationException) { throw e }
        catch (e: java.io.IOException) { throw e }
        catch (_: Exception) { null }
        if (overview != null) {
            showOverview(overview)
            return@launchAction
        }
        profile = SocialProfile.read(request("profile_get"))
        refreshLists()
        try { refreshMarket() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { market = null }
    }

    LaunchedEffect(hasAccount) { if (hasAccount) load() }
    LaunchedEffect(mediaEnabled, profile.id, mediaRevision) {
        if (mediaEnabled && profile.id.isNotBlank()) {
            try { selfMedia = loadMedia(profile.id, selfMedia) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { selfMedia = emptyMap() }
        }
    }
    LaunchedEffect(selected, mediaEnabled) {
        friendMedia = emptyMap()
        val friend = selected?.takeIf { it.status == "friend" || it.status == "public" } ?: return@LaunchedEffect
        if (mediaEnabled) try { friendMedia = loadMedia(friend.profile.id) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { friendMedia = emptyMap() }
    }
    LaunchedEffect(selected, diaryShareEnabled) {
        friendDiaryOwner = null
        friendDiary = JSONObject()
        val friend = selected?.takeIf { it.status == "friend" } ?: return@LaunchedEffect
        if (diaryShareEnabled) try {
            friendDiary = request("diary_get", JSONObject().put("id", friend.profile.id)).optJSONObject("sections") ?: JSONObject()
            friendDiaryOwner = friend.profile.id
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { friendDiary = JSONObject() }
    }
    LaunchedEffect(selected) {
        friendGifts = emptyList()
        val friend = selected?.takeIf { it.status == "friend" } ?: return@LaunchedEffect
        if (market == null) return@LaunchedEffect
        try {
            friendGifts = request("market_showcase", JSONObject().put("id", friend.profile.id))
                .objects("items").map(AuroraGift::read)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { /* Profile remains usable when the showcase is unavailable. */ }
    }
    val incoming = links.count { it.status == "incoming" }
    val newGifts = market?.incoming?.size ?: 0
    val colors = MaterialTheme.colorScheme
    Dialog(onDismissRequest = ::close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize().graphicsLayer {
            if (motion) {
                transformOrigin = TransformOrigin(.94f, .055f)
                alpha = reveal
                scaleX = .82f + .18f * reveal
                scaleY = .86f + .14f * reveal
            }
        }, color = colors.background) {
            Box(Modifier.fillMaxSize()) {
            if (profile.id.isNotBlank() && tab == 0) AuroraWallpaper(
                AuroraWallpaperStore.read(context, "profile/${profile.id}"), Modifier.matchParentSize(),
                focused = wallpaperEditor.isBlank() && marketPage == null && !wallet
            )
            if (tab == 0) selfMedia["profile"]?.let { media ->
                Image(media.poster, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop, alpha = .35f)
                ProfileVideo(media, profile.id, "profile", ::mediaRequest, Modifier.matchParentSize(),
                    motion && wallpaperEditor.isBlank() && marketPage == null && !wallet && selected == null)
            }
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = ::close) { Icon(ReMeshIcons.ChevronLeft, "Назад") }
                    Column(Modifier.weight(1f)) {
                        Text("ReMesh Social", style = MaterialTheme.typography.titleLarge)
                        if (local) Text("Локальные тестовые аккаунты", style = MaterialTheme.typography.labelSmall, color = colors.primary)
                    }
                    if (profile.id.isNotBlank()) IconButton(onClick = { qrOpen = true }) {
                        Icon(ReMeshIcons.Widgets, "Мой QR-код")
                    }
                    IconButton(onClick = { load() }, enabled = !busy && (hasAccount)) {
                        Icon(ReMeshIcons.Refresh, "Обновить Social")
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (error.isNotBlank()) Text(error, Modifier.padding(16.dp), color = colors.error, style = MaterialTheme.typography.bodyMedium)
                if (message.isNotBlank()) Text(message, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = colors.primary)
                if (showRecovery) ReMeshRecoveryDialog(
                    session = session,
                    restored = {
                        hasAccount = api.hasAccount()
                        message = "Аккаунт подключён, файл-ключ обновлён."
                    },
                    accountLabel = profile.nickname.ifBlank { profile.alias }.ifBlank { profile.id },
                    startMode = recoveryStartMode,
                    onSignOut = if (hasAccount && !local) ({
                        hasAccount = false
                        profile = SocialProfile()
                        links = emptyList()
                        blocked = emptyList()
                        reactions = emptyList()
                        market = null
                        editing = false
                        message = "Вы вышли из ReMesh Social. Локальный файл-ключ удалён."
                    }) else null,
                    close = {
                        showRecovery = false
                        recoveryStartMode = RecoveryStartMode.DEFAULT
                    }
                )
                if (!hasAccount) {
                    Column(
                        Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Вход в ReMesh Social", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "Создай новый аккаунт или войди в существующий через менеджер паролей, отпечаток, файл-ключ (.remeshkey) или QR-код.",
                            color = colors.onSurfaceVariant
                        )
                        MeshButton(
                            onClick = {
                                launchAction {
                                    api.register()
                                    hasAccount = api.hasAccount()
                                    if (hasAccount && !local) {
                                        message = "Аккаунт создан. Ключ сохранён в ${ru.mesh.expressive.data.local.SocialKeyFileStore.DISPLAY_PATH}."
                                    }
                                }
                            },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Создать новый аккаунт") }
                        if (!local) {
                            OutlinedButton(
                                onClick = {
                                    recoveryStartMode = RecoveryStartMode.IMPORT_PICKER
                                    showRecovery = true
                                },
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(ReMeshIcons.Key, null); Spacer(Modifier.width(8.dp))
                                Text("Войти: отпечаток, файл-ключ или QR")
                            }
                            TextButton(
                                onClick = {
                                    recoveryStartMode = RecoveryStartMode.MANUAL_CODE
                                    showRecovery = true
                                },
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Ввести код восстановления вручную") }
                        }
                    }
                } else {
                    MeshScrollableTabs(tab, Modifier.padding(horizontal = 16.dp)) {
                        listOf("Профиль", "Друзья", if (incoming + newGifts > 0) "События · ${incoming + newGifts}" else "События").forEachIndexed { index, title ->
                            Tab(selected = tab == index, onClick = { tab = index }, text = { Text(title, maxLines = 1) })
                        }
                    }
                    key(tab) {
                        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            when (tab) {
                                0 -> {
                                    SocialCover(if (editing) draft else profile,
                                        stats = listOf("Друзья" to links.count { it.status == "friend" },
                                            "Подарки" to (market?.gifts?.size ?: 0),
                                            "Коллекции" to (market?.let { data -> data.offers.filter { offer ->
                                                data.gifts.any { it.sku == offer.sku }
                                            }.map(AuroraOffer::collection).distinct().size } ?: 0)),
                                        banner = if (profile.id.isBlank()) WallpaperStyle()
                                            else AuroraWallpaperStore.read(context, "banner/${profile.id}"),
                                        photo = selfMedia["avatar"]?.poster, bannerPhoto = selfMedia["banner"]?.poster,
                                        avatarVideo = { modifier, visible -> ProfileVideo(selfMedia["avatar"], profile.id, "avatar", ::mediaRequest, modifier, visible && motion && selected == null && !mediaEditor && wallpaperEditor.isBlank()) },
                                        bannerVideo = { modifier, visible ->
                                            ProfileVideo(selfMedia["banner"], profile.id, "banner", ::mediaRequest,
                                                modifier, visible && motion && selected == null && wallpaperEditor.isBlank())
                                        })
                                    if (editing) {
                                        OutlinedTextField(draft.alias, { draft = draft.copy(alias = it.take(30)) }, Modifier.fillMaxWidth(),
                                            label = { Text("Имя профиля") }, singleLine = true)
                                        OutlinedTextField(draft.nickname, { draft = draft.copy(nickname = it.removePrefix("@").take(20)) },
                                            Modifier.fillMaxWidth(), label = { Text("Никнейм") }, singleLine = true,
                                            supportingText = { Text("Латиница, 3–20 символов. Можно оставить пустым.") })
                                        SocialChoices("Аватар", listOf("Буквы", "Книга", "Мир", "Искра"), draft.avatar) { draft = draft.copy(avatar = it) }
                                        SocialChoices("Обложка", listOf("Мята", "Море", "Сирень", "Янтарь"), draft.cover) { draft = draft.copy(cover = it) }
                                        SocialChoices("Рамка", listOf("Нет", "Дуга", "Двойная"), draft.frame) { draft = draft.copy(frame = it) }
                                        SocialChoices("Статус", socialMoods, draft.mood) { draft = draft.copy(mood = it) }
                                        TextButton(onClick = { wallpaperEditor = "banner" }) { Text("Своя обложка · на устройстве") }
                                        TextButton(onClick = { wallpaperEditor = "profile" }) { Text("Фон профиля · на устройстве") }
                                        if (mediaEnabled && profile.alias.isNotBlank()) TextButton(onClick = { mediaEditor = true }) {
                                            Text("Фото и анимированные аватары")
                                        }
                                        Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow) {
                                            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                                Icon(ReMeshIcons.Shield, null, tint = colors.primary)
                                                Column(Modifier.weight(1f)) {
                                                    Text("Принимать запросы", style = MaterialTheme.typography.titleSmall)
                                                    Text("По точному ID или никнейму", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                                }
                                                Switch(draft.discoverable, { draft = draft.copy(discoverable = it) })
                                            }
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text(if (draft.publicProfile) "Публичный профиль" else "Приватный профиль")
                                                Text("Открытый профиль доступен по ID или никнейму; приватный — подтверждённым друзьям. Дневник отдельно.",
                                                    style = MaterialTheme.typography.bodySmall)
                                            }
                                            Switch(draft.publicProfile, { draft = draft.copy(publicProfile = it) })
                                        }
                                        MeshButton(onClick = {
                                            launchAction {
                                                profile = SocialProfile.read(request("profile_save", JSONObject()
                                                    .put("alias", draft.alias.trim())
                                                    .put("nickname", draft.nickname.trim().ifBlank { null } ?: JSONObject.NULL)
                                                    .put("avatar", draft.avatar).put("cover", draft.cover).put("frame", draft.frame)
                                                    .put("mood", draft.mood)
                                                    .put("discoverable", draft.discoverable).put("public_profile",draft.publicProfile)))
                                                editing = false
                                                refreshLists()
                                            }
                                        }, enabled = !busy && draft.alias.trim().length >= 2, modifier = Modifier.fillMaxWidth()) { Text("Сохранить профиль") }
                                        TextButton(onClick = { editing = false }) { Text("Отмена") }
                                    } else {
                                        MeshButton(onClick = { draft = profile; editing = true },
                                            enabled = !busy && profile.id.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                                            Icon(ReMeshIcons.EditNote, null)
                                            Spacer(Modifier.width(8.dp)); Text(if (profile.alias.isBlank()) "Создать профиль" else "Редактировать профиль")
                                        }
                                        if (profile.id.isNotBlank()) {
                                            SocialDestination("Видимость дневника", if (diaryShareEnabled) "Оценки, уроки, кружки и сводка · только друзьям" else "Требуется обновление серверной части", ReMeshIcons.Shield) {
                                                if (diaryShareEnabled) shareEditor = true else message = "Настройки доступа к дневнику появятся после обновления сервера."
                                            }
                                            market?.let { data ->
                                                SocialDestination("Твой кошелёк", "${vipNumber(data.balance)} RC", ReMeshIcons.CreditCard) {
                                                    wallet = true
                                                }
                                                SocialDestination("ReMesh Market", "Каталог Aurora", ReMeshIcons.Layers) { marketPage = AuroraMarketPage.Store }
                                                Text("Витрина подарков", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                                val pinned = data.gifts.filter(AuroraGift::pinned).take(3)
                                                if (pinned.isEmpty()) Text("Закрепи подарок из коллекции, чтобы показать его друзьям.",
                                                    color = colors.onSurfaceVariant)
                                                else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    pinned.forEach { gift ->
                                                        data.offers.firstOrNull { it.sku == gift.sku }?.let { offer ->
                                                            GiftTile(offer, "№ ${gift.serial}", Modifier.weight(1f)) { marketPage = AuroraMarketPage.Inventory }
                                                        }
                                                    }
                                                }
                                                SocialDestination("Подарки и коллекции", "", ReMeshIcons.CardGiftcard) { marketPage = AuroraMarketPage.Inventory }
                                                if (data.gifts.isNotEmpty()) {
                                                    val owned = data.gifts.map(AuroraGift::sku).toSet()
                                                    val complete = data.offers.groupBy(AuroraOffer::collection)
                                                        .filterValues { offers -> offers.all { it.sku in owned } }.keys
                                                    Text("Достижения", style = MaterialTheme.typography.titleMedium)
                                                    Text("Первый коллекционный подарок", color = colors.primary)
                                                    if (data.offers.any { it.rarity == "legendary" && it.sku in owned }) {
                                                        Text("Легендарный экспонат", color = colors.primary)
                                                    }
                                                    complete.forEach { Text("Коллекция собрана · $it", color = colors.primary) }
                                                }
                                            }
                                            OutlinedButton(onClick = { clipboard.setText(AnnotatedString(profile.id)); message = "ID скопирован" },
                                                modifier = Modifier.fillMaxWidth()) {
                                                Icon(ReMeshIcons.ContentCopy, null); Spacer(Modifier.width(8.dp)); Text("Копировать ID")
                                            }
                                            if (!local) {
                                                SocialDestination(
                                                    "Ключ, перенос и выход",
                                                    "Файл .remeshkey · менеджер паролей · QR",
                                                    ReMeshIcons.Key
                                                ) {
                                                    recoveryStartMode = RecoveryStartMode.DEFAULT
                                                    showRecovery = true
                                                }
                                            }
                                            OutlinedButton(onClick = { qrOpen = true }, modifier = Modifier.fillMaxWidth()) { Text("Мой QR-код") }
                                            if (market == null && local) OutlinedButton(onClick = { wallet = true },
                                                modifier = Modifier.fillMaxWidth()) { Text("Тестовый кошелёк ReCoins") }
                                            SocialDestination("Приватность",
                                                if (profile.discoverable) "Запросы по ID и никнейму включены" else "Запросы от новых людей выключены",
                                                ReMeshIcons.Shield) { draft = profile; editing = true }
                                        }
                                    }
                                }
                                1 -> {
                                    val friends = links.filter { it.status == "friend" }
                                    val outgoing = links.filter { it.status == "outgoing" }
                                    MeshButton(onClick = { searching = true; target = ""; qrError = "" }, enabled = !busy && profile.alias.isNotBlank(),
                                        modifier = Modifier.fillMaxWidth()) { Icon(ReMeshIcons.Add, null); Spacer(Modifier.width(8.dp)); Text("Добавить друга") }
                                    Text("Друзья · ${friends.size}", style = MaterialTheme.typography.titleLarge)
                                    if (friends.isEmpty()) Text("Подтверждённые друзья появятся здесь", color = colors.onSurfaceVariant)
                                    friends.forEach { SocialLinkRow(it, "Открыть профиль") { selected = it } }
                                    if (outgoing.isNotEmpty()) Text("Отправленные", style = MaterialTheme.typography.titleMedium)
                                    outgoing.forEach { SocialLinkRow(it, "Ожидает ответа") { selected = it } }
                                    if (blocked.isNotEmpty()) Text("Заблокированные", style = MaterialTheme.typography.titleMedium)
                                    blocked.forEach { SocialLinkRow(it, "Заблокирован") { selected = it } }
                                }
                                else -> {
                                    if (newGifts > 0) SocialDestination("Входящие подарки", "$newGifts ожидают решения",
                                        ReMeshIcons.CardGiftcard) { marketPage = AuroraMarketPage.Incoming }
                                    Text("Входящие запросы", style = MaterialTheme.typography.titleLarge)
                                    if (incoming == 0) Text("Новых запросов нет", color = colors.onSurfaceVariant)
                                    links.filter { it.status == "incoming" }.forEach { SocialLinkRow(it, "Запрос в друзья") { selected = it } }
                                    Text("Реакции друзей", style = MaterialTheme.typography.titleLarge)
                                    if (reactions.isEmpty()) Text("Реакций пока нет", color = colors.onSurfaceVariant)
                                    reactions.forEach { event ->
                                        val kind = socialReactions.firstOrNull { it.first == event.optString("kind") }?.second ?: "Реакция"
                                        Surface(shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerLow) {
                                            Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                                Icon(ReMeshIcons.Notifications, null, tint = colors.primary)
                                                Text("${event.optString("alias")} · $kind")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }
    if (mediaEditor) SyncedSocialMedia(::mediaRequest, videoEnabled = videoEnabled) { mediaEditor = false; mediaRevision++ }
    if (wallpaperEditor.isNotBlank() && profile.id.isNotBlank()) {
        WallpaperEditor("$wallpaperEditor/${profile.id}", if (wallpaperEditor == "banner") "Баннер профиля" else "Фон профиля") {
            wallpaperEditor = ""
        }
    }
    if (wallet) TestWalletScreen({ body ->
        request(body.getString("action"), body)
    }) {
        wallet = false
        if (market != null) launchAction { refreshMarket() }
    }
    marketPage?.let { page -> market?.let { data ->
        AuroraMarketScreen(page, data, links.filter { it.status == "friend" }.map { it.profile.id to it.profile.alias },
            ::request, ::refreshMarket, giftRecipient,
            operation = { key -> withContext(Dispatchers.IO) { session.socialOperation(profile.id, key) } },
            completeOperation = { key, token -> withContext(Dispatchers.IO) { session.finishSocialOperation(profile.id, key, token) } }
        ) { marketPage = null; giftRecipient = null }
    } }
    if (qrOpen) AlertDialog(onDismissRequest = { qrOpen = false }, title = { Text("QR профиля") },
        text = { Column(horizontalAlignment = Alignment.CenterHorizontally) {
            SocialQr(profile.id)
            Text("В коде только ID ReMesh. Входящие запросы регулируются приватностью.",
                Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
        } }, confirmButton = { TextButton(onClick = { qrOpen = false }) { Text("Закрыть") } })
    if (searching) AlertDialog(onDismissRequest = { searching = false }, title = { Text("Добавить друга") },
        text = { Column {
            OutlinedTextField(target, { target = it.take(24) },
                label = { Text("ID ReMesh или @никнейм") }, singleLine = true)
            TextButton(onClick = { qrPicker.launch("image/*") }) { Text("Открыть QR с изображения") }
            TextButton(enabled = target.isNotBlank() && !busy, onClick = {
                val value = target.trim().removePrefix("@")
                searching = false
                launchAction {
                    selected = SocialLink(SocialProfile.read(request("profile_lookup",JSONObject().put("term",value))),"public")
                }
            }) { Text("Найти открытый профиль") }
            if (qrError.isNotBlank()) Text(qrError, color = colors.error)
        } },
        confirmButton = {
            TextButton(enabled = target.isNotBlank() && !busy, onClick = {
                val value = target.trim()
                searching = false
                launchAction {
                    val body = if (value.matches(Regex("[0-9a-fA-F]{12}"))) JSONObject().put("id", value.lowercase())
                    else JSONObject().put("nickname", value.removePrefix("@"))
                    request("request", body)
                    refreshLists()
                    message = "Если профиль принимает запросы, приглашение появится у получателя"
                }
            }) { Text("Отправить запрос") }
        }, dismissButton = { TextButton(onClick = { searching = false }) { Text("Отмена") } })
    selected?.let { link ->
        AlertDialog(onDismissRequest = { selected = null }, title = { Text(link.profile.alias) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SocialCover(link.profile, showId = false, photo = friendMedia["avatar"]?.poster,
                        avatarVideo = { modifier, visible -> ProfileVideo(friendMedia["avatar"], link.profile.id, "avatar", ::mediaRequest, modifier, visible && motion) },
                        bannerPhoto = friendMedia["banner"]?.poster, bannerVideo = { modifier, visible ->
                            ProfileVideo(friendMedia["banner"], link.profile.id, "banner", ::mediaRequest, modifier, visible && motion)
                        })
                    if (link.status == "friend" && link.profile.id == friendDiaryOwner) FriendDiarySnapshot(friendDiary)
                    friendMedia["profile"]?.let { media ->
                        var inView by remember(media.id) { mutableStateOf(false) }
                        Box(Modifier.fillMaxWidth().height(92.dp).clip(MaterialTheme.shapes.medium)
                            .onGloballyPositioned { inView = it.boundsInWindow().height >= it.size.height * .55f }) {
                            Image(media.poster, "Фон профиля", Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                            ProfileVideo(media, link.profile.id, "profile", ::mediaRequest, Modifier.matchParentSize(), inView && motion)
                        }
                    }
                    if (friendMedia.isNotEmpty()) TextButton(onClick = { launchAction {
                        friendMedia.values.forEach { media ->
                            mediaRequest(JSONObject().put("action","report").put("id",link.profile.id).put("media",media.id))
                        }
                        selected = null
                        message = "Жалоба на оформление отправлена"
                    } },enabled = !busy) { Text("Пожаловаться на оформление") }
                    if (link.status == "incoming") {
                        MeshButton(onClick = { changeLink("accept", link) }, enabled = !busy) { Text("Принять запрос") }
                    }
                    if (link.status == "friend") {
                        MeshButton(onClick = {
                            giftRecipient = link.profile.id
                            selected = null
                            marketPage = AuroraMarketPage.Store
                        }, enabled = market != null && !busy) { Text("Подарить") }
                        if (friendGifts.isNotEmpty()) {
                            Text("Витрина", style = MaterialTheme.typography.titleMedium)
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                friendGifts.forEach { gift ->
                                    market?.offers?.firstOrNull { it.sku == gift.sku }?.let { offer ->
                                        Column(Modifier.width(90.dp)) {
                                            AuroraGiftArt(offer.art, Modifier.fillMaxWidth().height(64.dp).clip(MaterialTheme.shapes.medium))
                                            Text(offer.title, style = MaterialTheme.typography.labelSmall, maxLines = 2)
                                            Text("№ ${gift.serial}", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                        }
                        Text("Отправить реакцию", style = MaterialTheme.typography.labelLarge)
                        socialReactions.forEach { (kind, label) ->
                            TextButton(onClick = { changeLink("react", link, "kind" to kind) }, enabled = !busy) { Text(label) }
                        }
                    }
                    if (link.status == "public") {
                        if (link.profile.discoverable) TextButton(onClick = { changeLink("request",link) },enabled = !busy) {
                            Text("Отправить запрос в друзья")
                        }
                    } else if (link.status == "blocked") TextButton(onClick = { changeLink("unblock", link) }, enabled = !busy) { Text("Разблокировать") }
                    else {
                        TextButton(onClick = { changeLink("remove", link) }, enabled = !busy) {
                            Text(when (link.status) { "friend" -> "Удалить из друзей"; "outgoing" -> "Отозвать запрос"; else -> "Отклонить запрос" })
                        }
                        TextButton(onClick = { selected = null; reporting = link }, enabled = !busy) { Text("Пожаловаться") }
                        TextButton(onClick = { selected = null; blocking = link }, enabled = !busy) { Text("Заблокировать", color = colors.error) }
                    }
                }
            }, confirmButton = { TextButton(onClick = { selected = null }) { Text("Закрыть") } })
    }
    blocking?.let { link -> AlertDialog(onDismissRequest = { blocking = null }, title = { Text("Заблокировать профиль?") },
        text = { Text("Дружба и связанные запросы будут удалены.") },
        confirmButton = { TextButton(onClick = { blocking = null; changeLink("block", link) }) { Text("Заблокировать") } },
        dismissButton = { TextButton(onClick = { blocking = null }) { Text("Отмена") } }) }
    reporting?.let { link -> AlertDialog(onDismissRequest = { reporting = null }, title = { Text("Причина жалобы") },
        text = { Column { socialReports.forEach { (reason, label) ->
            TextButton(onClick = { reporting = null; changeLink("report", link, "reason" to reason) }) { Text(label) }
        } } }, confirmButton = { TextButton(onClick = { reporting = null }) { Text("Закрыть") } }) }
}

@Composable
private fun SocialChoices(title: String, choices: List<String>, selected: Int, select: (Int) -> Unit) {
    Text(title, style = MaterialTheme.typography.labelLarge)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        choices.forEachIndexed { index, label ->
            FilterChip(selected == index, onClick = { select(index) }, label = { Text(label) })
        }
    }
}

@Composable
private fun SocialLinkRow(link: SocialLink, subtitle: String, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = open, shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SocialAvatar(link.profile, Modifier.size(42.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(link.profile.alias, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
            Icon(ReMeshIcons.ChevronRight, null, tint = colors.primary)
        }
    }
}

@Composable
private fun SocialDestination(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large
    Row(Modifier.fillMaxWidth().clip(shape).background(Brush.horizontalGradient(listOf(
        colors.surfaceContainer, lerp(colors.surfaceContainer, colors.primaryContainer, .4f))))
        .clickable(onClick = open).heightIn(min = 54.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, tint = colors.primary)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        Icon(ReMeshIcons.ChevronRight, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
    }
}

private data class ProfileMedia(val id: String, val poster: ImageBitmap, val isVideo: Boolean)

@Composable
private fun ProfileVideo(
    media: ProfileMedia?, target: String, slot: String, request: suspend (JSONObject) -> JSONObject,
    modifier: Modifier, play: Boolean
) {
    if (media?.isVideo != true) return
    SyncedSocialVideo(media.id, {
        request(JSONObject().put("action", "get_video").put("id", target).put("slot", slot))
    }, modifier, play && ru.mesh.expressive.ui.components.LocalFluidEffectsAllowed.current)
}

@Composable
private fun SocialCover(profile: SocialProfile, showId: Boolean = true, stats: List<Pair<String, Int>> = emptyList(),
    banner: WallpaperStyle = WallpaperStyle(), photo: ImageBitmap? = null, bannerPhoto: ImageBitmap? = null,
    avatarVideo: @Composable (Modifier, Boolean) -> Unit = { _, _ -> },
    bannerVideo: @Composable (Modifier, Boolean) -> Unit = { _, _ -> }) {
    var bannerVisible by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val tint = listOf(colors.primary, Color(0xFF43A8C0), Color(0xFF9F83D8), Color(0xFFD49750))
        .getOrElse(profile.cover) { colors.primary }
    val shape = MaterialTheme.shapes.extraLarge
    Surface(Modifier.fillMaxWidth(), shape = shape, color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, lerp(colors.outlineVariant, tint, .3f))) {
        Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(
            lerp(colors.surfaceContainer, tint, .19f), colors.surfaceContainerLow))).padding(10.dp)) {
            Box(Modifier.fillMaxWidth().height(if (showId) 144.dp else 78.dp).clip(MaterialTheme.shapes.large)
                .onGloballyPositioned { coordinates ->
                    bannerVisible = coordinates.boundsInWindow().height >= coordinates.size.height * .55f
                }) {
            Canvas(Modifier.matchParentSize()) {
                drawRect(Brush.linearGradient(listOf(Color(0xFF0A231B), lerp(Color(0xFF173F34), tint, .58f), Color(0xFF122D37))))
                val w = size.width
                val h = size.height
                val wave = Path().apply {
                    moveTo(-.08f * w, .76f * h)
                    cubicTo(.25f * w, -.43f * h, .42f * w, .14f * h, .57f * w, .65f * h)
                    cubicTo(.76f * w, 1.32f * h, .92f * w, 1.03f * h, 1.05f * w, .33f * h)
                }
                drawPath(wave, tint.copy(alpha = .22f), style = Stroke(29.dp.toPx()))
                drawPath(wave, Brush.horizontalGradient(listOf(Color(0xFFB4F9DC), tint, Color(0xFFD9FFF2))),
                    alpha = .8f, style = Stroke(2.dp.toPx()))
                drawCircle(Brush.radialGradient(listOf(Color(0xFFBBFFE0).copy(alpha = .27f), Color.Transparent),
                    Offset(w * .76f, h * .33f), w * .6f), w * .6f, Offset(w * .76f, h * .33f))
            }
            if (banner.name.isNotBlank()) AuroraWallpaper(banner, Modifier.matchParentSize(), focused = bannerVisible)
            else if (bannerPhoto != null) {
                Image(bannerPhoto,null,Modifier.matchParentSize(),contentScale=ContentScale.Crop)
                bannerVideo(Modifier.matchParentSize(), bannerVisible)
            }
            }
            Row(Modifier.padding(horizontal = 6.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                var avatarVisible by remember(profile.id) { mutableStateOf(false) }
                Box(Modifier.size(60.dp).clip(CircleShape).onGloballyPositioned {
                    avatarVisible = it.boundsInWindow().height >= it.size.height * .55f
                }) {
                    SocialAvatar(profile, Modifier.matchParentSize().reMeshEntrance(profile.frame), photo)
                    avatarVideo(Modifier.matchParentSize(), avatarVisible)
                    SocialFrame(profile.frame, Modifier.matchParentSize())
                }
                Column(Modifier.weight(1f)) {
                    Text(profile.alias.ifBlank { "Твой профиль" }, style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (profile.nickname.isNotBlank()) Text("@${profile.nickname}", style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurfaceVariant)
                    Text(socialMoods.getOrElse(profile.mood) { socialMoods.first() }, color = colors.primary,
                        style = MaterialTheme.typography.labelMedium)
                    if (showId && profile.id.isNotBlank()) Text("ID ${profile.id}", style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant)
                }
            }
            if (stats.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                stats.forEach { (label, count) ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(count.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(label, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun SocialAvatar(profile: SocialProfile, modifier: Modifier, photo: ImageBitmap? = null) {
    val colors = MaterialTheme.colorScheme
    Box(modifier.clip(CircleShape).background(colors.primaryContainer), contentAlignment = Alignment.Center) {
        if (photo != null) Image(photo,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
        SocialFrame(profile.frame, Modifier.matchParentSize())
        if (photo != null) return@Box
        val icon = when (profile.avatar) { 1 -> ReMeshIcons.MenuBook; 2 -> ReMeshIcons.Public; 3 -> ReMeshIcons.Grade; else -> null }
        if (icon == null) Text(profile.alias.trim().take(2).uppercase().ifBlank { "R" },
            color = colors.onPrimaryContainer, style = MaterialTheme.typography.titleMedium)
        else Icon(icon, null, Modifier.fillMaxSize(.48f), tint = colors.onPrimaryContainer)
    }
}

@Composable
internal fun SocialFrame(frame: Int, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val ring by animateFloatAsState(if (frame == 0) 0f else 1f,
        reMeshTween(260, reMeshMotionEnabled()), label = "socialFrame")
    if (frame == 0 && ring == 0f) return
    Canvas(modifier) {
        val inset = 1.5.dp.toPx()
        drawArc(colors.primary.copy(alpha = ring), -85f, 290f, false, Offset(inset, inset),
            size.copy(width = size.width - 2 * inset, height = size.height - 2 * inset), style = Stroke(1.5.dp.toPx()))
        if (frame == 2) drawCircle(colors.primary.copy(alpha = .66f * ring),
            radius = size.minDimension / 2 - 4.dp.toPx(), style = Stroke(1.dp.toPx()))
    }
}
