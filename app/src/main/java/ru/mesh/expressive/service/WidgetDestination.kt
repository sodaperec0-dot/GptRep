package ru.mesh.expressive.service

import ru.mesh.expressive.data.model.LessonScheduleItem
import ru.mesh.expressive.util.DiarySchedule
import ru.mesh.expressive.util.SchoolCountdown
import ru.mesh.expressive.util.inProgressAt
import ru.mesh.expressive.util.roomLabel
import ru.mesh.expressive.util.schoolCountdown
import ru.mesh.expressive.util.upcomingLesson
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalTime
import java.util.Base64

internal fun lessonKey(owner: String?, lesson: LessonScheduleItem): String {
    if (owner.isNullOrBlank() || lesson.isCanceled || lesson.date.isBlank()) return ""
    val identity = listOf(owner, lesson.id, lesson.date, lesson.startTime, lesson.subject).joinToString("\u0000")
    return Base64.getUrlEncoder().withoutPadding().encodeToString(
        MessageDigest.getInstance("SHA-256").digest(identity.toByteArray())
    )
}

internal fun findWidgetLesson(owner: String?, key: String, schedule: DiarySchedule): LessonScheduleItem? {
    if (owner.isNullOrBlank() || key.length != 43) return null
    return schedule.asSequence().flatMap { (date, lessons) ->
        lessons.asSequence().filter { lesson ->
            lesson.date.substringBefore('T') == date && lessonKey(owner, lesson) == key &&
                runCatching { LocalDate.parse(date) }.isSuccess
        }
    }.singleOrNull()
}

internal data class TimerWidgetMoment(
    val timer: SchoolCountdown?, val lesson: LessonScheduleItem?, val duringLesson: Boolean
) {
    fun detail(privateMode: Boolean, showRoom: Boolean): String = when {
        lesson == null -> ""
        duringLesson && privateMode -> "До ${lesson.endTime}"
        duringLesson -> "${lesson.subject} · до ${lesson.endTime}"
        privateMode || timer == null -> "Начало в ${lesson.startTime}"
        else -> listOfNotNull(lesson.startTime, lesson.subject, lesson.roomLabel().takeIf { showRoom })
            .filter(String::isNotBlank).joinToString(" · ")
    }
}

internal fun timerWidgetMoment(lessons: List<LessonScheduleItem>, time: LocalTime): TimerWidgetMoment {
    val timer = schoolCountdown(lessons, time)
    val target = timer?.lesson ?: upcomingLesson(lessons, emptyList(), time)?.lesson
    return TimerWidgetMoment(timer, target, timer?.duringLesson ?: (target?.inProgressAt(time) == true))
}
