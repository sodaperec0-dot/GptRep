package ru.mesh.expressive.util

import java.time.DayOfWeek
import java.time.LocalDate

internal data class DashboardDates(
    val tomorrow: LocalDate,
    val nextSchoolDay: LocalDate
) {
    val includesWeekend: Boolean get() = tomorrow != nextSchoolDay
}

/** Mirrors the existing five-day-school-week assumption, without 24-hour millisecond arithmetic. */
internal fun dashboardDates(today: LocalDate): DashboardDates {
    val tomorrow = today.plusDays(1)
    val next = when (tomorrow.dayOfWeek) {
        DayOfWeek.SATURDAY -> tomorrow.plusDays(2)
        DayOfWeek.SUNDAY -> tomorrow.plusDays(1)
        else -> tomorrow
    }
    return DashboardDates(tomorrow, next)
}

/** Only infer a later school day from an actual, non-cancelled lesson. */
internal fun nextKnownDay(today: LocalDate, teachingDays: Collection<String>): LocalDate =
    teachingDays.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
        .filter { it > today }.minOrNull() ?: today.plusDays(1)
