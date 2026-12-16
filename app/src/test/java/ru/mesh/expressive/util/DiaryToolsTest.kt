package ru.mesh.expressive.util

import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.data.model.HomeworkItem
import java.time.LocalDate

class DiaryToolsTest {
    @Test
    fun searchMatchesRussianCaseAndInflection() {
        assertTrue(diarySearchMatches("контрольная по алгебре", "Алгебра · Контрольная работа"))
        assertTrue(diarySearchMatches("трехмерные PDF", "Трёхмерные фигуры.pdf"))
        assertFalse(diarySearchMatches("физика PDF", "Алгебра · контрольная.pdf"))
        assertFalse(diarySearchMatches("  ", "Алгебра"))
    }

    @Test
    fun homeworkDueDatePrefersTargetAndFallsBackToIsoDueDate() {
        val homework = HomeworkItem(rawTargetDate = "2026-11-30T08:00", rawDueDate = "2026-12-01")
        assertEquals(LocalDate.of(2026, 11, 30), homeworkDueDay(homework))
        assertEquals(LocalDate.of(2026, 12, 1), homeworkDeadline(homework))
        assertEquals(LocalDate.of(2026, 12, 1), homeworkDueDay(homework.copy(rawTargetDate = "битая дата")))
        assertNull(homeworkDueDay(HomeworkItem(dueDate = "30 ноября")))
    }

    @Test fun assignmentDateIsNeverADeadline() {
        val assigned = HomeworkItem(date = "2026-12-10", assignedDate = "2026-12-10")
        assertNull(homeworkDeadline(assigned))
        assertFalse(assigned.forDay(LocalDate.parse("2026-12-10")))
    }

    @Test fun explicitIsoDeadlineSurvivesMissingRawDateAndDifferentLessonDay() {
        val work = HomeworkItem(rawTargetDate = "2026-12-18", dueDate = "2026-12-17")
        assertEquals(LocalDate.of(2026, 12, 17), homeworkDeadline(work))
    }

    @Test fun cachedLabelsAdvanceAtMidnightAcrossNewYear() {
        val day = LocalDate.of(2026, 12, 31)
        val task = HomeworkItem(rawTargetDate = "2027-01-01T08:00", rawDueDate = "2026-12-31",
            dueDate = "Сегодня", targetDate = "Завтра")
        assertEquals(HomeworkDates("Завтра", "Сегодня", true), task.datesOn(day))
        val after = task.datesOn(day.plusDays(1))
        assertEquals("Сегодня", after.target)
        assertTrue(after.due.contains("2026"))
        assertTrue(after.different)
        assertFalse(task.datesOn(day.plusDays(2)).urgent)
        assertFalse(task.copy(isDone = true).datesOn(day).urgent)
        assertTrue(HomeworkItem(dueDate = "Вчера").datesOn(day).badge.isBlank())
    }
}
