package ru.mesh.expressive.ui.screens

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import ru.mesh.expressive.shared.WidgetGeometry
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.json.JSONObject
import ru.mesh.expressive.service.BreakWidget
import ru.mesh.expressive.service.NextLessonWidget
import ru.mesh.expressive.service.WidgetAppearance
import ru.mesh.expressive.service.WidgetAppearanceStore
import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.ui.theme.AppColorRole
import kotlin.math.roundToInt

private data class WidgetTarget(val provider: String, val title: String, val id: Int)
private data class WidgetSwatch(val label: String, val value: Int, val change: (Int) -> Unit)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WidgetStudio(close: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var revision by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) revision++ }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val targets = remember(revision) {
        val manager = AppWidgetManager.getInstance(context)
        listOf(Triple("lesson", "Следующий урок", NextLessonWidget::class.java),
            Triple("timer", "Таймер урока и перемены", BreakWidget::class.java)).flatMap { (key, title, provider) ->
            listOf(WidgetTarget(key,title,0)) +
                manager.getAppWidgetIds(ComponentName(context,provider)).map { WidgetTarget(key,"$title · №$it",it) }
        }
    }
    var target by remember { mutableStateOf(targets.first()) }
    LaunchedEffect(targets) { if (target !in targets) target = targets.first() }
    val hostBounds = remember(target, revision) { if (target.id == 0) null else AppWidgetManager.getInstance(context).getAppWidgetOptions(target.id) }
    val actualWidth = hostBounds?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) ?: 0
    val actualHeight = hostBounds?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0) ?: 0
    var previewSize by remember(target) { mutableIntStateOf(1) }
    var dark by remember { mutableStateOf(true) }
    var menu by remember { mutableStateOf(false) }
    var actions by remember { mutableStateOf(false) }
    var look by remember(target,dark) { mutableStateOf(WidgetAppearanceStore.read(context,target.provider,target.id,dark) ?: WidgetAppearance()) }
    val past = remember(target,dark) { mutableStateListOf<WidgetAppearance>() }
    val future = remember(target,dark) { mutableStateListOf<WidgetAppearance>() }
    var tab by remember { mutableIntStateOf(0) }
    var swatch by remember { mutableStateOf<WidgetSwatch?>(null) }
    var jsonOpen by remember { mutableStateOf(false) }
    var json by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var copyTo by remember { mutableStateOf(false) }
    var presetOpen by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    val prefs = WidgetAppearanceStore.prefs(context)
    fun edit(value: WidgetAppearance) {
        if (value == look) return
        if (past.size == 120) past.removeAt(0)
        past.add(look)
        future.clear()
        look = value
    }
    fun save(destination: WidgetTarget, value: WidgetAppearance?) {
        WidgetAppearanceStore.write(context,destination.provider,destination.id,dark,value)
    }
    fun refresh() = NextLessonWidget.refresh(context)
    Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 10.dp)) {
                    IconButton(close) { Icon(ReMeshIcons.ChevronLeft,"Назад") }
                    Text("Widget Studio",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
                    Box {
                        IconButton({ actions = true }) { Icon(ReMeshIcons.MoreHoriz,"Действия") }
                        DropdownMenu(actions,{ actions=false }) {
                            listOf("private" to "Скрыть предмет и кабинет", "end" to "Показывать конец занятий").forEach { (key, label) ->
                                val active = WidgetAppearanceStore.flag(context,target.provider,target.id,key)
                                DropdownMenuItem({ Text(if (active) "✓ $label" else label) }, {
                                    prefs.edit().putBoolean("${target.provider}/${target.id}/$key",!active).apply()
                                    actions = false
                                    refresh()
                                    message = label + if (active) " · выключено" else " · включено"
                                })
                            }
                            DropdownMenuItem({ Text("Копировать на другой виджет") },{ actions=false;copyTo=true })
                            DropdownMenuItem({ Text("Применить ко всем") },{
                                actions=false;targets.forEach { save(it,look) };refresh();message="Стиль применён к выбранной теме всех виджетов"
                            })
                            DropdownMenuItem({ Text("Пресеты") },{ actions=false;name="";presetOpen=true })
                            DropdownMenuItem({ Text("Экспорт JSON") },{
                                actions=false;clipboard.setText(AnnotatedString(look.encode().toString(2)));message="JSON скопирован"
                            })
                            DropdownMenuItem({ Text("Импорт JSON") },{ actions=false;json=clipboard.getText()?.text?.take(4096).orEmpty();jsonOpen=true })
                            DropdownMenuItem({ Text("Сбросить оформление") },{
                                actions=false;save(target,null)
                                edit(WidgetAppearanceStore.read(context,target.provider,target.id,dark) ?: WidgetAppearance());refresh();message="Оформление сброшено"
                            })
                        }
                    }
                }
                Row(Modifier.padding(horizontal=14.dp), verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        TextButton({ menu=true }) { Text(target.title, maxLines=2) }
                        DropdownMenu(menu,{ menu=false }) {
                            targets.forEach { item -> DropdownMenuItem({ Text(item.title) },{ target=item;menu=false;message="" }) }
                        }
                    }
                    FilterChip(!dark,{ dark=false },{ Text("Свет") })
                    Spacer(Modifier.width(6.dp))
                    FilterChip(dark,{ dark=true },{ Text("Тьма") })
                }
                Row(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf("2×1", "3×2", "4×2").forEachIndexed { index, text ->
                        FilterChip(previewSize == index, { previewSize = index }, { Text(text) }, enabled = target.id == 0)
                    }
                    if(target.id != 0) Text("По размеру рабочего стола", style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.CenterVertically))
                }
                val previewWidth = if(actualWidth > 0) actualWidth else listOf(110,180,250)[previewSize]
                val previewHeight = if(actualHeight > 0) actualHeight else listOf(48,98,98)[previewSize]
                WidgetPreview(look, target.provider == "timer", previewWidth, previewHeight, Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
                TabRow(tab) {
                    listOf("Цвета","Размеры","Стиль","Содержимое").forEachIndexed { index,title ->
                        Tab(tab==index,{ tab=index },text={ Text(title,maxLines=1,fontSize=11.sp) })
                    }
                }
                key(tab) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement=Arrangement.spacedBy(7.dp)) {
                        when(tab) {
                            0 -> {
                                WidgetChoices(listOf("Вправо","Диагональ","Вниз"),look.direction) { edit(look.copy(direction=it)) }
                                WidgetSlider("Непрозрачность",look.opacity,20..100) { edit(look.copy(opacity=it)) }
                                listOf(
                                    WidgetSwatch("Фон",look.background) { edit(look.copy(background=it,style=if(look.style<4)4 else look.style)) },
                                    WidgetSwatch("Середина градиента",look.middle) { edit(look.copy(middle=it,style=5)) },
                                    WidgetSwatch("Конец градиента",look.end) { edit(look.copy(end=it,style=5)) },
                                    WidgetSwatch("Текст",look.text) { edit(look.copy(text=it,contrast=false)) },
                                    WidgetSwatch("Акцент",look.accent) { edit(look.copy(accent=it)) },
                                    WidgetSwatch("Контур",look.outline) { edit(look.copy(outline=it)) },
                                    WidgetSwatch("Иконка",look.icon) { edit(look.copy(icon=it)) }
                                ).forEach { item ->
                                    TextButton({ swatch=item }) {
                                        Box(Modifier.size(18.dp).background(Color(item.value),RoundedCornerShape(4.dp)))
                                        Spacer(Modifier.width(8.dp));Text(item.label)
                                    }
                                }
                                WidgetToggle("Контрастный текст",look.contrast) { edit(look.copy(contrast=it)) }
                            }
                            1 -> {
                                val manager = AppWidgetManager.getInstance(context)
                                val w = actualWidth
                                val h = actualHeight
                                Text(if (w > 0 && h > 0) "Размер от лаунчера: $w × $h dp (портрет)" else "Виджет ещё не выбран на рабочем столе", style = MaterialTheme.typography.titleMedium)
                                Text("Изменение размера на рабочем столе", style = MaterialTheme.typography.titleSmall)
                                Text("Удерживайте виджет и потяните рамку за края. Теперь разрешено уменьшение до 110 × 48 dp; доступные ячейки зависят от лаунчера.", style = MaterialTheme.typography.bodyMedium)
                                Button({ context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }, Modifier.fillMaxWidth()) { Text("На рабочий стол") }
                                if (Build.VERSION.SDK_INT >= 26 && manager.isRequestPinAppWidgetSupported) {
                                    OutlinedButton({
                                        val provider = if (target.provider == "timer") BreakWidget::class.java else NextLessonWidget::class.java
                                        if (!manager.requestPinAppWidget(ComponentName(context, provider), null, null)) message = "Лаунчер не принял запрос"
                                    }, Modifier.fillMaxWidth()) { Text("Добавить виджет") }
                                }
                                Text("Оформление содержимого", style = MaterialTheme.typography.titleSmall)
                                WidgetChoices(listOf("Compact","Standard","Expanded","Custom"),look.format) { edit(look.copy(format=it)) }
                                WidgetSlider("Внутренний отступ",look.padding,4..32) { edit(look.copy(padding=it)) }
                                WidgetSlider("Размер текста",look.size,12..36) { edit(look.copy(size=it)) }
                                Text("Формат содержимого не меняет число занятых ячеек. После изменения рамки виджет адаптирует текст и отступы.",
                                    style=MaterialTheme.typography.bodySmall)
                            }
                            2 -> {
                                WidgetChoices(listOf("Aurora","Liquid Glass","AMOLED","Minimal","Solid","Gradient","Custom"),
                                    look.style) { edit(look.copy(style=it)) }
                                WidgetSlider("Скругление",look.radius,0..42) { edit(look.copy(radius=it)) }
                                WidgetSlider("Толщина контура",look.border,0..5) { edit(look.copy(border=it)) }
                            }
                            else -> {
                                WidgetToggle("Заголовок",look.showLabel) { edit(look.copy(showLabel=it)) }
                                WidgetToggle("Иконка",look.showIcon) { edit(look.copy(showIcon=it)) }
                                WidgetToggle("Дополнительная строка",look.showDetail) { edit(look.copy(showDetail=it)) }
                            }
                        }
                    }
                }
                if(message.isNotEmpty()) Text(message,Modifier.padding(horizontal=16.dp),style=MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                    TextButton({ future.add(look);look=past.removeAt(past.lastIndex) },enabled=past.isNotEmpty()) { Text("Отменить") }
                    TextButton({ past.add(look);look=future.removeAt(future.lastIndex) },enabled=future.isNotEmpty()) { Text("Повторить") }
                    Button({ save(target,look);refresh();message="Стиль сохранён" },Modifier.weight(1f)) { Text("Применить") }
                }
            }
        }
    }
    swatch?.let { item -> HexColorDialog(AppColorRole.entries.first(),Color(item.value),{ code ->
        if(code != null) runCatching { android.graphics.Color.parseColor(code) }.onSuccess(item.change)
        swatch=null
    },{ swatch=null }) }
    if(jsonOpen) AlertDialog({ jsonOpen=false },title={ Text("Импорт оформления") },text={
        OutlinedTextField(json,{ json=it.take(4096) },label={ Text("JSON") },maxLines=8)
    },confirmButton={
        TextButton({
            runCatching { WidgetAppearance.decode(JSONObject(json)) }.onSuccess { edit(it);message="Предпросмотр импорта";jsonOpen=false }
                .onFailure { message="Некорректный JSON";jsonOpen=false }
        }) { Text("Импортировать") }
    },dismissButton={TextButton({jsonOpen=false}){Text("Отмена")}})
    if(copyTo) AlertDialog({copyTo=false},title={Text("Копировать на виджет")},text={
        Column(Modifier.heightIn(max=280.dp).verticalScroll(rememberScrollState())) {
            targets.filter { it!=target }.forEach { item -> TextButton({save(item,look);refresh();copyTo=false;message="Стиль скопирован"}){Text(item.title)} }
        }
    },confirmButton={TextButton({copyTo=false}){Text("Закрыть")}})
    if(presetOpen) AlertDialog({presetOpen=false},title={Text("Пресеты")},text={
        Column(Modifier.heightIn(max=320.dp).verticalScroll(rememberScrollState())) {
            OutlinedTextField(name,{name=it.take(30)},label={Text("Название")})
            prefs.all.keys.filter { it.startsWith("preset/") }.sorted().forEach { key ->
                TextButton({prefs.getString(key,null)?.let { edit(WidgetAppearance.decode(JSONObject(it))) };presetOpen=false}) {
                    Text(key.substringAfter('/'))
                }
            }
        }
    },confirmButton={TextButton({prefs.edit().putString("preset/${name.trim()}",look.encode().toString()).apply();presetOpen=false},
        enabled=name.isNotBlank()){Text("Сохранить")}},dismissButton={TextButton({presetOpen=false}){Text("Закрыть")}})
}

