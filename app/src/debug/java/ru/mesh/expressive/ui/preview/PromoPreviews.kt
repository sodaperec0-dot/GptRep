package ru.mesh.expressive.ui.preview

import ru.mesh.expressive.ui.icons.ReMeshIcons
import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.ExpressiveFloatingDock
import ru.mesh.expressive.data.model.AttendanceDayRecord
import ru.mesh.expressive.data.model.EmiasRecord
import ru.mesh.expressive.data.model.HomeworkItem
import ru.mesh.expressive.data.model.LessonMaterialItem
import ru.mesh.expressive.data.model.LessonScheduleItem
import ru.mesh.expressive.data.model.MarkItem
import ru.mesh.expressive.data.model.MealTransaction
import ru.mesh.expressive.data.model.MealsBalance
import ru.mesh.expressive.data.model.PortfolioAchievementItem
import ru.mesh.expressive.data.model.RoundingLimits
import ru.mesh.expressive.data.model.SchoolVisitRecord
import ru.mesh.expressive.data.model.StudentProfile
import ru.mesh.expressive.data.model.StudyPeriodOption
import ru.mesh.expressive.data.model.SubjectSummary
import ru.mesh.expressive.ui.components.AiCopyTasksIcon
import ru.mesh.expressive.ui.components.ExpressiveIconButton
import ru.mesh.expressive.ui.components.M3ConnectedButtonGroup
import ru.mesh.expressive.ui.screens.DailyAttendanceTimelineCard
import ru.mesh.expressive.ui.screens.DashboardContent
import ru.mesh.expressive.ui.screens.DetailedLessonCard
import ru.mesh.expressive.ui.screens.EmiasCertificateCard
import ru.mesh.expressive.ui.screens.FixableMarksGroupCard
import ru.mesh.expressive.ui.screens.MarkCalculatorContent
import ru.mesh.expressive.ui.screens.PortfolioAchievementCard
import ru.mesh.expressive.ui.screens.StudyPeriodSelectorRow
import ru.mesh.expressive.ui.screens.SubjectMarksCard
import ru.mesh.expressive.ui.theme.ExpressiveCardShape
import ru.mesh.expressive.ui.theme.ExpressiveHeroShape
import ru.mesh.expressive.ui.theme.PillShape
import ru.mesh.expressive.ui.theme.ScoreGreenDark
import ru.mesh.expressive.ui.theme.ScoreGreenContainerDark
import ru.mesh.expressive.ui.viewmodel.DashboardDay
import ru.mesh.expressive.ui.viewmodel.MainTab

private val PinkMonetDarkScheme = darkColorScheme(
    primary = Color(0xFFF2B8D6),
    onPrimary = Color(0xFF4E1E39),
    primaryContainer = Color(0xFF693450),
    onPrimaryContainer = Color(0xFFFFD8EB),
    secondary = Color(0xFFDEC0CE),
    onSecondary = Color(0xFF3F2A36),
    secondaryContainer = Color(0xFF57404D),
    onSecondaryContainer = Color(0xFFFBDBE9),
    tertiary = Color(0xFFF3BA9B),
    onTertiary = Color(0xFF4A2713),
    tertiaryContainer = Color(0xFF643D26),
    onTertiaryContainer = Color(0xFFFFDBCA),
    background = Color(0xFF151214),
    onBackground = Color(0xFFEAE0E4),
    surface = Color(0xFF151214),
    onSurface = Color(0xFFEAE0E4),
    surfaceVariant = Color(0xFF4E4449),
    onSurfaceVariant = Color(0xFFD1C3C9),
    outline = Color(0xFF9A8D93),
    outlineVariant = Color(0xFF4E4449),
    surfaceContainerLowest = Color(0xFF100D0F),
    surfaceContainerLow = Color(0xFF1E1A1C),
    surfaceContainer = Color(0xFF221E20),
    surfaceContainerHigh = Color(0xFF2D282A),
    surfaceContainerHighest = Color(0xFF383235),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005)
)

@Composable
private fun PromoPinkMonetTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PinkMonetDarkScheme
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            content = content
        )
    }
}

