package ru.mesh.expressive.data.repository

import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.data.model.LessonScheduleItem
import ru.mesh.expressive.data.remote.EpguDatamartResponse
import ru.mesh.expressive.data.remote.GosuslugiIntervalHelper
import java.time.LocalDate

class ScheduleLedgerTest {
    private val date = LocalDate.of(2026, 12, 18)
    private val fri = date.toString()
    private val sat = date.plusDays(1).toString()
    private val mon = date.plusDays(3).toString()
    private val lesson = LessonScheduleItem(id = "12", date = fri)
    private val ledger = ScheduleLedger()

    @Test fun newerRangeWinsOnlyOverlappingDays() {
        val first = ledger.startRead()
        val second = ledger.startRead()
        ledger.merge(second, setOf(fri), mapOf(fri to listOf(lesson)))
        val accepted = ledger.merge(first, setOf(fri, sat), emptyMap())
        assertEquals(setOf(sat), accepted)
        assertEquals(lesson, ledger.days.value[fri]?.single())
        assertEquals(emptyList<LessonScheduleItem>(), ledger.days.value[sat])
        assertFalse(ledger.days.value.containsKey(mon))
    }

    @Test fun accountResetRejectsOldResults() {
        val previous = ledger.startRead()
        ledger.reset(emptyMap())
        assertTrue(ledger.merge(previous, setOf(fri), mapOf(fri to listOf(lesson))).isEmpty())
        assertTrue(ledger.days.value.isEmpty())
    }

    @Test fun partialWeekLeavesUnknownDaysAndPriorWeeksIntact() {
        ledger.reset(mapOf(fri to listOf(lesson), sat to listOf(lesson.copy(date = sat))))
        ledger.merge(ledger.startRead(), setOf(mon), mapOf(fri to emptyList()))
        assertEquals(lesson, ledger.days.value[fri]?.single())
        assertEquals(3, ledger.days.value.size)
    }

    @Test fun invalidAndExcessiveWindowsDoNotProduceEmptyDays() {
        assertTrue(scheduleDates(sat, fri).isEmpty())
        assertTrue(scheduleDates("2026-02-30", mon).isEmpty())
        assertTrue(scheduleDates(fri, "2028-01-01").isEmpty())
        assertEquals(setOf(fri, sat), scheduleDates(fri, sat))
    }

    @Test fun onlyMatchingSuccessfulDatamartsProveCoverage() {
        val first = EpguDatamartResponse(objType = "lessons", studentId = "one",
            intervalId = GosuslugiIntervalHelper.intervalIdForDate(date), data = emptyList())
        val next = first.copy(intervalId = GosuslugiIntervalHelper.intervalIdForDate(date.plusDays(3)))
        val days = setOf(fri, mon)
        fun covered(response: EpguDatamartResponse) =
            coveredDatamartDays(listOf(first, response), "one", "lessons", days)
        assertEquals(days, covered(next))
        assertEquals(setOf(fri), covered(next.copy(data = null)))
        assertEquals(setOf(fri), covered(next.copy(studentId = "two")))
        assertEquals(setOf(fri), covered(next.copy(objType = "marks")))
        assertEquals(setOf(fri), covered(next.copy(dataStatus = "error")))
        assertEquals(setOf(fri), covered(next.copy(intervalId = "")))
    }

    @Test fun malformedCalendarDatesNeverBecomeTodaysLessons() {
        assertFalse(validCalendarDate(null))
        assertFalse(validCalendarDate("2026-02-30T08:00"))
        assertFalse(validCalendarDate("08:00"))
        assertTrue(validCalendarDate("2026-12-18T08:00:00+03:00"))
    }
}
