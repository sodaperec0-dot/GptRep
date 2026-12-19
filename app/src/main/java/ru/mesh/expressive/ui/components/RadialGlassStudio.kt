package ru.mesh.expressive.ui.components

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.ui.icons.ReMeshIcons
import kotlin.math.roundToInt

internal enum class RadialDestination(val code: Int, val title: String, val icon: ImageVector) {
    HOME_STUDIO(1, "Главная", ReMeshIcons.Home),
    GLASS(2, "Стекло", ReMeshIcons.Palette),
    NOTES(3, "Заметки", ReMeshIcons.EditNote),
    MOTION(4, "Движение", ReMeshIcons.TouchApp),
    NAVIGATION(5, "Навигация", ReMeshIcons.Menu),
    SCHEDULE(6, "Расписание", ReMeshIcons.CalendarMonth),
    MARKS(7, "Оценки", ReMeshIcons.Grade),
    HOMEWORK(8, "Домашние задания", ReMeshIcons.Assignment),
    STUDIO(9, "Radial Glass Studio", ReMeshIcons.Layers),
    MODS(10, "Модификации", ReMeshIcons.Widgets);

    companion object {
        val standard = listOf(HOME_STUDIO, GLASS, NOTES, MOTION, NAVIGATION, MODS)
        val school = listOf(SCHEDULE, MARKS, HOMEWORK, NOTES)
        val styling = listOf(GLASS, MOTION, NAVIGATION, STUDIO)

        fun decode(code: Int?): List<RadialDestination> {
            if (code == null) return standard
            val decoded = List(6) { index -> (code ushr (index * 4)) and 15 }
                .mapNotNull { number -> entries.firstOrNull { it.code == number } }
                .distinct()
            return decoded.ifEmpty { standard }
        }

        fun encode(items: List<RadialDestination>): Int =
            items.distinct().take(6).foldIndexed(0) { index, code, item ->
                code or (item.code shl (4 * index))
            }
    }
}

@Composable
internal fun RadialGlassStudio(order: Int?, update: (Int?) -> Unit) {
    val items = remember(order) { RadialDestination.decode(order) }
    var preview by remember { mutableStateOf(false) }
    var simulated by remember { mutableStateOf<RadialDestination?>(null) }
    val apply: (List<RadialDestination>) -> Unit = { update(RadialDestination.encode(it)) }
    Text("Удерживайте строку, чтобы перетащить действие.", style = MaterialTheme.typography.bodyMedium)
    items.forEachIndexed { index, item ->
        key(item) {
            Row(
                Modifier.fillMaxWidth().height(54.dp).pointerInput(items, item) {
                    var drag = 0f
                    detectDragGesturesAfterLongPress(
                        onDragStart = { drag = 0f },
                        onDragEnd = {
                            val target = (index + (drag / 54.dp.toPx()).roundToInt()).coerceIn(items.indices)
                            if (target != index) apply(items.toMutableList().apply {
                                add(target, removeAt(index))
                            })
                        },
                        onDrag = { change, amount -> change.consume(); drag += amount.y }
                    )
                },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(item.icon, null)
                Text(item.title, Modifier.padding(start = 10.dp).weight(1f))
                if (index > 0) TextButton({
                    apply(items.toMutableList().apply { add(index - 1, removeAt(index)) })
                }) { Text("Выше") }
                IconButton({ apply(items - item) }, enabled = items.size > 1) {
                    Icon(ReMeshIcons.Close, "Удалить: ${item.title}")
                }
            }
        }
    }
    if (items.size < 6) {
        var add by remember { mutableStateOf(false) }
        Box {
            OutlinedButton({ add = true }) { Text("Добавить действие") }
            DropdownMenu(add, { add = false }) {
                RadialDestination.entries.filterNot(items::contains).forEach { item ->
                    DropdownMenuItem(text = { Text(item.title) }, onClick = {
                        apply(items + item)
                        add = false
                    })
                }
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton({ apply(RadialDestination.school) }) { Text("Учёба") }
        TextButton({ apply(RadialDestination.styling) }) { Text("Оформление") }
        TextButton({ update(null) }) { Text("Сбросить") }
    }
    FilledTonalButton({ preview = true }) { Text("Предпросмотр меню") }
    simulated?.let { Text("Выбрано: ${it.title}", style = MaterialTheme.typography.bodyMedium) }
    if (preview) RadialActionsDialog(
        items.map { item -> RadialAction(item.title, item.icon) { simulated = item } },
        close = { preview = false },
        configurable = true
    )
}
