package ru.mesh.expressive.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.runtime.saveable.rememberSaveable
import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.ui.theme.AppColorRole
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.ui.components.MeshTextButton
import ru.mesh.expressive.ui.theme.UiOption
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel

@Composable
internal fun UiCustomizationDialog(viewModel: MeshMainViewModel, close: () -> Unit) {
    val spec by viewModel.uiCustomization.collectAsState()
    val presets by viewModel.appearancePresets.collectAsState()
    var colorRole by rememberSaveable { mutableStateOf<AppColorRole?>(null) }
    var presetName by rememberSaveable { mutableStateOf<String?>(null) }
    val groups = listOf(
        "Оформление" to listOf(UiOption.BOOK_STYLE, UiOption.HIGH_CONTRAST, UiOption.ACCENT, UiOption.CORNERS, UiOption.OUTLINE, UiOption.TEXT_SCALE, UiOption.DENSITY),
        "Навигация" to listOf(UiOption.DOCK_LABELS, UiOption.DOCK_SWIPE, UiOption.DOCK_APPEARANCE),
        "Liquid Glass" to listOf(UiOption.GLASS_MOTION, UiOption.GLASS_STRENGTH),
        "Вид деталей" to listOf(UiOption.LESSON_DETAIL, UiOption.HOMEWORK_DETAIL, UiOption.MARK_DETAIL),
        "Учёба и виджет" to listOf(UiOption.SCHEDULE_VIEW, UiOption.WEEKLY_MARK_STYLE, UiOption.HOMEWORK_START, UiOption.WIDGET_ROOM, UiOption.WIDGET_STYLE)
    )
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Кастомизация") },
        text = {
            LazyColumn(Modifier.heightIn(max = 500.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                item(key = "appearance_preview") { AppearancePreview() }
                item(key = "custom_colors") {
                    Column {
                        Text("Свои цвета", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 10.dp))
                        val colors = MaterialTheme.colorScheme
                        AppColorRole.entries.forEach { role ->
                            val current = when (role) {
                                AppColorRole.PRIMARY -> colors.primary
                                AppColorRole.SECONDARY -> colors.secondary
                                AppColorRole.BACKGROUND -> colors.background
                                AppColorRole.SURFACE -> colors.surface
                            }
                            MeshTextButton(onClick = { colorRole = role }, modifier = Modifier.fillMaxWidth()) {
                                Surface(color = current, shape = MaterialTheme.shapes.small, modifier = Modifier.size(20.dp)) {}
                                Spacer(Modifier.width(10.dp))
                                Text(role.title, Modifier.weight(1f))
                            }
                        }
                    }
                }
                item(key = "saved_presets") {
                    Column {
                        Text("Мои пресеты", style = MaterialTheme.typography.titleMedium)
                        presets.forEach { preset ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                MeshTextButton(onClick = { viewModel.applyAppearancePreset(preset) }, modifier = Modifier.weight(1f)) {
                                    Text(preset.name, Modifier.fillMaxWidth())
                                }
                                IconButton(onClick = { viewModel.removeAppearancePreset(preset.name) }) {
                                    Icon(ReMeshIcons.Delete, "Удалить пресет ${preset.name}")
                                }
                            }
                        }
                        MeshTextButton(onClick = { presetName = "" }) { Text("Сохранить текущий пресет") }
                    }
                }
                groups.forEach { (title, options) ->
                    item {
                        Text(title, style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 10.dp))
                    }
                    options.forEach { option ->
                        item(key = option.name) {
                            var expanded by remember { mutableStateOf(false) }
                            Box(Modifier.fillMaxWidth()) {
                                TextButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.fillMaxWidth()) {
                                        Text(option.title, style = MaterialTheme.typography.titleSmall)
                                        Text(option.choices[spec[option]], style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                DropdownMenu(expanded, { expanded = false }) {
                                    option.choices.forEachIndexed { index, label ->
                                        DropdownMenuItem(text = { Text(label) }, onClick = {
                                            viewModel.setUiCustomization(spec.update(option, index))
                                            expanded = false
                                        })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = { MeshTextButton(onClick = { viewModel.setUiCustomization(ru.mesh.expressive.ui.theme.UiCustomization()) }) { Text("Сбросить") } },
        confirmButton = { MeshTextButton(onClick = close) { Text("Готово") } }
    )
    colorRole?.let { role ->
        val colors = MaterialTheme.colorScheme
        val initial = when (role) {
            AppColorRole.PRIMARY -> colors.primary
            AppColorRole.SECONDARY -> colors.secondary
            AppColorRole.BACKGROUND -> colors.background
            AppColorRole.SURFACE -> colors.surface
        }
        HexColorDialog(role, initial, onSave = { hex ->
            viewModel.setUiCustomization(spec.withColor(role, hex))
            colorRole = null
        }, onDismiss = { colorRole = null })
    }
    presetName?.let { name ->
        AlertDialog(
            onDismissRequest = { presetName = null },
            title = { Text("Сохранить оформление") },
            text = {
                OutlinedTextField(value = name, onValueChange = { presetName = it.take(32) }, singleLine = true,
                    label = { Text("Название пресета") })
            },
            confirmButton = {
                MeshTextButton(enabled = name.isNotBlank(), onClick = {
                    viewModel.saveAppearancePreset(name)
                    presetName = null
                }) { Text("Сохранить") }
            },
            dismissButton = { MeshTextButton(onClick = { presetName = null }) { Text("Отмена") } }
        )
    }

}
