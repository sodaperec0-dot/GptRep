package ru.mesh.expressive.util

import ru.mesh.expressive.data.model.CorePeriodItemDTO
import ru.mesh.expressive.data.model.PeriodScheduleItemDTO
import ru.mesh.expressive.data.model.StudyPeriodOption
import ru.mesh.expressive.data.model.SubjectSummary
import java.text.SimpleDateFormat
import java.util.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

object DateUtils {

    /**
     * Преобразует дату в относительный формат:
     * 0 дней -> "Сегодня, 3 сентября"
     * 1 день -> "Вчера, 2 сентября"
     * 2 дня -> "Позавчера, 1 сентября"
     * > 2 дней -> "31 августа 2026"
     */
    fun formatRelativeDate(isoDateOrDateStr: String?): String {
        if (isoDateOrDateStr.isNullOrBlank()) return ""
        return try {
            val dateOnly = isoDateOrDateStr.substringBefore("T").substringBefore(" ").trim()
            val date = LocalDate.parse(dateOnly)
            val diffDays = ChronoUnit.DAYS.between(date, LocalDate.now())
            val dayMonthFormat = DateTimeFormatter.ofPattern("d MMMM", Locale("ru"))
            val fullFormat = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale("ru"))

            when (diffDays) {
                0L -> "Сегодня, ${date.format(dayMonthFormat)}"
                1L -> "Вчера, ${date.format(dayMonthFormat)}"
                2L -> "Позавчера, ${date.format(dayMonthFormat)}"
                -1L -> "Завтра, ${date.format(dayMonthFormat)}"
                -2L -> "Послезавтра, ${date.format(dayMonthFormat)}"
                else -> date.format(fullFormat)
            }
        } catch (_: Exception) {
            isoDateOrDateStr
        }
    }

    /**
     * Преобразует полную дату со временем в относительный формат без секунд:
     * Например: "Позавчера, 1 сентября в 10:19"
     */
    fun formatRelativeDateTime(isoDateTimeStr: String?): String {
        if (isoDateTimeStr.isNullOrBlank()) return ""
        return try {
            val clean = isoDateTimeStr.trim().replace(' ', 'T')
            // Preserve the server's wall-clock time, validating the date, time and optional offset.
            if ('T' !in clean) {
                LocalDate.parse(clean)
                return formatRelativeDate(clean)
            }
            val local = runCatching { java.time.OffsetDateTime.parse(clean).toLocalDateTime() }
                .getOrElse { java.time.LocalDateTime.parse(clean) }
            "${formatRelativeDate(local.toLocalDate().toString())} в ${local.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm"))}"
        } catch (_: Exception) {
            isoDateTimeStr
        }
    }

    /**
     * Форматирует дату фиксации оценки с точкой в читаемый русский вид (например: "28 сентября" или "28 сентября 2026").
     */
    fun formatPointDate(isoDateStr: String?): String {
        if (isoDateStr.isNullOrBlank()) return ""
        return try {
            val clean = isoDateStr.substringBefore("T").substringBefore(" ").trim()
            val date = LocalDate.parse(clean)
            val pattern = if (date.year == LocalDate.now().year) "d MMMM" else "d MMMM yyyy"
            date.format(DateTimeFormatter.ofPattern(pattern, Locale("ru")))
        } catch (_: Exception) {
            isoDateStr
        }
    }

    fun getAcademicStartYear(now: Calendar = Calendar.getInstance()): Int {
        val year = now.get(Calendar.YEAR)
        val month = now.get(Calendar.MONTH) // 0-based (7 = August)
        return if (month >= Calendar.AUGUST) year else year - 1
    }

    private val paWordRegex = Regex("(^|\\s|\\()па(\\)|\\s|$)", RegexOption.IGNORE_CASE)
    private val isoDateRegex = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private val ruFullDateRegex = Regex("^\\d{2}\\.\\d{2}\\.\\d{4}$")
    private val ruShortDateRegex = Regex("^\\d{1,2}\\.\\d{1,2}$")

    fun shortenPeriodTitle(title: String): String {
        val trimmed = title.trim()
        if (trimmed.equals("Промежуточная аттестация", ignoreCase = true) ||
            trimmed.equals("Промежуточная аттестация (ПА)", ignoreCase = true) ||
            trimmed.equals("ПА", ignoreCase = true)
        ) {
            return "ПА"
        }
        return trimmed
            .replace(" промежуточная аттестация", " ПА", ignoreCase = true)
            .replace("Промежуточная аттестация", "ПА", ignoreCase = true)
            .replace(" аттестационный период", " АП", ignoreCase = true)
            .replace("Аттестационный период", "АП", ignoreCase = true)
            .replace(" четверть", " четв.", ignoreCase = true)
            .replace(" полугодие", " полуг.", ignoreCase = true)
            .replace(" семестр", " сем.", ignoreCase = true)
            .replace(" триместр", " трим.", ignoreCase = true)
            .replace(" модуль", " мод.", ignoreCase = true)
            .replace(" период", " пер.", ignoreCase = true)
    }

    private fun isNonStudyScheduleTitle(title: String): Boolean {
        return title.contains("каникул", ignoreCase = true) ||
            title.contains("праздн", ignoreCase = true) ||
            title.contains("выходн", ignoreCase = true)
    }

    internal fun isRecognizedPeriodTitle(title: String): Boolean {
        if (title.isBlank() || isNonStudyScheduleTitle(title)) return false
        return title.contains("четверть", ignoreCase = true) ||
            title.contains("полугодие", ignoreCase = true) ||
            title.contains("семестр", ignoreCase = true) ||
            title.contains("триместр", ignoreCase = true) ||
            title.contains("модуль", ignoreCase = true) ||
            title.contains("промежуточн", ignoreCase = true) ||
            title.contains("аттестац", ignoreCase = true) ||
            title.contains("период", ignoreCase = true) ||
            paWordRegex.containsMatchIn(title)
    }

    internal fun normalizePeriodDate(rawDate: String?, academicStartYear: Int): String {
        val clean = rawDate?.substringBefore("T")?.substringBefore(" ")?.trim().orEmpty()
        if (clean.isBlank()) return ""
        val normalized = when {
            isoDateRegex.matches(clean) -> clean
            ruFullDateRegex.matches(clean) -> {
                val parts = clean.split(".")
                "${parts[2]}-${parts[1]}-${parts[0]}"
            }
            ruShortDateRegex.matches(clean) -> {
                val parts = clean.split(".")
                val day = parts[0].padStart(2, '0')
                val rawMonth = parts[1]
                // При числовой сериализации на бэкенде "28.10" превращается в "28.1"
                val month = if (rawMonth == "1") "10" else rawMonth.padStart(2, '0')
                val monthInt = month.toIntOrNull() ?: 9
                val year = if (monthInt >= 8) academicStartYear else academicStartYear + 1
                "$year-$month-$day"
            }
            else -> ""
        }
        return runCatching { LocalDate.parse(normalized).toString() }.getOrDefault("")
    }

    private fun buildFallbackPeriods(mode: String, startYear: Int, today: String): List<StudyPeriodOption> {
        val nextYear = startYear + 1
        val raw = when (mode) {
            "SEMESTERS" -> listOf(
                StudyPeriodOption("sem_1", "1 полугодие", "1 полуг.", "$startYear-09-01", "$startYear-12-30", false),
                StudyPeriodOption("sem_2", "2 полугодие", "2 полуг.", "$nextYear-01-11", "$nextYear-05-31", false)
            )
            "TRIMESTERS" -> listOf(
                StudyPeriodOption("trim_1", "1 триместр", "1 трим.", "$startYear-09-01", "$startYear-11-20", false),
                StudyPeriodOption("trim_2", "2 триместр", "2 трим.", "$startYear-11-21", "$nextYear-02-20", false),
                StudyPeriodOption("trim_3", "3 триместр", "3 трим.", "$nextYear-02-21", "$nextYear-05-31", false)
            )
            "MODULES" -> listOf(
                StudyPeriodOption("mod_1", "1 модуль", "1 мод.", "$startYear-09-01", "$startYear-10-04", false),
                StudyPeriodOption("mod_2", "2 модуль", "2 мод.", "$startYear-10-12", "$startYear-11-15", false),
                StudyPeriodOption("mod_3", "3 модуль", "3 мод.", "$startYear-11-23", "$startYear-12-30", false),
                StudyPeriodOption("mod_4", "4 модуль", "4 мод.", "$nextYear-01-11", "$nextYear-02-21", false),
                StudyPeriodOption("mod_5", "5 модуль", "5 мод.", "$nextYear-03-01", "$nextYear-04-11", false),
                StudyPeriodOption("mod_6", "6 модуль", "6 мод.", "$nextYear-04-19", "$nextYear-05-31", false)
            )
            else -> listOf(
                StudyPeriodOption("q_1", "1 четверть", "1 четв.", "$startYear-09-01", "$startYear-10-23", false),
                StudyPeriodOption("q_2", "2 четверть", "2 четв.", "$startYear-11-04", "$startYear-12-30", false),
                StudyPeriodOption("q_3", "3 четверть", "3 четв.", "$nextYear-01-11", "$nextYear-03-12", false),
                StudyPeriodOption("q_4", "4 четверть", "4 четв.", "$nextYear-03-22", "$nextYear-05-31", false)
            )
        }
        return markCurrentPeriod(raw, today)
    }

    private fun markCurrentPeriod(periods: List<StudyPeriodOption>, today: String): List<StudyPeriodOption> {
        if (periods.isEmpty()) return emptyList()
        val withCurrent = periods.map { p ->
            val isCur = isoDateRegex.matches(p.startDate) &&
                isoDateRegex.matches(p.endDate) &&
                today in p.startDate..p.endDate
            p.copy(isCurrent = isCur)
        }
        if (withCurrent.any { it.isCurrent }) return withCurrent

        // Логика getClosestLearningPeriod из официального клиента МЭШ:
        // на каникулах/между периодами выбираем период с минимальной |end_date - today|
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val todayMs = runCatching { sdf.parse(today)?.time }.getOrNull()
        val closest = if (todayMs != null) {
            withCurrent
                .filter { isoDateRegex.matches(it.endDate) }
                .minByOrNull { p ->
                    val endMs = runCatching { sdf.parse(p.endDate)?.time }.getOrNull() ?: Long.MAX_VALUE
                    kotlin.math.abs(endMs - todayMs)
                }
        } else null

        val chosen = closest
            ?: withCurrent.firstOrNull { isoDateRegex.matches(it.startDate) && it.startDate > today }
            ?: withCurrent.lastOrNull { isoDateRegex.matches(it.startDate) }
            ?: withCurrent.last()
        return withCurrent.map { if (it.id == chosen.id) it.copy(isCurrent = true) else it }
    }

    /**
     * Вычисляет список учебных периодов (четверти / триместры / полугодия / модули / ПА).
     * В режиме AUTO:
     *  1) приоритетно берет реальные учебные периоды школы из /core/family/v1/periods_schedules (!is_vacation);
     *  2) если их нет — берет аттестационные периоды из subjectSummaries.periods (/subject_marks/short);
     *  3) затем календарь periodsSchedules (/periods_schedules);
     *  4) fallback по номеру класса (10-11 классы -> полугодия, остальные -> четверти).
     */
    fun resolveStudyPeriods(
        periodsSchedules: List<PeriodScheduleItemDTO>,
        subjectSummaries: List<SubjectSummary>,
        periodMode: String = "AUTO",
        className: String = "",
        todayOverride: String? = null,
        corePeriods: List<CorePeriodItemDTO> = emptyList()
    ): List<StudyPeriodOption> {
        val today = todayOverride?.takeIf { isoDateRegex.matches(it) }
            ?: SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        val startYear = getAcademicStartYear()

        // 0. Реальные периоды школы из core/family/v1/periods_schedules (исключая каникулы)
        val coreOptions = corePeriods
            .filter { it.isVacation != true }
            .mapNotNull { p ->
                val title = (p.name as String?)?.trim().orEmpty()
                if (title.isBlank() || isNonStudyScheduleTitle(title)) return@mapNotNull null
                val start = normalizePeriodDate(p.beginDate as String?, startYear)
                val end = normalizePeriodDate(p.endDate as String?, startYear)
                StudyPeriodOption(
                    id = p.id?.toString() ?: title,
                    title = title,
                    shortTitle = shortenPeriodTitle(title),
                    startDate = start,
                    endDate = end,
                    isCurrent = false
                )
            }
            .distinctBy { it.title }
            .sortedBy { it.startDate.ifBlank { "9999-12-31" } }

        // 1. Аттестационные периоды напрямую из /subject_marks/short
        val fromSubjects = linkedMapOf<String, Pair<String, String>>()
        val periodSubjectCounts = linkedMapOf<String, Int>()
        subjectSummaries.forEach { subj ->
            val seenTitlesForSubj = hashSetOf<String>()
            subj.periods.orEmpty().forEach { p ->
                val title = (p.title as String?)?.trim().orEmpty()
                val start = normalizePeriodDate(p.startDate as String?, startYear)
                val end = normalizePeriodDate(p.endDate as String?, startYear)
                val isValidPeriod = title.isNotBlank() &&
                    !isNonStudyScheduleTitle(title) &&
                    (isRecognizedPeriodTitle(title) || (start.isNotBlank() && end.isNotBlank()))
                if (isValidPeriod) {
                    if (seenTitlesForSubj.add(title)) {
                        periodSubjectCounts[title] = (periodSubjectCounts[title] ?: 0) + 1
                    }
                    val existing = fromSubjects[title]
                    if (existing == null) {
                        fromSubjects[title] = start to end
                    } else {
                        val minStart = when {
                            existing.first.isBlank() -> start
                            start.isBlank() -> existing.first
                            else -> minOf(existing.first, start)
                        }
                        val maxEnd = when {
                            existing.second.isBlank() -> end
                            end.isBlank() -> existing.second
                            else -> maxOf(existing.second, end)
                        }
                        fromSubjects[title] = minStart to maxEnd
                    }
                }
            }
        }

        if (periodMode != "AUTO") {
            val modeKeyword = when (periodMode) {
                "QUARTERS" -> "четверт"
                "TRIMESTERS" -> "триместр"
                "SEMESTERS" -> "полугод"
                "MODULES" -> "модул"
                else -> null
            }
            val matchingCore = if (modeKeyword != null) {
                coreOptions.filter { it.title.lowercase().contains(modeKeyword) }
            } else emptyList()
            val matchingReal = if (modeKeyword != null) {
                fromSubjects.filterKeys { it.lowercase().contains(modeKeyword) }
            } else emptyMap()
            if (matchingReal.isNotEmpty()) {
                val coreByTitle = matchingCore.associateBy { it.title.lowercase() }
                val sorted = matchingReal.map { (title, range) ->
                    val coreMatch = coreByTitle[title.lowercase()]
                    StudyPeriodOption(
                        id = coreMatch?.id ?: title,
                        title = title,
                        shortTitle = shortenPeriodTitle(title),
                        startDate = range.first.ifBlank { coreMatch?.startDate.orEmpty() },
                        endDate = range.second.ifBlank { coreMatch?.endDate.orEmpty() },
                        isCurrent = false
                    )
                }.sortedBy { it.startDate.ifBlank { "9999-12-31" } }
                return markCurrentPeriod(sorted, today)
            }
            if (matchingCore.isNotEmpty()) {
                return markCurrentPeriod(matchingCore, today)
            }
            return buildFallbackPeriods(periodMode, startYear, today)
        }

        if (fromSubjects.isNotEmpty()) {
            // Если школа отдаёт смешанные типы периодов (напр. часть предметов по четвертям/триместрам/полугодиям),
            // оставляем доминирующую систему (плюс ПА), чтобы в селекторе не слипались разные шкалы.
            val systemKeywords = listOf("четверт", "триместр", "полугод", "модул")
            val presentSystems = systemKeywords.filter { kw ->
                fromSubjects.keys.any { it.lowercase().contains(kw) }
            }
            val filteredSubjects = if (presentSystems.size > 1) {
                val dominantKeyword = presentSystems.maxByOrNull { kw ->
                    fromSubjects.keys
                        .filter { it.lowercase().contains(kw) }
                        .maxOf { periodSubjectCounts[it] ?: 1 }
                }
                val droppedKeywords = presentSystems.filter { it != dominantKeyword }
                fromSubjects.filterKeys { key ->
                    val low = key.lowercase()
                    droppedKeywords.none { kw -> low.contains(kw) }
                }
            } else {
                fromSubjects
            }

            val coreByTitle = coreOptions.associateBy { it.title.lowercase() }
            val sorted = filteredSubjects.map { (title, range) ->
                val coreMatch = coreByTitle[title.lowercase()]
                StudyPeriodOption(
                    id = coreMatch?.id ?: title,
                    title = title,
                    shortTitle = shortenPeriodTitle(title),
                    startDate = range.first.ifBlank { coreMatch?.startDate.orEmpty() },
                    endDate = range.second.ifBlank { coreMatch?.endDate.orEmpty() },
                    isCurrent = false
                )
            }.sortedBy { it.startDate.ifBlank { "9999-12-31" } }
            return markCurrentPeriod(sorted, today)
        }

        if (coreOptions.isNotEmpty()) {
            return markCurrentPeriod(coreOptions, today)
        }

        // 2. Периоды из /periods_schedules (включая полугодия и модули)
        val groups = mutableMapOf<String, MutableList<String>>()
        periodsSchedules.forEach { item ->
            val t = (item.title as String?)?.trim().orEmpty()
            val d = normalizePeriodDate(item.date as String?, startYear)
            if (isRecognizedPeriodTitle(t) && d.isNotBlank()) {
                groups.getOrPut(t) { mutableListOf() }.add(d)
            }
        }
        if (groups.isNotEmpty()) {
            val sorted = groups.map { (title, dates) ->
                val start = dates.minOrNull() ?: ""
                val end = dates.maxOrNull() ?: ""
                StudyPeriodOption(
                    id = title,
                    title = title,
                    shortTitle = shortenPeriodTitle(title),
                    startDate = start,
                    endDate = end,
                    isCurrent = false
                )
            }.sortedBy { it.startDate.ifBlank { "9999-12-31" } }
            return markCurrentPeriod(sorted, today)
        }

        // 3. Умный fallback по классу (10-11 классы в МЭШ обычно на полугодиях)
        val gradeNum = Regex("^(\\d+)").find((className as String?)?.trim().orEmpty())?.groupValues?.getOrNull(1)?.toIntOrNull()
        val fallbackMode = if (gradeNum != null && gradeNum >= 10) "SEMESTERS" else "QUARTERS"
        return buildFallbackPeriods(fallbackMode, startYear, today)
    }

    /**
     * Возвращает начальную дату учебного года в формате YYYY-08-01
     */
    fun getAcademicYearStart(): String {
        val cal = Calendar.getInstance()
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        return if (month >= 8) "$year-08-01" else "${year - 1}-08-01"
    }

    /**
     * Возвращает конечную дату учебного года в формате YYYY-06-30
     */
    fun getAcademicYearEnd(): String {
        val cal = Calendar.getInstance()
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        return if (month >= 8) "${year + 1}-06-30" else "$year-06-30"
    }

    /**
     * Возвращает строковую метку учебного года, например "2026 / 2027"
     */
    fun getAcademicYearLabel(): String {
        val cal = Calendar.getInstance()
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        return if (month >= 8) "$year / ${year + 1}" else "${year - 1} / $year"
    }
}