@Composable
private fun PromoBottomDock(tab: MainTab) {
    ExpressiveFloatingDock(
        currentTab = tab,
        onTabSelected = {}
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Preview(showBackground = true, widthDp = 412, heightDp = 64, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun PromoCdzTopBarPreview() {
    PromoPinkMonetTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface
        ) {
            TopAppBar(
                windowInsets = WindowInsets(0.dp),
                title = {
                    Text(
                        text = "ЦДЗ · Алгебра",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    ExpressiveIconButton(tooltipText = "Закрыть", onClick = {}) {
                        Icon(ReMeshIcons.Close, contentDescription = "Закрыть")
                    }
                },
                actions = {
                    ExpressiveIconButton(tooltipText = "Копировать задания в JSON для ИИ", onClick = {}) {
                        AiCopyTasksIcon()
                    }
                    ExpressiveIconButton(tooltipText = "Обновить", onClick = {}) {
                        Icon(ReMeshIcons.Refresh, contentDescription = "Обновить")
                    }
                    ExpressiveIconButton(tooltipText = "В браузере", onClick = {}) {
                        Icon(ReMeshIcons.OpenInBrowser, contentDescription = "В браузере")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 834, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun PromoDashboardPinkPreview() {
    PromoPinkMonetTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
        ) {
            DashboardContent(
                profile = StudentProfile(
                    firstName = "Александр",
                    lastName = "Смирнов",
                    className = "10 «А»",
                    schoolName = "Школа № 1502",
                    gpa = 4.86
                ),
                scheduleToday = listOf(
                    LessonScheduleItem(
                        id = "1",
                        lessonNumber = 1,
                        subject = "Алгебра и начала анализа",
                        room = "304",
                        startTime = "08:30",
                        endTime = "09:15",
                        teacherName = "Иванова Е. В.",
                        isOngoing = false,
                        mark = 5,
                        rawMark = "5"
                    ),
                    LessonScheduleItem(
                        id = "2",
                        lessonNumber = 2,
                        subject = "Информатика",
                        room = "214",
                        startTime = "09:30",
                        endTime = "10:15",
                        teacherName = "Петров С. А.",
                        isOngoing = true,
                        testMaterials = listOf(LessonMaterialItem("ЦДЗ: Логарифмы"))
                    ),
                    LessonScheduleItem(
                        id = "3",
                        lessonNumber = 3,
                        subject = "Физика",
                        room = "108",
                        startTime = "10:30",
                        endTime = "11:15",
                        teacherName = "Сидорова М. Н.",
                        isOngoing = false
                    )
                ),
                scheduleTomorrow = emptyList(),
                homeworkList = listOf(
                    HomeworkItem(
                        id = "101",
                        subject = "Алгебра",
                        description = "Цифровой тест ЦДЗ: Логарифмические уравнения",
                        dueDate = "Завтра",
                        isDone = false,
                        hasDigitalTest = true
                    ),
                    HomeworkItem(
                        id = "102",
                        subject = "Физика",
                        description = "Закон сохранения импульса, задачи 12–16",
                        dueDate = "Завтра",
                        isDone = false
                    )
                ),
                meals = MealsBalance(clientBalanceRub = 480.50),
                dashboardDay = DashboardDay.TODAY,
                isCompactSchedule = false,
                isRefreshing = false,
                activeGpa = 4.86,
                isLoggedIn = true,
                onRefresh = {},
                onNavigate = {},
                onSelectDashboardDay = {},
                onOpenLessonDetails = { _, _ -> },
                onOpenHomeworkDetails = {},
                onToggleHomework = {},
                vacationsCard = {}
            )
            Box(modifier = Modifier.align(Alignment.BottomCenter)) {
                PromoBottomDock(tab = MainTab.DASHBOARD)
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 834, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun PromoMarksPinkPreview() {
    val periods = listOf(
        StudyPeriodOption(id = "1", title = "1 четв.", shortTitle = "1", isCurrent = false),
        StudyPeriodOption(id = "2", title = "2 четв.", shortTitle = "2", isCurrent = true),
        StudyPeriodOption(id = "3", title = "3 четв.", shortTitle = "3", isCurrent = false),
        StudyPeriodOption(id = "all", title = "Весь год", shortTitle = "Все", isCurrent = false)
    )
    val subjects = listOf(
        SubjectSummary(
            subject = "Алгебра и начала анализа",
            averageMark = 4.25,
            teacher = "Иванова Е. В.",
            marks = listOf(
                MarkItem(id = "m1", subject = "Алгебра", value = 5, rawValue = "5", weight = 1.0, date = "2026-11-24"),
                MarkItem(id = "m2", subject = "Алгебра", value = 4, rawValue = "4", weight = 2.0, date = "2026-11-21"),
                MarkItem(id = "m3", subject = "Алгебра", value = 4, rawValue = "4", weight = 1.0, date = "2026-11-18")
            )
        ),
        SubjectSummary(
            subject = "Информатика и ИКТ",
            averageMark = 5.00,
            teacher = "Петров С. А.",
            marks = listOf(
                MarkItem(id = "m5", subject = "Информатика", value = 5, rawValue = "5", weight = 2.0, date = "2026-11-25"),
                MarkItem(id = "m6", subject = "Информатика", value = 5, rawValue = "5", weight = 1.0, date = "2026-11-19")
            )
        ),
        SubjectSummary(
            subject = "Физика",
            averageMark = 4.67,
            teacher = "Сидорова М. Н.",
            marks = listOf(
                MarkItem(id = "m7", subject = "Физика", value = 5, rawValue = "5", weight = 1.0, date = "2026-11-22"),
                MarkItem(id = "m8", subject = "Физика", value = 4, rawValue = "4", weight = 1.0, date = "2026-11-16"),
                MarkItem(id = "m9", subject = "Физика", value = 5, rawValue = "5", weight = 1.0, date = "2026-11-10")
            )
        )
    )
    PromoPinkMonetTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(top = 16.dp, bottom = 100.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Оценки",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Честный GPA · Взвешенный",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "4.86",
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
                item {
                    StudyPeriodSelectorRow(
                        periods = periods,
                        selectedPeriod = periods[1],
                        onPeriodSelected = {}
                    )
                }
                item {
                    FixableMarksGroupCard(
                        fixableMarks = listOf(
                            MarkItem(
                                id = "fix1",
                                subject = "Химия",
                                value = 2,
                                rawValue = "2.",
                                isPoint = true,
                                pointDate = "2026-12-03",
                                date = "2026-11-26",
                                controlFormName = "Самостоятельная работа"
                            )
                        )
                    )
                }
                items(subjects, key = { it.subject }) { subj ->
                    SubjectMarksCard(
                        subjectSummary = subj,
                        showWeightedGpa = true,
                        onOpenCalculator = {}
                    )
                }
            }
            Box(modifier = Modifier.align(Alignment.BottomCenter)) {
                PromoBottomDock(tab = MainTab.MARKS)
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 834, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun PromoSchedulePinkPreview() {
    val days = listOf("Пн", "Вт", "Ср", "Чт", "Пт")
    val lessons = listOf(
        LessonScheduleItem(
            id = "s1",
            lessonNumber = 1,
            subject = "Алгебра и начала анализа",
            room = "304",
            startTime = "08:30",
            endTime = "09:15",
            teacherName = "Иванова Е. В.",
            topic = "Логарифмические уравнения",
            homework = "ЦДЗ: Вариант 2",
            mark = 5,
            rawMark = "5",
            testMaterials = listOf(LessonMaterialItem("ЦДЗ: Логарифмы"))
        ),
        LessonScheduleItem(
            id = "s2",
            lessonNumber = 2,
            subject = "Информатика",
            room = "214",
            startTime = "09:30",
            endTime = "10:15",
            teacherName = "Петров С. А.",
            topic = "Динамическое программирование",
            isOngoing = true
        ),
        LessonScheduleItem(
            id = "s3",
            lessonNumber = 3,
            subject = "Физика",
            room = "108",
            startTime = "10:30",
            endTime = "11:15",
            teacherName = "Сидорова М. Н.",
            topic = "Закон сохранения импульса",
            homework = "§ 19, упр. 4"
        ),
        LessonScheduleItem(
            id = "s4",
            lessonNumber = 4,
            subject = "Английский язык",
            room = "412",
            startTime = "11:35",
            endTime = "12:20",
            teacherName = "Волкова А. Д.",
            topic = "Academic Writing & Essays"
        )
    )
    PromoPinkMonetTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(top = 16.dp, bottom = 100.dp)
            ) {
                item {
                    Text(
                        text = "Расписание",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                item {
                    M3ConnectedButtonGroup(
                        items = days,
                        selectedItem = "Чт",
                        onItemSelected = {},
                        label = { it },
                        showCheckmark = true,
                        scrollable = false,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                items(lessons, key = { it.id }) { lesson ->
                    DetailedLessonCard(lesson = lesson, isCompact = false)
                }
            }
            Box(modifier = Modifier.align(Alignment.BottomCenter)) {
                PromoBottomDock(tab = MainTab.SCHEDULE)
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 834, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun PromoCalcBeforePinkPreview() {
    PromoPinkMonetTheme {
        MarkCalculatorContent(
            subject = SubjectSummary(
                subject = "Алгебра и начала анализа",
                averageMark = 4.25,
                marks = listOf(
                    MarkItem(id = "1", value = 5, rawValue = "5", weight = 1.0, date = "2026-11-12"),
                    MarkItem(id = "2", value = 4, rawValue = "4", weight = 2.0, date = "2026-11-18"),
                    MarkItem(id = "3", value = 4, rawValue = "4", weight = 1.0, date = "2026-11-22")
                )
            ),
            roundingLimits = RoundingLimits(three = 2.60, four = 3.60, five = 4.60, isFromServer = true)
        )
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 834, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun PromoCalcAfterPinkPreview() {
    PromoPinkMonetTheme {
        MarkCalculatorContent(
            subject = SubjectSummary(
                subject = "Алгебра и начала анализа",
                averageMark = 4.63,
                marks = listOf(
                    MarkItem(id = "1", value = 5, rawValue = "5", weight = 1.0, date = "2026-11-12"),
                    MarkItem(id = "2", value = 4, rawValue = "4", weight = 2.0, date = "2026-11-18"),
                    MarkItem(id = "3", value = 4, rawValue = "4", weight = 1.0, date = "2026-11-22"),
                    MarkItem(id = "4", value = 5, rawValue = "5", weight = 2.0, date = "2026-11-26"),
                    MarkItem(id = "5", value = 5, rawValue = "5", weight = 2.0, date = "2026-11-28")
                )
            ),
            roundingLimits = RoundingLimits(three = 2.60, four = 3.60, five = 4.60, isFromServer = true)
        )
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 834, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun PromoMealsPinkPreview() {
    val transactions = listOf(
        MealTransaction(id = "1", title = "Комбо-обед школьный", amountRub = 185.00, timestamp = "Сегодня, 11:42", isDebit = true),
        MealTransaction(id = "2", title = "Булочка с корицей и сок", amountRub = 92.50, timestamp = "Вчера, 10:25", isDebit = true),
        MealTransaction(id = "3", title = "Пополнение MosPay СБП", amountRub = 500.00, timestamp = "25 нояб., 19:10", isDebit = false)
    )
    PromoPinkMonetTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(top = 16.dp, bottom = 110.dp)
            ) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = ExpressiveHeroShape,
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF15334D))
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
                                        color = Color(0xFF70C5FF)
                                    )
                                    Text(
                                        text = "480.50 ₽",
                                        style = MaterialTheme.typography.headlineLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFD6EEFF)
                                    )
                                }
                                Icon(
                                    imageVector = ReMeshIcons.CreditCard,
                                    contentDescription = null,
                                    tint = Color(0xFF70C5FF),
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Лицевой счет: 77492018", style = MaterialTheme.typography.bodySmall, color = Color(0xFFA7D4F5))
                                Text("Лимит: 350 ₽/день", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = Color(0xFFA7D4F5))
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                            Button(
                                onClick = {},
                                modifier = Modifier.fillMaxWidth(),
                                shape = PillShape,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF70C5FF), contentColor = Color(0xFF062742))
                            ) {
                                Icon(imageVector = ReMeshIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.size(8.dp))
                                Text("Пополнить через MosPay (СБП)", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = ExpressiveCardShape,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(ReMeshIcons.Restaurant, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                                Spacer(modifier = Modifier.size(12.dp))
                                Column {
                                    Text("Горячее школьное питание", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text("Комплексный обед подключен", style = MaterialTheme.typography.bodySmall, color = ScoreGreenDark)
                                }
                            }
                            Surface(shape = PillShape, color = ScoreGreenContainerDark) {
                                Text("Активно", modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = ScoreGreenDark)
                            }
                        }
                    }
                }
                item {
                    Text("История питания и покупок", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                items(transactions, key = { it.id }) { tx ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = ExpressiveCardShape,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tx.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                Text(tx.timestamp, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(
                                text = if (tx.isDebit) "-${String.format(java.util.Locale.US, "%.2f", tx.amountRub)} ₽" else "+${String.format(java.util.Locale.US, "%.2f", tx.amountRub)} ₽",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (tx.isDebit) MaterialTheme.colorScheme.onSurface else ScoreGreenDark
                            )
                        }
                    }
                }
            }
            Box(modifier = Modifier.align(Alignment.BottomCenter)) {
                PromoBottomDock(tab = MainTab.DASHBOARD)
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 834, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun PromoAttendancePinkPreview() {
    val emias = EmiasRecord(
        id = "e1",
        certificateNumber = "089142-26",
        clinicName = "ДГП № 122 · Филиал 2",
        startDate = "10.11.2026",
        endDate = "14.11.2026",
        physicalCultureExemptionUntil = "28.11.2026",
        status = "Действительна"
    )
    val days = listOf(
        AttendanceDayRecord(
            rawDate = "2026-11-28",
            dateFormatted = "28 ноября",
            dayOfWeek = "Суббота",
            isToday = true,
            visit = SchoolVisitRecord(date = "28 ноября", timeIn = "08:19", timeOut = "14:42", duration = "6 ч 23 мин")
        ),
        AttendanceDayRecord(
            rawDate = "2026-11-27",
            dateFormatted = "27 ноября",
            dayOfWeek = "Пятница",
            visit = SchoolVisitRecord(date = "27 ноября", timeIn = "08:14", timeOut = "15:10", duration = "6 ч 56 мин")
        )
    )
    PromoPinkMonetTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(top = 16.dp, bottom = 110.dp)
            ) {
                item {
                    Text("Посещаемость и ЕМИАС", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                }
                item {
                    Text("Справки ЕМИАС", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                item {
                    EmiasCertificateCard(cert = emias)
                }
                item {
                    Text("Хроника по дням", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                items(days, key = { it.rawDate }) { day ->
                    DailyAttendanceTimelineCard(record = day)
                }
            }
            Box(modifier = Modifier.align(Alignment.BottomCenter)) {
                PromoBottomDock(tab = MainTab.DASHBOARD)
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 834, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun PromoPortfolioPinkPreview() {
    val cats = listOf("Все", "Наука", "Спорт", "Культура")
    val itemsList = listOf(
        PortfolioAchievementItem(
            id = 1,
            title = "Всероссийская олимпиада по информатике",
            category = "Наука и олимпиады",
            level = "Региональный этап",
            type = "Призёр",
            date = "18.11.2026",
            organization = "ЦПМ · Департамент образования"
        ),
        PortfolioAchievementItem(
            id = 2,
            title = "Московская математическая олимпиада",
            category = "Наука",
            level = "Городской этап",
            type = "Победитель",
            date = "04.11.2026",
            organization = "МГУ · Мехмат"
        ),
        PortfolioAchievementItem(
            id = 3,
            title = "Хакатон «Технологии будущего»",
            category = "Наука",
            level = "Школьный этап",
            type = "1 место",
            date = "22.10.2026",
            organization = "Школа № 1502"
        )
    )
    PromoPinkMonetTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(top = 16.dp)) {
                Text(
                    text = "Портфолио",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    cats.forEach { cat ->
                        val sel = cat == "Наука"
                        FilterChip(
                            selected = sel,
                            onClick = {},
                            label = { Text(cat, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal) },
                            shape = PillShape,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(itemsList, key = { it.id }) { item ->
                        PortfolioAchievementCard(item = item)
                    }
                }
            }
            Box(modifier = Modifier.align(Alignment.BottomCenter)) {
                PromoBottomDock(tab = MainTab.DASHBOARD)
            }
        }
    }
}
