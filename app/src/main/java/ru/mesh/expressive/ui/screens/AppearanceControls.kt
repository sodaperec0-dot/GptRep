package ru.mesh.expressive.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import ru.mesh.expressive.ui.components.meshGlassBackdrop
import ru.mesh.expressive.ui.components.LocalAuroraBackdrop
import ru.mesh.expressive.ui.components.auroraBackdropSource
import ru.mesh.expressive.ui.components.auroraGlass
import ru.mesh.expressive.ui.components.rememberAuroraBackdrop
import ru.mesh.expressive.ui.theme.LocalMeshGlass
import ru.mesh.expressive.ui.theme.LocalMeshGlassOpacity
import ru.mesh.expressive.ui.theme.LocalUiCustomization
import ru.mesh.expressive.ui.theme.UiOption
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
import androidx.compose.ui.graphics.luminance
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
    val glass = LocalMeshGlass.current
    val options = LocalUiCustomization.current
    val context = LocalContext.current
    val backdrop = rememberAuroraBackdrop(glass && options[UiOption.GLASS_QUALITY] != 1)
    Box(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).background(colors.background)) {
        Box(Modifier.matchParentSize().auroraBackdropSource(backdrop)) {
            if (glass) Box(Modifier.matchParentSize().meshGlassBackdrop(false, options.glassSpeed, options.glassStrength))
            val wallpaper = AuroraWallpaperStore.read(context, "app")
            val sampled = if (glass && wallpaper.name.isBlank() && wallpaper.preset.isBlank()) {
                wallpaper.copy(preset = "waves", dim = if (colors.background.luminance() < .4f) .32f else .09f)
            } else wallpaper
            AuroraWallpaper(sampled, Modifier.matchParentSize(), focused = false)
            if (glass && colors.background.luminance() >= .4f) {
                Box(Modifier.matchParentSize().background(colors.background.copy(alpha = .46f)))
            }
        }
        CompositionLocalProvider(LocalAuroraBackdrop provides backdrop) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Предпросмотр · пример данных", style = MaterialTheme.typography.labelMedium, color = colors.onBackground)
            Text("Вторник, 8 декабря", style = MaterialTheme.typography.bodySmall, color = colors.onBackground)
            Text("Привет!", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = colors.onBackground)
            MeshCard(Modifier.fillMaxWidth(), level = ru.mesh.expressive.ui.components.MeshCardLevel.FEATURED) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Следующий урок · 10:20", style = MaterialTheme.typography.labelMedium)
                    Text("Математика", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Кабинет 304 · 45 минут", style = MaterialTheme.typography.bodySmall)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Средний балл" to "4,65", "Задания" to "3").forEach { (label, value) ->
                    MeshCard(Modifier.weight(1f)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(label, style = MaterialTheme.typography.labelMedium)
                            Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            Text("Последние оценки", style = MaterialTheme.typography.titleMedium, color = colors.onBackground)
            MeshCard(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Алгебра"); Text("5", fontWeight = FontWeight.Bold)
                }
            }
            val dockShape = MaterialTheme.shapes.extraLarge
            Surface(shape = dockShape, modifier = Modifier.auroraGlass(dockShape),
                color = colors.background.copy(alpha = if(glass) options.glassAlpha(UiOption.GLASS_DOCK, LocalMeshGlassOpacity.current) else 1f),
                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .4f))) {
                Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    listOf(ReMeshIcons.Home, ReMeshIcons.Schedule, ReMeshIcons.Grade, ReMeshIcons.MoreHoriz).forEachIndexed { index, icon ->
                        Icon(icon, null, Modifier.size(22.dp), tint = if(index == 0) colors.primary else colors.onBackground)
                    }
                }
            }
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
