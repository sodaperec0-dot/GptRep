package ru.mesh.expressive.util

import ru.mesh.expressive.data.model.HomeworkItem
import java.time.LocalDate

/** Stable choices. The date displayed by NEXT is resolved from the timetable. */
internal enum class HomeworkFilter {
    NEXT, ACTIVE, ALL, DONE, TODAY, WEEK, OVERDUE, DEADLINE, DIGITAL, PENDING;

    companion object {
        fun initial(setting: Int) = when (setting) {
            1 -> DEADLINE
            2 -> ALL
            3 -> ACTIVE
            else -> NEXT
        }
    }
}

internal data class HomeworkRow(val task: HomeworkItem, val date: LocalDate?)

internal data class HomeworkBoard(
    val days: List<LocalDate>,
    val rows: List<HomeworkRow>,
    val total: Int,
    val marked: Int,
    val hidden: Int
)

/** Match the date, text and subject first. Hiding checks affects visibility only. */
internal fun buildHomeworkBoard(
    tasks: List<HomeworkItem>, today: LocalDate, next: LocalDate, filter: HomeworkFilter,
    subject: String = "", query: String = "", hideCompleted: Boolean = false
): HomeworkBoard {
    val days = when (filter) {
        HomeworkFilter.TODAY -> listOf(today)
        HomeworkFilter.NEXT -> listOf(next)
        HomeworkFilter.WEEK -> List(7) { today.plusDays(it.toLong()) }
        else -> emptyList()
    }
    val search = query.trim()
    val matches = tasks.mapNotNull { task ->
        if (subject.isNotBlank() && task.subject != subject) return@mapNotNull null
        if (search.isNotEmpty()) {
            val text = "${task.subject} ${task.description}"
            if (!text.contains(search, ignoreCase = true) && !diarySearchMatches(search, text)) return@mapNotNull null
        }
        val lesson = homeworkDueDay(task)
        val due = homeworkDeadline(task)
        val include = when (filter) {
            HomeworkFilter.ACTIVE, HomeworkFilter.DEADLINE -> !task.isDone
            HomeworkFilter.DONE -> task.isDone
            HomeworkFilter.OVERDUE -> !task.isDone && due != null && due < today
            HomeworkFilter.DIGITAL -> task.hasDigitalTest
            HomeworkFilter.PENDING -> task.pendingCompletion != null
            HomeworkFilter.ALL -> true
            else -> lesson in days || due in days
        }
        if (!include) return@mapNotNull null
        val group = when {
            filter == HomeworkFilter.DEADLINE || filter == HomeworkFilter.OVERDUE -> due
            days.isNotEmpty() && lesson !in days -> due
            else -> lesson
        }
        HomeworkRow(task, group)
    }
    val visible = matches.filterNot { row ->
        // A failed removal still has the old check. It must remain reachable for an explicit retry.
        hideCompleted && filter != HomeworkFilter.DONE && row.task.isDone && row.task.pendingCompletion == null
    }.sortedWith(compareBy({ it.date ?: LocalDate.MAX }, { it.task.subject }))
    return HomeworkBoard(days, visible, matches.size, matches.count { it.task.isDone }, matches.size - visible.size)
}
