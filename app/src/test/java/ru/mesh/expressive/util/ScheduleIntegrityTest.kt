package ru.mesh.expressive.util

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.mesh.expressive.data.model.LessonScheduleItem

class ScheduleIntegrityTest {
    private val friday = LocalDate.of(2026, 12, 18)
    private val nextFriday = friday.plusWeeks(1)
    private val thursday = nextFriday.minusDays(1)
    private val day = nextFriday.toString()
    private val thursdayLesson = LessonScheduleItem("one", subject = "Геометрия", date = thursday.toString())
    private val covered = scheduleWeek(nextFriday).map { it.toString() }.toSet()
    private val schedule = covered.associateWith { emptyList<LessonScheduleItem>() } +
        (thursday.toString() to listOf(thursdayLesson))

    @Test fun onlyAMatchingOrExplicitlyEmptyDayCanConfirmTheSchedule() {
        assertTrue(schedule.hasDayData(nextFriday))
        assertTrue(schedule.hasDayData(thursday))
        assertFalse((schedule - day).hasDayData(nextFriday))
        assertFalse((schedule + (day to listOf(thursdayLesson))).hasDayData(nextFriday))
        val legacy = thursdayLesson.copy(date = "")
        val timed = thursdayLesson.copy(date = day + "T09:30:00")
        assertTrue((schedule + (day to listOf(legacy, timed))).hasDayData(nextFriday))
    }

    @Test fun aTimestampAloneDoesNotAllowSkippingTheSelectedWeekday() {
        val incomplete = schedule - day
        assertEquals(nextFriday, moveScheduleWeek(friday, 1, friday, covered, incomplete, hideEmpty = true))
    }

    @Test fun aLessonFromAnotherDayCannotBeTreatedAsAnEmptyFriday() {
        val mismatched = schedule + (day to listOf(thursdayLesson))
        assertEquals(nextFriday, moveScheduleWeek(friday, 1, friday, covered, mismatched, hideEmpty = true))
        assertEquals(nextFriday, selectedScheduleDate(nextFriday.atTime(8, 0),
            mismatched + (nextFriday.plusDays(1).toString() to listOf(thursdayLesson.copy(date = ""))),
            hideExtra = false, pinned = null))
    }

    @Test fun aConfirmedEmptyFridayCanStillBeSkipped() {
        assertEquals(thursday, moveScheduleWeek(friday, 1, friday, covered, schedule, hideEmpty = true))
    }
}
