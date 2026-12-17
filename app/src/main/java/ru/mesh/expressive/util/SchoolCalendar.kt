package ru.mesh.expressive.util

import ru.mesh.expressive.data.model.LessonScheduleItem
import ru.mesh.expressive.ui.viewmodel.DashboardDay
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime

internal typealias DiarySchedule = Map<String, List<LessonScheduleItem>>

private fun LessonScheduleItem.matchesDay(key: String) =
    date.isBlank() || date.substringBefore('T') == key

/** A stored timestamp cannot replace a missing day or rows belonging to another date. */
internal fun DiarySchedule.hasDayData(day: LocalDate): Boolean {
    val key = day.toString()
    return get(key)?.all { it.matchesDay(key) } == true
}

internal fun DiarySchedule.lessonsOn(day: LocalDate, hideExtra: Boolean = false): List<LessonScheduleItem> {
    val key = day.toString()
    return get(key).orEmpty().filter { it.matchesDay(key) && (!hideExtra || !it.isExtraActivity) }
}

/** A cached server flag may outlive the bell or refer to yesterday. */
internal fun LessonScheduleItem.runningFraction(day: LocalDate, now: LocalDateTime): Float? {
    if (isCanceled || day != now.toLocalDate() || (date.isNotBlank() && date.substringBefore('T') != day.toString())) return null
    val start = parseLessonTime(startTime) ?: return null
    val end = parseLessonTime(endTime) ?: return null
    val time = now.toLocalTime()
    if (time < start || time >= end) return null
    return (time.toNanoOfDay() - start.toNanoOfDay()).toFloat() / (end.toNanoOfDay() - start.toNanoOfDay())
}

internal fun Int.lessonCountLabel(): String = when {
    this % 100 in 11..14 -> "$this уроков"
    this % 10 == 1 -> "$this урок"
    this % 10 in 2..4 -> "$this урока"
    else -> "$this уроков"
}

internal data class DayAgenda(
    val lessons: List<LessonScheduleItem>,
    val focus: LessonScheduleItem?,
    val following: LessonScheduleItem?,
    val lastBell: java.time.LocalTime?
) {
    val replacements get() = lessons.count { it.isReplacement }
}

/** The clock, the teacher's replacement and the destination all refer to the same actual row. */
internal fun dayAgenda(
    rows: List<LessonScheduleItem>, now: java.time.LocalDateTime, timer: SchoolCountdown?
): DayAgenda {
    val lessons = rows.filterNot { it.isCanceled || it.isExtraActivity }
        .filter { it.date.isBlank() || it.date.substringBefore('T') == now.toLocalDate().toString() }
        .sortedWith(compareBy<LessonScheduleItem> { parseLessonTime(it.startTime) ?: java.time.LocalTime.MAX }
            .thenBy { it.lessonNumber })
    val timed = lessons.mapNotNull { it.schoolSlot() }
    val current = timer?.let { value -> timed.firstOrNull { it.lesson == value.lesson } }
    val focus = current?.lesson ?: timed.firstOrNull { it.end > now.toLocalTime() }?.lesson
    val following = if (current != null && timer.duringLesson) {
        timed.firstOrNull { it.start >= current.end }?.lesson
    } else null
    val end = if (timed.size == lessons.size) timed.maxOfOrNull { it.end } else null
    return DayAgenda(lessons, focus, following, end)
}

internal fun nextLessonDate(today: LocalDate, week: DiarySchedule): LocalDate =
    nextKnownDay(today, week.filter { (day, lessons) ->
        lessons.any {
            !it.isCanceled && !it.isExtraActivity && (it.date.isBlank() || it.date.substringBefore('T') == day)
        }
    }.keys)

internal fun scheduleWeek(date: LocalDate): List<LocalDate> {
    val monday = date.with(DayOfWeek.MONDAY)
    return List(7) { monday.plusDays(it.toLong()) }
}

/** Persist an absolute date for an explicit selection. Auto mode follows actual lessons, even on Sundays. */
internal fun selectedScheduleDate(
    now: LocalDateTime, week: DiarySchedule, hideExtra: Boolean, pinned: String?
): LocalDate {
    pinned?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.let { return it }
    val today = now.toLocalDate()
    if (!week.hasDayData(today)) return today
    val visible = week.lessonsOn(today, hideExtra)
    val active = visible.filterNot { it.isCanceled }
    if (visible.isNotEmpty() && active.isEmpty()) return today
    if (active.any { lesson ->
        val end = parseLessonTime(lesson.endTime)
        end == null || end > now.toLocalTime()
    }) return today
    val next = nextLessonDate(today, week)
    return if (week.lessonsOn(next, true).any { !it.isCanceled }) next else today
}

internal data class DatedLesson(val day: LocalDate, val upcoming: UpcomingLesson)

/** Pick a date from the schedule itself. Display text is never used to route a click. */
internal fun DiarySchedule.upcomingAt(now: LocalDateTime, hideExtra: Boolean): DatedLesson? {
    val today = now.toLocalDate()
    val current = upcomingLesson(lessonsOn(today, hideExtra), emptyList(), now.toLocalTime())
    if (current != null) return DatedLesson(today, current)
    val future = keys.asSequence().filter { it > today.toString() && !get(it).isNullOrEmpty() }
        .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.sorted()
    for (day in future) {
        val next = upcomingLesson(emptyList(), lessonsOn(day, hideExtra), now.toLocalTime()) ?: continue
        val label = if (day == today.plusDays(1)) next.label
            else "Следующий урок · " + day.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM"))
        return DatedLesson(day, next.copy(label = label))
    }
    return null
}

internal fun DiarySchedule.countdownAt(time: LocalDateTime): SchoolCountdown? =
    schoolCountdown(lessonsOn(time.toLocalDate(), hideExtra = true), time.toLocalTime())

internal fun restoredHomeDay(today: LocalDate, saved: String?): DashboardDay? {
    if (saved?.substringBefore('/') != today.toString()) return null
    return DashboardDay.entries.firstOrNull { it.name == saved.substringAfter('/') }
}

internal fun dashboardSelection(
    now: LocalDateTime, week: DiarySchedule, selected: DashboardDay?
): DashboardDay {
    val today = now.toLocalDate()
    val tomorrow = today.plusDays(1)
    if (selected == DashboardDay.NEXT && nextLessonDate(today, week) == tomorrow) return DashboardDay.TOMORROW
    if (selected != null) return selected
    return when (selectedScheduleDate(now, week, hideExtra = false, pinned = null)) {
        today -> DashboardDay.TODAY
        tomorrow -> DashboardDay.TOMORROW
        else -> DashboardDay.NEXT
    }
}
