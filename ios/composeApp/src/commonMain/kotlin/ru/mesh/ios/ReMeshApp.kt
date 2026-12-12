package ru.mesh.ios

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.ktor.client.HttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import ru.mesh.expressive.shared.ReMeshCredential
import ru.mesh.expressive.shared.AuroraGlass
import ru.mesh.expressive.shared.AuroraFluid
import ru.mesh.expressive.shared.ui.AuroraSky
import androidx.compose.foundation.BorderStroke
import ru.mesh.expressive.ui.theme.normalizeHex

@Composable
internal fun ReMeshApp(
    store: CredentialStore,
    nativeTab: Int? = null,
    resetNativeTab: () -> Unit = {},
    onNavigationChanged: ((Boolean, Boolean, Boolean, Boolean) -> Unit)? = null,
    client: () -> HttpClient
) {
    val http = remember { client() }
    DisposableEffect(http) { onDispose { http.close() } }
    val api = remember(http) { ReMeshApi(http) }
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf(store.read()?.takeIf(ReMeshCredential::isValid)) }
    var member by remember { mutableStateOf<JsonObject?>(null) }
    var social by remember { mutableStateOf<JsonObject?>(null) }
    var wallet by remember { mutableStateOf<JsonObject?>(null) }
    var history by remember { mutableStateOf<List<Pair<String,String>>>(emptyList()) }
    var code by remember { mutableStateOf("") }
    var promo by remember { mutableStateOf("") }
    var question by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(0) }
    val initialAppearance = remember { store.readAppearance().orEmpty().split("|") }
    var palette by remember { mutableStateOf(normalizeHex(initialAppearance.getOrNull(0).orEmpty()) ?: "C4AEFF") }
    var applied by remember { mutableStateOf(palette.toInt(16)) }
    var dark by remember { mutableStateOf(initialAppearance.getOrNull(1) != "false") }
    var glass by remember { mutableStateOf(initialAppearance.getOrNull(2) != "false") }
    var wallpaper by remember { mutableStateOf(AuroraFluid.preset(initialAppearance.getOrNull(3).orEmpty())) }
    LaunchedEffect(applied,dark,glass,wallpaper) { store.writeAppearance("${applied.toString(16).padStart(6, '0')}|$dark|$glass|$wallpaper") }
    var model by remember { mutableStateOf("deepseek-v4-pro") }
    var pending by remember { mutableStateOf<Pair<String,JsonObject>?>(null) }
    var admin by remember { mutableStateOf<JsonObject?>(null) }
    var confirmCreate by remember { mutableStateOf(false) }
    var confirmSend by remember { mutableStateOf(false) }
    var showRecovery by remember { mutableStateOf(false) }
    fun runRequest(block: suspend () -> Unit) {
        if (busy) return
        busy = true; message = ""
        scope.launch {
            try { block() } catch (e: CancellationException) { throw e }
            catch (e: IllegalStateException) { message = e.message ?: "Запрос не выполнен" }
            catch (e: Exception) { message = "Не удалось выполнить запрос. Проверьте сеть и состояние сервиса." }
            finally { busy = false }
        }
    }
    fun connect(value: String, account: JsonObject) {
        check(store.write(value)) { "Не удалось сохранить аккаунт в Keychain" }
        token = value; member = JsonObject(account.filterKeys { it != "credential" }); code = ""; social = null; wallet = null; admin = null; history = emptyList(); question = ""; promo = ""; tab = 0; resetNativeTab()
    }
    LaunchedEffect(Unit) { token?.let { t -> runRequest { member = api.me(t) } } }
    val connected = token != null && member != null
    LaunchedEffect(connected, nativeTab, busy, glass, dark) {
        onNavigationChanged?.invoke(connected, busy, glass, dark)
    }
    LaunchedEffect(nativeTab) {
        if (nativeTab != null && tab != nativeTab) {
            tab = nativeTab
            message = ""
        }
    }
    val accent = Color(0xFF000000 or applied.toLong())
    val bg = if (dark) Color(AuroraGlass.base) else Color(0xFFECE7FA)
    val onAccent = if(AuroraGlass.useDarkText(accent.luminance())) Color.Black else Color.White
    val scheme = if (dark) darkColorScheme(primary=accent,background=bg,surface=Color(AuroraGlass.darkSurface),onPrimary=onAccent)
        else lightColorScheme(primary=accent,background=bg,surface=Color.White,onPrimary=onAccent)
    MaterialTheme(colorScheme=scheme) {
        Box(Modifier.fillMaxSize().background(if (glass && wallpaper.isEmpty()) Brush.verticalGradient(listOf(bg, Color(AuroraGlass.purple), Color(AuroraGlass.teal), bg)) else Brush.verticalGradient(listOf(bg,bg)))) {
            if (wallpaper.isNotEmpty()) {
                AuroraSky(wallpaper, animated=false, modifier=Modifier.matchParentSize())
                // Ensure the selected light/dark palette remains readable over the artwork.
                Box(Modifier.matchParentSize().background(if(dark) Color.Black.copy(alpha=.32f) else Color.White.copy(alpha=.72f)))
            }
            CompositionLocalProvider(LocalContentColor provides scheme.onBackground) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal=18.dp)) {
                Row(Modifier.fillMaxWidth().padding(vertical=12.dp),horizontalArrangement=Arrangement.SpaceBetween) {
                    Text("ReMesh",style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold)
                    Text("AURORA / iOS",color=scheme.primary,style=MaterialTheme.typography.labelMedium)
                }
                if (busy) Surface(Modifier.fillMaxWidth().padding(bottom=6.dp),shape=RoundedCornerShape(24.dp),color=scheme.inverseSurface,contentColor=scheme.inverseOnSurface) {
                    Row(Modifier.padding(12.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(Modifier.size(20.dp),strokeWidth=2.dp,color=scheme.inverseOnSurface)
                        Text("Aurora · выполняется запрос",style=MaterialTheme.typography.labelLarge)
                    }
                }
                if (message.isNotBlank()) Text(message,Modifier.padding(vertical=8.dp),color=scheme.onBackground)
                val t = token
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    if (t == null || member == null) {
                        Panel("ReMesh ID",glass) {
                            Text("Восстановите существующий аккаунт кодом из Android. Это отдельный вход ReMesh, не авторизация МЭШ.")
                            OutlinedTextField(code,{code=it},label={Text("Код восстановления")},singleLine=true,visualTransformation=PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth(),enabled=!busy)
                            Button(onClick={val v=ReMeshCredential.parse(code); if(v==null) message="Неверный формат кода" else runRequest { pending = v to api.me(v); code = "" }},enabled=!busy && code.isNotBlank()) { Text("Восстановить") }
                            if(t!=null) OutlinedButton(onClick={runRequest{member=api.me(t)}},enabled=!busy) { Text("Повторить вход") }
                            if(t==null) TextButton(onClick={confirmCreate=true},enabled=!busy) { Text("Создать новый ReMesh ID") }
                            if(t!=null) TextButton(onClick={if(store.clear()){token=null; member=null; code=""}else message="Ошибка Keychain"},enabled=!busy) { Text("Удалить локальную сессию") }
                        }
                        if(confirmCreate) AlertDialog(onDismissRequest={confirmCreate=false},title={Text("Новый аккаунт?")},text={Text("Если у вас уже есть ReMesh ID, восстановите его. Новый ID не содержит прежних друзей, подарков или подписки.")},confirmButton={TextButton(onClick={confirmCreate=false;runRequest{val created=api.register(); connect(created.str("credential"),created)}}){Text("Создать")}},dismissButton={TextButton(onClick={confirmCreate=false}){Text("Отмена")}})
                        pending?.let { (value, account) -> AlertDialog(onDismissRequest={pending=null},title={Text("Подключить этот аккаунт?")},text={Text("ID: ${account.str("id")}\nРоль: ${account.str("role")}")},confirmButton={TextButton(onClick={pending=null;runRequest{connect(value,account)}}){Text("Подключить")}},dismissButton={TextButton(onClick={pending=null}){Text("Отмена")}}) }
                    } else {
                        when(tab) {
                            0 -> {
                                Panel("Ваш аккаунт",glass) {
                                    Text("ID: ${member?.str("id")}",style=MaterialTheme.typography.titleLarge)
                                    Text("Роль: ${member?.memberModel()?.displayRole}")
                                    Text("Подписка: ${member?.memberModel()?.displayPlan}")
                                    if(member?.str("banned")=="true") Text("Аккаунт заблокирован сервером")
                                    Text("Остаток дневного лимита: ${member?.str("daily_remaining").orEmpty().ifBlank { "—" }}")
                                    OutlinedButton(onClick={runRequest{member=api.me(t)}},enabled=!busy){Text("Обновить")}
                                }
                                if(member?.memberModel()?.canAdminister == true) Panel("Администрирование",glass) { OutlinedButton(onClick={runRequest{admin=api.adminOverview(t)}},enabled=!busy){Text("Загрузить сводку")}; admin?.let{Text("Аккаунтов: ${it.str("accounts")} · подписок: ${it.str("subscriptions")} · обращений: ${it.str("pending")}")} }
                                Panel("Дневник МЭШ",glass){Text("Авторизация МЭШ, расписание, оценки и задания пока не перенесены. Данные не имитируются.")}
                            }
                            1 -> {
                                Button(onClick={runRequest{social=api.social(t,"overview")}},enabled=!busy){Text("Загрузить Social")}
                                social?.let { s ->
                                    SocialDetails(s,glass,busy, onAction={ action, data -> runRequest { api.socialJson(t,action,data); social=api.social(t,"overview"); message="Запрос обработан сервером" } })
                                }
                            }
                            2 -> {
                                Panel("ReCoins",glass){Text(wallet?.str("balance")?.let{"$it ReCoins"}?:"Баланс не загружен",style=MaterialTheme.typography.headlineSmall)
                                    fun walletAction(action:String, extra:Map<String,String> = emptyMap())=runRequest{val w=api.social(t,action,extra);check(w.str("test")=="true"){"Сервер не подтвердил тестовую экономику"};wallet=w;if(action!="wallet_get")message=if(w.str("credited")=="true")"Начислено" else "Начисление уже учтено"; if(action=="wallet_promo")promo=""}
                                    OutlinedButton(onClick={walletAction("wallet_get")},enabled=!busy){Text("Загрузить баланс")}
                                    wallet?.let { w -> Text("Тестовая экономика сервера");w.obj("daily")?.let{Text("Серия: ${it.str("streak")} · награда ${it.str("amount")}")};Button(onClick={walletAction("wallet_daily")},enabled=!busy && w.obj("daily")?.str("claimed")!="true"){Text("Получить награду дня")};OutlinedButton(onClick={walletAction("wallet_plan")},enabled=!busy){Text("Бонус подписки")};OutlinedTextField(promo,{promo=it},label={Text("Промокод")},singleLine=true,enabled=!busy);Button(onClick={walletAction("wallet_promo",mapOf("code" to promo.trim().uppercase()))},enabled=!busy&&promo.isNotBlank()){Text("Активировать")};w.rows("history").forEach{Text("${it.str("source")}: ${it.str("amount")}")} }
                                }
                            }
                            3 -> {
                                Panel("ReMesh AI",glass){Text("Использует текущую подписку и серверные лимиты. Дневник не передаётся. История пока только в памяти.");Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){FilterChip(selected=model=="deepseek-v4-pro",onClick={model="deepseek-v4-pro"},label={Text("Pro")},enabled=!busy);FilterChip(selected=model=="deepseek-flash",onClick={model="deepseek-flash"},label={Text("Flash")},enabled=!busy)};history.forEach{(q,a)->Text(q,fontWeight=FontWeight.Bold);Text(a)};OutlinedTextField(question,{question=it},label={Text("Сообщение")},modifier=Modifier.fillMaxWidth(),enabled=!busy);Button(onClick={confirmSend=true},enabled=!busy&&question.isNotBlank()){Text("Отправить")}}
                                if(confirmSend)AlertDialog(onDismissRequest={confirmSend=false},title={Text("Отправить в ReMesh AI?")},text={Text("Сообщение и последние сообщения текущего диалога будут переданы серверу. Запрос расходует лимит.")},confirmButton={TextButton(onClick={confirmSend=false;val q=question.trim();runRequest{val answer=api.ask(t,q,history,model).str("answer");check(answer.isNotBlank()){ "Ответ не получен" };history=history+ (q to answer);question="";member=api.me(t)}}){Text("Отправить")}},dismissButton={TextButton(onClick={confirmSend=false}){Text("Отмена")}})
                            }
                            4 -> {
                                Panel("Aurora · оформление",glass){Text("Локальные настройки сохраняются на iPhone");OutlinedTextField(palette,{palette=it},label={Text("HEX акцент")},singleLine=true);Button(onClick={normalizeHex(palette)?.toInt(16)?.let{applied=it}?:run{message="Введите 6 HEX-символов"}}){Text("Применить")};Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){Switch(dark,{dark=it});Text("Тёмная тема",Modifier.padding(top=12.dp))};Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){Switch(glass,{glass=it});Text("Прозрачные карточки",Modifier.padding(top=12.dp))};Text("Коллекция Aurora · статичные фоны")
                                    listOf(listOf("space" to "Space","flow" to "Flow"),listOf("waves" to "Waves","ambient" to "Ambient")).forEach { pair -> Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) { pair.forEach { (id,label) -> FilterChip(selected=wallpaper==id,onClick={wallpaper=id},label={Text(label)},modifier=Modifier.weight(1f)) } } }
                                    TextButton({wallpaper=""}) { Text("Сбросить фон") }
                                    Text("Карточки используют материал Aurora. На iOS 26 навигация использует системное стекло.")}
                                Panel("Аккаунт",glass){Text("Выход удаляет только локальный токен, не серверный аккаунт. Сохраните код восстановления в безопасном месте.");OutlinedButton(onClick={showRecovery=true},enabled=!busy){Text("Показать код восстановления")};OutlinedButton(onClick={if(store.clear()){token=null;member=null;social=null;wallet=null;admin=null;history=emptyList();question="";promo="";message="";tab=0;resetNativeTab()}else message="Не удалось очистить Keychain"},enabled=!busy){Text("Выйти")}}
                                if(showRecovery) AlertDialog(onDismissRequest={showRecovery=false},title={Text("Секретный код восстановления")},text={Column(verticalArrangement=Arrangement.spacedBy(10.dp)){Text("Не отправляйте этот код другим людям: он даёт доступ к вашему аккаунту.");Text(t)}},confirmButton={TextButton(onClick={showRecovery=false}){Text("Скрыть")}})
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
                if(connected && nativeTab == null) NavigationBar(modifier = Modifier.padding(bottom=6.dp).clip(RoundedCornerShape(30.dp)),containerColor=scheme.background.copy(alpha=if(glass).85f else 1f)) {
                    listOf("Главная","Social","Монеты","AI","Стиль").forEachIndexed{i,label->NavigationBarItem(selected=tab==i,onClick={if(!busy){tab=i;message=""}},icon={Text(listOf("⌂","◎","R","✦","◈")[i],style=MaterialTheme.typography.titleLarge)},label={Text(label)},alwaysShowLabel=true)}
                }
            }
            }
        }
    }
}
@Composable internal fun Panel(title:String,glass:Boolean,content:@Composable ColumnScope.()->Unit) {
    Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(AuroraGlass.radius.dp),color=MaterialTheme.colorScheme.surface.copy(alpha=if(glass) AuroraGlass.defaultOpacity else 1f),border=if(glass) BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha=.25f)) else null) {
        Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) { Text(title,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold);content() }
    }
}
