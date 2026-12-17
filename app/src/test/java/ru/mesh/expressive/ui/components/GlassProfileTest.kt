package ru.mesh.expressive.ui.components

import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.ui.theme.UiCustomization
import ru.mesh.expressive.ui.theme.UiOption
import ru.mesh.expressive.shared.MotionTuning

class GlassProfileTest {
    private val defaults = UiCustomization()

    @Test fun smallLensesKeepAFlatCentreAndNeverSamplePastIt() {
        for (size in listOf(0f, 1f, 12f, 44f, 720f)) {
            val lens = glassProfile(size, bend = 15f, bevel = 24f, dispersion = 2f)
            assertTrue(lens.bevel in 0f..size * .45f)
            assertTrue(lens.bend >= 0f && lens.bend + lens.dispersion <= lens.bevel)
        }
        assertEquals(GlassProfile(10f, 22f, 1.2f), glassProfile(100f, 10f, 22f, 1.2f))
    }

    @Test fun disablingRefractionAlsoDisablesColourSeparation() {
        val flat = glassProfile(120f, bend = 0f, bevel = 22f, dispersion = 1.2f)
        assertEquals(0f, flat.bend, 0f)
        assertEquals(0f, flat.dispersion, 0f)
    }

    @Test fun touchResponseHonoursStaticLightAccessibilityAndPower() {
        assertTrue(defaults.glassResponse > 0f)
        assertTrue(defaults.update(UiOption.REACTIVE_GLASS, 2).glassResponse > defaults.glassResponse)
        for ((option, value) in listOf(UiOption.REACTIVE_GLASS to 1, UiOption.GLASS_MOTION to 2,
            UiOption.HIGH_CONTRAST to 1, UiOption.GLASS_QUALITY to 1, UiOption.FOCUS_MODE to 1)) {
            assertEquals(option.name, 0f, defaults.update(option, value).glassResponse, 0f)
        }
        assertEquals(0f, defaults.withMotionTuning(MotionTuning(100, 40, 0)).glassResponse, 0f)
    }
}
