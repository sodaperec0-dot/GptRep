package ru.mesh.expressive.util

import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.data.model.HomeworkItem
import ru.mesh.expressive.data.model.LessonScheduleItem

class LessonIdentityTest {
    private val date = "2026-12-16"
    private val lesson = LessonScheduleItem(id = "105", date = date, subject = "История", homework = "№ 11")
    private val work = HomeworkItem(subject = lesson.subject, rawTargetDate = date, description = "№ 11")
    private fun find(vararg lessons: LessonScheduleItem) =
        resolveHomeworkLesson(work, lessons.groupBy { it.date })

    @Test fun generatedKeyNeverBecomesRemoteId() {
        assertNull(lesson.copy(id = "ev_3_$date").remoteLessonId())
        assertNull(lesson.copy(id = "33_extra").remoteLessonId())
        assertNull(lesson.copy(id = "-15").remoteLessonId())
        assertNull(lesson.copy(id = "0").remoteLessonId())
        assertEquals(105L, lesson.remoteLessonId())
    }

    @Test fun doubleLessonNeedsUniqueEvidence() {
        assertNull(find(lesson, lesson.copy(id = "106")))
        assertEquals(105L, find(lesson.copy(id = "106", homework = "№ 12"), lesson))
        assertEquals(105L, find(lesson.copy(homework = null)))
    }

    @Test fun anotherWeekOrCancelledLessonCannotSupplyMaterials() {
        assertNull(find(lesson.copy(date = "2026-12-09")))
        assertNull(find(lesson.copy(isCanceled = true)))
        assertNull(find(lesson.copy(homework = "№ 33")))
        assertNull(find(lesson.copy(id = "ev_3_$date")))
    }
}
