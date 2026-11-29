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
}
