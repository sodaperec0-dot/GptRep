package ru.mesh.expressive.util

import ru.mesh.expressive.data.model.AttendanceDayRecord
import ru.mesh.expressive.data.model.AttendanceType
import ru.mesh.expressive.data.model.LessonScheduleItem

private val ExcusedReasonIds = setOf(2, 3, 6, 7, 9, 10, 11, 12)

internal fun attendanceFromMark(value: String?): AttendanceType? = when (value?.trim()?.uppercase()) {
    "Б" -> AttendanceType.ABSENT_ILLNESS
    "Н" -> AttendanceType.ABSENT_UNEXCUSED
    else -> null
}

internal fun recordedAbsence(reasonId: Int?, healthStatus: String? = null, notified: Boolean? = null): AttendanceType =
    when {
        healthStatus == "SICK" || healthStatus == "SICK_WITH_INFECTION" -> AttendanceType.ABSENT_ILLNESS
        healthStatus == "EXEMPT" -> AttendanceType.ABSENT_EXCUSED
        reasonId == 1 || reasonId == 5 -> AttendanceType.ABSENT_ILLNESS
        notified == true || reasonId in ExcusedReasonIds -> AttendanceType.ABSENT_EXCUSED
        else -> AttendanceType.ABSENT_UNEXCUSED
    }

internal val LessonScheduleItem.absenceLabel: String?
    get() = if (isCanceled) null else when (attendanceStatus) {
        AttendanceType.ABSENT_ILLNESS -> "Б"
        AttendanceType.ABSENT_EXCUSED, AttendanceType.ABSENT_UNEXCUSED -> "Н"
        else -> when (attendanceFromMark(rawMark)) {
            AttendanceType.ABSENT_ILLNESS -> "Б"
            AttendanceType.ABSENT_UNEXCUSED -> "Н"
            else -> null
        }
    }

internal fun applyScheduleAttendance(
    lessons: List<LessonScheduleItem>,
    day: AttendanceDayRecord?,
): List<LessonScheduleItem> {
    if (day == null || day.isFuture || day.missedLessons.isEmpty()) return lessons
    val candidates = lessons.withIndex().filter { (_, lesson) ->
        !lesson.isCanceled && (lesson.date.isEmpty() || lesson.date.substringBefore('T') == day.rawDate)
    }
    val matches = mutableMapOf<Int, AttendanceType>()
    day.missedLessons.forEach { absence ->
        val status = absence.scheduleAttendance ?: return@forEach
        val byId = absence.scheduleItemId?.takeIf { it > 0 }?.let { id ->
            candidates.filter { it.value.id == id.toString() }
        }.orEmpty()
        val match = if (byId.isNotEmpty()) byId.singleOrNull() else {
            val start = absence.scheduleStartTime?.let(::parseLessonTime)?.withSecond(0)?.withNano(0)
            val bell = absence.scheduleBellId?.takeIf { it > 0 }
            if (start == null && bell == null) return@forEach
            candidates.singleOrNull { (_, lesson) ->
                val sameSubject = if (absence.scheduleSubjectId != null && lesson.subjectId > 0) {
                    lesson.subjectId == absence.scheduleSubjectId
                } else {
                    absence.subjectName.isNotBlank() && lesson.subject.trim().equals(absence.subjectName.trim(), ignoreCase = true)
                }
                val sameSlot = if (start != null) {
                    parseLessonTime(lesson.startTime)?.withSecond(0)?.withNano(0) == start
                } else lesson.bellId == bell
                sameSubject && sameSlot
            }
        } ?: return@forEach
        if (absence.isPlanned && status != AttendanceType.ABSENT_ILLNESS && match.value.absenceLabel == null) return@forEach
        if (matches[match.index] != AttendanceType.ABSENT_ILLNESS) matches[match.index] = status
    }
    if (matches.isEmpty()) return lessons
    return lessons.mapIndexed { index, lesson ->
        val status = matches[index] ?: return@mapIndexed lesson
        if (lesson.absenceLabel == "Б" || lesson.attendanceStatus == status) lesson
        else lesson.copy(attendanceStatus = status)
    }
}
