package ru.mesh.expressive.util

import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.data.model.LessonScheduleItem
import java.time.LocalDate
import ru.mesh.expressive.ui.viewmodel.DashboardDay

class SchoolCalendarTest {
    private val friday = LocalDate.of(2026, 12, 18)
    private val saturday = friday.plusDays(1)
    private val monday = friday.plusDays(3)
    private fun lesson(day: LocalDate) = LessonScheduleItem(
        id = "a", date = day.toString(), subject = "Алгебра", startTime = "9:10", endTime = "9:55"
    )

    @Test fun lessonCountUsesRussianFormsInTheDaySummary() {
        assertEquals(listOf("0 уроков", "1 урок", "2 урока", "5 уроков", "11 уроков", "12 уроков", "21 урок", "24 урока"),
            listOf(0, 1, 2, 5, 11, 12, 21, 24).map { it.lessonCountLabel() })
    }

    @Test fun aMisdatedCachedLessonCannotTurnSaturdayIntoASchoolDay() {
        val week = mapOf(saturday.toString() to listOf(lesson(friday)), monday.toString() to listOf(lesson(monday)))
        assertEquals(monday, nextLessonDate(friday, week))
    }

    @Test fun selectionFollowsTheBellButNeverOverridesManualToday() {
        val week = mapOf(friday.toString() to listOf(lesson(friday)), monday.toString() to listOf(lesson(monday)))
        val bell = friday.atTime(9, 55)
        assertEquals(friday, selectedScheduleDate(bell.minusNanos(1), week, false, null))
        assertEquals(monday, selectedScheduleDate(bell, week, false, null))
        assertEquals(friday, selectedScheduleDate(bell, week, false, friday.toString()))
        assertEquals(monday, selectedScheduleDate(bell, week, false, "invalid"))
    }

    @Test fun sundayLessonsAndUnknownOrCancelledDaysStayVisible() {
        val sunday = monday.minusDays(1)
        val active = mapOf(sunday.toString() to listOf(lesson(sunday)), monday.toString() to listOf(lesson(monday)))
        assertEquals(sunday, selectedScheduleDate(sunday.atTime(8, 0), active, true, null))
        assertEquals(sunday, selectedScheduleDate(sunday.atTime(12, 0), active - sunday.toString(), true, null))
        val cancelled = active + (sunday.toString() to listOf(lesson(sunday).copy(isCanceled = true)))
        assertEquals(sunday, selectedScheduleDate(sunday.atTime(8, 0), cancelled, true, null))
        val free = active + (sunday.toString() to emptyList())
        assertEquals(monday, selectedScheduleDate(sunday.atTime(8, 0), free, true, null))
    }

    @Test fun manualDateSurvivesWeekAndYearRollover() {
        val date = LocalDate.of(2026, 12, 31)
        val pinned = selectedScheduleDate(date.plusWeeks(1).atStartOfDay(), emptyMap(), true, date.toString())
        assertEquals(date, pinned)
        val dates = scheduleWeek(pinned)
        assertEquals(LocalDate.of(2026, 12, 28), dates.first())
        assertEquals(LocalDate.of(2027, 1, 3), dates.last())
    }

    @Test fun hiddenExtraDoesNotDelayNextDayAndUncertainTimeDoesNotHideLesson() {
        val week = mapOf(friday.toString() to listOf(lesson(friday).copy(source = "AE")),
            saturday.toString() to listOf(lesson(saturday)))
        assertEquals(saturday, selectedScheduleDate(friday.atTime(8, 0), week, true, null))
        assertEquals(friday, selectedScheduleDate(friday.atTime(8, 0), week, false, null))
        val noEnd = week + (friday.toString() to listOf(lesson(friday).copy(endTime = "")))
        assertEquals(friday, selectedScheduleDate(friday.atTime(18, 0), noEnd, false, null))
    }

