package ru.mesh.expressive.util

import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.data.model.AttendanceDayRecord
import ru.mesh.expressive.data.model.AttendanceType
import ru.mesh.expressive.data.model.LessonScheduleItem
import ru.mesh.expressive.data.model.MissedLessonItem

class ScheduleAttendanceTest {
    private val date = "2026-12-10"
    private val firstLesson = LessonScheduleItem(id = "10", date = date, startTime = "8:30", subject = "Математика", subjectId = 50, bellId = 1)
    private val secondLesson = firstLesson.copy(id = "11", startTime = "09:25", bellId = 2)
    private val sickness = MissedLessonItem(scheduleItemId = 11, scheduleAttendance = AttendanceType.ABSENT_ILLNESS)

    @Test fun explicitCodesAndMedicalReasonsRemainDistinct() {
        assertEquals(AttendanceType.ABSENT_UNEXCUSED, attendanceFromMark(" н "))
        assertEquals(AttendanceType.ABSENT_ILLNESS, attendanceFromMark("Б"))
        assertNull(attendanceFromMark("5"))
        assertEquals(AttendanceType.ABSENT_ILLNESS, recordedAbsence(5))
        assertEquals(AttendanceType.ABSENT_ILLNESS, recordedAbsence(null, "SICK"))
        assertEquals(AttendanceType.ABSENT_EXCUSED, recordedAbsence(2))
    }

    @Test fun onlyTheMatchedLessonReceivesTheSicknessMark() {
        val day = AttendanceDayRecord(rawDate = date, missedLessons = listOf(sickness))
        val result = applyScheduleAttendance(listOf(firstLesson, secondLesson.copy(attendanceStatus = AttendanceType.ABSENT_UNEXCUSED)), day)
        assertNull(result[0].absenceLabel)
        assertEquals("Б", result[1].absenceLabel)
        assertFalse(result[1].isCanceled)
    }

    @Test fun unmatchedIdsFallBackToUniqueSubjectAndTimeOrBell() {
        val lessons = listOf(firstLesson, secondLesson)
        for (absence in listOf(
            sickness.copy(scheduleItemId = 999, scheduleSubjectId = 50, scheduleStartTime = "09:25:00"),
            sickness.copy(scheduleItemId = null, scheduleSubjectId = 50, scheduleBellId = 2)
        )) {
            val day = AttendanceDayRecord(rawDate = date, missedLessons = listOf(absence))
            assertEquals(listOf(null, "Б"), applyScheduleAttendance(lessons, day).map { it.absenceLabel })
        }
    }

    @Test fun ambiguousCancelledAndFutureLessonsAreNotMarked() {
        val overlapping = firstLesson.copy(id = "12")
        val missingId = sickness.copy(scheduleItemId = null, scheduleSubjectId = 50, scheduleStartTime = "08:30")
        val day = AttendanceDayRecord(rawDate = date, missedLessons = listOf(missingId))
        val lessons = listOf(firstLesson, overlapping)
        assertEquals(lessons, applyScheduleAttendance(lessons, day))
        val cancelled = firstLesson.copy(isCanceled = true, rawMark = "Б")
        assertNull(cancelled.absenceLabel)
        assertEquals(cancelled, applyScheduleAttendance(listOf(cancelled), day).single())
        assertEquals(firstLesson, applyScheduleAttendance(listOf(firstLesson), day.copy(isFuture = true)).single())
    }

    @Test fun aPlannedAbsenceAloneDoesNotMarkAttendedLessons() {
        val absence = sickness.copy(scheduleAttendance = AttendanceType.ABSENT_EXCUSED, isPlanned = true)
        val day = AttendanceDayRecord(rawDate = date, missedLessons = listOf(absence))
        assertNull(applyScheduleAttendance(listOf(secondLesson), day).single().absenceLabel)
        val missed = secondLesson.copy(attendanceStatus = AttendanceType.ABSENT_UNEXCUSED)
        assertEquals("Н", applyScheduleAttendance(listOf(missed), day).single().absenceLabel)
    }
}
