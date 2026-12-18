package ru.mesh.expressive.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.json.JSONObject
import ru.mesh.expressive.ui.components.MeshCard
import ru.mesh.expressive.ui.components.reMeshEntrance
import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.ui.theme.AppearancePreset
import ru.mesh.expressive.ui.theme.UiOption
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel

internal enum class StudioSection(val title: String, val detail: String, val icon: ImageVector, vararg val options: UiOption) {
    Theme("Темы и стили", "Режим, OLED, Material You и CSS", ReMeshIcons.DarkMode),
    Colors("Цвета", "HEX-палитра и контраст", ReMeshIcons.Palette,
        UiOption.ACCENT, UiOption.BOOK_STYLE, UiOption.HIGH_CONTRAST),
    Glass("Liquid Glass", "Прозрачность, размытие и свет", ReMeshIcons.Layers),
    Home("Главная", "Композиция и размеры карточек", ReMeshIcons.Home),
    Widgets("Widget Studio", "Виджеты рабочего стола Android", ReMeshIcons.Widgets,
        UiOption.WIDGET_ROOM, UiOption.WIDGET_STYLE),
    Navigation("Навигация", "Меню, панель и экран запуска", ReMeshIcons.Menu,
        UiOption.DOCK_LABELS, UiOption.DOCK_SWIPE, UiOption.DOCK_APPEARANCE, UiOption.MENU_APPEARANCE, UiOption.LESSON_DETAIL,
        UiOption.HOMEWORK_DETAIL, UiOption.MARK_DETAIL),
    Background("Фоны", "Космос, Flow, фото и видео до 12 секунд", ReMeshIcons.Image),
    Typography("Типографика", "Текст, интервалы и контуры", ReMeshIcons.EditNote,
        UiOption.TEXT_SCALE, UiOption.DENSITY, UiOption.CORNERS, UiOption.OUTLINE),
    Motion("Motion Studio", "Анимации, переходы и отклик", ReMeshIcons.TouchApp, UiOption.TRANSITION_STYLE, UiOption.REACTIVE_GLASS, UiOption.AURORA_ISLAND, UiOption.RADIAL_ACTIONS, UiOption.MOTION_MORPH, UiOption.FOCUS_MODE),
    Radial("Radial Glass Studio", "Порядок действий, форма и подписи", ReMeshIcons.Layers),
    Presets("Пресеты", "Сохранение и обмен оформлением", ReMeshIcons.Layers),
    Diary("Дневник", "Расписание, оценки и задания", ReMeshIcons.CalendarMonth,
        UiOption.SCHEDULE_VIEW, UiOption.WEEKLY_MARK_STYLE, UiOption.HOMEWORK_START)
}

@Composable
internal fun AuroraEditor(title: String, close: () -> Unit, actions: @Composable RowScope.() -> Unit = {}, content: @Composable () -> Unit) {
    Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(close) { Icon(ReMeshIcons.ChevronLeft, "Назад") }
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    actions()
                }
                Box(Modifier.fillMaxWidth().weight(1f)) { content() }
            }
        }
    }
}

