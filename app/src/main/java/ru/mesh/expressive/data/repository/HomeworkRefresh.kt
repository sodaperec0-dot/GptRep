package ru.mesh.expressive.data.repository

import ru.mesh.expressive.data.model.HomeworkItem

internal fun calendarHomeworkDone(executed: Int?, total: Int?): Boolean =
    total != null && total > 0 && executed != null && executed >= total

/** Null means no authoritative payload. An explicit empty list is a valid response. */
internal fun refreshedHomework(
    cached: List<HomeworkItem>,
    primary: List<HomeworkItem>?,
    calendar: List<HomeworkItem>
): List<HomeworkItem> = mergeHomeworkLists(primary ?: cached, calendar)
