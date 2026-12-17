package ru.mesh.expressive.service

import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.data.model.LessonScheduleItem
import ru.mesh.expressive.util.*
import java.time.LocalDate

class WidgetDestinationTest {
    private val friday = LocalDate.parse("2026-12-18")
    private val monday = friday.plusDays(3)
    private val first = LessonScheduleItem(subject = "География", id = "189", room = "421", date = friday.toString(),
        startTime = "08:30", endTime = "09:15")
    private val second = first.copy(id = "199", startTime = "09:25", endTime = "10:10")
    private val next = first.copy(id = "190", date = monday.toString())
    private val week = mapOf(friday.toString() to listOf(first, second), monday.toString() to listOf(next))

    @Test fun sameSubjectDifferentDateAndChildNeverShareATarget() {
        val token = lessonKey("one", next)
        assertNotEquals(token, lessonKey("two", next))
        assertNotEquals(token, lessonKey("one", next.copy(date = friday.toString())))
        assertFalse(token.contains(next.subject))
        assertEquals(next, findWidgetLesson("one", token, week))
        assertNull(findWidgetLesson("two", token, week))
        assertNull(findWidgetLesson(null, token, week))
        assertNull(findWidgetLesson("one", "", week))
    }

    @Test fun cancelledAmbiguousOrMisplacedLessonNeverOpensByAccident() {
        val key = lessonKey("one", first)
        fun lookup(vararg lessons: LessonScheduleItem) =
            findWidgetLesson("one", key, mapOf(friday.toString() to lessons.toList()))
        assertNull(lookup(first, first))
        assertNull(lookup(first.copy(isCanceled = true)))
        assertNull(lookup(first.copy(startTime = "08:10")))
        assertNull(findWidgetLesson("one", key, mapOf(monday.toString() to listOf(first))))
    }

    @Test fun headerAndClickFollowRealCalendarThroughWeekend() {
        val future = week.upcomingAt(friday.atTime(10, 10), false)!!
        assertEquals(monday, future.day)
        assertEquals(next, future.upcoming.lesson)
        assertTrue(future.upcoming.label.contains("21.12"))
        assertFalse(future.upcoming.label.contains("завтра"))
        assertEquals(first, week.upcomingAt(friday.atTime(8, 30), false)?.upcoming?.lesson)
        assertEquals(second, week.upcomingAt(friday.atTime(9, 15), false)?.upcoming?.lesson)
    }

    @Test fun timerOpensTheDisplayedClassBeforeSchoolDuringLessonAndAtBreak() {
        val all = listOf(second, first)
        val morning = timerWidgetMoment(all, friday.atTime(8, 0).toLocalTime())
        assertEquals(first, morning.lesson)
        assertNull(morning.timer)
        assertEquals(first, timerWidgetMoment(all, friday.atTime(8, 45).toLocalTime()).lesson)
        val breakTime = timerWidgetMoment(all, friday.atTime(9, 15).toLocalTime())
        assertEquals(second, breakTime.lesson)
        assertEquals("09:25", breakTime.timer?.bellTime)
        assertNull(timerWidgetMoment(all, friday.atTime(10, 10).toLocalTime()).lesson)
    }

    @Test fun privacyHidesSubjectAndRoomEvenOutsideTheCountdown() {
        val extra = first.copy(source = "AE")
        val current = timerWidgetMoment(listOf(extra), friday.atTime(8, 45).toLocalTime())
        assertNull(current.timer)
        assertEquals(extra, current.lesson)
        assertFalse(current.detail(true, true).contains(first.subject))
        assertFalse(current.detail(true, true).contains(first.room))
        assertTrue(current.detail(false, true).contains(first.subject))
        val breakTime = timerWidgetMoment(listOf(first, second), friday.atTime(9, 15).toLocalTime())
        assertEquals("Начало в 09:25", breakTime.detail(true, true))
        assertTrue(breakTime.detail(false, true).contains(second.room))
        assertFalse(breakTime.detail(false, false).contains(second.room))
    }
}
