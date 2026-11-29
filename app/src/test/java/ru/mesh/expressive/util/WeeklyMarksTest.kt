package ru.mesh.expressive.util

import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.data.model.MarkItem
import ru.mesh.expressive.data.model.SubjectPeriodInfo
import ru.mesh.expressive.data.model.SubjectSummary
import java.time.LocalDate

class WeeklyMarksTest {
    private val monday = LocalDate.of(2026, 12, 28)
    private val sunday = LocalDate.of(2027, 1, 3)

    @Test
    fun weekStartsOnMondayAcrossNewYear() {
        assertEquals(monday, sunday.mondayOfWeek())
        assertEquals(monday, monday.mondayOfWeek())
    }

    @Test
    fun markDateHandlesIsoAndDottedDatesWithoutMixingYears() {
        assertEquals(monday, markDiaryDate(MarkItem(date = "2026-12-28T11:43:00+03:00"), sunday))
        assertEquals(monday, markDiaryDate(MarkItem(date = "28.12.2026"), sunday))
        assertEquals(monday, markDiaryDate(MarkItem(date = "28.12", createdAt = "2027-01-02T08:00:00"), sunday))
        assertNull(markDiaryDate(MarkItem(date = "31.02.2026"), sunday))
    }

    @Test
    fun indexIncludesAllSubjectsAndPeriodMarksWithoutRepeatingIds() {
        val first = MarkItem(id = "1", date = "2026-12-28", rawValue = "5")
        val second = MarkItem(id = "2", date = "2026-12-28", rawValue = "4")
        val third = MarkItem(id = "3", date = "2027-01-03", rawValue = "З")
        val subjects = listOf(
            SubjectSummary(subject = "Алгебра", subjectId = 42, marks = listOf(first),
                periods = listOf(SubjectPeriodInfo(title = "Четверть", marks = listOf(first, third)))),
            SubjectSummary(subject = "Физика", marks = listOf(second))
        )
        val dates = weeklyMarksIndex(subjects, sunday)
        assertEquals(listOf("Алгебра", "Физика"), dates.getValue(monday).map { it.subject })
        assertEquals(listOf("5", "4"), dates.getValue(monday).map { it.rawValue })
        assertEquals(42L, dates.getValue(monday).first().subjectId)
        assertEquals(listOf("3"), dates.getValue(sunday).map { it.id })
    }
}
