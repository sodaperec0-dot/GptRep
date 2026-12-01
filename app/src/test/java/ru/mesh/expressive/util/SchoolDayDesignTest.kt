package ru.mesh.expressive.util

import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.data.model.EventCalendarItemDTO
import ru.mesh.expressive.data.model.LessonScheduleItem
import java.time.LocalTime

class SchoolDayDesignTest {
    private val before = LessonScheduleItem(id = "one", startTime = "8:30", endTime = "9:15")
    private val next = LessonScheduleItem(id = "two", startTime = "9:30", endTime = "10:15", isReplacement = true)

    @Test fun lessonClockHandsOverAtTheBell() {
        val lessons = listOf(before, next)
        assertEquals(2700L, schoolCountdown(lessons, LocalTime.of(8,30))?.remainingSeconds)
        assertEquals(true, schoolCountdown(lessons, LocalTime.of(9,14,59))?.duringLesson)
        assertEquals(false, schoolCountdown(lessons, LocalTime.of(9,15))?.duringLesson)
        assertEquals(next, schoolCountdown(lessons, LocalTime.of(9,30))?.lesson)
        assertNull(schoolCountdown(lessons, LocalTime.of(10,15)))
    }

    @Test
    fun countdownOnlyRunsBetweenRealLessons() {
        val lessons = listOf(before, next)
        assertNull(currentLessonBreak(lessons, LocalTime.of(8, 0)))
        assertNull(currentLessonBreak(lessons, LocalTime.of(9, 14, 59)))
        assertEquals(900L, currentLessonBreak(lessons, LocalTime.of(9, 15))?.remainingSeconds)
        assertEquals(1L, currentLessonBreak(lessons, LocalTime.of(9, 29, 59, 999_000_000))?.remainingSeconds)
        assertEquals(900L, currentLessonBreak(lessons, LocalTime.of(9, 25))?.durationSeconds)
        assertEquals(next, currentLessonBreak(lessons, LocalTime.of(9, 25))?.lesson)
        assertNull(currentLessonBreak(lessons, LocalTime.of(9, 30)))
        assertNull(currentLessonBreak(lessons, LocalTime.of(10, 15)))
    }

    @Test
    fun cancelAndExtracurricularActivitiesDoNotCreateABreak() {
        val now = LocalTime.of(9, 20)
        assertNull(currentLessonBreak(listOf(before, next.copy(isCanceled = true)), now))
        assertNull(currentLessonBreak(listOf(before, next.copy(source = "AE")), now))
        assertNull(currentLessonBreak(listOf(before, next.copy(endTime = "bad")), now))
    }

    @Test
    fun originalRequiresOneCancelledEventInTheSameSchoolGroupAndTimeSlot() {
        val replacement = EventCalendarItemDTO(
            id = 2, source = "PLAN", startAt = "2026-11-30T09:30", finishAt = "2026-11-30T10:15",
            groupId = 100, replaced = true
        )
        val original = replacement.copy(id = 1, replaced = false, cancelled = true, subjectName = "Физика", roomNumber = "210")
        assertEquals(original, replacementOriginal(replacement, listOf(replacement, original)))
        assertNull(replacementOriginal(replacement, listOf(original.copy(groupId = 200))))
        assertNull(replacementOriginal(replacement, listOf(original.copy(cancelled = false))))
        assertNull(replacementOriginal(replacement, listOf(original, original.copy(id = 3))))
    }
}
