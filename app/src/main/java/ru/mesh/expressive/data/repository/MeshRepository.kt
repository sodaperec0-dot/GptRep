package ru.mesh.expressive.data.repository

import okhttp3.MediaType.Companion.toMediaType

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.CancellationException
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import ru.mesh.expressive.util.LessonPhotoTarget
import ru.mesh.expressive.data.local.SessionManager
import ru.mesh.expressive.data.model.*
import ru.mesh.expressive.util.replacementOriginal
import ru.mesh.expressive.util.attendanceFromMark
import ru.mesh.expressive.util.recordedAbsence
import ru.mesh.expressive.data.remote.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AutoCompleteResult(
    val completedCount: Int,
    val totalStarsEarned: Int,
    val message: String
)

internal data class ParsedHomeworkMaterialsAmount(
    val hasDigitalTest: Boolean,
    val refs: List<HomeworkMaterialRef>,
    val totalCount: Int
)

internal fun isExplicitDigitalTest(
    type: String?,
    typeName: String?,
    actionId: Int? = null
): Boolean {
    if (actionId == 1) return true
    val normType = type.orEmpty().trim().lowercase()
    val normTypeName = typeName.orEmpty().trim().lowercase()
    return normType in DIGITAL_TEST_MATERIAL_TYPES ||
        normType.contains("test") ||
        normTypeName.contains("тест") ||
        normTypeName.contains("кратковремен") ||
        normTypeName.contains("цдз")
}

internal fun partitionTestAndFileMaterials(
    files: List<LessonMaterialItem>,
    tests: List<LessonMaterialItem>
): Pair<List<LessonMaterialItem>, List<LessonMaterialItem>> {
    val normalizedFiles = mutableListOf<LessonMaterialItem>()
    val normalizedTests = tests.map { if (it.isFile) it.copy(isFile = false) else it }.toMutableList()
    files.forEach { item ->
        if (isExplicitDigitalTest(type = null, typeName = item.typeName)) {
            normalizedTests.add(item.copy(isFile = false))
        } else {
            normalizedFiles.add(item)
        }
    }
    return normalizedFiles.distinctBy { "${it.title}_${it.url}" } to
        normalizedTests.distinctBy { "${it.title}_${it.url}" }
}

internal fun isDigitalTestMaterial(
    isHomeworkMaterial: Boolean,
    selectedMode: String?,
    type: String,
    typeName: String,
    actionName: String,
    title: String,
    actionId: Int? = null
): Boolean {
    if (isExplicitDigitalTest(type, typeName, actionId)) return true

    val mode = selectedMode.orEmpty().trim().lowercase()
    if (mode == "homework_creation") return false
    if (type in LESSON_SCENARIO_MATERIAL_TYPES) return false
    if (actionName.contains("изучить")) return false

    if (!isHomeworkMaterial) return false
    if (mode == "learn") return false
    if (mode == "execute") return true

    return title.contains("тест") ||
        actionName.contains("пройти") ||
        actionName.contains("выполнить")
}

internal fun parseHomeworkMaterialsAmount(
    materialsAmount: com.google.gson.JsonElement?,
    homeworkEntryStudentId: Long?
): ParsedHomeworkMaterialsAmount {
    if (materialsAmount == null || !materialsAmount.isJsonArray) {
        return ParsedHomeworkMaterialsAmount(false, emptyList(), 0)
    }
    var hasDigitalTest = false
    var totalCount = 0
    val refs = mutableListOf<HomeworkMaterialRef>()
    try {
        for (el in materialsAmount.asJsonArray) {
            if (!el.isJsonObject) {
                totalCount += 1
                continue
            }
            val obj = el.asJsonObject
            val mode = obj.get("selected_mode")
                ?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
            val uuidsArr = obj.get("uuids")
                ?.takeIf { it.isJsonArray }?.asJsonArray
            val amount = obj.get("amount")
                ?.takeIf { it.isJsonPrimitive }?.asInt ?: 0
            val uuids = uuidsArr?.mapNotNull { u ->
                u.takeIf { !it.isJsonNull }?.asString?.trim()?.takeIf { it.isNotBlank() }
            }.orEmpty()

            totalCount += when {
                uuids.isNotEmpty() -> uuids.size
                amount > 0 -> amount
                else -> 1
            }

            if (mode.equals("execute", ignoreCase = true) && (uuids.isNotEmpty() || amount > 0)) {
                hasDigitalTest = true
            }

            val resolvedMode = mode.ifBlank { "learn" }
            uuids.forEach { uuid ->
                refs.add(
                    HomeworkMaterialRef(
                        uuid = uuid,
                        selectedMode = resolvedMode,
                        homeworkEntryStudentId = homeworkEntryStudentId
                    )
                )
            }
        }
    } catch (_: Exception) {}
    return ParsedHomeworkMaterialsAmount(
        hasDigitalTest = hasDigitalTest,
        refs = refs.distinctBy { "${it.uuid}_${it.selectedMode}" },
        totalCount = totalCount
    )
}

internal fun mergeHomeworkLists(
    primaryHwList: List<HomeworkItem>,
    extraHwList: List<HomeworkItem>
): List<HomeworkItem> {
    fun identity(item: HomeworkItem) = ru.mesh.expressive.shared.HomeworkIdentity(
        item.homeworkEntryStudentId, item.lessonId, item.subject, item.description,
        item.rawTargetDate.ifBlank { item.rawDueDate }
    )
    val merged = mutableListOf<HomeworkItem>()
    (primaryHwList + extraHwList).forEach { item ->
        val matches = merged.indices.filter { index ->
            ru.mesh.expressive.shared.sameHomework(identity(merged[index]), identity(item))
        }
        val index = matches.singleOrNull()
        if (index == null) {
            merged.add(item)
        } else {
            val existing = merged[index]
            merged[index] = existing.copy(
                lessonId = existing.lessonId ?: item.lessonId,
                homeworkEntryStudentId = existing.homeworkEntryStudentId ?: item.homeworkEntryStudentId,
                hasDigitalTest = existing.hasDigitalTest || item.hasDigitalTest,
                digitalTestUrl = existing.digitalTestUrl ?: item.digitalTestUrl,
                materialsCount = maxOf(existing.materialsCount, item.materialsCount),
                materialRefs = (existing.materialRefs.orEmpty() + item.materialRefs.orEmpty()).distinct()
            )
        }
    }
    return merged
}

/**
 * Определяет, является ли запись из рейтинга/списка класса текущим пользователем.
 * Сравнивает по gamificationId и profileId; сравнение по ФИО (имя + фамилия) используется
 * только как fallback, когда оба идентификатора отсутствуют.
 */
internal fun isCurrentUserRatingItem(
    item: PersonRatingItem,
    myGamifId: String,
    myProfileId: Long,
    myFirstName: String,
    myLastName: String
): Boolean {
    if (myGamifId.isNotBlank() && item.gamificationId.equals(myGamifId, ignoreCase = true)) {
        return true
    }
    if (myProfileId > 0L && item.profileId == myProfileId) {
        return true
    }
    if (myGamifId.isBlank() && myProfileId <= 0L &&
        myFirstName.isNotBlank() && myLastName.isNotBlank()
    ) {
        return item.firstName.trim().equals(myFirstName.trim(), ignoreCase = true) &&
            item.lastName.trim().equals(myLastName.trim(), ignoreCase = true)
    }
    return false
}

object DemoMockDataProvider {
    val studentProfile = StudentProfile(
        id = "demo_student_1",
        personId = 999001L,
        contingentGuid = "00000000-0000-0000-0000-000000000001",
        classUid = "demo_class_uid_1",
        classUnitId = 10001L,
        classLevelId = 8,
        firstName = "Алексей",
        lastName = "Смирнов",
        middleName = "Иванович",
        className = "8-Б",
        schoolName = "ГБОУ Лицей № 1580",
        gpa = 4.67
    )

    val scheduleToday = listOf(
        LessonScheduleItem(
            id = "demo_1",
            subject = "Алгебра",
            lessonNumber = 1,
            startTime = "08:30",
            endTime = "09:15",
            room = "Каб. 304",
            teacherName = "Иванова Е.А.",
            mark = 5,
            rawMark = "5*",
            isPointCorrected = true,
            hasCorrection = true,
            markWeight = 1.5,
            markControlForm = "Контрольная работа",
            markComment = "Работа пересдана, точка исправлена на отлично",
            homework = "№ 244 (а, б), № 248"
        ),
        LessonScheduleItem(
            id = "demo_2",
            subject = "Физика",
            lessonNumber = 2,
            startTime = "09:30",
            endTime = "10:15",
            room = "Каб. 210",
            teacherName = "Петров С.В.",
            homework = "Параграф 14, вопросы 1-5",
            isReplacement = true,
            originalRoom = "Каб. 208"
        ),
        LessonScheduleItem(
            id = "demo_3",
            subject = "Русский язык",
            lessonNumber = 3,
            startTime = "10:35",
            endTime = "11:20",
            room = "Каб. 412",
            teacherName = "Смирнова О.Н.",
            mark = 4,
            homework = "Упр. 118 по заданию",
            isControlWork = true
        ),
        LessonScheduleItem(
            id = "demo_4",
            subject = "Литература",
            lessonNumber = 4,
            startTime = "11:40",
            endTime = "12:25",
            room = "Каб. 412",
            teacherName = "Смирнова О.Н.",
            homework = "Читать гл. 3-4"
        ),
        LessonScheduleItem(
            id = "demo_5",
            subject = "История",
            lessonNumber = 5,
            startTime = "12:45",
            endTime = "13:30",
            room = "Каб. 108",
            teacherName = "Ковалев Д.М.",
            mark = 5,
            homework = "Конспект в тетради"
        ),
        LessonScheduleItem(
            id = "demo_pt",
            subject = "Химия",
            lessonNumber = 6,
            startTime = "13:45",
            endTime = "14:30",
            room = "Каб. 302",
            teacherName = "Морозова Т.В.",
            rawMark = "•",
            isPoint = true,
            pointDate = "2026-12-15",
            markControlForm = "Самостоятельная работа",
            homework = "Таблица растворимости"
        )
    )

    val homeworkList = listOf(
        HomeworkItem(
            id = "hw_1",
            subject = "Алгебра",
            description = "№ 244 (а, б), № 248 на стр. 62",
            date = "18 августа",
            dueDate = "19 августа",
            isDone = false
        ),
        HomeworkItem(
            id = "hw_2",
            subject = "Физика",
            description = "Параграф 14, ответить на вопросы в конце",
            date = "18 августа",
            dueDate = "19 августа",
            isDone = true
        )
    )

    val subjectSummaries = listOf(
        SubjectSummary(
            subject = "Алгебра",
            averageMark = 4.80,
            finalMark = "5",
            marks = listOf(
                MarkItem(
                    id = "m1",
                    subject = "Алгебра",
                    value = 5,
                    rawValue = "5*",
                    weight = 1.5,
                    date = "15.08",
                    topic = "Квадратные уравнения",
                    controlFormName = "Контрольная работа",
                    comment = "Работа пересдана, точка закрыта на отлично",
                    isPointCorrected = true,
                    hasCorrection = true
                ),
                MarkItem(id = "m2", subject = "Алгебра", value = 5, weight = 1.5, date = "12.08", topic = "Контрольная работа", isExam = true),
                MarkItem(id = "m3", subject = "Алгебра", value = 4, rawValue = "4", weight = 1.0, date = "08.08", topic = "Самостоятельная работа", controlFormName = "Самостоятельная работа"),
                MarkItem(
                    id = "m_pt",
                    subject = "Алгебра",
                    value = 0,
                    rawValue = ".",
                    weight = 1.0,
                    date = "18.08",
                    topic = "Тест по формулам",
                    isPoint = true,
                    pointDate = "2026-12-15"
                )
            ),
            periods = listOf(
                SubjectPeriodInfo(title = "1 четверть", average = 4.80, value = "4.80", fixedValue = "5"),
                SubjectPeriodInfo(title = "2 четверть", average = 4.75, value = "4.75", fixedValue = null)
            ),
            targetMark = 4.60,
            teacher = "Иванова Е.А."
        ),
        SubjectSummary(
            subject = "Физическая культура",
            averageMark = 0.0,
            finalMark = "З",
            marks = listOf(
                MarkItem(id = "m_pe1", subject = "Физическая культура", value = 5, rawValue = "З", weight = 1.0, date = "14.08", topic = "Нормативы ГТО")
            ),
            periods = listOf(
                SubjectPeriodInfo(title = "1 четверть", average = 0.0, value = "", fixedValue = "З"),
                SubjectPeriodInfo(title = "2 четверть", average = 0.0, value = "", fixedValue = null)
            ),
            teacher = "Семенов В.А."
        ),
        SubjectSummary(
            subject = "Изобразительное искусство",
            averageMark = 0.0,
            finalMark = "А",
            marks = listOf(
                MarkItem(id = "m_art1", subject = "Изобразительное искусство", value = 5, rawValue = "А", weight = 1.0, date = "13.08", topic = "Натюрморт акварелью")
            ),
            periods = listOf(
                SubjectPeriodInfo(title = "1 четверть", average = 0.0, value = "", fixedValue = "А"),
                SubjectPeriodInfo(title = "2 четверть", average = 0.0, value = "", fixedValue = null)
            ),
            teacher = "Кузнецова Е.П."
        ),
        SubjectSummary(
            subject = "ОБЖ",
            averageMark = 0.0,
            finalMark = "ОСВ",
            marks = emptyList(),
            periods = listOf(
                SubjectPeriodInfo(title = "1 четверть", average = 0.0, value = "", fixedValue = "ОСВ")
            ),
            teacher = "Громов А.С."
        ),
        SubjectSummary(
            subject = "Физика",
            averageMark = 4.50,
            finalMark = "4",
            marks = listOf(
                MarkItem(id = "m4", subject = "Физика", value = 5, weight = 1.0, date = "14.08", topic = "Законы Ньютона"),
                MarkItem(id = "m5", subject = "Физика", value = 4, rawValue = "4", weight = 1.0, date = "10.08", topic = "Лабораторная работа")
            ),
            periods = listOf(
                SubjectPeriodInfo(title = "1 четверть", average = 4.50, value = "4.50", fixedValue = "4")
            ),
            targetMark = 4.60,
            teacher = "Петров С.В."
        ),
        SubjectSummary(
            subject = "Русский язык",
            averageMark = 4.70,
            finalMark = "5",
            marks = listOf(
                MarkItem(id = "m6", subject = "Русский язык", value = 5, weight = 1.0, date = "16.08", topic = "Причастный оборот"),
                MarkItem(id = "m7", subject = "Русский язык", value = 4, rawValue = "4", weight = 1.0, date = "11.08", topic = "Диктант")
            ),
            periods = listOf(
                SubjectPeriodInfo(title = "1 четверть", average = 4.70, value = "4.70", fixedValue = "5")
            ),
            targetMark = 4.60,
            teacher = "Смирнова О.Н."
        )
    )

    val gamificationProfile = GamificationProfile(
        id = 10001L,
        gamificationId = "DEMO1001",
        coinsCount = 50,
        coinsSpent = 120,
        level = 3,
        currentXp = 450,
        nextLevelXp = 1000,
        dailyGiftAvailable = true,
        infiniteStarsOverride = false
    )

    val starLeaders = listOf(
        StarLeaderItem(rank = 1, name = "Алексей Смирнов (Вы)", className = "8-Б", spentStars = 120, gamificationId = "DEMO1001", isCurrentUser = true),
        StarLeaderItem(rank = 2, name = "Дарья В.", className = "8-Б", spentStars = 80, gamificationId = "DEMO1002"),
        StarLeaderItem(rank = 3, name = "Иван К.", className = "8-Б", spentStars = 50, gamificationId = "DEMO1003"),
        StarLeaderItem(rank = 4, name = "Мария П.", className = "8-Б", spentStars = 30, gamificationId = "DEMO1004"),
        StarLeaderItem(rank = 5, name = "Никита С.", className = "8-Б", spentStars = 0, gamificationId = "DEMO1005")
    )

    val classmates = listOf(
        ClassmateItem(profileId = 1L, gamificationId = "DEMO1001", firstName = "Алексей", lastName = "Смирнов", rank = 1, spentStars = 120, isCurrentUser = true),
        ClassmateItem(profileId = 2L, gamificationId = "DEMO1002", firstName = "Дарья", lastName = "Васильева", rank = 2, spentStars = 80, isBirthdayToday = true),
        ClassmateItem(profileId = 3L, gamificationId = "DEMO1003", firstName = "Иван", lastName = "Кузнецов", rank = 3, spentStars = 50),
        ClassmateItem(profileId = 4L, gamificationId = "DEMO1004", firstName = "Мария", lastName = "Попова", rank = 4, spentStars = 30),
        ClassmateItem(profileId = 5L, gamificationId = "DEMO1005", firstName = "Никита", lastName = "Соколов", rank = 5, spentStars = 0)
    )

    val rewards = listOf(
        RewardItem(id = "306", title = "Брдыщ", costStars = 150, remainingStock = 3352, animationUrl = "https://school.mos.ru/storage/gamification/rewards/animations/Brdish_160.webp", iconName = "https://school.mos.ru/storage/gamification/rewards/images/small/Brdish_160.png"),
        RewardItem(id = "305", title = "Манул", costStars = 250, remainingStock = 3266, animationUrl = "https://school.mos.ru/storage/gamification/rewards/animations/Manul_kid_160.webp", iconName = "https://school.mos.ru/storage/gamification/rewards/images/small/Manul_kid_1600.png"),
        RewardItem(id = "304", title = "Черемша", costStars = 250, remainingStock = 4525, animationUrl = "https://school.mos.ru/storage/gamification/rewards/animations/Cheremsha_160.webp", iconName = "https://school.mos.ru/storage/gamification/rewards/images/small/Cheremsha_160.png"),
        RewardItem(id = "303", title = "Гиацинт", costStars = 200, remainingStock = 2547, animationUrl = "https://school.mos.ru/storage/gamification/rewards/animations/Гиацинт.webp", iconName = "https://school.mos.ru/storage/gamification/rewards/images/small/Гиацинт_160.png"),
        RewardItem(id = "302", title = "Робот на ДР", costStars = 200, remainingStock = 3354, animationUrl = "https://school.mos.ru/storage/gamification/rewards/animations/Robot_kid_160.webp", iconName = "https://school.mos.ru/storage/gamification/rewards/images/small/Robot_kid_160.png"),
        RewardItem(id = "301", title = "НЛО и Корова", costStars = 200, remainingStock = 2525, animationUrl = "https://school.mos.ru/storage/gamification/rewards/animations/NLO_kid_160.webp", iconName = "https://school.mos.ru/storage/gamification/rewards/images/small/NLO_kid_160.png"),
        RewardItem(id = "300", title = "Сова МЭШ", costStars = 200, remainingStock = 3990, animationUrl = "https://school.mos.ru/storage/gamification/rewards/animations/Owl_kid_160.webp", iconName = "https://school.mos.ru/storage/gamification/rewards/images/small/Owl_kid_160.png"),
        RewardItem(id = "298", title = "Гитара", costStars = 200, remainingStock = 3765, animationUrl = "https://school.mos.ru/storage/gamification/rewards/animations/Guitar_kid_160.webp", iconName = "https://school.mos.ru/storage/gamification/rewards/images/small/Guitar_kid_160.png"),
        RewardItem(id = "297", title = "Дракон", costStars = 200, remainingStock = 3906, animationUrl = "https://school.mos.ru/storage/gamification/rewards/animations/Dinosaur_kid_160.webp", iconName = "https://school.mos.ru/storage/gamification/rewards/images/small/Dinosaur_kid_160.png"),
        RewardItem(id = "296", title = "Гусь", costStars = 200, remainingStock = 1179, animationUrl = "https://school.mos.ru/storage/gamification/rewards/animations/Goose_kid_160.webp", iconName = "https://school.mos.ru/storage/gamification/rewards/images/small/Goose_kid_160.png"),
        RewardItem(id = "295", title = "Котик с флагом", costStars = 200, remainingStock = 3949, animationUrl = "https://school.mos.ru/storage/gamification/rewards/animations/Cat_flag_kid_160.webp", iconName = "https://school.mos.ru/storage/gamification/rewards/images/small/Cat_flag_kid_160.png"),
        RewardItem(id = "294", title = "Капибара в ванной", costStars = 200, remainingStock = 3105, animationUrl = "https://school.mos.ru/storage/gamification/rewards/animations/Capibara_kid_160.webp", iconName = "https://school.mos.ru/storage/gamification/rewards/images/small/Capibara_kid_160.png"),
        RewardItem(id = "293", title = "Кактус", costStars = 200, remainingStock = 4367, animationUrl = "https://school.mos.ru/storage/gamification/rewards/animations/Cactus_kid_160.webp", iconName = "https://school.mos.ru/storage/gamification/rewards/images/small/Cactus_kid_160.png"),
        RewardItem(id = "281", title = "Баскетбол", costStars = 20, remainingStock = 179, animationUrl = "https://school.mos.ru/storage/gamification/rewards/animations/Basketball.webp", iconName = "https://school.mos.ru/storage/gamification/rewards/images/small/Basketball_160.png"),
        RewardItem(id = "60", title = "Геймпад", costStars = 25, remainingStock = 131002, animationUrl = "https://school.mos.ru/storage/gamification/rewards/animations/Joystick_160.webp", iconName = "https://school.mos.ru/storage/gamification/rewards/images/small/Joystick_160.png"),
        RewardItem(id = "59", title = "Футбол", costStars = 25, remainingStock = 127402, animationUrl = "https://school.mos.ru/storage/gamification/rewards/animations/Football_160.webp", iconName = "https://school.mos.ru/storage/gamification/rewards/images/small/Football_160.png"),
        RewardItem(id = "56", title = "Холодная роза", costStars = 30, remainingStock = 19248, animationUrl = "https://school.mos.ru/storage/gamification/rewards/animations/Frozen_Rose_160.webp", iconName = "https://school.mos.ru/storage/gamification/rewards/images/small/Frozen_Rose_160.png"),
        RewardItem(id = "46", title = "Букет", costStars = 25, remainingStock = 101291, animationUrl = "https://school.mos.ru/storage/gamification/rewards/animations/flower-160.webp", iconName = "https://school.mos.ru/storage/gamification/rewards/images/small/Floweer_160.png")
    )

    val works = listOf(
        WorkItem(id = "w_1", title = "ЦДЗ: Проверочный тест по алгебре", description = "Выполнить интерактивное тестирование", rewardStars = 50, state = "ACCESSIBLE", isPointsAvailable = true),
        WorkItem(id = "w_2", title = "ЦДЗ: Лабораторный опрос по физике", description = "Ответить на вопросы к уроку", rewardStars = 50, state = "ACCESSIBLE", isPointsAvailable = true)
    )

    val mealsBalance = MealsBalance(
        clientBalanceRub = 150.00,
        dailyLimitRub = 300.00,
        hotMealSubscribed = true,
        cardId = "770012345",
        transactions = listOf(
            MealTransaction(id = "tx1", title = "Буфет (Обед комплексный)", amountRub = 120.00, timestamp = "18.08 12:10", isDebit = true),
            MealTransaction(id = "tx2", title = "Пополнение счета", amountRub = 500.00, timestamp = "17.08 18:40", isDebit = false)
        )
    )

    fun demoCanteenMenu(dateIso: String): Pair<List<CanteenComplex>, List<CanteenDish>> {
        val complexes = listOf(
            CanteenComplex(
                id = 101L,
                name = "Завтрак горячий",
                category = "Завтрак",
                priceRub = 135.0,
                startDate = dateIso,
                endDate = dateIso,
                kind = 1,
                preorderAllowed = true,
                items = listOf(
                    CanteenDish(
                        id = 1001L,
                        code = "BR-01",
                        name = "Сырники со сгущённым молоком",
                        priceRub = 85.0,
                        ingredients = "Творог 9%, мука пшеничная, яйцо куриное, сахар, масло сливочное, молоко сгущённое",
                        calories = 310.0,
                        weight = "150/30 г",
                        protein = 16.4,
                        fat = 11.2,
                        carbohydrates = 36.0
                    ),
                    CanteenDish(
                        id = 1002L,
                        code = "BR-02",
                        name = "Какао на молоке",
                        priceRub = 35.0,
                        ingredients = "Молоко пастеризованное 3.2%, какао-порошок, сахар, вода питьевая",
                        calories = 142.0,
                        weight = "200 мл",
                        protein = 5.2,
                        fat = 4.8,
                        carbohydrates = 19.6
                    ),
                    CanteenDish(
                        id = 1003L,
                        code = "BR-03",
                        name = "Яблоко сезонное свежее",
                        priceRub = 15.0,
                        ingredients = "Яблоко свежее мытое",
                        calories = 52.0,
                        weight = "110 г",
                        protein = 0.4,
                        fat = 0.4,
                        carbohydrates = 11.8
                    )
                )
            ),
            CanteenComplex(
                id = 102L,
                name = "Обед комплексный",
                category = "Обед",
                priceRub = 245.0,
                startDate = dateIso,
                endDate = dateIso,
                kind = 2,
                preorderAllowed = true,
                items = listOf(
                    CanteenDish(
                        id = 2001L,
                        code = "LN-01",
                        name = "Суп картофельный с фрикадельками",
                        priceRub = 75.0,
                        ingredients = "Бульон, картофель, фрикадельки из говядины, морковь, лук репчатый, зелень",
                        calories = 188.0,
                        weight = "250 г",
                        protein = 9.4,
                        fat = 7.1,
                        carbohydrates = 21.5
                    ),
                    CanteenDish(
                        id = 2002L,
                        code = "LN-02",
                        name = "Куриное филе запечённое с пюре",
                        priceRub = 125.0,
                        ingredients = "Филе грудки цыплёнка, картофель, молоко, масло сливочное, соль йодированная",
                        calories = 345.0,
                        weight = "100/180 г",
                        protein = 25.6,
                        fat = 12.0,
                        carbohydrates = 33.2
                    ),
                    CanteenDish(
                        id = 2003L,
                        code = "LN-03",
                        name = "Салат из свежих огурцов и томатов",
                        priceRub = 30.0,
                        ingredients = "Огурцы свежие, томаты, масло растительное, зелень укропа",
                        calories = 64.0,
                        weight = "100 г",
                        protein = 1.2,
                        fat = 4.5,
                        carbohydrates = 4.6
                    ),
                    CanteenDish(
                        id = 2004L,
                        code = "LN-04",
                        name = "Компот из ягод шиповника",
                        priceRub = 15.0,
                        ingredients = "Плоды шиповника, сахар, вода питьевая, кислота лимонная",
                        calories = 78.0,
                        weight = "200 мл",
                        protein = 0.2,
                        fat = 0.0,
                        carbohydrates = 19.2
                    )
                )
            ),
            CanteenComplex(
                id = 103L,
                name = "Полдник",
                category = "Полдник",
                priceRub = 95.0,
                startDate = dateIso,
                endDate = dateIso,
                kind = 3,
                preorderAllowed = false,
                items = listOf(
                    CanteenDish(
                        id = 3001L,
                        code = "SN-01",
                        name = "Булочка с корицей свежая",
                        priceRub = 55.0,
                        ingredients = "Мука пшеничная в/с, молоко, сахар, масло сливочное, корица",
                        calories = 265.0,
                        weight = "80 г",
                        protein = 6.1,
                        fat = 8.4,
                        carbohydrates = 41.0
                    ),
                    CanteenDish(
                        id = 3002L,
                        code = "SN-02",
                        name = "Йогурт питьевой клубничный",
                        priceRub = 40.0,
                        ingredients = "Молоко нормализованное, закваска, наполнитель клубничный",
                        calories = 132.0,
                        weight = "180 г",
                        protein = 5.4,
                        fat = 3.6,
                        carbohydrates = 19.8
                    )
                )
            )
        )
        val buffet = listOf(
            CanteenDish(
                id = 4001L,
                code = "BF-01",
                name = "Пицца школьная с курицей и сыром",
                priceRub = 95.0,
                ingredients = "Тесто дрожжевое, филе куриное, сыр моцарелла, соус томатный",
                calories = 290.0,
                weight = "110 г",
                protein = 13.5,
                fat = 11.0,
                carbohydrates = 34.0
            ),
            CanteenDish(
                id = 4002L,
                code = "BF-02",
                name = "Сок яблочный без добавления сахара",
                priceRub = 55.0,
                ingredients = "Сок яблочный прямого отжима",
                calories = 92.0,
                weight = "200 мл",
                protein = 0.4,
                fat = 0.0,
                carbohydrates = 22.0
            )
        )
        return complexes to buffet
    }

    val ratingInfo = RatingInfo(classRank = 3, totalInClass = 28, parallelRank = 12, totalInParallel = 115, score = 88, rankChange = 2)

    val attendance = AttendanceSummary(
        totalLessons = 48,
        attendedLessons = 46,
        excusedAbsences = 2,
        unexcusedAbsences = 0,
        percentage = 95.8,
        emiasCertificates = listOf(
            EmiasRecord(
                id = "3829104",
                certificateNumber = "Справка 095/у №3829104",
                clinicName = "Детская городская поликлиника №125 ДЗМ",
                startDate = "2026-01-15",
                endDate = "2026-01-22",
                diagnosis = "ОРВИ, острый ринофарингит",
                physicalCultureExemptionUntil = "2026-02-05",
                status = "Действительна"
            )
        ),
        visits = listOf(
            SchoolVisitRecord(
                date = "Сегодня, 3 сентября",
                timeIn = "08:14",
                timeOut = "15:20",
                duration = "7 ч 6 мин",
                isCurrentlyInSchool = false
            ),
            SchoolVisitRecord(
                date = "Вчера, 2 сентября",
                timeIn = "08:22",
                timeOut = "14:45",
                duration = "6 ч 23 мин",
                isCurrentlyInSchool = false
            ),
            SchoolVisitRecord(
                date = "Понедельник, 1 сентября",
                timeIn = "08:30",
                timeOut = "12:15",
                duration = "3 ч 45 мин",
                isCurrentlyInSchool = false
            )
        )
    )
}

internal data class LinkedChild(val id: Long, val name: String, val className: String)

private class FamilyOperationContext(val gate: FamilyReadGate) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<FamilyOperationContext>
}

class MeshRepository(val sessionManager: SessionManager) {
    private val familyGate = FamilyReadGate()
    private val diaryOperations = DiaryOperations()
    private val _diaryUnavailable = MutableStateFlow(sessionManager.diaryUnavailable)
    internal val diaryUnavailable = _diaryUnavailable.asStateFlow()

    private fun requireDiarySelection() {
        sessionManager.pauseDiary()
        _verifiedOwnDiary.value = false
        _diaryUnavailable.value = true
        pendingForceRefresh.set(false)
    }

    private fun allowSelectedDiary() {
        sessionManager.resumeDiary()
        _diaryUnavailable.value = false
    }

    internal suspend fun clearUnavailableDiary() = diaryOperations.replace {
        if (_diaryUnavailable.value) clearFamilyCaches()
    }

    private val _linkedChildren = MutableStateFlow<List<LinkedChild>>(emptyList())
    internal val linkedChildren = _linkedChildren.asStateFlow()
    @Volatile private var verifiedParentId = 0L
    private val _verifiedOwnDiary = MutableStateFlow(false)
    internal val verifiedOwnDiary = _verifiedOwnDiary.asStateFlow()

    // Every existing repository IO operation joins the read gate; nested calls retain their permit.
    private suspend fun <T> withContext(context: CoroutineContext, block: suspend CoroutineScope.() -> T): T {
        if (currentCoroutineContext()[FamilyOperationContext]?.gate === familyGate) {
            return kotlinx.coroutines.withContext(context, block)
        }
        return diaryOperations.run {
            if (!familyGate.enterRead()) throw CancellationException("Family profile is switching")
            try {
                kotlinx.coroutines.withContext(context + FamilyOperationContext(familyGate), block)
            } finally { familyGate.leaveRead() }
        }
    }

    internal suspend fun switchFamilyChild(id: Long): Boolean {
        val parent = verifiedParentId
        if (!sessionManager.isLoggedIn || parent <= 0L || sessionManager.profileId.toLongOrNull() != parent ||
            id == sessionManager.studentId || _linkedChildren.value.none { it.id == id }) return false
        if (!familyGate.enterSwitch()) return false
        try {
            if (verifiedParentId != parent || sessionManager.profileId.toLongOrNull() != parent || _linkedChildren.value.none { it.id == id }) return false
            return kotlinx.coroutines.withContext(Dispatchers.IO + FamilyOperationContext(familyGate)) {
                fetchRemoteDataInternal(true, id, parent)
                sessionManager.studentId == id && _studentProfile.value.id == id.toString()
            }
        } finally { familyGate.leaveSwitch() }
    }

    private fun clearFamilyCaches(clearDisk: Boolean = true) {
        if (clearDisk) sessionManager.clearCache()
        clearToEmpty()
        _academicClassRanks.value = emptyList()
        _isClassmatesLoading.value = false
        _isOffline.value = false
        _epguSyncError.value = null
        _periodsSchedules.value = emptyList()
        _corePeriods.value = emptyList()
        _vacationPeriods.value = emptyList()
        _upcomingVacation.value = null
        _cachedSubjectRanksMap.clear()
        _cachedLessonRanksMap.clear()
        lessonWorkIdCache.clear()
        rawAttendanceDto = null
        realCoinsCount = null
    }


    private val _studentProfile = MutableStateFlow(StudentProfile())
    val studentProfile: StateFlow<StudentProfile> = _studentProfile.asStateFlow()

    private val scheduleLedger = ScheduleLedger()
    val weekSchedule = scheduleLedger.days

