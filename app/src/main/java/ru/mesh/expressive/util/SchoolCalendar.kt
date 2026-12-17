package ru.mesh.expressive.util

import ru.mesh.expressive.data.model.LessonScheduleItem
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime

internal typealias DiarySchedule = Map<String, List<LessonScheduleItem>>

internal fun DiarySchedule.lessonsOn(day: LocalDate, hideExtra: Boolean = false): List<LessonScheduleItem> {
    val date = day.toString()
    return get(date).orEmpty().filter {
        (it.date.isBlank() || it.date.substringBefore('T') == date) && (!hideExtra || !it.isExtraActivity)
    }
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
    if (today.toString() !in week) return today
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
