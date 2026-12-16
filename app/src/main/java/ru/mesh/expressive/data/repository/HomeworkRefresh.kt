package ru.mesh.expressive.data.repository

import ru.mesh.expressive.data.model.HomeworkItem
import ru.mesh.expressive.data.model.HomeworkCoverage
import ru.mesh.expressive.util.homeworkDueDay

internal fun calendarHomeworkDone(executed: Int?, total: Int?): Boolean =
    total != null && total > 0 && executed != null && executed >= total

/** Null means no authoritative payload. An explicit empty list is a valid response. */
internal fun refreshedHomework(
    cached: List<HomeworkItem>,
    primary: List<HomeworkItem>?,
    calendar: List<HomeworkItem>
): List<HomeworkItem> = mergeHomeworkLists(primary ?: cached, calendar)

/** A missing week is not an empty week. A rescheduled item follows its stable ID. */
internal fun mergeHomeworkWindow(
    cached: List<HomeworkItem>, incoming: List<HomeworkItem>, coverage: HomeworkCoverage
): List<HomeworkItem> {
    if (coverage.complete) return incoming
    val receivedIds = incoming.mapNotNullTo(mutableSetOf()) { it.id.takeIf(String::isNotBlank) }
    val unidentified = incoming.filter { it.id.isBlank() }.toSet()
    return incoming + cached.filterNot { old ->
        old.id in receivedIds || old in unidentified || homeworkDueDay(old)?.let(coverage::covers) == true
    }
}
