package ru.mesh.expressive.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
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
import ru.mesh.expressive.ui.theme.LocalHasWallpaper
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

@OptIn(ExperimentalLayoutApi::class)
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
    onAttendance: () -> Unit,
    onOpenWithOrigin: ((LessonScheduleItem, Offset?) -> Unit)? = null
) {
    val view = androidx.compose.ui.platform.LocalView.current
    val colors = MaterialTheme.colorScheme
    val options = LocalUiCustomization.current
    val glass = LocalMeshGlass.current
    val wallpaper = LocalHasWallpaper.current
    val motion = reMeshMotionEnabled() && LocalFluidEffectsAllowed.current
    val lesson = timer?.lesson ?: agenda.focus
    val showDay = adaptive || timer != null
    val focusPalette = remember(colors, options, glass, wallpaper, timer?.duringLesson) {
        homeFocusPalette(colors, options, glass, wallpaper, liveLesson = timer?.duringLesson == true)
    }
    StudyPanel(if (motion) Modifier.animateContentSize(reMeshTween(230)) else Modifier) {
        if (showDay) {
            val date = today.format(dayCaption).replaceFirstChar { it.titlecase() }
            Text(childName?.takeIf { it.isNotBlank() }?.let { "$it · $date" } ?: date,
                style = MaterialTheme.typography.titleSmall,
                color = if (glass && wallpaper) focusPalette.captionInk else colors.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (lesson != null) {
                val label = when {
                    timer == null -> "Следующий урок"
                    timer.duringLesson -> "Идёт урок"
                    else -> "Перемена · далее"
                }
                val subject: @Composable () -> Unit = {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Surface(
                            shape = CircleShape,
                            color = focusPalette.statusContainer,
                            contentColor = focusPalette.statusInk
                        ) {
                            Row(
                                Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    Modifier.size(7.dp).clip(CircleShape)
                                        .background(focusPalette.statusDot)
                                )
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Text(
                            lesson.subject.ifBlank { "Урок" },
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val timing = listOf(lesson.startTime, lesson.endTime)
                                .filter(String::isNotBlank)
                                .joinToString("–")
                            if (timing.isNotBlank()) {
                                HomeMetaPill(
                                    icon = ReMeshIcons.Schedule,
                                    text = timing,
                                    container = focusPalette.timeContainer,
                                    ink = focusPalette.timeInk,
                                    tabular = true
                                )
                            }
                            if (lesson.room.isNotBlank()) {
                                HomeMetaPill(
                                    icon = ReMeshIcons.MeetingRoom,
                                    text = lesson.roomLabel(),
                                    container = focusPalette.roomContainer,
                                    ink = focusPalette.roomInk,
                                    emphasized = true
                                )
                            }
                        }
                        LessonStatusBadges(lesson)
                    }
                }
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = focusPalette.stage,
                    contentColor = colors.onSurface,
                    border = BorderStroke(1.dp, focusPalette.stageBorder)
                ) {
                    var stageOrigin by remember { mutableStateOf<Offset?>(null) }
                    BoxWithConstraints(
                        Modifier.fillMaxWidth()
                            .onGloballyPositioned {
                                stageOrigin = it.onScreenPosition(view) + Offset(it.size.width * .5f, it.size.height * .5f)
                            }
                            .clickable(role = Role.Button, onClickLabel = "Открыть урок") {
                                onOpenWithOrigin?.invoke(lesson, stageOrigin) ?: onOpen(lesson)
                            }
                            .padding(horizontal = 12.dp, vertical = 11.dp)
                    ) {
                        val scale = LocalDensity.current.fontScale
                        if (timer != null && shouldUseCompactBell(maxWidth.value, scale, timer.remainingSeconds, lesson.subject.length)) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                subject()
                                BellProgress(timer, compact = true, palette = focusPalette)
                            }
                        } else Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(Modifier.weight(1f)) { subject() }
                            if (timer != null) BellProgress(timer, compact = false, palette = focusPalette)
                            else Icon(ReMeshIcons.ChevronRight, null, tint = focusPalette.captionInk)
                        }
                    }
                }
            } else {
                val caption = if (agenda.lastBell != null) "Уроки закончились" else emptyText
                Text(caption, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = colors.onSurface)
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
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = focusPalette.timeContainer,
                    contentColor = focusPalette.timeInk,
                    border = if (glass) BorderStroke(1.dp, focusPalette.stageBorder) else null
                ) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .clickable(role = Role.Button, onClickLabel = "Расписание на сегодня", onClick = onSchedule)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(ReMeshIcons.CalendarToday, null, Modifier.size(18.dp), tint = focusPalette.timeInk)
                        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Icon(ReMeshIcons.ChevronRight, null, Modifier.size(18.dp), tint = focusPalette.captionInk)
                    }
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
internal fun HomeMetaPill(
    icon: ImageVector,
    text: String,
    container: Color,
    ink: Color,
    emphasized: Boolean = false,
    tabular: Boolean = false
) {
    val style = MaterialTheme.typography.labelLarge.copy(
        fontWeight = if (emphasized) FontWeight.Bold else FontWeight.SemiBold,
        fontFeatureSettings = if (tabular) "tnum" else null
    )
    Surface(
        shape = MaterialTheme.shapes.small,
        color = container,
        contentColor = ink
    ) {
        Row(
            Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(icon, null, Modifier.size(15.dp), tint = ink)
            Text(text, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BellProgress(timer: SchoolCountdown, compact: Boolean, palette: HomeFocusPalette) {
    val colors = MaterialTheme.colorScheme
    val contrast = LocalUiCustomization.current[UiOption.HIGH_CONTRAST] == 1
    val tint = if (contrast) colors.onSurface else colors.primary
    val clock = AuroraFluid.clock(timer.remainingSeconds)
    val progress = animateReMeshProgress(
        AuroraPrism.elapsedFraction(timer.remainingSeconds, timer.durationSeconds),
        label = "schoolBell"
    )
    val spoken = "${timer.label}. Звонок в ${timer.bellTime}"
    val numbers = MaterialTheme.typography.headlineSmall.copy(
        fontFeatureSettings = "tnum",
        fontWeight = FontWeight.Bold
    )
    if (compact) {
        Surface(
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken },
            shape = MaterialTheme.shapes.medium,
            color = palette.dialCore,
            contentColor = colors.onSurface,
            border = BorderStroke(1.dp, palette.stageBorder)
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ReMeshOdometerText(
                        value = clock,
                        style = numbers,
                        color = colors.onSurface,
                        descending = true
                    )
                    Surface(
                        shape = CircleShape,
                        color = palette.timeContainer,
                        contentColor = palette.timeInk
                    ) {
                        Text(
                            "до ${timer.bellTime}",
                            Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
                Text(
                    timer.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.captionInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                LinearProgressIndicator(
                    progress = { progress.value },
                    modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape),
                    color = tint,
                    trackColor = palette.dialTrack,
                    strokeCap = StrokeCap.Round
                )
            }
        }
        return
    }
    Box(Modifier.size(114.dp).clearAndSetSemantics { contentDescription = spoken }, contentAlignment = Alignment.Center) {
        if (LocalMeshGlass.current && LocalUiCustomization.current.allowsGlassEffects) {
            GlassBellDial(progress, palette, Modifier.matchParentSize())
        } else {
            Canvas(Modifier.matchParentSize().padding(4.dp)) {
                drawCircle(palette.dialCore)
                val stroke = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(palette.dialTrack, style = stroke)
                val sweep = Brush.sweepGradient(listOf(tint, if (contrast) tint else colors.tertiary, tint))
                drawArc(sweep, -90f, progress.value * 360f, useCenter = false, style = stroke)
            }
        }
        Column(
            Modifier.padding(horizontal = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ReMeshOdometerText(
                value = clock,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                descending = true
            )
            Text(
                "до ${timer.bellTime}",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFeatureSettings = "tnum",
                    fontWeight = FontWeight.SemiBold
                ),
                color = palette.captionInk,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/** The bright point is the actual end of the elapsed arc. No independent clock or looping animation. */
@Composable
private fun GlassBellDial(progress: State<Float>, palette: HomeFocusPalette, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < .4f
    val accent = colors.primary
    val ice = lerp(accent, if (dark) Color(0xFF74F3FF) else Color(0xFF00839D), .78f)
    val light = LocalAuroraLight.current
    Spacer(modifier.drawWithCache {
        val radius = size.minDimension * .5f
        val track = radius - 7.dp.toPx()
        val diameter = track * 2f
        val lip = Stroke(1.2.dp.toPx())
        val stroke = Stroke(5.5.dp.toPx(), cap = StrokeCap.Round)
        val bloom = Stroke(10.dp.toPx(), cap = StrokeCap.Round)
        val pearl = lerp(ice, Color.White, .72f)
        val core = palette.dialCore
        val body = Brush.radialGradient(
            0f to core,
            .74f to core.copy(alpha = (core.alpha * .94f).coerceAtLeast(.72f)),
            .90f to lerp(core, accent, .18f).copy(alpha = core.alpha.coerceAtLeast(.72f)),
            1f to pearl.copy(alpha = .46f), radius = radius.coerceAtLeast(1f)
        )
        val edge = Brush.linearGradient(listOf(Color.White, ice.copy(alpha = .48f),
            colors.background.copy(alpha = .26f), pearl))
        val sweep = Brush.sweepGradient(listOf(ice, accent, colors.tertiary, accent, ice))
        onDrawBehind {
            if (track <= 0f) return@onDrawBehind
            drawCircle(body, radius)
            drawCircle(edge, radius - lip.width / 2, style = lip)
            drawCircle(palette.dialTrack, radius = track, style = stroke)
            val sweepDegrees = 360f * progress.value.coerceIn(0f, 1f)
            val topLeft = center - Offset(track, track)
            val arcSize = androidx.compose.ui.geometry.Size(diameter, diameter)
            drawArc(sweep, -90f, sweepDegrees, false, topLeft, arcSize, alpha = .22f, style = bloom)
            drawArc(sweep, -90f, sweepDegrees, false, topLeft, arcSize, style = stroke)
            val angle = Math.toRadians(sweepDegrees - 90.0)
            val tip = center + Offset(cos(angle).toFloat(), sin(angle).toFloat()) * track
            drawCircle(ice.copy(alpha = .24f), 7.dp.toPx(), center = tip)
            drawCircle(if (dark) pearl else accent, 4.dp.toPx(), center = tip)
            drawCircle(Color.White, 2.2.dp.toPx(), center = tip)
            val reflection = -148f + (light?.value ?: .25f) * 70f
            drawArc(Color.White.copy(alpha = .80f), reflection, 29f, false,
                style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round))
        }
    })
}
