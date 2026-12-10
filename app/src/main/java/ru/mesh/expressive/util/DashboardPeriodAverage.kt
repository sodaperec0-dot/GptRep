package ru.mesh.expressive.util

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import ru.mesh.expressive.data.model.SubjectSummary

/** Average of subject averages, over locally loaded marks only. Never invent missing grades. */
internal fun dashboardPeriodAverage(subjects: List<SubjectSummary>, from: LocalDate, until: LocalDate, weighted: Boolean): Double? {
    if (from > until) return null
    val values = subjects.mapNotNull { subject ->
        val marks = subject.marks.filter { mark ->
            val date = runCatching { LocalDate.parse(mark.date) }.getOrNull()
                ?: runCatching { OffsetDateTime.parse(mark.date).toLocalDate() }.getOrNull()
                ?: runCatching { LocalDateTime.parse(mark.date).toLocalDate() }.getOrNull()
            date != null && date in from..until
        }
        if (marks.isEmpty()) null else subject.copy(marks = marks, averageMark = 0.0).getEffectiveAverage(weighted).takeIf { it.isFinite() && it in 2.0..5.0 }
    }
    return values.takeIf { it.isNotEmpty() }?.average()
}
