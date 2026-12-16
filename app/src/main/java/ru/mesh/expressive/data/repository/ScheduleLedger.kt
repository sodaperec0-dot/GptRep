package ru.mesh.expressive.data.repository

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import ru.mesh.expressive.data.model.LessonScheduleItem
import ru.mesh.expressive.data.remote.EpguDatamartResponse
import ru.mesh.expressive.data.remote.GosuslugiIntervalHelper
import java.time.LocalDate
import java.time.temporal.ChronoUnit

internal fun scheduleDates(begin: String, end: String): Set<String> {
    val first = runCatching { LocalDate.parse(begin) }.getOrNull() ?: return emptySet()
    val last = runCatching { LocalDate.parse(end) }.getOrNull() ?: return emptySet()
    val length = ChronoUnit.DAYS.between(first, last)
    if (length !in 0..120) return emptySet()
    return (0..length).mapTo(linkedSetOf()) { first.plusDays(it).toString() }
}

internal fun coveredDatamartDays(
    responses: List<EpguDatamartResponse>, student: String, type: String, requested: Set<String>
): Set<String> {
    val intervals = responses.filter {
        it.objType == type && it.studentId == student && it.data != null && !it.dataStatus.equals("error", true)
    }.mapTo(mutableSetOf()) { it.intervalId }
    return requested.filterTo(linkedSetOf()) {
        GosuslugiIntervalHelper.intervalIdForDate(LocalDate.parse(it)) in intervals
    }
}

/** Keep successful overlapping reads in request order, including valid empty days. */
internal class ScheduleLedger {
    private val schedule = MutableStateFlow<Map<String, List<LessonScheduleItem>>>(emptyMap())
    val days = schedule.asStateFlow()
    private var revision = 0L
    private var minimumRead = 0L
    private val applied = mutableMapOf<String, Long>()

    @Synchronized fun startRead() = ++revision

    @Synchronized fun reset(value: Map<String, List<LessonScheduleItem>>) {
        minimumRead = ++revision
        applied.clear()
        schedule.value = value
    }

    @Synchronized fun merge(
        read: Long, covered: Set<String>, events: Map<String, List<LessonScheduleItem>>,
        persist: (Map<String, List<LessonScheduleItem>>, Set<String>) -> Unit = { _, _ -> }
    ): Set<String> {
        if (read < minimumRead) return emptySet()
        val accepted = covered.filterTo(linkedSetOf()) { read > (applied[it] ?: 0L) }
        if (accepted.isEmpty()) return emptySet()
        val updated = schedule.value + accepted.associateWith { events[it].orEmpty() }
        persist(updated, accepted)
        accepted.forEach { applied[it] = read }
        schedule.value = updated
        return accepted
    }
}

internal fun validCalendarDate(start: String?): Boolean =
    start != null && runCatching { LocalDate.parse(start.take(10)) }.isSuccess

internal fun EpguDatamartResponse.belongsTo(student: String): Boolean =
    (studentId.isNullOrBlank() || studentId == student) && data != null && !dataStatus.equals("error", true)