@Composable
private fun WidgetPreview(look: WidgetAppearance,timer:Boolean,widthDp:Int,heightDp:Int,modifier:Modifier) {
    val shape = RoundedCornerShape(look.radius.dp)
    val colors = look.colors.map { Color(it).copy(alpha = look.opacity / 100f) }
    val brush = when(look.direction) {
        0->Brush.horizontalGradient(if(colors.size==1) colors+colors else colors)
        2->Brush.verticalGradient(if(colors.size==1) colors+colors else colors)
        else->Brush.linearGradient(if(colors.size==1) colors+colors else colors)
    }
    val geometry = WidgetGeometry.calculate(widthDp,heightDp,look.padding,look.size,look.format)
    Box(modifier.fillMaxWidth().heightIn(min=58.dp),contentAlignment=Alignment.Center) {
        Column(Modifier.width(widthDp.coerceIn(40, 340).dp).height(heightDp.coerceIn(32, 150).dp).background(brush,shape)
            .then(if(look.border>0) Modifier.border(look.border.dp,Color(look.outline),shape) else Modifier)
            .padding(geometry.padding.dp),verticalArrangement=Arrangement.Center) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                if(look.showIcon && geometry.showLabel) Icon(ReMeshIcons.MenuBook,null,Modifier.size(16.dp),tint=Color(look.icon))
                if(look.showLabel && geometry.showLabel) Text(if(timer)"До конца перемены" else "Следующий урок",Modifier.padding(start=5.dp),color=Color(look.accent),fontSize=12.sp)
            }
            val size = if(timer) geometry.clock else geometry.title
            Text(if(timer)"04:20" else "Геометрия",color=Color(look.foreground),fontSize=size.sp,fontWeight=FontWeight.Bold,maxLines=1)
            if(look.showDetail && geometry.showDetail) Text("11:40 · Каб. 305",color=Color(look.foreground),fontSize=12.sp,maxLines=1)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WidgetChoices(values:List<String>, selected:Int, change:(Int)->Unit) {
    FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        values.forEachIndexed { index,label -> FilterChip(index==selected,{change(index)},{Text(label)}) }
    }
}

@Composable
private fun WidgetSlider(label:String,value:Int,range:IntRange,change:(Int)->Unit) {
    Text("$label · $value")
    Slider(value.toFloat(),{change(it.roundToInt())},valueRange=range.first.toFloat()..range.last.toFloat())
}

@Composable
private fun WidgetToggle(label:String, checked:Boolean, change:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Text(label,Modifier.weight(1f))
        Switch(checked,change)
    }
}
