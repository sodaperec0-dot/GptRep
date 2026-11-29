package ru.mesh.expressive.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.ui.components.MeshTextButton
import ru.mesh.expressive.ui.theme.UiOption
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel

@Composable
internal fun UiCustomizationDialog(viewModel: MeshMainViewModel, close: () -> Unit) {
    val spec by viewModel.uiCustomization.collectAsState()
    val groups = listOf(
        "Оформление" to listOf(UiOption.ACCENT, UiOption.CORNERS, UiOption.OUTLINE, UiOption.TEXT_SCALE, UiOption.DENSITY),
        "Навигация" to listOf(UiOption.DOCK_LABELS, UiOption.DOCK_SWIPE, UiOption.DOCK_APPEARANCE),
        "Liquid Glass" to listOf(UiOption.GLASS_MOTION, UiOption.GLASS_STRENGTH),
        "Вид деталей" to listOf(UiOption.LESSON_DETAIL, UiOption.HOMEWORK_DETAIL, UiOption.MARK_DETAIL),
        "Учёба и виджет" to listOf(UiOption.HOMEWORK_START, UiOption.WIDGET_ROOM, UiOption.WIDGET_STYLE)
    )
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Кастомизация") },
        text = {
            LazyColumn(Modifier.heightIn(max = 500.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
}
