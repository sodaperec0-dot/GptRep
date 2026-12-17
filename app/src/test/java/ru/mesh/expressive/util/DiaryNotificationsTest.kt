package ru.mesh.expressive.util

import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class DiaryNotificationsTest {
    @Test fun mixedEventsAreFilteredBeforeMarkingAnythingSeen() {
        val rows = JsonParser.parseString("""[
            {"student_id":11, "id":1, "event_type":"create_mark"},
            {"student_id":"22", "id":2, "event_type":"create_mark"},
            {"student_id":null, "id":3, "event_type":"update_mark"},
            {"event_id":"4", "id":null, "event_type":"create_mark"},
            {"event_id":"4", "event_type":"create_mark"},
            {"id":5}, {"event_type":"create_mark"}, null
        ]""").asJsonArray
        assertEquals(listOf("1", "4"), notificationEvents(rows, 11).keys.toList())
    }
}
