package ru.mesh.expressive.ui.screens

import ru.mesh.expressive.ui.components.reMeshEntrance
import ru.mesh.expressive.ui.components.reMeshMotionEnabled
import ru.mesh.expressive.ui.components.reMeshTween
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState

import ru.mesh.expressive.data.model.LessonScheduleItem
import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.ui.components.MeshCard
import ru.mesh.expressive.ui.components.MeshCardLevel
import ru.mesh.expressive.util.roomLabel
import ru.mesh.expressive.util.absenceLabel
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import ru.mesh.expressive.util.SchoolCountdown
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import ru.mesh.expressive.ui.components.MeshButton as Button
import ru.mesh.expressive.ui.components.MeshOutlinedButton as OutlinedButton
import ru.mesh.expressive.ui.components.MeshTextButton as TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import ru.mesh.expressive.ui.components.auroraGlass
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import ru.mesh.expressive.ui.components.onScreenPosition
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.mesh.expressive.ui.theme.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LessonStatusBadges(lesson: LessonScheduleItem, modifier: Modifier = Modifier, showChanges: Boolean = true) {
    val control = lesson.isControlWork || lesson.lessonFormName?.contains("контрольн", ignoreCase = true) == true
    val absence = lesson.absenceLabel
    if (!lesson.isCanceled && !lesson.isReplacement && !control && absence == null) return
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (lesson.isCanceled) {
            LessonStatusBadge("Урок отменён", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            if (absence != null) {
                val colors = MaterialTheme.colorScheme
                val illness = absence == "Б"
                LessonStatusBadge(
                    absence,
                    if (illness) colors.tertiaryContainer else colors.errorContainer,
                    if (illness) colors.onTertiaryContainer else colors.onErrorContainer,
                    if (illness) "Б — пропуск по болезни" else "Н — пропуск урока"
                )
            }
            if (lesson.isReplacement) LessonStatusBadge("Замена", Color(0xFF391D09), Color(0xFFFF9A2F))
            if (control) LessonStatusBadge("Контрольная", Color(0xFFD3002D), Color.White)
        }
    }
    if (showChanges && lesson.isReplacement && !lesson.isCanceled) {
        val subject = lesson.originalSubject?.takeIf { it.isNotBlank() && !it.equals(lesson.subject, true) }
        val oldRoom = lesson.originalRoom?.trim()?.removePrefix("Каб.")?.trim()
        val newRoom = lesson.room.trim().removePrefix("Каб.").trim()
        val changes = listOfNotNull(
            subject?.let { "$it → ${lesson.subject}" },
            oldRoom?.takeIf { it.isNotBlank() && newRoom.isNotBlank() && !it.equals(newRoom, true) }?.let { "Каб. $it → $newRoom" }
        )
        if (changes.isNotEmpty()) Text(changes.joinToString(" · "), modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LessonStatusBadge(label: String, background: Color, foreground: Color, description: String? = null) {
    val semantics = description?.let { Modifier.clearAndSetSemantics { contentDescription = it } } ?: Modifier
    Surface(modifier = semantics, shape = MaterialTheme.shapes.small, color = background, contentColor = foreground) {
        Text(label, Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
    }
}

internal fun subjectAccent(subject: String): Color {
    val palette = listOf(0xFF478984, 0xFF7B65AB, 0xFF617DB5, 0xFF9B6F51, 0xFF5E855E, 0xFFAC627F)
    return Color(palette[(subject.trim().lowercase().hashCode() and Int.MAX_VALUE) % palette.size])
}

@Composable
internal fun MeshCountdownHero(timer: SchoolCountdown, onLesson: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val elapsed = 1f - timer.remainingSeconds.toFloat() / timer.durationSeconds.coerceAtLeast(1)
    val animatedProgress by androidx.compose.animation.core.animateFloatAsState(
        elapsed.coerceIn(0f, 1f), ru.mesh.expressive.ui.components.reMeshTween(350,
            ru.mesh.expressive.ui.components.reMeshMotionEnabled()), label = "breakProgress"
    )
    Column(Modifier.reMeshEntrance(timer.lesson.startTime), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.primary, contentColor = colors.onPrimary) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(timer.label, fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
                    style = MaterialTheme.typography.headlineSmall)
                Text("%d:%02d".format(java.util.Locale.ROOT, timer.remainingSeconds / 60, timer.remainingSeconds % 60),
                    style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Medium)
                androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(15.dp)) {
                    val count = (size.width / 8.dp.toPx()).toInt().coerceAtLeast(1)
                    for (tick in 0..count) {
                        val x = tick * size.width / count
                        drawLine(colors.onPrimary.copy(alpha = if (tick <= animatedProgress * count) 1f else .35f),
                            Offset(x, if (tick % 5 == 0) 0f else size.height * .4f), Offset(x, size.height), 2.dp.toPx())
                    }
                }
                Text("Звонок в ${timer.bellTime}", style = MaterialTheme.typography.labelMedium)
            }
        }
        Surface(onClick = onLesson, shape = MaterialTheme.shapes.large, color = colors.surfaceContainer) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (timer.duringLesson) "Сейчас идёт" else "Следующий урок", style = MaterialTheme.typography.labelMedium)
                Text(listOf(timer.lesson.subject, timer.lesson.roomLabel()).filter(String::isNotBlank).joinToString(" · "),
                    style = MaterialTheme.typography.titleLarge)
                LessonStatusBadges(timer.lesson)
            }
        }
    }
}