    private fun publishSchedule(
        read: Long, covered: Set<String>, events: Map<String, List<LessonScheduleItem>>
    ): Boolean {
        val accepted = scheduleLedger.merge(read, covered, events) { updated, received ->
            val today = java.time.LocalDate.now()
            sessionManager.saveSchedule(updated, received, today)
            _scheduleToday.value = updated[today.toString()].orEmpty()
            _scheduleTomorrow.value = updated[today.plusDays(1).toString()].orEmpty()
        }
        return accepted.isNotEmpty()
    }

    private val _scheduleToday = MutableStateFlow<List<LessonScheduleItem>>(emptyList())
    val scheduleToday: StateFlow<List<LessonScheduleItem>> = _scheduleToday.asStateFlow()

    private val _scheduleTomorrow = MutableStateFlow<List<LessonScheduleItem>>(emptyList())
    val scheduleTomorrow: StateFlow<List<LessonScheduleItem>> = _scheduleTomorrow.asStateFlow()

    private val homework = HomeworkLedger(sessionManager::saveHomework)
    val homeworkList = homework.items
    val homeworkCoverage = homework.coverage
    val completion = homework.completion

    private val _subjectSummaries = MutableStateFlow<List<SubjectSummary>>(emptyList())
    val subjectSummaries: StateFlow<List<SubjectSummary>> = _subjectSummaries.asStateFlow()

    private val _gamificationProfile = MutableStateFlow(GamificationProfile())
    private var realCoinsCount: Int? = null
    val gamificationProfile: StateFlow<GamificationProfile> = _gamificationProfile.asStateFlow()

    private val _starLeaders = MutableStateFlow<List<StarLeaderItem>>(emptyList())
    val starLeaders: StateFlow<List<StarLeaderItem>> = _starLeaders.asStateFlow()

    private val _classmates = MutableStateFlow<List<ClassmateItem>>(emptyList())
    val classmates: StateFlow<List<ClassmateItem>> = _classmates.asStateFlow()

    private val _isClassmatesLoading = MutableStateFlow(false)
    val isClassmatesLoading: StateFlow<Boolean> = _isClassmatesLoading.asStateFlow()

    private val launchUrlCache = java.util.concurrent.ConcurrentHashMap<String, Pair<String, Long>>()

    private val _rewards = MutableStateFlow<List<RewardItem>>(DemoMockDataProvider.rewards)
    val rewards: StateFlow<List<RewardItem>> = _rewards.asStateFlow()

    private val _profileRewards = MutableStateFlow<List<ProfileRewardItem>>(emptyList())
    val profileRewards: StateFlow<List<ProfileRewardItem>> = _profileRewards.asStateFlow()

    private val _works = MutableStateFlow<List<WorkItem>>(emptyList())
    val works: StateFlow<List<WorkItem>> = _works.asStateFlow()

    private val _ratingInfo = MutableStateFlow(RatingInfo())
    val ratingInfo: StateFlow<RatingInfo> = _ratingInfo.asStateFlow()

    private val _academicClassRanks = MutableStateFlow<List<AcademicClassRankItem>>(emptyList())
    val academicClassRanks: StateFlow<List<AcademicClassRankItem>> = _academicClassRanks.asStateFlow()

    private val _cachedSubjectRanksMap = java.util.concurrent.ConcurrentHashMap<Long, List<AcademicClassRankItem>>()
    private val _cachedLessonRanksMap = java.util.concurrent.ConcurrentHashMap<String, List<AcademicClassRankItem>>()

    private val _mealsBalance = MutableStateFlow(MealsBalance())
    val mealsBalance: StateFlow<MealsBalance> = _mealsBalance.asStateFlow()

    private val _canteenMenu = MutableStateFlow(
        CanteenMenuState(dateIso = java.time.LocalDate.now().toString())
    )
    val canteenMenu: StateFlow<CanteenMenuState> = _canteenMenu.asStateFlow()
    private val canteenMenuCache = java.util.concurrent.ConcurrentHashMap<String, Pair<List<CanteenComplex>, List<CanteenDish>>>()

    private val _attendance = MutableStateFlow(AttendanceSummary())
    val attendance: StateFlow<AttendanceSummary> = _attendance.asStateFlow()
    private var rawAttendanceDto: AttendanceResponseDTO? = null

    private val _periodsSchedules = MutableStateFlow<List<PeriodScheduleItemDTO>>(emptyList())
    val periodsSchedules: StateFlow<List<PeriodScheduleItemDTO>> = _periodsSchedules.asStateFlow()

    private val _corePeriods = MutableStateFlow<List<CorePeriodItemDTO>>(emptyList())
    val corePeriods: StateFlow<List<CorePeriodItemDTO>> = _corePeriods.asStateFlow()

    private val _vacationPeriods = MutableStateFlow<List<VacationPeriodInfo>>(emptyList())
    val vacationPeriods: StateFlow<List<VacationPeriodInfo>> = _vacationPeriods.asStateFlow()

    private val _upcomingVacation = MutableStateFlow<VacationPeriodInfo?>(null)
    val upcomingVacation: StateFlow<VacationPeriodInfo?> = _upcomingVacation.asStateFlow()

    private val _portfolioAchievements = MutableStateFlow<List<PortfolioAchievementItem>>(emptyList())
    val portfolioAchievements: StateFlow<List<PortfolioAchievementItem>> = _portfolioAchievements.asStateFlow()

    private val _portfolioDiagnostics = MutableStateFlow<List<PortfolioDiagnosticItem>>(emptyList())
    val portfolioDiagnostics: StateFlow<List<PortfolioDiagnosticItem>> = _portfolioDiagnostics.asStateFlow()

    private val _govExams = MutableStateFlow<List<GovExamItem>>(emptyList())
    val govExams: StateFlow<List<GovExamItem>> = _govExams.asStateFlow()

    private val _egeOgeExams = MutableStateFlow<List<EgeOgeExamDTO>>(emptyList())
    val egeOgeExams: StateFlow<List<EgeOgeExamDTO>> = _egeOgeExams.asStateFlow()

    private val _isOffline = MutableStateFlow(false)
    val isOffline: StateFlow<Boolean> = _isOffline.asStateFlow()

    private val _epguSyncError = MutableStateFlow<String?>(null)
    val epguSyncError: StateFlow<String?> = _epguSyncError.asStateFlow()

    private val _epguRegions = MutableStateFlow<List<ru.mesh.expressive.data.remote.EpguRegionModelDto>>(emptyList())
    val epguRegions: StateFlow<List<ru.mesh.expressive.data.remote.EpguRegionModelDto>> = _epguRegions.asStateFlow()

    private val _unauthorizedEvent = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val unauthorizedEvent: kotlinx.coroutines.flow.SharedFlow<Unit> = _unauthorizedEvent.asSharedFlow()

    fun notifyUnauthorized() {
        if (sessionManager.isLoggedIn) {
            _unauthorizedEvent.tryEmit(Unit)
        }
    }

    init {
        MeshNetworkClient.onUnauthorizedListener = {
            notifyUnauthorized()
        }
        if (sessionManager.isLoggedIn) {
            loadCachedData()
        } else {
            loadDemoData()
        }
    }

    fun calculateLiveGpa(showWeighted: Boolean = sessionManager.showWeightedGpa): Double {
        if (_studentProfile.value.gpa > 0.0) return _studentProfile.value.gpa
        if (_ratingInfo.value.score > 0) return _ratingInfo.value.score / 20.0
        val validSubjAvgs = _subjectSummaries.value.map { it.averageMark }.filter { it > 0.0 }
        if (validSubjAvgs.isNotEmpty()) return validSubjAvgs.average()
        return 0.0
    }

    private fun sortServerRankItems(
        items: List<AcademicClassRankItem>,
        currentUserGuid: String
    ): List<AcademicClassRankItem> {
        if (items.isEmpty()) return emptyList()

        val normalized = items.map { item ->
            val isCurrent = item.isCurrentUser ||
                (currentUserGuid.isNotBlank() && item.personId.equals(currentUserGuid, ignoreCase = true)) ||
                item.displayName.contains("(Вы)", ignoreCase = true)
            if (isCurrent && !item.isCurrentUser) item.copy(isCurrentUser = true) else item
        }

        val rated = normalized
            .filter { it.averageMark > 0.0 || it.rankPlace > 0 }
            .sortedWith(
                compareBy<AcademicClassRankItem> { if (it.rankPlace > 0) it.rankPlace else Int.MAX_VALUE }
                    .thenByDescending { it.averageMark }
            )
        val unrated = normalized
            .filter { it.averageMark <= 0.0 && it.rankPlace <= 0 }
            .map { it.copy(rankPlace = 0) }

        return rated + unrated
    }

    fun refreshLiveGpaAndRating() {
        sessionManager.cachedRatingInfo?.let { _ratingInfo.value = it }
        sessionManager.cachedProfile?.let { _studentProfile.value = it }
    }

    fun loadCachedData() {
        if (sessionManager.diaryUnavailable) return
        sessionManager.cachedProfile?.let { _studentProfile.value = it }
        if (weekSchedule.value.isEmpty()) {
            val legacy = (sessionManager.cachedScheduleToday.orEmpty() + sessionManager.cachedScheduleTomorrow.orEmpty())
                .filter { it.date.isNotBlank() }.distinct().groupBy { it.date.substringBefore('T') }
            val normalized = (legacy + sessionManager.cachedWeekSchedule.orEmpty()).mapValues { (date, lessons) ->
                lessons.filter { it.date.substringBefore('T') == date }.map { lesson ->
                    val (files, tests) = partitionTestAndFileMaterials(lesson.fileMaterials, lesson.testMaterials)
                    lesson.copy(fileMaterials = files, testMaterials = tests)
                }
            }
            val today = java.time.LocalDate.now()
            scheduleLedger.reset(normalized)
            _scheduleToday.value = normalized[today.toString()].orEmpty()
            _scheduleTomorrow.value = normalized[today.plusDays(1).toString()].orEmpty()
        }
        sessionManager.cachedHomeworkList?.let { cachedHw ->
            if (homeworkList.value.isEmpty()) homework.reset(cachedHw.map { hw ->
                val (nFiles, nTests) = partitionTestAndFileMaterials(hw.teacherFiles, hw.testMaterials)
                hw.copy(
                    teacherFiles = nFiles,
                    testMaterials = nTests,
                    hasDigitalTest = hw.hasDigitalTest || nTests.isNotEmpty()
                )
            })
        }
        sessionManager.cachedSubjectSummaries?.let { _subjectSummaries.value = it }
        sessionManager.cachedGamificationProfile?.let { cached ->
            if (cached.coinsCount != 999999999) {
                realCoinsCount = cached.coinsCount
            }
            _gamificationProfile.value = cached.copy(
                infiniteStarsOverride = sessionManager.infiniteStarsOverride,
                coinsCount = if (cached.coinsCount == 999999999) (realCoinsCount ?: 0) else cached.coinsCount
            )
        }
        sessionManager.cachedStarLeaders?.let { _starLeaders.value = it }
        sessionManager.cachedClassmates?.let { _classmates.value = it }
        sessionManager.cachedWorks?.let { _works.value = it }
        sessionManager.cachedRewards?.let { _rewards.value = it }
        sessionManager.cachedProfileRewards?.let { _profileRewards.value = it }
        sessionManager.cachedMealsBalance?.let { _mealsBalance.value = it }
        sessionManager.cachedRatingInfo?.let {
            _ratingInfo.value = it
        }
        val cachedRanks = sessionManager.cachedAcademicClassRanks
        if (!cachedRanks.isNullOrEmpty()) {
            val myGuid = sessionManager.cachedProfile?.contingentGuid.orEmpty()
            _academicClassRanks.value = sortServerRankItems(cachedRanks, myGuid)
        }
        sessionManager.cachedAttendance?.let { _attendance.value = it }
        sessionManager.cachedPeriodsSchedules?.let { raw ->
            val sanitized = sanitizePeriodSchedule(raw)
            _periodsSchedules.value = sanitized
            val vacs = calculateVacationPeriods(sanitized)
            _vacationPeriods.value = vacs
            _upcomingVacation.value = vacs.find { v -> v.isCurrent || v.isUpcoming }
        }
        sessionManager.cachedCorePeriods?.let { cachedCore ->
            _corePeriods.value = cachedCore
        }
        sessionManager.cachedPortfolioAchievements?.let { _portfolioAchievements.value = it }
        sessionManager.cachedPortfolioDiagnostics?.let { cached ->
            val valid = cached.filter { it.id > 0L || it.percent > 0.0 || it.resultMark > 0 }
            if (valid.isNotEmpty()) _portfolioDiagnostics.value = valid
        }
        sessionManager.cachedGovExams?.let { _govExams.value = it }
        sessionManager.cachedEgeOgeExams?.let { _egeOgeExams.value = it }
    }

    internal suspend fun replaceAccount(token: String?) = diaryOperations.replace {
        _linkedChildren.value = emptyList()
        _verifiedOwnDiary.value = false
        verifiedParentId = 0L
        pendingForceRefresh.set(false)
        _epguRegions.value = emptyList()
        clearFamilyCaches()
        _diaryUnavailable.value = false
        if (token == null) {
            sessionManager.logout()
            loadDemoData()
        } else {
            if (sessionManager.authToken != token || sessionManager.diaryUnavailable) sessionManager.clearSessionIdentity(clearProfileId = true)
            sessionManager.authToken = token
        }
    }

    private fun clearToEmpty() {
        launchUrlCache.clear()
        _studentProfile.value = StudentProfile()
        scheduleLedger.reset(emptyMap())
        _scheduleToday.value = emptyList()
        _scheduleTomorrow.value = emptyList()
        homework.reset()
        _subjectSummaries.value = emptyList()
        _gamificationProfile.value = GamificationProfile()
        _starLeaders.value = emptyList()
        _classmates.value = emptyList()
        _rewards.value = emptyList()
        _profileRewards.value = emptyList()
        _works.value = emptyList()
        _mealsBalance.value = MealsBalance()
        _ratingInfo.value = RatingInfo()
        _attendance.value = AttendanceSummary()
        _portfolioAchievements.value = emptyList()
        _portfolioDiagnostics.value = emptyList()
        _govExams.value = emptyList()
        _egeOgeExams.value = emptyList()
    }

    private val isFetchingRemote = java.util.concurrent.atomic.AtomicBoolean(false)
    private val pendingForceRefresh = java.util.concurrent.atomic.AtomicBoolean(false)

    suspend fun fetchRemoteData(forceRefresh: Boolean = false) = withContext(Dispatchers.IO) {
        if (!isFetchingRemote.compareAndSet(false, true)) {
            if (forceRefresh) {
                pendingForceRefresh.set(true)
            }
            return@withContext
        }
        try {
            fetchRemoteDataInternal(forceRefresh = forceRefresh)
            while (pendingForceRefresh.getAndSet(false)) {
                fetchRemoteDataInternal(forceRefresh = true)
            }
        } finally {
            isFetchingRemote.set(false)
        }
    }

    private val gosuslugiApi by lazy {
        ru.mesh.expressive.data.remote.GosuslugiApiClient.create(sessionManager)
    }

    private val esiaProfileApi by lazy {
        ru.mesh.expressive.data.remote.GosuslugiApiClient.createEsiaProfileApi(sessionManager)
    }

    private val gosuslugiAuth by lazy {
        ru.mesh.expressive.data.remote.GosuslugiAuthManager(sessionManager)
    }

    private suspend fun <T> executeGosuslugiWithRefresh(
        call: suspend () -> retrofit2.Response<T>
    ): retrofit2.Response<T> {
        val first = call()
        if (first.code() == 401) {
            val refreshRes = gosuslugiAuth.refreshSession()
            if (refreshRes.isSuccess) {
                return call()
            } else {
                notifyUnauthorized()
            }
        }
        return first
    }

