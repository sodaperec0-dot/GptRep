package ru.mesh.expressive.util

import java.time.LocalDate
import java.time.ZoneId
import java.time.Instant
import ru.mesh.expressive.data.model.PersonalStudyNote
import ru.mesh.expressive.data.model.AttendanceDayRecord

private const val DAY_MILLIS = 86_400_000L
internal val pickerYears = 1900..2100

/** Material date pickers store UTC calendar days, independent of the device zone. */
internal fun LocalDate.pickerMillis(): Long = toEpochDay() * DAY_MILLIS

internal fun pickerDate(millis: Long?): LocalDate? = millis?.let {
    LocalDate.ofEpochDay(Math.floorDiv(it, DAY_MILLIS)).takeIf { date -> date.year in pickerYears }
}

internal fun diaryDateOrNull(saved: String?): LocalDate? =
    saved?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

/** Unknown dates must stay selectable. A missing request is not a free day. */
internal fun moveScheduleWeek(
    selected: LocalDate, delta: Long, today: LocalDate, covered: Set<String>,
    schedule: DiarySchedule, hideEmpty: Boolean
): LocalDate {
    val sameWeekday = selected.plusWeeks(delta)
    fun visible(date: LocalDate): Boolean {
        val key = date.toString()
        val confirmedEmpty = key in covered && schedule[key]?.isEmpty() == true
        return date == today || !confirmedEmpty
    }
    if (!hideEmpty || visible(sameWeekday)) return sameWeekday
    return scheduleWeek(sameWeekday).filter(::visible)
        .minByOrNull { kotlin.math.abs(it.dayOfWeek.value - sameWeekday.dayOfWeek.value) } ?: sameWeekday
}

internal fun preparationDate(next: LocalDate, saved: String?, target: String?, active: Boolean): LocalDate =
    diaryDateOrNull(target.takeIf { active }) ?: diaryDateOrNull(saved) ?: next

internal fun List<PersonalStudyNote>.notesOn(date: LocalDate, zone: ZoneId): List<PersonalStudyNote> = filter { note ->
    val day = diaryDateOrNull(note.target.lessonDate) ?: note.remindAt?.let {
        Instant.ofEpochMilli(it).atZone(zone).toLocalDate()
    }
    day == date
}

internal fun DiarySchedule.withAttendance(days: List<AttendanceDayRecord>): DiarySchedule {
    if (days.isEmpty()) return this
    val byDay = days.associateBy { it.rawDate }
    return mapValues { (day, lessons) -> applyScheduleAttendance(lessons, byDay[day]) }
}
