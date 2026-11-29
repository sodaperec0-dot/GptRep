package ru.mesh.expressive.util

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class DashboardDatesTest {
    @Test fun weekday() = verify("2026-11-26", "2026-11-27", false)
    @Test fun friday() = verify("2026-11-27", "2026-11-30", true)
    @Test fun saturday() = verify("2026-11-28", "2026-11-30", true)
    @Test fun sunday() = verify("2026-11-29", "2026-11-30", false)
    @Test fun newYear() = verify("2026-12-31", "2027-01-01", false)
    @Test fun dstWeekend() = verify("2026-03-28", "2026-03-30", true)
    private fun verify(today: String, next: String, weekend: Boolean) {
        val date = LocalDate.parse(today)
        val result = dashboardDates(date)
        assertEquals(date.plusDays(1), result.tomorrow)
        assertEquals(LocalDate.parse(next), result.nextSchoolDay)
        assertEquals(weekend, result.includesWeekend)
    }
}
