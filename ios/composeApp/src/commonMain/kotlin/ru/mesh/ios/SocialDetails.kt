package ru.mesh.ios

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.*

@Composable internal fun SocialDetails(snapshot: JsonObject, glass: Boolean, busy: Boolean, onAction:(String,JsonObject)->Unit) {
    val profile=snapshot.obj("profile")
    val links=snapshot.obj("friends")?.rows("links").orEmpty()
    var alias by remember(profile) { mutableStateOf(profile?.str("alias").orEmpty()) }
    var discoverable by remember(profile) { mutableStateOf(profile?.str("discoverable")=="true") }
    var publicProfile by remember(profile) { mutableStateOf(profile?.str("public_profile")=="true") }
    var target by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf<Pair<String,String>?>(null) }
    Panel("Профиль",glass) {
        if(profile==null) Text("Профиль не загружен") else {
            OutlinedTextField(alias,{alias=it},label={Text("Имя")},singleLine=true,modifier=Modifier.fillMaxWidth(),enabled=!busy)
            Row { Switch(discoverable,{discoverable=it},enabled=!busy); Text("Разрешить заявки",Modifier.padding(top=12.dp,start=8.dp)) }
            Row { Switch(publicProfile,{publicProfile=it},enabled=!busy); Text("Публичный профиль",Modifier.padding(top=12.dp,start=8.dp)) }
            Button(onClick={onAction("profile_save",buildJsonObject{put("alias",alias.trim());put("discoverable",discoverable);put("public_profile",publicProfile)})},enabled=!busy&&alias.trim().length in 2..30){Text("Сохранить профиль")}
        }
    }
    Panel("Друзья и заявки",glass) {
        OutlinedTextField(target,{target=it},label={Text("ID друга или никнейм")},singleLine=true,modifier=Modifier.fillMaxWidth(),enabled=!busy)
        val term=target.trim().removePrefix("@").lowercase()
        val validId=term.matches(Regex("[0-9a-f]{12}"))
        val validNick=term.matches(Regex("[a-z][a-z0-9_]{2,19}"))
        Button(onClick={onAction("request",buildJsonObject{put(if(validId)"id" else "nickname",term)});target=""},enabled=!busy&&(validId||validNick)){Text("Отправить заявку")}
        if(links.isEmpty()) Text("Нет друзей или заявок")
        links.forEach { friend ->
            val id=friend.str("id")
            val label=friend.str("alias").ifBlank{id}
            val status=friend.str("status")
            Text("$label · ${when(status){"friend"->"Друг";"incoming"->"Входящая заявка";"outgoing"->"Исходящая заявка";else->status}}")
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                if(status=="incoming") Button(onClick={onAction("accept",buildJsonObject{put("id",id)})},enabled=!busy){Text("Принять")}
                TextButton(onClick={confirmation=id to label},enabled=!busy){Text("Удалить")}
            }
        }
    }
    confirmation?.let{(id,label)-> AlertDialog(onDismissRequest={confirmation=null},title={Text("Удалить связь?")},text={Text(label)},confirmButton={TextButton(onClick={confirmation=null;onAction("remove",buildJsonObject{put("id",id)})}){Text("Удалить")}},dismissButton={TextButton(onClick={confirmation=null}){Text("Отмена")}}) }
    Panel("Подарки / NFT",glass) {
        val market=snapshot.obj("market")
        if(market==null) Text("Рынок недоступен") else {
            Text("Баланс: ${market.str("balance")} ReCoins")
            val items=market.rows("items")
            val catalog=market.rows("catalog").associateBy{it.str("sku")}
            if(items.isEmpty()) Text("Нет подарков")
            items.forEach { Text("${catalog[it.str("sku")]?.str("title").orEmpty().ifBlank{it.str("sku")}} · №${it.str("serial")}") }
            val incoming=market.rows("incoming")
            Text("Входящих: ${incoming.size}")
            incoming.forEach{Text("${catalog[it.str("sku")]?.str("title").orEmpty().ifBlank{it.str("sku")}} · №${it.str("serial")}")}
            Text("Каталог",style=MaterialTheme.typography.titleMedium)
            catalog.values.forEach { Text("${it.str("title")} · ${it.str("price")} RC") }
            Text("Покупка, отправка и принятие подарков пока доступны только в Android.")
        }
    }
}
