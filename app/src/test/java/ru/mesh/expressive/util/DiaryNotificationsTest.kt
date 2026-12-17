package ru.mesh.expressive.util

import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.data.model.MarkItem
import ru.mesh.expressive.ui.viewmodel.MainTab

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

    @Test fun notificationsOpenOnlyASupportedTabInTheirOwnDiary() {
        assertEquals(MainTab.CLASSMATES, notificationTab("a", "a", "CLASSMATES"))
        assertEquals(MainTab.MARKS, notificationTab("a", "a", "MARKS"))
        assertNull(notificationTab("a", "b", "MARKS"))
        assertNull(notificationTab(null, null, "MARKS"))
        assertNull(notificationTab("a", "a", "AUTH"))
        assertNull(notificationTab("a", "a", "SETTINGS"))
    }

    @Test fun exactMarkOnlyAndCorrectionRetainsItsDestination() {
        val mark = MarkItem(id = "42", subjectId = 10L, date = "2026-12-19", value = 4)
        val corrected = mark.copy(value = 5)
        val key = markNotificationKey("child", mark)
        assertEquals(corrected, findNotificationMark("child", key, listOf(mark.copy(id = "41"), corrected)))
        assertNull(findNotificationMark("other", key, listOf(corrected)))
        assertNull(findNotificationMark("child", key, listOf(corrected, corrected)))
        assertNull(findNotificationMark("child", key, listOf(mark.copy(date = "2026-12-18"))))
        assertNull(findNotificationMark("child", "", listOf(mark.copy(id = ""))))
    }
}
