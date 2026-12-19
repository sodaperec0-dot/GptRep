package ru.mesh.expressive.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.data.model.LessonScheduleItem
import ru.mesh.expressive.shared.gradeWeightSuperscript
import ru.mesh.expressive.ui.components.*
import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.util.LessonScore
import ru.mesh.expressive.util.displayScore
import ru.mesh.expressive.util.roomLabel

/** Home, preparation and both day views share the same lesson and attendance presentation. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun LessonCard(
    lesson: LessonScheduleItem, isCompact: Boolean = false, emphasized: Boolean = false,
    elapsed: Float? = null, showTime: Boolean = true, preparation: Boolean = false,
    onClick: ((Offset?) -> Unit)? = null
) {
    val view = LocalView.current
    val clipboard = LocalClipboardManager.current
    val originAnchor = remember(lesson.id) { OriginAnchor() }
    var radialOpen by remember(lesson.id) { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val range = listOf(lesson.startTime, lesson.endTime).filter(String::isNotBlank).joinToString("–")
    val room = lesson.roomLabel().takeIf { lesson.room.isNotBlank() && lesson.room != "—" }
    if (radialOpen && onClick != null) {
        fun copy(value: String) = clipboard.setText(AnnotatedString(value))
        val actions = buildList {
            add(RadialAction("Об уроке", ReMeshIcons.Info) { onClick(originAnchor.topLeftOnScreen(view)) })
            add(RadialAction("Копировать урок", ReMeshIcons.ContentCopy) {
                copy(listOfNotNull(lesson.subject, range, room).filter(String::isNotBlank).joinToString(" · "))
            })
            if (lesson.teacherName.isNotBlank()) add(RadialAction("Копировать ФИО", ReMeshIcons.Person) {
                copy(lesson.teacherName)
            })
            if (!lesson.homework.isNullOrBlank()) add(RadialAction("Копировать ДЗ", ReMeshIcons.Assignment) {
                copy(lesson.homework)
            })
        }
        RadialActionsDialog(actions, { radialOpen = false })
    }
    val colors = MaterialTheme.colorScheme
    val active = elapsed != null
    val fill = if (active) colors.primaryContainer else colors.surfaceContainerLow
    val ink = if (active) colors.onPrimaryContainer else colors.onSurface
    val secondary = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant
    val shape = meshCardShape()
    val click = if (onClick == null) Modifier else Modifier.reMeshPress(interaction, .982f, shape, colors.primary)
        .combinedClickable(interactionSource = interaction, indication = null, role = Role.Button,
            onClickLabel = "Открыть урок", onClick = { onClick(originAnchor.topLeftOnScreen(view)) },
            onLongClickLabel = "Действия с уроком", onLongClick = { radialOpen = true })
    val inset = when {
        isCompact -> 11.dp
        emphasized -> 20.dp
        else -> 15.dp
    }
    MeshCard(Modifier.fillMaxWidth().clip(shape).then(click), shape = shape, containerColor = fill) {
        Column(Modifier.fillMaxWidth().padding(inset),
            verticalArrangement = Arrangement.spacedBy(if (isCompact) 5.dp else 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(shape = CircleShape,
                    color = if (active) colors.primary else colors.surfaceContainerHigh,
                    contentColor = if (active) colors.onPrimary else colors.onSurface) {
                    Box(Modifier.defaultMinSize(if (isCompact) 25.dp else 31.dp, if (isCompact) 25.dp else 31.dp)
                        .padding(horizontal = 5.dp, vertical = 3.dp), contentAlignment = Alignment.Center) {
                        Text(lesson.lessonNumber.toString(), fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelLarge)
                    }
                }
                Text(lesson.subject.ifBlank { "Урок" }, Modifier.weight(1f).onGloballyPositioned {
                    originAnchor.coordinates = it
                }, style = when {
                    emphasized -> MaterialTheme.typography.titleLarge
                    isCompact -> MaterialTheme.typography.titleSmall
                    else -> MaterialTheme.typography.titleMedium
                }, color = ink, fontWeight = FontWeight.Bold)
            }
            val score = lesson.displayScore()
            if ((showTime && range.isNotBlank()) || room != null || score != null || active) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    val center = Modifier.align(Alignment.CenterVertically)
                    val style = if (isCompact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium
                    if (showTime && range.isNotBlank()) {
                        Text(range, center, style = style.copy(fontFeatureSettings = "tnum"), color = secondary)
                    }
                    if (room != null) Text(room, center, style = style, fontWeight = FontWeight.SemiBold, color = secondary)
                    if (active) Surface(center, color = colors.primary, contentColor = colors.onPrimary, shape = MaterialTheme.shapes.small) {
                        Text("Идёт сейчас", Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelMedium)
                    }
                    if (score != null) LessonScoreBadge(score, lesson.markWeight, center)
                }
            }
            if (preparation && lesson.teacherName.isNotBlank()) {
                Text(lesson.teacherName, style = MaterialTheme.typography.bodySmall, color = secondary)
            }
            LessonStatusBadges(lesson)
            if (!preparation && !lesson.homework.isNullOrBlank()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Icon(ReMeshIcons.EditNote, "Домашнее задание", Modifier.size(17.dp), tint = secondary)
                    Text(lesson.homework, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                        maxLines = if (isCompact) 2 else Int.MAX_VALUE, color = secondary, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (elapsed != null) {
            val smoothElapsed by animateReMeshProgress(elapsed, label = "lessonElapsed")
            LinearProgressIndicator(progress = { smoothElapsed }, Modifier.fillMaxWidth().height(4.dp),
                color = colors.primary, trackColor = ink.copy(alpha = .12f))
        }
    }
}

@Composable
private fun LessonScoreBadge(score: LessonScore, weight: Double, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val superscript = gradeWeightSuperscript(weight)
    val name = if (score.point) "Точка" else "Оценка"
    val description = "$name ${score.text}" + if (superscript.isEmpty()) "" else ", вес ${weight.toString().removeSuffix(".0")}"
    Surface(modifier.clearAndSetSemantics { contentDescription = description },
        shape = MaterialTheme.shapes.small, color = if (score.point) colors.tertiaryContainer else colors.secondaryContainer,
        contentColor = if (score.point) colors.onTertiaryContainer else colors.onSecondaryContainer) {
        Text("$name ${score.text}$superscript", Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
    }
}
