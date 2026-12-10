package ru.mesh.expressive.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import coil.compose.AsyncImage
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject
import ru.mesh.expressive.R
import ru.mesh.expressive.ui.components.LocalHapticFeedbackEnabled
import ru.mesh.expressive.ui.components.MeshButton
import ru.mesh.expressive.ui.components.MeshScrollableTabs
import ru.mesh.expressive.ui.components.reMeshMotionEnabled
import ru.mesh.expressive.ui.components.reMeshTween
import ru.mesh.expressive.ui.icons.ReMeshIcons
import kotlin.math.cos
import kotlin.math.sin

internal data class AuroraOffer(
    val sku: String, val title: String, val collection: String, val rarity: String,
    val price: Int, val edition: Int, val issued: Int, val active: Boolean, val art: String = sku,
    val nft: Boolean = false, val skin: String = ""
) {
    val available get() = active && (edition == 0 || issued < edition)
    val tier get() = when (rarity) {
        "legendary" -> "Легендарный"
        "epic" -> "Суперредкий"
        "rare" -> "Редкий"
        else -> "Обычный"
    }
    val tint get() = when (rarity) {
        "legendary" -> Color(0xFFFFCF87)
        "epic" -> Color(0xFFD3B1FF)
        "rare" -> Color(0xFFA8DDFF)
        else -> Color(0xFFA1EBC7)
    }

    companion object {
        fun read(json: JSONObject) = AuroraOffer(json.optString("sku"), json.optString("title"),
            json.optString("collection"), json.optString("rarity"), json.optInt("price"),
            json.optInt("edition"), json.optInt("issued"), json.optBoolean("active"), json.optString("art", json.optString("sku")),
            json.optString("kind") == "nft", json.optString("skin"))
    }
}

internal data class AuroraGift(
    val id: Long, val sku: String, val serial: Int, val price: Int, val pinned: Boolean,
    val pending: Boolean, val canAccept: Boolean
) {
    companion object {
        fun read(json: JSONObject) = AuroraGift(json.optLong("item"), json.optString("sku"), json.optInt("serial"),
            json.optInt("price"), json.optBoolean("visible"), !json.isNull("incoming"), json.optBoolean("can_accept"))
    }
}

internal data class AuroraMarketData(
    val offers: List<AuroraOffer>, val gifts: List<AuroraGift>, val incoming: List<AuroraGift>, val balance: Int
) {
    companion object {
        fun read(json: JSONObject) = AuroraMarketData(json.objects("catalog").map(AuroraOffer::read),
            json.objects("items").map(AuroraGift::read), json.objects("incoming").map(AuroraGift::read), json.optInt("balance"))
    }
}

internal enum class AuroraMarketPage(val title: String) {
    Store("Магазин"), Inventory("Коллекции"), Incoming("Полученные")
}

private val attachmentArt = mapOf(
    "soundwave" to R.drawable.aurora_gift_soundwave,
    "cozy_socks" to R.drawable.aurora_gift_cozy_socks,
    "sweet_freeze" to R.drawable.aurora_gift_sweet_freeze,
    "candy_pop" to R.drawable.aurora_gift_candy_pop,
    "aurora_bloom" to R.drawable.aurora_gift_aurora_bloom,
    "berry_delight" to R.drawable.aurora_gift_berry_delight,
    "emerald" to R.drawable.aurora_gift_emerald,
    "urban_backpack" to R.drawable.aurora_gift_urban_backpack,
    "kotost_original" to R.drawable.aurora_gift_kotost_original,
    "kotost_laser" to R.drawable.aurora_gift_kotost_laser,
    "kotost_cyber" to R.drawable.aurora_gift_kotost_cyber,
    "maxwell_original" to R.drawable.aurora_gift_maxwell_original,
    "maxwell_laser" to R.drawable.aurora_gift_maxwell_laser,
    "maxwell_afterhours" to R.drawable.aurora_gift_maxwell_afterhours,
    "kotost_night_mix" to R.drawable.aurora_gift_kotost_night_mix,
    "kotost_trailblazer" to R.drawable.aurora_gift_kotost_trailblazer,
    "kotost_starfaring" to R.drawable.aurora_gift_kotost_starfaring,
    "kotost_crystal" to R.drawable.aurora_gift_kotost_crystal,
    "kotost_royal" to R.drawable.aurora_gift_kotost_royal,
    "maxwell_sonar" to R.drawable.aurora_gift_maxwell_sonar,
    "maxwell_midnight" to R.drawable.aurora_gift_maxwell_midnight,
    "maxwell_violet" to R.drawable.aurora_gift_maxwell_violet,
    "maxwell_sakura" to R.drawable.aurora_gift_maxwell_sakura,
    "maxwell_cosmic" to R.drawable.aurora_gift_maxwell_cosmic,
)

