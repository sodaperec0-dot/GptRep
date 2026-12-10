package ru.mesh.expressive.ui.screens

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import ru.mesh.expressive.data.local.SessionManager
import ru.mesh.expressive.data.remote.VipAccounts
import ru.mesh.expressive.data.remote.VipMember
import ru.mesh.expressive.ui.components.MeshButton
import ru.mesh.expressive.ui.components.MeshTextButton
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

import ru.mesh.expressive.ui.icons.ReMeshIcons
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlinx.coroutines.Job
import ru.mesh.expressive.ui.components.reMeshEntrance

private val vipClient = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
    .retryOnConnectionFailure(false).callTimeout(70, TimeUnit.SECONDS).build()
private val vipJson = "application/json".toMediaType()
private fun inviteUrl(text: String): HttpUrl? = text.trim().toHttpUrlOrNull()?.takeIf {
    it.isHttps && it.encodedPath == "/" && it.query == null && it.username.isEmpty() && it.password.isEmpty() &&
        it.fragment.orEmpty().matches(Regex("[A-Za-z0-9_-]{43}"))
}
private data class VipQuota(val plan: String, val model: String, val daily: Int, val dailyLimit: Int, val period: Int?, val periodLimit: Int?, val expires: Long, val unit: String, val models: List<String>, val agentVersion: Int,
    val apiVersion: Int, val resetAt: Long, val bonus: Int, val baseDaily: Int) {
    val label: String get() = when (plan) { "pro" -> "Pro"; "ultra" -> "Ultra"; else -> "Бета" }
    val available: Boolean get() = daily > 0 && (period == null || period > 0)
    val unitLabel: String get() = if (unit == "remesh_tokens") "токенов ReMesh" else "сообщений"
    companion object {
        fun read(j: JSONObject): VipQuota = VipQuota(j.getString("plan"),j.getString("model"),j.getInt("daily_remaining"),j.getInt("daily_limit"),
            if (j.isNull("period_remaining")) null else j.getInt("period_remaining"), if (j.isNull("period_limit")) null else j.getInt("period_limit"), j.getLong("expires"), j.optString("unit", "messages"),
            j.optJSONArray("models")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: listOf(j.getString("model")),j.optInt("agent_version",0), j.optInt("api_version",1), j.optLong("reset_at",0), j.optInt("bonus_tokens",0), j.optInt("base_daily_limit",j.getInt("daily_limit")))
    }
}
private data class VipReply(val code: Int, val data: JSONObject)
private suspend fun vipRequest(origin: HttpUrl, body: JSONObject? = null): VipReply = kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
    val req = Request.Builder().url(origin.newBuilder().fragment(null).addPathSegments("v1/assist").build())
        .header("Authorization", "Bearer ${origin.fragment}")
    if (body != null) req.post(body.toString().toRequestBody(vipJson)) else req.get()
    val call = vipClient.newCall(req.build())
    continuation.invokeOnCancellation { call.cancel() }
    call.enqueue(object : okhttp3.Callback {
        override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {
            continuation.resumeWith(Result.failure(e))
        }
        override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
            val result = runCatching {
                response.use { VipReply(it.code, JSONObject(it.body?.string().orEmpty())) }
            }
            continuation.resumeWith(result)
        }
    })
}

private fun vipError(code: Int): String = when(code) {
    403 -> "Приглашение недействительно или истекло."
    429 -> "Недостаточно лимита для запроса. Попробуй Flash, сократи контекст или дождись обновления дневного лимита в 00:00 UTC."
    400,413 -> "Вопрос или контекст слишком длинный. Сократи вопрос."
    404 -> "Сервер ещё не обновлён до новой версии помощника."
    else -> "Сервис временно недоступен (HTTP $code). После запроса к модели лимит может быть списан."
}

