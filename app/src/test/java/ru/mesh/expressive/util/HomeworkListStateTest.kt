package ru.mesh.expressive.util

import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.data.model.HomeworkCoverage
import java.time.LocalDate

class HomeworkListStateTest {
    private val today = LocalDate.of(2026, 12, 17)
    private val next = today.plusDays(1)
    private val dates = setOf(today.toString(), next.toString())
    private val partial = HomeworkCoverage(dates, setOf(today.toString()))

    @Test fun noDataIsNotZeroAndSavedWorkIsStillAccessible() {
        val missing = HomeworkCoverage()
        assertEquals(HomeworkListState.LOADING, missing.listState(today, false, true, false))
        assertEquals(HomeworkListState.UNKNOWN, missing.listState(today, false, false, false))
        assertEquals(HomeworkListState.SAVED, missing.listState(today, true, false, false))
        assertEquals("—", missing.listState(today, true, false, false).count(0))
        assertEquals("2", missing.listState(today, true, false, false).count(2))
        assertEquals("0", missing.listState(today, false, false, true).count(0))
    }

    @Test fun onlyConfirmedDatesCanDescribeAnEmptySelection() {
        assertEquals(HomeworkListState.PARTIAL, partial.listState(today, true, false, false))
        assertEquals(HomeworkListState.READY, partial.listState(today, false, false, false, listOf(today)))
        assertEquals(HomeworkListState.PARTIAL, partial.listState(today, false, false, false, listOf(today, next)))
        val full = HomeworkCoverage(dates, dates)
        assertEquals("0", full.listState(today, false, false, false).count(0))
        assertEquals("—", full.listState(today, false, false, false, listOf(next.plusDays(1))).count(0))
        assertEquals("—", full.listState(today.plusWeeks(1), false, false, false).count(0))
    }
}
