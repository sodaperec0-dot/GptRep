package ru.mesh.expressive.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.data.model.LessonScheduleItem
import ru.mesh.expressive.ui.components.*
import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.util.ScheduleDay
import ru.mesh.expressive.util.roomLabel
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val weekdayCaption = DateTimeFormatter.ofPattern("EEE, d MMMM", Locale.forLanguageTag("ru"))
private val shortWeekday = DateTimeFormatter.ofPattern("EE", Locale.forLanguageTag("ru"))

/** On a small display the strip scrolls to the selected date instead of shrinking hit targets. */
@Composable
internal fun WeekStrip(
    page: List<ScheduleDay>, selected: LocalDate, today: LocalDate, loading: Boolean, onDay: (LocalDate) -> Unit
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val feedback = LocalHapticFeedbackEnabled.current
    val scroll = rememberScrollState()
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    if (page.isEmpty()) return
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 2.dp
        val minimum = maxOf(48.dp, (33f * density.fontScale).dp)
        val cell = maxOf(minimum, (maxWidth - gap * (page.size - 1)) / page.size)
        val center = (maxWidth - cell) / 2
        LaunchedEffect(page.map { it.date }, selected, cell, maxWidth) {
            val index = page.indexOfFirst { it.date == selected }.coerceAtLeast(0)
            scroll.scrollTo(with(density) { ((cell + gap) * index - center).roundToPx().coerceAtLeast(0) })
        }
        Row(Modifier.horizontalScroll(scroll).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(gap)) {
            page.forEach { day ->
                val chosen = day.date == selected
                val current = day.date == today
                val fill = when {
                    chosen -> colors.primary
                    current -> colors.primaryContainer
                    else -> colors.surfaceContainerHigh
                }
                val ink = when {
                    chosen -> colors.onPrimary
                    current -> colors.onPrimaryContainer
                    else -> colors.onSurface
                }
                val spoken = listOfNotNull("Сегодня".takeIf { current }, day.date.format(weekdayCaption),
                    day.description(loading), "Замен · ${day.replacements}".takeIf { day.replacements > 0 })
                    .joinToString(". ")
                Column(Modifier.width(cell).clip(shape).background(fill)
                    .selectable(chosen, role = Role.Tab, onClick = {
                        if (!chosen) {
                            if (feedback) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDay(day.date)
                        }
                    }).clearAndSetSemantics { contentDescription = spoken }
                    .padding(vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(day.date.format(shortWeekday).replaceFirstChar { it.titlecase() },
                        color = ink, style = MaterialTheme.typography.labelMedium)
                    Text(day.date.dayOfMonth.toString(), color = ink, style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold)
                    Box(Modifier.height(maxOf(14.dp, (14f * density.fontScale).dp)), contentAlignment = Alignment.Center) {
                        when {
                            day.replacements > 0 -> Icon(ReMeshIcons.Sync, null, Modifier.size(14.dp), tint = ink)
                            !day.known && day.lessons.isEmpty() -> Text("?", style = MaterialTheme.typography.labelSmall, color = ink)
                            else -> Box(Modifier.size(5.dp).background(if (day.lessonCount > 0) ink else Color.Transparent, CircleShape))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun WeekDayCard(
    day: ScheduleDay, today: LocalDate, selected: LocalDate, loading: Boolean,
    onDay: (LocalDate) -> Unit, onOpen: (LessonScheduleItem) -> Unit, modifier: Modifier
) {
    val colors = MaterialTheme.colorScheme
    val current = day.date == today
    val selectedDay = selected == day.date
    val ink = if (selectedDay) colors.onPrimaryContainer else colors.onSurface
    val caption = day.date.format(weekdayCaption).replaceFirstChar { it.titlecase() }
    MeshCard(modifier, containerColor = if (selectedDay) colors.primaryContainer else colors.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(MaterialTheme.shapes.small)
                .clickable(role = Role.Button, onClickLabel = "Открыть день") { onDay(day.date) }
                .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (current) "Сегодня · $caption" else caption, style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold, color = ink)
                    Text(day.description(loading), style = MaterialTheme.typography.bodySmall, color = ink)
                }
                Icon(ReMeshIcons.ChevronRight, null, tint = ink)
            }
            for (lesson in day.lessons) {
                HorizontalDivider(color = ink.copy(alpha = .12f))
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(MaterialTheme.shapes.small)
                    .clickable(role = Role.Button) { onOpen(lesson) }
                    .padding(horizontal = 4.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(lesson.startTime.ifBlank { "—" }, color = ink,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(lesson.subject.ifBlank { "Урок" }, color = ink, style = MaterialTheme.typography.titleSmall)
                        if (!lesson.isCanceled && lesson.room.isNotBlank() && lesson.room != "—") {
                            Text(lesson.roomLabel(), color = ink, style = MaterialTheme.typography.bodySmall)
                        }
                        LessonStatusBadges(lesson, showChanges = false)
                    }
                }
            }
        }
    }
}
