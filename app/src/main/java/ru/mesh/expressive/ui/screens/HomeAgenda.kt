package ru.mesh.expressive.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.data.model.LessonScheduleItem
import ru.mesh.expressive.shared.AuroraFluid
import ru.mesh.expressive.shared.AuroraPrism
import ru.mesh.expressive.ui.components.*
import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.ui.theme.LocalMeshGlass
import ru.mesh.expressive.ui.theme.allowsGlassEffects
import ru.mesh.expressive.ui.theme.LocalUiCustomization
import ru.mesh.expressive.ui.theme.UiOption
import ru.mesh.expressive.util.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

private val dayCaption = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.forLanguageTag("ru"))

@Composable
internal fun HomeAgenda(
    today: LocalDate,
    agenda: DayAgenda,
    timer: SchoolCountdown?,
    upcoming: UpcomingLesson?,
    emptyText: String,
    adaptive: Boolean,
    childName: String?,
    preparationTitle: String,
    preparation: String,
    onOpen: (LessonScheduleItem) -> Unit,
    onSchedule: () -> Unit,
    onPrepare: () -> Unit,
    onAttendance: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val motion = reMeshMotionEnabled() && LocalFluidEffectsAllowed.current
    val lesson = timer?.lesson ?: agenda.focus
    val showDay = adaptive || timer != null
    StudyPanel(if (motion) Modifier.animateContentSize(reMeshTween(230)) else Modifier) {
        if (showDay) {
            val date = today.format(dayCaption).replaceFirstChar { it.titlecase() }
            Text(childName?.takeIf { it.isNotBlank() }?.let { "$it · $date" } ?: date,
                style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (lesson != null) {
                val label = when {
                    timer == null -> "Следующий урок"
                    timer.duringLesson -> "Идёт урок"
                    else -> "Перемена · далее"
                }
                val subject: @Composable () -> Unit = {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(label, style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                        Text(lesson.subject.ifBlank { "Урок" }, style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold, color = colors.onSurface)
                        Text("${lesson.startTime}–${lesson.endTime}", style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"))
                        if (lesson.room.isNotBlank()) {
                            Text(lesson.roomLabel(), style = MaterialTheme.typography.titleSmall,
                                color = colors.onSurfaceVariant)
                        }
                        LessonStatusBadges(lesson)
                    }
                }
                BoxWithConstraints(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraSmall)
                    .clickable(role = Role.Button, onClickLabel = "Открыть урок") { onOpen(lesson) }
                    .padding(vertical = 4.dp)) {
                    val scale = LocalDensity.current.fontScale
                    if (timer != null && (maxWidth < 286.dp || scale > 1.14f ||
                            timer.remainingSeconds >= 6000 || lesson.subject.length >= 24)) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            subject()
                            BellProgress(timer, compact = true)
                        }
                    } else Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.weight(1f)) { subject() }
                        if (timer != null) BellProgress(timer, compact = false)
                        else Icon(ReMeshIcons.ChevronRight, null)
                    }
                }
            } else {
                val caption = if (agenda.lastBell != null) "Уроки закончились" else emptyText
                Text(caption, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (upcoming != null) {
                    LessonShortcut(upcoming.label, upcoming.lesson, onOpen)
                }
            }
            if (agenda.lessons.isNotEmpty()) {
                val text = listOfNotNull(
                    agenda.lessons.size.lessonCountLabel(),
                    agenda.lastBell?.let { "до $it" },
                    "Замен — ${agenda.replacements}".takeIf { agenda.replacements > 0 }
                ).joinToString(" · ")
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium)
                    .clickable(role = Role.Button, onClickLabel = "Расписание на сегодня", onClick = onSchedule),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(ReMeshIcons.CalendarToday, null, Modifier.size(18.dp))
                    Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Icon(ReMeshIcons.ChevronRight, null, Modifier.size(18.dp))
                }
            }
            agenda.following?.let { LessonShortcut("Далее", it, onOpen) }
            if (childName != null && adaptive) {
                StudyLink(ReMeshIcons.MeetingRoom, "Посещаемость и проходы", "", onAttendance)
            }
        }
        StudyLink(ReMeshIcons.AssignmentTurnedIn, preparationTitle, preparation, onPrepare)
    }
}

@Composable
private fun LessonShortcut(label: String, lesson: LessonScheduleItem, open: (LessonScheduleItem) -> Unit) {
    val time = listOfNotNull(label, lesson.startTime, lesson.roomLabel(),
        "Замена".takeIf { lesson.isReplacement },
        "Контрольная".takeIf { lesson.isControlWork || lesson.lessonFormName?.contains("контрольн", true) == true }
    ).filter(String::isNotBlank).joinToString(" · ")
    StudyLink(ReMeshIcons.ArrowForward, lesson.subject.ifBlank { "Урок" }, time) { open(lesson) }
}

