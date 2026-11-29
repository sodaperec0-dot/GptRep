package ru.mesh.expressive.util

import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.data.model.LessonScheduleItem
import ru.mesh.expressive.ui.layout.decodeDockTabs
import ru.mesh.expressive.ui.layout.defaultDockTabs
import ru.mesh.expressive.ui.layout.encodeDockTabs
import ru.mesh.expressive.ui.viewmodel.MainTab
import java.time.LocalTime

class DailyRedesignTest {
    @Test
    fun dockRestoresOrderAndRepairsDuplicatesAndUnknownTabs() {
        assertEquals(defaultDockTabs, decodeDockTabs(""))
        val custom = decodeDockTabs("TOMORROW,MARKS,AUTH,MARKS,REMOVED")
        assertEquals(listOf(MainTab.TOMORROW, MainTab.MARKS, MainTab.DASHBOARD, MainTab.SCHEDULE), custom)
        assertEquals(custom, decodeDockTabs(custom.encodeDockTabs()))
    }

    @Test
    fun highlightOngoingThenNextThenTomorrowAndSkipCancellation() {
        val algebra = LessonScheduleItem(subject = "Алгебра", startTime = "8:30", endTime = "09:15")
        val canceled = LessonScheduleItem(subject = "Физика", startTime = "09:20", endTime = "10:00", isCanceled = true)
        val geography = LessonScheduleItem(subject = "География", startTime = "10:00", endTime = "10:45")
        val today = listOf(geography, canceled, algebra)
        val tomorrow = listOf(algebra.copy(subject = "История"))
        assertEquals(algebra, upcomingLesson(today, tomorrow, LocalTime.of(8, 50))?.lesson)
        assertEquals(geography, upcomingLesson(today, tomorrow, LocalTime.of(9, 15))?.lesson)
        assertEquals("История", upcomingLesson(today, tomorrow, LocalTime.of(10, 45))?.lesson?.subject)
        assertNull(upcomingLesson(listOf(canceled), emptyList(), LocalTime.of(8, 0)))
    }
}
