package ru.mesh.expressive.util

import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.data.model.LessonScheduleItem
import ru.mesh.expressive.data.model.PersonalNoteTarget
import ru.mesh.expressive.ui.theme.UiCustomization
import ru.mesh.expressive.ui.theme.UiOption
import java.time.Instant
import java.time.ZoneOffset

class ReMeshCustomizationTest {
    @Test
    fun customizationRoundTripsAndInvalidKeysUseDefaults() {
        val options = UiCustomization.decode("CORNERS:3,DOCK_LABELS:2,ACCENT:999,UNKNOWN:1,GLASS_MOTION:x")
        assertEquals(28, options.radius)
        assertEquals(2, options[UiOption.DOCK_LABELS])
        assertNull(options.accent)
        val modified = options.update(UiOption.MARK_DETAIL, 2).update(UiOption.DOCK_LABELS, 0)
        assertEquals(modified, UiCustomization.decode(modified.encode()))
        assertTrue(modified.fullScreen(UiOption.MARK_DETAIL, false))
        assertFalse(modified.fullScreen(UiOption.LESSON_DETAIL, false))
    }

    @Test
    fun reminderShiftsWithScheduleAndSkipsCancellation() {
        val target = PersonalNoteTarget("homework:12", "Физика", 12)
        val now = Instant.parse("2026-11-30T07:00:00Z")
        val lesson = LessonScheduleItem(subject = "Физика", subjectId = 12, date = "2026-11-30", startTime = "09:00")
        assertEquals(Instant.parse("2026-11-30T08:45:00Z").toEpochMilli(),
            nextStudyReminder(target, listOf(lesson), now, ZoneOffset.UTC))
        assertEquals(Instant.parse("2026-11-30T10:15:00Z").toEpochMilli(),
            nextStudyReminder(target, listOf(lesson.copy(isCanceled = true), lesson.copy(startTime = "10:30")), now, ZoneOffset.UTC))
        assertEquals(now.toEpochMilli(), nextStudyReminder(target, listOf(lesson.copy(startTime = "07:05")), now, ZoneOffset.UTC))
        assertNull(nextStudyReminder(target, listOf(lesson.copy(isCanceled = true)), now, ZoneOffset.UTC))
    }
}
