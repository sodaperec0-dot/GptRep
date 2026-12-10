package ru.mesh.expressive.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import ru.mesh.expressive.ui.components.MeshButton
import ru.mesh.expressive.ui.components.reMeshMotionEnabled
import ru.mesh.expressive.ui.components.reMeshTween
import ru.mesh.expressive.ui.icons.ReMeshIcons

private fun coinOrigin(source: String): String = when (source) {
    "daily" -> "Награда дня"
    "subscription" -> "Бонус подписки"
    "promo" -> "Промокод"
    "market" -> "Покупка подарка"
    "gift_exchange" -> "Обмен подарка"
    "control" -> "Тестовое начисление"
    else -> "Начисление"
}

@Composable
internal fun TestWalletScreen(request: suspend (JSONObject) -> JSONObject, dismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var wallet by remember { mutableStateOf<JSONObject?>(null) }
    var error by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val color = MaterialTheme.colorScheme
    fun submit(action: String) {
        if (busy) return
        scope.launch {
            busy = true
            error = ""
            message = ""
            try {
                val result = request(JSONObject().put("action", action).put("code", code.trim().uppercase()))
                check(result.optBoolean("test")) { "Сервис не подтвердил тестовый режим" }
                wallet = result
                if (action != "wallet_get") {
                    message = if (result.optBoolean("credited")) "Монеты начислены" else "Начисление уже учтено"
                    if (action == "wallet_promo") code = ""
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "Кошелёк недоступен" }
            finally { busy = false }
        }
    }
    LaunchedEffect(Unit) { submit("wallet_get") }
    val balance = wallet?.optInt("balance") ?: 0
    val count by animateFloatAsState(balance.toFloat(), reMeshTween(320, reMeshMotionEnabled()), label = "coinBalance")
    Dialog(onDismissRequest = dismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = color.background) {
            Column(Modifier.safeDrawingPadding().imePadding().fillMaxSize()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = dismiss) { Icon(ReMeshIcons.ChevronLeft, "Назад") }
                    Text("Кошелёк ReCoins", style = MaterialTheme.typography.titleLarge)
                }
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(shape = MaterialTheme.shapes.extraLarge, color = color.primaryContainer) {
                        Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            Box(Modifier.size(76.dp), contentAlignment = Alignment.Center) {
                                Canvas(Modifier.fillMaxSize()) {
                                    drawCircle(Brush.linearGradient(listOf(Color(0xFFFFEAAA), Color(0xFFBE8133))))
                                    drawCircle(Color(0xFF815220), radius = size.minDimension * .40f, style = Stroke(1.dp.toPx()))
                                    drawCircle(Color(0xFFFFF3CD), radius = size.minDimension * .45f, style = Stroke(2.dp.toPx()))
                                }
                                Text("R", style = MaterialTheme.typography.displaySmall, color = Color(0xFF694417),
                                    fontWeight = FontWeight.ExtraBold)
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Тестовый баланс", style = MaterialTheme.typography.labelLarge)
                                Text(if (wallet == null) "—" else vipNumber(count.toInt()),
                                    style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"))
                                Text("ReCoins", style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (error.isNotBlank()) Text(error, color = color.error)
                    if (message.isNotBlank()) Text(message, color = color.primary)
                    if (wallet != null) {
                        val reward = wallet?.optJSONObject("daily")
                        if (reward == null) {
                            MeshButton(onClick = { submit("wallet_daily") }, enabled = !busy,
                                modifier = Modifier.fillMaxWidth()) { Text("Получить награду дня") }
                        } else {
                            DailyRewardCard(reward, busy, { submit("wallet_daily") }, { submit("wallet_get") })
                        }
                        TextButton(onClick = { submit("wallet_plan") }, enabled = !busy) { Text("Забрать бонус подписки") }
                        OutlinedTextField(code, { code = it.take(24) }, modifier = Modifier.fillMaxWidth(),
                            singleLine = true, label = { Text("Тестовый промокод") })
                        OutlinedButton(onClick = { submit("wallet_promo") }, enabled = !busy && code.isNotBlank()) {
                            Text("Применить")
                        }
                        Text("Происхождение", style = MaterialTheme.typography.titleLarge)
                        wallet?.optJSONObject("origins")?.let { origins ->
                            origins.keys().asSequence().sorted().forEach { key ->
                                Text("${coinOrigin(key)} · ${vipNumber(origins.optInt(key))} RC")
                            }
                        }
                        Text("Операции", style = MaterialTheme.typography.titleLarge)
                        val history = wallet?.optJSONArray("history")
                        if (history == null || history.length() == 0) {
                            Text("Начислений пока нет", color = color.onSurfaceVariant)
                        } else for (i in 0 until history.length()) {
                            val entry = history.getJSONObject(i)
                            Surface(shape = MaterialTheme.shapes.medium, color = color.surfaceContainerLow) {
                                Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(coinOrigin(entry.optString("source")))
                                    val amount = entry.optInt("amount")
                                    Text("${if (amount > 0) "+" else ""}${vipNumber(amount)} RC",
                                        color = if (amount > 0) color.primary else color.onSurface)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun DailyRewardCard(reward: JSONObject, busy: Boolean, claim: () -> Unit, refresh: () -> Unit) {
    val nextAt = reward.optLong("next_at")
    val claimed = reward.optBoolean("claimed")
    val amount = reward.optInt("amount")
    val streak = reward.optInt("streak")
    val tier = reward.optJSONObject("next_tier")
    val color = MaterialTheme.colorScheme
    var remaining by remember(nextAt) { mutableLongStateOf((nextAt - System.currentTimeMillis() / 1000).coerceAtLeast(0)) }
    LaunchedEffect(nextAt) {
        if (nextAt <= 0L) return@LaunchedEffect
        while (remaining > 0) {
            delay(1000)
            remaining = (nextAt - System.currentTimeMillis() / 1000).coerceAtLeast(0)
        }
        refresh()
    }
    Surface(shape = MaterialTheme.shapes.extraLarge, color = color.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Ежедневная награда", style = MaterialTheme.typography.titleLarge)
            Text("Серия · $streak дн.", color = color.primary, style = MaterialTheme.typography.titleMedium)
            if (tier != null) {
                val target = tier.optInt("days").coerceAtLeast(1)
                LinearProgressIndicator(progress = { (streak.toFloat() / target).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                Text("С $target-го дня · ${tier.optInt("amount")} RC", style = MaterialTheme.typography.bodySmall)
            } else Text("Максимальный уровень · $amount RC в день", style = MaterialTheme.typography.bodySmall)
            val dates = remember(reward) {
                val array = reward.optJSONArray("calendar")
                if (array == null) emptySet() else List(array.length()) { array.optString(it) }.toSet()
            }
            val today = remember(reward) { runCatching { java.time.LocalDate.parse(reward.optString("today")) }.getOrNull() }
            if (today != null) {
                Text("Последние 7 дней", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    (6L downTo 0L).forEach { offset ->
                        val day = today.minusDays(offset)
                        val done = day.toString() in dates
                        Surface(Modifier.weight(1f), shape = MaterialTheme.shapes.small,
                            color = if (done) color.primaryContainer else color.surfaceVariant) {
                            Column(Modifier.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.labelSmall)
                                if (done) Icon(ReMeshIcons.Check, "Получено", Modifier.size(14.dp))
                                else Spacer(Modifier.height(14.dp))
                            }
                        }
                    }
                }
            }
            if (claimed) Text("Следующая награда через %02d:%02d:%02d".format(remaining / 3600, remaining / 60 % 60, remaining % 60))
            else {
                MeshButton(claim, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Получить $amount RC") }
                if (streak > 0) Text("Забери награду до полуночи по Москве, чтобы сохранить серию.",
                    style = MaterialTheme.typography.bodySmall, color = color.onSurfaceVariant)
            }
        }
    }
}
