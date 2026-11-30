package ru.mesh.expressive.ui.theme

import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.ui.layout.DashboardLayout

class PersonalAppearanceTest {
    @Test
    fun userColorsRoundTripAlongsideExistingOptions() {
        val old = UiCustomization.decode("CORNERS:2,DENSITY:1")
        val colors = old.withColor(AppColorRole.PRIMARY, "#000000").withColor(AppColorRole.SURFACE, "#bed3c1")
        val saved = UiCustomization.decode(colors.encode())
        assertEquals(0xFF000000L, saved.customColor(AppColorRole.PRIMARY))
        assertEquals(0xFFBED3C1L, saved.customColor(AppColorRole.SURFACE))
        assertEquals(2, saved[UiOption.CORNERS])
        assertEquals(1, saved[UiOption.DENSITY])
        assertEquals(saved, saved.withColor(AppColorRole.PRIMARY, "#xyz"))
        assertNull(saved.withColor(AppColorRole.PRIMARY, null).customColor(AppColorRole.PRIMARY))
    }

    @Test
    fun blockSizesPreserveOrderAndVisibilityOnExistingLayouts() {
        val old = DashboardLayout.decode("SUMMARY,DAY|SUMMARY")
        val saved = DashboardLayout.decode(old.resize("SUMMARY").resize("DAY").resize("DAY").encode())
        assertEquals(2, saved.size("SUMMARY"))
        assertEquals(0, saved.size("DAY"))
        assertEquals(1, saved.size("SERVICES"))
        assertEquals(old.order, saved.order)
        assertEquals(old.visible, saved.visible)
    }
}
