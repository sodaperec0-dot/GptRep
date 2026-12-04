package ru.mesh.expressive.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import ru.mesh.expressive.data.local.SessionManager
import ru.mesh.expressive.data.remote.StableSocial
import ru.mesh.expressive.data.remote.SocialRequestError
import java.io.IOException
import org.json.JSONException

private data class Person(val id: String, val alias: String, val status: String) {
    constructor(json: JSONObject) : this(json.getString("id"), json.optString("alias"), json.optString("status"))
}

private fun JSONObject.rows(key: String): List<JSONObject> =
    optJSONArray(key)?.let { rows -> List(rows.length()) { rows.getJSONObject(it) } }.orEmpty()

@Composable
internal fun StabilizedSocialScreen(session: SessionManager, local: Boolean, dismiss: () -> Unit) {
    val api = remember(session, local) { StableSocial(session, local) }
    val scope = rememberCoroutineScope()
    var route by remember { mutableStateOf("profile") }
    var me by remember { mutableStateOf<JSONObject?>(null) }
    var links by remember { mutableStateOf<List<Person>?>(null) }
    var market by remember { mutableStateOf<JSONObject?>(null) }
    var selected by remember { mutableStateOf<Person?>(null) }
    var offer by remember { mutableStateOf<JSONObject?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var retry by remember { mutableStateOf<(suspend () -> Unit)?>(null) }
    var alias by remember { mutableStateOf("") }
    var term by remember { mutableStateOf("") }
    var openProfile by remember { mutableStateOf(false) }
    var discoverable by remember { mutableStateOf(false) }

    fun showProfile(profile: JSONObject) {
        me = profile
        alias = profile.optString("alias")
        openProfile = profile.optBoolean("public_profile")
        discoverable = profile.optBoolean("discoverable")
    }
    suspend fun loadMe() = showProfile(api.call("profile_get"))

    suspend fun loadFriends() {
        links = api.call("list").rows("links").map(::Person)
    }
    suspend fun loadGifts() {
        market = api.call("market_get")
    }
    fun run(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = ""
        retry = null
        notice = ""
        scope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IOException) {
                error = "Сервер недоступен. Проверь соединение."
                retry = action
            } catch (failure: SocialRequestError) {
                error = failure.message.orEmpty()
                if (failure.status >= 500) retry = action
            } catch (_: JSONException) {
                error = "Сервер вернул неполные данные."
                retry = action
            } finally {
                busy = false
            }
        }
    }
    suspend fun mutateGift(key: String, action: String, body: JSONObject, refresh: suspend () -> Unit = {}) {
        val actor = checkNotNull(me).getString("id")
        val operation = withContext(Dispatchers.IO) { session.socialOperation(actor, key) }
        api.call(action, body.put("operation", operation))
        refresh()
        withContext(Dispatchers.IO) { session.finishSocialOperation(actor, key, operation) }
    }
    fun routeTo(next: String) {
        route = next
        selected = null
        when (next) {
            "profile" -> run { loadMe() }
            "friends" -> run { loadFriends() }
            "gifts" -> run { loadGifts() }
        }
    }
    LaunchedEffect(api) {
        if (api.hasAccount()) run { loadMe() }
    }

    Dialog(dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(
                Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(dismiss) { Text("Закрыть Social") }
                Text("ReMesh Social", style = MaterialTheme.typography.headlineSmall)
                if (local) Text("Локальный сервер · тестовые аккаунты")
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
                retry?.let { action -> OutlinedButton({ run(action) }, enabled = !busy) { Text("Повторить") } }
                if (notice.isNotEmpty()) Text(notice)
                if (!api.hasAccount() && me == null) {
                    Text("Создай аккаунт ReMesh, чтобы открыть профиль. Аккаунт МЭШ для Social не нужен.")
                    Button({ run { api.register(); loadMe() } }, enabled = !busy) { Text("Создать аккаунт ReMesh") }
                } else {
                    Button({ routeTo("profile") }, enabled = !busy) { Text("Мой профиль") }
                    if (me == null) {
                        Text(if (busy) "Загружается профиль" else "Профиль пока не загружен")
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton({ routeTo("friends") }, enabled = !busy) { Text("Друзья") }
                            OutlinedButton({ routeTo("gifts") }, enabled = !busy) { Text("Подарки") }
                        }
                        when (route) {
                            "profile" -> {
                                Text("Мой профиль", style = MaterialTheme.typography.titleLarge)
                                Text("ID ${me?.optString("id").orEmpty()}")
                                if (me?.optString("alias").orEmpty().isBlank()) Text("У профиля пока нет имени.")
                                OutlinedTextField(alias, { alias = it.take(30) }, label = { Text("Имя профиля") }, singleLine = true)
                                Row { Checkbox(openProfile, { openProfile = it }); Text("Открытый профиль") }
                                Row { Checkbox(discoverable, { discoverable = it }); Text("Принимать запросы в друзья") }
                                Button({
                                    val changes = JSONObject().put("alias", alias.trim())
                                        .put("public_profile", openProfile).put("discoverable", discoverable)
                                    run { showProfile(api.call("profile_save", changes)); notice = "Профиль сохранён" }
                                }, enabled = !busy && alias.trim().length >= 2) { Text("Сохранить профиль") }
                            }
                            "friends" -> {
                                Text("Друзья", style = MaterialTheme.typography.titleLarge)
                                OutlinedTextField(term, { term = it.take(21) }, label = { Text("ID или никнейм") }, singleLine = true)
                                OutlinedButton({
                                    val value = term.trim().removePrefix("@")
                                    run { selected = Person(api.call("profile_lookup", JSONObject().put("term", value))) }
                                }, enabled = !busy && term.trim().length >= 3) { Text("Найти профиль") }
                                if (links?.isEmpty() == true) Text("Список друзей пока пуст.")
                                links.orEmpty().forEach { link ->
                                    TextButton({ selected = link }, enabled = !busy) {
                                        Text(link.alias + when (link.status) {
                                            "incoming" -> " · входящий запрос"
                                            "outgoing" -> " · запрос отправлен"
                                            else -> ""
                                        })
                                    }
                                }
                            }
                            "gifts" -> {
                                Text("Подарки", style = MaterialTheme.typography.titleLarge)
                                market?.let { inventory ->
                                    val titles = inventory.rows("catalog").associate { it.getString("sku") to it.getString("title") }
                                    val incoming = inventory.rows("incoming")
                                    Text("Входящие (${incoming.size})", style = MaterialTheme.typography.titleMedium)
                                    if (incoming.isEmpty()) Text("Новых подарков пока нет.")
                                    incoming.forEach { gift ->
                                        val item = gift.getLong("item")
                                        Text(titles[gift.optString("sku")] ?: "Подарок №$item")
                                        if (gift.optBoolean("can_accept")) Button({
                                            run {
                                                mutateGift("open:$item", "market_accept", JSONObject().put("item", item)) { loadGifts() }
                                                notice = "Подарок открыт"
                                            }
                                        }, enabled = !busy) { Text("Открыть") }
                                        else Text("Отправитель недоступен")
                                    }
                                    Text("Коллекция", style = MaterialTheme.typography.titleMedium)
                                    val owned = inventory.rows("items").filter { it.isNull("incoming") }
                                    if (owned.isEmpty()) Text("Коллекция пока пуста.")
                                    owned.forEach { gift ->
                                        val title = titles[gift.optString("sku")] ?: "Подарок"
                                        Text("$title · №${gift.getLong("serial")}")
                                    }
                                }
                                OutlinedButton({ run { loadGifts() } }, enabled = !busy) { Text("Обновить подарки") }
                            }
                        }
                    }
                }
            }
        }
    }
    selected?.let { person ->
        AlertDialog(
            onDismissRequest = { if (!busy) { selected = null; offer = null } },
            title = { Text(person.alias.ifBlank { "Профиль ReMesh" }) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("ID ${person.id}")
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
                    retry?.let { action -> TextButton({ run(action) }, enabled = !busy) { Text("Повторить") } }
                    when (person.status) {
                        "friend" -> {
                            Button({
                                run {
                                    loadGifts()
                                    offer = market?.rows("catalog")?.filter {
                                        it.optString("kind") == "gift" && it.optBoolean("active") &&
                                            (it.optInt("edition") == 0 || it.optInt("issued") < it.optInt("edition"))
                                    }?.minByOrNull { it.optInt("price", Int.MAX_VALUE) }
                                    if (offer == null) notice = "Нет доступных подарков."
                                }
                            }, enabled = !busy) { Text("Подарить") }
                            if (local) {
                                TextButton({ run { api.call("wallet_daily"); loadGifts(); notice = "Баланс: ${market?.optInt("balance")} RC" } },
                                    enabled = !busy) { Text("Получить тестовые ReCoins") }
                            }
                            if (notice.isNotEmpty()) Text(notice)
                            offer?.let { gift ->
                                val sku = gift.getString("sku")
                                val title = gift.getString("title")
                                val price = gift.getInt("price")
                                Text("Отправить $title за $price RC?")
                                Button({
                                    run {
                                        mutateGift("send:${person.id}:$sku", "market_gift",
                                            JSONObject().put("id", person.id).put("sku", sku).put("price", price))
                                        offer = null
                                        selected = null
                                        notice = "Подарок отправлен"
                                    }
                                }, enabled = !busy) { Text("Подтвердить отправку") }
                            }
                        }
                        "incoming" -> Button({
                            run {
                                api.call("accept", JSONObject().put("id", person.id))
                                val friend = person.copy(status = "friend")
                                links = links?.map { if (it.id == person.id) friend else it }
                                selected = friend
                            }
                        }, enabled = !busy) { Text("Принять запрос") }
                        "outgoing" -> Text("Запрос в друзья отправлен.")
                        else -> Button({
                            run {
                                api.call("request", JSONObject().put("id", person.id))
                                selected = null
                                notice = "Запрос отправлен"
                            }
                        }, enabled = !busy) { Text("Добавить в друзья") }
                    }
                }
            },
            confirmButton = { TextButton({ selected = null; offer = null }, enabled = !busy) { Text("Закрыть профиль") } }
        )
    }
}