/** No plaintext fallback for conversation contents. Separate history for each diary profile. */
private class VipHistoryStore(context: Context, private val key: String) {
    private val app = context.applicationContext
    private val prefs: SharedPreferences = EncryptedSharedPreferences.create(app,"remesh_vip_chats",
        MasterKey.Builder(app).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
    private val gson = Gson()
    fun load(): List<VipChat> {
        val raw = prefs.getString(key,null) ?: return emptyList()
        return gson.fromJson<List<VipChat>>(raw,object: TypeToken<List<VipChat>>(){}.type).orEmpty().take(VIP_MAX_CHATS)
    }
    fun save(chats: List<VipChat>) { prefs.edit().putString(key,gson.toJson(chats)).apply() }
    fun loadModel(): String = prefs.getString("${key}_model", VIP_PRO) ?: VIP_PRO
    fun saveModel(model: String) { prefs.edit().putString("${key}_model", model).apply() }
    fun prompt(): String = prefs.getString("${key}_prompt", "").orEmpty()
    fun savePrompt(value: String) { check(prefs.edit().putString("${key}_prompt",value).commit()) }
    fun permission(origin: String, name: String): Boolean = prefs.getBoolean("${key}_${origin}_$name",false)
    fun savePermission(origin: String, name: String, value: Boolean) { check(prefs.edit().putBoolean("${key}_${origin}_$name",value).commit()) }
}

@Composable
internal fun VipAssistant(session: SessionManager, initial: String, viewModel: MeshMainViewModel? = null, dismiss: () -> Unit) {
    val profileScope = session.vipHistoryScope
    key(profileScope) { VipAssistantContent(session, profileScope, initial, viewModel, dismiss) }
}

@Composable
private fun VipAssistantContent(session: SessionManager, profileScope: String?, initial: String, viewModel: MeshMainViewModel?, dismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val stored = remember(profileScope) { runCatching { profileScope?.let { VipHistoryStore(context,it) } ?: error("profile unavailable") } }
    val store = stored.getOrNull()
    val loaded = remember(store) { runCatching { store?.load().orEmpty() } }
    var storageWarning by remember { mutableStateOf(store == null || loaded.isFailure) }
    var chats by remember { mutableStateOf(loaded.getOrDefault(emptyList())) }
    var active by remember { mutableStateOf(if(initial.isBlank()) chats.firstOrNull()?.id ?: UUID.randomUUID().toString() else UUID.randomUUID().toString()) }
    var editIndex by remember { mutableStateOf<Int?>(null) }
    var draft by remember { mutableStateOf(initial.take(1500)) }
    var invite by remember { mutableStateOf(session.vipInvite) }
    var connected by remember { mutableStateOf(inviteUrl(session.vipInvite)) }
    var quota by remember { mutableStateOf<VipQuota?>(null) }
    var account by remember { mutableStateOf<VipMember?>(null) }
    var customPrompt by remember(store) { mutableStateOf(runCatching { store?.prompt().orEmpty() }.getOrDefault("")) }
    var permissionDialog by remember { mutableStateOf(false) }
    val permissionKey = remember(connected) {
        connected?.takeIf { it.host == "diktan.ru" && it.port == 443 }?.fragment?.let { token ->
            java.security.MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 255) }
        }.orEmpty()
    }
    var autoRead by remember(store,permissionKey) { mutableStateOf(permissionKey.isNotBlank() && runCatching { store?.permission(permissionKey,"read") == true }.getOrDefault(false)) }
    var autoWrite by remember(store,permissionKey) { mutableStateOf(permissionKey.isNotBlank() && runCatching { store?.permission(permissionKey,"write") == true }.getOrDefault(false)) }
    var useDiary by remember { mutableStateOf(true) }
    var selectedModel by remember { mutableStateOf(runCatching { store?.loadModel() }.getOrNull() ?: VIP_PRO) }
    fun acceptQuota(next: VipQuota) {
        quota = next
        if (selectedModel !in next.models) selectedModel = next.model
    }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var generation by remember { mutableStateOf<Job?>(null) }
    var renameId by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }
    var modelMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    var pendingDiary by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<String?>(null) }
    var diaryKind by remember { mutableStateOf<VipDiaryKind?>(null) }
    var diaryMenu by remember { mutableStateOf(false) }
    var previewSnapshot by remember { mutableStateOf<VipDiarySnapshot?>(null) }
    var pendingAction by remember { mutableStateOf<Pair<String,List<VipDiaryAction>>?>(null) }
    val agentAvailable = viewModel != null && profileScope != null && quota?.agentVersion == 1 && connected?.host == "diktan.ru" && connected?.port == 443
    var settingsOpen by remember { mutableStateOf(connected == null) }
    var search by remember { mutableStateOf("") }
    var deleteId by remember { mutableStateOf<String?>(null) }
    var speaker by remember { mutableStateOf<TextToSpeech?>(null) }
    var ready by remember { mutableStateOf(false) }
    val messages = chats.firstOrNull { it.id == active }?.messages.orEmpty()
    val listState = rememberLazyListState()
    val colors = MaterialTheme.colorScheme
    fun save(next: List<VipChat>) {
        chats = next
        if (store != null && loaded.isSuccess) runCatching { store.save(next) }.onFailure { storageWarning = true }
    }
    fun refresh(origin: HttpUrl) {
        busy = true; error = ""
        account = null
        scope.launch {
            try {
                val r = vipRequest(origin)
                if (origin.host == "diktan.ru" && origin.port == 443) {
                    try { account = VipAccounts.me(origin.toString()) } catch (e: CancellationException) { throw e } catch (_: Exception) { account = null }
                }
                if (r.code == 200) {
                    acceptQuota(VipQuota.read(r.data)); connected = origin; session.vipInvite = origin.toString(); settingsOpen = false
                } else if(r.code==403 && account!=null) {
                    quota=null; connected=origin; session.vipInvite=origin.toString(); settingsOpen=true
                    error="Аккаунт подключён. Для чата нужна действующая подписка."
                } else { quota = null; error = vipError(r.code) }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { quota = null; error = "Не удалось проверить подписку. Проверь подключение." }
            finally { busy = false }
        }
    }
    LaunchedEffect(Unit) { connected?.let { refresh(it) } }
    // Refresh when the drawer opens, not by guessing a balance from the client clock.
    LaunchedEffect(drawer.isOpen) {
        if (drawer.isOpen && !busy) {
            val origin = connected
            if (origin != null) try {
                val r = vipRequest(origin)
                if(!busy && connected == origin) {
                    if(r.code==200) acceptQuota(VipQuota.read(r.data))
                    else if(r.code==403) { quota=null; error=vipError(r.code) }
                }
            } catch(e: CancellationException) { throw e } catch(_: Exception) { }
        }
    }
    LaunchedEffect(quota?.resetAt,connected) {
        val reset=quota?.resetAt ?: 0L
        val origin=connected
        if(reset>0L && origin!=null) {
            kotlinx.coroutines.delay((reset*1000-System.currentTimeMillis()).coerceAtLeast(0L)+1000L)
            while(busy) kotlinx.coroutines.delay(500L)
            try {
                val r=vipRequest(origin)
                if(!busy && connected==origin) {
                    if(r.code==200) acceptQuota(VipQuota.read(r.data))
                    else if(r.code==403) { quota=null;error=vipError(r.code) }
                }
            } catch(e: CancellationException) { throw e } catch(_: Exception) { }
        }
    }
    LaunchedEffect(active, messages.size, pending) {
        if (messages.isNotEmpty() || pending != null) listState.animateScrollToItem(
            (messages.size + if (pending != null) 1 else -1).coerceAtLeast(0))
    }
    DisposableEffect(context) {
        val tts = TextToSpeech(context.applicationContext) { status -> ready = status == TextToSpeech.SUCCESS }
        speaker = tts
        onDispose { tts.stop(); tts.shutdown() }
    }
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { draft = it.take(3000) }
    }
    fun speak(text: String) {
        val tts = speaker ?: return
        if (tts.isSpeaking) tts.stop() else if (tts.setLanguage(Locale.forLanguageTag("ru-RU")) >= 0) {
            tts.stop(); text.chunked(TextToSpeech.getMaxSpeechInputLength()).forEachIndexed { index, part -> tts.speak(part,TextToSpeech.QUEUE_ADD,null,"vip-$index") }
        } else error = "Русский голос недоступен на устройстве."
    }
    fun send(snapshot: VipDiarySnapshot? = null, previous: List<VipMessage> = messages, replacement: String? = null) {
        val origin = connected ?: return
        if (busy || pendingAction != null || quota?.available != true || (replacement ?: draft).isBlank() || (replacement ?: draft).trim().vipBytes() > VIP_QUESTION_BYTES) return
        if (snapshot != null && (!agentAvailable || session.vipHistoryScope != snapshot.profile)) {
            error = "Профиль или доступ изменился. Запроси данные заново."; return
        }
        val question = (replacement ?: draft).trim(); val id = active
        val history = JSONArray()
        vipContext(previous,question,allowDiary=snapshot!=null).forEach { history.put(JSONObject().put("role",it.role).put("content",it.content)) }
        val body = JSONObject().put("question",question).put("history",history)
        if (quota?.unit == "remesh_tokens") body.put("model", selectedModel)
        if (snapshot != null) {
            body.put("diary",snapshot.json())
            if(snapshot.kind==VipDiaryKind.OVERVIEW && quota?.apiVersion==2) body.put("auto_diary",true)
        }
        if (quota?.apiVersion == 2 && origin.host == "diktan.ru" && origin.port == 443 && customPrompt.isNotBlank()) body.put("custom_prompt",customPrompt)
        diaryKind = null; previewSnapshot = null
        pending = question; pendingDiary = snapshot != null; draft = ""; editIndex = null; error = ""; busy = true
        generation = scope.launch {
            try {
                val r = vipRequest(origin,body)
                val nextQuota = r.data.optJSONObject("quota") ?: if(r.code==429) r.data else null
                nextQuota?.let { acceptQuota(VipQuota.read(it)) }
                if (r.code == 200) {
                    val answer = r.data.getString("answer")
                    check(answer.isNotBlank())
                    if(session.vipHistoryScope!=profileScope) {
                        error="Профиль изменился. Ответ не сохранён.";return@launch
                    }
                    val rawBatch = r.data.optJSONArray("actions")
                    val rawSingle = r.data.optJSONObject("action")
                    val proposed = rawBatch != null || rawSingle != null
                    val raws = if (rawBatch != null && rawBatch.length() in 1..4 && rawSingle == null)
                        (0 until rawBatch.length()).map { rawBatch.optJSONObject(it) }
                        else if(rawBatch == null && rawSingle != null) listOf(rawSingle) else emptyList()
                    val actions = if(snapshot == null) emptyList() else raws.mapNotNull { raw -> raw?.let { vipDiaryAction(it,snapshot) } }
                    val valid = proposed && raws.isNotEmpty() && actions.size == raws.size && actions.map { it.target.target.key }.distinct().size == actions.size
                    val read = r.data.optJSONArray("read_categories")?.let { a -> (0 until a.length()).mapNotNull { i -> VipDiaryKind.entries.firstOrNull { it.wire==a.optString(i) }?.label }.distinct() }.orEmpty()
                    val recorded = when {
                        valid -> "Предложены действия (ещё не выполнены):\n" + actions.joinToString("\n\n") { it.preview }
                        proposed -> "Действия отклонены: не удалось проверить цели или параметры."
                        else -> answer
                    }
                    save(vipAppend(chats.map { if(it.id==id) it.copy(messages=previous) else it },id,question,(if(read.isNotEmpty()) "Данные дневника: ${read.joinToString(", ")}\n\n" else "")+recorded,System.currentTimeMillis(),diary=snapshot!=null))
                    if(valid) {
                        val vm = viewModel
                        if (autoRead && autoWrite && replacement==null && permissionKey.isNotBlank() && vm != null && actions.size == 1 && vipCanAutoExecute(vm,question,actions.single())) {
                            val result = runCatching { vipExecuteDiaryAction(context,vm,actions.single()) }.getOrElse { "Не удалось подтвердить изменение. Проверь дневник." }
                            if(session.vipHistoryScope==profileScope) save(vipRecordAction(chats,id,result))
                        } else pendingAction=id to actions
                    }
                } else { draft = question; error = vipError(r.code); if(nextQuota==null) quota = null }
            } catch (e: CancellationException) { draft=question; throw e }
            catch (_: Exception) { draft=question; quota=null; error="Связь прервалась. Проверь остаток перед повторной отправкой." }
            finally { busy=false; pending=null }
        }
    }
    fun requestSend() {
        val kind = diaryKind ?: if(autoRead && useDiary && agentAvailable && quota?.apiVersion == 2) VipDiaryKind.OVERVIEW else null
        if(kind==null) { send(previous=editIndex?.let {messages.take(it)} ?: messages);return }
        if (kind==VipDiaryKind.OVERVIEW && autoRead) {
            val snap = viewModel?.let { vipDiarySnapshot(it,kind) }
            if(snap==null) { error="Не удалось получить данные текущего профиля."; return }
            send(snap,previous=editIndex?.let {messages.take(it)} ?: messages);return
        }
        val vm=viewModel
        if(!agentAvailable || vm==null) { error="Режим дневника недоступен. Обнови сервер и проверь приглашение.";return }
        previewSnapshot=vipDiarySnapshot(vm,kind)
        if(previewSnapshot==null) error="Не удалось получить данные текущего профиля."
    }
    fun finishAction(confirmed: Boolean) {
        val (id,actions)=pendingAction ?: return
        pendingAction=null
        val result=if(!confirmed) "Действия отменены пользователем." else if(viewModel==null) "Дневник недоступен." else
            actions.joinToString("\n\n") { action -> action.preview + "\n" + runCatching { vipExecuteDiaryAction(context,viewModel,action) }.getOrElse { "Не удалось подтвердить выполнение. Проверь дневник вручную." } }
        if(session.vipHistoryScope==profileScope) save(vipRecordAction(chats,id,result))
    }
    fun newChat() {
        settingsOpen = false
        active = UUID.randomUUID().toString()
        draft = ""
        editIndex = null
        diaryKind = null
        scope.launch { drawer.close() }
    }
    Dialog(onDismissRequest = { generation?.cancel(); dismiss() },
        properties = DialogProperties(usePlatformDefaultWidth=false, dismissOnClickOutside=false, decorFitsSystemWindows=false)) {
        ModalNavigationDrawer(drawerState=drawer, gesturesEnabled=!busy, drawerContent={
            ModalDrawerSheet {
                Column(Modifier.fillMaxHeight().widthIn(max=320.dp).padding(16.dp), verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text("ReMesh AI",style=MaterialTheme.typography.headlineSmall)
                    quota?.let { VipDailyCard(it, compact=true) }
                    MeshButton(onClick={newChat()},enabled=!busy,modifier=Modifier.fillMaxWidth()) { Text("+ Новый чат") }
                    OutlinedTextField(search,{search=it},singleLine=true,label={Text("Поиск переписок")},modifier=Modifier.fillMaxWidth())
                    LazyColumn(Modifier.weight(1f)) {
                        items(chats.filter { it.title.contains(search,true) || it.messages.any { m -> m.content.contains(search,true) } },key={it.id}) { chat ->
                            Surface(onClick={if(!busy){active=chat.id;draft="";editIndex=null;scope.launch{drawer.close()}}},color=if(chat.id==active) colors.secondaryContainer else colors.surface,shape=MaterialTheme.shapes.medium) {
                                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                    Text(chat.title,maxLines=2,overflow=TextOverflow.Ellipsis)
                                    Row {
                                        TextButton(colors=ButtonDefaults.textButtonColors(contentColor=LocalContentColor.current),enabled=!busy,onClick={renameId=chat.id;renameText=chat.title}){Text("Название")}
                                        TextButton(colors=ButtonDefaults.textButtonColors(contentColor=LocalContentColor.current),enabled=!busy,onClick={deleteId=chat.id}){Text("Удалить")}
                                    }
                                }
                            }
                        }
                        if(chats.isEmpty()) item { Text("Переписки сохраняются на этом устройстве.",Modifier.padding(12.dp)) }
                    }
                    HorizontalDivider()
                    Surface(onClick={settingsOpen=true;scope.launch{drawer.close()}},shape=MaterialTheme.shapes.large,color=colors.surfaceContainerLow,modifier=Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                            Surface(shape=RoundedCornerShape(50),color=colors.primaryContainer,modifier=Modifier.size(40.dp)) { Box(contentAlignment=Alignment.Center) { Text("R",fontWeight=FontWeight.Bold) } }
                            Column(Modifier.weight(1f)) {
                                Text("Аккаунт ReMesh",style=MaterialTheme.typography.titleSmall)
                                Text(account?.let { "${it.displayRole} · ${it.displayPlan}" } ?: (quota?.label ?: "Настройки"),style=MaterialTheme.typography.labelSmall,color=colors.onSurfaceVariant)
                            }
                            Text("›",style=MaterialTheme.typography.titleLarge)
                        }
                    }
                }
            }
        }) {
            Surface(Modifier.fillMaxSize(),color=colors.background) {
                Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically) {
                        IconButton(enabled=!busy,onClick={scope.launch{drawer.open()}}){Icon(ReMeshIcons.Menu,"История диалогов")}
                        Box(Modifier.weight(1f)) {
                            TextButton(enabled=!busy,onClick={modelMenu=true}) {
                                Column(horizontalAlignment=Alignment.Start) {
                                    Text("ReMesh AI",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                                    Text(vipModelLabel(selectedModel)+" ▾",style=MaterialTheme.typography.labelSmall)
                                }
                            }
                            DropdownMenu(modelMenu,{modelMenu=false}) {
                                (quota?.models ?: listOf(VIP_PRO,VIP_FLASH)).forEach { model ->
                                    DropdownMenuItem(text={Text(vipModelLabel(model))},onClick={
                                        selectedModel=model;runCatching{store?.saveModel(model)};modelMenu=false
                                    })
                                }
                            }
                        }
                        IconButton(enabled=!busy,onClick={newChat()}){Icon(ReMeshIcons.EditNote,"Новый чат")}
                        IconButton(onClick={moreMenu=true}){Icon(ReMeshIcons.MoreHoriz,"Меню чата")}
                        DropdownMenu(moreMenu,{moreMenu=false}) {
                            DropdownMenuItem(text={Text(quota?.let{"Сегодня: ${vipNumber(it.daily)} ${it.unitLabel}"} ?: "Лимиты не загружены")},
                                onClick={moreMenu=false;settingsOpen=true})
                            quota?.period?.let { remaining -> DropdownMenuItem(text={Text("За период: ${vipNumber(remaining)}")},onClick={moreMenu=false;settingsOpen=true}) }
                            DropdownMenuItem(text={Text("Подключение")},onClick={moreMenu=false;settingsOpen=true})
                            DropdownMenuItem(text={Text("Закрыть чат")},onClick={generation?.cancel();dismiss()})
                        }
                    }
                    if (busy && pending != null && ru.mesh.expressive.ui.theme.LocalUiCustomization.current[ru.mesh.expressive.ui.theme.UiOption.AURORA_ISLAND] == 0) {
                        Surface(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=4.dp),shape=MaterialTheme.shapes.extraLarge,color=colors.inverseSurface,contentColor=colors.inverseOnSurface) {
                            Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically) {
                                Icon(ReMeshIcons.Star,null,Modifier.size(20.dp)); Spacer(Modifier.width(10.dp))
                                Text("ReMesh AI · Ожидаем ответ",Modifier.weight(1f),style=MaterialTheme.typography.labelLarge)
                                TextButton({ generation?.cancel() }, colors=ButtonDefaults.textButtonColors(contentColor=colors.inverseOnSurface)) { Text("Отмена") }
                            }
                        }
                    }
                    if(storageWarning) Text("История может не сохраниться: хранилище недоступно.",color=colors.error,modifier=Modifier.padding(12.dp))
                    if(error.isNotBlank()) Text(error,color=colors.error,modifier=Modifier.padding(horizontal=16.dp),style=MaterialTheme.typography.bodySmall)
                    if(settingsOpen) {
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                            Text("Настройки ReMesh AI",style=MaterialTheme.typography.headlineSmall)
                            account?.let { member ->
                                Text("${member.displayRole} · ${member.displayPlan}",style=MaterialTheme.typography.titleMedium)
                                Text("ID: ${member.id}",style=MaterialTheme.typography.bodySmall)
                                MeshTextButton(onClick={clipboard.setText(AnnotatedString(member.id))}) { Text("Копировать ID") }
                            }
                            quota?.let { VipDailyCard(it, compact=false) }
                            Text("Пользовательские инструкции",style=MaterialTheme.typography.titleMedium)
                            OutlinedTextField(customPrompt,{ value -> if(value.vipBytes()<=2000 && !busy) customPrompt=value },enabled=!busy && store!=null,modifier=Modifier.fillMaxWidth(),minLines=3,maxLines=6,label={Text("Системный промпт")},placeholder={Text("Например: отвечай кратко и объясняй на примерах")},supportingText={Text("${customPrompt.vipBytes()} / 2000 байт · не меняет права агента")})
                            MeshTextButton(enabled=!busy && store!=null,onClick={runCatching { store?.savePrompt(customPrompt) }.onFailure { storageWarning=true; error="Не удалось сохранить инструкции." }}){Text("Сохранить инструкции")}
                            Text("Доступ агента",style=MaterialTheme.typography.titleMedium)
                            Row(verticalAlignment=Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)){Text("Автоматически читать дневник");Text("Задания, оценки, расписание, напоминания",style=MaterialTheme.typography.bodySmall)}
                                Switch(autoRead,enabled=!busy && store!=null && permissionKey.isNotBlank() && quota?.apiVersion==2,onCheckedChange={ enabled ->
                                    if(enabled) permissionDialog=true else { autoWrite=false;autoRead=false;runCatching { store?.savePermission(permissionKey,"write",false);store?.savePermission(permissionKey,"read",false) }.onFailure { error="Не удалось сохранить отзыв разрешения. Доступ выключен в текущем сеансе." } }
                                })
                            }
                            Row(verticalAlignment=Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)){Text("Быстрые действия");Text("Без повторного подтверждения только однозначные команды",style=MaterialTheme.typography.bodySmall)}
                                Switch(autoWrite,enabled=!busy && autoRead && store!=null,onCheckedChange={ enabled -> runCatching { store?.savePermission(permissionKey,"write",enabled);autoWrite=enabled }.onFailure { error="Не удалось сохранить разрешение." } })
                            }
                            if(autoRead) Text("Доступ можно отключить здесь или на время запроса через меню +. Неоднозначные и пакетные изменения требуют подтверждения.",style=MaterialTheme.typography.bodySmall)
                            HorizontalDivider()
                            Text("Подключение",style=MaterialTheme.typography.titleMedium)
                            OutlinedTextField(invite,{invite=it.trim()},modifier=Modifier.fillMaxWidth(),enabled=!busy,singleLine=true,
                                visualTransformation=PasswordVisualTransformation(),label={Text("Приглашение")})
                            Text("Вопрос и недавняя история передаются серверу и DeepSeek. Данные дневника — в соответствии с выбранным разрешением.")
                            Text("Обе модели используют общий баланс. Flash расходует его медленнее. Для новых настроек требуется сервер API v2.",style=MaterialTheme.typography.bodySmall)
                            MeshButton(onClick={inviteUrl(invite)?.let { refresh(it) }},enabled=!busy && inviteUrl(invite)!=null){Text("Проверить доступ")}
                            TextButton(onClick={settingsOpen=false}){Text("Вернуться к чату")}
                        }
                    } else {
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            LazyColumn(state=listState,modifier=Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),
                                verticalArrangement=Arrangement.spacedBy(20.dp)) {
                                if(messages.isEmpty() && pending==null) item {
                                    Column(Modifier.padding(top=52.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                                        Icon(ReMeshIcons.School,null,Modifier.size(44.dp),tint=colors.primary)
                                        Text("С чего начнём?",style=MaterialTheme.typography.headlineLarge)
                                        Text("Разберём сложную тему или подготовим твой школьный день.",color=colors.onSurfaceVariant)
                                        listOf("Составь план учёбы на завтра","Что мне нужно сделать сегодня?","По каким предметам нужно улучшить оценки?","Помоги подготовиться к контрольной").forEach { prompt ->
                                            Surface(onClick={draft=prompt},shape=MaterialTheme.shapes.large,color=colors.surfaceContainerLow) {
                                                Text(prompt,Modifier.fillMaxWidth().padding(16.dp))
                                            }
                                        }
                                    }
                                }
                                items(messages.size) { index ->
                                    val m=messages[index]
                                    Column(Modifier.reMeshEntrance(active to index)) {
                                        VipBubble(m,{clipboard.setText(AnnotatedString(m.content))},if(ready) ({speak(m.content)}) else null)
                                        if(m.role=="user") TextButton(enabled=!busy,onClick={
                                            draft=m.content
                                            editIndex=index
                                            error=""
                                        }){Text("Редактировать")}
                                        else if(index>0 && messages[index-1].role=="user") TextButton(enabled=!busy,onClick={
                                            if(m.diary) {draft=messages[index-1].content;editIndex=index-1;error="Повтори отправку с актуальными данными дневника."}
                                            else send(previous=messages.take(index-1),replacement=messages[index-1].content)
                                        }){Text("Повторить ответ")}
                                    }
                                }
                                pending?.let { question ->
                                    item { VipBubble(VipMessage("user",question),{},null) }
                                    item {
                                        Surface(shape=MaterialTheme.shapes.large,color=colors.surfaceContainerLow) {
                                            Row(Modifier.fillMaxWidth().padding(16.dp),verticalAlignment=Alignment.CenterVertically,
                                                horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                                                CircularProgressIndicator(Modifier.size(20.dp),strokeWidth=2.dp)
                                                Text(if(pendingDiary) "Анализирую выбранные данные…" else "Готовлю ответ…")
                                            }
                                        }
                                    }
                                }
                            }
                            if(listState.canScrollForward) FilledTonalButton(onClick={scope.launch{
                                listState.animateScrollToItem((listState.layoutInfo.totalItemsCount-1).coerceAtLeast(0))
                            }},modifier=Modifier.align(Alignment.BottomCenter).padding(8.dp)) { Text("К последнему сообщению ↓") }
                        }
                        Surface(color=colors.surfaceContainer,shape=MaterialTheme.shapes.extraLarge,
                            modifier=Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=8.dp)) {
                            Column(Modifier.padding(8.dp)) {
                                if(editIndex!=null) Row(verticalAlignment=Alignment.CenterVertically) {
                                    Text("Редактирование · ответы ниже будут заменены",Modifier.weight(1f),style=MaterialTheme.typography.labelSmall)
                                    TextButton(onClick={editIndex=null;draft=""}){Text("Отмена")}
                                }
                                if(diaryKind!=null) Text("Данные: ${diaryKind!!.label} · проверка перед отправкой",Modifier.padding(horizontal=8.dp),style=MaterialTheme.typography.labelSmall)
                                else if(autoRead && agentAvailable && quota?.apiVersion==2) Text(if(useDiary) "Агент · автоматический доступ к дневнику" else "Дневник отключён",Modifier.padding(horizontal=8.dp),style=MaterialTheme.typography.labelSmall,color=colors.primary)
                                TextField(draft,{if(it.length<=6000)draft=it},modifier=Modifier.fillMaxWidth(),maxLines=5,
                                    placeholder={Text("Сообщение ReMesh AI")},enabled=!busy,
                                    colors=TextFieldDefaults.colors(focusedIndicatorColor=androidx.compose.ui.graphics.Color.Transparent,
                                        unfocusedIndicatorColor=androidx.compose.ui.graphics.Color.Transparent,
                                        focusedContainerColor=androidx.compose.ui.graphics.Color.Transparent,
                                        unfocusedContainerColor=androidx.compose.ui.graphics.Color.Transparent))
                                Row(verticalAlignment=Alignment.CenterVertically) {
                                    Box {
                                        IconButton(onClick={diaryMenu=true},enabled=!busy){Text("+",style=MaterialTheme.typography.headlineSmall)}
                                        DropdownMenu(diaryMenu,{diaryMenu=false}) {
                                            DropdownMenuItem(text={Text("Без дневника")},onClick={diaryKind=null;useDiary=false;diaryMenu=false})
                                            if(agentAvailable && quota?.apiVersion==2) DropdownMenuItem(text={Text(if(autoRead) "Автоматический режим" else "Разрешить автоматический доступ")},onClick={diaryMenu=false;diaryKind=null;useDiary=true;if(!autoRead)permissionDialog=true})
                                            if(agentAvailable) VipDiaryKind.entries.filter { it != VipDiaryKind.OVERVIEW || quota?.apiVersion==2 }.forEach { kind ->
                                                DropdownMenuItem(text={Text(kind.label)},onClick={diaryKind=kind;useDiary=true;diaryMenu=false})
                                            }
                                            DropdownMenuItem(text={Text("Подключение и лимиты")},onClick={diaryMenu=false;settingsOpen=true})
                                        }
                                    }
                                    TextButton(enabled=!busy,onClick={
                                        try {voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE,"ru-RU"))}
                                        catch(_:android.content.ActivityNotFoundException){error="Диктовка недоступна"}
                                    }){Text("Диктовка")}
                                    Spacer(Modifier.weight(1f))
                                    if(pending!=null) TextButton(onClick={
                                        generation?.cancel();error="Ожидание остановлено. Сервер мог уже обработать запрос; обнови остаток перед повтором."
                                    }){Text("Стоп")}
                                    else MeshButton(onClick={requestSend()},enabled=!busy && pendingAction==null && quota?.available==true && draft.isNotBlank() && draft.vipBytes()<=VIP_QUESTION_BYTES){Text("Отправить ↑")}
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    renameId?.let { id ->
        AlertDialog(onDismissRequest={renameId=null},title={Text("Название диалога")},
            text={OutlinedTextField(renameText,{renameText=it.take(80)},singleLine=true)},
            confirmButton={TextButton(enabled=renameText.isNotBlank(),onClick={
                save(chats.map { if(it.id==id) it.copy(title=renameText.trim()) else it });renameId=null
            }){Text("Сохранить")}},dismissButton={TextButton(onClick={renameId=null}){Text("Отмена")}})
    }
    previewSnapshot?.let { snapshot ->
        AlertDialog(onDismissRequest={previewSnapshot=null},title={Text("Передать данные дневника?")},text={
            Column(Modifier.heightIn(max=450.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Text("Будут переданы выбранные загруженные данные серверу diktan.ru и DeepSeek вместе с вопросом и недавней историей. Проверь текст: в заданиях могут быть личные сведения. Токен МЭШ и идентификаторы аккаунта не передаются. Контекст расходует токены.")
                Surface(shape=MaterialTheme.shapes.medium,color=colors.surfaceContainerLow) { Text(snapshot.preview(),Modifier.padding(12.dp)) }
            }
        },confirmButton={TextButton(onClick={send(snapshot,previous=editIndex?.let {messages.take(it)} ?: messages)}){Text("Разрешить и отправить")}},dismissButton={TextButton(onClick={previewSnapshot=null}){Text("Отмена")}})
    }
    if(permissionDialog) AlertDialog(onDismissRequest={permissionDialog=false},title={Text("Разрешить доступ к дневнику?")},text={Text("При сообщениях в режиме агента ограниченный снимок заданий, оценок, расписания и напоминаний этого профиля будет отправляться на diktan.ru. DeepSeek запрашивает нужные категории; история диалога также передаётся модели. Текст задания может содержать личные сведения. Доступ можно отозвать в настройках; ключ МЭШ не передаётся. Быстрые изменяющие действия включаются отдельно.")},confirmButton={TextButton(enabled=store!=null && permissionKey.isNotBlank(),onClick={runCatching { store?.savePermission(permissionKey,"read",true);autoRead=true;useDiary=true }.onFailure {error="Не удалось сохранить разрешение."};permissionDialog=false}){Text("Разрешить")}},dismissButton={TextButton(onClick={permissionDialog=false}){Text("Отмена")}})
    pendingAction?.let { (_,actions) ->
        AlertDialog(onDismissRequest={finishAction(false)},title={Text("Подтверди действия")},text={Surface(shape=MaterialTheme.shapes.large,color=colors.primaryContainer) {
            Column(Modifier.heightIn(max=360.dp).verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text("Предложения агента",style=MaterialTheme.typography.labelLarge)
                actions.forEach { action -> Text(action.preview); HorizontalDivider() }
                Text("Изменения будут выполнены после подтверждения. Возможен частичный результат.",style=MaterialTheme.typography.bodySmall)
            }
        }},
            confirmButton={MeshButton(onClick={finishAction(true)}){Text("Выполнить")}},dismissButton={TextButton(onClick={finishAction(false)}){Text("Отмена")}})
    }
    deleteId?.let { id -> AlertDialog(onDismissRequest={deleteId=null},title={Text("Удалить диалог?")},text={Text("Локальная история этой переписки будет удалена.")},confirmButton={TextButton(onClick={save(chats.filterNot {it.id==id});if(active==id){active=UUID.randomUUID().toString();draft=""};deleteId=null}){Text("Удалить")}},dismissButton={TextButton(onClick={deleteId=null}){Text("Отмена")}}) }
}

@Composable
private fun VipBubble(message: VipMessage, copy: () -> Unit, speak: (() -> Unit)?) {
    val user = message.role == "user"
    val colors=MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(),horizontalArrangement=if(user) Arrangement.End else Arrangement.Start) {
        Surface(shape=MaterialTheme.shapes.large,color=if(user) colors.primaryContainer else colors.background,contentColor=if(user) colors.onPrimaryContainer else colors.onSurface,modifier=Modifier.fillMaxWidth(if(user) 0.85f else 0.96f)) {
            Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Text(if(user) "Ты" else "ReMesh AI",style=MaterialTheme.typography.labelMedium,fontWeight=FontWeight.Bold)
                if(message.diary && !user) Text(
                    if(message.content.contains("Результат:")) "Дневник · результат действия" else "Дневник · ответ агента",
                    style=MaterialTheme.typography.labelSmall,color=colors.primary)
                if(user) Text(message.content,style=MaterialTheme.typography.bodyLarge) else AiMarkdown(message.content)
                if(!user) Row { MeshTextButton(onClick=copy){Text("Копировать")};if(speak!=null) MeshTextButton(onClick=speak){Text("Озвучить / стоп")} }
            }
        }
    }
}