    private suspend fun fetchRemoteDataInternal(forceRefresh: Boolean = false, requestedChildId: Long? = null, expectedParentId: Long? = null): Unit = withContext(Dispatchers.IO) {
        if (sessionManager.isLoggedIn) homework.invalidateCoverage()
        var requestedVerified = false
        if (ru.mesh.expressive.data.remote.RegionRegistry.currentRegion.isGosuslugiProvider) {
            if (requestedChildId != null) return@withContext
            fetchGosuslugiRemoteDataInternal()
            return@withContext
        }
        val rawToken = sessionManager.authToken
        if (rawToken.isNullOrBlank()) {
            return@withContext
        }

        val cleanToken = if (rawToken.startsWith("Bearer ", ignoreCase = true)) {
            rawToken.substring(7).trim()
        } else {
            rawToken.trim()
        }
        if (ru.mesh.expressive.data.local.TokenUtils.isJwtExpired(cleanToken)) {
            notifyUnauthorized()
            return@withContext
        }
        fun currentRawAndBearer(): Pair<String, String> {
            val latest = sessionManager.authToken?.trim().orEmpty()
            val cleaned = if (latest.startsWith("Bearer ", ignoreCase = true)) {
                latest.substring(7).trim()
            } else {
                latest
            }.ifBlank { cleanToken }
            return cleaned to "Bearer $cleaned"
        }

        val bearerToken = "Bearer $cleanToken"

        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
        val todayDate = java.time.LocalDate.now()
        val todayStr = todayDate.toString()
        val yesterdayStr = todayDate.minusDays(1).toString()
        val tomorrowStr = todayDate.plusDays(1).toString()
        val weekAgoStr = todayDate.minusDays(7).toString()
        val twoWeeksAheadStr = todayDate.plusDays(14).toString()
        val monday = todayDate.with(java.time.DayOfWeek.MONDAY)
        val mondayStr = monday.toString()
        val twoWeeksSundayStr = monday.plusDays(20).toString()

        var dynamicProfileId = sessionManager.profileId.toLongOrNull() ?: 0L
        var dynamicStudentId = sessionManager.studentId
        var dynamicPersonId = sessionManager.personId

        // 1. Получение профиля (Mobile API / Profile Info)
        try {
            val profileResp = if (requestedChildId != null) {
                val parent = expectedParentId ?: return@withContext
                if (dynamicProfileId != parent) return@withContext
                val (raw,bearer) = currentRawAndBearer()
                val mobile = MeshNetworkClient.familyMobileApi.getMobileProfile(token = bearer, profileId = parent, skipUnauthNotify = "1")
                if (mobile.isSuccessful && mobile.body()?.children?.any { it.id == requestedChildId } == true) mobile
                else MeshNetworkClient.familyWebApi.getProfile(token = raw, profileId = parent, bearerToken = bearer, skipUnauthNotify = "1")
            } else {
            fun orderCandidates(items: List<ProfileInfoItemDTO>?): List<ProfileInfoItemDTO> {
                if (items.isNullOrEmpty()) return emptyList()
                return items.filter { it.id != 0L }
                    .sortedBy { item ->
                        when {
                            item.type.equals("StudentProfile", ignoreCase = true) -> 0
                            item.type.equals("ParentProfile", ignoreCase = true) -> 1
                            else -> 2
                        }
                    }
                    .distinctBy { "${it.id}_${it.type.orEmpty()}" }
            }

            fun roleIdFor(profile: ProfileInfoItemDTO?, isCollege: Boolean): String {
                return if (profile?.type.equals("ParentProfile", ignoreCase = true)) {
                    "2"
                } else if (isCollege) {
                    "32"
                } else {
                    "1"
                }
            }

            fun candidateRolesFor(profile: ProfileInfoItemDTO?, rawToken: String, isCollege: Boolean): List<String> {
                val jwtRoles = ru.mesh.expressive.data.local.TokenUtils.extractRoleIds(rawToken)
                val primary = roleIdFor(profile, isCollege)
                val defaults = if (isCollege) listOf("32", "2", "1") else listOf("1", "2")
                return (listOf(primary) + jwtRoles + defaults)
                    .filter { it == "1" || it == "2" || it == "32" }
                    .distinct()
            }

            fun applyRoleId(roleId: String): Boolean {
                val normalized = if (roleId == "2" || roleId == "1") roleId else "32"
                val changed = normalized != sessionManager.collegeRoleId
                if (changed) {
                    sessionManager.collegeRoleId = normalized
                } else {
                    RegionRegistry.setCollegeRoleId(normalized)
                }
                return changed
            }

            fun hasUsableProfileBody(resp: retrofit2.Response<WebProfileResponse>): Boolean {
                val body = resp.body() ?: return false
                return !body.children.isNullOrEmpty() || body.profile != null
            }

            suspend fun probeProfileCandidates(
                candidates: List<ProfileInfoItemDTO>,
                fallbackProfileId: Long,
                isCollege: Boolean
            ): Pair<retrofit2.Response<WebProfileResponse>, Long>? {
                val (latestRaw, latestBearer) = currentRawAndBearer()
                val idsToTry = candidates.ifEmpty {
                    listOfNotNull(fallbackProfileId.takeIf { it > 0L }?.let { ProfileInfoItemDTO(id = it, type = null) })
                }
                var lastNonEmptyFailure: Pair<retrofit2.Response<WebProfileResponse>, Long>? = null
                for (cand in idsToTry) {
                    for (roleId in candidateRolesFor(cand, latestRaw, isCollege)) {
                        applyRoleId(roleId)
                        val resp = MeshNetworkClient.familyMobileApi.getMobileProfile(
                            token = latestBearer,
                            profileId = cand.id,
                            skipUnauthNotify = "1"
                        )
                        if (resp.isSuccessful && hasUsableProfileBody(resp)) {
                            return resp to cand.id
                        }
                        lastNonEmptyFailure = resp to cand.id
                        if (resp.code() != 401 && resp.code() != 403) break
                    }
                }
                return lastNonEmptyFailure
            }

            val (initRaw, initBearer) = currentRawAndBearer()
            var cachedCandidates: List<ProfileInfoItemDTO> = emptyList()
            if (dynamicProfileId == 0L) {
                try {
                    val infoResp = if (RegionRegistry.currentRegion.isCollege) {
                        MeshNetworkClient.profileInfoApi.getCollegeProfileInfo(initBearer, initRaw)
                    } else {
                        MeshNetworkClient.profileInfoApi.getProfileInfo(initBearer, initRaw)
                    }
                    if (infoResp.isSuccessful && !infoResp.body().isNullOrEmpty()) {
                        cachedCandidates = orderCandidates(infoResp.body())
                        val firstProfile = cachedCandidates.firstOrNull()
                        if (firstProfile != null) {
                            dynamicProfileId = firstProfile.id
                            sessionManager.profileId = dynamicProfileId.toString()
                            applyRoleId(roleIdFor(firstProfile, RegionRegistry.currentRegion.isCollege))
                        }
                    }
                } catch (_: Exception) {}
                if (dynamicProfileId == 0L && !RegionRegistry.currentRegion.isCollege) {
                    try {
                        val fallbackInfoResp = MeshNetworkClient.profileInfoApi.getCollegeProfileInfo(initBearer, initRaw)
                        if (fallbackInfoResp.isSuccessful && !fallbackInfoResp.body().isNullOrEmpty()) {
                            val collegeCandidates = orderCandidates(fallbackInfoResp.body())
                            val firstProfile = collegeCandidates.firstOrNull()
                            if (firstProfile != null) {
                                cachedCandidates = collegeCandidates
                                dynamicProfileId = firstProfile.id
                                sessionManager.profileId = dynamicProfileId.toString()
                                applyRoleId(roleIdFor(firstProfile, isCollege = true))
                            }
                        }
                    } catch (_: Exception) {}
                }
            }

            var mobileProfileResp = MeshNetworkClient.familyMobileApi.getMobileProfile(
                token = currentRawAndBearer().second,
                profileId = dynamicProfileId,
                skipUnauthNotify = "1"
            )
            if (!mobileProfileResp.isSuccessful || !hasUsableProfileBody(mobileProfileResp)) {
                try {
                    val (curRaw, curBearer) = currentRawAndBearer()
                    val infoResp = if (RegionRegistry.currentRegion.isCollege) {
                        MeshNetworkClient.profileInfoApi.getCollegeProfileInfo(curBearer, curRaw)
                    } else {
                        MeshNetworkClient.profileInfoApi.getProfileInfo(curBearer, curRaw)
                    }
                    if (infoResp.isSuccessful && !infoResp.body().isNullOrEmpty()) {
                        val candidates = orderCandidates(infoResp.body())
                        val probed = probeProfileCandidates(candidates, dynamicProfileId, RegionRegistry.currentRegion.isCollege)
                        if (probed != null && probed.first.isSuccessful && hasUsableProfileBody(probed.first)) {
                            mobileProfileResp = probed.first
                            if (probed.second != dynamicProfileId) {
                                dynamicProfileId = probed.second
                                sessionManager.profileId = probed.second.toString()
                                dynamicStudentId = 0L
                                dynamicPersonId = 0L
                            }
                        } else if (probed != null) {
                            mobileProfileResp = probed.first
                        }
                    }
                } catch (_: Exception) {}
            }

            // Автодетект Колледжа МЭШ (СПО), если пользователь вошёл с дефолтным регионом Москва (77),
            // но школьный профиль не найден или пуст
            if (RegionRegistry.currentRegion.rgn == RegionRegistry.REGION_MOSCOW &&
                (!mobileProfileResp.isSuccessful || mobileProfileResp.body()?.children.isNullOrEmpty())
            ) {
                val prevRoleId = sessionManager.collegeRoleId
                val prevProfileId = dynamicProfileId
                try {
                    RegionRegistry.setActiveRegion(RegionRegistry.REGION_MOSCOW_COLLEGE)
                    val (curRaw, curBearer) = currentRawAndBearer()
                    val collegeInfoResp = MeshNetworkClient.profileInfoApi.getCollegeProfileInfo(curBearer, curRaw)
                    val collegeCandidates = if (collegeInfoResp.isSuccessful) {
                        orderCandidates(collegeInfoResp.body())
                    } else {
                        emptyList()
                    }
                    val probedCollege = probeProfileCandidates(collegeCandidates, dynamicProfileId, isCollege = true)
                    val collegeMobileResp = probedCollege?.first
                    val resolvedCollegeId = probedCollege?.second ?: dynamicProfileId
                    if (collegeMobileResp != null && collegeMobileResp.isSuccessful && hasUsableProfileBody(collegeMobileResp)) {
                        if (resolvedCollegeId != prevProfileId && resolvedCollegeId > 0L) {
                            dynamicStudentId = 0L
                            dynamicPersonId = 0L
                            sessionManager.clearSessionIdentity(clearProfileId = false)
                            sessionManager.collegeRoleId = RegionRegistry.collegeRoleId
                            _studentProfile.value = StudentProfile()
                        }
                        dynamicProfileId = resolvedCollegeId
                        sessionManager.profileId = resolvedCollegeId.toString()
                        sessionManager.selectedRegionId = RegionRegistry.REGION_MOSCOW_COLLEGE
                        mobileProfileResp = collegeMobileResp
                        ru.mesh.expressive.util.RegionDiagnosticsLog.log(
                            "COLLEGE_AUTO",
                            "Auto-switched region to MOSCOW_COLLEGE (profileId=$resolvedCollegeId, role=${RegionRegistry.collegeRoleId}, ${ru.mesh.expressive.data.local.TokenUtils.describeJwtForDiagnostics(curRaw)})"
                        )
                    } else {
                        sessionManager.collegeRoleId = prevRoleId
                        RegionRegistry.setActiveRegion(RegionRegistry.REGION_MOSCOW)
                    }
                } catch (_: Exception) {
                    sessionManager.collegeRoleId = prevRoleId
                    RegionRegistry.setActiveRegion(RegionRegistry.REGION_MOSCOW)
                }
            }

            if (!mobileProfileResp.isSuccessful || mobileProfileResp.body() == null) {
                try {
                    val (curRaw, curBearer) = currentRawAndBearer()
                    val webProfileResp = MeshNetworkClient.familyWebApi.getProfile(
                        token = curRaw,
                        profileId = dynamicProfileId,
                        bearerToken = curBearer,
                        skipUnauthNotify = "1"
                    )
                    if (webProfileResp.isSuccessful && webProfileResp.body() != null) {
                        mobileProfileResp = webProfileResp
                    } else if (mobileProfileResp.code() == 401 || webProfileResp.code() == 401) {
                        ru.mesh.expressive.util.RegionDiagnosticsLog.log(
                            "AUTH_PROBE",
                            "Profile 401 (rgn=${RegionRegistry.currentRegion.rgn}, pid=$dynamicProfileId, role=${RegionRegistry.collegeRoleId}, ${ru.mesh.expressive.data.local.TokenUtils.describeJwtForDiagnostics(curRaw)})"
                        )
                        notifyUnauthorized()
                    }
                } catch (_: Exception) {}
            }

            mobileProfileResp
            }

            if (profileResp.isSuccessful && profileResp.code() != 202 && profileResp.body() != null) {
                val body = profileResp.body()!!
                val prof = body.profile
                val choice = body.familyChoice(sessionManager.studentId, requestedChildId,
                    sessionManager.collegeRoleId == "2" || (verifiedParentId > 0 && verifiedParentId == prof?.id))
                val parent = choice.parent
                val allowed = body.children.filter { it.id in choice.authorized }.distinctBy { it.id }
                val child = allowed.firstOrNull { it.id == choice.selected }
                if (requestedChildId != null && (parent != expectedParentId || child == null)) return@withContext
                _verifiedOwnDiary.value = parent == null && prof?.id != null && (child == null || child.id == prof.id) && sessionManager.collegeRoleId != "2"
                if (parent != null) {
                    verifiedParentId = parent
                    _linkedChildren.value = allowed.filter { it.id != parent }.map { item ->
                        LinkedChild(item.id!!, listOfNotNull(item.firstName,item.lastName).joinToString(" ").ifBlank { "Ученик" },item.className.orEmpty())
                    }
                } else {
                    verifiedParentId = 0L
                    _linkedChildren.value = emptyList()
                }
                if (choice.needsSelection) {
                    requireDiarySelection()
                    return@withContext
                }
                if (_diaryUnavailable.value) {
                    val own = prof?.id?.takeIf { it > 0L && it == sessionManager.studentId && parent == null }
                    if (child == null && own == null) return@withContext
                    allowSelectedDiary()
                }
                val changedChild = child?.id?.let { sessionManager.studentId > 0L && sessionManager.studentId != it } == true
                if (changedChild) clearFamilyCaches(clearDisk = parent == null)

                if (prof?.id != null) {
                    dynamicProfileId = prof.id
                    if (parent == null) sessionManager.profileId = prof.id.toString()
                }

                if (child != null) {
                    val cUid = child.classUid ?: ""
                    val cUnitId = child.classUnitId ?: 0L
                    val sId = child.id ?: dynamicStudentId
                    val pId = child.id ?: dynamicProfileId

                    if (parent != null) sessionManager.setFamilyIdentity(parent, sId, pId, cUid, cUnitId)
                    else {
                        sessionManager.classUid = cUid
                        sessionManager.classUnitId = cUnitId
                        sessionManager.studentId = sId
                        sessionManager.personId = pId
                    }
                    if (dynamicProfileId == 0L) dynamicProfileId = pId
                    dynamicStudentId = sId
                    dynamicPersonId = pId

                    val profileObj = StudentProfile(
                        id = child.id?.toString() ?: "",
                        personId = child.id ?: 0L,
                        contingentGuid = child.contingentGuid ?: if (changedChild) "" else _studentProfile.value.contingentGuid,
                        classUid = cUid,
                        classUnitId = cUnitId,
                        classLevelId = child.classLevelId ?: 0,
                        firstName = child.firstName ?: "",
                        lastName = child.lastName ?: "",
                        middleName = child.middleName ?: "",
                        className = child.className ?: "",
                        schoolName = child.school?.shortName ?: child.school?.name ?: "",
                        gpa = if (changedChild) 0.0 else _studentProfile.value.gpa
                    )
                    _studentProfile.value = profileObj
                    sessionManager.cachedProfile = profileObj
                    requestedVerified = requestedChildId == child.id
                } else if (prof != null) {
                    val fallbackId = prof.id ?: dynamicProfileId
                    val shouldUpdateCollegeStudent = RegionRegistry.currentRegion.isCollege &&
                        fallbackId != 0L &&
                        dynamicProfileId == fallbackId &&
                        dynamicStudentId != fallbackId
                    if ((dynamicStudentId == 0L && fallbackId != 0L) || shouldUpdateCollegeStudent) {
                        dynamicStudentId = fallbackId
                        sessionManager.studentId = fallbackId
                        sessionManager.personId = fallbackId
                    }
                    val profileObj = _studentProfile.value.copy(
                        id = prof.id?.toString() ?: "",
                        personId = fallbackId,
                        firstName = prof.firstName ?: "",
                        lastName = prof.lastName ?: "",
                        middleName = prof.middleName ?: ""
                    )
                    _studentProfile.value = profileObj
                    sessionManager.cachedProfile = profileObj
                }
            }
        } catch (_: Exception) {}

        if (_diaryUnavailable.value || (requestedChildId != null && !requestedVerified)) return@withContext
        val activeGuid = _studentProfile.value.contingentGuid
        val activeClassUid = _studentProfile.value.classUid

        val extraHwList = mutableListOf<HomeworkItem>()

        // 2. Расписание уроков на неделю (EventCalendar API)
        try {
            if (activeGuid.isNotBlank()) {
                val scheduleRead = scheduleLedger.startRead()
                val requested = scheduleDates(mondayStr, twoWeeksSundayStr)
                val evResp = MeshNetworkClient.eventCalendarApi.getEvents(
                    token = currentRawAndBearer().second,
                    profileId = dynamicProfileId,
                    personIds = activeGuid,
                    beginDate = mondayStr,
                    endDate = twoWeeksSundayStr
                )
                if (evResp.isSuccessful && evResp.code() != 202 && evResp.body()?.response != null) {
                    val eventsList = evResp.body()!!.response.orEmpty()
                    val eventMap = mutableMapOf<String, MutableList<LessonScheduleItem>>()

                    eventsList.sortedBy { it.startAt }.forEach { ev ->
                        val startIso = ev.startAt ?: ""
                        val dateKey = startIso.take(10).takeIf { it in requested } ?: return@forEach
                        val startTime = if (startIso.length >= 16) startIso.substring(11, 16) else ""
                        val finishIso = ev.finishAt ?: ""
                        val endTime = if (finishIso.length >= 16) finishIso.substring(11, 16) else ""

                        val roomFormatted = when {
                            !ev.roomNumber.isNullOrBlank() -> "Каб. ${ev.roomNumber}"
                            !ev.roomName.isNullOrBlank() -> "Каб. ${ev.roomName}"
                            else -> "Кабинет"
                        }

                        val teacherObj = ev.teacher
                        val teacherFormatted = teacherObj?.fullName().orEmpty()

                        val hwDesc = ev.homework?.descriptions?.filter { it.isNotBlank() }?.joinToString("; ")
                        val firstMark = ev.marks?.firstOrNull()
                        val rawMarkStr = firstMark?.value?.trim()
                        val isPt = firstMark?.isPoint == true || rawMarkStr?.endsWith(".") == true || rawMarkStr == "."
                        val markVal = rawMarkStr?.removeSuffix(".")?.toIntOrNull()
                        val markW = firstMark?.weight ?: 1.0

                        val currentDayLessons = eventMap.getOrPut(dateKey) { mutableListOf() }
                        val lessonNum = currentDayLessons.size + 1

                        val eventMatCount = (ev.homework?.materials?.let { (it.countHomework ?: 0) + (it.countLearn ?: 0) + (it.countExecute ?: 0) } ?: 0) +
                            (ev.materials?.let { (it.countHomework ?: 0) + (it.countLearn ?: 0) + (it.countExecute ?: 0) } ?: 0)

                        val original = replacementOriginal(ev, eventsList)
                        val lessonItem = LessonScheduleItem(
                            id = ev.id?.toString() ?: "ev_${lessonNum}_$dateKey",
                            subject = ev.subjectName ?: "Урок",
                            subjectId = ev.subjectId ?: 0L,
                            date = dateKey,
                            lessonNumber = lessonNum,
                            startTime = startTime,
                            endTime = endTime,
                            room = roomFormatted,
                            teacherName = teacherFormatted,
                            teacherSpecialty = teacherObj?.explicitSpecialty(),
                            isOngoing = false,
                            isCanceled = ev.cancelled == true,
                            attendanceStatus = attendanceFromMark(rawMarkStr)
                                ?: if (ev.isMissedLesson == true) recordedAbsence(null) else AttendanceType.PRESENT,
                            isReplacement = ev.isReplacement,
                            originalSubject = original?.subjectName,
                            originalRoom = original?.roomNumber ?: original?.roomName,
                            mark = markVal,
                            rawMark = rawMarkStr?.takeUnless { attendanceFromMark(it) != null },
                            isPoint = isPt,
                            pointDate = firstMark?.pointDate,
                            markId = firstMark?.id,
                            markWeight = markW,
                            markComment = firstMark?.comment,
                            homework = hwDesc,
                            topic = ev.lessonTheme ?: ev.title,
                            isControlWork = ev.courseLessonType == "THEMATIC_TEST" ||
                                ev.courseLessonType == "MODULE_TEST" ||
                                ev.lessonForm?.name?.contains("контрольн", ignoreCase = true) == true,
                            lessonFormName = ev.lessonForm?.name,
                            materialsCount = eventMatCount,
                            source = ev.source,
                            bellId = ev.bellId
                        )
                        currentDayLessons.add(lessonItem)

                        if (!hwDesc.isNullOrBlank()) {
                            val formattedDate = formatApiDateToReadable(dateKey, todayStr, tomorrowStr)
                            val executeMatCount = (ev.homework?.materials?.countExecute ?: 0) +
                                (ev.materials?.countExecute ?: 0)
                            extraHwList.add(
                                HomeworkItem(
                                    id = "ev_hw_${ev.id ?: 0}_${dateKey}_${lessonNum}_${hwDesc.hashCode()}",
                                    lessonId = ev.id,
                                    subject = ev.subjectName ?: "Предмет",
                                    description = hwDesc,
                                    date = dateKey,
                                    dueDate = formattedDate,
                                    isDone = calendarHomeworkDone(ev.homework.executeCount, ev.homework.totalCount),
                                    hasDigitalTest = executeMatCount > 0,
                                    rawDueDate = dateKey,
                                    rawTargetDate = dateKey,
                                    targetDate = formattedDate,
                                    assignedDate = dateKey,
                                    materialsCount = eventMatCount
                                )
                            )
                        }
                    }

                    val covered = if (eventsList.all { validCalendarDate(it.startAt) }) requested else eventMap.keys
                    publishSchedule(scheduleRead, covered, eventMap)
                }
            }
        } catch (_: Exception) {}

        // 3. Домашние задания (Mobile API + EventCalendar)
        try {
            if (dynamicStudentId > 0) {
                val read = homework.startRead()
                val payload = try {
                    MeshNetworkClient.familyMobileApi.getHomeworksShort(
                        currentRawAndBearer().second,
                        dynamicProfileId,
                        RegionRegistry.currentRegion.mesSubsystem,
                        "diary-mobile",
                        dynamicStudentId,
                        weekAgoStr,
                        twoWeeksAheadStr
                    ).takeIf { it.isSuccessful && it.code() != 202 }?.body()?.payload
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                val primaryHwList = payload?.mapIndexed { idx, item ->
                    val dateAssigned = item.dateAssignedOn ?: ""
                    val dueDate = item.date ?: ""
                    val lessonDateTime = item.lessonDateTime ?: ""
                    val rawTargetDate = if (lessonDateTime.length >= 10) lessonDateTime.take(10) else dueDate
                    val formattedDueDate = formatApiDateToReadable(dueDate, todayStr, tomorrowStr)
                    val formattedTargetDate = formatApiDateToReadable(rawTargetDate, todayStr, tomorrowStr)
                    val (parsedHasDigitalTest, parsedMaterialRefs, parsedMatUuidsCount) =
                        parseHomeworkMaterialsAmount(item.materialsAmount, item.homeworkEntryStudentId)
                    HomeworkItem(
                        id = item.homeworkEntryStudentId?.toString()
                            ?: "hw_${item.lessonId ?: 0}_${item.subjectId ?: 0}_${dueDate}_${idx}",
                        homeworkEntryStudentId = item.homeworkEntryStudentId,
                        lessonId = item.lessonId,
                        subject = item.subjectName ?: "Предмет",
                        subjectId = item.subjectId ?: 0L,
                        description = item.description ?: "Задание",
                        date = dateAssigned,
                        dueDate = formattedDueDate,
                        isDone = item.isDone == true,
                        completionKnown = item.isDone != null,
                        hasDigitalTest = parsedHasDigitalTest,
                        createdAt = dateAssigned,
                        attachments = item.attachments.orEmpty().map { a ->
                            val baseSchoolUrl = RegionRegistry.currentRegion.apiSchoolUrl.trimEnd('/')
                            val downloadUrl = when {
                                !a.url.isNullOrBlank() -> RegionRegistry.rewriteUrl(a.url)
                                !a.link.isNullOrBlank() -> RegionRegistry.rewriteUrl(a.link)
                                a.fileId != null && item.homeworkEntryStudentId != null ->
                                    "$baseSchoolUrl/api/family/mobile/v1/homeworks/${item.homeworkEntryStudentId}/attachment/${a.fileId}"
                                a.id != null && item.homeworkEntryStudentId != null ->
                                    "$baseSchoolUrl/api/family/mobile/v1/homeworks/${item.homeworkEntryStudentId}/attachment/${a.id}"
                                else -> ""
                            }
                            HomeworkAttachmentItem(
                                id = a.id,
                                fileId = a.fileId ?: a.id,
                                name = a.name ?: a.fileName ?: "Файл",
                                url = downloadUrl
                            )
                        },
                        materialRefs = parsedMaterialRefs,
                        rawDueDate = dueDate,
                        rawTargetDate = rawTargetDate,
                        targetDate = formattedTargetDate,
                        assignedDate = dateAssigned,
                        materialsCount = parsedMatUuidsCount + (item.attachments?.size ?: 0)
                    )
                }

                val combinedHw = refreshedHomework(homeworkList.value, primaryHwList, extraHwList)
                    .sortedWith(
                        compareBy<HomeworkItem> { it.isDone }
                            .thenBy { if (it.rawTargetDate.isNotBlank()) it.rawTargetDate else if (it.rawDueDate.isNotBlank()) it.rawDueDate else "9999-99-99" }
                            .thenBy { if (it.rawDueDate.isNotBlank()) it.rawDueDate else "9999-99-99" }
                            .thenBy { it.subject }
                    )
                val homeworkLoaded = primaryHwList != null
                if (homeworkLoaded || extraHwList.isNotEmpty()) {
                    val days = scheduleDates(weekAgoStr, twoWeeksAheadStr)
                    val coverage = HomeworkCoverage(days, if (homeworkLoaded) days else emptySet())
                    homework.refresh(read, sessionManager.withPersonalProgress(combinedHw), coverage)
                }
            }
        } catch (_: Exception) {}

        // 3.1. Каникулы и учебные периоды (Mobile API)
        try {
            if (dynamicStudentId > 0) {
                val acCal = java.util.Calendar.getInstance()
                val curYear = acCal.get(java.util.Calendar.YEAR)
                val curMonth = acCal.get(java.util.Calendar.MONTH) // 0-based (8 = September)
                val academicStartYear = if (curMonth >= java.util.Calendar.AUGUST) curYear else curYear - 1
                val periodsResp = MeshNetworkClient.familyMobileApi.getPeriodsSchedules(
                    token = bearerToken,
                    profileId = dynamicProfileId,
                    studentId = dynamicStudentId,
                    from = "$academicStartYear-09-01",
                    to = "${academicStartYear + 1}-05-31"
                )
                if (periodsResp.isSuccessful && periodsResp.body() != null) {
                    val periods = sanitizePeriodSchedule(periodsResp.body()!!)
                    _periodsSchedules.value = periods
                    sessionManager.cachedPeriodsSchedules = periods
                    val vacs = calculateVacationPeriods(periods)
                    _vacationPeriods.value = vacs
                    _upcomingVacation.value = vacs.find { v -> v.isCurrent || v.isUpcoming }
                }
                // Реальные границы четвертей/триместров/полугодий из core/family/v1/periods_schedules
                val activeRegion = RegionRegistry.currentRegion
                val corePeriodsResp = runCatching {
                    MeshExtendedNetworkClient.ejCoreExtendedApi.getCorePeriodsSchedules(
                        ejPrefix = activeRegion.ejApiPrefix,
                        token = bearerToken,
                        profileId = dynamicProfileId,
                        subsystem = activeRegion.mesSubsystem,
                        studentProfileId = dynamicStudentId
                    )
                }.getOrNull()
                if (corePeriodsResp != null && corePeriodsResp.isSuccessful) {
                    val extractedCorePeriods = corePeriodsResp.body()
                        ?.firstOrNull()
                        ?.periods
                        .orEmpty()
                        .filter { it.isVacation != true && !it.name.isNullOrBlank() }
                    if (extractedCorePeriods.isNotEmpty()) {
                        _corePeriods.value = extractedCorePeriods
                        sessionManager.cachedCorePeriods = extractedCorePeriods
                    }
                }
            }
        } catch (_: Exception) {}

        // 3.2. Портфолио, олимпиады, награды и диагностики (Portfolio Gateway API)
        try {
            fetchPortfolioInternal(bearerToken, dynamicProfileId, _studentProfile.value.contingentGuid)
        } catch (_: Exception) {}

        // 3.3. Экзамены ГИА / Пробные и Подготовка ЕГЭ/ОГЭ
        try {
            fetchExamsInternal(bearerToken, dynamicProfileId, _studentProfile.value.contingentGuid)
        } catch (_: Exception) {}

        // 4. Оценки и сводки по предметам (Mobile API)
        try {
            if (dynamicStudentId > 0) {
                // Fetch detailed marks to get accurate created_at with seconds
                val cacheControlHeader = if (forceRefresh) "no-cache" else null
                val rawMarksMap = mutableMapOf<String, MarkByDateItemDTO>()
                try {
                    val rawMarksResp = MeshNetworkClient.familyMobileApi.getMarks(
                        currentRawAndBearer().second, dynamicProfileId, RegionRegistry.currentRegion.mesSubsystem, "diary-mobile", dynamicStudentId,
                        ru.mesh.expressive.util.DateUtils.getAcademicYearStart(),
                        "${ru.mesh.expressive.util.DateUtils.getAcademicStartYear() + 1}-08-31",
                        cacheControlHeader
                    )
                    if (rawMarksResp.isSuccessful && rawMarksResp.body()?.payload != null) {
                        rawMarksResp.body()!!.payload.orEmpty().forEach { rm ->
                            rm.id?.let { rawMarksMap[it.toString()] = rm }
                        }
                    }
                } catch (_: Exception) {}

                val marksResp = MeshNetworkClient.familyMobileApi.getSubjectMarksShort(
                    currentRawAndBearer().second, dynamicProfileId, RegionRegistry.currentRegion.mesSubsystem, "diary-mobile", dynamicStudentId, cacheControlHeader
                )
                if (marksResp.isSuccessful && marksResp.body()?.payload != null) {
                    val subjectsList = marksResp.body()!!.payload.orEmpty()
                    val summaries = subjectsList.map { subj ->
                        val avg = subj.average?.replace(",", ".")?.toDoubleOrNull() ?: 0.0
                        val sName = subj.subjectName ?: ""
                        val sId = subj.subjectId ?: 0L

                        // 1. Сначала берём полные детальные оценки из /marks для данного предмета (если есть)
                        val marksForSubjFromAll = rawMarksMap.values.filter { rm ->
                            (sId > 0 && rm.subjectId == sId) ||
                            (sName.isNotBlank() && rm.subjectName.equals(sName, ignoreCase = true))
                        }

                        val mappedFromRaw = marksForSubjFromAll.map { rm ->
                                val mid = rm.id?.toString() ?: ""
                                val rawStr = rm.value?.trim() ?: ""
                                val isPt = rm.isPoint == true || !rm.pointDate.isNullOrBlank() || rawStr.endsWith(".") || rawStr == "."
                                val cleanStr = rawStr.removeSuffix(".").removeSuffix("*").trim()
                                val cleanVal = cleanStr.toIntOrNull() ?: 0
                                val isPtCorrected = rawStr.contains("*") || rawStr.endsWith("*")
                                MarkItem(
                                    id = mid,
                                    subject = sName.ifBlank { rm.subjectName ?: "" },
                                    subjectId = if (sId > 0) sId else (rm.subjectId ?: 0L),
                                    value = cleanVal,
                                    rawValue = rawStr,
                                    isPoint = isPt,
                                    pointDate = rm.pointDate,
                                    weight = rm.weight ?: 1.0,
                                    date = rm.date ?: "",
                                    topic = rm.controlFormName ?: rm.comment ?: "",
                                    isExam = rm.isExam == true,
                                    controlFormName = rm.controlFormName,
                                    comment = rm.comment,
                                    createdAt = rm.createdAt,
                                    isPointCorrected = isPtCorrected,
                                    hasCorrection = isPtCorrected
                                )
                            }
                        val mappedFromShort = subj.marks.orEmpty().map { m ->
                                val mid = m.id?.toString() ?: ""
                                val detailed = rawMarksMap[mid]
                                val rawStr = m.value?.trim() ?: detailed?.value?.trim() ?: ""
                                val isPt = m.isPoint == true || detailed?.isPoint == true || !m.pointDate.isNullOrBlank() || !detailed?.pointDate.isNullOrBlank() || rawStr.endsWith(".") || rawStr == "."
                                val cleanStr = rawStr.removeSuffix(".").removeSuffix("*").trim()
                                val cleanVal = cleanStr.toIntOrNull() ?: 0
                                val ptDate = detailed?.pointDate ?: m.pointDate
                                val isPtCorrected = rawStr.contains("*") || rawStr.endsWith("*")
                                MarkItem(
                                    id = mid,
                                    subject = sName,
                                    subjectId = detailed?.subjectId ?: sId,
                                    value = cleanVal,
                                    rawValue = rawStr,
                                    isPoint = isPt,
                                    pointDate = ptDate,
                                    weight = detailed?.weight ?: m.weight ?: 1.0,
                                    date = detailed?.date ?: m.date ?: "",
                                    topic = detailed?.controlFormName ?: m.controlFormName ?: detailed?.comment ?: m.comment ?: "",
                                    isExam = detailed?.isExam ?: (m.isExam == true),
                                    controlFormName = detailed?.controlFormName ?: m.controlFormName,
                                    comment = detailed?.comment ?: m.comment,
                                    createdAt = detailed?.createdAt,
                                    isPointCorrected = isPtCorrected,
                                    hasCorrection = isPtCorrected
                                )
                            }
                        val existingIds = mappedFromRaw.mapNotNull { it.id.takeIf(String::isNotBlank) }.toHashSet()
                        val marksList = (mappedFromRaw + mappedFromShort.filter { it.id.isBlank() || it.id !in existingIds })
                            .sortedWith(
                                compareByDescending<MarkItem> { it.createdAt ?: it.date }
                                    .thenByDescending { it.id.toLongOrNull() ?: 0L }
                            )

                        val fixedVal = subj.fixedValue?.trim()?.ifBlank { null }
                        val periodStartYear = ru.mesh.expressive.util.DateUtils.getAcademicStartYear()
                        val rawPeriodsInfo = subj.periods.orEmpty().map { p ->
                            val pAvg = p.value?.replace(",", ".")?.toDoubleOrNull() ?: 0.0
                            val pFixed = p.fixedValue?.trim()?.ifBlank { null }
                            val pMarks = p.marks.orEmpty().map { pm ->
                                val mid = pm.id?.toString() ?: ""
                                val detailed = rawMarksMap[mid]
                                val rawStr = pm.value?.trim() ?: detailed?.value?.trim() ?: ""
                                val isPt = pm.isPoint == true || detailed?.isPoint == true || !pm.pointDate.isNullOrBlank() || !detailed?.pointDate.isNullOrBlank() || rawStr.endsWith(".") || rawStr == "."
                                val cleanStr = rawStr.removeSuffix(".").removeSuffix("*").trim()
                                val cleanVal = cleanStr.toIntOrNull() ?: 0
                                val ptDate = detailed?.pointDate ?: pm.pointDate
                                val isPtCorrected = rawStr.contains("*") || rawStr.endsWith("*")
                                MarkItem(
                                    id = mid,
                                    subject = sName,
                                    subjectId = detailed?.subjectId ?: sId,
                                    value = cleanVal,
                                    rawValue = rawStr,
                                    isPoint = isPt,
                                    pointDate = ptDate,
                                    weight = detailed?.weight ?: pm.weight ?: 1.0,
                                    date = detailed?.date ?: pm.date ?: "",
                                    topic = detailed?.controlFormName ?: pm.controlFormName ?: detailed?.comment ?: pm.comment ?: "",
                                    isExam = detailed?.isExam ?: (pm.isExam == true),
                                    controlFormName = detailed?.controlFormName ?: pm.controlFormName,
                                    comment = detailed?.comment ?: pm.comment,
                                    createdAt = detailed?.createdAt,
                                    isPointCorrected = isPtCorrected,
                                    hasCorrection = isPtCorrected
                                )
                            }
                            val pStart = ru.mesh.expressive.util.DateUtils.normalizePeriodDate(p.startIso ?: p.start, periodStartYear)
                            val pEnd = ru.mesh.expressive.util.DateUtils.normalizePeriodDate(p.endIso ?: p.end, periodStartYear)
                            val pMarkIds = pMarks.mapNotNull { it.id.takeIf(String::isNotBlank) }.toHashSet()
                            val extraPeriodMarks = if (pStart.isNotBlank() && pEnd.isNotBlank()) {
                                mappedFromRaw.filter { m ->
                                    val mDate = m.date.substringBefore("T").trim()
                                    mDate.isNotBlank() && mDate in pStart..pEnd && (m.id.isBlank() || m.id !in pMarkIds)
                                }
                            } else emptyList()
                            val mergedPeriodMarks = (extraPeriodMarks + pMarks).sortedWith(
                                compareByDescending<MarkItem> { it.createdAt ?: it.date }
                                    .thenByDescending { it.id.toLongOrNull() ?: 0L }
                            )
                            SubjectPeriodInfo(
                                title = p.title.orEmpty(),
                                average = pAvg,
                                fixedValue = pFixed,
                                startDate = pStart,
                                endDate = pEnd,
                                count = maxOf(p.count ?: 0, mergedPeriodMarks.size),
                                marks = mergedPeriodMarks
                            )
                        }
                        val periodsInfo = if (rawPeriodsInfo.isNotEmpty()) {
                            rawPeriodsInfo
                        } else if (!subj.period.isNullOrBlank()) {
                            val titleTrimmed = subj.period.trim()
                            val coreMatch = _corePeriods.value.firstOrNull {
                                it.isVacation != true &&
                                    (it.name.equals(titleTrimmed, ignoreCase = true) ||
                                        it.name?.contains(titleTrimmed, ignoreCase = true) == true ||
                                        titleTrimmed.contains(it.name.orEmpty(), ignoreCase = true))
                            }
                            val pStart = ru.mesh.expressive.util.DateUtils.normalizePeriodDate(
                                subj.start?.takeIf { it.isNotBlank() } ?: coreMatch?.beginDate,
                                periodStartYear
                            )
                            val pEnd = ru.mesh.expressive.util.DateUtils.normalizePeriodDate(
                                subj.end?.takeIf { it.isNotBlank() } ?: coreMatch?.endDate,
                                periodStartYear
                            )
                            val periodScopedMarks = if (pStart.isNotBlank() && pEnd.isNotBlank()) {
                                marksList.filter { m ->
                                    val mDate = m.date.substringBefore("T").trim()
                                    mDate.isNotBlank() && mDate in pStart..pEnd
                                }
                            } else {
                                mappedFromShort
                            }
                            listOf(
                                SubjectPeriodInfo(
                                    title = titleTrimmed,
                                    average = avg,
                                    fixedValue = fixedVal,
                                    startDate = pStart,
                                    endDate = pEnd,
                                    count = subj.count ?: periodScopedMarks.size,
                                    marks = periodScopedMarks
                                )
                            )
                        } else {
                            emptyList()
                        }

                        SubjectSummary(
                            subject = sName.ifBlank { "Предмет" },
                            subjectId = sId,
                            averageMark = avg,
                            finalMark = fixedVal,
                            marks = marksList,
                            periods = periodsInfo,
                            targetMark = 4.60
                        )
                    }
                    if (summaries.isNotEmpty()) {
                        val oldSummaries = _subjectSummaries.value
                        _subjectSummaries.value = summaries
                        sessionManager.cachedSubjectSummaries = summaries
                        ru.mesh.expressive.MeshApplication.appContext?.let { ctx ->
                            ru.mesh.expressive.util.MarksNotificationManager.processDiffAndNotify(
                                ctx, sessionManager, oldSummaries, summaries
                            )
                        }
                    }
                } else if (rawMarksMap.isNotEmpty()) {
                    val rawMarks = rawMarksMap.values.toList()
                    val grouped = rawMarks.groupBy { it.subjectName ?: "Предмет" }
                    val summaries = grouped.map { (subjName, markItems) ->
                        val marksList = markItems.map { m ->
                            val rawStr = m.value?.trim() ?: ""
                            val isPt = m.isPoint == true || rawStr.endsWith(".") || rawStr == "."
                            val cleanStr = rawStr.removeSuffix(".").removeSuffix("*").trim()
                            val cleanVal = cleanStr.toIntOrNull() ?: 0
                            val isPtCorrected = rawStr.contains("*") || rawStr.endsWith("*")
                            MarkItem(
                                id = m.id?.toString() ?: "",
                                subject = subjName,
                                subjectId = m.subjectId ?: 0L,
                                value = cleanVal,
                                rawValue = rawStr,
                                isPoint = isPt,
                                pointDate = m.pointDate,
                                weight = m.weight ?: 1.0,
                                date = m.date ?: "",
                                topic = m.controlFormName ?: m.comment ?: "",
                                isExam = m.isExam == true,
                                controlFormName = m.controlFormName,
                                comment = m.comment,
                                createdAt = m.createdAt,
                                isPointCorrected = isPtCorrected,
                                hasCorrection = isPtCorrected
                            )
                        }
                        val validMarks = marksList.filter { (!it.isPoint || it.isPointExpired) && it.effectiveValue in 2..5 }
                        val totalWeight = validMarks.sumOf { safeGradeWeight(it.weight) }
                        val weightedSum = validMarks.sumOf { it.effectiveValue * safeGradeWeight(it.weight) }
                        val avg = if (totalWeight > 0.0) weightedSum / totalWeight else 0.0
                        SubjectSummary(
                            subject = subjName,
                            averageMark = avg,
                            marks = marksList,
                            targetMark = 4.60
                        )
                    }
                    if (summaries.isNotEmpty()) {
                        val oldSummaries = _subjectSummaries.value
                        _subjectSummaries.value = summaries
                        sessionManager.cachedSubjectSummaries = summaries
                        ru.mesh.expressive.MeshApplication.appContext?.let { ctx ->
                            ru.mesh.expressive.util.MarksNotificationManager.processDiffAndNotify(
                                ctx, sessionManager, oldSummaries, summaries
                            )
                        }
                    }
                }
            }
        } catch (_: Exception) {}

        if (!RegionRegistry.currentRegion.isCollege) {
            try {
                // 5. Геймификация и Звезды
                var isGamificationProfileMissing = false
                if (activeGuid.isNotBlank()) {
                    val gamifResp = MeshNetworkClient.gamificationApi.getGamificationProfile(
                        bearerToken, dynamicProfileId, "familymp", "diary-mobile", activeGuid
                    )
                    if (gamifResp.isSuccessful && gamifResp.body() != null) {
                        val g = gamifResp.body()!!
                        realCoinsCount = g.coinsCount
                        val updated = g.copy(
                            infiniteStarsOverride = sessionManager.infiniteStarsOverride,
                            coinsCount = g.coinsCount,
                            dailyGiftAvailable = false
                        )
                        _gamificationProfile.value = updated
                        sessionManager.cachedGamificationProfile = updated
                    } else if (gamifResp.code() == 400) {
                        val errStr = try { gamifResp.errorBody()?.string().orEmpty() } catch (_: Exception) { "" }
                        if (errStr.contains("D001", ignoreCase = true)) {
                            isGamificationProfileMissing = true
                        }
                    }
                }

                // 5.1 Реальный рейтинг щедрости (POST /persons/rating) и одноклассники
                if (!isGamificationProfileMissing && activeClassUid.isNotBlank()) {
                _isClassmatesLoading.value = true
                try {
                    val cal = java.util.Calendar.getInstance()
                    cal.set(java.util.Calendar.DAY_OF_MONTH, 1)
                    val startOfMonthStr = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(cal.time)
                    cal.set(java.util.Calendar.DAY_OF_MONTH, cal.getActualMaximum(java.util.Calendar.DAY_OF_MONTH))
                    val endOfMonthStr = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(cal.time)

                    val ratingResp = runCatching {
                        MeshNetworkClient.gamificationApi.getPersonsRating(
                            bearerToken, dynamicProfileId, "familymp", "diary-mobile",
                            PersonsRatingRequestBody(
                                filters = ClassUidFilter(
                                    classUid = activeClassUid,
                                    startedAt = startOfMonthStr,
                                    endedAt = endOfMonthStr
                                )
                            )
                        )
                    }.getOrNull()

                    // 5.2 Поиск одноклассников (POST /persons/search)
                    val searchResp = runCatching {
                        MeshNetworkClient.gamificationApi.getPersonsSearch(
                            bearerToken, dynamicProfileId, "familymp", "diary-mobile",
                            PersonsSearchFilterBody(filters = ClassUidFilter(classUid = activeClassUid))
                        )
                    }.getOrNull()

                    val searchItems = if (searchResp != null && searchResp.isSuccessful) {
                        searchResp.body().orEmpty()
                    } else {
                        emptyList()
                    }
                    val birthdayMap = searchItems.associate { it.gamificationId to it.isBirthdayToday }
                    val myGamifId = _gamificationProfile.value.gamificationId.orEmpty()
                    val myProfileId = _studentProfile.value.profileId.takeIf { it > 0L } ?: dynamicProfileId
                    val myFirstName = _studentProfile.value.firstName
                    val myLastName = _studentProfile.value.lastName

                    if (ratingResp != null && ratingResp.isSuccessful && ratingResp.body() != null && ratingResp.body()!!.content.isNotEmpty()) {
                        val items = ratingResp.body()!!.content

                        val leadersList = items.map { item ->
                            val isMe = isCurrentUserRatingItem(item, myGamifId, myProfileId, myFirstName, myLastName)
                            StarLeaderItem(
                                rank = item.rating,
                                name = if (isMe) "${item.firstName} ${item.lastName} (Вы)" else "${item.firstName} ${item.lastName}.",
                                className = _studentProfile.value.className,
                                spentStars = item.spentPoints,
                                gamificationId = item.gamificationId,
                                isCurrentUser = isMe
                            )
                        }
                        _starLeaders.value = leadersList
                        sessionManager.cachedStarLeaders = leadersList

                        val classmatesList = items.map { item ->
                            val isMe = isCurrentUserRatingItem(item, myGamifId, myProfileId, myFirstName, myLastName)
                            ClassmateItem(
                                profileId = item.profileId,
                                gamificationId = item.gamificationId,
                                firstName = item.firstName,
                                lastName = item.lastName,
                                rank = item.rating,
                                spentStars = item.spentPoints,
                                isBirthdayToday = birthdayMap[item.gamificationId] == true,
                                isCurrentUser = isMe
                            )
                        }
                        _classmates.value = classmatesList
                        sessionManager.cachedClassmates = classmatesList
                    } else if (searchItems.isNotEmpty()) {
                        val fallbackClassmates = searchItems.mapIndexed { idx, s ->
                            val pseudo = PersonRatingItem(
                                profileId = s.id,
                                gamificationId = s.gamificationId,
                                firstName = s.firstName,
                                lastName = s.lastName,
                                rating = idx + 1,
                                spentPoints = 0
                            )
                            val isMe = isCurrentUserRatingItem(pseudo, myGamifId, myProfileId, myFirstName, myLastName)
                            ClassmateItem(
                                profileId = s.id,
                                gamificationId = s.gamificationId,
                                firstName = s.firstName,
                                lastName = s.lastName,
                                rank = idx + 1,
                                spentStars = 0,
                                isBirthdayToday = s.isBirthdayToday,
                                isCurrentUser = isMe
                            )
                        }
                        _classmates.value = fallbackClassmates
                        sessionManager.cachedClassmates = fallbackClassmates
                    }

                    val birthdayNames = _classmates.value
                        .filter { it.isBirthdayToday && !it.isCurrentUser }
                        .map { "${it.firstName} ${it.lastName}".trim() }
                        .filter { it.isNotBlank() }
                    if (birthdayNames.isNotEmpty()) {
                        ru.mesh.expressive.MeshApplication.appContext?.let { ctx ->
                            ru.mesh.expressive.util.MarksNotificationManager.notifyClassmateBirthdaysIfNeeded(
                                ctx, sessionManager, birthdayNames
                            )
                        }
                    }
                } finally {
                    _isClassmatesLoading.value = false
                }
            } else {
                _isClassmatesLoading.value = false
            }

            val actualGamifId = (_gamificationProfile.value.id ?: dynamicProfileId).toString()
            if (!isGamificationProfileMissing && dynamicProfileId > 0L && actualGamifId != "0") {
                fetchGamificationWorksList(bearerToken, dynamicProfileId, actualGamifId)

                val rewardsResp = MeshNetworkClient.gamificationApi.searchRewards(
                    bearerToken, dynamicProfileId, "familymp", "diary-mobile", ru.mesh.expressive.data.remote.RewardsSearchRequestBody()
                )
                if (rewardsResp.isSuccessful && rewardsResp.body() != null && rewardsResp.body()!!.items.isNotEmpty()) {
                    _rewards.value = rewardsResp.body()!!.items
                    sessionManager.cachedRewards = rewardsResp.body()!!.items
                }

                val feedResp = MeshNetworkClient.gamificationApi.getProfileRewards(
                    token = bearerToken,
                    profileId = dynamicProfileId,
                    subsystem = "familymp",
                    clientType = "diary-mobile",
                    profileIdPath = actualGamifId,
                    request = ProfileRewardsRequestBody()
                )
                if (feedResp.isSuccessful && feedResp.body() != null) {
                    val feedItems = feedResp.body()!!.items
                    if (feedItems.isNotEmpty()) {
                        _profileRewards.value = feedItems
                        sessionManager.cachedProfileRewards = feedItems
                    }
                }
            }
            } catch (_: Exception) {}
        } else {
            _isClassmatesLoading.value = false
        }

        try {
            // 6. Москвёнок (Питание)
            val mealsGuid = activeGuid.ifBlank { sessionManager.cachedProfile?.contingentGuid.orEmpty() }
            if (mealsGuid.isNotBlank()) {
                val clientIdsArrayJson = "[{\"personId\":\"$mealsGuid\"}]"
                val clientIdObjectJson = "{\"personId\":\"$mealsGuid\"}"
                val mealsResp = MeshNetworkClient.mealsApi.getBalance(
                    bearerToken, "familymp", "diary-mobile", clientIdsArrayJson
                )
                if (mealsResp.isSuccessful && !mealsResp.body().isNullOrEmpty()) {
                    val b = mealsResp.body()!!.first()
                    if (b.balance != null) {
                        val rawBalance = b.balance
                        val balanceRub = rawBalance.toDouble() / 100.0
                        val updated = _mealsBalance.value.copy(
                            clientBalanceRub = balanceRub,
                            dailyLimitRub = b.expenseConstraints?.expenseDayLimit,
                            cardId = b.contractId?.toString() ?: _mealsBalance.value.cardId
                        )
                        _mealsBalance.value = updated
                        sessionManager.cachedMealsBalance = updated
                    }
                } else if (!mealsResp.isSuccessful) {
                    ru.mesh.expressive.util.RegionDiagnosticsLog.log(
                        "MEALS",
                        "getBalance failed: HTTP ${mealsResp.code()}"
                    )
                }

                val ordersResp = MeshNetworkClient.mealsApi.getOrders(
                    bearerToken, "familymp", "diary-mobile", clientIdObjectJson, "2026-01-01", todayStr
                )
                if (ordersResp.isSuccessful && ordersResp.body() != null && ordersResp.body()!!.orders.isNotEmpty()) {
                    val txList = ordersResp.body()!!.orders.mapNotNull { order ->
                        val firstItemName = order.items.firstOrNull()?.complex?.name
                            ?: order.items.firstOrNull()?.dish?.name
                            ?: "Буфет / Комплекс"
                        val priceRub = (order.price ?: order.totalPrice ?: 0).toDouble() / 100.0
                        val rawDate = order.deliveredAt ?: order.createdAt ?: ""
                        val dateFormatted = if (rawDate.length >= 10) rawDate.substring(5, 10).replace("-", ".") else rawDate
                        MealTransaction(
                            id = order.orderId?.toString() ?: "",
                            title = firstItemName,
                            amountRub = if (priceRub > 0) priceRub else 156.76,
                            timestamp = dateFormatted,
                            isDebit = true
                        )
                    }
                    val updated = _mealsBalance.value.copy(transactions = txList)
                    _mealsBalance.value = updated
                    sessionManager.cachedMealsBalance = updated
                }

                // Предзагрузка меню столовой на сегодня (не блокирует и не роняет загрузку)
                runCatching { loadCanteenMenu(todayStr, forceRefresh = false) }
            }
        } catch (_: Exception) {}

        try {
            // 7. Рейтинг успеваемости (GET /rank/class — доступен только в школьной Москве, напр. на authedu.mosreg.ru его нет)
            val effectiveGuid = if (activeGuid.isNotBlank()) activeGuid else sessionManager.cachedProfile?.contingentGuid.orEmpty()
            val effectiveClassUnitId = if (_studentProfile.value.classUnitId > 0) _studentProfile.value.classUnitId else sessionManager.classUnitId
            if (RegionRegistry.currentRegion.supportsMoscowExclusiveFeatures && effectiveGuid.isNotBlank() && effectiveClassUnitId > 0) {
                val ratingResp = MeshNetworkClient.ratingApi.getClassRank(
                    token = bearerToken,
                    subsystem = "familymp",
                    clientType = "diary-mobile",
                    personId = effectiveGuid,
                    classUnitId = effectiveClassUnitId,
                    date = todayStr
                )
                if (ratingResp.isSuccessful && ratingResp.body() != null) {
                    val rankList = ratingResp.body()!!
                    val myItem = rankList.find { it.personId.equals(effectiveGuid, ignoreCase = true) }
                    val classRank = myItem?.rank?.rankPlace ?: 0
                    val avgMark = myItem?.rank?.averageMarkFive ?: 0.0
                    val rankDelta = if (myItem?.rank?.rankStatus.equals("UP", ignoreCase = true)) 1 else if (myItem?.rank?.rankStatus.equals("DOWN", ignoreCase = true)) -1 else 0

                    val classmatesMap = _classmates.value.associateBy { it.profileId }
                    val classmatesGamifMap = _classmates.value.associateBy { it.gamificationId }

                    val academicItems = coroutineScope {
                        rankList.map { item ->
                            async(Dispatchers.IO) {
                                val isMe = item.personId.equals(effectiveGuid, ignoreCase = true)
                                val place = item.rank?.rankPlace ?: 0
                                val guid = item.personId.orEmpty()

                                var name = if (isMe) "${_studentProfile.value.lastName} ${_studentProfile.value.firstName} (Вы)" else ""
                                var gamifId = if (isMe) _gamificationProfile.value.gamificationId.orEmpty() else ""
                                var pid = if (isMe) dynamicProfileId else 0L

                                if (!isMe && guid.isNotBlank()) {
                                    try {
                                        val profResp = MeshNetworkClient.gamificationApi.getGamificationProfile(
                                            token = bearerToken,
                                            profileId = dynamicProfileId,
                                            subsystem = "familymp",
                                            clientType = "diary-mobile",
                                            personId = guid
                                        )
                                        if (profResp.isSuccessful && profResp.body() != null) {
                                            val p = profResp.body()!!
                                            val fn = p.firstName.orEmpty()
                                            val ln = p.lastName.orEmpty()
                                            gamifId = p.gamificationId.orEmpty()
                                            pid = p.id ?: 0L

                                            val cm = classmatesMap[pid] ?: classmatesGamifMap[gamifId]
                                            val fullLn = cm?.lastName?.ifBlank { ln } ?: ln
                                            name = if (fn.isNotBlank()) "$fn $fullLn".trim() else ""
                                        }
                                    } catch (_: Exception) {}
                                }

                                AcademicClassRankItem(
                                    rankPlace = place,
                                    averageMark = item.rank?.averageMarkFive ?: 0.0,
                                    rankStatus = item.rank?.rankStatus ?: "stable",
                                    rankPlace30 = item.rank?.rankPlace30 ?: 0,
                                    averageMark30 = item.rank?.averageMarkFive30 ?: 0.0,
                                    rankStatus30 = item.rank?.rankStatus30 ?: "stable",
                                    isCurrentUser = isMe,
                                    personId = guid,
                                    imageId = item.imageId,
                                    displayName = name,
                                    gamificationId = gamifId,
                                    profileId = pid
                                )
                            }
                        }.awaitAll()
                    }.mapIndexed { idx, it ->
                        if (it.displayName.isBlank()) {
                            it.copy(displayName = "Ученик ${idx + 1}")
                        } else it
                    }

                    val reconciledAcademicItems = sortServerRankItems(academicItems, effectiveGuid)

                    _academicClassRanks.value = reconciledAcademicItems
                    sessionManager.cachedAcademicClassRanks = reconciledAcademicItems
                    android.util.Log.d("MeshRating", "Successfully loaded and resolved ${reconciledAcademicItems.size} academic ranks!")

                    val myItemInReconciled = reconciledAcademicItems.find { it.isCurrentUser }
                    val finalClassRank = myItemInReconciled?.rankPlace?.takeIf { it > 0 } ?: classRank
                    val finalAvgMark = myItemInReconciled?.averageMark?.takeIf { it > 0.0 } ?: avgMark
                    val finalRankDelta = if (myItemInReconciled?.rankStatus.equals("up", ignoreCase = true)) 1 else if (myItemInReconciled?.rankStatus.equals("down", ignoreCase = true)) -1 else rankDelta

                    val rInfo = RatingInfo(
                        classRank = finalClassRank,
                        totalInClass = reconciledAcademicItems.size,
                        score = (finalAvgMark * 20).toInt(),
                        rankChange = finalRankDelta
                    )
                    _ratingInfo.value = rInfo
                    sessionManager.cachedRatingInfo = rInfo

                    if (finalAvgMark > 0.0) {
                        val updatedProf = _studentProfile.value.copy(gpa = finalAvgMark)
                        _studentProfile.value = updatedProf
                        sessionManager.cachedProfile = updatedProf
                    }

                    // Также обновляем рейтинг и средний балл в списке одноклассников
                    if (reconciledAcademicItems.isNotEmpty()) {
                        val rankByPid = reconciledAcademicItems.associateBy { it.profileId }
                        val rankByGamif = reconciledAcademicItems.associateBy { it.gamificationId }
                        val updated = _classmates.value.map { mate ->
                            val foundRank = rankByPid[mate.profileId] ?: rankByGamif[mate.gamificationId]
                            if (foundRank != null) {
                                mate.copy(
                                    rank = foundRank.rankPlace,
                                    averageMark = foundRank.averageMark
                                )
                            } else mate
                        }
                        _classmates.value = updated
                        sessionManager.cachedClassmates = updated
                    }
                }
            }
        } catch (_: Exception) {}

        // 8. Посещаемость (Mobile API: GET /api/family/mobile/v1/attendance)
        try {
            if (dynamicStudentId > 0) {
                val attResp = MeshNetworkClient.familyMobileApi.getAttendance(
                    token = bearerToken,
                    profileId = dynamicProfileId,
                    subsystem = "familymp",
                    clientType = "diary-mobile",
                    studentId = dynamicStudentId,
                    from = ru.mesh.expressive.util.DateUtils.getAcademicYearStart(),
                    to = ru.mesh.expressive.util.DateUtils.getAcademicYearEnd()
                )
                if (attResp.isSuccessful && attResp.body() != null) {
                    val attDto = attResp.body()!!
                    rawAttendanceDto = attDto
                    updateMergedAttendance(attDto = rawAttendanceDto)
                }
            }
        } catch (_: Exception) {}

        // 9. ЕМИАС (Медицинские рекомендации и справки: GET /api/ej/core/family/v1/emias_medical_recommendations)
        try {
            val emiasPersonId = if (activeGuid.isNotEmpty()) activeGuid else dynamicProfileId.toString()
            val emiasResp = MeshNetworkClient.emiasApi.getEmiasMedicalRecommendations(
                token = bearerToken,
                subsystem = "familymp",
                clientType = "diary-mobile",
                profileId = dynamicProfileId,
                personIds = emiasPersonId,
                classUnitId = if (_studentProfile.value.classUnitId > 0) _studentProfile.value.classUnitId else null,
                studentProfileId = if (dynamicProfileId > 0) dynamicProfileId else null,
                startDate = "2025-09-01",
                endDate = todayStr,
                page = 1,
                perPage = 100
            )
            if (emiasResp.isSuccessful && emiasResp.body() != null) {
                val recommendations = emiasResp.body()!!
                val sickDates = recommendations.filter { it.type == "SICK" }.mapNotNull { it.date.takeIf { d -> d.isNotBlank() } }.sorted()
                val exemptDates = recommendations.filter { it.type == "EXEMPT" }.mapNotNull { it.date.takeIf { d -> d.isNotBlank() } }.sorted()

                // Group illness dates with <= 3 day gap (handling weekends)
                val sickIntervals = mutableListOf<Pair<String, String>>()
                if (sickDates.isNotEmpty()) {
                    var start = sickDates[0]
                    var prev = sickDates[0]
                    for (i in 1 until sickDates.size) {
                        val curr = sickDates[i]
                        val diffDays = try {
                            val d1 = sdf.parse(prev)
                            val d2 = sdf.parse(curr)
                            if (d1 != null && d2 != null) (d2.time - d1.time) / (1000 * 60 * 60 * 24) else 10L
                        } catch (_: Exception) { 10L }

                        if (diffDays <= 3) {
                            prev = curr
                        } else {
                            sickIntervals.add(start to prev)
                            start = curr
                            prev = curr
                        }
                    }
                    sickIntervals.add(start to prev)
                }

                val records = sickIntervals.mapIndexed { idx, (startD, endD) ->
                    val linkedExempt = exemptDates.filter { ed -> ed >= startD }
                    val exemptEnd = linkedExempt.maxOrNull()
                    val isRecentOrActive = try {
                        val endParsed = sdf.parse(endD)
                        val nowParsed = sdf.parse(todayStr)
                        if (endParsed != null && nowParsed != null) endParsed.time >= nowParsed.time else false
                    } catch (_: Exception) { false }

                    val peExemptionText = if (exemptEnd != null) "до $exemptEnd" else "Не требуется"

                    EmiasRecord(
                        id = "emias_${startD}_$idx",
                        certificateNumber = "Справка 095/у (ЕМИАС)",
                        clinicName = "Детская городская поликлиника ДЗМ",
                        startDate = startD,
                        endDate = endD,
                        diagnosis = "Освобождение по болезни (ОРВИ)",
                        physicalCultureExemptionUntil = peExemptionText,
                        status = if (isRecentOrActive) "Действительна" else "Закрыта"
                    )
                }

                if (records.isNotEmpty()) {
                    val currentYearRecords = records.filter { it.startDate >= ru.mesh.expressive.util.DateUtils.getAcademicYearStart() }
                    updateMergedAttendance(emias = currentYearRecords)
                }
            }
        } catch (_: Exception) {}

        // 10. Проходы и турникеты (GET /api/pass/entrances/v1/visit_durations)
        // Note: Server enforces max 7 days per request
        try {
            if (activeGuid.isNotBlank()) {
                val allVisits = mutableListOf<SchoolVisitRecord>()
                val visitCal = java.util.Calendar.getInstance()

                for (chunk in 0 until 4) {
                    val toCal = visitCal.clone() as java.util.Calendar
                    toCal.add(java.util.Calendar.DAY_OF_YEAR, -chunk * 7)
                    val fromCal = toCal.clone() as java.util.Calendar
                    fromCal.add(java.util.Calendar.DAY_OF_YEAR, -6)

                    val chunkToStr = sdf.format(toCal.time)
                    val chunkFromStr = sdf.format(fromCal.time)

                    try {
                        val visitResp = MeshNetworkClient.entrancesApi.getVisitDurations(
                            token = bearerToken,
                            subsystem = "familymp",
                            clientType = "diary-mobile",
                            profileId = dynamicProfileId,
                            personId = activeGuid,
                            from = chunkFromStr,
                            to = chunkToStr
                        )
                        if (visitResp.isSuccessful && visitResp.body()?.payload != null) {
                            val payload = visitResp.body()!!.payload
                            payload.forEach { dateVisit ->
                                val dateStr = dateVisit.date
                                dateVisit.visits.forEach { v ->
                                    val inTime = v.timeIn?.takeIf { it != "-" } ?: "--:--"
                                    val isToday = (dateStr == todayStr)
                                    val isCurInSchool = isToday && (v.isIncomplete == true || v.timeOut == "-")
                                    val outTime = if (isCurInSchool) "В школе" else (v.timeOut?.takeIf { it != "-" } ?: "—")
                                    val dur = if (v.duration == "-") "" else (v.duration ?: "")

                                    val prettyDate = when (dateStr) {
                                        todayStr -> "Сегодня"
                                        yesterdayStr -> "Вчера"
                                        else -> try {
                                            val d = sdf.parse(dateStr)
                                            if (d != null) {
                                                SimpleDateFormat("d MMMM", Locale("ru")).format(d)
                                            } else dateStr
                                        } catch (_: Exception) { dateStr }
                                    }

                                    allVisits.add(
                                        SchoolVisitRecord(
                                            date = prettyDate,
                                            timeIn = inTime,
                                            timeOut = outTime,
                                            duration = dur,
                                            isCurrentlyInSchool = isCurInSchool,
                                            rawDate = dateStr
                                        )
                                    )
                                }
                            }
                        }
                    } catch (_: Exception) {}
                }

                if (allVisits.isNotEmpty()) {
                    updateMergedAttendance(visits = allVisits)
                }
            }
        } catch (_: Exception) {}

        // 11. Аватарка профиля (GET /api/avatarmanagement/v1/{userUuid})
        try {
            if (activeGuid.isNotBlank()) {
                val avatarResp = MeshNetworkClient.avatarApi.getAvatars(
                    token = bearerToken,
                    authToken = cleanToken,
                    subsystem = "familymp",
                    clientType = "diary-mobile",
                    userUuid = activeGuid
                )
                if (avatarResp.isSuccessful && avatarResp.body() != null) {
                    val avatars = avatarResp.body()!!
                    val defaultAvatar = avatars.find { it.isDefault } ?: avatars.firstOrNull()
                    if (defaultAvatar != null) {
                        val updatedProfile = _studentProfile.value.copy(
                            avatarUrl = defaultAvatar.url,
                            avatarId = defaultAvatar.id
                        )
                        _studentProfile.value = updatedProfile
                        sessionManager.cachedProfile = updatedProfile
                    }
                }
            }
        } catch (_: Exception) {}
    }

    private fun mapLessonDtoList(dtoList: List<LessonScheduleItemResponseDTO>): List<LessonScheduleItem> {
        return dtoList.mapIndexed { index, dto ->
            val teacherFormatted = dto.teacher?.fullName().orEmpty()

            val roomFormatted = when {
                !dto.roomNumber.isNullOrBlank() -> "Каб. ${dto.roomNumber}"
                !dto.roomName.isNullOrBlank() -> "Каб. ${dto.roomName}"
                else -> "Кабинет"
            }

            val hwText = dto.lessonHomeworks?.firstOrNull()?.homework
            val firstMark = dto.marks?.firstOrNull()
            val markVal = firstMark?.value?.toIntOrNull()
            val markW = firstMark?.weight ?: 1.0

            LessonScheduleItem(
                id = dto.id?.toString() ?: "lesson_$index",
                subject = dto.subjectName ?: "Урок",
                lessonNumber = index + 1,
                startTime = dto.beginTime ?: "",
                endTime = dto.endTime ?: "",
                room = roomFormatted,
                teacherName = teacherFormatted,
                teacherSpecialty = dto.teacher?.explicitSpecialty(),
                isOngoing = false,
                attendanceStatus = attendanceFromMark(firstMark?.value)
                    ?: if (dto.isMissedLesson == true) recordedAbsence(dto.nonattendanceReasonId) else AttendanceType.PRESENT,
                mark = markVal,
                markWeight = markW,
                homework = hwText
            )
        }
    }

    private fun formatApiDateToReadable(apiDate: String, todayStr: String = "", tomorrowStr: String = ""): String {
        if (apiDate.isBlank()) return ""
        if (todayStr.isNotBlank() && apiDate.startsWith(todayStr)) return "Сегодня"
        if (tomorrowStr.isNotBlank() && apiDate.startsWith(tomorrowStr)) return "Завтра"
        return try {
            val cleanDate = if (apiDate.length >= 10) apiDate.substring(0, 10) else apiDate
            val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).parse(cleanDate)
            if (parsed != null) {
                SimpleDateFormat("d MMMM", Locale("ru")).format(parsed)
            } else {
                apiDate
            }
        } catch (_: Exception) {
            apiDate
        }
    }