    @Test fun dashboardChoiceSurvivesReorderingButExpiresAtMidnight() {
        val now = friday.atTime(11, 15)
        val week = mapOf(friday.toString() to listOf(lesson(friday)), monday.toString() to listOf(lesson(monday)))
        assertEquals(DashboardDay.NEXT, dashboardSelection(now, week, null))
        assertEquals(DashboardDay.TODAY, dashboardSelection(now, week, DashboardDay.TODAY))
        assertEquals(DashboardDay.TOMORROW, dashboardSelection(now, week, DashboardDay.TOMORROW))
        assertEquals(DashboardDay.TODAY, restoredHomeDay(friday, "$friday/TODAY"))
        assertNull(restoredHomeDay(saturday, "$friday/TODAY"))
        assertNull(restoredHomeDay(friday, "$friday/INVALID"))
        assertEquals(DashboardDay.TOMORROW, dashboardSelection(now, week + (saturday.toString() to listOf(lesson(saturday))), DashboardDay.NEXT))
    }

    @Test fun cardDoesNotTrustStaleLiveFlagOrActivateAnotherDay() {
        val stale = lesson(friday).copy(isOngoing = true)
        assertNull(stale.runningFraction(friday, friday.atTime(9, 55)))
        assertNull(stale.runningFraction(friday, saturday.atTime(9, 25)))
        assertNull(stale.runningFraction(saturday, saturday.atTime(9, 25)))
        assertNull(stale.copy(date = "").runningFraction(saturday, friday.atTime(9, 25)))
        assertNull(stale.copy(startTime = "bad").runningFraction(friday, friday.atTime(9, 25)))
        assertNull(stale.copy(isCanceled = true).runningFraction(friday, friday.atTime(9, 25)))
    }

    @Test fun progressStartsAtTheBellEvenWithoutAServerFlag() {
        val row = lesson(friday).copy(date = "${friday}T09:10:00")
        assertEquals(0f, row.runningFraction(friday, friday.atTime(9, 10)))
        assertEquals(.5f, row.runningFraction(friday, friday.atTime(9, 32, 30)))
        assertNull(row.runningFraction(friday, friday.atTime(9, 9, 59)))
    }

    @Test fun dayFocusOpensCurrentAndChronologicallyNextValidRow() {
        val first = lesson(friday)
        val next = first.copy(id = "next", startTime = "10:10", endTime = "10:55", isReplacement = true)
        val cancelled = next.copy(id = "old", isCanceled = true, startTime = "10:00")
        val rows = listOf(next, cancelled, first, lesson(monday), first.copy(source = "AE"))
        fun at(hour: Int, minute: Int): DayAgenda {
            val now = friday.atTime(hour, minute)
            return dayAgenda(rows, now, mapOf(friday.toString() to rows).countdownAt(now))
        }
        assertEquals(first, at(8, 0).focus)
        assertEquals(listOf(first, next), at(9, 15).lessons)
        assertEquals(1, at(9, 15).replacements)
        assertEquals(first, at(9, 15).focus)
        assertEquals(next, at(9, 15).following)
        assertEquals(next, at(9, 55).focus)
        assertNull(at(9, 55).following)
        assertNull(at(10, 55).focus)
        assertEquals(java.time.LocalTime.of(10, 55), at(11, 0).lastBell)
    }

    @Test fun unknownAndOverlappingIntervalsCannotInventAFollowingClassOrEndOfDay() {
        val rows = listOf(lesson(friday), lesson(friday).copy(id = "parallel", startTime = "9:20"),
            lesson(friday).copy(id = "bad", endTime = ""))
        val now = friday.atTime(9, 15)
        val result = dayAgenda(rows, now, schoolCountdown(rows, now.toLocalTime()))
        assertNull(result.following)
        assertNull(result.lastBell)
        assertEquals(3, result.lessons.size)
    }

    @Test fun clockUsesNewDaysLessonsWithoutWaitingForRefresh() {
        val week = mapOf(friday.toString() to listOf(lesson(friday)), saturday.toString() to listOf(lesson(saturday)))
        assertEquals(lesson(friday), week.countdownAt(friday.atTime(9, 10))?.lesson)
        assertEquals(lesson(saturday), week.countdownAt(saturday.atTime(9, 10))?.lesson)
        assertNull(week.countdownAt(monday.atTime(9, 10)))
    }
}
