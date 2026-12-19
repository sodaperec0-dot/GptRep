package ru.mesh.expressive.util

import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.data.model.LessonScheduleItem
import java.time.LocalDate

class WeekPageTest {
    private val monday = LocalDate.of(2026,12,28)
    private val dates = scheduleWeek(monday)
    private val all = dates.mapTo(mutableSetOf()) { it.toString() }
    private val empty = all.associateWith { emptyList<LessonScheduleItem>() }
    private fun lesson(day: LocalDate, time: String = "9:00") =
        LessonScheduleItem("L", subject = "История", date = day.toString(), startTime = time, endTime = "10:15")

    @Test fun weeklyAndDirectJumpsDoNotOverwriteTheStoredPreset() {
        assertEquals(2, ScheduleTarget(monday, week = true).mode(0))
        assertEquals(0, ScheduleTarget(monday).mode(0))
        assertEquals(1, ScheduleTarget(monday).mode(2))
        assertEquals(1, ScheduleTarget(monday).mode(1))
    }

    @Test fun hidingFreeDaysKeepsTheSelectedDayTodayAndUnknownDays() {
        val selected = dates[4]
        val page = empty.weekPage(selected, monday, all - dates[6].toString(), true, false, false)
        assertEquals(listOf(monday, selected, dates[6]), page.map { it.date })
        assertEquals("Занятий нет", page.first().description(false))
        assertEquals("Загружаем расписание…", page.last().description(true))
        assertEquals("Расписание ещё не загружено", page.last().description(false))
    }

    @Test fun aMismatchedCacheRowIsNotAConfirmedDayOff() {
        val data = empty + (monday.toString() to listOf(lesson(dates[1])))
        val selected = data.weekPage(monday, monday, all, true, false, false).first()
        assertFalse(selected.known)
        assertTrue(selected.lessons.isEmpty())
        assertEquals("Расписание ещё не загружено", selected.description(false))
    }

    @Test fun hiddenClubsAreNotMistakenForAFreeDay() {
        val day = dates[5]
        val rows = empty + (day.toString() to listOf(lesson(day).copy(source = "EC")))
        val page = rows.weekPage(monday,monday,all,true,true,false).last()
        assertTrue(page.filtered)
        assertEquals("Занятия скрыты фильтром", page.description(false))
        assertEquals(1, rows.weekPage(monday,monday,all,true,false,false).last().lessonCount)
    }

    @Test fun sortByRealTimeAndIgnoreCancelledReplacements() {
        val data = listOf(lesson(monday, "10:00"), lesson(monday).copy(isReplacement = true),
            lesson(monday).copy(isReplacement = true, isCanceled = true))
        val rows = empty + (monday.toString() to data)
        val page = rows.weekPage(monday,monday,all,false,false,true).first()
        assertEquals(listOf(data[1],data[2],data[0]),page.lessons)
        assertEquals(1,page.replacements)
        assertEquals(1,page.cancelled)
        assertEquals(2,page.lessonCount)
        assertEquals(data,rows.weekPage(monday,monday,all,false,false,false).first().lessons)
    }

    @Test fun fullyEmptyKnownHolidayWeekShowsAllSevenDaysInsteadOfMondayOnly() {
        val holidayMonday = LocalDate.of(2027, 1, 4)
        val holidayDates = scheduleWeek(holidayMonday)
        val holidayCovered = holidayDates.mapTo(mutableSetOf()) { it.toString() }
        val holidayData = holidayCovered.associateWith { emptyList<LessonScheduleItem>() }
        val today = LocalDate.of(2026, 12, 19)

        val page = holidayData.weekPage(holidayMonday, today, holidayCovered, hideEmpty = true, hideExtra = false, timeline = true)
        assertEquals(7, page.size)
        assertEquals(holidayDates, page.map { it.date })
    }
}
