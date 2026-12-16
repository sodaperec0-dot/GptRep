package ru.mesh.expressive.util

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.data.model.HomeworkItem
import ru.mesh.expressive.data.model.LessonScheduleItem

class PreparationTest {
    private val fri = LocalDate.of(2026,11,27)
    private val sat = fri.plusDays(1)
    private val mon = fri.plusDays(3)
    @Test fun saturdayIsPossible() {
        assertEquals(sat, nextKnownDay(fri, listOf("$mon", "invalid", "$fri", "$sat")))
    }
    @Test fun skipCancelledAndPastClasses() {
        val lesson = LessonScheduleItem(id = "a")
        assertEquals(mon, nextLessonDate(fri, mapOf(
            "$fri" to listOf(lesson), "$sat" to listOf(lesson.copy(isCanceled = true)), "$mon" to listOf(lesson))))
    }
    @Test fun unknownFallsBackToCalendarTomorrow() {
        assertEquals(sat, nextLessonDate(fri,emptyMap()))
    }
    @Test fun assignmentHasTwoIndependentDates() {
        val work = HomeworkItem(rawTargetDate = "$mon", rawDueDate = "${sat}T16:30:00")
        assertTrue(work.forDay(sat))
        assertTrue(work.forDay(mon))
        assertFalse(work.forDay(fri))
    }
}
