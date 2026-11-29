package ru.mesh.expressive.util

import ru.mesh.expressive.data.model.LessonScheduleItem
import ru.mesh.expressive.data.model.PersonalNoteTarget
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal fun nextStudyReminder(
    target: PersonalNoteTarget,
    lessons: Iterable<LessonScheduleItem>,
    now: Instant = Instant.now(),
    zone: ZoneId = ZoneId.systemDefault()
): Long? {
    return lessons.asSequence()
        .filter {
            !it.isCanceled && if (target.subjectId > 0 && it.subjectId > 0) target.subjectId == it.subjectId
            else target.subject.equals(it.subject, ignoreCase = true)
        }
        .mapNotNull { lesson ->
            val date = runCatching { LocalDate.parse(lesson.date.substringBefore('T')) }.getOrNull()
            val time = parseLessonTime(lesson.startTime)
            if (date != null && time != null) date.atTime(time).atZone(zone).toInstant() else null
        }
        .filter { it.isAfter(now) }
        .minOrNull()
        ?.minusSeconds(15 * 60L)
        ?.coerceAtLeast(now)
        ?.toEpochMilli()
}
