package ru.mesh.expressive.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.animation.core.animateFloatAsState
import ru.mesh.expressive.ui.components.reMeshMotionEnabled
import ru.mesh.expressive.ui.components.reMeshTween
import ru.mesh.expressive.ui.components.LocalHapticFeedbackEnabled
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.style.TextOverflow
import ru.mesh.expressive.ui.theme.LocalUiCustomization
import ru.mesh.expressive.ui.theme.UiOption
import ru.mesh.expressive.ui.theme.readableOn
import ru.mesh.expressive.ui.layout.DashboardBlockStyle
import ru.mesh.expressive.ui.theme.AppColorRole
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.ui.layout.DashboardLayout

private val layoutLabels = mapOf(
    "RECENT_MARKS" to "Последние оценки", "DAY" to "Сводка дня", "SUMMARY" to "Средний балл и задания", "SCHEDULE" to "Расписание",
    "HOMEWORK" to "Домашние задания", "SERVICES" to "Школьные сервисы", "VACATIONS" to "Каникулы"
)
private val blockIcons = mapOf(
    "RECENT_MARKS" to ReMeshIcons.Grade, "DAY" to ReMeshIcons.Home, "SUMMARY" to ReMeshIcons.Grade, "SCHEDULE" to ReMeshIcons.CalendarMonth,
    "HOMEWORK" to ReMeshIcons.EditNote, "SERVICES" to ReMeshIcons.Layers, "VACATIONS" to ReMeshIcons.Widgets
)

private val dashboardDraftSaver = Saver<DashboardLayout, String>(
    save = { it.encode() },
    restore = { DashboardLayout.decode(it) }
)

