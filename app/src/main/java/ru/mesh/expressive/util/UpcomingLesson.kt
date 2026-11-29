package ru.mesh.expressive.util

import ru.mesh.expressive.data.model.LessonScheduleItem
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val shortLessonTime = DateTimeFormatter.ofPattern("H:mm")

internal fun parseLessonTime(value: String): LocalTime? =
    runCatching { LocalTime.parse(value) }.getOrNull()
        ?: runCatching { LocalTime.parse(value, shortLessonTime) }.getOrNull()

internal fun LessonScheduleItem.inProgressAt(now: LocalTime): Boolean {
    if (isCanceled) return false
    val start = parseLessonTime(startTime) ?: return isOngoing
    val end = parseLessonTime(endTime) ?: return isOngoing
    return now >= start && now < end
}

internal fun LessonScheduleItem.roomLabel(): String =
    if (room.isBlank() || room.startsWith("каб", ignoreCase = true)) room else "Каб. $room"

internal data class UpcomingLesson(val label: String, val lesson: LessonScheduleItem)

internal fun upcomingLesson(
    today: List<LessonScheduleItem>,
    tomorrow: List<LessonScheduleItem>,
    now: LocalTime
): UpcomingLesson? {
    val active = today.filterNot { it.isCanceled }.sortedBy { parseLessonTime(it.startTime) ?: LocalTime.MAX }
    active.firstOrNull { it.inProgressAt(now) }?.let { return UpcomingLesson("Сейчас идёт", it) }
    active.firstOrNull {
        val start = parseLessonTime(it.startTime)
        start != null && start > now
    }?.let { return UpcomingLesson("Следующий урок", it) }
    return tomorrow.filterNot { it.isCanceled }
        .minWithOrNull(compareBy<LessonScheduleItem> { parseLessonTime(it.startTime) ?: LocalTime.MAX }.thenBy { it.lessonNumber })
        ?.let { UpcomingLesson("Первый урок завтра", it) }
}
