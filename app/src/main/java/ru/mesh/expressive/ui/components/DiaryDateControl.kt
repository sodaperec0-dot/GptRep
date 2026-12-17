package ru.mesh.expressive.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.util.pickerDate
import ru.mesh.expressive.util.pickerMillis
import ru.mesh.expressive.util.pickerYears
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val month = DateTimeFormatter.ofPattern("LLLL yyyy", Locale.forLanguageTag("ru"))
private val compactDay = DateTimeFormatter.ofPattern("dd.MM.yyyy")
private val compactMonth = DateTimeFormatter.ofPattern("LLL yyyy", Locale.forLanguageTag("ru"))
private val exactDay = DateTimeFormatter.ofPattern("EEE, d MMMM yyyy", Locale.forLanguageTag("ru"))

/** Relative movement and a direct calendar jump share the same LocalDate identity. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DiaryDateControl(
    date: LocalDate, weeks: Boolean, move: (Long) -> Unit, onPick: (LocalDate) -> Unit
) {
    var calendar by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val compact = LocalDensity.current.fontScale > 1.2f
    val longTitle = date.format(if (weeks) month else exactDay).replaceFirstChar { it.titlecase() }
    val title = if (compact) date.format(if (weeks) compactMonth else compactDay)
        .replaceFirstChar { it.titlecase() } else longTitle
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ move(-1) }) {
            Icon(ReMeshIcons.ChevronLeft, if (weeks) "Предыдущая неделя" else "Предыдущий день")
        }
        Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClickLabel = "Выбрать дату") { calendar = true }
            .padding(horizontal = 4.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            Icon(ReMeshIcons.CalendarMonth, null, Modifier.size(21.dp), tint = colors.onSurface)
            Text(title,
                Modifier.weight(1f, fill = false).semantics { if (compact) contentDescription = longTitle }, style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        }
        IconButton({ move(1) }) {
            Icon(ReMeshIcons.ChevronRight, if (weeks) "Следующая неделя" else "Следующий день")
        }
    }
    if (calendar) {
        val picker = rememberDatePickerState(
            initialSelectedDateMillis = date.takeIf { it.year in pickerYears }?.pickerMillis(),
            yearRange = pickerYears
        )
        val selected = pickerDate(picker.selectedDateMillis)
        DatePickerDialog(
            onDismissRequest = { calendar = false },
            confirmButton = {
                MeshTextButton({ selected?.let(onPick); calendar = false }, enabled = selected != null) {
                    Text("Выбрать")
                }
            },
            dismissButton = { MeshTextButton({ calendar = false }) { Text("Отмена") } }
        ) { DatePicker(state = picker, title = null, headline = null) }
    }
}
