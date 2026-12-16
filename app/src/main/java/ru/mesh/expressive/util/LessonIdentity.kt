package ru.mesh.expressive.util

import ru.mesh.expressive.data.model.HomeworkItem
import ru.mesh.expressive.data.model.LessonScheduleItem
import java.time.LocalDate

/** Calendar fallback keys such as ev_3_2026-12-16 contain a bell number, never a server ID. */
internal fun LessonScheduleItem.remoteLessonId(): Long? =
    id.toLongOrNull()?.takeIf { it > 0L && id == it.toString() }

internal fun resolveHomeworkLesson(
    homework: HomeworkItem,
    week: Map<String, List<LessonScheduleItem>>
): Long? {
    homework.lessonId?.takeIf { it > 0L }?.let { return it }
    val day = homework.rawTargetDate.ifBlank { homework.rawDueDate }.substringBefore('T')
    if (runCatching { LocalDate.parse(day) }.isFailure || homework.subject.isBlank()) return null
    val candidates = week[day].orEmpty().filter {
        !it.isCanceled && it.date.substringBefore('T') == day &&
            it.subject.trim().equals(homework.subject.trim(), ignoreCase = true) &&
            (it.subjectId <= 0L || homework.subjectId <= 0L || it.subjectId == homework.subjectId)
    }
    val exact = candidates.filter {
        !it.homework.isNullOrBlank() && it.homework.trim() == homework.description.trim()
    }
    val match = exact.singleOrNull() ?: candidates.singleOrNull()?.takeIf { it.homework.isNullOrBlank() }
    return match?.remoteLessonId()
}
