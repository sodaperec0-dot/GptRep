package ru.mesh.expressive.ui.components

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test

class GlassSelectionTest {
    private val small = Rect(0f, 0f, 48f, 50f)
    private val wide = Rect(48f, 0f, 160f, 50f)
    private val far = Rect(260f, 0f, 310f, 50f)
    private val slots = listOf(small, wide, far)

    @Test fun usesMeasuredSlotsAndWaitsForLayout() {
        assertNull(glassSlot(0f, 0) { error("no slots") })
        assertNull(glassSlot(-1f, slots.size, slots::get))
        assertNull(glassSlot(3f, slots.size, slots::get))
        assertNull(glassSlot(0f, 1) { Rect.Zero })
        assertEquals(wide, glassSlot(1f, slots.size, slots::get))
        assertEquals(Rect(24f, 0f, 104f, 50f), glassSlot(.5f, slots.size, slots::get))
        assertEquals(wide, glassSlot(1f, 2) { if (it == 0) Rect.Zero else wide })
    }

    @Test fun aLargeJumpCannotCoverTheEntireDock() {
        val right = stretchLens(far, small, 22f, vertical = false)
        val left = stretchLens(small, far, 22f, vertical = false)
        assertEquals(Rect(238f, 0f, 310f, 50f), right)
        assertEquals(Rect(0f, 0f, 70f, 50f), left)
        assertEquals(far, stretchLens(far, far, 80f, vertical = false))
        assertEquals(small, stretchLens(small, far, 0f, vertical = false))
    }

    @Test fun tracksUnevenAndMirroredTabsDuringRapidReversals() {
        for (order in listOf(slots, slots.reversed())) {
            for (i in 0..80) for (j in 0..80) {
                val head = glassSlot(i / 40f, order.size, order::get)!!
                val tail = glassSlot(j / 40f, order.size, order::get)!!
                val frame = stretchLens(head, tail, 32f, vertical = false)
                assertTrue(frame.left >= 0f && frame.right <= 310f)
                assertTrue(frame.left <= head.left && frame.right >= head.right)
                assertTrue(frame.width <= head.width + 32.001f)
            }
        }
    }

    @Test fun stackedChoicesOnlyStretchVertically() {
        val lower = Rect(0f, 48f, 200f, 96f)
        val upper = Rect(0f, 0f, 200f, 48f)
        assertEquals(Rect(0f, 28f, 200f, 96f), stretchLens(lower, upper, 20f, vertical = true))
    }
}
