package ru.mesh.expressive.util

import ru.mesh.expressive.data.model.MarkItem
import ru.mesh.expressive.data.model.SubjectSummary
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.time.temporal.TemporalAdjusters

private val fullDiaryDate = DateTimeFormatter.ofPattern("d.M.uuuu").withResolverStyle(ResolverStyle.STRICT)
private val shortDiaryDate = Regex("(\\d{1,2})\\.(\\d{1,2})")

internal fun LocalDate.mondayOfWeek(): LocalDate = with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

internal fun markDiaryDate(mark: MarkItem, today: LocalDate): LocalDate? {
    val input = mark.date.trim().substringBefore('T').substringBefore(' ')
    runCatching { LocalDate.parse(input) }.getOrNull()?.let { return it }
    runCatching { LocalDate.parse(input, fullDiaryDate) }.getOrNull()?.let { return it }
    val (day, month) = shortDiaryDate.matchEntire(input)?.destructured ?: return null
    val reference = mark.createdAt?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() } ?: today
    return (reference.year downTo reference.year - 1).firstNotNullOfOrNull { year ->
        runCatching { LocalDate.of(year, month.toInt(), day.toInt()) }.getOrNull()?.takeUnless { it.isAfter(reference) }
    }
}

internal fun weeklyMarksIndex(summaries: List<SubjectSummary>, today: LocalDate): Map<LocalDate, List<MarkItem>> {
    val seenIds = mutableSetOf<String>()
    val byDay = mutableMapOf<LocalDate, MutableList<MarkItem>>()
    summaries.forEach { subject ->
        val existing = subject.marks.toSet()
        val periodOnly = subject.periods.flatMap { it.marks }.distinct().filterNot(existing::contains)
        (subject.marks + periodOnly).forEach markLoop@ { raw ->
            val date = markDiaryDate(raw, today) ?: return@markLoop
            if (raw.id.isNotBlank() && !seenIds.add(raw.id)) return@markLoop
            val mark = raw.copy(
                date = date.toString(),
                subject = raw.subject.ifBlank { subject.subject.ifBlank { "Предмет" } },
                subjectId = raw.subjectId.takeIf { it != 0L } ?: subject.subjectId
            )
            byDay.getOrPut(date) { mutableListOf() }.add(mark)
        }
    }
    return byDay.mapValues { (_, marks) ->
        marks.sortedWith(compareBy<MarkItem> { it.subject.lowercase(java.util.Locale.ROOT) }
            .thenByDescending { it.createdAt.orEmpty() }.thenByDescending { it.id.toLongOrNull() ?: 0L })
    }
}
