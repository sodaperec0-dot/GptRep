package ru.mesh.expressive.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ru.mesh.expressive.data.model.HomeworkItem
import ru.mesh.expressive.data.model.HomeworkStep
import ru.mesh.expressive.data.model.HomeworkSync
import ru.mesh.expressive.ui.components.*
import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.ui.theme.LocalUiCustomization
import ru.mesh.expressive.ui.theme.UiOption
import ru.mesh.expressive.util.datesOn
import ru.mesh.expressive.util.homeworkDeadline
import java.time.LocalDate

/** A check changes completion only. It is independent of submitting files or a digital test. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun HomeworkCard(
    homework: HomeworkItem, today: LocalDate, sync: HomeworkSync?,
    steps: List<HomeworkStep> = emptyList(), lines: Int = 2, showDate: Boolean = true,
    onClick: () -> Unit, onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenWithOrigin: ((Offset?) -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val options = LocalUiCustomization.current
    val highContrast = options[UiOption.HIGH_CONTRAST] == 1
    val motion = reMeshMotionEnabled()
    val fluid = LocalFluidEffectsAllowed.current && options[UiOption.FOCUS_MODE] == 0
    val tuning = options.motionTuning
    val clipboard = LocalClipboardManager.current
    val dates = remember(homework, today) { homework.datesOn(today) }
    val interaction = remember { MutableInteractionSource() }
    val feedback = LocalHapticFeedbackEnabled.current
    val haptic = LocalHapticFeedback.current
    val view = LocalView.current
    var cardOrigin by remember { mutableStateOf<Offset?>(null) }
    val openCard = { onOpenWithOrigin?.invoke(cardOrigin) ?: onClick() }

    val doneProgress by animateFloatAsState(
        targetValue = if (homework.isDone) 1f else 0f,
        animationSpec = reMeshTween(tuning.duration(260), motion),
        label = "hwDoneProgress"
    )
    val checkBounce = remember(homework.id) { Animatable(1f) }
    val checkRing = remember(homework.id) { Animatable(0f) }
    var previousDone by remember(homework.id) { mutableStateOf(homework.isDone) }
    LaunchedEffect(homework.isDone, motion) {
        if (homework.isDone != previousDone) {
            previousDone = homework.isDone
            if (motion) {
                val speed = tuning.speed / 100f
                val bounceSpec = if (tuning.spring > 0 && fluid) {
                    spring<Float>(
                        dampingRatio = (.46f - tuning.spring * .0016f).coerceIn(.34f, .55f),
                        stiffness = (560f * speed * speed).coerceIn(220f, 1450f)
                    )
                } else {
                    reMeshTween(tuning.duration(240), true)
                }
                launch {
                    checkBounce.snapTo(if (homework.isDone) .76f else .88f)
                    checkBounce.animateTo(1f, bounceSpec)
                }
                if (homework.isDone && fluid && !highContrast) {
                    launch {
                        checkRing.snapTo(0f)
                        checkRing.animateTo(1f, reMeshTween(tuning.duration(440), true))
                    }
                }
            }
        }
    }

    val status = when {
        sync == HomeworkSync.SENDING -> HomeworkSync.SENDING
        homework.pendingCompletion != null -> HomeworkSync.UNCONFIRMED
        homework.localCompletion -> HomeworkSync.LOCAL
        else -> sync
    }
    val retry = status == HomeworkSync.UNCONFIRMED
    val sending = status == HomeworkSync.SENDING
    val title = homework.subject.ifBlank { "Задание" }
    val complete = homework.completionAction()
    var radialOpen by remember(homework.id) { mutableStateOf(false) }
    if (radialOpen) RadialActionsDialog(buildList {
        add(RadialAction("Открыть", ReMeshIcons.Assignment, run = openCard))
        if (homework.description.isNotBlank()) add(RadialAction("Копировать ДЗ", ReMeshIcons.ContentCopy) {
            clipboard.setText(AnnotatedString(homework.description))
        })
        if (!sending) add(RadialAction(complete, ReMeshIcons.Check, run = onToggle))
        if (dates.due.isNotBlank()) add(RadialAction("Копировать срок", ReMeshIcons.CalendarMonth) {
            clipboard.setText(AnnotatedString(dates.due))
        })
    }, { radialOpen = false })

    val cardShape = meshCardShape()
    val dimAlpha = if (highContrast) 1f else (1f - .24f * doneProgress)
    val titleColor = if (highContrast) colors.onSurface else lerp(colors.onSurface, colors.onSurfaceVariant, doneProgress * .82f)
    val bodyColor = if (highContrast) colors.onSurface else lerp(colors.onSurface, colors.onSurfaceVariant, doneProgress)
    val strike = if (homework.isDone) TextDecoration.LineThrough else TextDecoration.None

    MeshCard(
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned {
                cardOrigin = it.onScreenPosition(view) + Offset(it.size.width * .5f, it.size.height * .5f)
            }
            .reMeshPress(interaction, .982f, cardShape, colors.primary)
            .combinedClickable(interactionSource = interaction, indication = null,
                onClickLabel = "Открыть задание", role = Role.Button, onClick = openCard,
                onLongClickLabel = "Действия с заданием", onLongClick = { radialOpen = true }),
        shape = cardShape
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 10.dp, top = 5.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Box(
                    Modifier
                        .width(4.dp)
                        .height(22.dp)
                        .background(
                            subjectAccent(title).copy(alpha = if (highContrast) 1f else (1f - .55f * doneProgress)),
                            MaterialTheme.shapes.small
                        )
                )
                Text(
                    title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = titleColor.copy(alpha = dimAlpha),
                    textDecoration = strike
                )
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    val ringProgress = checkRing.value
                    if (ringProgress > .01f && ringProgress < .99f && !highContrast) {
                        val ringColor = colors.primary
                        Canvas(Modifier.matchParentSize()) {
                            val r = size.minDimension * (.24f + .26f * ringProgress)
                            drawCircle(
                                color = ringColor.copy(alpha = (1f - ringProgress) * .55f),
                                radius = r,
                                style = Stroke(width = (2.4f * (1f - ringProgress * .5f)).dp.toPx())
                            )
                        }
                    }
                    Checkbox(
                        checked = homework.isDone, enabled = !sending && !retry,
                        onCheckedChange = { checked ->
                            if (feedback) {
                                haptic.performHapticFeedback(
                                    if (checked) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove
                                )
                            }
                            onToggle()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .then(
                                if (kotlin.math.abs(checkBounce.value - 1f) > .002f) {
                                    Modifier.graphicsLayer {
                                        scaleX = checkBounce.value
                                        scaleY = checkBounce.value
                                    }
                                } else Modifier
                            )
                            .semantics {
                                contentDescription = if (sending || retry) "Отметка · $title" else "$complete · $title"
                            }
                    )
                }
            }
            if (homework.description.isNotBlank()) {
                Text(
                    homework.description,
                    Modifier.padding(end = 4.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = bodyColor.copy(alpha = dimAlpha),
                    textDecoration = strike,
                    maxLines = lines,
                    overflow = TextOverflow.Ellipsis
                )
            }
            val late = !homework.isDone && homeworkDeadline(homework)?.isBefore(today) == true
            if (showDate || dates.different || late || homework.hasDigitalTest || steps.isNotEmpty()) {
                FlowRow(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (dates.different) TaskTag("К уроку · ${dates.target}")
                    if (showDate || dates.different || late) {
                        val text = when {
                            late -> "Просрочено · ${dates.due}"
                            dates.different -> "Срок · ${dates.due}"
                            else -> dates.badge.ifBlank { "Без даты" }
                        }
                        when {
                            late -> TaskTag(text, colors.errorContainer, colors.onErrorContainer)
                            dates.urgent -> TaskTag(text, colors.tertiaryContainer, colors.onTertiaryContainer)
                            else -> TaskTag(text)
                        }
                    }
                    if (homework.hasDigitalTest) TaskTag("Тест в ЦДЗ", colors.secondaryContainer, colors.onSecondaryContainer)
                    if (steps.isNotEmpty()) TaskTag("Шаги · ${steps.count { it.done }} из ${steps.size}")
                }
            }
            if (status != null) {
                if (retry) {
                    Surface(shape = MaterialTheme.shapes.small, color = colors.errorContainer, contentColor = colors.onErrorContainer) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
                            Text(status.label(), style = MaterialTheme.typography.bodySmall)
                            MeshTextButton(onToggle, colors = ButtonDefaults.textButtonColors(contentColor = colors.onErrorContainer),
                                contentPadding = PaddingValues(vertical = 4.dp)) {
                                Icon(ReMeshIcons.Refresh, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(complete)
                            }
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (sending) Icon(ReMeshIcons.Sync, null, Modifier.size(16.dp))
                        Text(status.label(), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun TaskTag(
    label: String,
    fill: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ink: Color = MaterialTheme.colorScheme.onSurface
) {
    Surface(shape = MaterialTheme.shapes.small, color = fill, contentColor = ink) {
        Text(label, Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
    }
}