    private fun loadDemoData() {
        _studentProfile.value = DemoMockDataProvider.studentProfile
        val today = java.time.LocalDate.now()
        val tomorrow = today.plusDays(1)
        val lessonsToday = DemoMockDataProvider.scheduleToday.map { it.copy(date = today.toString()) }
        val lessonsTomorrow = lessonsToday.take(4).mapIndexed { index, lesson ->
            LessonScheduleItem(
                id = "tomorrow_${lesson.id}",
                subject = lesson.subject,
                date = tomorrow.toString(),
                lessonNumber = lesson.lessonNumber,
                startTime = lesson.startTime,
                endTime = lesson.endTime,
                room = lesson.room,
                teacherName = lesson.teacherName,
                teacherSpecialty = lesson.teacherSpecialty,
                isCanceled = index == 3,
                isReplacement = index == 0
            )
        }
        val previousDay = today.minusDays(1).toString()
        val previousLessons = lessonsToday.take(2).mapIndexed { index, lesson ->
            lesson.copy(
                id = "demo_previous_${lesson.id}",
                date = previousDay,
                isOngoing = false,
                isCanceled = false,
                attendanceStatus = if (index == 0) AttendanceType.ABSENT_UNEXCUSED else AttendanceType.ABSENT_ILLNESS
            )
        }
        scheduleLedger.reset(mapOf(
            previousDay to previousLessons,
            today.toString() to lessonsToday,
            tomorrow.toString() to lessonsTomorrow
        ))
        _scheduleToday.value = lessonsToday
        _scheduleTomorrow.value = lessonsTomorrow
        homework.reset(DemoMockDataProvider.homeworkList.map { item ->
            val date = tomorrow.toString()
            val display = tomorrow.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM", java.util.Locale("ru")))
            item.copy(date = date, dueDate = display, rawDueDate = date, rawTargetDate = date, targetDate = display)
        }, HomeworkCoverage(weekSchedule.value.keys, weekSchedule.value.keys))
        val markOffsets = listOf(0L, 1L, 2L, 1L, 7L, 0L, 8L, 14L)
        var demoMarkIndex = 0
        _subjectSummaries.value = DemoMockDataProvider.subjectSummaries.map { subject ->
            val marks = subject.marks.map { mark ->
                val offset = markOffsets[demoMarkIndex++ % markOffsets.size]
                mark.copy(date = today.minusDays(offset).toString())
            }
            val byId = marks.associateBy { it.id }
            subject.copy(marks = marks, periods = subject.periods.map { period ->
                period.copy(marks = period.marks.map { byId[it.id] ?: it })
            })
        }
        _gamificationProfile.value = DemoMockDataProvider.gamificationProfile
        _starLeaders.value = DemoMockDataProvider.starLeaders
        _classmates.value = DemoMockDataProvider.classmates
        _rewards.value = DemoMockDataProvider.rewards
        _works.value = DemoMockDataProvider.works
        _mealsBalance.value = DemoMockDataProvider.mealsBalance
        val demoToday = java.time.LocalDate.now().toString()
        val (demoComplexes, demoBuffet) = DemoMockDataProvider.demoCanteenMenu(demoToday)
        _canteenMenu.value = CanteenMenuState(
            dateIso = demoToday,
            complexes = demoComplexes,
            buffetItems = demoBuffet,
            isLoading = false,
            errorMessage = null,
            isRegionUnsupported = false
        )
        _ratingInfo.value = DemoMockDataProvider.ratingInfo
        _attendance.value = DemoMockDataProvider.attendance
    }

    suspend fun loadCanteenMenu(dateIso: String, forceRefresh: Boolean = false) = withContext(Dispatchers.IO) {
        val cleanDate = dateIso.trim().ifBlank { java.time.LocalDate.now().toString() }
        val token = sessionManager.authToken
        if (token.isNullOrBlank()) {
            val (demoComplexes, demoBuffet) = DemoMockDataProvider.demoCanteenMenu(cleanDate)
            _canteenMenu.value = CanteenMenuState(
                dateIso = cleanDate,
                complexes = demoComplexes,
                buffetItems = demoBuffet,
                isLoading = false,
                errorMessage = null,
                isRegionUnsupported = false
            )
            return@withContext
        }

        if (!RegionRegistry.currentRegion.supportsMoscowExclusiveFeatures) {
            _canteenMenu.value = CanteenMenuState(
                dateIso = cleanDate,
                complexes = emptyList(),
                buffetItems = emptyList(),
                isLoading = false,
                errorMessage = null,
                isRegionUnsupported = true
            )
            return@withContext
        }

        if (!forceRefresh) {
            canteenMenuCache[cleanDate]?.let { (cachedComplexes, cachedBuffet) ->
                _canteenMenu.value = CanteenMenuState(
                    dateIso = cleanDate,
                    complexes = cachedComplexes,
                    buffetItems = cachedBuffet,
                    isLoading = false,
                    errorMessage = null,
                    isRegionUnsupported = false
                )
                return@withContext
            }
        }

        val personGuid = _studentProfile.value.contingentGuid
            .ifBlank { sessionManager.cachedProfile?.contingentGuid.orEmpty() }
        if (personGuid.isBlank()) {
            _canteenMenu.value = CanteenMenuState(
                dateIso = cleanDate,
                isLoading = false,
                errorMessage = "Не найден идентификатор ученика для загрузки меню"
            )
            return@withContext
        }

        _canteenMenu.value = _canteenMenu.value.copy(
            dateIso = cleanDate,
            isLoading = true,
            errorMessage = null,
            isRegionUnsupported = false
        )

        val bearerToken = if (token.startsWith("Bearer ", ignoreCase = true)) token else "Bearer $token"
        val rawToken = token.removePrefix("Bearer ").removePrefix("bearer ").trim()
        val pid = sessionManager.profileId?.toLongOrNull() ?: 0L
        val sid = sessionManager.studentId
        val rowLimit = if (pid > 0L || sid > 0L) {
            MeshNetworkClient.computeRowLimit(pid, sid)
        } else {
            "27"
        }

        try {
            val complexesResp = MeshNetworkClient.canteenMenuApi.getMenuComplexes(
                token = bearerToken,
                authToken = rawToken,
                subsystem = "familymp",
                clientType = "diary-mobile",
                acceptLanguage = "ru",
                rowLimit = rowLimit,
                onDate = cleanDate,
                personId = personGuid
            )

            val complexes = if (complexesResp.isSuccessful && complexesResp.body() != null) {
                CanteenMenuMapper.mapComplexes(complexesResp.body()!!.items)
            } else {
                ru.mesh.expressive.util.RegionDiagnosticsLog.log(
                    "MEALS_MENU",
                    "getMenuComplexes($cleanDate) failed: HTTP ${complexesResp.code()}"
                )
                emptyList()
            }

            // Буфет — опциональный эндпоинт: если школа не отдаёт, не ломаем комплексы
            val buffetItems = try {
                val buffetResp = MeshNetworkClient.canteenMenuApi.getMenuBuffet(
                    token = bearerToken,
                    authToken = rawToken,
                    subsystem = "familymp",
                    clientType = "diary-mobile",
                    acceptLanguage = "ru",
                    rowLimit = rowLimit,
                    onDate = cleanDate,
                    personId = personGuid
                )
                if (buffetResp.isSuccessful && buffetResp.body() != null) {
                    CanteenMenuMapper.parseBuffetJson(buffetResp.body()!!)
                } else {
                    emptyList()
                }
            } catch (_: Exception) {
                emptyList()
            }

            if (complexesResp.isSuccessful) {
                canteenMenuCache[cleanDate] = complexes to buffetItems
                _canteenMenu.value = CanteenMenuState(
                    dateIso = cleanDate,
                    complexes = complexes,
                    buffetItems = buffetItems,
                    isLoading = false,
                    errorMessage = null,
                    isRegionUnsupported = false
                )
            } else {
                val errMsg = when (complexesResp.code()) {
                    401, 403 -> "Нет доступа к меню столовой (HTTP ${complexesResp.code()})"
                    404 -> null
                    else -> "Не удалось загрузить меню (HTTP ${complexesResp.code()})"
                }
                _canteenMenu.value = CanteenMenuState(
                    dateIso = cleanDate,
                    complexes = complexes,
                    buffetItems = buffetItems,
                    isLoading = false,
                    errorMessage = errMsg,
                    isRegionUnsupported = false
                )
            }
        } catch (e: Exception) {
            ru.mesh.expressive.util.RegionDiagnosticsLog.log(
                "MEALS_MENU",
                "loadCanteenMenu($cleanDate) exception: ${e.message}"
            )
            _canteenMenu.value = CanteenMenuState(
                dateIso = cleanDate,
                complexes = emptyList(),
                buffetItems = emptyList(),
                isLoading = false,
                errorMessage = "Ошибка сети при загрузке меню"
            )
        }
    }

    suspend fun claimDailyGift(): String = withContext(Dispatchers.IO) {
        val token = sessionManager.authToken
        if (token.isNullOrBlank()) {
            val current = _gamificationProfile.value
            _gamificationProfile.value = current.copy(
                coinsCount = current.coinsCount + 150,
                dailyGiftAvailable = false
            )
            return@withContext "Демо-режим: 150 звезд успешно начислены!"
        }

        val cleanToken = if (token.startsWith("Bearer ")) token else "Bearer $token"
        val profileId = sessionManager.profileId.toLongOrNull() ?: 0L

        try {
            val resp = MeshNetworkClient.gamificationApi.claimSystemGift(
                cleanToken, profileId, "familymp", "diary-mobile"
            )
            if (resp.isSuccessful) {
                val current = _gamificationProfile.value
                _gamificationProfile.value = current.copy(
                    coinsCount = current.coinsCount + 150,
                    dailyGiftAvailable = false
                )
                return@withContext "150 звезд успешно зачислены на ваш баланс!"
            } else {
                _gamificationProfile.value = _gamificationProfile.value.copy(
                    dailyGiftAvailable = false
                )
                return@withContext "Ежедневный подарок уже был получен ранее."
            }
        } catch (_: Exception) {
            _gamificationProfile.value = _gamificationProfile.value.copy(
                dailyGiftAvailable = false
            )
            return@withContext "Ежедневный подарок уже был получен ранее."
        }
    }

    private suspend fun fetchGamificationWorksList(
        bearerToken: String,
        profileId: Long,
        gamifProfileId: String
    ) = coroutineScope {
        if (profileId <= 0L || gamifProfileId.isBlank() || gamifProfileId == "0") {
            return@coroutineScope
        }
        val parallelIds = _studentProfile.value.classLevelId.takeIf { it > 0 }?.let { listOf(it) }
        val accessibleDeferred = async(Dispatchers.IO) {
            runCatching {
                MeshNetworkClient.gamificationApi.searchWorks(
                    token = bearerToken,
                    profileId = profileId,
                    gamificationProfileId = gamifProfileId,
                    request = WorksSearchRequest(
                        pagination = PaginationDTO(pageNumber = 1, pageSize = 20),
                        filters = WorksFiltersDTO(
                            states = listOf("ACCESSIBLE"),
                            workTypeIds = listOf(0),
                            parallelIds = parallelIds
                        )
                    )
                )
            }.getOrNull()
        }
        val wonDeferred = async(Dispatchers.IO) {
            runCatching {
                MeshNetworkClient.gamificationApi.searchWorks(
                    token = bearerToken,
                    profileId = profileId,
                    gamificationProfileId = gamifProfileId,
                    request = WorksSearchRequest(
                        pagination = PaginationDTO(pageNumber = 1, pageSize = 20),
                        filters = WorksFiltersDTO(
                            states = listOf("WON"),
                            workTypeIds = listOf(0),
                            parallelIds = parallelIds
                        )
                    )
                )
            }.getOrNull()
        }
        val accResp = accessibleDeferred.await()
        val wonResp = wonDeferred.await()
        val accItems = if (accResp?.isSuccessful == true) accResp.body()?.items.orEmpty() else null
        val wonItems = if (wonResp?.isSuccessful == true) wonResp.body()?.items.orEmpty() else emptyList()
        if (accItems != null) {
            val combined = (accItems + wonItems).distinctBy { it.id }
            _works.value = combined
            sessionManager.cachedWorks = combined
        }
    }

    suspend fun refreshGamificationWorks() = withContext(Dispatchers.IO) {
        val token = sessionManager.authToken ?: return@withContext
        val bearerToken = if (token.startsWith("Bearer ")) token else "Bearer $token"
        val profileId = sessionManager.profileId.toLongOrNull() ?: 0L
        val actualGamifId = (_gamificationProfile.value.id ?: profileId).toString()
        if (profileId <= 0L || actualGamifId.isBlank() || actualGamifId == "0") return@withContext
        try {
            fetchGamificationWorksList(bearerToken, profileId, actualGamifId)
        } catch (_: Exception) {}
    }

