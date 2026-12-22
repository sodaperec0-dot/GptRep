package ru.mesh.expressive.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.mesh.expressive.data.model.CanteenComplex
import ru.mesh.expressive.data.model.CanteenDish
import ru.mesh.expressive.data.model.CanteenMenuState
import ru.mesh.expressive.data.model.MealsBalance
import ru.mesh.expressive.ui.components.ExpressiveEmptyState
import ru.mesh.expressive.ui.components.MeshButton as Button
import ru.mesh.expressive.ui.components.ReMeshOdometerText
import ru.mesh.expressive.ui.icons.ReMeshIcons
import ru.mesh.expressive.ui.theme.*
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class FoodSectionTab(val label: String) {
    MENU("Меню столовой"),
    MOSKVENOK("Москвёнок")
}

private data class MenuDayChip(
    val date: LocalDate,
    val iso: String,
    val shortDow: String,
    val dayNum: String,
    val isToday: Boolean,
    val isWeekend: Boolean
)

@Composable
fun MealsScreen(viewModel: MeshMainViewModel) {
    val meals by viewModel.mealsBalance.collectAsState()
    val menuState by viewModel.canteenMenu.collectAsState()
    val uriHandler = LocalUriHandler.current

    var activeTab by remember { mutableStateOf(FoodSectionTab.MENU) }
    val today = remember { LocalDate.now() }
    val dateChips = remember(today) { buildWeekMenuChips(today) }
    var selectedDateIso by remember {
        mutableStateOf(
            menuState.dateIso.ifBlank { today.toString() }
        )
    }
    var selectedCategory by remember { mutableStateOf("Все") }
    var expandedDishKeys by remember { mutableStateOf(setOf<String>()) }

    LaunchedEffect(selectedDateIso) {
        viewModel.loadCanteenMenu(selectedDateIso, forceRefresh = false)
    }

    // Сброс выбранной категории, если на новой дате её нет
    val availableCategories = remember(menuState.complexes, menuState.buffetItems) {
        buildList {
            add("Все")
            menuState.complexes.map { it.category }.distinct().forEach { add(it) }
            if (menuState.buffetItems.isNotEmpty() && !contains("Буфет")) {
                add("Буфет")
            }
        }
    }
    LaunchedEffect(availableCategories) {
        if (selectedCategory !in availableCategories) {
            selectedCategory = "Все"
        }
    }

    val filteredComplexes = remember(menuState.complexes, selectedCategory) {
        when (selectedCategory) {
            "Все" -> menuState.complexes
            "Буфет" -> menuState.complexes.filter { it.category == "Буфет" }
            else -> menuState.complexes.filter { it.category == selectedCategory }
        }
    }
    val showBuffetSection = remember(menuState.buffetItems, selectedCategory) {
        menuState.buffetItems.isNotEmpty() && (selectedCategory == "Все" || selectedCategory == "Буфет")
    }

    val selectedDateObj = remember(selectedDateIso) {
        runCatching { LocalDate.parse(selectedDateIso) }.getOrDefault(today)
    }
    val isSelectedWeekend = selectedDateObj.dayOfWeek == DayOfWeek.SATURDAY || selectedDateObj.dayOfWeek == DayOfWeek.SUNDAY

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp)
    ) {
        // Верхний переключатель: Меню столовой | Москвёнок
        item(key = "food_tab_switcher") {
            FoodSegmentedTabs(
                activeTab = activeTab,
                onSelect = { activeTab = it }
            )
        }

        if (activeTab == FoodSectionTab.MENU) {
            // Компактная полоска баланса Москвёнка для быстрого доступа
            item(key = "moskvenok_mini_bar") {
                MoskvenokMiniStrip(
                    meals = meals,
                    onClick = { activeTab = FoodSectionTab.MOSKVENOK }
                )
            }

            // Полоска выбора дня недели + кнопка обновления
            item(key = "menu_date_strip") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = formatRussianDateHeader(selectedDateObj, today),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (menuState.complexes.isNotEmpty()) {
                                    "Комплексов: ${menuState.complexes.size}" +
                                        if (menuState.buffetItems.isNotEmpty()) " · Буфет: ${menuState.buffetItems.size}" else ""
                                } else {
                                    "Школьная столовая МЭШ"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { viewModel.loadCanteenMenu(selectedDateIso, forceRefresh = true) },
                            enabled = !menuState.isLoading
                        ) {
                            Icon(
                                imageVector = ReMeshIcons.Refresh,
                                contentDescription = "Обновить меню",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        dateChips.forEach { chip ->
                            val selected = chip.iso == selectedDateIso
                            DatePillCard(
                                chip = chip,
                                selected = selected,
                                onClick = { selectedDateIso = chip.iso }
                            )
                        }
                    }
                }
            }

            // Фильтр по категориям (Завтрак, Обед, Полдник, Буфет)
            if (availableCategories.size > 2) {
                item(key = "menu_category_chips") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        availableCategories.forEach { cat ->
                            val isSelected = selectedCategory == cat
                            FilterChip(
                                selected = isSelected,
                                onClick = { selectedCategory = cat },
                                label = {
                                    Text(
                                        text = cat,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                    )
                                },
                                shape = PillShape
                            )
                        }
                    }
                }
            }

            // Состояния загрузки / ошибки / отсутствия меню
            when {
                menuState.isRegionUnsupported -> {
                    item(key = "menu_region_unsupported") {
                        ExpressiveEmptyState(
                            title = "Меню доступно в школах Москвы",
                            subtitle = "Сервис школьного меню работает в московской системе МЭШ. Баланс и операции доступны во вкладке «Москвёнок».",
                            icon = ReMeshIcons.Restaurant
                        )
                    }
                }

                menuState.isLoading && menuState.complexes.isEmpty() && menuState.buffetItems.isEmpty() -> {
                    item(key = "menu_loading") {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = if (LocalMeshModern.current) MaterialTheme.shapes.large else ExpressiveCardShape,
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    strokeWidth = 2.5.dp
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "Загружаем меню столовой…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                menuState.errorMessage != null && menuState.complexes.isEmpty() && menuState.buffetItems.isEmpty() -> {
                    item(key = "menu_error") {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = if (LocalMeshModern.current) MaterialTheme.shapes.large else ExpressiveCardShape,
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = ReMeshIcons.Restaurant,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(32.dp)
                                )
                                Text(
                                    text = menuState.errorMessage ?: "Не удалось загрузить меню",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Button(
                                    onClick = { viewModel.loadCanteenMenu(selectedDateIso, forceRefresh = true) },
                                    shape = PillShape
                                ) {
                                    Text("Повторить")
                                }
                            }
                        }
                    }
                }

                filteredComplexes.isEmpty() && !showBuffetSection -> {
                    item(key = "menu_empty") {
                        ExpressiveEmptyState(
                            title = if (isSelectedWeekend) "В выходной столовая не работает" else "Меню на этот день не опубликовано",
                            subtitle = if (isSelectedWeekend) {
                                "Выберите учебный день выше, чтобы посмотреть завтраки и обеды."
                            } else {
                                "Школа ещё не загрузила рацион на эту дату — попробуйте выбрать другой день."
                            },
                            icon = ReMeshIcons.Restaurant
                        )
                    }
                }

                else -> {
                    items(filteredComplexes, key = { "complex_${it.id}_${it.name}" }) { complex ->
                        CanteenComplexCard(
                            complex = complex,
                            expandedDishKeys = expandedDishKeys,
                            onToggleDish = { key ->
                                expandedDishKeys = if (key in expandedDishKeys) {
                                    expandedDishKeys - key
                                } else {
                                    expandedDishKeys + key
                                }
                            }
                        )
                    }

                    if (showBuffetSection) {
                        item(key = "buffet_header") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Буфет",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${menuState.buffetItems.size} поз.",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        item(key = "buffet_card") {
                            BuffetDishesCard(
                                dishes = menuState.buffetItems,
                                expandedDishKeys = expandedDishKeys,
                                onToggleDish = { key ->
                                    expandedDishKeys = if (key in expandedDishKeys) {
                                        expandedDishKeys - key
                                    } else {
                                        expandedDishKeys + key
                                    }
                                }
                            )
                        }
                    }
                }
            }
        } else {
            // Вкладка «Москвёнок»: баланс, пополнение, статус горячего питания и история операций
            item(key = "moskvenok_hero") {
                MoskvenokHeroCard(
                    meals = meals,
                    onTopUp = {
                        uriHandler.openUri(
                            "https://pay.mos.ru/mospaynew/newportal/catalog?category=115428561900&page=1&service=115428584530"
                        )
                    }
                )
            }

            item(key = "moskvenok_hot_meal") {
                HotMealStatusCard(meals = meals)
            }

            item(key = "moskvenok_history_title") {
                Text(
                    text = "История питания и покупок",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }

            if (meals.transactions.isEmpty()) {
                item(key = "moskvenok_empty") {
                    ExpressiveEmptyState(
                        title = "Здесь ничего нет",
                        subtitle = "История покупок и операций пуста",
                        icon = ReMeshIcons.Restaurant
                    )
                }
            } else {
                items(meals.transactions, key = { "tx_${it.id}_${it.timestamp}_${it.title}" }) { tx ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = if (LocalMeshModern.current) MaterialTheme.shapes.medium else ExpressiveCardShape,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tx.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = tx.timestamp,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Text(
                                text = if (tx.isDebit) {
                                    String.format(Locale.getDefault(), "-%.2f ₽", tx.amountRub)
                                } else {
                                    String.format(Locale.getDefault(), "+%.2f ₽", tx.amountRub)
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (tx.isDebit) MaterialTheme.colorScheme.onSurface else ScoreGreen
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FoodSegmentedTabs(
    activeTab: FoodSectionTab,
    onSelect: (FoodSectionTab) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = PillShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FoodSectionTab.entries.forEach { tab ->
                val selected = tab == activeTab
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(PillShape)
                        .clickable { onSelect(tab) },
                    shape = PillShape,
                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (tab == FoodSectionTab.MENU) ReMeshIcons.Restaurant else ReMeshIcons.CreditCard,
                            contentDescription = null,
                            tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MoskvenokMiniStrip(
    meals: MealsBalance,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = ReMeshIcons.CreditCard,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Карта «Москвёнок»",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val limitText = if (meals.dailyLimitRub != null && meals.dailyLimitRub > 0) {
                        "Лимит ${meals.dailyLimitRub.toInt()} ₽/день"
                    } else if (meals.cardId.isNotBlank()) {
                        "Счёт ${meals.cardId}"
                    } else {
                        "Баланс и операции"
                    }
                    Text(
                        text = limitText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = String.format(Locale.getDefault(), "%.2f ₽", meals.clientBalanceRub),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = ReMeshIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun DatePillCard(
    chip: MenuDayChip,
    selected: Boolean,
    onClick: () -> Unit
) {
    val containerColor = when {
        selected -> MaterialTheme.colorScheme.primary
        chip.isWeekend -> MaterialTheme.colorScheme.surfaceContainerLowest
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val contentColor = when {
        selected -> MaterialTheme.colorScheme.onPrimary
        chip.isWeekend -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
        else -> MaterialTheme.colorScheme.onSurface
    }
    Surface(
        modifier = Modifier
            .width(58.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = if (!selected && chip.isToday) {
            BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
        }
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = chip.shortDow,
                style = MaterialTheme.typography.labelSmall,
                color = contentColor.copy(alpha = if (selected) 0.9f else 0.75f),
                fontWeight = FontWeight.Medium
            )
            Text(
                text = chip.dayNum,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = contentColor
            )
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            selected && chip.isToday -> MaterialTheme.colorScheme.onPrimary
                            chip.isToday -> MaterialTheme.colorScheme.primary
                            else -> Color.Transparent
                        }
                    )
            )
        }
    }
}

@Composable
private fun CanteenComplexCard(
    complex: CanteenComplex,
    expandedDishKeys: Set<String>,
    onToggleDish: (String) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = if (LocalMeshModern.current) MaterialTheme.shapes.large else ExpressiveCardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Заголовок комплекса: название, категория, цена, ккал
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = PillShape,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = complex.category,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (complex.totalCalories > 0) {
                            Surface(
                                shape = PillShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                Text(
                                    text = "${complex.totalCalories} ккал",
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (complex.preorderAllowed) {
                            Surface(
                                shape = PillShape,
                                color = ScoreGreenContainer
                            ) {
                                Text(
                                    text = "Предзаказ",
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ScoreGreen
                                )
                            }
                        }
                    }

                    Text(
                        text = complex.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Text(
                    text = if (complex.priceRub > 0.0) {
                        formatRubles(complex.priceRub)
                    } else {
                        "Льгота"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (complex.priceRub > 0.0) MaterialTheme.colorScheme.onSurface else ScoreGreen
                )
            }

            if (complex.items.isNotEmpty()) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    complex.items.forEachIndexed { idx, dish ->
                        val dishKey = "c_${complex.id}_${dish.id}_$idx"
                        DishExpandableRow(
                            dish = dish,
                            expanded = dishKey in expandedDishKeys,
                            onClick = { onToggleDish(dishKey) }
                        )
                        if (idx < complex.items.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 4.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BuffetDishesCard(
    dishes: List<CanteenDish>,
    expandedDishKeys: Set<String>,
    onToggleDish: (String) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = if (LocalMeshModern.current) MaterialTheme.shapes.large else ExpressiveCardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            dishes.forEachIndexed { idx, dish ->
                val dishKey = "b_${dish.id}_$idx"
                DishExpandableRow(
                    dish = dish,
                    expanded = dishKey in expandedDishKeys,
                    showPrice = true,
                    onClick = { onToggleDish(dishKey) }
                )
                if (idx < dishes.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 4.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)
                    )
                }
            }
        }
    }
}

@Composable
private fun DishExpandableRow(
    dish: CanteenDish,
    expanded: Boolean,
    showPrice: Boolean = false,
    onClick: () -> Unit
) {
    val hasDetails = !dish.ingredients.isNullOrBlank() ||
        dish.protein != null || dish.fat != null || dish.carbohydrates != null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .then(if (hasDetails) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 6.dp, horizontal = 4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = dish.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val metaParts = buildList {
                    dish.weight?.let { add(it) }
                    dish.calories?.let { add("${it.toInt()} ккал") }
                }
                if (metaParts.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = metaParts.joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (showPrice && dish.priceRub > 0.0) {
                    Text(
                        text = formatRubles(dish.priceRub),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (hasDetails) {
                    Icon(
                        imageVector = if (expanded) ReMeshIcons.ExpandLess else ReMeshIcons.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = expanded && hasDetails,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (dish.protein != null || dish.fat != null || dish.carbohydrates != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        dish.protein?.let { MacroBadge(label = "Белки", value = "${formatOneDec(it)} г", modifier = Modifier.weight(1f)) }
                        dish.fat?.let { MacroBadge(label = "Жиры", value = "${formatOneDec(it)} г", modifier = Modifier.weight(1f)) }
                        dish.carbohydrates?.let { MacroBadge(label = "Углеводы", value = "${formatOneDec(it)} г", modifier = Modifier.weight(1f)) }
                    }
                }
                dish.ingredients?.let { ing ->
                    Text(
                        text = "Состав: $ing",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 17.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun MacroBadge(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun MoskvenokHeroCard(
    meals: MealsBalance,
    onTopUp: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = if (LocalMeshModern.current) MaterialTheme.shapes.large else ExpressiveHeroShape,
        colors = CardDefaults.cardColors(
            containerColor = MoskvionokBlueContainer
        )
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Карта «Москвёнок»",
                        style = MaterialTheme.typography.labelLarge,
                        color = MoskvionokBlue
                    )
                    ReMeshOdometerText(
                        value = String.format(Locale.getDefault(), "%.2f ₽", meals.clientBalanceRub),
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF01579B)
                    )
                }

                Icon(
                    imageVector = ReMeshIcons.CreditCard,
                    contentDescription = null,
                    tint = MoskvionokBlue,
                    modifier = Modifier.size(36.dp)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Лицевой счет: ${meals.cardId.ifBlank { "—" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF0277BD)
                )
                Text(
                    text = "Лимит: ${if (meals.dailyLimitRub != null && meals.dailyLimitRub > 0) "${meals.dailyLimitRub.toInt()} ₽/день" else "Не установлен"}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF0277BD)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Button(
                onClick = onTopUp,
                modifier = Modifier.fillMaxWidth(),
                shape = PillShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MoskvionokBlue
                )
            ) {
                Icon(
                    imageVector = ReMeshIcons.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Пополнить через MosPay (СБП)")
            }
        }
    }
}

@Composable
private fun HotMealStatusCard(meals: MealsBalance) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = if (LocalMeshModern.current) MaterialTheme.shapes.medium else ExpressiveCardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = ReMeshIcons.Restaurant,
                    contentDescription = null,
                    tint = if (meals.hotMealSubscribed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Горячее школьное питание",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (meals.hotMealSubscribed) "Комплексный обед подключен" else "Комплексный обед не подключен",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (meals.hotMealSubscribed) ScoreGreen else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Surface(
                shape = PillShape,
                color = if (meals.hotMealSubscribed) ScoreGreenContainer else MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    text = if (meals.hotMealSubscribed) "Активно" else "Не активно",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (meals.hotMealSubscribed) ScoreGreen else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun buildWeekMenuChips(today: LocalDate): List<MenuDayChip> {
    val dowLabels = mapOf(
        DayOfWeek.MONDAY to "Пн",
        DayOfWeek.TUESDAY to "Вт",
        DayOfWeek.WEDNESDAY to "Ср",
        DayOfWeek.THURSDAY to "Чт",
        DayOfWeek.FRIDAY to "Пт",
        DayOfWeek.SATURDAY to "Сб",
        DayOfWeek.SUNDAY to "Вс"
    )
    // Показываем текущую неделю (Пн–Вс) + следующие дни, чтобы всегда было 7–10 удобных дней
    val monday = today.with(DayOfWeek.MONDAY)
    val start = if (today.dayOfWeek == DayOfWeek.SATURDAY || today.dayOfWeek == DayOfWeek.SUNDAY) {
        today
    } else {
        monday
    }
    return (0..6).map { offset ->
        val d = start.plusDays(offset.toLong())
        MenuDayChip(
            date = d,
            iso = d.toString(),
            shortDow = dowLabels[d.dayOfWeek].orEmpty(),
            dayNum = d.dayOfMonth.toString(),
            isToday = d == today,
            isWeekend = d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY
        )
    }
}

private fun formatRussianDateHeader(date: LocalDate, today: LocalDate): String {
    val fmt = DateTimeFormatter.ofPattern("d MMMM", Locale("ru"))
    val base = date.format(fmt)
    return when (date) {
        today -> "Сегодня, $base"
        today.plusDays(1) -> "Завтра, $base"
        today.minusDays(1) -> "Вчера, $base"
        else -> {
            val dow = DateTimeFormatter.ofPattern("EEEE", Locale("ru")).format(date)
            "${dow.replaceFirstChar { it.uppercase() }}, $base"
        }
    }
}

private fun formatRubles(rub: Double): String {
    return if (rub % 1.0 == 0.0) {
        "${rub.toInt()} ₽"
    } else {
        String.format(Locale.getDefault(), "%.2f ₽", rub)
    }
}

private fun formatOneDec(v: Double): String {
    return if (v % 1.0 == 0.0) {
        v.toInt().toString()
    } else {
        String.format(Locale.getDefault(), "%.1f", v)
    }
}
