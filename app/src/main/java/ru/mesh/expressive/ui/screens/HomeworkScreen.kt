package ru.mesh.expressive.ui.screens

import ru.mesh.expressive.util.forDay
import ru.mesh.expressive.util.HomeworkListState
import ru.mesh.expressive.util.listState
import ru.mesh.expressive.util.datesOn
import ru.mesh.expressive.data.model.HomeworkSync
import ru.mesh.expressive.ui.components.label
import ru.mesh.expressive.ui.components.completionAction
import androidx.compose.foundation.rememberScrollState

import androidx.compose.foundation.horizontalScroll

import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.ui.components.MeshCard
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import ru.mesh.expressive.ui.components.MeshTextButton as TextButton
import ru.mesh.expressive.ui.components.MeshOutlinedButton as OutlinedButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.mesh.expressive.data.model.HomeworkItem
import ru.mesh.expressive.ui.components.ExpressiveEmptyState
import ru.mesh.expressive.ui.components.ExpressivePullToRefreshBox
import ru.mesh.expressive.ui.components.M3ConnectedButtonGroup
import ru.mesh.expressive.ui.components.expressiveBounceClick
import ru.mesh.expressive.ui.theme.*
import ru.mesh.expressive.ui.components.ExpressiveIconButton
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel

@Composable
fun HomeworkScreen(viewModel: MeshMainViewModel) {
    val haptic = LocalHapticFeedback.current
    val homeworkList by viewModel.homeworkList.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()

    val completion by viewModel.completion.collectAsState()
    val defaultFilter = ru.mesh.expressive.ui.theme.UiOption.HOMEWORK_START
    val initialFilter = defaultFilter.choices[ru.mesh.expressive.ui.theme.LocalUiCustomization.current[defaultFilter]]
    var filter by rememberSaveable(initialFilter) { mutableStateOf(initialFilter) }
    val filters = listOf("Невыполненные", "На завтра", "Все", "Выполненные", "Сегодня", "Неделя", "Просроченные", "По сроку", "с ЦДЗ")
    var query by rememberSaveable { mutableStateOf("") }
    var subject by rememberSaveable { mutableStateOf("") }
    var showSubjects by rememberSaveable { mutableStateOf(false) }

    val today = ru.mesh.expressive.ui.components.currentDiaryDate()
    val week by viewModel.weekSchedule.collectAsState()
    val nextDay = ru.mesh.expressive.util.nextLessonDate(today, week)
    val dateFormat = remember { java.time.format.DateTimeFormatter.ofPattern("d MMMM", java.util.Locale.forLanguageTag("ru")) }
    fun groupDate(item: ru.mesh.expressive.data.model.HomeworkItem) = when (filter) {
        "Просроченные", "По сроку" -> ru.mesh.expressive.util.homeworkDeadline(item)
        "Сегодня" -> today
        "На завтра" -> nextDay
        else -> ru.mesh.expressive.util.homeworkDueDay(item)
    }
    var more by rememberSaveable { mutableStateOf(false) }
    val hideCompletedHomework by viewModel.hideCompletedHomework.collectAsState()

    val filteredList = remember(homeworkList, filter, nextDay, hideCompletedHomework, today, query, subject) {
        val baseList = homeworkList.filter {
            (!hideCompletedHomework || !it.isDone || filter == "Выполненные") &&
                (subject.isEmpty() || it.subject == subject) &&
                (query.isBlank() || it.description.contains(query.trim(), true) || it.subject.contains(query.trim(), true))
        }
        val selected = when (filter) {
            "Сегодня" -> baseList.filter { it.forDay(today) }
            "Неделя" -> baseList.filter {
                val date = ru.mesh.expressive.util.homeworkDueDay(it)
                date != null && date >= today && date < today.plusDays(7)
            }
            "Просроченные", "По сроку" -> baseList.filter {
                !it.isDone && (filter == "По сроку" || ru.mesh.expressive.util.homeworkDeadline(it)?.isBefore(today) == true)
            }
            "Выполненные" -> baseList.filter { it.isDone }
            "На завтра" -> baseList.filter { it.forDay(nextDay) }
            "Невыполненные" -> baseList.filterNot { it.isDone }
            "с ЦДЗ" -> baseList.filter { it.hasDigitalTest }
            else -> baseList
        }
        selected.sortedWith(compareBy({ groupDate(it) }, { it.subject }))
    }

    val totalCount = homeworkList.size
    val coverage by viewModel.homeworkCoverage.collectAsState()
    val totalState = coverage.listState(today, totalCount > 0, isRefreshing, !viewModel.isLoggedIn)
    val filterDays = when (filter) {
        "Сегодня" -> listOf(today)
        "На завтра" -> listOf(nextDay)
        "Неделя" -> List(7) { today.plusDays(it.toLong()) }
        else -> emptyList()
    }
    val filterState = coverage.listState(today, totalCount > 0, isRefreshing, !viewModel.isLoggedIn, filterDays)
    val hasSearch = query.isNotBlank() || subject.isNotBlank()

    ExpressivePullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = { viewModel.refreshData() },
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy((ru.mesh.expressive.ui.theme.LocalUiCustomization.current.spacing + 0).dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 16.dp)
        ) {
            item(key = "homework_header") {
                val remaining = homeworkList.count { !it.isDone }
                val complete = totalState == HomeworkListState.READY
                val headline = if (totalCount == 0 && !complete) "—" else "${totalCount - remaining} из $totalCount"
                val subtitle = when {
                    !complete -> totalState.hint
                    totalCount == 0 -> "Заданий пока нет"
                    else -> "Осталось выполнить · $remaining"
                }
                MeshProgressHero("Домашние задания", headline, subtitle,
                    if (totalCount > 0) (totalCount - remaining).toFloat() / totalCount else 0f)
                if (!isRefreshing && !complete) {
                    TextButton(onClick = { viewModel.refreshData() }) { Text("Обновить задания") }
                }
            }

            item(key = "homework_filters") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val colors = MaterialTheme.colorScheme
                    OutlinedTextField(query, { query = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                        shape = MaterialTheme.shapes.large, label = { Text("Поиск заданий") })
                    Box {
                        TextButton(onClick = { showSubjects = true }) {
                            Text(subject.ifEmpty { "Все предметы" } + " ▾", color = colors.primary)
                        }
                        DropdownMenu(showSubjects, { showSubjects = false }) {
                            (listOf("") + homeworkList.map { it.subject }.filter(String::isNotBlank).distinct().sorted()).forEach { option ->
                                DropdownMenuItem(text = { Text(option.ifEmpty { "Все предметы" }) },
                                    onClick = { subject = option; showSubjects = false })
                            }
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        filters.take(4).forEach { option ->
                            FilterChip(selected = filter == option, onClick = { filter = option }, label = { Text(if (option == "На завтра") "К " + nextDay.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM")) else if (option == "Невыполненные") "Активные" else option) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton({ more = !more }, modifier = Modifier.weight(1f, fill = false)) {
                            Text(when {
                                more -> "Свернуть"
                                filter in filters.take(4) -> "Ещё фильтры"
                                else -> "Ещё фильтры · $filter"
                            })
                        }
                        if (hasSearch || filter != initialFilter) {
                            TextButton({
                                query = ""
                                subject = ""
                                filter = initialFilter
                                more = false
                            }) { Text("Сбросить") }
                        }
                    }
                    if (more) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        filters.drop(4).forEach { option ->
                            FilterChip(selected = filter == option, onClick = { filter = option }, label = { Text(option) })
                        }
                    }
                }
            }

            // List of Homework Items
            if (filteredList.isEmpty()) {
                item {
                    val unverified = filterState != HomeworkListState.READY
                    val emptySubtitle = when {
                        unverified -> "Полного списка за этот период пока нет"
                        hasSearch -> "Попробуйте другой запрос или сбросьте фильтры"
                        filter == "На завтра" -> "К выбранному дню заданий не найдено"
                        filter == "Невыполненные" -> "Нет активных заданий"
                        filter == "с ЦДЗ" -> "Заданий с ЦДЗ не найдено"
                        hideCompletedHomework && filter != "Выполненные" && totalCount > 0 -> "Выполненные задания скрыты настройкой"
                        else -> "Нет заданий по выбранному фильтру"
                    }
                    ExpressiveEmptyState(
                        title = when {
                            unverified -> filterState.hint
                            hasSearch -> "Совпадений нет"
                            else -> "Здесь ничего нет"
                        },
                        subtitle = emptySubtitle,
                        icon = if (!unverified && !hasSearch && filter == "Невыполненные")
                            ReMeshIcons.CheckCircleOutline else ReMeshIcons.Inbox
                    )
                    if (unverified && totalState == HomeworkListState.READY && !isRefreshing) {
                        TextButton({ viewModel.refreshData() }) { Text("Обновить задания") }
                    }
                }
            } else {
                itemsIndexed(filteredList, key = { index, it -> "${index}_${it.id}" }) { index, hw ->
                    val day = groupDate(hw)
                    if (index == 0 || day != groupDate(filteredList[index - 1])) {
                        Text(day?.format(dateFormat) ?: "Без даты", modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
                            style = MaterialTheme.typography.titleMedium)
                    }
                    val hwColor = if (hw.isDone)
                        MaterialTheme.colorScheme.surfaceContainerLowest
                    else
                        MaterialTheme.colorScheme.surfaceContainerLow

                    MeshCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        containerColor = hwColor
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            // Leading interactive Checkbox
                            ExpressiveIconButton(
                                tooltipText = hw.completionAction(),
                                enabled = completion[hw.id] != HomeworkSync.SENDING,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.toggleHomework(hw)
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = if (hw.isDone) ReMeshIcons.CheckCircle else ReMeshIcons.RadioButtonUnchecked,
                                    contentDescription = hw.completionAction(),
                                    tint = if (hw.isDone) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.size(24.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            // Main homework content
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { viewModel.openHomeworkDetails(hw) }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                val sync = completion[hw.id]
                                if (sync != null) Text(sync.label(), style = MaterialTheme.typography.labelMedium)
                                if (sync == HomeworkSync.UNCONFIRMED) {
                                    TextButton({ viewModel.toggleHomework(hw) }) { Text(hw.completionAction()) }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = hw.subject,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (hw.isDone) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f) else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )

                                    Spacer(modifier = Modifier.width(6.dp))

                                    val dates = hw.datesOn(today)
                                    val isUrgent = dates.urgent
                                    val dateBadgeText = if (dates.different) "Срок · ${dates.due}" else dates.badge.ifBlank { "Без даты" }

                                    Surface(
                                        shape = PillShape,
                                        color = if (isUrgent) ScoreOrangeContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                                    ) {
                                        Text(
                                            text = dateBadgeText,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isUrgent) ScoreOrange else MaterialTheme.colorScheme.onSurfaceVariant,
                                            softWrap = false,
                                            maxLines = 1
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(4.dp))

                                Text(
                                    text = hw.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    color = if (hw.isDone) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f) else MaterialTheme.colorScheme.onSurface
                                )


                                if (hw.hasDigitalTest) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Surface(
                                        shape = PillShape,
                                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = ReMeshIcons.OpenInNew,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "Тест в ЦДЗ",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
