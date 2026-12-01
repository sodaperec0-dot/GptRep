package ru.mesh.expressive.ui.screens

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class VipAgentTest {
    private val now=Instant.parse("2026-12-01T17:00:00Z")
    @Test fun resolvesLocalReminder() {
        assertEquals(Instant.parse("2026-12-02T05:00:00Z"),vipReminderInstant("2026-12-02T08:00","Europe/Moscow",now))
    }
    @Test fun rejectsPastOrAmbiguousReminder() {
        assertNull(vipReminderInstant("2026-12-01T18:00","Europe/Moscow",now))
        assertNull(vipReminderInstant("2027-03-14T02:30","America/New_York",now))
        assertNull(vipReminderInstant("2027-11-07T01:30","America/New_York",now))
    }
    @Test fun diaryHistoryRequiresNewConsent() {
        val messages=vipAppend(emptyList(),"a","Задания?","Ответ",1,diary=true).single().messages
        assertTrue(vipContext(messages,"Что дальше?").isEmpty())
        assertEquals(messages,vipContext(messages,"Что дальше?",allowDiary=true))
    }
    @Test fun recordsActualResultOnlyInMatchingDiaryChat() {
        val chats=vipAppend(emptyList(),"a","Выполни","Предлагаю",1,diary=true)
        assertEquals(chats,vipRecordAction(chats,"b","Отменено"))
        assertTrue(vipRecordAction(chats,"a","Отменено").single().messages.last().content.endsWith("Отменено"))
    }
}
