package ru.mesh.expressive.ui.screens

import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import ru.mesh.expressive.shared.AuroraMotion
import ru.mesh.expressive.ui.components.reMeshEntrance
import ru.mesh.expressive.ui.theme.QuickGlassPreview
import ru.mesh.expressive.ui.theme.UiOption
import kotlin.math.roundToInt
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import ru.mesh.expressive.ui.components.reMeshMotionEnabled
import ru.mesh.expressive.ui.components.reMeshTween
import ru.mesh.expressive.ui.components.LocalHapticFeedbackEnabled
import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.ui.viewmodel.MainTab
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel

internal data class AuroraMenuEntry(val tab: MainTab, val label: String, val icon: ImageVector, val group: String = "Быстрый доступ")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AuroraNavigationMenu(entries: List<AuroraMenuEntry>, selected: MainTab, compact: Boolean,
    saved: String, save: (String) -> Unit, close: () -> Unit, profileName: String, profileDetail: String, onQuickAppearance: () -> Unit, open: (MainTab) -> Unit) {
    var editing by remember { mutableStateOf(false) }
    val ids = remember(entries) { entries.map { it.tab } }
    val parts = saved.split("|")
    fun parse(part: Int) = parts.getOrNull(part).orEmpty().split(',')
        .mapNotNull { name -> ids.firstOrNull { it.name == name } }
    val order = (parse(0) + ids).distinct()
    val hidden = parse(1).toSet()
    val pinned = parse(2).toSet()
    val haptic = LocalHapticFeedback.current
    val feedback = LocalHapticFeedbackEnabled.current
    val colors = MaterialTheme.colorScheme
    fun update(newOrder: List<MainTab> = order, newHidden: Set<MainTab> = hidden, newPinned: Set<MainTab> = pinned) {
        save(listOf(newOrder, newHidden, newPinned).joinToString("|") { tabs -> tabs.joinToString(",") { it.name } })
    }
    val menuContent: @Composable ColumnScope.() -> Unit = {
        if (!compact) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = CircleShape, color = colors.primaryContainer) {
                    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                        val initials = profileName.split(' ').filter(String::isNotBlank).take(2).map { it.first() }.joinToString("")
                        Text(initials.ifBlank { "R" }, color = colors.onPrimaryContainer, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(profileName.ifBlank { "ReMesh" }, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (profileDetail.isNotBlank()) Text(profileDetail, style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onQuickAppearance) { Icon(ReMeshIcons.Palette, "Быстрое оформление") }
                IconButton(close) { Icon(ReMeshIcons.Close, "Закрыть меню") }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (compact) "Быстрый доступ" else "Aurora Menu", Modifier.weight(1f),
                style = MaterialTheme.typography.headlineSmall)
            TextButton({ editing = !editing }) { Text(if (editing) "Готово" else "Настроить") }
        }
        val ordered = if (editing) order else order.filterNot { it in hidden }.sortedByDescending { it in pinned }
        val itemsToShow = ordered.mapNotNull { tab -> entries.firstOrNull { it.tab == tab } }
        LazyVerticalGrid(GridCells.Adaptive(if (compact || editing) 400.dp else 135.dp),
            (if (compact) Modifier.heightIn(max = 420.dp) else Modifier.weight(1f, fill = false).heightIn(max = 420.dp)).fillMaxWidth(), contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (itemsToShow.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Text("Добавь разделы через «Настроить».") }
            itemsToShow.forEachIndexed { indexInMenu, entry ->
                if (!compact && !editing && saved.isBlank() && (indexInMenu == 0 || itemsToShow[indexInMenu - 1].group != entry.group)) {
                    item(key = "group_${entry.tab.name}", span = { GridItemSpan(maxLineSpan) }) {
                        Text(entry.group, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, modifier = Modifier.padding(vertical = 3.dp))
                    }
                }
                item(key = entry.tab.name) {
                if (editing) {
                    val index = order.indexOf(entry.tab)
                    Column {
                        Text(entry.label, style = MaterialTheme.typography.titleMedium)
                        Row {
                            TextButton({ update(newHidden = if (entry.tab in hidden) hidden - entry.tab else hidden + entry.tab) }) {
                                Text(if (entry.tab in hidden) "Показать" else "Скрыть")
                            }
                            TextButton({ update(newPinned = if (entry.tab in pinned) pinned - entry.tab else pinned + entry.tab) }) {
                                Text(if (entry.tab in pinned) "Открепить" else "Закрепить")
                            }
                            IconButton({
                                val next = order.toMutableList()
                                next.add(index - 1, next.removeAt(index))
                                update(newOrder = next)
                            }, enabled = index > 0) { Icon(ReMeshIcons.KeyboardArrowUp, "Выше") }
                            IconButton({
                                val next = order.toMutableList()
                                next.add(index + 1, next.removeAt(index))
                                update(newOrder = next)
                            }, enabled = index < order.lastIndex) { Icon(ReMeshIcons.KeyboardArrowDown, "Ниже") }
                        }
                    }
                } else Surface(onClick = {
                    if (feedback) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    open(entry.tab)
                }, color = if (entry.tab == selected) colors.primaryContainer else colors.surfaceContainerHigh,
                    shape = MaterialTheme.shapes.large) {
                    Row(Modifier.heightIn(min = 58.dp).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(entry.icon, null, tint = colors.primary)
                        Spacer(Modifier.width(9.dp))
                        Text(entry.label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    }
                }
                }
            }
        }
    }
    if (compact) ModalBottomSheet(onDismissRequest = close, containerColor = colors.surface) {
        Column { menuContent() }
    } else AuroraOverlay(close, Alignment.TopCenter, fromTop = true) { menuContent() }
}

/** A bounded, dismissible in-app overlay. It keeps the actual screen behind it visible. */
@Composable
private fun AuroraOverlay(close: () -> Unit, alignment: Alignment, fromTop: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        SideEffect { (view.parent as? DialogWindowProvider)?.window?.setDimAmount(0f) }
        var swipeOffset by remember { mutableFloatStateOf(0f) }
        var dragging by remember { mutableStateOf(false) }
        val motion = reMeshMotionEnabled()
        val offset by animateFloatAsState(if (dragging) swipeOffset else 0f,
            animationSpec = if (dragging) snap() else reMeshTween(200, motion), label = "topMenuDrag")
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(8.dp)) {
            val limit = maxHeight
            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = if (fromTop) .20f else .10f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClickLabel = "Закрыть", onClick = close))
            Surface(Modifier.align(alignment).widthIn(max = 480.dp).fillMaxWidth().heightIn(max = limit)
                .offset { IntOffset(0, offset.roundToInt()) }.reMeshEntrance("overlay", offsetDp = if (fromTop) -24f else 16f),
                shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f)),
                shadowElevation = 8.dp) {
                Column(Modifier.heightIn(max = limit)) {
                    content()
                    if (fromTop) Box(Modifier.fillMaxWidth().height(40.dp).pointerInput(close) {
                        detectVerticalDragGestures(onDragStart = { swipeOffset = 0f; dragging = true },
                            onDragCancel = { dragging = false; swipeOffset = 0f }, onDragEnd = {
                                if (AuroraMotion.opensMenu(-swipeOffset / this.density)) close()
                                dragging = false; swipeOffset = 0f
                            }) { change, amount ->
                            swipeOffset = (swipeOffset + amount).coerceIn(-200f * this.density, 0f)
                            change.consume()
                        }
                    }.clickable(onClickLabel = "Закрыть верхнее меню", onClick = close), contentAlignment = Alignment.Center) {
                        Box(Modifier.width(36.dp).height(4.dp).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .6f), CircleShape))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AuroraQuickAppearance(viewModel: MeshMainViewModel, open: (StudioSection) -> Unit, close: () -> Unit) {
    val initial = remember(viewModel) {
        QuickGlassPreview(viewModel.glassUiEnabled.value, viewModel.classicUiEnabled.value,
            viewModel.glassOpacity.value, viewModel.uiCustomization.value)
    }
    var draft by remember { mutableStateOf(initial) }
    val amoled by viewModel.isAmoledDark.collectAsState()
    val css by viewModel.meshThemeCss.collectAsState()
    val cssOpacity = remember(css) { ru.mesh.expressive.ui.theme.MeshThemeTokens.parse(css).getOrNull()?.glassOpacity }
    val colors = MaterialTheme.colorScheme
    val highContrast = draft.options[UiOption.HIGH_CONTRAST] == 1
    fun update(next: QuickGlassPreview) {
        draft = next
        viewModel.quickGlassPreview.value = next
    }
    DisposableEffect(viewModel) { onDispose { viewModel.quickGlassPreview.value = null } }
    AuroraOverlay(close, Alignment.BottomEnd) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(ReMeshIcons.Layers, null, tint = colors.primary)
                Spacer(Modifier.width(10.dp))
                Text("Стекло и размытие", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                IconButton(close) { Icon(ReMeshIcons.Close, "Отменить изменения") }
            }
            Text("Предпросмотр прямо на открытом экране", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Полупрозрачные карточки", Modifier.weight(1f))
                Switch(draft.enabled, { update(draft.copy(enabled = it)) })
            }
            val dark = colors.background.luminance() < .4f
            val opticalAvailable = ru.mesh.expressive.ui.components.LocalFluidEffectsAllowed.current
            val mode = when {
                !draft.enabled -> "Стекло выключено."
                amoled && dark -> "В тёмном AMOLED стекло выключено."
                highContrast -> "Высокий контраст делает стекло непрозрачным."
                draft.options[UiOption.GLASS_QUALITY] == 1 || !opticalAvailable -> "Облегчённое стекло. Преломление фона приостановлено."
                android.os.Build.VERSION.SDK_INT >= 33 -> "Liquid Glass 3.0 · преломление фона"
                android.os.Build.VERSION.SDK_INT >= 31 -> "Liquid Glass 3.0 · аппаратное размытие"
                else -> "Liquid Glass 3.0 · облегчённое стекло для этой версии Android"
            }
            Text(mode, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            TextButton({
                update(draft.copy(enabled = true, opacity = .54f,
                    options = draft.options.update(UiOption.GLASS_MATERIAL, ru.mesh.expressive.ui.components.GlassMaterial.PRISM.ordinal)
                        .update(UiOption.GLASS_CARD, 0).withGlassBlurDp(8)))
            }) { Text("Aurora Prism · включить") }
            Text("Прозрачность интерфейса · ${((cssOpacity ?: draft.opacity) * 100).roundToInt()}%")
            Slider(value = cssOpacity ?: draft.opacity, onValueChange = { update(draft.copy(opacity = it)) }, valueRange = .50f..1f, enabled = draft.enabled && !highContrast && cssOpacity == null)
            if (cssOpacity != null) Text("Прозрачность задана пользовательским CSS.", style = MaterialTheme.typography.bodySmall)
            val dockAlpha = draft.options.glassAlpha(UiOption.GLASS_DOCK, cssOpacity ?: draft.opacity)
            Text("Прозрачность панели · ${(dockAlpha * 100).roundToInt()}%")
            Slider(value = dockAlpha, onValueChange = { update(draft.copy(options = draft.options.withGlassDockPercent((it * 100).roundToInt()))) }, valueRange = .50f..1f, enabled = draft.enabled && !highContrast)
            Text("Размытие оформления · ${draft.options.glassBlur} dp")
            Slider(draft.options.glassBlur.toFloat(), { update(draft.copy(options = draft.options.withGlassBlurDp(it.roundToInt()))) }, valueRange = 0f..20f, steps = 19, enabled = draft.enabled)
            Text("На поддерживаемых устройствах стекло размывает кадры видеофона. При открытом предпросмотре видна обложка.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            TextButton({ update(draft.copy(enabled = true, opacity = .65f, options = draft.options.withGlassDockPercent(78).withGlassBlurDp(12).update(UiOption.DOCK_LABELS, 3).update(UiOption.MENU_APPEARANCE, 1))) }) { Text("Пресет Aurora Motion") }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(close, Modifier.weight(1f)) { Text("Отмена") }
                Button({ viewModel.commitQuickGlass(draft); close() }, Modifier.weight(1f)) { Text("Применить") }
            }
            TextButton({ open(StudioSection.Glass) }) { Text("Открыть UI Studio") }
        }
    }
}

@Composable
internal fun AuroraAboutPanel(close: () -> Unit) {
    AuroraOverlay(close, Alignment.Center) {
        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
                Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                    Image(painterResource(ru.mesh.expressive.R.drawable.ic_launcher_foreground), null, Modifier.size(60.dp))
                }
            }
            Text("ReMesh 4.0 Aurora", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("Неофициальный клиент МЭШ", style = MaterialTheme.typography.bodyMedium)
            Text("Версия ${ru.mesh.expressive.BuildConfig.VERSION_NAME} · ${ru.mesh.expressive.BuildConfig.VERSION_CODE}", style = MaterialTheme.typography.labelLarge)
            TextButton(close) { Text("Закрыть") }
        }
    }
}
