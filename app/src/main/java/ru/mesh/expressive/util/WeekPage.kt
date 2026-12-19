package ru.mesh.expressive.util

import ru.mesh.expressive.data.model.LessonScheduleItem
import java.time.LocalDate

internal data class ScheduleTarget(val date: LocalDate, val week: Boolean = false) {
    /** A direct link opens the advertised view without replacing a saved week preference. */
    fun mode(preference: Int) = when {
        week -> 2
        preference == 2 -> 1
        else -> preference
    }
}

internal data class ScheduleDay(
    val date: LocalDate,
    val lessons: List<LessonScheduleItem>,
    val known: Boolean,
    val filtered: Boolean
) {
    val cancelled = lessons.count { it.isCanceled }
    val replacements = lessons.count { it.isReplacement && !it.isCanceled }
    val lastBell = lessons.lastLessonEnd()
    val lessonCount: Int = lessons.size - cancelled

    fun description(loading: Boolean): String = when {
        lessons.isNotEmpty() -> listOfNotNull(
            lessonCount.lessonCountLabel(), lastBell?.let { "до $it" },
            "отменено $cancelled".takeIf { cancelled > 0 }
        ).joinToString(" · ")
        filtered -> "Занятия скрыты фильтром"
        known -> "Занятий нет"
        loading -> "Загружаем расписание…"
        else -> "Расписание ещё не загружено"
    }
}

internal fun DiarySchedule.weekPage(
    selected: LocalDate, today: LocalDate, covered: Set<String>,
    hideEmpty: Boolean, hideExtra: Boolean, timeline: Boolean
): List<ScheduleDay> {
    val allDays = scheduleWeek(selected).map { date ->
        val rows = lessonsOn(date)
        val known = date.toString() in covered && hasDayData(date)
        val visible = if (hideExtra) rows.filterNot { it.isExtraActivity } else rows
        val sorted = if (timeline) visible.sortedWith(
            compareBy<LessonScheduleItem> { parseLessonTime(it.startTime) ?: java.time.LocalTime.MAX }
                .thenBy { it.lessonNumber }
        ) else visible
        ScheduleDay(date, sorted, known, rows.isNotEmpty() && visible.isEmpty())
    }
    if (!hideEmpty) return allDays
    // Keep all 7 days on completely empty holiday weeks (e.g. New Year break) so the week strip never collapses to Monday only.
    val entireWeekKnownAndFree = allDays.all { it.known && it.lessons.isEmpty() && !it.filtered }
    if (entireWeekKnownAndFree) return allDays
    return allDays.filter { day ->
        !(day.known && day.lessons.isEmpty() && !day.filtered && day.date != selected && day.date != today)
    }
}
