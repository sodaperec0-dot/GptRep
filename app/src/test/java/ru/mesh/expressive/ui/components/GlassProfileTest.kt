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

    @Test fun qualityPresetsScaleSamplingAndDispersionSafely() {
        assertEquals(1f, glassSamplingScale(4), 0f)
        assertTrue(glassSamplingScale(3) > glassSamplingScale(0))
        assertTrue(glassSamplingScale(0) > glassSamplingScale(2))
        assertTrue(glassSamplingScale(2) > glassSamplingScale(1))

        assertEquals(0f, glassDispersionScale(1, true), 0f)
        assertEquals(0f, glassDispersionScale(2, true), 0f)
        assertTrue(glassDispersionScale(0, false) > 0f)
        assertTrue(glassDispersionScale(0, true) > glassDispersionScale(0, false))
        assertTrue(glassDispersionScale(3, true) > glassDispersionScale(3, false))
        assertEquals(1f, glassDispersionScale(4, false), 0f)
    }

    @Test fun geometryHelpersClampOvershootAndInvalidInputs() {
        assertEquals(.28f, causticShoulderPhase(null), 0f)
        assertEquals(.28f, causticShoulderPhase(Float.NaN), 0f)
        assertEquals(0f, causticShoulderPhase(-.5f), 0f)
        assertEquals(1f, causticShoulderPhase(2f), 0f)

        assertEquals(0f, insetCornerRadius(2f, 5f), 0f)
        assertEquals(0f, insetCornerRadius(Float.NaN, 2f), 0f)
        assertEquals(14f, insetCornerRadius(18f, 4f), 0f)

        assertEquals(0f, clampSlotPosition(2f, 0), 0f)
        assertEquals(0f, clampSlotPosition(2f, 1), 0f)
        assertEquals(0f, clampSlotPosition(Float.NaN, 4), 0f)
        assertEquals(0f, clampSlotPosition(-.4f, 4), 0f)
        assertEquals(3f, clampSlotPosition(3.6f, 4), 0f)
        assertEquals(1.5f, clampSlotPosition(1.5f, 4), 0f)
    }

    @Test fun rippleExpandsMonotonicallyAndRespectsBounds() {
        val disabled = rippleSample(.4f, 1f, 0f)
        assertEquals(0f, disabled.ringAlpha, 0f)
        assertEquals(0f, disabled.coreAlpha, 0f)
        assertEquals(0f, disabled.rimAlpha, 0f)

        val invalid = rippleSample(Float.NaN, Float.POSITIVE_INFINITY, Float.NaN)
        assertEquals(0f, invalid.ringAlpha, 0f)
        assertEquals(0f, invalid.rimAlpha, 0f)

        val start = rippleSample(0f, 1f, 1f)
        val mid = rippleSample(.35f, 1f, 1f)
        val end = rippleSample(1f, 1f, 1f)
        assertTrue(start.radiusFraction < mid.radiusFraction)
        assertTrue(mid.radiusFraction < end.radiusFraction)
        assertTrue(start.rimAlpha < mid.rimAlpha)
        assertTrue(mid.rimAlpha < end.rimAlpha)
        assertTrue(mid.coreAlpha > end.coreAlpha)
        for (sample in listOf(start, mid, end)) {
            assertTrue(sample.ringAlpha in 0f..1f)
            assertTrue(sample.coreAlpha in 0f..1f)
            assertTrue(sample.rimAlpha in 0f..1f)
        }
    }

    @Test fun pressPhysicsAreStifferOnPressAndBoundedAcrossTuningExtremes() {
        val press = pressPhysics(MotionTuning(100, 40, 25), pressing = true)
        val release = pressPhysics(MotionTuning(100, 40, 25), pressing = false)
        assertTrue(press.stiffness > release.stiffness)
        assertTrue(press.dampingRatio > release.dampingRatio)
        assertTrue(press.pressDipFraction > 0f)
        assertEquals(0f, release.pressDipFraction, 0f)

        val flat = pressPhysics(MotionTuning(100, 40, 0), pressing = true)
        assertEquals(0f, flat.pressDipFraction, 0f)

        for (speed in listOf(0, 50, 100, 150, 300)) {
            for (spring in listOf(-10, 0, 40, 100, 200)) {
                for (depth in listOf(-10, 0, 25, 100, 200)) {
                    val down = pressPhysics(MotionTuning(speed, spring, depth), pressing = true)
                    val up = pressPhysics(MotionTuning(speed, spring, depth), pressing = false)
                    assertTrue(down.dampingRatio in .5f..1f && up.dampingRatio in .5f..1f)
                    assertTrue(down.stiffness >= 180f && up.stiffness >= 120f)
                    assertTrue(down.pressDipFraction in 0f..1.4f)
                }
            }
        }
    }

    @Test fun waterCrestsCascadeSmoothlyAndStayBounded() {
        assertEquals(0f, crestAlpha(0, 0f, 1f), 0f)
        assertEquals(0f, crestAlpha(0, 1f, 1f), 0f)
        assertEquals(0f, crestAlpha(0, .3f, 0f), 0f)
        assertEquals(0f, crestAlpha(1, .10f, 1f), 0f)
        assertEquals(0f, crestAlpha(2, .25f, 1f), 0f)
        assertEquals(0f, crestAlpha(0, Float.NaN, Float.POSITIVE_INFINITY), 0f)

        assertTrue(crestRadius(0, .4f) > crestRadius(1, .4f))
        assertTrue(crestRadius(1, .4f) > crestRadius(2, .4f))
        assertTrue(crestAlpha(0, .20f, 1f) > crestAlpha(1, .35f, 1f))
        assertTrue(crestAlpha(1, .35f, 1f) > crestAlpha(2, .50f, 1f))

        assertEquals(0f, waterRefractionDp(1), 0f)
        assertEquals(0f, waterRefractionDp(2), 0f)
        assertTrue(waterRefractionDp(4) > waterRefractionDp(3))
        assertTrue(waterRefractionDp(3) > waterRefractionDp(0))
        assertTrue(waterRefractionDp(0) > 0f)

        val smallDimple = dimpleRadius(0f, 120f, 3f)
        val deepDimple = dimpleRadius(1f, 120f, 3f)
        assertTrue(deepDimple > smallDimple)
        assertTrue(dimpleRadius(Float.NaN, 120f, 3f).isFinite())
    }

    @Test fun pagerDepthAndOdometerDirectionBehaveDeterministically() {
        val settled = pagerDepthTransform(0f, 1f, highContrast = false)
        assertEquals(1f, settled.scale, 0f)
        assertEquals(1f, settled.alpha, 0f)
        assertEquals(0f, settled.parallaxFraction, 0f)

        val mid = pagerDepthTransform(.5f, 1f, highContrast = false)
        val edge = pagerDepthTransform(1f, 1f, highContrast = false)
        val negEdge = pagerDepthTransform(-1f, 1f, highContrast = false)
        assertTrue(mid.scale in .95f..1f && mid.scale < 1f)
        assertEquals(1f, mid.alpha, 0f)
        assertTrue(mid.parallaxFraction > 0f)
        // Adjacent off-screen pages must have zero parallax at +/-1 so they never bleed into the active screen.
        assertEquals(0f, edge.parallaxFraction, 0f)
        assertEquals(0f, negEdge.parallaxFraction, 0f)
        assertEquals(1f, edge.scale, 0f)

        val hc = pagerDepthTransform(.5f, 1f, highContrast = true)
        assertEquals(1f, hc.alpha, 0f)
        assertTrue(hc.scale > mid.scale)

        val invalid = pagerDepthTransform(Float.NaN, Float.POSITIVE_INFINITY, highContrast = false)
        assertEquals(1f, invalid.scale, 0f)
        assertEquals(1f, invalid.alpha, 0f)
        assertEquals(0f, invalid.parallaxFraction, 0f)

        assertEquals(0, odometerDirection('5', '5'))
        assertEquals(1, odometerDirection('4', '5'))
        assertEquals(-1, odometerDirection('5', '4'))
        assertEquals(1, odometerDirection('9', '0', descendingHint = false))
        assertEquals(-1, odometerDirection('0', '9', descendingHint = true))

        val custom = UiCustomization().update(UiOption.TRANSITION_STYLE, 2)
        assertEquals(2, custom[UiOption.TRANSITION_STYLE])
        assertEquals(2, UiCustomization.decode(custom.encode())[UiOption.TRANSITION_STYLE])
    }
}