@Composable
internal fun AuroraUiStudio(
    viewModel: MeshMainViewModel,
    monet: Boolean,
    toggleMonet: (Boolean) -> Unit,
    initial: StudioSection? = null,
    close: () -> Unit
) {
    var section by rememberSaveable { mutableStateOf(initial) }
    val undo = remember { mutableStateListOf<AppearancePreset>() }
    val redo = remember { mutableStateListOf<AppearancePreset>() }
    fun change(block: () -> Unit) {
        val before = viewModel.currentAppearance()
        block()
        if (viewModel.currentAppearance() != before) {
            if (undo.size == 30) undo.removeAt(0)
            undo.add(before)
            redo.clear()
        }
    }
    fun restore(from: MutableList<AppearancePreset>, to: MutableList<AppearancePreset>) {
        if (from.isEmpty()) return
        to.add(viewModel.currentAppearance())
        viewModel.applyAppearancePreset(from.removeAt(from.lastIndex))
    }
    val clipboard = LocalClipboardManager.current
    var exchange by rememberSaveable { mutableStateOf<String?>(null) }
    var feedback by remember { mutableStateOf("") }
    var advanced by rememberSaveable { mutableStateOf(false) }
    var nested by rememberSaveable { mutableStateOf(false) }
    val dock by viewModel.dockLayoutSpec.collectAsState()
    val home by viewModel.dashboardLayoutSpec.collectAsState()

    var query by rememberSaveable { mutableStateOf("") }
    val matching = StudioSection.entries.filter { category ->
        query.isBlank() || (listOf(category.title, category.detail) + category.options.map { it.title }).any { it.contains(query.trim(), ignoreCase = true) }
    }
    val active = section
    if (active == null) AuroraEditor("ReMesh UI Studio", close, actions = {
        TextButton({ restore(undo, redo) }, enabled = undo.isNotEmpty()) { Text("Отменить") }
        TextButton({ restore(redo, undo) }, enabled = redo.isNotEmpty()) { Text("Повторить") }
    }) {
        LazyVerticalGrid(GridCells.Adaptive(152.dp), contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("Поиск по оформлению") }, leadingIcon = { Icon(ReMeshIcons.Search, null) })
                    if (query.isBlank()) {
                        AppearancePreview()
                        Button(onClick = {
                            change {
                                viewModel.setThemeMode("DARK")
                                viewModel.toggleAmoledDark(false)
                                viewModel.setMeshAppearance("GLASS")
                                viewModel.setGlassOpacity(.65f)
                                val current = viewModel.uiCustomization.value
                                viewModel.setUiCustomization(current.update(UiOption.GLASS_CARD, 0)
                                    .update(UiOption.GLASS_DOCK, 0).update(UiOption.GLASS_TOP, 0)
                                    .update(UiOption.DOCK_APPEARANCE, 0).update(UiOption.BOOK_STYLE, 0))
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Aurora Glass 3.0 · применить") }
                    }
                    if(matching.isEmpty()) Text("Ничего не найдено")
                }
            }
            items(matching, key = { it.name }) { category ->
                val colors = MaterialTheme.colorScheme
                Surface(onClick = { section = category }, shape = MaterialTheme.shapes.large,
                    color = colors.surfaceContainerLow, border = BorderStroke(1.dp, colors.outlineVariant)) {
                    Column(Modifier.fillMaxWidth().heightIn(min = 116.dp).padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(category.icon, null, tint = colors.primary)
                        Text(category.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(category.detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
    } else when (active) {
        StudioSection.Home -> DashboardLayoutEditor(home, viewModel::setDashboardLayoutSpec) { section = null }
        StudioSection.Background -> WallpaperEditor("app", "Фон приложения") { section = null }
        StudioSection.Colors, StudioSection.Typography, StudioSection.Diary ->
            UiCustomizationDialog(viewModel, active, ::change) { section = null }
        else -> AuroraEditor(active.title, { section = null }, actions = {
            IconButton({ restore(undo, redo) }, enabled = undo.isNotEmpty()) { Icon(ReMeshIcons.Refresh, "Отменить") }
            TextButton({ restore(redo, undo) }, enabled = redo.isNotEmpty()) { Text("Повторить") }
        }) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (active != StudioSection.Glass) AppearancePreview()
                StudioSystemOptions(active, viewModel, monet, toggleMonet, ::change)
                if (active == StudioSection.Motion) {
                    MotionStudioControls(viewModel, ::change)
                    IslandStudioControls(viewModel, ::change)
                    active.options.forEach { StudioOption(viewModel, it, ::change) }
                }
                if (active == StudioSection.Glass) AuroraGlassControls(viewModel, ::change)
                if (active == StudioSection.Radial) {
                    val spec by viewModel.uiCustomization.collectAsState()
                    listOf(UiOption.RADIAL_ACTIONS, UiOption.RADIAL_SHAPE, UiOption.RADIAL_LABELS, UiOption.RADIAL_SPACING)
                        .forEach { StudioOption(viewModel, it, ::change) }
                    ru.mesh.expressive.ui.components.RadialGlassStudio(spec.radialOrder) { order ->
                        change { viewModel.setUiCustomization(spec.withRadialOrder(order)) }
                    }
                }
                if (active == StudioSection.Navigation) {
                    TextButton({ nested = true }) { Text("Выбрать разделы нижней панели") }
                    StudioOption(viewModel, UiOption.MENU_APPEARANCE, ::change)
                    StudioOption(viewModel, UiOption.DOCK_APPEARANCE, ::change)
                }
                if (active == StudioSection.Widgets) TextButton({ nested = true }) { Text("Открыть Widget Studio") }
                if (active == StudioSection.Presets) {
                    TextButton({ advanced = true }) { Text("Мои пресеты") }
                    TextButton({
                        clipboard.setText(AnnotatedString(viewModel.currentAppearance().toExchangeJson().toString(2)))
                        feedback = "Оформление скопировано в буфер обмена"
                    }) { Text("Экспорт JSON") }
                    TextButton({ exchange = clipboard.getText()?.text?.take(16_384).orEmpty() }) { Text("Импорт JSON") }
                    if (feedback.isNotBlank()) Text(feedback)
                } else if (active != StudioSection.Motion && active.options.isNotEmpty()) TextButton({ advanced = true }) { Text("Дополнительные параметры") }
            }
        }
    }
    if (advanced && active != null) UiCustomizationDialog(viewModel, active, ::change) { advanced = false }
    if (nested && active == StudioSection.Navigation) DockLayoutEditor(dock, viewModel::setDockLayout) { nested = false }
    if (nested && active == StudioSection.Widgets) WidgetStudio { nested = false }
    exchange?.let { json ->
        AlertDialog(onDismissRequest = { exchange = null }, title = { Text("Импорт оформления") },
            text = { OutlinedTextField(json, { exchange = it.take(16_384) }, label = { Text("JSON") }, maxLines = 8) },
            confirmButton = { TextButton({
                val preset = runCatching { readAppearance(json) }.getOrNull()
                feedback = if (preset == null) "Формат оформления не распознан" else "Оформление применено"
                if (preset != null) change { viewModel.applyAppearancePreset(preset) }
                exchange = null
            }) { Text("Применить") } },
            dismissButton = { TextButton({ exchange = null }) { Text("Отмена") } })
    }
}

@Composable
private fun StudioOption(viewModel: MeshMainViewModel, option: UiOption, change: (() -> Unit) -> Unit) {
    val options by viewModel.uiCustomization.collectAsState()
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton({ open = true }) { Text("${option.title} · ${options.displayValue(option)}") }
        DropdownMenu(open, { open = false }) {
            option.choices.forEachIndexed { index, label ->
                DropdownMenuItem(text = { Text(label) }, onClick = {
                    change { viewModel.setUiCustomization(options.update(option, index)) }
                    open = false
                })
            }
        }
    }
}

@Composable
internal fun AuroraGlassControls(viewModel: MeshMainViewModel, change: (() -> Unit) -> Unit) {
    val opacity by viewModel.glassOpacity.collectAsState()
    var draft by remember(opacity) { mutableFloatStateOf(opacity) }
    Column {
        CompositionLocalProvider(
            ru.mesh.expressive.ui.theme.LocalMeshGlass provides true,
            ru.mesh.expressive.ui.theme.LocalMeshGlassOpacity provides draft
        ) { AppearancePreview() }
        Text("Пресеты", style = MaterialTheme.typography.titleMedium)
        val spec by viewModel.uiCustomization.collectAsState()
        val materials = ru.mesh.expressive.ui.components.GlassMaterial.entries
        materials.forEachIndexed { index, material ->
            TextButton({
                change {
                    viewModel.setMeshAppearance("GLASS")
                    viewModel.setGlassOpacity(listOf(.65f, .50f, .78f, .76f, .67f, .54f, .63f)[index])
                    viewModel.setUiCustomization(spec.update(UiOption.GLASS_MATERIAL, index))
                }
            }) { Text(material.label) }
        }
        TextButton({ change {
            viewModel.setMeshAppearance("GLASS")
            viewModel.setGlassOpacity(.65f)
            viewModel.setUiCustomization(spec.withGlassDockPercent(78).withGlassBlurDp(12)
                .update(UiOption.MENU_APPEARANCE, 1).update(UiOption.DOCK_LABELS, 3))
        } }) { Text("Aurora Motion · меню и динамическая капсула") }
        Text("Своя прозрачность · ${(draft * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
        Slider(draft, { draft = it }, valueRange = .50f..1f, onValueChangeFinished = {
            change { viewModel.setMeshAppearance("GLASS"); viewModel.setGlassOpacity(draft) }
        })
        listOf(UiOption.GLASS_BLUR, UiOption.GLASS_CARD, UiOption.GLASS_TOP, UiOption.GLASS_DOCK,
            UiOption.GLASS_STRENGTH, UiOption.GLASS_MOTION, UiOption.GLASS_QUALITY, UiOption.GLASS_BEND, UiOption.GLASS_AUTO_CONTRAST,
            UiOption.REACTIVE_GLASS, UiOption.HIGH_CONTRAST, UiOption.OUTLINE, UiOption.CORNERS).forEach {
            StudioOption(viewModel, it, change)
        }
    }
}

private fun AppearancePreset.toExchangeJson() = JSONObject().put("version", 1).put("options", spec)
    .put("css", css).put("style", style).put("theme", themeMode).put("amoled", amoled).put("opacity", glassOpacity)

private fun readAppearance(text: String): AppearancePreset {
    val json = JSONObject(text)
    require(json.getInt("version") == 1)
    val style = json.getString("style").also { require(it in setOf("GLASS", "CLASSIC", "EXPRESSIVE")) }
    val theme = json.getString("theme").also { require(it in setOf("SYSTEM", "DARK", "LIGHT")) }
    return AppearancePreset("", json.getString("options").take(4096), json.optString("css").take(8_192),
        style, theme, json.optBoolean("amoled"), json.getDouble("opacity").toFloat().coerceIn(.50f, 1f))
}


@Composable
private fun MotionStudioControls(viewModel: MeshMainViewModel, change: (() -> Unit) -> Unit) {
    val options by viewModel.uiCustomization.collectAsState()
    var draft by remember(options.motionTuning) { mutableStateOf(options.motionTuning) }
    val tuning = draft.sanitized()
    MeshCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Text("Motion Studio",style=MaterialTheme.typography.titleLarge)
            Text("Скорость · ${tuning.speed}%")
            Slider(tuning.speed.toFloat(),{draft=draft.copy(speed=it.toInt())},valueRange=50f..150f)
            Text("Упругость · ${tuning.spring}%")
            Slider(tuning.spring.toFloat(),{draft=draft.copy(spring=it.toInt())},valueRange=0f..100f)
            Text("Глубина эффектов · ${tuning.depth}%")
            Slider(tuning.depth.toFloat(),{draft=draft.copy(depth=it.toInt())},valueRange=0f..100f)
            listOf(listOf("Fluid" to ru.mesh.expressive.shared.MotionTuning(85,60,40), "Expressive" to ru.mesh.expressive.shared.MotionTuning(100,85,55)),
                listOf("Snappy" to ru.mesh.expressive.shared.MotionTuning(150,15,15),"Minimal" to ru.mesh.expressive.shared.MotionTuning(120,0,0))).forEach { row ->
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) { row.forEach { (name,preset) -> OutlinedButton({draft=preset},Modifier.weight(1f)) { Text(name) } } }
            }
            CompositionLocalProvider(ru.mesh.expressive.ui.theme.LocalUiCustomization provides options.withMotionTuning(tuning)) {
                ru.mesh.expressive.ui.components.MeshButton(onClick={},modifier=Modifier.fillMaxWidth()) { Text("Проверить отклик") }
            }
            Button({ change { viewModel.setUiCustomization(options.withMotionTuning(tuning)) } },enabled=tuning!=options.motionTuning,modifier=Modifier.fillMaxWidth()) { Text("Применить динамику") }
        }
    }
}


@Composable
private fun IslandStudioControls(viewModel: MeshMainViewModel, change: (() -> Unit) -> Unit) {
    val options by viewModel.uiCustomization.collectAsState()
    var expanded by remember { mutableStateOf(false) }
    MeshCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Aurora Island Studio", style = MaterialTheme.typography.titleLarge)
            Text("Предпросмотр капсулы в приложении", style = MaterialTheme.typography.bodySmall)
            ru.mesh.expressive.ui.components.IslandCapsule(options, expanded, { expanded = !expanded }) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text("Новая оценка", style = MaterialTheme.typography.labelLarge)
                    if (expanded) {
                        Text(
                            if (options[UiOption.ISLAND_MARK_DETAILS] == 0) "Математика · 5"
                            else "Подробности в разделе оценок",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            StudioOption(viewModel, UiOption.ISLAND_WIDTH, change)
            StudioOption(viewModel, UiOption.ISLAND_FINISH, change)
            StudioOption(viewModel, UiOption.ISLAND_MARK_DETAILS, change)
        }
    }
}
