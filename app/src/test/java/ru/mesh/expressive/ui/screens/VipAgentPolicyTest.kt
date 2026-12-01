package ru.mesh.expressive.ui.screens

import java.time.LocalDateTime
import org.junit.Assert.*
import org.junit.Test

class VipAgentPolicyTest {
    private val now = LocalDateTime.parse("2026-12-01T17:00")
    @Test fun explicitMatchingHomework() {
        assertTrue(VipAgentPolicy.allows("Отметь математику выполненной","Математика","set_homework_done",true,null,now))
        assertTrue(VipAgentPolicy.allows("Сними галочку по математике","Математика","set_homework_done",false,null,now))
    }
    @Test fun wrongSubjectOrStatusRejected() {
        assertFalse(VipAgentPolicy.allows("Отметь физику выполненной","Математика","set_homework_done",true,null,now))
        assertFalse(VipAgentPolicy.allows("Отметь математику невыполненной","Математика","set_homework_done",true,null,now))
    }
    @Test fun conditionalAndReadOnlyNotAuthorized() {
        assertFalse(VipAgentPolicy.allows("Если я сделаю, отметь математику выполненной","Математика","set_homework_done",true,null,now))
        assertFalse(VipAgentPolicy.allows("Что задали по математике?","Математика","set_homework_done",true,null,now))
        assertFalse(VipAgentPolicy.allows("Не отмечай математику выполненной","Математика","set_homework_done",true,null,now))
    }
    @Test fun exactReminderTime() {
        val q="Напомни завтра в 18:30 сделать математику"
        assertTrue(VipAgentPolicy.allows(q,"Математика","set_reminder",null,LocalDateTime.parse("2026-12-02T18:30"),now))
        assertFalse(VipAgentPolicy.allows(q,"Математика","set_reminder",null,LocalDateTime.parse("2026-12-02T19:30"),now))
        assertFalse(VipAgentPolicy.allows(q,"Физика","set_reminder",null,LocalDateTime.parse("2026-12-02T18:30"),now))
    }
    @Test fun clearReminder() {
        assertTrue(VipAgentPolicy.allows("Отключи напоминание по математике","Математика","clear_reminder",null,null,now))
        assertFalse(VipAgentPolicy.allows("Покажи напоминание по математике","Математика","clear_reminder",null,null,now))
    }
}
