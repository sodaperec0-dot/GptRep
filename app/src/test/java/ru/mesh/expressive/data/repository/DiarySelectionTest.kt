package ru.mesh.expressive.data.repository

import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.data.remote.*
import ru.mesh.expressive.shared.chooseFamilyChild

class DiarySelectionTest {
    @Test fun missingSelectedChildDoesNotOpenFirstSibling() {
        assertNull(chooseFamilyChild(listOf(22L, 33L), 11L, null))
        assertNull(chooseFamilyChild(listOf(22L, 33L), 11L, 44L))
        assertEquals(33L, chooseFamilyChild(listOf(22L, 33L), 11L, 33L))
    }

    @Test fun initialAndExistingSelectionArePreserved() {
        assertEquals(11L, chooseFamilyChild(listOf(-5L, 0L, 11L, 22L), 0L, null))
        assertEquals(22L, chooseFamilyChild(listOf(11L, 22L), 22L, null))
        assertNull(chooseFamilyChild(emptyList(), 11L, null))
    }

    @Test fun verifiedParentCannotBecomeOwnStudentWhenChildrenAreMissing() {
        val parent = WebUserProfile(id = 10)
        val response = WebProfileResponse(parent, listOf(WebChildData(id = 10)))
        assertTrue(response.familyChoice(30, null, true).needsSelection)
        assertTrue(response.familyChoice(0, null, true).needsSelection)
        assertFalse(response.familyChoice(10, null, false).needsSelection)
        assertFalse(WebProfileResponse().familyChoice(30, null, false).needsSelection)
    }

    @Test fun explicitSelectionRequiresServerMembershipAndNeverUsesParentId() {
        val response = WebProfileResponse(WebUserProfile(id = 10),
            listOf(WebChildData(id = 10), WebChildData(id = 22), WebChildData(id = 22)))
        val missing = response.familyChoice(33, null, true)
        assertTrue(missing.needsSelection)
        assertEquals(listOf(22L), missing.authorized)
        assertEquals(22L, response.familyChoice(33, 22, true).selected)
        assertNull(response.familyChoice(33, 10, true).selected)
        assertEquals(22L, response.familyChoice(0, null, true).selected)
    }

    @Test fun providerNeverDefaultsToSiblingAfterASelectionOrUsesDisabledProfiles() {
        val students = listOf(EpguStudentInfoDto(studentId = "a", disabled = true),
            EpguStudentInfoDto(studentId = "b"), EpguStudentInfoDto(studentId = "c"))
        assertEquals("b", students.activeStudent(null)?.studentId)
        assertNull(students.activeStudent("a"))
        assertNull(students.activeStudent("d"))
        assertEquals("c", students.activeStudent("c")?.studentId)
    }
}
