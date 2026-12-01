package ru.mesh.expressive.ui.screens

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
    var vipQuestion by remember { mutableStateOf<String?>(null) }
    vipQuestion?.let { VipAssistant(viewModel.sessionManager, it) { vipQuestion = null } }
    val haptic = LocalHapticFeedback.current
    val homeworkList by viewModel.homeworkList.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()

    val defaultFilter = ru.mesh.expressive.ui.theme.UiOption.HOMEWORK_START
    val initialFilter = defaultFilter.choices[ru.mesh.expressive.ui.theme.LocalUiCustomization.current[defaultFilter]]
    var filter by rememberSaveable(initialFilter) { mutableStateOf(initialFilter) }
    val filters = listOf("На завтра", "По сроку", "Все", "Невыполненные", "с ЦДЗ")

    val today by produceState(initialValue = java.time.LocalDate.now()) {
        while (true) {
            value = java.time.LocalDate.now()
            kotlinx.coroutines.delay(30_000)
        }
    }
    val dates = remember(today) { ru.mesh.expressive.util.dashboardDates(today) }
    val dateFormat = remember { java.time.format.DateTimeFormatter.ofPattern("d MMMM", java.util.Locale("ru")) }
    val tomorrowDateFormatted = dates.tomorrow.format(dateFormat)
    val nextSchoolDateInfo = Triple(dates.nextSchoolDay.toString(), dates.nextSchoolDay.format(dateFormat), dates.tomorrow.toString())

    val hideCompletedHomework by viewModel.hideCompletedHomework.collectAsState()

    fun dueGroup(hw: ru.mesh.expressive.data.model.HomeworkItem): Int {
        val date = ru.mesh.expressive.util.homeworkDeadline(hw) ?: return 3
        return when {
            date < today -> 0
            date <= dates.nextSchoolDay -> 1
            else -> 2
        }
    }
    val groupNames = listOf("Просрочено", "Сегодня и на ближайший учебный день", "Можно отложить", "Без даты")
    val filteredList = remember(homeworkList, filter, tomorrowDateFormatted, nextSchoolDateInfo, hideCompletedHomework, today) {
        val baseList = if (hideCompletedHomework) homeworkList.filter { !it.isDone } else homeworkList
        when (filter) {
            "На завтра" -> {
                val (targetIso, targetReadable, tomorrowIso) = nextSchoolDateInfo
                baseList.filter {
                    // 1. Задано к уроку на целевой день (на завтра / понедельник)
                    (it.rawTargetDate.isNotBlank() && (it.rawTargetDate == targetIso || it.rawTargetDate == tomorrowIso)) ||
                    it.targetDate == "Завтра" || it.targetDate.equals(targetReadable, ignoreCase = true) ||
                    // 2. Либо дедлайн сдачи истекает на целевой день
                    (it.rawDueDate.isNotBlank() && (it.rawDueDate == targetIso || it.rawDueDate == tomorrowIso)) ||
                    it.dueDate == "Завтра" || it.dueDate.equals(targetReadable, ignoreCase = true) ||
                    it.dueDate.equals(tomorrowDateFormatted, ignoreCase = true)
                }
            }
            "По сроку" -> baseList.filterNot { it.isDone }.sortedWith(
                compareBy<ru.mesh.expressive.data.model.HomeworkItem> { dueGroup(it) }
                    .thenBy { ru.mesh.expressive.util.homeworkDeadline(it) }.thenBy { it.subject }
            )
            "Невыполненные" -> baseList.filter { !it.isDone }
            "с ЦДЗ" -> baseList.filter { it.hasDigitalTest }
            else -> baseList
        }
    }

    val totalCount = homeworkList.size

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
                MeshProgressHero("Домашние задания", "${totalCount - remaining} из $totalCount", if (totalCount == 0) "Заданий пока нет" else "Осталось выполнить: $remaining", if (totalCount > 0) (totalCount - remaining).toFloat() / totalCount else 0f)
            }

            item(key = "homework_filters") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    filters.chunked(2).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { option ->
                                val selected = option == filter
                                Surface(onClick = { filter = option }, modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium,
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = androidx.compose.foundation.BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)) {
                                    Box(Modifier.padding(10.dp), contentAlignment = Alignment.Center) {
                                        Text(if (option == "На завтра" && dates.includesWeekend) "На ближайшие дни" else option, style = MaterialTheme.typography.labelLarge, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // List of Homework Items
            if (filteredList.isEmpty()) {
                item {
                    val emptySubtitle = when (filter) {
                        "На завтра" -> "На ближайший учебный день заданий не найдено"
                        "Невыполненные" -> "Все домашние задания выполнены!"
                        "с ЦДЗ" -> "Заданий с ЦДЗ не найдено"
                        else -> "Домашние задания отсутствуют"
                    }
                    ExpressiveEmptyState(
                        title = "Здесь ничего нет",
                        subtitle = emptySubtitle,
                        icon = if (filter == "Невыполненные") ReMeshIcons.CheckCircleOutline else ReMeshIcons.Inbox
                    )
                }
            } else {
                itemsIndexed(filteredList, key = { index, it -> "${index}_${it.id}" }) { index, hw ->
                    if (filter == "По сроку" && (index == 0 || dueGroup(filteredList[index - 1]) != dueGroup(hw))) {
                        Text(groupNames[dueGroup(hw)], modifier = Modifier.padding(vertical = 8.dp),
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
                                tooltipText = if (hw.isDone) "Отметить невыполненным" else "Отметить выполненным",
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.toggleHomework(hw.id)
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = if (hw.isDone) ReMeshIcons.CheckCircle else ReMeshIcons.RadioButtonUnchecked,
                                    contentDescription = if (hw.isDone) "Выполнено" else "Отметить",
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

                                    val isUrgent = hw.dueDate == "Завтра" || hw.targetDate == "Завтра" || hw.dueDate == "Сегодня"
                                    val displayDate = if (hw.targetDate.isNotBlank()) hw.targetDate else hw.dueDate
                                    val dateBadgeText = if (displayDate.isNotBlank()) displayDate else "Срок"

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

                                TextButton(onClick = { vipQuestion = hw.description }) { Text("Разобрать с ReMesh VIP") }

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