private val giftArt = attachmentArt + mapOf(
    "crystal" to R.drawable.aurora_gift_crystal, "frost" to R.drawable.aurora_gift_frost,
    "jelly" to R.drawable.aurora_gift_jelly, "compass" to R.drawable.aurora_gift_compass,
    "moon" to R.drawable.aurora_gift_moon, "planet" to R.drawable.aurora_gift_planet,
    "fox" to R.drawable.aurora_gift_fox, "drop" to R.drawable.aurora_gift_drop, "star" to R.drawable.aurora_gift_star,
    "pine" to R.drawable.aurora_gift_pine, "crown" to R.drawable.aurora_gift_crown,
    "feather" to R.drawable.aurora_gift_feather, "hourglass" to R.drawable.aurora_gift_hourglass,
    "flower" to R.drawable.aurora_gift_flower, "lantern" to R.drawable.aurora_gift_lantern,
    "prism" to R.drawable.aurora_gift_prism, "shell" to R.drawable.aurora_gift_shell,
    "comet" to R.drawable.aurora_gift_comet, "book" to R.drawable.aurora_gift_book, "knot" to R.drawable.aurora_gift_knot
)

@Composable
internal fun AuroraGiftArt(sku: String, modifier: Modifier = Modifier) {
    val paint = giftArt[sku]
    val isAttachment = sku in attachmentArt
    val colors = MaterialTheme.colorScheme
    val background = if (isAttachment) Brush.radialGradient(listOf(colors.primaryContainer.copy(alpha = .46f),
        colors.surfaceContainerLow)) else Brush.linearGradient(listOf(Color(0xFF071310), Color(0xFF071310)))
    Box(modifier.background(background), contentAlignment = Alignment.Center) {
        if (paint != null) AsyncImage(paint, null, Modifier.fillMaxSize(if (isAttachment) .9f else 1f), contentScale = ContentScale.Fit)
        else Icon(ReMeshIcons.CardGiftcard, null, Modifier.size(32.dp), tint = Color(0xFFA1EBC7))
    }
}

