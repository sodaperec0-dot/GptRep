package ru.mesh.expressive.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.data.model.LessonScheduleItem
import ru.mesh.expressive.ui.components.MeshCard
import ru.mesh.expressive.ui.components.MeshTextButton
import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.ui.theme.AppColorRole
import ru.mesh.expressive.ui.theme.normalizeHex
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun AppearancePreview() {
    val colors = MaterialTheme.colorScheme
    MeshCard(Modifier.fillMaxWidth(), containerColor = colors.primaryContainer) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Предпросмотр", style = MaterialTheme.typography.labelMedium)
            Surface(shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerLow) {
                Column(Modifier.padding(10.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("09:30 · Физика", style = MaterialTheme.typography.titleSmall)
                    LessonStatusBadges(LessonScheduleItem(isReplacement = true))
                }
            }
            Surface(shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerHigh) {
                Row(Modifier.padding(10.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Сдать сегодня", style = MaterialTheme.typography.bodySmall)
                    Text("5", style = MaterialTheme.typography.titleMedium, color = colors.primary)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Surface(shape = MaterialTheme.shapes.small, color = colors.primary) {
                    Icon(ReMeshIcons.Home, "Главная", Modifier.padding(7.dp).size(20.dp))
                }
                Icon(ReMeshIcons.Schedule, "Уроки", Modifier.padding(7.dp).size(20.dp))
                Icon(ReMeshIcons.Grade, "Оценки", Modifier.padding(7.dp).size(20.dp))
            }
        }
    }
}

@Composable
internal fun HexColorDialog(role: AppColorRole, current: Color, onSave: (String?) -> Unit, onDismiss: () -> Unit) {
    val initial = remember(current) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(current.toArgb(), it) }
    }
    var hue by rememberSaveable { mutableFloatStateOf(initial[0]) }
    var saturation by rememberSaveable { mutableFloatStateOf(initial[1]) }
    var brightness by rememberSaveable { mutableFloatStateOf(initial[2]) }
    var input by rememberSaveable { mutableStateOf(current.toHex()) }
    val wheel = remember { Brush.sweepGradient((0..12).map { Color.hsv((it * 30).toFloat() % 360, 1f, 1f) }) }
    val chosen = Color.hsv(hue, saturation, brightness)
    fun pick(position: Offset, center: Offset) {
        val delta = position - center
        hue = ((Math.toDegrees(atan2(delta.y.toDouble(), delta.x.toDouble())) + 360.0) % 360.0).toFloat().coerceAtMost(359.99f)
        if (saturation < .04f) saturation = .75f
        if (brightness < .1f) brightness = .8f
        input = Color.hsv(hue, saturation, brightness).toHex()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(role.title) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Canvas(Modifier.size(135.dp)
                    .pointerInput(Unit) {
                        detectTapGestures { pick(it, Offset(size.width / 2f, size.height / 2f)) }
                    }.pointerInput(Unit) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            pick(change.position, Offset(size.width / 2f, size.height / 2f))
                        }
                    }) {
                    val radius = size.minDimension / 2 - 10.dp.toPx()
                    drawCircle(wheel, radius, style = Stroke(16.dp.toPx()))
                    drawCircle(chosen, radius * .61f)
                    val angle = Math.toRadians(hue.toDouble())
                    val handle = center + Offset(cos(angle).toFloat(), sin(angle).toFloat()) * radius
                    drawCircle(Color.Black, 8.dp.toPx(), handle)
                    drawCircle(Color.White, 6.dp.toPx(), handle)
                }
                Text("Насыщенность", Modifier.fillMaxWidth(), style = MaterialTheme.typography.labelMedium)
                Slider(saturation, { saturation = it; input = Color.hsv(hue, it, brightness).toHex() })
                Text("Яркость", Modifier.fillMaxWidth(), style = MaterialTheme.typography.labelMedium)
                Slider(brightness, { brightness = it; input = Color.hsv(hue, saturation, it).toHex() })
                OutlinedTextField(
                    value = input, onValueChange = { next ->
                        if (next.length <= 7) {
                            input = next
                            normalizeHex(next)?.let { hex ->
                                val hsv = FloatArray(3)
                                android.graphics.Color.colorToHSV((0xFF000000L or hex.toLong(16)).toInt(), hsv)
                                hue = hsv[0]; saturation = hsv[1]; brightness = hsv[2]
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("HEX") }, isError = normalizeHex(input) == null
                )
            }
        },
        confirmButton = {
            MeshTextButton(enabled = normalizeHex(input) != null, onClick = { onSave(input) }) { Text("Применить") }
        },
        dismissButton = { MeshTextButton(onClick = { onSave(null) }) { Text("По теме") } }
    )
}

private fun Color.toHex(): String = "#%06X".format(Locale.ROOT, toArgb() and 0xFFFFFF)