@Composable
internal fun MeshTodayPriority(label: String, red: Boolean, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = onOpen, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        color = if (red) colors.errorContainer else colors.tertiaryContainer,
        contentColor = if (red) colors.onErrorContainer else colors.onTertiaryContainer) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(ReMeshIcons.Warning, contentDescription = null, Modifier.size(20.dp))
            Column(Modifier.weight(1f)) {
                Text("Важное на сегодня", style = MaterialTheme.typography.labelMedium)
                Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(ReMeshIcons.ChevronRight, contentDescription = null)
        }
    }
}

@Composable
internal fun MeshSectionTitle(title: String, action: String, onAction: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
internal fun MeshDailyHero(
    name: String,
    date: String,
    upcoming: ru.mesh.expressive.util.UpcomingLesson?,
    homeworkSummary: String,
    emptyLabel: String,
    size: Int = 1,
    onSchedule: () -> Unit,
    onLesson: (LessonScheduleItem, Offset?) -> Unit
) {
    val color = MaterialTheme.colorScheme
    val view = LocalView.current
    var origin by remember(upcoming?.lesson?.id) { mutableStateOf<Offset?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val glass = LocalMeshGlass.current
    val greeting: @Composable () -> Unit = {
        Text(date.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodyMedium, color = color.onSurfaceVariant)
        Text(if (name.isBlank()) "Учебный день" else "Привет, $name", style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold, color = color.onSurface)
    }
    if (glass) {
        MeshCard(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.padding(horizontal = 18.dp, vertical = 13.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                greeting()
            }
        }
    } else {
        Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) { greeting() }
    }
    MeshCard(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, level = MeshCardLevel.FEATURED) {
        Column(modifier = Modifier.padding(listOf(13.dp, 20.dp, 25.dp)[size]), verticalArrangement = Arrangement.spacedBy(listOf(6.dp, 10.dp, 13.dp)[size])) {
            val lesson = upcoming?.lesson
            if (lesson == null) {
                Text(emptyLabel, style = MaterialTheme.typography.bodyMedium)
            } else {
                Text(upcoming.label, style = MaterialTheme.typography.labelLarge)
                Text(lesson.subject, Modifier.onGloballyPositioned { origin = it.onScreenPosition(view) }, style = if (size == 0) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                LessonStatusBadges(lesson)
                val timing = listOf(lesson.startTime, lesson.endTime).filter(String::isNotBlank).joinToString("–")
                Text(listOf(timing, lesson.roomLabel()).filter(String::isNotBlank).joinToString(" · "),
                    style = MaterialTheme.typography.bodyLarge)
                Button(onClick = { onLesson(lesson, origin) }, modifier = Modifier.fillMaxWidth()) { Text("Открыть урок") }
            }
            HorizontalDivider(color = color.onPrimaryContainer.copy(alpha = 0.18f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(homeworkSummary, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onSchedule) { Text("Расписание", color = color.onPrimaryContainer) }
            }
        }
    }
    }
}

@Composable
internal fun MeshQuickStat(title: String, value: String, subtitle: String, icon: ImageVector, modifier: Modifier = Modifier, compact: Boolean = false, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large
    val customization = LocalUiCustomization.current
    val glass = LocalMeshGlass.current && customization[UiOption.HIGH_CONTRAST] == 0
    val transparency = if (glass) customization.glassAlpha(UiOption.GLASS_CARD, LocalMeshGlassOpacity.current) else 1f
    val wallpaper = LocalHasWallpaper.current
    val opacity = remember(colors, customization, transparency, wallpaper) {
        customization.readingAlpha(colors.surface, colors.onSurfaceVariant, transparency, wallpaper)
    }
    Surface(
        onClick = onClick,
        modifier = modifier.auroraGlass(shape, enabled = glass && opacity < 1f),
        color = colors.surface.copy(alpha = opacity),
        shape = shape,
        border = if (glass) null else BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .55f))
    ) {
        Column(Modifier.padding(if (compact) 10.dp else 14.dp), verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)) {
            if (!LocalMeshGlass.current) Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(colors.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = colors.onPrimaryContainer, modifier = Modifier.size(20.dp))
            }
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant,
                    minLines = if (compact) 1 else 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (glass) Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(19.dp))
            }
            val motion = reMeshMotionEnabled()
            AnimatedContent(targetState = value, transitionSpec = {
                if (motion) fadeIn(reMeshTween(180)) togetherWith fadeOut(reMeshTween(110))
                else EnterTransition.None togetherWith ExitTransition.None
            }, label = "quickStatValue") { current ->
                Text(current, style = (if (LocalMeshGlass.current) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge).copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!compact) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 2)
        }
    }
}

