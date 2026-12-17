package ru.mesh.expressive.util

import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.data.model.HomeworkItem
import java.time.LocalDate

class HomeworkBoardTest {
    private val today = LocalDate.of(2026, 12, 18)
    private val next = today.plusDays(3)
    private fun task(id: String, at: LocalDate? = next, done: Boolean = false, due: LocalDate? = null) =
        HomeworkItem(id, subject = "Геометрия", description = "Решить ещё 2 задачи",
            rawTargetDate = at?.toString().orEmpty(), rawDueDate = due?.toString().orEmpty(), isDone = done)
    private val tasks = listOf(task("а"), task("б", done = true), task("в", today), task("г", today.plusDays(7)))
    private fun select(
        filter: HomeworkFilter = HomeworkFilter.NEXT, items: List<HomeworkItem> = tasks, hidden: Boolean = false,
        query: String = "", subject: String = ""
    ) = buildHomeworkBoard(items, today, next, filter, subject = subject, query = query, hideCompleted = hidden)
    private val HomeworkBoard.ids get() = rows.map { it.task.id }

    @Test fun headerAndListReferToTheSameUpcomingSchoolDayAfterAWeekend() {
        val board = select()
        assertEquals(listOf(next), board.days)
        assertEquals(2, board.total)
        assertEquals(1, board.marked)
        assertEquals(listOf("а", "б"), board.ids)
        assertEquals(listOf(today), select(HomeworkFilter.TODAY).days)
        assertEquals(listOf("в"), select(HomeworkFilter.TODAY).ids)
    }

    @Test fun nextSevenDaysIncludeDeadlinesAndNeverDuplicateHomework() {
        val end = today.plusDays(6)
        val week = select(HomeworkFilter.WEEK, listOf(
            task("outside", today.plusDays(7)), task("deadline", today.minusDays(1), due = end),
            task("both", next, due = today), task("lesson", today, due = today.plusDays(7))))
        assertEquals(7, week.days.size)
        assertEquals(listOf("lesson", "both", "deadline"), week.ids)
        assertEquals(listOf(today, next, end), week.rows.map { it.date })
    }

    @Test fun hiddenWorkIsCountedSeparatelyAndCanBeRevealedWithinThatDate() {
        val onlyDone = listOf(tasks[1])
        val board = select(items = onlyDone, hidden = true)
        assertTrue(board.rows.isEmpty())
        assertEquals(1, board.total)
        assertEquals(1, board.hidden)
        assertEquals(1, board.marked)
        assertEquals(listOf("б"), select(items = onlyDone).ids)
        assertEquals(listOf("б"), select(HomeworkFilter.DONE, hidden = true).ids)
        assertEquals(0, select(HomeworkFilter.ACTIVE, hidden = true).hidden)
    }

    @Test fun failedRemovalIsReachableEvenIfDoneItemsAreHidden() {
        val pending = listOf(task("remove", done = true).copy(pendingCompletion = false),
            task("add").copy(pendingCompletion = true), task("done", done = true))
        val board = select(items = pending, hidden = true)
        assertEquals(listOf("remove", "add"), board.ids)
        assertEquals(1, board.hidden)
        assertEquals(2, board.marked)
        assertEquals(listOf("remove", "add"), select(HomeworkFilter.PENDING, pending, hidden = true).ids)
    }

    @Test fun sortByDeadlinePlacesUndatedLastAndRespectsTheDueDate() {
        val rows = listOf(task("undated", null), task("late", next, due = today.minusDays(2)),
            task("next"), task("done", today, true), task("today", next, due = today))
        assertEquals(listOf("late","today","next","undated"), select(HomeworkFilter.DEADLINE, rows).ids)
        assertEquals(listOf("late"), select(HomeworkFilter.OVERDUE, rows).ids)
        assertEquals(listOf("done","today"), select(HomeworkFilter.TODAY, rows).ids)
    }

    @Test fun countsRespectSubjectAndSearchIncludingSpellingAndDigitalTests() {
        val items = tasks + task("other").copy(subject = "История", hasDigitalTest = true)
        assertEquals(2, select(items = items, subject = "Геометрия", query = "еще по геометрии").total)
        assertEquals(1, select(items = items, subject = "История").total)
        assertEquals(0, select(items = items, query = "химия").total)
        assertEquals(listOf("other"), select(HomeworkFilter.DIGITAL, items).ids)
        assertEquals(listOf("other"), select(items = items, query = "истор").ids)
    }

    @Test fun storedStartPreferencesKeepTheirOldMeaning() {
        assertEquals(listOf(HomeworkFilter.NEXT, HomeworkFilter.DEADLINE, HomeworkFilter.ALL, HomeworkFilter.ACTIVE),
            (0..3).map(HomeworkFilter::initial))
        assertEquals(HomeworkFilter.NEXT, HomeworkFilter.initial(90))
    }
}
