package ru.mesh.expressive.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TeacherAccessCheckTest {
    @Test
    fun copiesOnlyCountsAndNeverTreatsUnknownAsTeachingAccess() {
        val check = summarizeTeacherAccess(listOf(
            ProfileInfoItemDTO(123456L, "ParentProfile"),
            ProfileInfoItemDTO(123456L, "parentprofile"),
            ProfileInfoItemDTO(223456L, "StudentProfile"),
            ProfileInfoItemDTO(323456L, "unverified-role"),
            ProfileInfoItemDTO(423456L, null),
            ProfileInfoItemDTO(-1L, "StudentProfile")
        ))
        assertEquals(1, check.students)
        assertEquals(1, check.parents)
        assertEquals(2, check.other)
        assertFalse(check.report().contains("123456"))
        assertFalse(check.report().contains("unverified-role"))
    }

    @Test
    fun emptyCatalogDoesNotImplyAbsentTeacherAccess() {
        assertEquals("Профили не получены", summarizeTeacherAccess(emptyList()).result)
    }
}
