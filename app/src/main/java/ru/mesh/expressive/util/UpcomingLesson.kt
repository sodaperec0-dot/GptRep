package ru.mesh.expressive.util

import ru.mesh.expressive.data.model.LessonScheduleItem
import ru.mesh.expressive.data.model.EventCalendarItemDTO
import java.time.Duration
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

private val shortLessonTime = DateTimeFormatter.ofPattern("H:mm").withResolverStyle(ResolverStyle.STRICT)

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

internal data class SchoolCountdown(val lesson: LessonScheduleItem, val remainingSeconds: Long, val durationSeconds: Long, val duringLesson: Boolean) {
    val bellTime get() = if (duringLesson) lesson.endTime else lesson.startTime
    val label get() = if (duringLesson) "До конца урока" else "До конца перемены"
}

internal data class LessonSlot(val lesson: LessonScheduleItem, val start: LocalTime, val end: LocalTime)

internal fun LessonScheduleItem.schoolSlot(): LessonSlot? {
    if (isCanceled || isExtraActivity) return null
    val start = parseLessonTime(startTime) ?: return null
    val end = parseLessonTime(endTime) ?: return null
    return LessonSlot(this, start, end).takeIf { start < end }
}

internal fun schoolCountdown(lessons: List<LessonScheduleItem>, now: LocalTime): SchoolCountdown? {
    val slots = lessons.mapNotNull { it.schoolSlot() }
    val active = slots.filter { (_, start, end) -> now >= start && now < end }.minByOrNull { it.end }
    if (active != null) {
        val left = Duration.between(now, active.end)
        return SchoolCountdown(active.lesson, left.seconds + (if (left.nano > 0) 1 else 0),
            Duration.between(active.start, active.end).seconds, true)
    }
    val previousEnd = slots.map { it.end }.filter { it <= now }.maxOrNull() ?: return null
    val next = slots.filter { (_, start, _) -> start > now }.minByOrNull { it.start } ?: return null
    val remaining = Duration.between(now, next.start)
    return SchoolCountdown(next.lesson, remaining.seconds + (if (remaining.nano > 0) 1 else 0), Duration.between(previousEnd, next.start).seconds, false)
}

internal fun replacementOriginal(event: EventCalendarItemDTO, events: List<EventCalendarItemDTO>): EventCalendarItemDTO? {
    val group = event.groupId ?: return null
    if (!event.isReplacement || event.source.isNullOrBlank() || event.startAt.isNullOrBlank() || event.finishAt.isNullOrBlank()) return null
    return events.singleOrNull {
        it.id != event.id && it.cancelled == true && it.groupId == group &&
            it.source == event.source && it.startAt == event.startAt && it.finishAt == event.finishAt
    }
}

private fun LessonScheduleItem.hasUsableInterval(): Boolean {
    val start = parseLessonTime(startTime)
    val end = parseLessonTime(endTime)
    return start == null || end == null || start < end
}

internal fun upcomingLesson(
    today: List<LessonScheduleItem>,
    tomorrow: List<LessonScheduleItem>,
    now: LocalTime
): UpcomingLesson? {
    val active = today.filter { !it.isCanceled && it.hasUsableInterval() }.sortedBy { parseLessonTime(it.startTime) ?: LocalTime.MAX }
    active.firstOrNull { it.inProgressAt(now) }?.let { return UpcomingLesson("Сейчас идёт", it) }
    active.firstOrNull {
        val start = parseLessonTime(it.startTime)
        start != null && start > now
    }?.let { return UpcomingLesson("Следующий урок", it) }
    return tomorrow.filter { !it.isCanceled && it.hasUsableInterval() }
        .minWithOrNull(compareBy<LessonScheduleItem> { parseLessonTime(it.startTime) ?: LocalTime.MAX }.thenBy { it.lessonNumber })
        ?.let { UpcomingLesson("Первый урок завтра", it) }
}

internal fun currentLessonBreak(lessons: List<LessonScheduleItem>, now: LocalTime) =
    schoolCountdown(lessons, now)?.takeUnless { it.duringLesson }
