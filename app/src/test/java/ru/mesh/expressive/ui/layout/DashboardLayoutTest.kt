package ru.mesh.expressive.ui.layout
import org.junit.Assert.*
import org.junit.Test
class DashboardLayoutTest {
    @Test fun defaultShowsAll() { val d=DashboardLayout.decode(""); assertEquals(6,d.order.size); assertEquals(d.order.toSet(),d.visible) }
    @Test fun hideAndRestore() { val d=DashboardLayout.decode(""); val hidden=d.toggle("SCHEDULE"); assertFalse("SCHEDULE" in hidden.visible); assertEquals(d,hidden.toggle("SCHEDULE")) }
    @Test fun movePreservesVisibility() { val d=DashboardLayout.decode("").toggle("SCHEDULE").move("SCHEDULE",-1); assertEquals(1,d.order.indexOf("SCHEDULE")); assertFalse("SCHEDULE" in d.visible) }
    @Test fun boundaryAndInvalidMoves() { val d=DashboardLayout.decode(""); assertEquals(d,d.move("DAY",-1)); assertEquals(d,d.move("VACATIONS",1)); assertEquals(d,d.move("bad",1)); assertEquals(d,d.move("DAY",0)) }
    @Test fun roundTrip() { val d=DashboardLayout.decode("").toggle("DAY").move("HOMEWORK",-1); assertEquals(d,DashboardLayout.decode(d.encode())) }
    @Test fun malformedAndDuplicateIds() { val d=DashboardLayout.decode("DAY,DAY,UNKNOWN|DAY,UNKNOWN"); assertEquals(6,d.order.size); assertEquals(setOf("DAY"),d.visible); assertEquals(DashboardLayout.decode(""),DashboardLayout.decode("garbage")) }
    @Test fun allHiddenAllowed() { assertTrue(DashboardLayout.decode("DAY|").visible.isEmpty()) }
}