    suspend fun launchGamificationWork(work: WorkItem): Result<String> = withContext(Dispatchers.IO) {
        val materialId = work.materialId
            ?: return@withContext Result.failure(IllegalStateException("У задания отсутствует materialId"))
        val token = sessionManager.authToken
            ?: return@withContext Result.failure(IllegalStateException("Требуется авторизация"))
        val bearerToken = if (token.startsWith("Bearer ")) token else "Bearer $token"

        try {
            val region = RegionRegistry.currentRegion
            val baseSchoolUrl = region.apiSchoolUrl.trimEnd('/')
            val launchUrl = "$baseSchoolUrl/${region.ejApiPrefix}/partners/v1/homeworks/launch"
            val profileId = sessionManager.profileId.ifBlank { _studentProfile.value.id }
            val resp = MeshNetworkClient.partnerLaunchApi.launchPartnerHomework(
                url = launchUrl,
                token = bearerToken,
                profileId = profileId,
                subsystem = region.mesSubsystem,
                clientType = "diary-mobile",
                materialId = materialId,
                workId = work.id
            )
            val code = resp.code()
            if (code in 300..399) {
                val resolvedLocation = resolveLaunchUrlCandidate(resp.headers()["Location"], baseSchoolUrl)
                if (!resolvedLocation.isNullOrBlank()) {
                    return@withContext Result.success(resolvedLocation)
                }
            }
            if (resp.isSuccessful || code in 300..399) {
                val rawBody = (resp.body() ?: resp.errorBody())?.string()?.trim().orEmpty()
                val jsonUrl = if (rawBody.startsWith("{")) {
                    runCatching {
                        val json = org.json.JSONObject(rawBody)
                        json.optString("url").ifBlank { json.optString("link") }
                    }.getOrNull()
                } else null
                val resolvedBodyUrl = resolveLaunchUrlCandidate(jsonUrl ?: rawBody, baseSchoolUrl)
                if (!resolvedBodyUrl.isNullOrBlank()) {
                    return@withContext Result.success(resolvedBodyUrl)
                }
            }
            Result.failure(IllegalStateException("Не удалось получить ссылку на задание (HTTP $code)"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun claimWorkPoints(work: WorkItem): Result<Int> = withContext(Dispatchers.IO) {
        val token = sessionManager.authToken
        val bearerToken = if (token != null) {
            if (token.startsWith("Bearer ")) token else "Bearer $token"
        } else null

        val profileId = sessionManager.profileId.toLongOrNull() ?: 0L
        val gamifId = _gamificationProfile.value.id?.toString() ?: profileId.toString()

        if (bearerToken != null) {
            try {
                val resp = MeshNetworkClient.gamificationApi.updateWorkPoints(
                    bearerToken,
                    profileId,
                    "familymp",
                    "diary-mobile",
                    gamifId,
                    work.id
                )
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Не удалось начислить звезды (HTTP ${resp.code()})")
                    )
                }
            } catch (e: Exception) {
                return@withContext Result.failure(e)
            }
        }

        val updatedWorks = _works.value.map {
            if (it.id == work.id) it.copy(state = "WON", isPointsAvailable = false, isCompletedLegacy = true) else it
        }
        _works.value = updatedWorks
        sessionManager.cachedWorks = updatedWorks

        val updatedProfile = _gamificationProfile.value.copy(
            coinsCount = _gamificationProfile.value.coinsCount + work.rewardStars
        )
        _gamificationProfile.value = updatedProfile
        sessionManager.cachedGamificationProfile = updatedProfile

        if (bearerToken != null) {
            try {
                val personGuid = _studentProfile.value.contingentGuid
                    .ifBlank { sessionManager.cachedProfile?.contingentGuid.orEmpty() }
                if (personGuid.isNotBlank()) {
                    val profResp = MeshNetworkClient.gamificationApi.getGamificationProfile(
                        bearerToken, profileId, "familymp", "diary-mobile", personGuid
                    )
                    if (profResp.isSuccessful && profResp.body() != null) {
                        val g = profResp.body()!!
                        realCoinsCount = g.coinsCount
                        val synced = g.copy(
                            infiniteStarsOverride = sessionManager.infiniteStarsOverride,
                            coinsCount = g.coinsCount,
                            dailyGiftAvailable = false
                        )
                        _gamificationProfile.value = synced
                        sessionManager.cachedGamificationProfile = synced
                    }
                }
                fetchGamificationWorksList(bearerToken, profileId, gamifId)
            } catch (_: Exception) {}
        }

        Result.success(work.rewardStars)
    }

    suspend fun autoCompleteAllQuests(): AutoCompleteResult = withContext(Dispatchers.IO) {
        val token = sessionManager.authToken
        val bearerToken = if (token != null) {
            if (token.startsWith("Bearer ")) token else "Bearer $token"
        } else null

        val profileId = sessionManager.profileId.toLongOrNull() ?: 0L
        val gamifId = _gamificationProfile.value.id?.toString() ?: profileId.toString()

        var completed = 0
        var starsEarned = 0
        val claimedIds = mutableSetOf<String>()

        val currentWorks = _works.value
        val readyToClaim = currentWorks.filter { it.status == WorkExecutionStatus.PENDING }

        for (work in readyToClaim) {
            if (bearerToken != null) {
                try {
                    val resp = MeshNetworkClient.gamificationApi.updateWorkPoints(
                        bearerToken,
                        profileId,
                        "familymp",
                        "diary-mobile",
                        gamifId,
                        work.id
                    )
                    if (resp.isSuccessful) {
                        completed++
                        starsEarned += work.rewardStars
                        claimedIds.add(work.id)
                    }
                } catch (_: Exception) {}
            } else {
                completed++
                starsEarned += work.rewardStars
                claimedIds.add(work.id)
            }
        }

        if (completed > 0) {
            val updatedWorks = currentWorks.map {
                if (it.id in claimedIds) it.copy(state = "WON", isPointsAvailable = false, isCompletedLegacy = true) else it
            }
            _works.value = updatedWorks
            sessionManager.cachedWorks = updatedWorks
            val currentCoins = _gamificationProfile.value.coinsCount
            val updatedProfile = _gamificationProfile.value.copy(
                coinsCount = currentCoins + starsEarned
            )
            _gamificationProfile.value = updatedProfile
            sessionManager.cachedGamificationProfile = updatedProfile
        }

        AutoCompleteResult(
            completedCount = completed,
            totalStarsEarned = starsEarned,
            message = if (completed > 0)
                "Успешно отправлено $completed заданий! Зачислено +$starsEarned звезд."
            else
                "Нет готовых к сдаче заданий. Сначала выполните доступные задания."
        )
    }

    internal suspend fun toggleHomework(item: HomeworkItem) = withContext(Dispatchers.Main.immediate) {
        val owner = sessionManager.vipHistoryScope ?: return@withContext
        val token = sessionManager.authToken
        val profileId = sessionManager.profileId.toLongOrNull()?.takeIf { it > 0 }
        val epgu = RegionRegistry.currentRegion.isGosuslugiProvider
        val sid = sessionManager.epguStudentId
        val entry = item.homeworkEntryStudentId?.takeIf { it > 0 }
        if (!sessionManager.isLoggedIn || (!epgu && entry == null)) {
            homework.toggleLocal(item)
            return@withContext
        }
        val write = homework.begin(item) ?: return@withContext
        var confirmed = false
        try {
            val response = if (epgu) {
                val date = ru.mesh.expressive.util.homeworkDeadline(item) ?: return@withContext
                if (sid.isNullOrBlank()) return@withContext
                executeGosuslugiWithRefresh {
                    gosuslugiApi.completeHomework(EpguHomeworkCompleteRequest(
                        studentId = sid,
                        homeworks = listOf(EpguHomeworkCompleteItem(
                            homeworkId = item.id, intervalId = GosuslugiIntervalHelper.intervalIdForDate(date),
                            completed = write.desired,
                            completeDatetime = if (write.desired) java.time.OffsetDateTime.now().toString() else null
                        ))
                    ))
                }
            } else {
                if (profileId == null || entry == null || token.isNullOrBlank()) return@withContext
                val bearer = if (token.startsWith("Bearer ", true)) token else "Bearer $token"
                val api = MeshNetworkClient.familyMobileApi
                if (write.desired) api.markHomeworkDone(bearer, profileId, "familymp", "diary-mobile", entry)
                else api.markHomeworkUndone(bearer, profileId, "familymp", "diary-mobile", entry)
            }
            confirmed = completionAcknowledged(response.code())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep the original value and an explicit retry, including after process death.
        } finally {
            if (owner == sessionManager.vipHistoryScope) {
                val sameSession = if (epgu) sid == sessionManager.epguStudentId
                    else token == sessionManager.authToken && profileId == sessionManager.profileId.toLongOrNull()
                homework.finish(write, confirmed && sameSession)
            }
        }
    }

    fun setInfiniteStars(enabled: Boolean) {
        sessionManager.infiniteStarsOverride = enabled
        val current = _gamificationProfile.value
        val restoredCoins = if (current.coinsCount == 999999999) {
            realCoinsCount ?: 0
        } else {
            realCoinsCount = current.coinsCount
            current.coinsCount
        }
        val updated = current.copy(
            coinsCount = restoredCoins,
            infiniteStarsOverride = enabled
        )
        _gamificationProfile.value = updated
        sessionManager.cachedGamificationProfile = updated
    }

    fun unlockReward(id: String) {
        val reward = _rewards.value.find { it.id == id } ?: return
        val profile = _gamificationProfile.value
        if (profile.coinsCount >= reward.costStars || profile.infiniteStarsOverride) {
            val newSpent = profile.coinsSpent + reward.costStars
            if (!profile.infiniteStarsOverride) {
                _gamificationProfile.value = profile.copy(
                    coinsCount = profile.coinsCount - reward.costStars,
                    coinsSpent = newSpent
                )
            }
            _rewards.value = _rewards.value.map {
                if (it.id == id) it.copy(isUnlocked = true) else it
            }
        }
    }

    suspend fun sendGift(
        rewardId: String,
        costStars: Int,
        gamificationId: String,
        comment: String,
        isAnonymous: Boolean
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val rawToken = sessionManager.authToken
        if (rawToken.isNullOrBlank()) {
            return@withContext Pair(false, "Необходимо войти в аккаунт через mos.ru")
        }
        val cleanToken = if (rawToken.startsWith("Bearer ", ignoreCase = true)) {
            rawToken.substring(7).trim()
        } else {
            rawToken.trim()
        }
        val bearerToken = "Bearer $cleanToken"
        val profileId = sessionManager.profileId.toLongOrNull() ?: 0L
        val senderGamifId = _gamificationProfile.value.id?.toString() ?: profileId.toString()

        val currentStars = _gamificationProfile.value.coinsCount
        if (currentStars < costStars) {
            val msg = if (_gamificationProfile.value.infiniteStarsOverride) {
                "В режиме бесконечных звезд отправка подарка на сервер недоступна без реальных звезд"
            } else {
                "Недостаточно звезд на балансе"
            }
            return@withContext Pair(false, msg)
        }

        if (rawToken.isNullOrBlank()) {
            if (!_gamificationProfile.value.infiniteStarsOverride) {
                val newBalance = (_gamificationProfile.value.coinsCount - costStars).coerceAtLeast(0)
                val newSpent = _gamificationProfile.value.coinsSpent + costStars
                _gamificationProfile.value = _gamificationProfile.value.copy(
                    coinsCount = newBalance,
                    coinsSpent = newSpent
                )
            }
            val targetReward = _rewards.value.find { it.id == rewardId }
            val nowIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).format(java.util.Date())
            val localItem = ProfileRewardItem(
                id = System.currentTimeMillis(),
                name = targetReward?.title ?: "Подарок",
                comment = comment.ifBlank { null },
                sendingMode = if (isAnonymous) "PRIVATE" else "PUBLIC",
                imageUrl = targetReward?.iconName,
                animationUrl = targetReward?.animationUrl,
                purchasedAt = nowIso,
                from = PersonSearchItem(id = 1L, firstName = _studentProfile.value.firstName.ifBlank { "Я" }),
                to = PersonSearchItem(id = 2L, firstName = if (gamificationId == "SELF") "Себе" else gamificationId)
            )
            _profileRewards.value = listOf(localItem) + _profileRewards.value
            sessionManager.cachedProfileRewards = _profileRewards.value
            return@withContext Pair(true, "Подарок успешно подарен!")
        }

        try {
            val recipientId: Long
            val recipientName: String

            val isSelf = gamificationId.trim().uppercase() in listOf("SELF", "MY_SELF") ||
                         (_gamificationProfile.value.gamificationId != null && gamificationId.trim().equals(_gamificationProfile.value.gamificationId, ignoreCase = true))

            if (isSelf) {
                recipientId = _gamificationProfile.value.id ?: profileId
                recipientName = _studentProfile.value.firstName.ifBlank { "себя" }
            } else {
                val personResp = MeshNetworkClient.gamificationApi.getPersonByGamificationId(
                    bearerToken, profileId, "familymp", "diary-mobile", gamificationId.trim().uppercase()
                )
                if (!personResp.isSuccessful || personResp.body() == null) {
                    return@withContext Pair(false, "Ученик с ID $gamificationId не найден")
                }

                val recipient = personResp.body()!!
                if (!recipient.isReceiveRewardsAllowed) {
                    return@withContext Pair(false, "Пользователь ограничил получение подарков в настройках")
                }
                recipientId = recipient.id
                recipientName = "${recipient.firstName} ${recipient.lastName}"
            }

            val sendResp = MeshNetworkClient.gamificationApi.sendRewardGift(
                bearerToken, profileId, "familymp", "diary-mobile",
                senderGamifId,
                rewardId,
                SendRewardGiftRequest(
                    comment = comment,
                    recipientProfileIds = listOf(recipientId),
                    sendingMode = if (isAnonymous) "PRIVATE" else "PUBLIC"
                )
            )

            if (sendResp.isSuccessful) {
                val newBalance = (_gamificationProfile.value.coinsCount - costStars).coerceAtLeast(0)
                val newSpent = _gamificationProfile.value.coinsSpent + costStars
                realCoinsCount = newBalance
                val updated = _gamificationProfile.value.copy(
                    coinsCount = newBalance,
                    coinsSpent = newSpent
                )
                _gamificationProfile.value = updated
                sessionManager.cachedGamificationProfile = updated

                val targetReward = _rewards.value.find { it.id == rewardId }
                val nowIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).format(java.util.Date())
                val localItem = ProfileRewardItem(
                    id = System.currentTimeMillis(),
                    name = targetReward?.title ?: "Подарок",
                    comment = comment.ifBlank { null },
                    sendingMode = if (isAnonymous) "PRIVATE" else "PUBLIC",
                    imageUrl = targetReward?.iconName,
                    animationUrl = targetReward?.animationUrl,
                    purchasedAt = nowIso,
                    from = PersonSearchItem(id = _gamificationProfile.value.id ?: profileId, firstName = _studentProfile.value.firstName, lastName = _studentProfile.value.lastName),
                    to = PersonSearchItem(id = recipientId, firstName = recipientName)
                )
                _profileRewards.value = listOf(localItem) + _profileRewards.value
                sessionManager.cachedProfileRewards = _profileRewards.value

                kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val refreshed = MeshNetworkClient.gamificationApi.getProfileRewards(
                            token = bearerToken,
                            profileId = profileId,
                            subsystem = "familymp",
                            clientType = "diary-mobile",
                            profileIdPath = senderGamifId,
                            request = ProfileRewardsRequestBody()
                        )
                        if (refreshed.isSuccessful && refreshed.body() != null) {
                            val items = refreshed.body()!!.items
                            if (items.isNotEmpty()) {
                                _profileRewards.value = items
                                sessionManager.cachedProfileRewards = items
                            }
                        }
                    } catch (_: Exception) {}
                }

                return@withContext Pair(true, "Подарок успешно отправлен для $recipientName!")
            } else {
                return@withContext Pair(false, "Ошибка сервера при отправке подарка (${sendResp.code()})")
            }
        } catch (e: Exception) {
            return@withContext Pair(false, "Ошибка: ${e.localizedMessage ?: "не удалось отправить"}")
        }
    }

    suspend fun uploadAvatar(fileBytes: ByteArray, fileName: String): Boolean = withContext(Dispatchers.IO) {
        val activeGuid = _studentProfile.value.contingentGuid
        val token = sessionManager.authToken
        if (token.isNullOrBlank() || activeGuid.isBlank()) {
            // Демо режим: создаем локальный data URL или псевдо-ссылку
            val updated = _studentProfile.value.copy(
                avatarUrl = "https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=400",
                avatarId = 777L
            )
            _studentProfile.value = updated
            sessionManager.cachedProfile = updated
            return@withContext true
        }

        val bearerToken = if (token.startsWith("Bearer ", ignoreCase = true)) token else "Bearer $token"
        val cleanToken = token.removePrefix("Bearer ").removePrefix("bearer ").trim()

        try {
            val reqBody = fileBytes.toRequestBody("image/*".toMediaTypeOrNull())
            val part = MultipartBody.Part.createFormData("file", fileName, reqBody)
            val isDefaultBody = "true".toRequestBody("text/plain".toMediaTypeOrNull())

            val resp = MeshNetworkClient.avatarApi.uploadAvatar(
                token = bearerToken,
                authToken = cleanToken,
                subsystem = "familymp",
                clientType = "diary-mobile",
                userUuid = activeGuid,
                file = part,
                isDefault = isDefaultBody
            )
            if (resp.isSuccessful && resp.body() != null) {
                val newAvatar = resp.body()!!
                val updated = _studentProfile.value.copy(
                    avatarUrl = newAvatar.url,
                    avatarId = newAvatar.id
                )
                _studentProfile.value = updated
                sessionManager.cachedProfile = updated
                true
            } else {
                false
            }
        } catch (e: Exception) {
            false
        }
    }

    suspend fun deleteAvatar(): Boolean = withContext(Dispatchers.IO) {
        val activeGuid = _studentProfile.value.contingentGuid
        val currentAvatarId = _studentProfile.value.avatarId
        val token = sessionManager.authToken

        if (token.isNullOrBlank() || activeGuid.isBlank() || currentAvatarId == 0L) {
            // Демо режим
            val updated = _studentProfile.value.copy(
                avatarUrl = null,
                avatarId = 0L
            )
            _studentProfile.value = updated
            sessionManager.cachedProfile = updated
            return@withContext true
        }

        val bearerToken = if (token.startsWith("Bearer ", ignoreCase = true)) token else "Bearer $token"
        val cleanToken = token.removePrefix("Bearer ").removePrefix("bearer ").trim()

        try {
            val resp = MeshNetworkClient.avatarApi.deleteAvatar(
                token = bearerToken,
                authToken = cleanToken,
                subsystem = "familymp",
                clientType = "diary-mobile",
                userUuid = activeGuid,
                avatarId = currentAvatarId
            )
            if (resp.isSuccessful) {
                val updated = _studentProfile.value.copy(
                    avatarUrl = null,
                    avatarId = 0L
                )
                _studentProfile.value = updated
                sessionManager.cachedProfile = updated
                true
            } else {
                false
            }
        } catch (e: Exception) {
            false
        }
    }

    suspend fun fetchFeedRewards(
        targetProfileId: Long? = null,
        from: String? = null,
        to: String? = null
    ): List<ProfileRewardItem> = withContext(Dispatchers.IO) {
        val rawToken = sessionManager.authToken
        val bearerToken = if (!rawToken.isNullOrBlank() && !rawToken.startsWith("Bearer ")) "Bearer $rawToken" else rawToken.orEmpty()
        val profileIdLong = sessionManager.profileId.toLongOrNull() ?: 0L
        val gamifId = _gamificationProfile.value.id ?: profileIdLong
        val actualProfileId = (targetProfileId ?: gamifId).toString()

        if (bearerToken.isBlank()) return@withContext emptyList()

        try {
            val resp = MeshNetworkClient.gamificationApi.getProfileRewards(
                token = bearerToken,
                profileId = profileIdLong,
                subsystem = "familymp",
                clientType = "diary-mobile",
                profileIdPath = actualProfileId,
                from = from,
                to = to,
                request = ProfileRewardsRequestBody(
                    pagination = RewardsPaginationDTO(pageNumber = 1, pageSize = 50),
                    sorting = ProfileRewardsSortingDTO(orderBy = "purchasedAt", direction = "DESC")
                )
            )
            if (resp.isSuccessful && resp.body() != null) {
                return@withContext resp.body()!!.items
            }
        } catch (_: Exception) {}
        emptyList()
    }

    suspend fun fetchMyPersonalRewards(): List<ProfileRewardItem> = withContext(Dispatchers.IO) {
        val received = fetchFeedRewards(from = "ALL", to = "ME")
        val sent = fetchFeedRewards(from = "ME", to = "OTHERS")
        val combined = (received + sent).distinctBy { it.profileRewardId.takeIf { id -> id > 0 } ?: it.id }
            .sortedByDescending { it.purchasedAt.orEmpty() }
        combined
    }

    suspend fun fetchSubjectClassRank(
        subjectId: Long? = null,
        subjectName: String? = null,
        targetDate: String? = null
    ): List<AcademicClassRankItem> = withContext(Dispatchers.IO) {
        if (!RegionRegistry.currentRegion.supportsMoscowExclusiveFeatures) {
            return@withContext emptyList()
        }
        val token = sessionManager.authToken ?: return@withContext emptyList()
        val bearerToken = if (token.startsWith("Bearer ")) token else "Bearer $token"
        val effectiveGuid = (sessionManager.cachedProfile?.contingentGuid
            ?: _studentProfile.value.contingentGuid).trim()
        if (effectiveGuid.isBlank()) {
            return@withContext emptyList()
        }
        val effectiveClassUnitId = if (_studentProfile.value.classUnitId > 0) _studentProfile.value.classUnitId else sessionManager.classUnitId
        val requestDate = targetDate?.takeIf { it.isNotBlank() }
            ?: SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        val dynamicProfileId = sessionManager.profileId.toLongOrNull() ?: 0L

        try {
            val ratingResp = MeshNetworkClient.ratingApi.getClassRank(
                token = bearerToken,
                subsystem = "familymp",
                clientType = "diary-mobile",
                personId = effectiveGuid,
                classUnitId = effectiveClassUnitId,
                date = requestDate,
                subjectId = subjectId
            )
            if (ratingResp.isSuccessful && ratingResp.body() != null) {
                val rankList = ratingResp.body()!!
                val classmatesMap = _classmates.value.associateBy { it.profileId }
                val classmatesGamifMap = _classmates.value.associateBy { it.gamificationId }
                val cachedRanksMap = _academicClassRanks.value.associateBy { it.personId }

                val items = coroutineScope {
                    rankList.map { item ->
                        async(Dispatchers.IO) {
                            val isMe = item.personId.equals(effectiveGuid, ignoreCase = true)
                            val place = item.rank?.rankPlace ?: 0
                            val guid = item.personId.orEmpty()

                            val existing = cachedRanksMap[guid]
                            var name = existing?.displayName ?: ""
                            var gamifId = existing?.gamificationId ?: ""
                            var pid = existing?.profileId ?: 0L

                            if (isMe) {
                                name = "${_studentProfile.value.lastName} ${_studentProfile.value.firstName} (Вы)"
                                gamifId = _gamificationProfile.value.gamificationId.orEmpty()
                                pid = dynamicProfileId
                            } else if (name.isBlank() && guid.isNotBlank()) {
                                try {
                                    val profResp = MeshNetworkClient.gamificationApi.getGamificationProfile(
                                        token = bearerToken,
                                        profileId = dynamicProfileId,
                                        subsystem = "familymp",
                                        clientType = "diary-mobile",
                                        personId = guid
                                    )
                                    if (profResp.isSuccessful && profResp.body() != null) {
                                        val p = profResp.body()!!
                                        val fn = p.firstName.orEmpty()
                                        val ln = p.lastName.orEmpty()
                                        gamifId = p.gamificationId.orEmpty()
                                        pid = p.id ?: 0L

                                        val cm = classmatesMap[pid] ?: classmatesGamifMap[gamifId]
                                        val fullLn = cm?.lastName?.ifBlank { ln } ?: ln
                                        name = if (fn.isNotBlank()) "$fn $fullLn".trim() else ""
                                    }
                                } catch (_: Exception) {}
                            }

                            AcademicClassRankItem(
                                rankPlace = place,
                                averageMark = item.rank?.averageMarkFive ?: 0.0,
                                rankStatus = item.rank?.rankStatus ?: "stable",
                                rankPlace30 = item.rank?.rankPlace30 ?: 0,
                                averageMark30 = item.rank?.averageMarkFive30 ?: 0.0,
                                rankStatus30 = item.rank?.rankStatus30 ?: "stable",
                                isCurrentUser = isMe,
                                personId = guid,
                                imageId = item.imageId,
                                displayName = name,
                                gamificationId = gamifId,
                                profileId = pid
                            )
                        }
                    }.awaitAll()
                }.mapIndexed { idx, it ->
                    if (it.displayName.isBlank()) {
                        it.copy(displayName = "Ученик ${idx + 1}")
                    } else it
                }

                val reconciledItems = sortServerRankItems(items, effectiveGuid)
                if (subjectId != null) {
                    _cachedSubjectRanksMap[subjectId] = reconciledItems
                }
                return@withContext reconciledItems
            }
        } catch (_: Exception) {}

        val cached = if (subjectId != null) _cachedSubjectRanksMap[subjectId] else null
        if (!cached.isNullOrEmpty()) {
            return@withContext sortServerRankItems(cached, effectiveGuid)
        }
        emptyList()
    }

    suspend fun fetchMarkDetails(markId: Long): DetailedMarkResponseDTO? = withContext(Dispatchers.IO) {
        if (RegionRegistry.currentRegion.isGosuslugiProvider) {
            val idStr = markId.toString()
            val found = _subjectSummaries.value.flatMap { it.marks }.firstOrNull { it.id == idStr }
            return@withContext found?.let { m ->
                DetailedMarkResponseDTO(
                    id = markId,
                    value = m.rawValue,
                    weight = m.weight,
                    controlFormName = m.controlFormName,
                    comment = m.comment,
                    createdAt = m.createdAt
                )
            }
        }
        val token = sessionManager.authToken
        if (!token.isNullOrBlank()) {
            val bearerToken = if (token.startsWith("Bearer ")) token else "Bearer $token"
            val dynamicProfileId = sessionManager.profileId.toLongOrNull() ?: 0L
            val effectiveGuid = sessionManager.cachedProfile?.contingentGuid
                ?: _studentProfile.value.contingentGuid
            if (effectiveGuid.isBlank()) return@withContext null
            return@withContext try {
                val resp = MeshNetworkClient.familyMobileApi.getMarkDetails(
                    token = bearerToken,
                    profileId = dynamicProfileId,
                    subsystem = "familymp",
                    clientType = "diary-mobile",
                    markId = markId,
                    personId = effectiveGuid
                )
                if (resp.isSuccessful) resp.body() else null
            } catch (_: Exception) {
                null
            }
        }
        // Fallback for demo mode and mock data with correction history
        DetailedMarkResponseDTO(
            id = markId,
            value = "5",
            weight = 1.5,
            controlFormName = "Контрольная работа",
            comment = "Работа пересдана, точка исправлена на отлично",
            createdAt = "2026-11-02T10:15:00Z",
            history = listOf(
                MarkHistoryItemDTO(
                    date = "2026-10-25T08:30:00Z",
                    before = SimpleMarkDTO(id = markId, value = ".", isPoint = true, weight = 1.5, createdAt = "2026-10-25T08:30:00Z"),
                    after = SimpleMarkDTO(id = markId, value = "5", isPoint = false, weight = 1.5, createdAt = "2026-11-02T10:15:00Z")
                )
            )
        )
    }

    suspend fun fetchLessonClassRank(lesson: LessonScheduleItem): List<AcademicClassRankItem> = withContext(Dispatchers.IO) {
        if (!RegionRegistry.currentRegion.supportsMoscowExclusiveFeatures) {
            return@withContext emptyList()
        }
        val token = sessionManager.authToken ?: return@withContext emptyList()
        val bearerToken = if (token.startsWith("Bearer ")) token else "Bearer $token"
        val effectiveGuid = (sessionManager.cachedProfile?.contingentGuid
            ?: _studentProfile.value.contingentGuid).trim()
        if (effectiveGuid.isBlank()) {
            return@withContext emptyList()
        }
        val effectiveClassUnitId = if (_studentProfile.value.classUnitId > 0) _studentProfile.value.classUnitId else sessionManager.classUnitId
        val lessonDate = lesson.date.ifBlank {
            lesson.markCreatedAt?.take(10) ?: SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        }
        val cacheKey = "${lessonDate}_${lesson.subjectId}_${lesson.subject}_${lesson.id}"
        val dynamicProfileId = sessionManager.profileId.toLongOrNull() ?: 0L
        val userLessonMark = lesson.mark ?: 0

        _cachedLessonRanksMap[cacheKey]?.let { return@withContext it }

        try {
            var rankList: List<ClassRankPersonItem>? = null
            if (lesson.subjectId > 0) {
                val subjResp = MeshNetworkClient.ratingApi.getClassRank(
                    token = bearerToken,
                    subsystem = "familymp",
                    clientType = "diary-mobile",
                    personId = effectiveGuid,
                    classUnitId = effectiveClassUnitId,
                    date = lessonDate,
                    subjectId = lesson.subjectId
                )
                if (subjResp.isSuccessful && !subjResp.body().isNullOrEmpty()) {
                    rankList = subjResp.body()
                }
            }

            if (rankList.isNullOrEmpty()) {
                val dateResp = MeshNetworkClient.ratingApi.getClassRank(
                    token = bearerToken,
                    subsystem = "familymp",
                    clientType = "diary-mobile",
                    personId = effectiveGuid,
                    classUnitId = effectiveClassUnitId,
                    date = lessonDate,
                    subjectId = null
                )
                if (dateResp.isSuccessful && dateResp.body() != null) {
                    rankList = dateResp.body()
                }
            }

            if (!rankList.isNullOrEmpty()) {
                val classmatesByGuid = _classmates.value.associateBy { it.contingentGuid.lowercase() }
                val classmatesByPid = _classmates.value.associateBy { it.profileId }
                val classmatesByGamif = _classmates.value.associateBy { it.gamificationId }
                val cachedRanksMap = _academicClassRanks.value.associateBy { it.personId.lowercase() }

                val items = coroutineScope {
                    rankList.map { item ->
                        async(Dispatchers.IO) {
                            val isMe = item.personId.equals(effectiveGuid, ignoreCase = true)
                            val guid = item.personId.orEmpty()
                            val lowerGuid = guid.lowercase()

                            val existing = cachedRanksMap[lowerGuid]
                            val cm = classmatesByGuid[lowerGuid] ?: (existing?.profileId?.let { classmatesByPid[it] })
                            var name = existing?.displayName ?: ""
                            var gamifId = existing?.gamificationId ?: cm?.gamificationId.orEmpty()
                            var pid = existing?.profileId ?: cm?.profileId ?: 0L

                            if (isMe) {
                                name = "${_studentProfile.value.lastName} ${_studentProfile.value.firstName} (Вы)"
                                gamifId = _gamificationProfile.value.gamificationId.orEmpty()
                                pid = dynamicProfileId
                            } else if (name.isBlank() && cm != null) {
                                name = "${cm.lastName} ${cm.firstName}".trim()
                            } else if (name.isBlank() && guid.isNotBlank()) {
                                try {
                                    val profResp = MeshNetworkClient.gamificationApi.getGamificationProfile(
                                        token = bearerToken,
                                        profileId = dynamicProfileId,
                                        subsystem = "familymp",
                                        clientType = "diary-mobile",
                                        personId = guid
                                    )
                                    if (profResp.isSuccessful && profResp.body() != null) {
                                        val p = profResp.body()!!
                                        val fn = p.firstName.orEmpty()
                                        val ln = p.lastName.orEmpty()
                                        gamifId = p.gamificationId.orEmpty()
                                        pid = p.id ?: 0L

                                        val matchedCm = classmatesByPid[pid] ?: classmatesByGamif[gamifId]
                                        val fullLn = matchedCm?.lastName?.ifBlank { ln } ?: ln
                                        name = if (fn.isNotBlank()) "$fn $fullLn".trim() else ""
                                    }
                                } catch (_: Exception) {}
                            }

                            val serverAvg = item.rank?.averageMarkFive ?: 0.0
                            val assignedMark: Int? = if (isMe && userLessonMark > 0) userLessonMark else null
                            val finalScore = if (isMe && userLessonMark > 0) userLessonMark.toDouble() else serverAvg

                            AcademicClassRankItem(
                                rankPlace = item.rank?.rankPlace ?: 1,
                                averageMark = finalScore,
                                rankStatus = item.rank?.rankStatus ?: "stable",
                                isCurrentUser = isMe,
                                personId = guid,
                                imageId = item.imageId,
                                displayName = if (name.isNotBlank()) name else "Одноклассник",
                                gamificationId = gamifId,
                                profileId = pid,
                                lessonMark = assignedMark
                            )
                        }
                    }.awaitAll()
                }

                val rankedItems = items.sortedWith(
                    compareBy<AcademicClassRankItem> { it.rankPlace }
                        .thenByDescending { it.averageMark }
                )

                _cachedLessonRanksMap[cacheKey] = rankedItems
                return@withContext rankedItems
            }
        } catch (_: Exception) {}

        emptyList()
    }

    suspend fun fetchLessonDetails(lessonId: Long, lessonType: String? = null): LessonScheduleItem? = withContext(Dispatchers.IO) {
        val idStr = lessonId.toString()
        val cachedLesson = weekSchedule.value.values.flatten().firstOrNull { it.id == idStr }
            ?: _scheduleToday.value.firstOrNull { it.id == idStr }
            ?: _scheduleTomorrow.value.firstOrNull { it.id == idStr }
        if (RegionRegistry.currentRegion.isGosuslugiProvider) {
            return@withContext cachedLesson
        }
        val token = sessionManager.authToken ?: return@withContext null
        val bearerToken = if (token.startsWith("Bearer ")) token else "Bearer $token"
        val effectiveGuid = sessionManager.cachedProfile?.contingentGuid?.takeIf { it.isNotBlank() }
            ?: _studentProfile.value.contingentGuid
        val dynamicProfileId = sessionManager.profileId.toLongOrNull() ?: 0L
        val studentId = sessionManager.studentId
        val effectiveType = lessonType?.takeIf { it.isNotBlank() }
            ?: cachedLesson?.source?.takeIf { it.isNotBlank() }
            ?: "PLAN"

        try {
            val resp = MeshNetworkClient.familyMobileApi.getLessonScheduleItemDetails(
                token = bearerToken,
                profileId = dynamicProfileId,
                subsystem = RegionRegistry.currentRegion.mesSubsystem,
                clientType = "diary-mobile",
                lessonId = lessonId,
                studentId = studentId,
                personId = effectiveGuid,
                type = effectiveType
            )
            if (resp.isSuccessful && resp.body() != null) {
                val b = resp.body()!!
                val t = b.teacher
                val teacherName = t?.fullName().orEmpty()
                val roomStr = listOfNotNull(b.roomNumber?.takeIf { it.isNotBlank() }?.let { "Каб. $it" }, b.roomName).joinToString(" • ")
                val hw = b.lessonHomeworks?.firstOrNull()?.homework
                val firstMark = b.marks?.firstOrNull()
                val rawMarkStr = firstMark?.value?.trim()
                val isPt = firstMark?.isPoint == true || rawMarkStr?.endsWith(".") == true || rawMarkStr == "."
                val markVal = rawMarkStr?.removeSuffix(".")?.toIntOrNull()
                val markW = firstMark?.weight ?: 1.0

                // Filter and enrich materials (including homework attachments and lesson materials)
                val lessonEntries = b.details?.additionalMaterials.orEmpty().map {
                    Triple(it, false, Pair<Long?, Long?>(null, null))
                }
                val hwEntries = b.lessonHomeworks.orEmpty().flatMap { hwItem ->
                    val hwIds = hwItem.homeworkEntryStudentId to hwItem.homeworkEntryId
                    hwItem.additionalMaterials.orEmpty().map { Triple(it, true, hwIds) }
                }
                val rawMaterialEntries = (lessonEntries + hwEntries).distinctBy { (mat, isHw, hwIds) ->
                    "${isHw}_${hwIds.first ?: 0L}_${hwIds.second ?: 0L}_${mat.id ?: 0L}_${mat.uuid.orEmpty()}_${mat.urls?.firstOrNull()?.url.orEmpty()}_${mat.title.orEmpty()}"
                }
                val testMaterials = mutableListOf<LessonMaterialItem>()
                val fileMaterials = mutableListOf<LessonMaterialItem>()

                // Try to resolve exact launcher URLs via materialsApi
                val reqItems = rawMaterialEntries.mapNotNull { (mat, isHw, hwIds) ->
                    val uuid = mat.uuid?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    MaterialRequestItem(
                        uuid = uuid,
                        selectedMode = mat.selectedMode?.takeIf { it.isNotBlank() } ?: if (isHw) "execute" else "learn",
                        purpose = if (isHw) "for_home" else "for_lesson",
                        homeworkEntryStudentId = if (isHw) hwIds.first else null
                    )
                }.distinctBy { "${it.uuid}_${it.purpose}_${it.selectedMode}_${it.homeworkEntryStudentId ?: 0L}" }

                val hwDetailedMap = mutableMapOf<String, DetailedMaterialItem>()
                val lessonDetailedMap = mutableMapOf<String, DetailedMaterialItem>()
                if (reqItems.isNotEmpty() && !bearerToken.isNullOrBlank()) {
                    try {
                        val matReq = AdditionalMaterialsRequest(materials = reqItems)
                        val matResp = MeshNetworkClient.materialsApi.getAdditionalMaterials(
                            token = bearerToken,
                            profileId = dynamicProfileId,
                            body = matReq
                        )
                        if (matResp.isSuccessful) {
                            matResp.body()?.additionalMaterials.orEmpty().forEach { wrapper ->
                                val isHwGroup = wrapper.purpose == "for_home"
                                val targetMap = if (isHwGroup) hwDetailedMap else lessonDetailedMap
                                wrapper.materialGroups.orEmpty().forEach { group ->
                                    group.materials.orEmpty().forEach { dMat ->
                                        dMat.uuid?.let { targetMap[it] = dMat }
                                    }
                                }
                            }
                        }
                    } catch (_: Exception) {}
                }

                val region = RegionRegistry.currentRegion
                val baseSchoolUrl = region.apiSchoolUrl.trimEnd('/')
                val launcherPath = if (region.isMoscowRegion || region.isGosuslugiProvider) {
                    "/api/launcher/v1/launch"
                } else {
                    "/api/materials/launcher/v1/launch"
                }

                rawMaterialEntries.forEach { (mat, isHw, hwIds) ->
                    val detailed = mat.uuid?.let {
                        if (isHw) hwDetailedMap[it] ?: lessonDetailedMap[it]
                        else lessonDetailedMap[it] ?: hwDetailedMap[it]
                    }

                    val type = (detailed?.type?.takeIf { it.isNotBlank() } ?: mat.type).orEmpty().lowercase()
                    val typeName = (detailed?.typeName?.takeIf { it.isNotBlank() } ?: mat.typeName).orEmpty().lowercase()
                    val actionName = (detailed?.actionName?.takeIf { it.isNotBlank() } ?: mat.actionName).orEmpty().lowercase()
                    val actionId = detailed?.actionId ?: mat.actionId
                    val title = (detailed?.title?.takeIf { it.isNotBlank() } ?: mat.title).orEmpty().lowercase()

                    val hasFileExtension = Regex("\\.(pdf|doc|docx|odt|xls|xlsx|ppt|pptx|png|jpg|jpeg|zip|rar|7z|txt)$", RegexOption.IGNORE_CASE)
                        .containsMatchIn(detailed?.title ?: mat.title.orEmpty())
                    val hasFileLink = mat.urls?.any { it.type == "file_link" || it.url?.contains("/attachments/files/") == true } == true ||
                        detailed?.urls?.any { it.type == "file_link" || it.url?.contains("/attachments/files/") == true } == true
                    val isExplicitTest = isExplicitDigitalTest(type, typeName, actionId)
                    val isExplicitFile = !isExplicitTest && (type == "attachments" || type == "attachment" || type == "file" || hasFileLink || hasFileExtension)

                    if (isExplicitFile) {
                        val directFileUrl = mat.urls?.find { it.type == "file_link" }?.url
                            ?: mat.urls?.firstOrNull { it.url?.contains("/attachments/files/") == true }?.url
                            ?: mat.urls?.firstOrNull { !it.url.isNullOrBlank() }?.url

                        val cleanTitle = mat.title?.takeIf { it.isNotBlank() } ?: "Файл к уроку"
                        val ext = cleanTitle.substringAfterLast('.', "").lowercase()
                        val cleanTypeName = when (ext) {
                            "pdf" -> "PDF документ"
                            "odt" -> "Документ ODT"
                            "doc", "docx" -> "Документ Word"
                            "ppt", "pptx" -> "Презентация PowerPoint"
                            "xls", "xlsx" -> "Таблица Excel"
                            "zip", "rar", "7z" -> "Архив"
                            "png", "jpg", "jpeg" -> "Изображение"
                            else -> mat.typeName?.takeIf { it.isNotBlank() && it != "Прочее" } ?: "Материал к уроку"
                        }

                        if (!directFileUrl.isNullOrBlank()) {
                            fileMaterials.add(
                                LessonMaterialItem(
                                    title = cleanTitle,
                                    typeName = cleanTypeName,
                                    url = directFileUrl,
                                    isFile = true
                                )
                            )
                        }
                    } else {
                        val isTest = isDigitalTestMaterial(
                            isHomeworkMaterial = isHw,
                            selectedMode = mat.selectedMode,
                            type = type,
                            typeName = typeName,
                            actionName = actionName,
                            title = title,
                            actionId = actionId
                        )

                        if (isTest) {
                            val launchHwEntryId = hwIds.second ?: hwIds.first
                            val partnerLaunchUrl = if (isHw && launchHwEntryId != null && !mat.uuid.isNullOrBlank() && !bearerToken.isNullOrBlank()) {
                                fetchHomeworkLaunchUrl(
                                    materialUuid = mat.uuid,
                                    homeworkEntryId = launchHwEntryId,
                                    bearerToken = bearerToken,
                                    profileId = dynamicProfileId
                                )
                            } else null

                            val rawLink = detailed?.urls?.find { it.type == "launch" }?.url
                                ?: detailed?.urls?.find { it.type == "player" }?.url
                                ?: detailed?.urls?.find { it.type == "view" }?.url
                                ?: detailed?.urls?.firstOrNull { !it.url.isNullOrBlank() }?.url
                                ?: mat.urls?.find { it.type == "launch" }?.url
                                ?: mat.urls?.find { it.type == "player" }?.url
                                ?: mat.urls?.firstOrNull { !it.url.isNullOrBlank() }?.url

                            val rewritten = rawLink?.let {
                                if (region.isGosuslugiProvider) it else RegionRegistry.rewriteUrl(it)
                            }
                            val finalUrl = when {
                                !partnerLaunchUrl.isNullOrBlank() -> partnerLaunchUrl
                                !rewritten.isNullOrBlank() && rewritten.contains("/launcher/") -> rewritten
                                !rewritten.isNullOrBlank() && !region.isGosuslugiProvider ->
                                    "$baseSchoolUrl$launcherPath?activity_url=${java.net.URLEncoder.encode(rewritten, "UTF-8")}"
                                !rewritten.isNullOrBlank() -> rewritten
                                !mat.uuid.isNullOrBlank() -> "$baseSchoolUrl$launcherPath?activity_url=${java.net.URLEncoder.encode("https://uchebnik.mos.ru/cms/materials/${mat.uuid}/launch", "UTF-8")}"
                                mat.id != null -> "$baseSchoolUrl$launcherPath?activity_url=${java.net.URLEncoder.encode("https://uchebnik.mos.ru/cms/materials/${mat.id}/launch", "UTF-8")}"
                                else -> null
                            }

                            val matTitle = detailed?.title?.takeIf { it.isNotBlank() }
                                ?: mat.title?.takeIf { it.isNotBlank() }
                                ?: detailed?.typeName?.takeIf { it.isNotBlank() }
                                ?: mat.typeName?.takeIf { it.isNotBlank() }
                                ?: "Тестовое задание"

                            val matTypeName = detailed?.typeName?.takeIf { it.isNotBlank() }
                                ?: mat.typeName?.takeIf { it.isNotBlank() }
                                ?: "Тест"

                            testMaterials.add(
                                LessonMaterialItem(
                                    title = matTitle,
                                    typeName = matTypeName,
                                    url = finalUrl,
                                    isFile = false
                                )
                            )
                        } else {
                            val fileUrl = detailed?.urls?.find { it.type == "download" || it.type == "view" || it.type == "player" }?.url
                                ?: detailed?.urls?.firstOrNull()?.url
                                ?: mat.urls?.firstOrNull()?.url
                                ?: if (!mat.uuid.isNullOrBlank()) "https://uchebnik.mos.ru/cms/materials/${mat.uuid}/view" else null

                            val matTitle = detailed?.title?.takeIf { it.isNotBlank() }
                                ?: mat.title?.takeIf { it.isNotBlank() }
                                ?: "Материал к уроку"

                            val matTypeName = detailed?.typeName?.takeIf { it.isNotBlank() }
                                ?: mat.typeName?.takeIf { it.isNotBlank() }
                                ?: when {
                                    type.contains("pdf") -> "Документ PDF"
                                    type.contains("doc") -> "Документ"
                                    type.contains("presentation") || type.contains("ppt") -> "Презентация"
                                    type.contains("image") || type.contains("pic") -> "Изображение"
                                    else -> "Прикрепленный файл"
                                }

                            if (!fileUrl.isNullOrBlank()) {
                                fileMaterials.add(
                                    LessonMaterialItem(
                                        title = matTitle,
                                        typeName = matTypeName,
                                        url = fileUrl,
                                        isFile = true
                                    )
                                )
                            }
                        }
                    }
                }

                return@withContext LessonScheduleItem(
                    id = b.id?.toString() ?: lessonId.toString(),
                    subject = b.subjectName.orEmpty(),
                    subjectId = b.subjectId ?: 0L,
                    lessonNumber = 1,
                    startTime = "",
                    endTime = "",
                    room = roomStr,
                    teacherName = teacherName,
                    teacherSpecialty = t?.explicitSpecialty(),
                    mark = markVal,
                    rawMark = rawMarkStr,
                    isPoint = isPt,
                    pointDate = firstMark?.pointDate,
                    markId = firstMark?.id,
                    markWeight = markW,
                    markComment = firstMark?.comment,
                    markControlForm = firstMark?.controlFormName,
                    markCreatedAt = firstMark?.createdAt,
                    homework = hw,
                    topic = b.details?.lessonTopic,
                    isControlWork = b.courseLessonType == "THEMATIC_TEST" ||
                        b.courseLessonType == "MODULE_TEST" ||
                        b.lessonTypeNsi?.name?.contains("контрольн", ignoreCase = true) == true,
                    lessonFormName = b.lessonTypeNsi?.name,
                    testMaterials = testMaterials,
                    fileMaterials = fileMaterials,
                    materialsCount = fileMaterials.size + testMaterials.size
                )
            }
        } catch (_: Exception) {}
        null
    }

    /**
     * Загружает материалы и тесты ЦДЗ для домашнего задания напрямую по UUID из materials_amount,
     * когда lesson_id отсутствует или не содержит материалов ДЗ.
     */
    suspend fun fetchHomeworkMaterials(
        homework: HomeworkItem
    ): Pair<List<LessonMaterialItem>, List<LessonMaterialItem>> = withContext(Dispatchers.IO) {
        val empty = emptyList<LessonMaterialItem>() to emptyList<LessonMaterialItem>()
        if (sessionManager.authToken.isNullOrBlank()) return@withContext empty
        val refs = homework.materialRefs.orEmpty()
        if (refs.isEmpty()) return@withContext empty

        val token = sessionManager.authToken ?: return@withContext empty
        val bearerToken = if (token.startsWith("Bearer ")) token else "Bearer $token"
        val profileId = sessionManager.profileId.toLongOrNull() ?: 0L
        val region = RegionRegistry.currentRegion
        if (region.isGosuslugiProvider) return@withContext empty

        val reqItems = refs.map { ref ->
            MaterialRequestItem(
                uuid = ref.uuid,
                selectedMode = ref.selectedMode,
                purpose = "for_home",
                homeworkEntryStudentId = ref.homeworkEntryStudentId ?: homework.homeworkEntryStudentId
            )
        }

        val testMaterials = mutableListOf<LessonMaterialItem>()
        val fileMaterials = mutableListOf<LessonMaterialItem>()
        val baseSchoolUrl = region.apiSchoolUrl.trimEnd('/')
        val launcherPath = if (region.isMoscowRegion) {
            "/api/launcher/v1/launch"
        } else {
            "/api/materials/launcher/v1/launch"
        }

        try {
            val matResp = MeshNetworkClient.materialsApi.getAdditionalMaterials(
                token = bearerToken,
                profileId = profileId,
                body = AdditionalMaterialsRequest(materials = reqItems)
            )
            if (matResp.isSuccessful) {
                matResp.body()?.additionalMaterials.orEmpty().forEach { wrapper ->
                    val isHomeworkGroup = !wrapper.purpose.equals("for_lesson", ignoreCase = true)
                    wrapper.materialGroups.orEmpty().forEach { group ->
                        val hwEntryId = group.homeworkEntryStudentId ?: homework.homeworkEntryStudentId
                        val mode = group.selectedMode.orEmpty()
                        group.materials.orEmpty().forEach { dMat ->
                            val type = dMat.type.orEmpty().lowercase()
                            val typeName = dMat.typeName.orEmpty().lowercase()
                            val actionName = dMat.actionName.orEmpty().lowercase()
                            val title = dMat.title.orEmpty().lowercase()
                            val hasFileExtension = Regex("\\.(pdf|doc|docx|odt|xls|xlsx|ppt|pptx|png|jpg|jpeg|zip|rar|7z|txt)$", RegexOption.IGNORE_CASE)
                                .containsMatchIn(dMat.title.orEmpty())
                            val hasFileLink = dMat.urls?.any { it.type == "file_link" || it.url?.contains("/attachments/files/") == true } == true
                            val isExplicitTest = isExplicitDigitalTest(type, typeName, dMat.actionId)
                            val isExplicitFile = !isExplicitTest && (type == "attachments" || type == "attachment" || type == "file" || hasFileLink || hasFileExtension)

                            if (isExplicitFile) {
                                val directUrl = dMat.urls?.find { it.type == "file_link" }?.url
                                    ?: dMat.urls?.firstOrNull { !it.url.isNullOrBlank() }?.url
                                if (!directUrl.isNullOrBlank()) {
                                    fileMaterials.add(
                                        LessonMaterialItem(
                                            title = dMat.title?.takeIf { it.isNotBlank() } ?: "Файл к заданию",
                                            typeName = dMat.typeName?.takeIf { it.isNotBlank() } ?: "Файл",
                                            url = RegionRegistry.rewriteUrl(directUrl),
                                            isFile = true
                                        )
                                    )
                                }
                            } else {
                                val isTest = isDigitalTestMaterial(
                                    isHomeworkMaterial = isHomeworkGroup,
                                    selectedMode = mode,
                                    type = type,
                                    typeName = typeName,
                                    actionName = actionName,
                                    title = title,
                                    actionId = dMat.actionId
                                )

                                if (isTest) {
                                    val partnerLaunchUrl = if (hwEntryId != null && !dMat.uuid.isNullOrBlank()) {
                                        fetchHomeworkLaunchUrl(
                                            materialUuid = dMat.uuid,
                                            homeworkEntryId = hwEntryId,
                                            bearerToken = bearerToken,
                                            profileId = profileId
                                        )
                                    } else null
                                    val rawLink = dMat.urls?.find { it.type == "launch" }?.url
                                        ?: dMat.urls?.find { it.type == "player" }?.url
                                        ?: dMat.urls?.find { it.type == "view" }?.url
                                        ?: dMat.urls?.firstOrNull { !it.url.isNullOrBlank() }?.url
                                    val rewritten = rawLink?.let { RegionRegistry.rewriteUrl(it) }
                                    val finalUrl = when {
                                        !partnerLaunchUrl.isNullOrBlank() -> partnerLaunchUrl
                                        !rewritten.isNullOrBlank() && rewritten.contains("/launcher/") -> rewritten
                                        !rewritten.isNullOrBlank() ->
                                            "$baseSchoolUrl$launcherPath?activity_url=${java.net.URLEncoder.encode(rewritten, "UTF-8")}"
                                        !dMat.uuid.isNullOrBlank() ->
                                            "$baseSchoolUrl$launcherPath?activity_url=${java.net.URLEncoder.encode("https://uchebnik.mos.ru/cms/materials/${dMat.uuid}/launch", "UTF-8")}"
                                        else -> null
                                    }
                                    testMaterials.add(
                                        LessonMaterialItem(
                                            title = dMat.title?.takeIf { it.isNotBlank() }
                                                ?: dMat.typeName?.takeIf { it.isNotBlank() }
                                                ?: "Тестовое задание",
                                            typeName = dMat.typeName?.takeIf { it.isNotBlank() } ?: "Тест",
                                            url = finalUrl,
                                            isFile = false
                                        )
                                    )
                                } else {
                                    val fileUrl = dMat.urls?.find { it.type == "download" || it.type == "view" || it.type == "player" }?.url
                                        ?: dMat.urls?.firstOrNull { !it.url.isNullOrBlank() }?.url
                                        ?: dMat.uuid?.let { "https://uchebnik.mos.ru/cms/materials/$it/view" }
                                    if (!fileUrl.isNullOrBlank()) {
                                        fileMaterials.add(
                                            LessonMaterialItem(
                                                title = dMat.title?.takeIf { it.isNotBlank() } ?: "Материал к заданию",
                                                typeName = dMat.typeName?.takeIf { it.isNotBlank() } ?: "Материал",
                                                url = RegionRegistry.rewriteUrl(fileUrl),
                                                isFile = true
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {}

        fileMaterials.distinctBy { "${it.title}_${it.url}" } to testMaterials.distinctBy { "${it.title}_${it.url}" }
    }

    fun updateHomeworkWithMaterials(
        task: HomeworkItem,
        lessonId: Long?,
        fileMaterials: List<LessonMaterialItem>,
        testMaterials: List<LessonMaterialItem>,
        digitalTestUrl: String?,
        replaceFiles: Boolean = false
    ) {
        homework.updateMaterials(task) { hw ->
            val baseFiles = if (replaceFiles) {
                fileMaterials
            } else {
                fileMaterials.ifEmpty { hw.teacherFiles }
            }
            val baseTests = testMaterials.ifEmpty { hw.testMaterials }
            val (mergedFiles, mergedTests) = partitionTestAndFileMaterials(baseFiles, baseTests)
            hw.copy(
                lessonId = hw.lessonId ?: lessonId,
                teacherFiles = mergedFiles,
                testMaterials = mergedTests,
                hasDigitalTest = hw.hasDigitalTest || mergedTests.isNotEmpty(),
                digitalTestUrl = digitalTestUrl ?: mergedTests.firstOrNull { !it.url.isNullOrBlank() }?.url ?: hw.digitalTestUrl,
                materialsCount = maxOf(hw.materialsCount, mergedFiles.size + mergedTests.size)
            )
        }
    }

    private fun fetchHomeworkLaunchUrl(
        materialUuid: String,
        homeworkEntryId: Long,
        bearerToken: String,
        profileId: Long
    ): String? {
        return try {
            val region = RegionRegistry.currentRegion
            if (region.isGosuslugiProvider) return null
            val cacheKey = "${region.rgn}_${materialUuid}_$homeworkEntryId"
            val nowMs = System.currentTimeMillis()
            val cached = launchUrlCache[cacheKey]
            if (cached != null && nowMs - cached.second < 300_000L) {
                return cached.first
            }

            val baseSchoolUrl = region.apiSchoolUrl.trimEnd('/')
            val encodedMaterialId = java.net.URLEncoder.encode(materialUuid, "UTF-8")
            val url = "$baseSchoolUrl/${region.ejApiPrefix}/partners/v1/homeworks/launch?material_id=$encodedMaterialId&homework_entry_id=$homeworkEntryId"
            val rawToken = bearerToken.removePrefix("Bearer ").trim()
            val request = okhttp3.Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer $rawToken")
                .addHeader("Profile-Id", profileId.toString())
                .addHeader("x-mes-subsystem", region.mesSubsystem)
                .addHeader("client-type", "diary-mobile")
                .get()
                .build()

            MeshNetworkClient.noRedirectOkHttpClient.newCall(request).execute().use { response ->
                val location = response.header("Location")?.trim()
                val rawBody = response.body?.string()?.trim().orEmpty()
                val jsonUrl = if (rawBody.startsWith("{")) {
                    runCatching {
                        val obj = com.google.gson.JsonParser.parseString(rawBody).asJsonObject
                        obj.get("url")?.takeIf { !it.isJsonNull }?.asString
                            ?: obj.get("link")?.takeIf { !it.isJsonNull }?.asString
                    }.getOrNull()?.trim()
                } else null
                val resolvedJsonUrl = resolveLaunchUrlCandidate(jsonUrl, baseSchoolUrl)
                val resolvedBodyUrl = if (rawBody.startsWith("{")) null else resolveLaunchUrlCandidate(rawBody, baseSchoolUrl)
                val resolvedLocation = resolveLaunchUrlCandidate(location, baseSchoolUrl)
                val resolved = resolvedJsonUrl ?: resolvedBodyUrl ?: resolvedLocation
                if (!resolved.isNullOrBlank()) {
                    launchUrlCache[cacheKey] = resolved to nowMs
                } else {
                    ru.mesh.expressive.util.RegionDiagnosticsLog.log(
                        "CDZ_LAUNCH",
                        "HTTP ${response.code} for homework_entry_id=$homeworkEntryId (${rawBody.take(160)})"
                    )
                    if (response.code == 401) {
                        notifyUnauthorized()
                    }
                }
                resolved
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Resolves an absolute or relative launch URL candidate against [baseSchoolUrl].
     */
    private fun resolveLaunchUrlCandidate(candidate: String?, baseSchoolUrl: String): String? {
        val cleaned = candidate?.trim()?.removeSurrounding("\"")?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return when {
            cleaned.startsWith("http://", ignoreCase = true) ||
                cleaned.startsWith("https://", ignoreCase = true) -> cleaned
            cleaned.startsWith("//") -> "https:$cleaned"
            cleaned.startsWith("/") -> "$baseSchoolUrl$cleaned"
            else -> null
        }
    }

    suspend fun resolveTestLaunchUrl(rawUrl: String): String = withContext(Dispatchers.IO) {
        if (RegionRegistry.currentRegion.isGosuslugiProvider && rawUrl.startsWith("http")) {
            val mdmId = sessionManager.epguMdmId?.takeIf { it.isNotBlank() }
            if (mdmId != null) {
                val isParent = sessionManager.epguRole == "PARENT"
                val oidLong = sessionManager.epguUserId?.toLongOrNull()
                val studentOid = _studentProfile.value.contingentGuid.toLongOrNull() ?: oidLong
                val kidId = _studentProfile.value.personId.takeIf { it > 0L }
                val extResp = runCatching {
                    executeGosuslugiWithRefresh {
                        gosuslugiApi.getMarketplaceExtLink(
                            ru.mesh.expressive.data.remote.EpguMarketplaceExtLinkRequest(
                                parentOid = if (isParent) oidLong else null,
                                studentOid = if (!isParent) studentOid else null,
                                kidId = kidId,
                                mdmId = mdmId,
                                externalLink = rawUrl,
                                hasAgreement = true
                            )
                        )
                    }
                }.getOrNull()
                val signed = extResp?.body()?.externalLink?.takeIf { it.isNotBlank() }
                if (signed != null) return@withContext signed
            }
        }
        // Официальный клиент открывает /api/launcher/v1/launch и /api/materials/launcher/v1/launch
        // напрямую в WebView с cookies; эндпоинт /v1/url в API МЭШ не существует.
        rawUrl
    }

    private fun sanitizePeriodSchedule(items: List<PeriodScheduleItemDTO>): List<PeriodScheduleItemDTO> =
        items.map {
            PeriodScheduleItemDTO(
                date = (it.date as String?) ?: "",
                type = (it.type as String?) ?: "workday",
                title = (it.title as String?) ?: ""
            )
        }

    fun calculateVacationPeriods(items: List<PeriodScheduleItemDTO>): List<VacationPeriodInfo> {
        if (items.isEmpty()) return emptyList()
        val safeItems = sanitizePeriodSchedule(items)
        val vacations = mutableListOf<VacationPeriodInfo>()
        val vacationDays = safeItems.filter { it.type == "vacation" || it.title.contains("каникул", ignoreCase = true) }
        if (vacationDays.isEmpty()) return emptyList()

        val todayStr = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date())
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())

        var currentGroup = mutableListOf<PeriodScheduleItemDTO>()
        for (day in vacationDays) {
            if (currentGroup.isEmpty()) {
                currentGroup.add(day)
            } else {
                val last = currentGroup.last()
                try {
                    val d1 = sdf.parse(last.date)
                    val d2 = sdf.parse(day.date)
                    val diffDays = if (d1 != null && d2 != null) ((d2.time - d1.time) / (1000 * 60 * 60 * 24)).toInt() else 99
                    if (diffDays <= 2 && (day.title == last.title || day.title.contains("каникул", ignoreCase = true))) {
                        currentGroup.add(day)
                    } else {
                        val start = currentGroup.first().date
                        val end = currentGroup.last().date
                        val title = currentGroup.first().title.ifBlank { "Каникулы" }
                        val dStart = sdf.parse(start)
                        val dEnd = sdf.parse(end)
                        val dToday = sdf.parse(todayStr)
                        val isCurrent = dToday != null && dStart != null && dEnd != null && dToday in dStart..dEnd
                        val isUpcoming = dToday != null && dStart != null && dToday.before(dStart)
                        val daysUntil = if (isUpcoming && dStart != null && dToday != null) ((dStart.time - dToday.time) / (1000 * 60 * 60 * 24)).toInt() else null
                        vacations.add(VacationPeriodInfo(title, start, end, currentGroup.size, isCurrent, isUpcoming, daysUntil))
                        currentGroup = mutableListOf(day)
                    }
                } catch (_: Exception) {
                    currentGroup.add(day)
                }
            }
        }
        if (currentGroup.isNotEmpty()) {
            val start = currentGroup.first().date
            val end = currentGroup.last().date
            val title = currentGroup.first().title.ifBlank { "Каникулы" }
            try {
                val dStart = sdf.parse(start)
                val dEnd = sdf.parse(end)
                val dToday = sdf.parse(todayStr)
                val isCurrent = dToday != null && dStart != null && dEnd != null && dToday in dStart..dEnd
                val isUpcoming = dToday != null && dStart != null && dToday.before(dStart)
                val daysUntil = if (isUpcoming && dStart != null && dToday != null) ((dStart.time - dToday.time) / (1000 * 60 * 60 * 24)).toInt() else null
                vacations.add(VacationPeriodInfo(title, start, end, currentGroup.size, isCurrent, isUpcoming, daysUntil))
            } catch (_: Exception) {}
        }
        return vacations
    }

    suspend fun uploadHomeworkAttachment(
        homeworkEntryStudentId: Long,
        fileUri: android.net.Uri,
        context: android.content.Context
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val rawToken = sessionManager.authToken ?: return@withContext false
            val cleanToken = if (rawToken.startsWith("Bearer ")) rawToken else "Bearer $rawToken"
            val profileId = sessionManager.profileId.toLongOrNull() ?: 0L
            val contentResolver = context.contentResolver

            var fileName = "attachment_${System.currentTimeMillis()}"
            contentResolver.query(fileUri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (nameIndex != -1 && cursor.moveToFirst()) {
                    val dn = cursor.getString(nameIndex)
                    if (!dn.isNullOrBlank()) fileName = dn
                }
            }

            val inputStream = contentResolver.openInputStream(fileUri) ?: return@withContext false
            val bytes = inputStream.readBytes()
            inputStream.close()

            val mimeType = contentResolver.getType(fileUri) ?: "application/octet-stream"
            val requestBody = bytes.toRequestBody(mimeType.toMediaTypeOrNull())
            val part = okhttp3.MultipartBody.Part.createFormData("multipartFile", fileName, requestBody)

            val resp = MeshNetworkClient.familyMobileApi.uploadHomeworkAttachment(
                token = cleanToken,
                profileId = profileId,
                homeworkEntryStudentId = homeworkEntryStudentId,
                file = part
            )
            if (resp.isSuccessful) {
                fetchRemoteData()
                return@withContext true
            }
        } catch (_: Exception) {}
        false
    }

    suspend fun deleteHomeworkAttachment(
        homeworkEntryStudentId: Long,
        fileId: Long
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val rawToken = sessionManager.authToken ?: return@withContext false
            val cleanToken = if (rawToken.startsWith("Bearer ")) rawToken else "Bearer $rawToken"
            val profileId = sessionManager.profileId.toLongOrNull() ?: 0L

            val resp = MeshNetworkClient.familyMobileApi.deleteHomeworkAttachment(
                token = cleanToken,
                profileId = profileId,
                homeworkEntryStudentId = homeworkEntryStudentId,
                attachmentIds = fileId
            )
            if (resp.isSuccessful) {
                fetchRemoteData()
                return@withContext true
            }
        } catch (_: Exception) {}
        false
    }

    private suspend fun fetchGosuslugiRemoteDataInternal() = withContext(Dispatchers.IO) {
        try {
            _epguSyncError.value = null
            if (sessionManager.epguSessionId.isNullOrBlank() || sessionManager.epguAccessToken.isNullOrBlank()) {
                val refreshRes = gosuslugiAuth.refreshSession()
                if (refreshRes.isFailure) {
                    notifyUnauthorized()
                    return@withContext
                }
            }

            // В ru.gosuslugi.school параметр role передается строго в верхнем регистре ("STUDENT" / "PARENT")
            var detectedRole = sessionManager.epguRole?.takeIf { it == "STUDENT" || it == "PARENT" } ?: "STUDENT"
            var studentsResp = executeGosuslugiWithRefresh { gosuslugiApi.getStudents(detectedRole) }
            if (!studentsResp.isSuccessful || studentsResp.body().isNullOrEmpty()) {
                ru.mesh.expressive.util.RegionDiagnosticsLog.log(
                    "EPGU_SYNC",
                    "getStudents($detectedRole) -> code=${studentsResp.code()}, count=${studentsResp.body()?.size ?: -1}"
                )
                val altRole = if (detectedRole == "STUDENT") "PARENT" else "STUDENT"
                val altResp = executeGosuslugiWithRefresh { gosuslugiApi.getStudents(altRole) }
                if (altResp.isSuccessful && !altResp.body().isNullOrEmpty()) {
                    detectedRole = altRole
                    studentsResp = altResp
                } else {
                    ru.mesh.expressive.util.RegionDiagnosticsLog.log(
                        "EPGU_SYNC",
                        "getStudents($altRole) -> code=${altResp.code()}, count=${altResp.body()?.size ?: -1}"
                    )
                }
            }
            if (!studentsResp.isSuccessful) {
                ru.mesh.expressive.util.RegionDiagnosticsLog.log(
                    "EPGU_SYNC",
                    "getStudents failed: HTTP ${studentsResp.code()}"
                )
                _epguSyncError.value = "Ошибка ЕПГУ v2/auth/student: HTTP ${studentsResp.code()}"
                if (studentsResp.code() == 401) notifyUnauthorized()
                return@withContext
            }

            sessionManager.epguRole = detectedRole
            val students = studentsResp.body()?.takeUnless { studentsResp.code() == 202 } ?: return@withContext
            val savedStudentId = sessionManager.epguStudentId
            val activeStudent = students.activeStudent(savedStudentId) ?: run {
                if (!savedStudentId.isNullOrBlank()) requireDiarySelection()
                _epguSyncError.value = "Учётная запись обучающегося не найдена в ЕПГУ"
                return@withContext
            }
            allowSelectedDiary()
            val studentId = activeStudent.studentId
            sessionManager.epguStudentId = studentId
            sessionManager.studentId = studentId.toLongOrNull() ?: 0L

            if (activeStudent.permissionMark == false) {
                runCatching {
                    executeGosuslugiWithRefresh {
                        gosuslugiApi.agreeParticipation(
                            ru.mesh.expressive.data.remote.EpguAgreeParticipationRequest(
                                studentId = studentId,
                                prnMark = true
                            )
                        )
                    }
                }
            }

            val schoolRegionActive = activeStudent.regionActive == true
            val collegeRegionActive = activeStudent.collegeRegionActive == true
            if (!schoolRegionActive && !collegeRegionActive) {
                val inactiveCode = activeStudent.region?.takeIf { it.isNotBlank() }
                    ?: ru.mesh.expressive.data.remote.RegionRegistry.currentRegion.rgn.toString()
                ru.mesh.expressive.util.RegionDiagnosticsLog.log(
                    "EPGU_SYNC",
                    "Region inactive for student=$studentId: region=${activeStudent.region}, regionActive=${activeStudent.regionActive}, collegeRegionActive=${activeStudent.collegeRegionActive}"
                )
                _epguSyncError.value = "Регион $inactiveCode временно неактивен или не подключён к ЕПГУ (201)"
                return@withContext
            }

            var isCollege = !schoolRegionActive && collegeRegionActive
            val regionCode = (if (isCollege) activeStudent.collegeRegion else activeStudent.region)
                ?.takeIf { it.isNotBlank() }
                ?: ru.mesh.expressive.data.remote.RegionRegistry.currentRegion.rgn.toString()

            var mdmId = if (isCollege) activeStudent.mdmUniversalId else activeStudent.mdmId

            // Welcome вызывается только если mdm_id / mdm_universal_id ещё не привязан, с поллингом HTTP 202
            if (mdmId.isNullOrBlank()) {
                val welcomeResult = runEpguWelcomeWithPolling(
                    studentId = studentId,
                    regionCode = regionCode,
                    studentType = if (isCollege) "college" else "school"
                )
                if (welcomeResult.mdmId != null) {
                    mdmId = welcomeResult.mdmId
                } else if (welcomeResult.httpCode == 404 && !isCollege && !activeStudent.collegeRegion.isNullOrBlank()) {
                    // Fallback: если в регионе не найдена школа, пробуем колледж
                    val collegeWelcome = runEpguWelcomeWithPolling(
                        studentId = studentId,
                        regionCode = activeStudent.collegeRegion,
                        studentType = "college"
                    )
                    if (collegeWelcome.httpCode == 200 || !collegeWelcome.mdmId.isNullOrBlank()) {
                        isCollege = true
                        mdmId = collegeWelcome.mdmId
                    } else {
                        _epguSyncError.value = "Регион $regionCode: сведения об обучении не найдены (${collegeWelcome.httpCode})"
                        return@withContext
                    }
                } else if (welcomeResult.httpCode != 200) {
                    _epguSyncError.value = when (welcomeResult.httpCode) {
                        201 -> "Регион $regionCode временно неактивен на ЕПГУ (201)"
                        202 -> "Региональный дневник ($regionCode) не ответил вовремя (202)"
                        404 -> "Регион $regionCode: ученик не найден в системе (404)"
                        else -> "Ошибка витрины региона $regionCode (HTTP ${welcomeResult.httpCode})"
                    }
                    return@withContext
                }
            }

            sessionManager.epguIsCollege = isCollege
            if (!mdmId.isNullOrBlank()) {
                sessionManager.epguMdmId = mdmId
            }

            // Опционально обновляем список доступных регионов ЕПГУ в фоне
            runCatching {
                val rResp = executeGosuslugiWithRefresh { gosuslugiApi.getRegions() }
                if (rResp.isSuccessful && !rResp.body().isNullOrEmpty()) {
                    _epguRegions.value = rResp.body().orEmpty()
                }
            }

            val avatarUrl = runCatching {
                val oid = sessionManager.epguUserId?.takeIf { it.isNotBlank() } ?: activeStudent.studentOid
                if (!oid.isNullOrBlank()) {
                    val avResp = esiaProfileApi.getAvatarUrl(oid)
                    val rel = avResp.body()?.url?.takeIf { it.isNotBlank() }
                    rel?.let { "https://esia.gosuslugi.ru/useravatar$it" }
                } else null
            }.getOrNull()

            val today = java.time.LocalDate.now()
            val isoFmt = java.time.format.DateTimeFormatter.ISO_LOCAL_DATE

            val academicYearStart = java.time.LocalDate.of(
                if (today.monthValue >= 9) today.year else today.year - 1,
                9,
                1
            )
            val currentYear = runCatching {
                executeGosuslugiWithRefresh { gosuslugiApi.getCurrentYear() }.body()?.currentYear
            }.getOrNull() ?: academicYearStart.year
            val yearIntervalId = currentYear.toString()

            val rangeStart = today.minusDays(14)
            val rangeEnd = today.plusDays(14)
            val weekIntervalIds = ru.mesh.expressive.data.remote.GosuslugiIntervalHelper
                .intervalIdsForRange(rangeStart, rangeEnd)
            val marksIntervalIds = ru.mesh.expressive.data.remote.GosuslugiIntervalHelper
                .intervalIdsForRange(academicYearStart, today)

            val classesObjType = if (isCollege) "student_classes_college" else "student_classes"
            val lessonsObjType = if (isCollege) "student_lessons_college" else "student_lessons"
            val hwObjType = if (isCollege) "student_homeworks_materials_college" else "student_homeworks_materials"
            val marksObjType = if (isCollege) "student_marks_college" else "student_marks"
            val eventsObjType = if (isCollege) "student_events_college" else "student_events"

            val homeworkRead = homework.startRead()
            val scheduleRead = scheduleLedger.startRead()
            val coreRequests = buildList {
                add(ru.mesh.expressive.data.remote.EpguDatamartRequest(classesObjType, studentId, yearIntervalId))
                if (!isCollege) {
                    add(ru.mesh.expressive.data.remote.EpguDatamartRequest("student_pmarks", studentId, yearIntervalId))
                    add(ru.mesh.expressive.data.remote.EpguDatamartRequest("student_ymarks", studentId, yearIntervalId))
                }
                for (wId in weekIntervalIds) {
                    add(ru.mesh.expressive.data.remote.EpguDatamartRequest(lessonsObjType, studentId, wId))
                    add(ru.mesh.expressive.data.remote.EpguDatamartRequest(hwObjType, studentId, wId))
                }
                for (mId in marksIntervalIds) {
                    add(ru.mesh.expressive.data.remote.EpguDatamartRequest(marksObjType, studentId, mId))
                }
            }
            val currentWeekIntervalId = ru.mesh.expressive.data.remote.GosuslugiIntervalHelper.intervalIdForDate(today)
            val optionalRequests = buildList {
                if (!isCollege) {
                    add(ru.mesh.expressive.data.remote.EpguDatamartRequest("student_statsubject", studentId, currentWeekIntervalId))
                    add(ru.mesh.expressive.data.remote.EpguDatamartRequest("school_teaching_staff", studentId, yearIntervalId))
                }
                add(ru.mesh.expressive.data.remote.EpguDatamartRequest("student_menu", studentId, currentWeekIntervalId))
                for (wId in weekIntervalIds) {
                    add(ru.mesh.expressive.data.remote.EpguDatamartRequest(eventsObjType, studentId, wId))
                }
            }

            val dmList = mutableListOf<ru.mesh.expressive.data.remote.EpguDatamartResponse>()
            for (chunk in coreRequests.chunked(25)) {
                val dmResp = fetchDatamartChunkWithPolling(chunk)
                if (!dmResp.isSuccessful) {
                    ru.mesh.expressive.util.RegionDiagnosticsLog.log(
                        "EPGU_SYNC",
                        "fetchDatamart core failed: HTTP ${dmResp.code()}"
                    )
                    if (dmResp.code() == 401) {
                        notifyUnauthorized()
                        return@withContext
                    }
                    if (dmList.isEmpty()) {
                        _epguSyncError.value = "Ошибка витрины данных ЕПГУ: HTTP ${dmResp.code()}"
                        return@withContext
                    }
                } else if (dmResp.code() == 202) {
                    ru.mesh.expressive.util.RegionDiagnosticsLog.log(
                        "EPGU_SYNC",
                        "fetchDatamart core polling timed out on HTTP 202 for chunk(${chunk.size})"
                    )
                    if (dmList.isEmpty()) {
                        _epguSyncError.value = "Витрина данных ЕПГУ не ответила вовремя (202)"
                        return@withContext
                    }
                } else {
                    dmList.addAll(dmResp.body().orEmpty())
                }
            }

            for (chunk in optionalRequests.chunked(25)) {
                val dmResp = fetchDatamartChunkWithPolling(chunk)
                if (!dmResp.isSuccessful) {
                    ru.mesh.expressive.util.RegionDiagnosticsLog.log(
                        "EPGU_SYNC",
                        "fetchDatamart optional failed: HTTP ${dmResp.code()}"
                    )
                    if (dmResp.code() == 401) {
                        notifyUnauthorized()
                        return@withContext
                    }
                } else if (dmResp.code() == 202) {
                    ru.mesh.expressive.util.RegionDiagnosticsLog.log(
                        "EPGU_SYNC",
                        "fetchDatamart optional polling timed out on HTTP 202 for chunk(${chunk.size})"
                    )
                } else {
                    dmList.addAll(dmResp.body().orEmpty())
                }
            }

            dmList.removeAll { !it.belongsTo(studentId) }
            if (dmList.isEmpty()) {
                _epguSyncError.value = "Витрина данных ЕПГУ вернула пустой ответ"
                return@withContext
            }

            val hasClasses = dmList.any { it.objType == classesObjType }
            val requested = scheduleDates(rangeStart.toString(), rangeEnd.toString())
            val lessonDays = coveredDatamartDays(dmList, studentId, lessonsObjType, requested)
            val hasMarks = dmList.any { it.objType == marksObjType }
            val homeworkDays = coveredDatamartDays(dmList, studentId, hwObjType, requested)

            val classes = GosuslugiMapper.extractItems(dmList, classesObjType, ru.mesh.expressive.data.remote.EpguClassDto::class.java)
            val lessons = if (isCollege) {
                GosuslugiMapper.convertCollegeLessons(
                    GosuslugiMapper.extractItems(dmList, lessonsObjType, ru.mesh.expressive.data.remote.EpguCollegeLessonDto::class.java)
                )
            } else {
                GosuslugiMapper.extractItems(dmList, lessonsObjType, ru.mesh.expressive.data.remote.EpguLessonDto::class.java)
            }
            val marks = if (isCollege) {
                GosuslugiMapper.convertCollegeMarks(
                    GosuslugiMapper.extractItems(dmList, marksObjType, ru.mesh.expressive.data.remote.EpguCollegeMarkDto::class.java)
                )
            } else {
                GosuslugiMapper.extractItems(dmList, marksObjType, ru.mesh.expressive.data.remote.EpguMarkDto::class.java)
            }
            val periodMarks = GosuslugiMapper.extractItems(dmList, "student_pmarks", ru.mesh.expressive.data.remote.EpguPeriodMarkDto::class.java)
            val yearMarks = GosuslugiMapper.extractItems(dmList, "student_ymarks", ru.mesh.expressive.data.remote.EpguYearMarkDto::class.java)
            val statSubjects = if (!isCollege) {
                GosuslugiMapper.extractItems(dmList, "student_statsubject", ru.mesh.expressive.data.remote.EpguStatSubjectDto::class.java)
            } else emptyList()
            val homeworks = if (isCollege) {
                GosuslugiMapper.convertCollegeHomeworks(
                    GosuslugiMapper.extractItems(dmList, hwObjType, ru.mesh.expressive.data.remote.EpguCollegeHomeworkDto::class.java)
                )
            } else {
                GosuslugiMapper.extractItems(dmList, hwObjType, ru.mesh.expressive.data.remote.EpguHomeworkDto::class.java)
            }
            val teachingStaff = GosuslugiMapper.extractItems(dmList, "school_teaching_staff", ru.mesh.expressive.data.remote.EpguTeachingStaffDto::class.java)
            val staffTeacherMap = GosuslugiMapper.buildTeacherMapFromStaff(teachingStaff)

            val summaries = if (hasMarks || periodMarks.isNotEmpty() || yearMarks.isNotEmpty() || statSubjects.isNotEmpty()) {
                GosuslugiMapper.mapSubjectSummaries(
                    marks = marks,
                    periodMarks = periodMarks,
                    yearMarks = yearMarks,
                    lessons = lessons,
                    staffTeachers = staffTeacherMap,
                    statSubjects = statSubjects,
                    targetStudentId = studentId
                )
            } else emptyList()

            val validAvgs = summaries.map { it.averageMark }.filter { it > 0.0 }
            val overallGpa = if (validAvgs.isNotEmpty()) validAvgs.average() else _studentProfile.value.gpa

            if (hasClasses || _studentProfile.value.id.isBlank()) {
                val profileObj = GosuslugiMapper.mapStudentProfile(
                    student = activeStudent,
                    classes = classes,
                    gpa = overallGpa,
                    avatarUrl = avatarUrl,
                    isCollege = isCollege
                )
                _studentProfile.value = profileObj
                sessionManager.cachedProfile = profileObj
            }

            if (lessonDays.isNotEmpty() || lessons.isNotEmpty()) {
                val mapped = GosuslugiMapper.mapLessons(lessons, marks, homeworks)
                val byDay = mapped.groupBy { it.date }.filterKeys { it in requested }
                val proven = if (mapped.all { validCalendarDate(it.date) }) lessonDays else emptySet()
                publishSchedule(scheduleRead, proven + byDay.keys, byDay)
                if (proven == requested) {
                    val attendanceSummary = GosuslugiMapper.mapAttendance(lessons)
                    _attendance.value = attendanceSummary
                    sessionManager.cachedAttendance = attendanceSummary
                }
            }

            if (homeworkDays.isNotEmpty() || homeworks.isNotEmpty()) {
                val mappedHw = GosuslugiMapper.mapHomeworks(homeworks)
                val coverage = HomeworkCoverage(requested, homeworkDays)
                val combined = mergeHomeworkWindow(homeworkList.value, mappedHw, coverage)
                homework.refresh(homeworkRead, sessionManager.withPersonalProgress(combined), coverage)
            }

            if (hasMarks || summaries.isNotEmpty()) {
                _subjectSummaries.value = summaries
                sessionManager.cachedSubjectSummaries = summaries
            }

            // Загрузка достижений ДСП (ГТО, волонтёрство, олимпиады)
            runCatching {
                val dspReq = listOf(
                    ru.mesh.expressive.data.remote.EpguDatamartRequest("gto", studentId, null),
                    ru.mesh.expressive.data.remote.EpguDatamartRequest("volunteer_activity", studentId, null),
                    ru.mesh.expressive.data.remote.EpguDatamartRequest("olympiads_information", studentId, null)
                )
                val dspResp = executeGosuslugiWithRefresh { gosuslugiApi.fetchDspAchievements(dspReq) }
                if (dspResp.isSuccessful) {
                    val dspBody = dspResp.body().orEmpty()
                    val gto = GosuslugiMapper.extractItems(dspBody, "gto", ru.mesh.expressive.data.remote.EpguGtoDto::class.java)
                    val vol = GosuslugiMapper.extractItems(dspBody, "volunteer_activity", ru.mesh.expressive.data.remote.EpguVolunteerDto::class.java)
                    val oly = GosuslugiMapper.extractItems(dspBody, "olympiads_information", ru.mesh.expressive.data.remote.EpguOlympiadDto::class.java)
                    val achievements = GosuslugiMapper.mapDspAchievements(gto, vol, oly)
                    _portfolioAchievements.value = achievements
                    sessionManager.cachedPortfolioAchievements = achievements
                }
            }

            val mappedCorePeriods = GosuslugiMapper.mapCorePeriods(classes)
            if (mappedCorePeriods.isNotEmpty()) {
                _corePeriods.value = mappedCorePeriods
                sessionManager.cachedCorePeriods = mappedCorePeriods
            }

            val periodSchedule = GosuslugiMapper.mapPeriodSchedule(
                classes = classes,
                startDate = rangeStart.format(isoFmt),
                endDate = rangeEnd.format(isoFmt)
            )
            if (periodSchedule.isNotEmpty()) {
                _periodsSchedules.value = periodSchedule
                sessionManager.cachedPeriodsSchedules = periodSchedule
                val vacs = calculateVacationPeriods(periodSchedule)
                _vacationPeriods.value = vacs
                _upcomingVacation.value = vacs.find { it.isCurrent || it.isUpcoming }
            }

            _isOffline.value = false
        } catch (t: Throwable) {
            ru.mesh.expressive.util.RegionDiagnosticsLog.log(
                "EPGU_SYNC",
                "Throwable: ${t.javaClass.simpleName}: ${t.message}"
            )
            _epguSyncError.value = "Ошибка загрузки ЕПГУ: ${t.message ?: t.javaClass.simpleName}"
            _isOffline.value = true
        }
    }

    private suspend fun fetchDatamartChunkWithPolling(
        chunk: List<ru.mesh.expressive.data.remote.EpguDatamartRequest>
    ): retrofit2.Response<List<ru.mesh.expressive.data.remote.EpguDatamartResponse>> {
        var lastResp = executeGosuslugiWithRefresh { gosuslugiApi.fetchDatamart(chunk) }
        var attempt = 0
        while (lastResp.code() == 202 && attempt < 19) {
            attempt++
            kotlinx.coroutines.delay(3000L)
            lastResp = executeGosuslugiWithRefresh { gosuslugiApi.fetchDatamart(chunk) }
        }
        return lastResp
    }

    private data class EpguWelcomeResult(val httpCode: Int, val mdmId: String?)

    private suspend fun runEpguWelcomeWithPolling(
        studentId: String,
        regionCode: String,
        studentType: String
    ): EpguWelcomeResult {
        var lastCode = 0
        repeat(20) { attempt ->
            val resp = try {
                executeGosuslugiWithRefresh {
                    gosuslugiApi.sendWelcome(
                        ru.mesh.expressive.data.remote.EpguWelcomeRequest(
                            studentId = studentId,
                            region = regionCode,
                            studentType = studentType
                        )
                    )
                }
            } catch (_: Throwable) {
                return EpguWelcomeResult(lastCode, null)
            }

            lastCode = resp.code()
            val body = runCatching { resp.body() }.getOrNull()
            val extractedMdm = if (studentType == "college") {
                body?.mdmUniversalId?.takeIf { it.isNotBlank() } ?: body?.mdmId?.takeIf { it.isNotBlank() }
            } else {
                body?.mdmId?.takeIf { it.isNotBlank() } ?: body?.mdmUniversalId?.takeIf { it.isNotBlank() }
            }

            if (lastCode == 200 || extractedMdm != null) {
                return EpguWelcomeResult(lastCode, extractedMdm)
            }
            if (lastCode != 202) {
                return EpguWelcomeResult(lastCode, null)
            }
            if (attempt < 19) {
                kotlinx.coroutines.delay(3000L)
            }
        }
        return EpguWelcomeResult(lastCode, null)
    }

    suspend fun loadScheduleForDateRange(beginDate: String, endDate: String): Boolean = withContext(Dispatchers.IO) {
        val requested = scheduleDates(beginDate, endDate)
        if (requested.isEmpty() || !sessionManager.isLoggedIn || _diaryUnavailable.value) return@withContext false
        val scheduleRead = scheduleLedger.startRead()
        if (ru.mesh.expressive.data.remote.RegionRegistry.currentRegion.isGosuslugiProvider) {
            return@withContext loadGosuslugiScheduleForDateRange(beginDate, endDate, scheduleRead, requested)
        }
        try {
            val rawToken = sessionManager.authToken ?: return@withContext false
            val bearerToken = if (rawToken.startsWith("Bearer ")) rawToken else "Bearer $rawToken"
            val activeGuid = _studentProfile.value.contingentGuid
            val dynamicProfileId = sessionManager.profileId.toLongOrNull() ?: 0L
            if (activeGuid.isBlank()) return@withContext false

            val evResp = MeshNetworkClient.eventCalendarApi.getEvents(
                token = bearerToken,
                profileId = dynamicProfileId,
                personIds = activeGuid,
                beginDate = beginDate,
                endDate = endDate
            )
            if (evResp.isSuccessful && evResp.code() != 202 && evResp.body()?.response != null) {
                val eventsList = evResp.body()!!.response.orEmpty()
                val eventMap = mutableMapOf<String, MutableList<LessonScheduleItem>>()

                eventsList.sortedBy { it.startAt }.forEach { ev ->
                    val startIso = ev.startAt ?: ""
                    val dateKey = startIso.take(10).takeIf { it in requested } ?: return@forEach
                    val startTime = if (startIso.length >= 16) startIso.substring(11, 16) else ""
                    val finishIso = ev.finishAt ?: ""
                    val endTime = if (finishIso.length >= 16) finishIso.substring(11, 16) else ""

                    val roomFormatted = when {
                        !ev.roomNumber.isNullOrBlank() -> "Каб. ${ev.roomNumber}"
                        !ev.roomName.isNullOrBlank() -> "Каб. ${ev.roomName}"
                        else -> "Кабинет"
                    }

                    val teacherObj = ev.teacher
                    val teacherFormatted = teacherObj?.fullName().orEmpty()

                    val hwDesc = ev.homework?.descriptions?.filter { it.isNotBlank() }?.joinToString("; ")
                    val firstMark = ev.marks?.firstOrNull()
                    val rawMarkStr = firstMark?.value?.trim()
                    val isPt = firstMark?.isPoint == true || rawMarkStr?.endsWith(".") == true || rawMarkStr == "."
                    val markVal = rawMarkStr?.removeSuffix(".")?.toIntOrNull()
                    val markW = firstMark?.weight ?: 1.0

                    val currentDayLessons = eventMap.getOrPut(dateKey) { mutableListOf() }
                    val lessonNum = currentDayLessons.size + 1

                    val eventMatCount = (ev.homework?.materials?.let { (it.countHomework ?: 0) + (it.countLearn ?: 0) + (it.countExecute ?: 0) } ?: 0) +
                        (ev.materials?.let { (it.countHomework ?: 0) + (it.countLearn ?: 0) + (it.countExecute ?: 0) } ?: 0)

                    val original = replacementOriginal(ev, eventsList)
                    val lessonItem = LessonScheduleItem(
                        id = ev.id?.toString() ?: "ev_${lessonNum}_$dateKey",
                        subject = ev.subjectName ?: "Урок",
                        subjectId = ev.subjectId ?: 0L,
                        date = dateKey,
                        lessonNumber = lessonNum,
                        startTime = startTime,
                        endTime = endTime,
                        room = roomFormatted,
                        teacherName = teacherFormatted,
                        teacherSpecialty = teacherObj?.explicitSpecialty(),
                        isOngoing = false,
                        isCanceled = ev.cancelled == true,
                        attendanceStatus = attendanceFromMark(rawMarkStr)
                            ?: if (ev.isMissedLesson == true) recordedAbsence(null) else AttendanceType.PRESENT,
                        isReplacement = ev.isReplacement,
                        originalSubject = original?.subjectName,
                        originalRoom = original?.roomNumber ?: original?.roomName,
                        mark = markVal,
                        rawMark = rawMarkStr?.takeUnless { attendanceFromMark(it) != null },
                        isPoint = isPt,
                        pointDate = firstMark?.pointDate,
                        markId = firstMark?.id,
                        markWeight = markW,
                        markComment = firstMark?.comment,
                        homework = hwDesc,
                        topic = ev.lessonTheme ?: ev.title,
                        isControlWork = ev.courseLessonType == "THEMATIC_TEST" ||
                            ev.courseLessonType == "MODULE_TEST" ||
                            ev.lessonForm?.name?.contains("контрольн", ignoreCase = true) == true,
                        lessonFormName = ev.lessonForm?.name,
                        materialsCount = eventMatCount,
                        source = ev.source,
                        bellId = ev.bellId
                    )
                    currentDayLessons.add(lessonItem)
                }

                val covered = if (eventsList.all { validCalendarDate(it.startAt) }) requested else eventMap.keys
                return@withContext publishSchedule(scheduleRead, covered, eventMap)
            }
        } catch (_: Exception) {}
        false
    }

    private suspend fun loadGosuslugiScheduleForDateRange(
        beginDate: String, endDate: String, scheduleRead: Long, requested: Set<String>
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            // A background range read never chooses or changes the account's student.
            val studentId = sessionManager.epguStudentId?.takeIf { it.isNotBlank() } ?: return@withContext false

            val startLocal = runCatching { java.time.LocalDate.parse(beginDate.take(10)) }.getOrNull()
                ?: return@withContext false
            val endLocal = runCatching { java.time.LocalDate.parse(endDate.take(10)) }.getOrNull()
                ?: return@withContext false

            val intervalIds = ru.mesh.expressive.data.remote.GosuslugiIntervalHelper
                .intervalIdsForRange(startLocal, endLocal)
            val isCollege = sessionManager.epguIsCollege
            val lessonsObjType = if (isCollege) "student_lessons_college" else "student_lessons"
            val marksObjType = if (isCollege) "student_marks_college" else "student_marks"
            val hwObjType = if (isCollege) "student_homeworks_materials_college" else "student_homeworks_materials"

            val requests = buildList {
                for (wId in intervalIds) {
                    add(ru.mesh.expressive.data.remote.EpguDatamartRequest(lessonsObjType, studentId, wId))
                    add(ru.mesh.expressive.data.remote.EpguDatamartRequest(marksObjType, studentId, wId))
                    add(ru.mesh.expressive.data.remote.EpguDatamartRequest(hwObjType, studentId, wId))
                }
            }

            val dmList = mutableListOf<ru.mesh.expressive.data.remote.EpguDatamartResponse>()
            for (chunk in requests.chunked(25)) {
                val dmResp = fetchDatamartChunkWithPolling(chunk)
                if (dmResp.isSuccessful && dmResp.code() != 202) {
                    dmList.addAll(dmResp.body().orEmpty())
                }
            }
            dmList.removeAll { !it.belongsTo(studentId) }
            if (dmList.isEmpty()) return@withContext false
            val lessons = if (isCollege) {
                GosuslugiMapper.convertCollegeLessons(
                    GosuslugiMapper.extractItems(dmList, lessonsObjType, ru.mesh.expressive.data.remote.EpguCollegeLessonDto::class.java)
                )
            } else {
                GosuslugiMapper.extractItems(dmList, lessonsObjType, ru.mesh.expressive.data.remote.EpguLessonDto::class.java)
            }
            val marks = if (isCollege) {
                GosuslugiMapper.convertCollegeMarks(
                    GosuslugiMapper.extractItems(dmList, marksObjType, ru.mesh.expressive.data.remote.EpguCollegeMarkDto::class.java)
                )
            } else {
                GosuslugiMapper.extractItems(dmList, marksObjType, ru.mesh.expressive.data.remote.EpguMarkDto::class.java)
            }
            val homeworks = if (isCollege) {
                GosuslugiMapper.convertCollegeHomeworks(
                    GosuslugiMapper.extractItems(dmList, hwObjType, ru.mesh.expressive.data.remote.EpguCollegeHomeworkDto::class.java)
                )
            } else {
                GosuslugiMapper.extractItems(dmList, hwObjType, ru.mesh.expressive.data.remote.EpguHomeworkDto::class.java)
            }

            val mapped = GosuslugiMapper.mapLessons(lessons, marks, homeworks)
            val eventMap = mapped.groupBy { it.date }.filterKeys { it in requested }
            val covered = if (mapped.all { validCalendarDate(it.date) })
                coveredDatamartDays(dmList, studentId, lessonsObjType, requested) else emptySet()
            return@withContext publishSchedule(scheduleRead, covered + eventMap.keys, eventMap)
        } catch (_: Exception) {
            false
        }
    }

    private fun updateMergedAttendance(
        attDto: AttendanceResponseDTO? = rawAttendanceDto,
        visits: List<SchoolVisitRecord> = _attendance.value.visits,
        emias: List<EmiasRecord> = _attendance.value.emiasCertificates
    ) {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        val todayStr = sdf.format(Date())
        val yesterdayCal = java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_YEAR, -1) }
        val yesterdayStr = sdf.format(yesterdayCal.time)

        val visitsByDate = mutableMapOf<String, SchoolVisitRecord>()
        visits.forEach { v ->
            if (v.rawDate.isNotBlank()) {
                visitsByDate[v.rawDate] = v
            }
        }

        val attDays = attDto?.attendance.orEmpty()
        val attByDate = mutableMapOf<String, AttendanceDayItemDTO>()
        attDays.forEach { day ->
            if (day.date.isNotBlank()) {
                attByDate[day.date] = day
            }
        }

        // Planned Absences
        val plannedList = mutableListOf<PlannedAbsenceItem>()
        attDays.forEach { day ->
            val isPlanned = day.reasonId == 6 || day.reasonId == 9 || day.notified == true ||
                day.lessons.any { it.notified == true || it.reasonId == 6 || it.reasonId == 9 }
            if (isPlanned) {
                val missed = day.lessons.map { l ->
                    val sched = findLessonInSchedule(day.date, l.scheduleItemId, l.subjectName, l.bellId)
                    val tStr = when {
                        !l.beginTime.isNullOrBlank() && !l.endTime.isNullOrBlank() -> "${l.beginTime}—${l.endTime}"
                        sched != null && sched.startTime.isNotBlank() -> "${sched.startTime}—${sched.endTime}"
                        else -> ""
                    }
                    MissedLessonItem(
                        lessonNumber = sched?.lessonNumber ?: 1,
                        subjectName = l.subjectName ?: sched?.subject ?: "Урок",
                        timeStr = tStr,
                        theme = sched?.topic ?: "",
                        reason = getAttendanceReasonName(l.reasonId ?: day.reasonId, l.healthStatus, l.notified ?: day.notified),
                        description = l.description ?: day.description ?: "",
                        isExcused = true,
                        isNotified = l.notified == true || day.notified == true,
                        isPlanned = true
                    )
                }
                val cnt = if (missed.isNotEmpty()) missed.size else 1
                val cntFormatted = when {
                    cnt % 10 == 1 && cnt % 100 != 11 -> "$cnt урок"
                    cnt % 10 in 2..4 && (cnt % 100 < 10 || cnt % 100 >= 20) -> "$cnt урока"
                    else -> "$cnt уроков"
                }
                val shortDate = formatShortAbsenceDate(day.date)
                val desc = day.description?.takeIf { it.isNotBlank() }
                    ?: missed.mapNotNull { it.description.takeIf { d -> d.isNotBlank() } }.firstOrNull()
                    ?: "Запланированный пропуск"
                plannedList.add(
                    PlannedAbsenceItem(
                        id = "plan_${day.date}",
                        date = day.date,
                        dateFormatted = shortDate,
                        lessonsCount = cnt,
                        lessonsCountFormatted = cntFormatted,
                        description = desc,
                        reasonName = getAttendanceReasonName(day.reasonId, null, day.notified),
                        lessons = missed
                    )
                )
            }
        }
        val sortedPlanned = plannedList.sortedBy { it.date }

        // Merged Days Timeline
        val allDates = (visitsByDate.keys + attByDate.keys).distinct().sortedDescending()
        val timelineDays = allDates.map { dStr ->
            val visit = visitsByDate[dStr]
            val attDay = attByDate[dStr]
            val isToday = (dStr == todayStr)
            val isYesterday = (dStr == yesterdayStr)
            val isFuture = (dStr > todayStr)
            val (dateFmt, dow) = formatTimelineDay(dStr, isToday, isYesterday)

            val missed = attDay?.lessons.orEmpty().map { l ->
                val sched = findLessonInSchedule(dStr, l.scheduleItemId, l.subjectName, l.bellId)
                val tStr = when {
                    !l.beginTime.isNullOrBlank() && !l.endTime.isNullOrBlank() -> "${l.beginTime}—${l.endTime}"
                    sched != null && sched.startTime.isNotBlank() -> "${sched.startTime}—${sched.endTime}"
                    else -> ""
                }
                val isPlan = l.reasonId == 6 || l.reasonId == 9 || l.notified == true || attDay?.notified == true
                MissedLessonItem(
                    lessonNumber = sched?.lessonNumber ?: 1,
                    subjectName = l.subjectName ?: sched?.subject ?: "Урок",
                    timeStr = tStr,
                    theme = sched?.topic ?: "",
                    reason = getAttendanceReasonName(l.reasonId ?: attDay?.reasonId, l.healthStatus, l.notified ?: attDay?.notified),
                    description = l.description ?: attDay?.description ?: "",
                    isExcused = isAttendanceExcused(l.reasonId ?: attDay?.reasonId, l.healthStatus, l.notified ?: attDay?.notified),
                    isNotified = l.notified == true || attDay?.notified == true,
                    isPlanned = isPlan,
                    scheduleItemId = l.scheduleItemId,
                    scheduleSubjectId = l.subjectId,
                    scheduleStartTime = l.beginTime,
                    scheduleBellId = l.bellId,
                    scheduleAttendance = recordedAbsence(l.reasonId ?: attDay?.reasonId, l.healthStatus, l.notified ?: attDay?.notified)
                )
            }

            val plan = sortedPlanned.find { it.date == dStr }
            val hasIll = attDay?.lessons?.any { it.healthStatus != null } == true ||
                attDay?.reasonId == 1 || attDay?.reasonId == 5
            val allExcused = missed.isEmpty() || missed.all { it.isExcused }

            AttendanceDayRecord(
                rawDate = dStr,
                dateFormatted = dateFmt,
                dayOfWeek = dow,
                isToday = isToday,
                isFuture = isFuture,
                visit = visit,
                missedLessons = missed,
                plannedAbsence = plan,
                hasIllness = hasIll,
                isExcused = allExcused,
                summary = attDay?.summary ?: ""
            )
        }

        // Real attendance stats (up to today)
        var totalMissed = 0
        var excused = 0
        var unexcused = 0
        var illness = 0
        attDays.filter { it.date <= todayStr }.forEach { day ->
            if (day.lessons.isNotEmpty()) {
                day.lessons.forEach { l ->
                    totalMissed++
                    val isEx = isAttendanceExcused(l.reasonId ?: day.reasonId, l.healthStatus, l.notified ?: day.notified)
                    if (isEx) excused++ else unexcused++
                    if (l.healthStatus != null || l.reasonId == 1 || l.reasonId == 5) illness++
                }
            } else if (day.reasonId != null || day.notified == true) {
                totalMissed += 6
                val isEx = isAttendanceExcused(day.reasonId, null, day.notified)
                if (isEx) excused += 6 else unexcused += 6
                if (day.reasonId == 1 || day.reasonId == 5) illness += 6
            }
        }

        val updated = AttendanceSummary(
            totalLessons = totalMissed,
            attendedLessons = if (totalMissed > 0) 100 else 0,
            excusedAbsences = excused,
            unexcusedAbsences = unexcused,
            percentage = 100.0,
            totalAbsenceLessons = totalMissed,
            illnessAbsences = illness,
            plannedAbsencesCount = sortedPlanned.size,
            plannedAbsences = sortedPlanned,
            days = timelineDays,
            emiasCertificates = emias,
            visits = visits
        )

        _attendance.value = updated
        sessionManager.cachedAttendance = updated
    }

    private fun findLessonInSchedule(date: String, scheduleItemId: Long?, subjectName: String?, bellId: Long?): LessonScheduleItem? {
        val dayLessons = weekSchedule.value[date].orEmpty()
        if (dayLessons.isEmpty()) return null
        if (scheduleItemId != null && scheduleItemId > 0) {
            val byId = dayLessons.find { it.id == scheduleItemId.toString() || it.id.endsWith("_$scheduleItemId") }
            if (byId != null) return byId
        }
        if (!subjectName.isNullOrBlank()) {
            val bySubj = dayLessons.find { it.subject.equals(subjectName, ignoreCase = true) }
            if (bySubj != null) return bySubj
        }
        return null
    }

    private fun getAttendanceReasonName(reasonId: Int?, healthStatus: String?, notified: Boolean?): String {
        if (healthStatus == "SICK" || healthStatus == "SICK_WITH_INFECTION") return "Пропуск по болезни"
        if (healthStatus == "EXEMPT") return "Освобождение"
        return when (reasonId) {
            1 -> "Пропуск по болезни"
            2 -> "Пропуск по самочувствию"
            3 -> "Пропуск по семейным обстоятельствам"
            4 -> "Пропуск без уведомления"
            5 -> "Пропуск по болезни (ЕМИАС)"
            6 -> "Запланированный пропуск"
            7 -> "Карантин"
            8 -> "Пропуск без уведомления"
            9 -> "Запланированный пропуск"
            10 -> "Индивидуальный учебный план"
            11 -> "Каникулы"
            12 -> "Каникулы"
            else -> if (notified == true) "Запланированный пропуск" else "Пропуск без уведомления"
        }
    }

    private fun isAttendanceExcused(reasonId: Int?, healthStatus: String?, notified: Boolean?): Boolean {
        if (healthStatus != null) return true
        if (notified == true) return true
        return when (reasonId) {
            1, 2, 3, 5, 6, 7, 9, 10, 11, 12 -> true
            else -> false
        }
    }

    private fun formatShortAbsenceDate(isoDate: String): String {
        return try {
            val d = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).parse(isoDate)
            if (d != null) {
                SimpleDateFormat("d MMM", Locale("ru")).format(d).trimEnd('.')
            } else isoDate
        } catch (_: Exception) { isoDate }
    }

    private fun formatTimelineDay(isoDate: String, isToday: Boolean, isYesterday: Boolean): Pair<String, String> {
        return try {
            val d = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).parse(isoDate)
            if (d != null) {
                val dateFmt = SimpleDateFormat("d MMMM", Locale("ru")).format(d)
                val dow = when {
                    isToday -> "сегодня"
                    isYesterday -> "вчера"
                    else -> SimpleDateFormat("EEEE", Locale("ru")).format(d).lowercase()
                }
                dateFmt to dow
            } else isoDate to ""
        } catch (_: Exception) { isoDate to "" }
    }

    private val lessonWorkIdCache = java.util.concurrent.ConcurrentHashMap<LessonPhotoTarget, Long>()

    internal suspend fun uploadStudentWorkPhoto(
        target: LessonPhotoTarget,
        fileName: String,
        photo: java.io.File,
        mimeType: String = "image/jpeg"
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val token = sessionManager.authToken
                ?: return@withContext Result.failure(IllegalStateException("Не выполнена авторизация"))
            val studentId = sessionManager.studentId
            val profileId = sessionManager.profileId
            val region = RegionRegistry.currentRegion
            fun checkOwner() {
                check(studentId > 0 && (profileId.toLongOrNull() ?: 0) > 0 && target.lessonId > 0 &&
                    target.owner == sessionManager.vipHistoryScope && sessionManager.studentId == studentId &&
                    sessionManager.profileId == profileId && token == sessionManager.authToken &&
                    region == RegionRegistry.currentRegion && !region.isGosuslugiProvider)
            }
            checkOwner()
            val client = okhttp3.OkHttpClient()
            val gson = com.google.gson.Gson()

            var workId = lessonWorkIdCache[target]
            if (workId == null) {
                val createJson = gson.toJson(
                    mapOf(
                        "lesson_schedule_item_id" to target.lessonId,
                        "student_profile_id" to studentId,
                        "work_type" to "INDEPENDENT_WORK",
                        "variant" to 1
                    )
                )
                val baseSchoolUrl = region.apiSchoolUrl.trimEnd('/')
                val ejPrefix = region.ejApiPrefix
                val createReq = okhttp3.Request.Builder()
                    .url("$baseSchoolUrl/$ejPrefix/attachments/v1/student_work")
                    .post(createJson.toRequestBody("application/json".toMediaType()))
                    .addHeader("Authorization", "Bearer $token")
                    .addHeader("Profile-id", profileId)
                    .addHeader("X-Mes-Subsystem", region.mesSubsystem)
                    .build()

                val createResp = client.newCall(createReq).execute()
                val createBody = createResp.use { it.body?.string().orEmpty() }
                if (createResp.isSuccessful) {
                    val parsedCreate = com.google.gson.JsonParser.parseString(createBody).asJsonObject
                    workId = parsedCreate.get("id")?.asLong
                } else {
                    val errMsg = try {
                        com.google.gson.JsonParser.parseString(createBody)
                            .asJsonObject.getAsJsonObject("error")?.get("errorText")?.asString
                            ?: "HTTP ${createResp.code}"
                    } catch (_: Exception) {
                        "HTTP ${createResp.code}"
                    }
                    return@withContext Result.failure(IllegalStateException(errMsg))
                }
                if (workId == null) {
                    return@withContext Result.failure(IllegalStateException("Создание работы недоступно"))
                }
                checkOwner()
                lessonWorkIdCache[target] = workId
            }

            checkOwner()
            val baseSchoolUrl = region.apiSchoolUrl.trimEnd('/')
            val ejPrefix2 = region.ejApiPrefix
            val accessReq = okhttp3.Request.Builder()
                .url("$baseSchoolUrl/$ejPrefix2/attachments/v1/files/by_student_work/$workId/storage_access")
                .post("{}".toRequestBody("application/json".toMediaType()))
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Profile-id", profileId)
                .addHeader("X-Mes-Subsystem", region.mesSubsystem)
                .build()

            val accessResp = client.newCall(accessReq).execute()
            val accessBody = accessResp.use { it.body?.string().orEmpty() }
            if (!accessResp.isSuccessful) {
                return@withContext Result.failure(IllegalStateException("Ошибка доступа к хранилищу: HTTP ${accessResp.code}"))
            }
            val accessJson = com.google.gson.JsonParser.parseString(accessBody).asJsonObject
            val fileUuid = accessJson.get("file_uuid")?.asString
                ?: return@withContext Result.failure(IllegalStateException("Отсутствует file_uuid"))
            val fileLink = accessJson.get("file_link")?.asString
                ?: return@withContext Result.failure(IllegalStateException("Отсутствует file_link"))
            val storageToken = accessJson.get("token")?.asString
                ?: return@withContext Result.failure(IllegalStateException("Отсутствует токен хранилища"))

            val multipartBody = okhttp3.MultipartBody.Builder()
                .setType(okhttp3.MultipartBody.FORM)
                .addFormDataPart(
                    "content",
                    fileName,
                    photo.asRequestBody(mimeType.toMediaType())
                )
                .build()

            val uploadReq = okhttp3.Request.Builder()
                .url(fileLink)
                .post(multipartBody)
                .addHeader("Authorization", "Bearer $storageToken")
                .build()

            checkOwner()
            client.newCall(uploadReq).execute().use { response ->
                if (!completionAcknowledged(response.code)) {
                    return@withContext Result.failure(IllegalStateException("Ошибка загрузки файла: HTTP ${response.code}"))
                }
            }

            val ext = fileName.substringAfterLast('.', "jpeg").lowercase()
            val attachJson = gson.toJson(
                mapOf(
                    "files" to listOf(
                        mapOf(
                            "file_uuid" to fileUuid,
                            "file_name" to fileName,
                            "order_number" to 1,
                            "size" to photo.length(),
                            "extension" to ext
                        )
                    )
                )
            )
            val attachReq = okhttp3.Request.Builder()
                .url("${region.apiSchoolUrl.trimEnd('/')}/${region.ejApiPrefix}/attachments/v1/files/by_student_work/$workId")
                .post(attachJson.toRequestBody("application/json".toMediaType()))
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Profile-id", profileId)
                .addHeader("X-Mes-Subsystem", region.mesSubsystem)
                .build()

            checkOwner()
            client.newCall(attachReq).execute().use { response ->
                if (!completionAcknowledged(response.code)) {
                    return@withContext Result.failure(IllegalStateException("Ошибка прикрепления файла: HTTP ${response.code}"))
                }
            }

            Result.success(fileName)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchRoundingLimits(): RoundingLimits = withContext(Dispatchers.IO) {
        val rawToken = sessionManager.authToken
        val profileId = sessionManager.profileId.toLongOrNull() ?: 0L
        if (!rawToken.isNullOrBlank() && profileId > 0L) {
            try {
                val bearer = if (rawToken.startsWith("Bearer ")) rawToken else "Bearer $rawToken"
                val studentId = _studentProfile.value.id.toLongOrNull()?.takeIf { it > 0L } ?: profileId
                val resp = MeshNetworkClient.emiasApi.getRoundingLimits(
                    token = bearer,
                    profileId = profileId,
                    studentId = studentId
                )
                if (resp.isSuccessful && resp.body() != null) {
                    val dto = resp.body()!!
                    val t3 = dto.for3?.takeIf { it in 2.0..3.4 }
                    val t4 = dto.for4?.takeIf { it in 3.0..4.4 }
                    val t5 = dto.for5?.takeIf { it in 4.0..5.0 }
                    if (t3 != null && t4 != null && t5 != null) {
                        sessionManager.serverRoundingLimit3 = t3.toFloat()
                        sessionManager.serverRoundingLimit4 = t4.toFloat()
                        sessionManager.serverRoundingLimit5 = t5.toFloat()
                        sessionManager.hasServerRoundingLimits = true
                    }
                }
            } catch (_: Exception) {}
        }
        getCachedRoundingLimits()
    }

    fun getCachedRoundingLimits(): RoundingLimits {
        return if (sessionManager.isManualRoundingOverride) {
            RoundingLimits(
                three = sessionManager.manualRoundingLimit3.toDouble(),
                four = sessionManager.manualRoundingLimit4.toDouble(),
                five = sessionManager.manualRoundingLimit5.toDouble(),
                isFromServer = sessionManager.hasServerRoundingLimits,
                isManualOverride = true
            )
        } else {
            RoundingLimits(
                three = sessionManager.serverRoundingLimit3.toDouble(),
                four = sessionManager.serverRoundingLimit4.toDouble(),
                five = sessionManager.serverRoundingLimit5.toDouble(),
                isFromServer = sessionManager.hasServerRoundingLimits,
                isManualOverride = false
            )
        }
    }

    private suspend fun fetchExamsInternal(
        bearerToken: String,
        profileId: Long,
        contingentGuid: String
    ) = kotlinx.coroutines.coroutineScope {
        val activeGuid = contingentGuid.trim()
        val mandatorySubjects = setOf(
            "русский язык",
            "математика",
            "математика базовая",
            "математика (базовый уровень)",
            "итоговое сочинение",
            "итоговое изложение",
            "итоговое собеседование"
        )

        val govJob = if (activeGuid.isNotBlank() && !RegionRegistry.currentRegion.isCollege) launch {
            try {
                val govResp = MeshNetworkClient.portfolioApi.getGovExamsList(
                    token = bearerToken,
                    profileId = profileId,
                    personGuid = activeGuid
                )
                android.util.Log.d("MeshExams", "govexams/list code=${govResp.code()} guid=$activeGuid size=${govResp.body()?.data?.size}")
                if (govResp.isSuccessful && govResp.body() != null) {
                    val list = govResp.body()!!.data.orEmpty().map { dto ->
                        val subjLower = dto.name.trim().lowercase()
                        GovExamItem(
                            id = dto.id,
                            examsId = dto.examsId ?: dto.id,
                            name = dto.name.ifBlank { "Экзамен" },
                            date = dto.date.orEmpty(),
                            formaGia = dto.formaGia.orEmpty(),
                            isApprobation = dto.approbation == true,
                            subjectId = dto.subjectId ?: 0L,
                            normalizedMarkValue = dto.normalizedMarkValue.orEmpty(),
                            normalizedMarkBasis = dto.normalizedMarkBasis.orEmpty(),
                            primaryMarkValue = dto.primaryMarkValue,
                            primaryMarkBasis = dto.primaryMarkBasis,
                            positiveResultThreshold = dto.positiveResultThreshold ?: 0,
                            percentMarkValue = dto.percentMarkValue,
                            isCredit = (dto.isCredit ?: 0) == 1,
                            variant = dto.examResult?.variant,
                            scoreA = dto.examResult?.scoreA,
                            scoreB = dto.examResult?.scoreB,
                            scoreC = dto.examResult?.scoreC,
                            scoreD = dto.examResult?.scoreD,
                            resultUrl = dto.examResult?.url?.takeIf { it.isNotBlank() },
                            isMandatory = mandatorySubjects.any { subjLower.contains(it) }
                        )
                    }.sortedByDescending { it.date }
                    _govExams.value = list
                    sessionManager.cachedGovExams = list
                }
            } catch (e: Exception) {
                android.util.Log.e("MeshExams", "govexams/list error", e)
            }
        } else null

        val prepJob = launch {
            try {
                var egeOgeResp = MeshNetworkClient.uchebnikExamsApi.getEgeOgeList(token = bearerToken)
                android.util.Log.d("MeshExams", "uchebnik egeoge code=${egeOgeResp.code()}")
                if (!egeOgeResp.isSuccessful) {
                    egeOgeResp = MeshNetworkClient.examsApi.getEgeOgeList(token = bearerToken)
                    android.util.Log.d("MeshExams", "school egeoge code=${egeOgeResp.code()}")
                }
                if (egeOgeResp.isSuccessful && egeOgeResp.body() != null) {
                    val root = egeOgeResp.body()!!
                    val gson = com.google.gson.Gson()
                    val levels: List<EgeOgeLevelDTO> = when {
                        root.isJsonArray -> root.asJsonArray.mapNotNull { el ->
                            try { gson.fromJson(el, EgeOgeLevelDTO::class.java) } catch (_: Exception) { null }
                        }
                        root.isJsonObject -> listOfNotNull(
                            try { gson.fromJson(root, EgeOgeLevelDTO::class.java) } catch (_: Exception) { null }
                        )
                        else -> emptyList()
                    }
                    val flattened = levels.flatMap { lvl ->
                        val lvlName = lvl.levelName
                        lvl.exam.orEmpty().map { ex ->
                            if (ex.levelName.isNullOrBlank() && !lvlName.isNullOrBlank()) {
                                ex.copy(levelName = lvlName)
                            } else ex
                        }
                    }
                    android.util.Log.d("MeshExams", "egeoge parsed count=${flattened.size}")
                    if (flattened.isNotEmpty()) {
                        _egeOgeExams.value = flattened
                        sessionManager.cachedEgeOgeExams = flattened
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("MeshExams", "egeoge error", e)
            }
        }

        govJob?.join()
        prepJob.join()
    }

    suspend fun refreshExams() = withContext(Dispatchers.IO) {
        val rawToken = sessionManager.authToken
        val profileId = sessionManager.profileId.toLongOrNull() ?: 0L
        if (!rawToken.isNullOrBlank() && profileId > 0L) {
            val bearer = if (rawToken.startsWith("Bearer ")) rawToken else "Bearer $rawToken"
            fetchExamsInternal(bearer, profileId, _studentProfile.value.contingentGuid)
        }
    }

    suspend fun fetchExamTasks(examId: Long): EgeOgeSubjectDetailDTO? = withContext(Dispatchers.IO) {
        try {
            val resp = MeshNetworkClient.uchebnikExamsApi.getExamTasks(examId = examId)
            if (resp.isSuccessful) resp.body() else null
        } catch (_: Exception) {
            null
        }
    }

    suspend fun fetchTaskMaterials(examId: Long, taskId: Long): EgeOgeTaskMaterialsDTO? = withContext(Dispatchers.IO) {
        try {
            val resp = MeshNetworkClient.uchebnikExamsApi.getTaskMaterials(examId = examId, taskId = taskId)
            if (resp.isSuccessful) resp.body() else null
        } catch (_: Exception) {
            null
        }
    }

    suspend fun resolveExamMaterialUrl(materialType: String, materialId: Long): String? = withContext(Dispatchers.IO) {
        val rawToken = sessionManager.authToken ?: return@withContext null
        val bearer = if (rawToken.startsWith("Bearer ")) rawToken else "Bearer $rawToken"
        try {
            val resp = MeshNetworkClient.examsApi.getMaterialPreview(
                token = bearer,
                materialType = materialType,
                materialId = materialId
            )
            if (resp.isSuccessful) {
                resp.body()?.url?.takeIf { it.isNotBlank() } ?: resp.body()?.previewUrl?.takeIf { it.isNotBlank() }
            } else null
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun fetchPortfolioInternal(
        bearerToken: String,
        profileId: Long,
        contingentGuid: String
    ) = kotlinx.coroutines.coroutineScope {
        if (RegionRegistry.currentRegion.isCollege) {
            return@coroutineScope
        }
        val activeGuid = contingentGuid.trim()
        if (activeGuid.isBlank()) {
            return@coroutineScope
        }

        val rewardsDeferred = async {
            try {
                MeshNetworkClient.portfolioApi.getRewardsList(
                    token = bearerToken,
                    profileId = profileId,
                    personGuid = activeGuid,
                    size = 9999
                ).body()?.data.orEmpty()
            } catch (_: Exception) { emptyList() }
        }

        val eventsDeferred = async {
            try {
                MeshNetworkClient.portfolioApi.getEventsList(
                    token = bearerToken,
                    profileId = profileId,
                    personGuid = activeGuid,
                    size = 200
                ).body()?.data.orEmpty()
            } catch (_: Exception) { emptyList() }
        }

        val diagDeferred = async {
            try {
                val resp = MeshNetworkClient.portfolioApi.getIndependentDiagnosticRating(
                    token = bearerToken,
                    profileId = profileId,
                    personGuid = activeGuid
                )
                android.util.Log.d("MeshPortfolio", "diagRating code=${resp.code()} years=${resp.body()?.data?.size}")
                resp.body()?.data.orEmpty()
            } catch (_: Exception) { emptyList() }
        }

        val rewards = rewardsDeferred.await()
        val events = eventsDeferred.await()
        val diagYears = diagDeferred.await()

        val rewardsByEntityId = rewards
            .filter { !it.entityId.isNullOrBlank() }
            .associateBy { it.entityId!!.trim() }
        val matchedRewardIds = mutableSetOf<Long>()

        val achievements = mutableListOf<PortfolioAchievementItem>()

        events.forEach { ev ->
            val linkedReward = rewardsByEntityId[ev.id.toString()]
            if (linkedReward != null) matchedRewardIds.add(linkedReward.id)

            val stages = ev.olympiadResult.orEmpty().map { res ->
                OlympiadStageResult(
                    name = res.nameContest?.takeIf { it.isNotBlank() } ?: "Этап",
                    score = res.contestScore ?: 0.0,
                    maxScore = res.maxContestScore ?: 0.0
                )
            }
            val totalScore = stages.lastOrNull()?.score
            val maxScore = stages.lastOrNull()?.maxScore?.takeIf { it > 0.0 } ?: ev.maxScore?.toDouble()
            val isOlympiad = ev.typeCode == 8 ||
                ev.name.contains("олимпиад", ignoreCase = true) ||
                ev.name.contains("всош", ignoreCase = true) ||
                ev.name.contains("мош", ignoreCase = true) ||
                stages.isNotEmpty()

            val evFiles = (ev.fileReferences.orEmpty() + linkedReward?.fileReferences.orEmpty())
                .filter { it.deleted != true && it.id > 0L }
                .distinctBy { it.id }
                .map { PortfolioFileAttachment(id = it.id, name = it.name.ifBlank { "Документ_${it.id}.pdf" }) }

            achievements.add(
                PortfolioAchievementItem(
                    id = ev.id,
                    title = ev.name.ifBlank { "Мероприятие" },
                    category = ev.category?.value ?: if (isOlympiad) "Наука" else "Мероприятие",
                    subcategory = ev.subcategory.orEmpty(),
                    level = ev.levelOlympiad?.value ?: ev.levelEvent?.value ?: linkedReward?.levelReward?.value ?: "Школьный",
                    type = if (isOlympiad) "Олимпиада" else "Мероприятие",
                    date = ev.startDate.orEmpty(),
                    endDate = ev.endDate.orEmpty(),
                    organization = ev.organizators.orEmpty(),
                    description = ev.description.orEmpty(),
                    format = ev.format?.value.orEmpty(),
                    profile = ev.profile.orEmpty(),
                    stageEvent = ev.stageEvent.orEmpty(),
                    location = ev.locationName ?: ev.location.orEmpty(),
                    resultText = ev.result.orEmpty(),
                    rewardName = linkedReward?.rewardType?.value ?: linkedReward?.name.orEmpty(),
                    rewardNumber = linkedReward?.rewardNumber.orEmpty(),
                    statusReward = linkedReward?.statusReward?.value.orEmpty(),
                    isVerified = ev.source?.code == 12 || linkedReward?.source?.code == 12,
                    isOlympiad = isOlympiad,
                    entityType = linkedReward?.entityType ?: if (isOlympiad) "study" else "event",
                    subjects = ev.subjects.orEmpty().mapNotNull { it.value?.takeIf { s -> s.isNotBlank() } },
                    olympiadResults = stages,
                    score = totalScore,
                    maxScore = maxScore,
                    files = evFiles
                )
            )
        }

        rewards.filter { it.id !in matchedRewardIds }.forEach { r ->
            val isOlympiad = r.name.contains("олимпиад", ignoreCase = true) ||
                r.name.contains("всош", ignoreCase = true) ||
                r.name.contains("мош", ignoreCase = true)
            val rFiles = r.fileReferences.orEmpty()
                .filter { it.deleted != true && it.id > 0L }
                .map { PortfolioFileAttachment(id = it.id, name = it.name.ifBlank { "Награда_${it.id}.pdf" }) }

            achievements.add(
                PortfolioAchievementItem(
                    id = r.id + 10_000_000L,
                    title = r.name.ifBlank { "Награда" },
                    category = r.category?.value ?: "Достижение",
                    subcategory = r.subcategory?.value.orEmpty(),
                    level = r.levelReward?.value ?: "Школьный",
                    type = r.rewardType?.value ?: "Награда",
                    date = r.date.orEmpty(),
                    organization = "",
                    description = r.description.orEmpty(),
                    rewardName = r.rewardType?.value ?: r.name,
                    rewardNumber = r.rewardNumber.orEmpty(),
                    statusReward = r.statusReward?.value.orEmpty(),
                    isVerified = r.source?.code == 12,
                    isOlympiad = isOlympiad,
                    entityType = r.entityType ?: "reward",
                    files = rFiles
                )
            )
        }

        if (achievements.isNotEmpty()) {
            val sorted = achievements.sortedByDescending { it.date }
            _portfolioAchievements.value = sorted
            sessionManager.cachedPortfolioAchievements = sorted
        }

        val diags = diagYears.flatMap { y ->
            val yearLabel = y.learningYear.orEmpty()
            y.independentDiagnosticRating.orEmpty().map { d ->
                val primaryScope = d.ratingClass ?: d.ratingSchool ?: d.ratingRegion
                val mark = primaryScope?.studentResultMarkValue ?: 0
                val maxRes = d.maxResult?.takeIf { it > 0.0 }
                    ?: primaryScope?.diagnosticMaxResult?.toDoubleOrNull()?.takeIf { it > 0.0 }
                    ?: 100.0
                val pct = primaryScope?.studentResult ?: if (maxRes > 0.0 && mark > 0) (mark / maxRes) * 100.0 else 0.0
                PortfolioDiagnosticItem(
                    id = d.workId ?: 0L,
                    learningYear = yearLabel,
                    subject = d.subject.orEmpty().ifBlank { "Диагностика МЦКО" },
                    resultMark = mark,
                    maxResult = maxRes,
                    percent = pct,
                    level = primaryScope?.studentLevel.orEmpty(),
                    classPlace = d.ratingClass?.studentPlace,
                    classBetterThan = d.ratingClass?.diagnosticPercentLowerOthers,
                    schoolPlace = d.ratingSchool?.studentPlace,
                    schoolBetterThan = d.ratingSchool?.diagnosticPercentLowerOthers,
                    regionPlace = d.ratingRegion?.studentPlace,
                    regionBetterThan = d.ratingRegion?.diagnosticPercentLowerOthers,
                    firstPlacePercent = primaryScope?.firstPlaceResult
                )
            }
        }.filter { it.subject.isNotBlank() && (it.id > 0L || it.percent > 0.0 || it.resultMark > 0) }
        if (diags.isNotEmpty()) {
            _portfolioDiagnostics.value = diags
            sessionManager.cachedPortfolioDiagnostics = diags
        }
    }

    suspend fun refreshPortfolio() = withContext(Dispatchers.IO) {
        val rawToken = sessionManager.authToken
        val profileId = sessionManager.profileId.toLongOrNull() ?: 0L
        if (!rawToken.isNullOrBlank() && profileId > 0L) {
            val bearer = if (rawToken.startsWith("Bearer ")) rawToken else "Bearer $rawToken"
            fetchPortfolioInternal(bearer, profileId, _studentProfile.value.contingentGuid)
        }
    }

    suspend fun fetchPortfolioItemDetail(entityType: String, id: Long): PortfolioItemDetailDTO? = withContext(Dispatchers.IO) {
        val rawToken = sessionManager.authToken ?: return@withContext null
        val profileId = sessionManager.profileId.toLongOrNull() ?: 0L
        if (profileId <= 0L) return@withContext null
        val bearer = if (rawToken.startsWith("Bearer ")) rawToken else "Bearer $rawToken"
        try {
            val resp = MeshNetworkClient.portfolioApi.getPortfolioItemDetails(
                token = bearer,
                profileId = profileId,
                entityType = entityType.ifBlank { "study" },
                id = id
            )
            if (resp.isSuccessful) resp.body()?.data else null
        } catch (_: Exception) {
            null
        }
    }

    // ======================== Расширенные региональные / СПО / МЭШ / ЕПГУ API ========================

    suspend fun fetchCollegeStudentCard(): ru.mesh.expressive.data.remote.StudentCardDTO? = withContext(Dispatchers.IO) {
        val token = sessionManager.authToken ?: return@withContext null
        val bearer = if (token.startsWith("Bearer ")) token else "Bearer $token"
        val studentId = sessionManager.studentId.takeIf { it > 0L } ?: return@withContext null
        runCatching {
            val resp = MeshNetworkClient.familyMobileApi.getStudentCard(bearer, studentId = studentId)
            if (resp.isSuccessful) resp.body() else null
        }.getOrNull()
    }

    suspend fun createCollegeStudentCardQr(): ru.mesh.expressive.data.remote.StudentCardQrDTO? = withContext(Dispatchers.IO) {
        val token = sessionManager.authToken ?: return@withContext null
        val bearer = if (token.startsWith("Bearer ")) token else "Bearer $token"
        val studentId = sessionManager.studentId.takeIf { it > 0L } ?: return@withContext null
        runCatching {
            val resp = MeshNetworkClient.familyMobileApi.createStudentCardQr(bearer, studentId = studentId)
            if (resp.isSuccessful) resp.body() else null
        }.getOrNull()
    }

    suspend fun fetchLessonCompilations(
        lessonId: Long,
        date: String? = null
    ): ru.mesh.expressive.data.remote.CompilationsResponseDTO? = withContext(Dispatchers.IO) {
        val token = sessionManager.authToken ?: return@withContext null
        val bearer = if (token.startsWith("Bearer ")) token else "Bearer $token"
        val profileId = sessionManager.profileId.toLongOrNull() ?: 0L
        val region = RegionRegistry.currentRegion
        runCatching {
            val resp = if (region.isCollege) {
                MeshNetworkClient.materialsApi.getProfeducationCompilations(
                    token = bearer,
                    subsystem = region.mesSubsystem,
                    lessonId = lessonId,
                    studentProfileId = profileId,
                    date = date
                )
            } else {
                MeshNetworkClient.materialsApi.getCompilations(
                    token = bearer,
                    subsystem = region.mesSubsystem,
                    lessonId = lessonId,
                    studentProfileId = profileId,
                    date = date
                )
            }
            if (resp.isSuccessful) resp.body() else null
        }.getOrNull()
    }

    suspend fun fetchAdditionalEducationGroups(): com.google.gson.JsonElement? = withContext(Dispatchers.IO) {
        val token = sessionManager.authToken ?: return@withContext null
        val bearer = if (token.startsWith("Bearer ")) token else "Bearer $token"
        val profileId = sessionManager.profileId.toLongOrNull() ?: 0L
        val studentId = sessionManager.studentId.takeIf { it > 0L } ?: return@withContext null
        runCatching {
            val resp = ru.mesh.expressive.data.remote.MeshExtendedNetworkClient.additionalServicesApi
                .getAdditionalEducationGroups(bearer, profileId, RegionRegistry.currentRegion.mesSubsystem, studentId.toString())
            if (resp.isSuccessful) resp.body() else null
        }.getOrNull()
    }

    suspend fun fetchIssuedBooks(): com.google.gson.JsonElement? = withContext(Dispatchers.IO) {
        val token = sessionManager.authToken ?: return@withContext null
        val bearer = if (token.startsWith("Bearer ")) token else "Bearer $token"
        val guid = _studentProfile.value.contingentGuid.takeIf { it.isNotBlank() } ?: return@withContext null
        runCatching {
            val resp = ru.mesh.expressive.data.remote.MeshExtendedNetworkClient.additionalServicesApi
                .getIssuedBooks(bearer, RegionRegistry.currentRegion.mesSubsystem, guid)
            if (resp.isSuccessful) resp.body() else null
        }.getOrNull()
    }

    suspend fun fetchCertificates(limit: Int = 20, offset: Int = 0): com.google.gson.JsonElement? = withContext(Dispatchers.IO) {
        val token = sessionManager.authToken ?: return@withContext null
        val bearer = if (token.startsWith("Bearer ")) token else "Bearer $token"
        val guid = _studentProfile.value.contingentGuid.takeIf { it.isNotBlank() } ?: return@withContext null
        runCatching {
            val resp = ru.mesh.expressive.data.remote.MeshExtendedNetworkClient.additionalServicesApi
                .getCertificates(bearer, guid, limit, offset)
            if (resp.isSuccessful) resp.body() else null
        }.getOrNull()
    }

    suspend fun fetchMessagesFeed(page: Int = 1, npp: Int = 20): com.google.gson.JsonElement? = withContext(Dispatchers.IO) {
        val token = sessionManager.authToken ?: return@withContext null
        val bearer = if (token.startsWith("Bearer ")) token else "Bearer $token"
        runCatching {
            val resp = ru.mesh.expressive.data.remote.MeshExtendedNetworkClient.messagesAndKnowledgeApi
                .getMessagesFeed(bearer, RegionRegistry.currentRegion.mesSubsystem, page, npp)
            if (resp.isSuccessful) resp.body() else null
        }.getOrNull()
    }

    suspend fun fetchEpguRegions(): List<ru.mesh.expressive.data.remote.EpguRegionModelDto> = withContext(Dispatchers.IO) {
        val resp = runCatching { executeGosuslugiWithRefresh { gosuslugiApi.getRegions() } }.getOrNull()
        val list = resp?.body().orEmpty()
        if (list.isNotEmpty()) _epguRegions.value = list
        list
    }

    suspend fun fetchEpguChecklists(): List<ru.mesh.expressive.data.remote.EpguChecklistDto> = withContext(Dispatchers.IO) {
        val sid = sessionManager.epguStudentId?.takeIf { it.isNotBlank() } ?: return@withContext emptyList()
        runCatching {
            val resp = executeGosuslugiWithRefresh { gosuslugiApi.getChecklists(sid) }
            if (resp.isSuccessful) resp.body().orEmpty() else emptyList()
        }.getOrDefault(emptyList())
    }

    suspend fun toggleEpguChecklistTask(
        intervalId: String,
        checklistId: String,
        taskId: String?,
        completed: Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        val sid = sessionManager.epguStudentId?.takeIf { it.isNotBlank() } ?: return@withContext false
        runCatching {
            executeGosuslugiWithRefresh {
                gosuslugiApi.checkChecklistTask(
                    ru.mesh.expressive.data.remote.EpguChecklistCheckRequest(
                        studentId = sid,
                        intervalId = intervalId,
                        checklistId = checklistId,
                        taskId = taskId,
                        completed = completed
                    )
                )
            }.isSuccessful
        }.getOrDefault(false)
    }

    suspend fun sendEpguFeedback(text: String): Boolean = withContext(Dispatchers.IO) {
        if (text.isBlank()) return@withContext false
        runCatching {
            executeGosuslugiWithRefresh {
                gosuslugiApi.sendFeedback(ru.mesh.expressive.data.remote.EpguFeedbackRequest(text = text))
            }.isSuccessful
        }.getOrDefault(false)
    }
}

private val LESSON_SCENARIO_MATERIAL_TYPES = setOf(
    "lesson_template",
    "lesson_template_meeting",
    "lesson_template_thematic",
    "interactive_presentation",
    "composed_document",
    "illustration_abstract",
    "video_lesson",
    "workbook",
    "self_education",
    "spec",
    "game_app",
    "laboratory",
    "laboratory_exercise"
)

private val DIGITAL_TEST_MATERIAL_TYPES = setOf(
    "kim_variant",
    "test_specification",
    "test_spec",
    "test",
    "final_test",
    "functional_grammar_test"
)
