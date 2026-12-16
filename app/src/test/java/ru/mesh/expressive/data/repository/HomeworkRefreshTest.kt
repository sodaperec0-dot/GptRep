package ru.mesh.expressive.data.repository

import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.data.model.HomeworkItem

class HomeworkRefreshTest {
    private val saved = HomeworkItem(
        id = "7", homeworkEntryStudentId = 7L, lessonId = 20L,
        subject = "Алгебра", description = "№ 1", rawTargetDate = "2026-12-10", isDone = true
    )
    private val event = saved.copy(id = "calendar", homeworkEntryStudentId = null, isDone = false)

    @Test fun calendarNeedsEvidenceOfCompletion() {
        assertFalse(calendarHomeworkDone(0, 0))
        assertFalse(calendarHomeworkDone(1, null))
        assertFalse(calendarHomeworkDone(null, 2))
        assertFalse(calendarHomeworkDone(1, 2))
        assertTrue(calendarHomeworkDone(2, 2))
    }

    @Test fun missingPayloadKeepsEntriesAndAddsCalendarOnlyTasks() {
        val extra = event.copy(id = "new", lessonId = 30L)
        val result = refreshedHomework(listOf(saved), null, listOf(event, extra))
        assertEquals(listOf(saved, extra), result)
    }

    @Test fun explicitEmptyResponseClearsStaleEntries() {
        assertTrue(refreshedHomework(listOf(saved), emptyList(), emptyList()).isEmpty())
    }

    @Test fun calendarNeverOverridesServerUndone() {
        val undone = saved.copy(isDone = false)
        assertEquals(listOf(undone), refreshedHomework(listOf(saved), listOf(undone), listOf(event.copy(isDone = true))))
    }
}