private data class GiftSelection(val offer: AuroraOffer, val gift: AuroraGift? = null)
private data class MarketCommand(val action: String, val sku: String, val item: Long, val target: String?, val price: Int)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AuroraMarketScreen(
    initialPage: AuroraMarketPage,
    data: AuroraMarketData,
    friends: List<Pair<String, String>>,
    request: suspend (String, JSONObject) -> JSONObject,
    reload: suspend () -> Unit,
    giftRecipient: String?,
    operation: suspend (String) -> String,
    completeOperation: suspend (String, String) -> Unit,
    close: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf(initialPage) }
    var collection by remember { mutableStateOf("") }
    var nftOnly by remember { mutableStateOf(false) }
    var ownership by remember { mutableStateOf<List<JSONObject>?>(null) }
    var rarity by remember { mutableStateOf("") }
    var rarityMenu by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf<GiftSelection?>(null) }
    var celebration by remember { mutableStateOf<Pair<AuroraOffer, String>?>(null) }
    var confirm by remember { mutableStateOf<MarketCommand?>(null) }
    var choosingFriend by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val offers = remember(data.offers) { data.offers.associateBy(AuroraOffer::sku) }

    fun submit(command: MarketCommand) {
        if (busy) return
        busy = true
        error = ""
        scope.launch {
            try {
                val key = when (command.action) {
                    "market_accept" -> "open:${command.item}"
                    "market_gift" -> "send:${command.target}:${command.sku}"
                    else -> listOf(command.action, command.sku, command.item, command.target, command.price).joinToString(":")
                }
                val token = operation(key)
                val body = JSONObject().put("operation", token).put("sku", command.sku).put("item", command.item)
                    .put("price", command.price)
                command.target?.let { body.put("id", it) }
                request(command.action, body)
                reload()
                completeOperation(key, token)
                val headline = when (command.action) {
                    "market_accept" -> "Подарок открыт"
                    "market_buy" -> "В коллекции"
                    "market_gift", "market_send" -> "Подарок отправлен"
                    else -> null
                }
                if (headline != null) selection?.offer?.let { celebration = it to headline }
                if (command.action == "market_accept" || command.action == "market_buy") page = AuroraMarketPage.Inventory
                confirm = null
                selection = null
                choosingFriend = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Не удалось выполнить операцию"
            } finally {
                busy = false
            }
        }
    }

    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = colors.background) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = close) { Icon(ReMeshIcons.ChevronLeft, "Назад в профиль") }
                    Column(Modifier.weight(1f)) {
                        Text("ReMesh Market", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text("Тестовые ReCoins", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                    }
                    Text("${vipNumber(data.balance)} RC", color = colors.primary, fontWeight = FontWeight.Bold)
                }
                MeshScrollableTabs(page.ordinal, Modifier.padding(horizontal = 14.dp)) {
                    AuroraMarketPage.entries.forEach { item ->
                        val label = if (item == AuroraMarketPage.Incoming && data.incoming.isNotEmpty())
                            "${item.title} · ${data.incoming.size}" else item.title
                        Tab(page == item, { page = item }, text = { Text(label, maxLines = 1) })
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (error.isNotBlank()) Text(error, Modifier.padding(16.dp), color = colors.error)
                if (page == AuroraMarketPage.Store) {
                    Row(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(!nftOnly, { nftOnly = false; collection = ""; rarity = "" }, { Text("Подарки") })
                        FilterChip(nftOnly, { nftOnly = true; collection = ""; rarity = "" }, { Text("NFT · Коллекции") })
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(collection.isEmpty(), { collection = "" }, { Text("Все") })
                            data.offers.filter { it.nft == nftOnly }.map(AuroraOffer::collection).distinct().forEach { category ->
                                FilterChip(collection == category, { collection = category }, { Text(category) })
                            }
                        }
                        Box {
                            TextButton(onClick = { rarityMenu = true }) { Text("Редкость") }
                            DropdownMenu(rarityMenu, { rarityMenu = false }) {
                                DropdownMenuItem(text = { Text("Любая") }, onClick = { rarity = ""; rarityMenu = false })
                                data.offers.distinctBy(AuroraOffer::rarity).forEach { offer ->
                                    DropdownMenuItem(text = { Text(offer.tier) }, onClick = { rarity = offer.rarity; rarityMenu = false })
                                }
                            }
                        }
                    }
                }
                key(page) {
                    LazyVerticalGrid(columns = GridCells.Adaptive(145.dp), contentPadding = PaddingValues(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        when (page) {
                            AuroraMarketPage.Store -> {
                                val visible = data.offers.filter { it.nft == nftOnly && (collection.isEmpty() || it.collection == collection) &&
                                    (rarity.isEmpty() || it.rarity == rarity) && (it.active || it.nft) }
                                if (visible.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Text("Ничего не найдено") }
                                items(visible, key = AuroraOffer::sku) { offer ->
                                    GiftTile(offer, if (offer.available) "${vipNumber(offer.price)} RC" else if (offer.active) "Тираж закончился" else "Продажа закрыта") {
                                        error = ""; selection = GiftSelection(offer)
                                    }
                                }
                            }
                            AuroraMarketPage.Inventory, AuroraMarketPage.Incoming -> {
                                val owned = if (page == AuroraMarketPage.Inventory) data.gifts else data.incoming
                                if (owned.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                                    Text(if (page == AuroraMarketPage.Inventory) "В коллекции пока пусто" else "Новых подарков пока нет")
                                }
                                owned.groupBy { offers[it.sku]?.collection.orEmpty() }.forEach { (category, gifts) ->
                                    item(span = { GridItemSpan(maxLineSpan) }) {
                                        Text(category, style = MaterialTheme.typography.titleMedium, color = colors.primary)
                                    }
                                    items(gifts, key = AuroraGift::id) { gift ->
                                        offers[gift.sku]?.let { offer ->
                                            GiftTile(offer, "№ ${gift.serial}" + when {
                                                gift.pinned -> " · В витрине"
                                                gift.pending && page == AuroraMarketPage.Inventory -> " · Отправлен"
                                                else -> ""
                                            }) { error = ""; selection = GiftSelection(offer, gift) }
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
    selection?.let { (offer, gift) ->
        fun command(action: String, target: String? = null) = MarketCommand(action, offer.sku, gift?.id ?: 0, target, offer.price)
        AlertDialog(onDismissRequest = { if (!busy) { selection = null; error = "" } }, title = { Text(offer.title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    AuroraGiftPreview(offer)
                    Text("${offer.tier} · ${offer.collection}", style = MaterialTheme.typography.labelLarge)
                    if (gift != null) Text("Экземпляр № ${gift.serial}")
                    else if (offer.edition > 0) Text("Осталось ${(offer.edition - offer.issued).coerceAtLeast(0)} из ${offer.edition}")
                    if (offer.nft && gift != null && page == AuroraMarketPage.Inventory && !gift.pending)
                        TextButton(onClick = {
                            scope.launch {
                                try { ownership = request("market_history", JSONObject().put("item", gift.id)).objects("history") }
                                catch (e: CancellationException) { throw e }
                                catch (e: Exception) { error = e.message ?: "История недоступна" }
                            }
                        }) { Text("История владения") }
                    if (error.isNotBlank() && confirm == null) Text(error, color = colors.error)
                    when {
                        gift == null -> {
                            val canBuy = !busy && offer.available && data.balance >= offer.price
                            if (giftRecipient == null) MeshButton(onClick = { confirm = command("market_buy") },
                                enabled = canBuy, modifier = Modifier.fillMaxWidth()) { Text("Купить себе за ${offer.price} RC") }
                            MeshButton(onClick = {
                                if (giftRecipient == null) choosingFriend = true
                                else confirm = command("market_gift", giftRecipient)
                            }, enabled = canBuy && friends.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                                Text("Подарить за ${offer.price} RC")
                            }
                        }
                        page == AuroraMarketPage.Incoming -> {
                            MeshButton(onClick = { submit(command("market_accept")) }, enabled = !busy && gift.canAccept,
                                modifier = Modifier.fillMaxWidth()) { Text("Открыть подарок") }
                            TextButton(onClick = { submit(command("market_decline")) }, enabled = !busy) { Text("Отклонить") }
                        }
                        gift.pending -> Text("Ожидает решения получателя", color = colors.onSurfaceVariant)
                        else -> {
                            MeshButton(onClick = { choosingFriend = true }, enabled = !busy && friends.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth()) { Text("Подарить другу") }
                            TextButton(onClick = { submit(command(if (gift.pinned) "market_unpin" else "market_pin")) },
                                enabled = !busy) { Text(if (gift.pinned) "Убрать из витрины" else "Показать в витрине") }
                            TextButton(onClick = { confirm = command("market_recycle") }, enabled = !busy) {
                                Text("Обменять на ${gift.price * 3 / 5} RC")
                            }
                        }
                    }
                }
            }, confirmButton = { TextButton(onClick = { selection = null; error = "" }, enabled = !busy) { Text("Закрыть") } })
        if (choosingFriend) AlertDialog(onDismissRequest = { if (!busy) choosingFriend = false },
            title = { Text("Кому подарить?") },
            text = {
                Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
                    friends.forEach { (id, label) ->
                        TextButton(onClick = { choosingFriend = false; confirm = command(if (gift == null) "market_gift" else "market_send", id) },
                            enabled = !busy) { Text(label) }
                    }
                }
            }, confirmButton = { TextButton(onClick = { choosingFriend = false }, enabled = !busy) { Text("Отмена") } })
        confirm?.let { current ->
            AlertDialog(onDismissRequest = { if (!busy) confirm = null }, title = { Text(when (current.action) {
                "market_buy" -> "Купить «${offer.title}»?"
                "market_gift", "market_send" -> "Подарить «${offer.title}»?"
                else -> "Обменять «${offer.title}»?"
            }) }, text = {
                Column {
                    Text(when (current.action) {
                        "market_buy" -> "Из тестового кошелька спишется ${offer.price} RC."
                        "market_gift" -> "Из кошелька спишется ${offer.price} RC. Подарок появится у получателя во входящих."
                        "market_send" -> "Подтвердит получение: ${friends.firstOrNull { it.first == current.target }?.second.orEmpty()}."
                        else -> "В кошелёк вернётся ${(gift?.price ?: 0) * 3 / 5} RC. Экземпляр будет удалён из коллекции."
                    })
                    if (error.isNotBlank()) Text(error, color = colors.error)
                }
            }, confirmButton = { TextButton(onClick = { submit(current) }, enabled = !busy) {
                Text(if (busy) "Выполняется…" else "Подтвердить")
            } }, dismissButton = { TextButton(onClick = { confirm = null; error = "" }, enabled = !busy) { Text("Отмена") } })
        }
    }
    ownership?.let { rows ->
        AlertDialog(onDismissRequest = { ownership = null }, title = { Text("История владения") },
            text = { Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                if (rows.isEmpty()) Text("Записей пока нет")
                rows.forEach { entry ->
                    val date = java.time.Instant.ofEpochSecond(entry.optLong("at")).atZone(java.time.ZoneId.systemDefault())
                        .format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy"))
                    Text("$date · ${if (entry.optString("event") == "issued") "Выпуск" else "Передача"}" +
                        if (entry.optBoolean("self")) " · Твоё владение" else "")
                }
            } }, confirmButton = { TextButton(onClick = { ownership = null }) { Text("Закрыть") } })
    }
    celebration?.let { (offer, title) -> AuroraGiftReveal(offer, title) { celebration = null } }
}

@Composable
private fun AuroraGiftPreview(offer: AuroraOffer) {
    val animated = reMeshMotionEnabled() && offer.rarity in listOf("epic", "legendary")
    Box(Modifier.fillMaxWidth().height(152.dp).clip(MaterialTheme.shapes.large)) {
        AuroraGiftArt(offer.art, Modifier.matchParentSize())
        if (animated) {
            val light = rememberInfiniteTransition(label = "giftPreview")
            val sweep = light.animateFloat(-.6f, 1.6f, infiniteRepeatable(
                tween(durationMillis = 2500, easing = FastOutSlowInEasing), RepeatMode.Restart), label = "giftLight")
            Canvas(Modifier.matchParentSize()) {
                val x = size.width * sweep.value
                val width = size.width * .19f
                drawRect(Brush.linearGradient(listOf(Color.Transparent, offer.tint.copy(alpha = .27f), Color.Transparent),
                    start = Offset(x - width, 0f), end = Offset(x + width, size.height * .45f)))
            }
        }
    }
}

@Composable
internal fun GiftTile(offer: AuroraOffer, label: String, modifier: Modifier = Modifier, open: () -> Unit) {
    val shape = MaterialTheme.shapes.large
    Column(modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainerLow).clickable(onClick = open)) {
        Box {
            AuroraGiftArt(offer.art, Modifier.fillMaxWidth().aspectRatio(1.24f))
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp).background(offer.tint))
        }
        Column(Modifier.padding(horizontal = 9.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(if (offer.nft) offer.collection else offer.title, style = MaterialTheme.typography.titleSmall, maxLines = 2)
            if (offer.nft) Text(offer.skin, style = MaterialTheme.typography.labelSmall)
            Text(offer.tier, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
            Text(label, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun AuroraGiftReveal(offer: AuroraOffer, title: String, close: () -> Unit) {
    val motion = reMeshMotionEnabled()
    val haptic = LocalHapticFeedback.current
    val allowHaptic = LocalHapticFeedbackEnabled.current
    val progress = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(offer) {
        if (allowHaptic) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        progress.animateTo(1f, reMeshTween(1250, motion))
    }
    Dialog(onDismissRequest = close) {
        val shape = MaterialTheme.shapes.extraLarge
        Column(Modifier.clip(shape).background(Color(0xFF081A14)).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, color = Color(0xFFD9F9E8), style = MaterialTheme.typography.headlineSmall)
            Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
                Canvas(Modifier.matchParentSize()) {
                    val animation = progress.value
                    drawCircle(Brush.radialGradient(listOf(offer.tint.copy(alpha = .35f), Color.Transparent),
                        center, size.minDimension * .48f), size.minDimension * .48f)
                    repeat(32) { index ->
                        val angle = index * 2.399963
                        val distance = size.minDimension * (.25f + (index % 7) * .025f) * animation
                        val point = Offset(center.x + cos(angle).toFloat() * distance, center.y + sin(angle).toFloat() * distance)
                        drawCircle(offer.tint.copy(alpha = .5f * (1f - animation) + .15f), 1.dp.toPx() + index % 3, point)
                    }
                }
                AuroraGiftArt(offer.art, Modifier.fillMaxWidth(.76f).aspectRatio(1.24f).graphicsLayer {
                    val animation = progress.value
                    alpha = animation
                    scaleX = .58f + animation * .42f
                    scaleY = scaleX
                    rotationY = (1f - animation) * -34f
                    translationY = (1f - animation) * 38.dp.toPx()
                }.clip(MaterialTheme.shapes.large))
            }
            Text(offer.title, color = offer.tint, style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = close) { Text(if (progress.value < 1f) "Пропустить" else "В коллекцию", color = Color(0xFFA1EBC7)) }
        }
    }
}
