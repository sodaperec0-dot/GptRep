package ru.mesh.expressive.data.model

import com.google.gson.Gson
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LessonReplacementTest {
    private val gson = Gson()

    @Test
    fun marksOnlyEventsExplicitlyFlaggedAsReplaced() {
        assertTrue(event("""{"replaced":true}""").isReplacement)
        assertFalse(event("""{"replaced":false}""").isReplacement)
        assertFalse(event("""{"replaced":null}""").isReplacement)
        assertFalse(event("""{"teacher":{"last_name":"Иванова"},"room_number":"210"}""").isReplacement)
    }

    @Test
    fun cancellationTakesPrecedenceOverReplacement() {
        assertFalse(event("""{"replaced":true,"cancelled":true}""").isReplacement)
        assertFalse(event("""{"replaced":true,"is_missed_lesson":true}""").isReplacement)
    }

    @Test
    fun oldCachedLessonsHaveNoReplacementFlag() {
        val lesson = gson.fromJson("""{"id":"1","subject":"Физика"}""", LessonScheduleItem::class.java)
        assertFalse(lesson.isReplacement)
        val saved = gson.toJson(lesson.copy(isReplacement = true))
        assertTrue(gson.fromJson(saved, LessonScheduleItem::class.java).isReplacement)
    }

    private fun event(json: String) = gson.fromJson(json, EventCalendarItemDTO::class.java)
}