@Composable
internal fun MeshProgressHero(title: String, value: String, subtitle: String, progress: Float) {
    val colors = MaterialTheme.colorScheme
    val fraction by animateFloatAsState(if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f,
        animationSpec = reMeshTween(300, reMeshMotionEnabled()), label = "progressHero")
    Surface(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = colors.primaryContainer) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = colors.onPrimaryContainer)
            Text(value, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, color = colors.onPrimaryContainer)
            Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(colors.onPrimaryContainer.copy(alpha = 0.18f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).background(colors.onPrimaryContainer))
            }
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = colors.onPrimaryContainer)
        }
    }
}

@Composable
internal fun MeshAppearanceShortcut(onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(ReMeshIcons.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            Column(Modifier.weight(1f)) {
                Text("Оформление приложения", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text("Classic, Expressive, Liquid Glass и свой CSS", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Icon(ReMeshIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

@Composable
private fun PresetPreview(preset: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val accent = when(preset) { "GLASS" -> Color(0xFF4165B3); "EXPRESSIVE" -> Color(0xFF6948A1); else -> Color(0xFF245DA7) }
    val background = when(preset) { "GLASS" -> Color(0xFFDBE8FA); "EXPRESSIVE" -> Color(0xFFF0E6FA); else -> Color(0xFFF0F4F9) }
    val label = when(preset) { "GLASS" -> "Glass"; "EXPRESSIVE" -> "Expressive"; else -> "Classic" }
    Surface(onClick = onClick, modifier = modifier, shape = MaterialTheme.shapes.medium, border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.padding(7.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Column(Modifier.fillMaxWidth().height(80.dp).clip(RoundedCornerShape(10.dp)).background(Brush.linearGradient(listOf(background, if (preset == "GLASS") Color(0xFFE4CBFC) else background))).padding(7.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.fillMaxWidth(0.7f).height(8.dp).clip(CircleShape).background(accent))
                repeat(2) { Box(Modifier.fillMaxWidth().height(15.dp).clip(RoundedCornerShape(6.dp)).background(Color.White.copy(alpha = if (preset == "GLASS") 0.65f else 1f))) }
                Box(Modifier.fillMaxWidth().height(9.dp).clip(CircleShape).background(accent.copy(alpha = 0.35f)))
            }
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
            if (selected) Icon(ReMeshIcons.CheckCircle, contentDescription = "Выбрано", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp)) else Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
internal fun MeshAppearancePicker(selected: String, onSelected: (String) -> Unit, css: String, onCssChanged: (String) -> Unit) {
    val clipboard = LocalClipboardManager.current
    var editing by remember { mutableStateOf(false) }
    var draft by remember(css, editing) { mutableStateOf(css) }
    val example = ":root {\n  --accent: #326AD2;\n  --background: #F1F5FA;\n  --surface: #FFFFFF;\n  --card-radius: 24dp;\n  --glass-opacity: 0.88;\n}"
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Стиль интерфейса", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("CLASSIC", "EXPRESSIVE", "GLASS").forEach { preset ->
                PresetPreview(preset, selected == preset, Modifier.weight(1f)) { onSelected(preset) }
            }
        }
        Text(if (selected == "GLASS") "Liquid Glass: полупрозрачные поверхности и градиент. В режиме AMOLED эффект отключается." else "Цветовой режим (светлый / тёмный) настраивается отдельно.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = { editing = true }, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium) {
            Text(if (css.isBlank()) "Добавить свой CSS" else "Редактировать пользовательскую тему")
        }
        if (css.isNotBlank()) TextButton(onClick = { onCssChanged("") }) { Text("Сбросить пользовательский CSS") }
    }
    if (editing) {
        val parsed = remember(draft) { MeshThemeTokens.parse(draft) }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("Пользовательская тема") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Вставь поддерживаемые CSS-переменные. Тема применяется локально, без внешних ресурсов.", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { draft = example }) { Text("Пример") }
                        TextButton(onClick = { clipboard.setText(AnnotatedString(draft)) }) { Text("Копировать") }
                    }
                    OutlinedTextField(value = draft, onValueChange = { if (it.length <= 4096) draft = it }, modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 280.dp), label = { Text("CSS") }, isError = parsed.isFailure, textStyle = MaterialTheme.typography.bodySmall)
                    if (parsed.isFailure) Text(parsed.exceptionOrNull()?.message ?: "Ошибка формата", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = { TextButton(enabled = parsed.isSuccess, onClick = { onCssChanged(draft); editing = false }) { Text("Применить") } },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("Отмена") } }
        )
    }
}