@Composable
internal fun DashboardLayoutEditor(encoded: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    val original = remember(encoded) { DashboardLayout.decode(encoded) }
    var draft by rememberSaveable(encoded, stateSaver = dashboardDraftSaver) { mutableStateOf(original) }
    var confirmClose by rememberSaveable(encoded) { mutableStateOf(false) }
    var studio by rememberSaveable { mutableStateOf(false) }
    var editingStyle by rememberSaveable { mutableStateOf<String?>(null) }
    var hexOpen by rememberSaveable { mutableStateOf(false) }
    var dragging by remember { mutableStateOf<String?>(null) }
    var translation by remember { mutableFloatStateOf(0f) }
    val cardHeight = 96.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    val rowHeight = with(LocalDensity.current) { (cardHeight + 8.dp).toPx() }
    val contrast = LocalUiCustomization.current[UiOption.HIGH_CONTRAST] == 1
    val colors = MaterialTheme.colorScheme
    val motion = reMeshMotionEnabled()
    val haptic = LocalHapticFeedback.current
    val feedback = LocalHapticFeedbackEnabled.current
    fun save() {
        onSave(draft.encode())
        onDismiss()
    }
    fun close() {
        if (draft != original) confirmClose = true else onDismiss()
    }
    AuroraEditor("Моя главная", ::close, actions = {
        TextButton(::save) { Text("Сохранить") }
    }) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Ручная раскладка", style = MaterialTheme.typography.headlineSmall)
            Text("Карточки появятся на главной в режиме «Вручную». Режим «По времени» сохранит свой порядок.",
                color = colors.onSurfaceVariant)
            Text("Удерживай ручку справа, чтобы переставить карточку.", color = colors.onSurfaceVariant)
            draft.order.filter { it in draft.visible }.forEach { id ->
                key(id) {
                    val active = dragging == id
                    val style = draft.style(id)
                    val lift by animateFloatAsState(if (active) 1.025f else 1f, reMeshTween(190, motion), label = "cardLift")
                    val preview = when {
                        active -> colors.primaryContainer
                        style?.rgb != null -> Color(0xFF000000 or requireNotNull(style.rgb).toLong())
                            .copy(alpha = if (contrast) 1f else style.opacity / 100f)
                            .compositeOver(colors.background)
                        else -> colors.surfaceContainerLow
                    }
                    val ink = readableOn(preview)
                    val action = if (active || style?.rgb != null || contrast) ink else colors.primary
                    Surface(Modifier.fillMaxWidth().height(cardHeight).zIndex(if (active) 1f else 0f)
                        .graphicsLayer { if (active) translationY = translation; scaleX = lift; scaleY = lift },
                        shape = MaterialTheme.shapes.large, color = preview, contentColor = ink,
                        border = BorderStroke(1.dp, colors.outlineVariant)) {
                        Row(Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(blockIcons.getValue(id), null, tint = action)
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                Text(layoutLabels.getValue(id), style = MaterialTheme.typography.titleMedium,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                TextButton({ draft = draft.resize(id) }, contentPadding = PaddingValues(0.dp),
                                    colors = ButtonDefaults.textButtonColors(contentColor = action)) {
                                    Text(listOf("Компактный", "Обычный", "Крупный")[draft.size(id)])
                                }
                            }
                            var options by remember { mutableStateOf(false) }
                            Box(Modifier.size(48.dp).pointerInput(id, rowHeight, feedback) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { dragging = id; translation = 0f; if (feedback) haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                                    onDragCancel = { dragging = null; translation = 0f },
                                    onDragEnd = {
                                        val visible = draft.order.filter { it in draft.visible }
                                        val index = visible.indexOf(id)
                                        if (index >= 0 && visible.isNotEmpty()) {
                                            val target = (index + (translation / rowHeight).roundToInt()).coerceIn(visible.indices)
                                            draft = draft.moveTo(id, visible[target])
                                            if (target != index && feedback) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        dragging = null
                                        translation = 0f
                                    },
                                    onDrag = { change, delta -> change.consume(); translation += delta.y }
                                )
                            }, contentAlignment = Alignment.Center) {
                                IconButton({ options = true }) { Icon(ReMeshIcons.MoreHoriz,
                                    "Действия карточки «${layoutLabels.getValue(id)}»", tint = ink) }
                                DropdownMenu(options, { options = false }) {
                                    DropdownMenuItem(text = { Text("Оформить карточку") }, onClick = {
                                        editingStyle = id; options = false
                                    })
                                    DropdownMenuItem(text = { Text("Скрыть карточку") }, onClick = {
                                        draft = draft.toggle(id); options = false
                                    })
                                    val visible = draft.order.filter { it in draft.visible }
                                    val index = visible.indexOf(id)
                                    DropdownMenuItem(text = { Text("Переместить выше") }, enabled = index > 0, onClick = {
                                        draft = draft.moveTo(id, visible[index - 1]); options = false
                                    })
                                    DropdownMenuItem(text = { Text("Переместить ниже") }, enabled = index < visible.lastIndex, onClick = {
                                        draft = draft.moveTo(id, visible[index + 1]); options = false
                                    })
                                }
                            }
                        }
                    }
                }
            }
            val hidden = draft.order.filterNot { it in draft.visible }
            if (hidden.isNotEmpty()) {
                Text("Каталог карточек", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
                hidden.forEach { id ->
                    OutlinedButton({ draft = draft.toggle(id) }, Modifier.fillMaxWidth()) {
                        Icon(blockIcons.getValue(id), null)
                        Spacer(Modifier.width(8.dp))
                        Text(layoutLabels.getValue(id), Modifier.weight(1f))
                        Icon(ReMeshIcons.Add, null)
                    }
                }
            }
            TextButton({ draft = DashboardLayout.decode("") }) { Text("Сбросить композицию") }
            TextButton({ studio = true }) { Text("Настроить системные виджеты Android") }
        }
    }
    if (confirmClose) AlertDialog(
        onDismissRequest = { confirmClose = false },
        title = { Text("Сохранить раскладку?") },
        text = { Text("Если выйти без сохранения, изменения карточек будут потеряны.") },
        confirmButton = { TextButton(::save) { Text("Сохранить") } },
        dismissButton = { TextButton(onDismiss) { Text("Выйти без сохранения") } }
    )
    if (studio) WidgetStudio { studio = false }
    editingStyle?.let { id ->
        val style = draft.style(id) ?: DashboardBlockStyle()
        AlertDialog(onDismissRequest = { editingStyle = null }, title = { Text(layoutLabels.getValue(id)) },
            text = {
                Column {
                    TextButton({ hexOpen = true }) { Text("Цвет карточки · HEX") }
                    Text("Плотность · ${style.opacity}%")
                    Slider(style.opacity.toFloat(), { draft = draft.customize(id, style.copy(opacity = it.roundToInt())) },
                        valueRange = 50f..100f)
                    TextButton({ draft = draft.customize(id, null) }) { Text("Цвет и плотность по теме") }
                }
            },
            confirmButton = { TextButton({ editingStyle = null }) { Text("Готово") } })
        if (hexOpen) HexColorDialog(AppColorRole.SURFACE,
            style.rgb?.let { Color(0xFF000000 or it.toLong()) } ?: colors.surfaceContainerLow,
            onSave = { color ->
                draft = draft.customize(id, style.copy(rgb = color?.removePrefix("#")?.toIntOrNull(16)))
                hexOpen = false
            }, onDismiss = { hexOpen = false })
    }
}
