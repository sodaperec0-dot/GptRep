package ru.mesh.expressive.ui.layout

import org.junit.Assert.*
import org.junit.Test

class DockSizingTest {
    private val labels = listOf(64f, 46f, 66f, 55f, 32f)

    @Test fun redistributeSpareWidthBeforeHidingAnyLabels() {
        val layout = sizeDock(0, labels, 0, 312f, 1.38f)
        assertEquals(0, layout.labels)
        layout.widths.forEachIndexed { i, width -> assertTrue(width >= labels[i] + 4) }
    }

    @Test fun keepSelectedCaptionAndReserveFullTapTargetsOnSmallPhones() {
        val layout = sizeDock(0, labels, 2, 290f, 1.38f)
        assertEquals(1, layout.labels)
        assertTrue(layout.widths[2] >= 70f)
        assertTrue(layout.widths.all { it >= 48f })
    }

    @Test fun aVeryLargeActiveCaptionGoesOutsideTheRowUnlessIconsWereRequested() {
        val long = List(5) { 133f }
        assertTrue(sizeDock(3, long, 0, 254f, 2f).separateCaption)
        assertFalse(sizeDock(2, long, 0, 254f, 2f).separateCaption)
        assertFalse(sizeDock(0, long, -1, 254f, 2f).separateCaption)
    }

    @Test fun retainDynamicPillWhereItFitsTheLabelAndIcon() {
        val plan = sizeDock(3, labels, 1, 360f, 1f)
        assertEquals(3, plan.labels)
        assertTrue(plan.widths[1] >= 90f)
        assertEquals(1, sizeDock(3, labels, 2, 290f, 1.1f).labels)
    }

    @Test fun widthsStayWithinTheAvailableRowForEveryStyle() {
        for (width in 240..480 step 5) for (mode in 0..3) for (selected in labels.indices) {
            val plan = sizeDock(mode, labels, selected, width.toFloat(), 1.1f)
            assertEquals(width.toFloat(), plan.widths.sum(), .01f)
            assertTrue(plan.widths.all { it >= 47.99f })
            if (mode == 2) assertEquals(2, plan.labels)
        }
    }
}