@Composable
private fun BellProgress(timer: SchoolCountdown, compact: Boolean) {
    val colors = MaterialTheme.colorScheme
    val contrast = LocalUiCustomization.current[UiOption.HIGH_CONTRAST] == 1
    val tint = if (contrast) colors.onSurface else colors.primary
    val clock = AuroraFluid.clock(timer.remainingSeconds)
    val progress = animateFloatAsState(
        AuroraPrism.elapsedFraction(timer.remainingSeconds, timer.durationSeconds),
        reMeshTween(340, reMeshMotionEnabled() && LocalFluidEffectsAllowed.current), label = "schoolBell"
    )
    val spoken = "${timer.label}. Звонок в ${timer.bellTime}"
    val numbers = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Bold)
    if (compact) {
        Column(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken },
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(clock, style = numbers)
            Text(spoken, style = MaterialTheme.typography.labelLarge)
            LinearProgressIndicator(progress = { progress.value }, modifier = Modifier.fillMaxWidth(), color = tint)
        }
        return
    }
    Box(Modifier.size(110.dp).clearAndSetSemantics { contentDescription = spoken }, contentAlignment = Alignment.Center) {
        if (LocalMeshGlass.current && LocalUiCustomization.current.allowsGlassEffects) {
            GlassBellDial(progress, Modifier.matchParentSize())
        } else {
            Canvas(Modifier.matchParentSize().padding(4.dp)) {
                val stroke = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(tint.copy(alpha = .19f), style = stroke)
                val sweep = Brush.sweepGradient(listOf(tint, if (contrast) tint else colors.tertiary, tint))
                drawArc(sweep, -90f, progress.value * 360f, useCenter = false, style = stroke)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(clock, style = numbers, maxLines = 1)
            Text("до ${timer.bellTime}", style = MaterialTheme.typography.labelMedium)
        }
    }
}

/** The bright point is the actual end of the elapsed arc. No independent clock or looping animation. */
@Composable
private fun GlassBellDial(progress: State<Float>, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < .4f
    val accent = colors.primary
    val ice = lerp(accent, if (dark) Color(0xFF74F3FF) else Color(0xFF00839D), .78f)
    val light = LocalAuroraLight.current
    Spacer(modifier.drawWithCache {
        val radius = size.minDimension * .5f
        val track = radius - 7.dp.toPx()
        val diameter = track * 2f
        val lip = Stroke(1.dp.toPx())
        val stroke = Stroke(5.dp.toPx(), cap = StrokeCap.Round)
        val bloom = Stroke(10.dp.toPx(), cap = StrokeCap.Round)
        val pearl = lerp(ice, Color.White, .72f)
        val body = Brush.radialGradient(
            0f to colors.background.copy(alpha = .54f),
            .66f to colors.background.copy(alpha = .38f),
            .88f to accent.copy(alpha = .16f),
            1f to pearl.copy(alpha = .38f), radius = radius.coerceAtLeast(1f)
        )
        val edge = Brush.linearGradient(listOf(Color.White, ice.copy(alpha = .43f),
            colors.background.copy(alpha = .22f), pearl))
        val sweep = Brush.sweepGradient(listOf(ice, accent, colors.tertiary, accent, ice))
        onDrawBehind {
            if (track <= 0f) return@onDrawBehind
            drawCircle(body, radius)
            drawCircle(edge, radius - lip.width / 2, style = lip)
            drawCircle(colors.onSurface.copy(alpha = .11f), radius = track, style = stroke)
            val sweepDegrees = 360f * progress.value.coerceIn(0f, 1f)
            val topLeft = center - Offset(track, track)
            val arcSize = androidx.compose.ui.geometry.Size(diameter, diameter)
            drawArc(sweep, -90f, sweepDegrees, false, topLeft, arcSize, alpha = .20f, style = bloom)
            drawArc(sweep, -90f, sweepDegrees, false, topLeft, arcSize, style = stroke)
            val angle = Math.toRadians(sweepDegrees - 90.0)
            val tip = center + Offset(cos(angle).toFloat(), sin(angle).toFloat()) * track
            drawCircle(ice.copy(alpha = .22f), 7.dp.toPx(), center = tip)
            drawCircle(if (dark) pearl else accent, 4.dp.toPx(), center = tip)
            drawCircle(Color.White, 2.2.dp.toPx(), center = tip)
            val reflection = -148f + (light?.value ?: .25f) * 70f
            drawArc(Color.White.copy(alpha = .77f), reflection, 29f, false,
                style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round))
        }
    })
}
