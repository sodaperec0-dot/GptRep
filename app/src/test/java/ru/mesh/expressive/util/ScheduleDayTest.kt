package ru.mesh.expressive.util

import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.data.model.LessonScheduleItem

class ScheduleDayTest {
    @Test fun selectingAListRetainsTheChosenDensityAndHonoursStoredStudioPresets() {
        assertEquals(ScheduleAppearance(1, false), scheduleAppearance(0, false, false))
        assertEquals(ScheduleAppearance(0, true), scheduleAppearance(0, true, true))
        assertEquals(ScheduleAppearance(1, true), scheduleAppearance(2, true, false))
        assertEquals(ScheduleAppearance(2, false), scheduleAppearance(3, false, false))
        assertEquals(ScheduleAppearance(0, false), scheduleAppearance(1, false, false))
    }

    private val lesson = LessonScheduleItem(id = "item", subject = "Урок", startTime = "9:00", endTime = "9:45")

    @Test fun neverUseAnAttendanceCodeAsAGrade() {
        assertNull(lesson.copy(rawMark = "Б").displayScore())
        assertNull(lesson.copy(rawMark = " н ", isPoint = true).displayScore())
        assertEquals("5", lesson.copy(mark = 5).displayScore()?.text)
        assertTrue(lesson.copy(mark = 4, isPoint = true).displayScore()!!.point)
        assertEquals("зач", lesson.copy(rawMark = "зач").displayScore()?.text)
        assertNull(lesson.displayScore())
    }

    @Test fun endOfDayDoesNotInventALastBellWhenTimeIsMissing() {
        assertNull(listOf(lesson,lesson.copy(id="2", endTime="")).lastLessonEnd())
        assertEquals("09:45", listOf(lesson,lesson.copy(isCanceled=true, endTime="11:15")).lastLessonEnd().toString())
        assertNull(listOf(lesson.copy(startTime="10:00", endTime="9:45")).lastLessonEnd())
    }
}
