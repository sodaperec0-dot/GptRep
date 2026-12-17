package ru.mesh.expressive.util

import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.data.model.LessonScheduleItem
import java.time.LocalDate
import java.time.ZoneId
import ru.mesh.expressive.data.model.PersonalNoteKind
import ru.mesh.expressive.data.model.PersonalNoteTarget
import ru.mesh.expressive.data.model.PersonalStudyNote

class DiaryNavigationTest {
    private val friday = LocalDate.of(2026, 12, 18)
    private val lesson = LessonScheduleItem(id = "item", subject = "Урок", startTime = "9:00", endTime = "9:45")

    @Test fun restoredDatesAreSafeAndNewTargetsWinOnlyOnTheActiveScreen() {
        assertNull(diaryDateOrNull("bad"))
        assertNull(diaryDateOrNull(null))
        val pinned = friday.minusDays(1).toString()
        val jump = friday.plusWeeks(1)
        assertEquals(jump, preparationDate(friday, pinned, jump.toString(), active = true))
        assertEquals(friday.minusDays(1), preparationDate(friday, pinned, jump.toString(), active = false))
        assertEquals(friday, preparationDate(friday, "bad", null, active = true))
    }

    @Test fun restoringAutoSelectionTracksTheNextActualLesson() {
        val monday = friday.plusDays(3)
        val schedule = mapOf(monday.toString() to listOf(lesson))
        assertEquals(monday, preparationDate(nextLessonDate(friday, schedule), null, null, active = true))
        assertEquals(friday, preparationDate(monday, friday.toString(), null, active = true))
    }

    @Test fun datedNotesStayWithTheirLessonAndUndatedRemindersUseTheLocalDay() {
        val zone = ZoneId.of("Europe/Moscow")
        val note = PersonalStudyNote(PersonalNoteTarget("n", "Физика", 1L), PersonalNoteKind.REMINDER,
            "Задать вопрос", friday.atTime(22, 0).atZone(ZoneId.of("UTC")).toInstant().toEpochMilli())
        val dated = note.copy(target = note.target.copy(key = "lesson", lessonDate = friday.toString()))
        val notes = listOf(note, dated, note.copy(remindAt = null))
        assertEquals(listOf(note), notes.notesOn(friday.plusDays(1), zone))
        assertEquals(listOf(dated), notes.notesOn(friday, zone))
    }

    @Test fun datePickerAlwaysUsesUtcMidnightEvenOnTimeChanges() {
        val leap = LocalDate.of(2024, 2, 29)
        for (day in listOf(LocalDate.of(1969,12,31), leap, LocalDate.of(2027,3,28), LocalDate.of(2027,10,31))) {
            val utc = day.atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli()
            assertEquals(utc, day.pickerMillis())
            assertEquals(day, pickerDate(utc))
            assertEquals(day, pickerDate(utc + 86_399_999))
        }
        assertNull(pickerDate(null))
        assertNull(pickerDate(Long.MAX_VALUE))
    }

    @Test fun weekNavigationPreservesWeekdayIncludingNewYearAndUnconfirmedDays() {
        val fridayAfter = friday.plusWeeks(2)
        assertEquals(1, fridayAfter.dayOfMonth)
        assertEquals(fridayAfter, moveScheduleWeek(friday, 2, friday, emptySet(), emptyMap(), true))
        assertEquals(friday, moveScheduleWeek(fridayAfter, -2, friday, emptySet(), emptyMap(), false))
    }

    @Test fun hiddenEmptyDayOnlyMovesWhenItReallyIsEmpty() {
        val next = friday.plusWeeks(1)
        val dates = scheduleWeek(next)
        val coverage = dates.mapTo(mutableSetOf()) { it.toString() }
        val rows = dates.associate { it.toString() to emptyList<LessonScheduleItem>() } +
            (dates[2].toString() to listOf(lesson.copy(date = dates[2].toString())))
        assertEquals(dates[2], moveScheduleWeek(friday, 1, friday, coverage, rows, true))
        assertEquals(next, moveScheduleWeek(friday, 1, friday, coverage - next.toString(), rows, true))
        assertEquals(next, moveScheduleWeek(friday, 1, next, coverage, rows, true))
        assertEquals(next, moveScheduleWeek(friday, 1, friday, coverage, rows, false))
    }
}
