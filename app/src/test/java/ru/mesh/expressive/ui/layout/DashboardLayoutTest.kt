package ru.mesh.expressive.ui.layout
import org.junit.Assert.*
import org.junit.Test
class DashboardLayoutTest {
    @Test fun defaultShowsAll() { val d=DashboardLayout.decode(""); assertEquals(7,d.order.size); assertEquals(d.order.toSet(),d.visible) }
    @Test fun hideAndRestore() { val d=DashboardLayout.decode(""); val hidden=d.toggle("SCHEDULE"); assertFalse("SCHEDULE" in hidden.visible); assertEquals(d,hidden.toggle("SCHEDULE")) }
    @Test fun movePreservesVisibility() { val d=DashboardLayout.decode("").toggle("SCHEDULE").move("SCHEDULE",-1); assertEquals(2,d.order.indexOf("SCHEDULE")); assertFalse("SCHEDULE" in d.visible) }
    @Test fun boundaryAndInvalidMoves() { val d=DashboardLayout.decode(""); assertEquals(d,d.move("DAY",-1)); assertEquals(d,d.move("VACATIONS",1)); assertEquals(d,d.move("bad",1)); assertEquals(d,d.move("DAY",0)) }
    @Test fun roundTrip() { val d=DashboardLayout.decode("").toggle("DAY").move("HOMEWORK",-1); assertEquals(d,DashboardLayout.decode(d.encode())) }
    @Test fun malformedAndDuplicateIds() { val d=DashboardLayout.decode("DAY,DAY,UNKNOWN|DAY,UNKNOWN"); assertEquals(7,d.order.size); assertEquals(setOf("DAY"),d.visible); assertEquals(DashboardLayout.decode(""),DashboardLayout.decode("garbage")) }
    @Test fun allHiddenAllowed() { assertTrue(DashboardLayout.decode("DAY|").visible.isEmpty()) }

    @Test fun preservesLegacySizesWhenExtendingLayout() {
        val old = DashboardLayout.decode("DAY,SCHEDULE|DAY,SCHEDULE|SCHEDULE:2")
        assertEquals(2, old.size("SCHEDULE"))
        val changed = old.moveTo("DAY", "SCHEDULE")
            .customize("SCHEDULE", DashboardBlockStyle(0x3C9A80, 82))
        val restored = DashboardLayout.decode(changed.encode())
        assertEquals(listOf("SCHEDULE", "DAY"), restored.order.take(2))
        assertEquals(old.visible, restored.visible)
        assertEquals(2, restored.size("SCHEDULE"))
        assertEquals(DashboardBlockStyle(0x3C9A80, 82), restored.style("SCHEDULE"))
    }

    @Test fun ignoresInvalidAppearance() {
        val restored = DashboardLayout.decode("DAY|DAY||DAY:13f125:2,OTHER:123456:80")
        assertEquals(setOf("DAY"), restored.visible)
        assertNull(restored.style("DAY"))
        assertNull(restored.style("OTHER"))
    }
}
