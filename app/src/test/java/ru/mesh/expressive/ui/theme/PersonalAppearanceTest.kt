package ru.mesh.expressive.ui.theme

import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.ui.layout.DashboardLayout
import ru.mesh.expressive.ui.components.RadialDestination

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
    fun islandOptionsSurviveAppearanceRoundTripAndPreserveLegacyDefaults() {
        val existing = UiCustomization.decode("AURORA_ISLAND:1,CORNERS:2")
        assertEquals(0, existing[UiOption.ISLAND_WIDTH])
        assertEquals(0, existing[UiOption.ISLAND_FINISH])
        assertEquals(0, existing[UiOption.ISLAND_MARK_DETAILS])

        val saved = existing
            .update(UiOption.ISLAND_WIDTH, 2)
            .update(UiOption.ISLAND_FINISH, 1)
            .update(UiOption.ISLAND_MARK_DETAILS, 1)
        val loaded = UiCustomization.decode(saved.encode())
        assertEquals(saved, loaded)
        assertEquals(1, loaded[UiOption.AURORA_ISLAND])
        assertEquals(2, loaded[UiOption.CORNERS])
        assertEquals(0, UiCustomization.decode("ISLAND_WIDTH:99")[UiOption.ISLAND_WIDTH])
    }

    @Test
    fun glassAndRadialSettingsSurviveLegacyPresetRoundTrip() {
        val legacy = UiCustomization.decode("CORNERS:2,GLASS_CARD:2,GLASS_DOCK_PERCENT:78")
        assertNull(legacy.radialOrder)
        assertEquals(0, legacy[UiOption.GLASS_MATERIAL])
        assertEquals(0, legacy[UiOption.GLASS_QUALITY])
        val order = listOf(RadialDestination.NOTES, RadialDestination.HOMEWORK, RadialDestination.GLASS)
        val changed = legacy.update(UiOption.GLASS_MATERIAL, 5)
            .update(UiOption.GLASS_QUALITY, 4)
            .update(UiOption.RADIAL_LABELS, 1)
            .withRadialOrder(RadialDestination.encode(order))
        val restored = UiCustomization.decode(changed.encode())
        assertEquals(changed, restored)
        assertEquals(order, RadialDestination.decode(restored.radialOrder))
        assertEquals(.78f, restored.glassAlpha(UiOption.GLASS_DOCK, .6f))
        assertEquals(RadialDestination.standard, RadialDestination.decode(restored.withRadialOrder(null).radialOrder))
        assertEquals(RadialDestination.standard, RadialDestination.decode(Int.MAX_VALUE))
    }

    @Test
    fun circlePlacesEveryDefaultAndCustomAction() {
        val standard = RadialDestination.standard
        assertEquals(5, standard.size)
        assertEquals(RadialDestination.NAVIGATION, standard.last())
        for (count in 5..6) {
            val points = List(count) { ru.mesh.expressive.shared.AuroraFluid.radialPoint(it, count) }
            assertEquals(count, points.distinct().size)
            points.forEach { (x, y) -> assertEquals(1f, x * x + y * y, .0001f) }
        }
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