@Composable
private fun VipDailyCard(q: VipQuota, compact: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(color=colors.surfaceContainerLow,shape=MaterialTheme.shapes.large,modifier=Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Text("Дневной лимит · ${q.label}",style=MaterialTheme.typography.labelLarge)
            Text("${vipNumber(q.daily)} / ${vipNumber(q.dailyLimit)}",style=if(compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
            LinearProgressIndicator(progress=(q.daily.toFloat()/q.dailyLimit.coerceAtLeast(1)).coerceIn(0f,1f),modifier=Modifier.fillMaxWidth())
            Text(q.unitLabel+" осталось",style=MaterialTheme.typography.labelSmall,color=colors.onSurfaceVariant)
            if(!compact && q.expires in 1L..4102444800L) Text("Подписка до: "+java.time.Instant.ofEpochSecond(q.expires).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy · HH:mm")),style=MaterialTheme.typography.labelSmall)
            if(q.bonus>0) Text("Выдано дополнительно сегодня: +${vipNumber(q.bonus)}",style=MaterialTheme.typography.bodySmall,color=colors.primary)
            if(q.resetAt>0) Text("Обновится: "+java.time.Instant.ofEpochSecond(q.resetAt).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("dd.MM · HH:mm")),style=MaterialTheme.typography.labelSmall)
            q.period?.let { Text("Остаток за период: ${vipNumber(it)} (старый сервер)",style=MaterialTheme.typography.labelSmall) }
        }
    }
}
