package ru.mesh.expressive.shared
import kotlin.test.*
import ru.mesh.expressive.ui.layout.*
import ru.mesh.expressive.ui.theme.normalizeHex
class SharedTest {
    @Test fun recoveryRejectsLookalikeOrigins() {
        val token = "a".repeat(43)
        assertEquals(token, ReMeshCredential.parse(ReMeshCredential.invite(token)))
        assertNull(ReMeshCredential.parse("https://diktan.ru.evil/#$token"))
        assertNull(ReMeshCredential.parse("https://diktan.ru/?x=1#$token"))
        assertNull(ReMeshCredential.parse("http://diktan.ru/#$token"))
        assertNull(ReMeshCredential.parse(token + "x"))
    }
    @Test fun layoutPreservesCustomization() {
        val layout = DashboardLayout.decode("").move("DAY",1).toggle("HOMEWORK").customize("DAY",DashboardBlockStyle(0xAABBCC,75))
        assertEquals(layout, DashboardLayout.decode(layout.encode()))
    }
    @Test fun bannedOwnerCannotAdminister() {
        val member = ru.mesh.expressive.data.remote.VipMember("0123456789ab","owner","pro",0,1)
        assertTrue(member.canAdminister)
        assertFalse(member.copy(banned=true).canAdminister)
        assertFalse(member.copy(role="member").canAdminister)
    }
    @Test fun validatesPalette() { assertEquals("00ABFF", normalizeHex("#00abff")); assertNull(normalizeHex("#123")) }
    @Test fun referenceOpacityIsValidAndFinite() {
        assertEquals(.65f, AuroraGlass.opacity(.65f))
        assertEquals(.65f, AuroraGlass.opacity(Float.NaN))
        assertEquals(.50f, AuroraGlass.opacity(-1f))
    }
    @Test fun compactLauncherBoundsReduceContentEvenForExpandedPreset() {
        val compact = WidgetGeometry.calculate(110,48,32,36,2)
        assertTrue(compact.padding <= 4)
        assertTrue(compact.title <= 17)
        assertFalse(compact.showDetail)
        assertFalse(compact.showLabel)
        val large = WidgetGeometry.calculate(300,150,12,24,1)
        assertEquals(12,large.padding)
        assertEquals(24,large.title)
        assertTrue(large.showDetail)
    }
    @Test fun existingHiddenBlocksStayHiddenWhenRecentMarksAreAdded() {
        val prior = DashboardLayout.decode("DAY,SUMMARY|DAY")
        assertEquals(setOf("DAY"),prior.visible)
        assertTrue("RECENT_MARKS" in prior.order)
        assertTrue("RECENT_MARKS" in DashboardLayout.decode("").visible)
    }
    @Test fun lessonTeacherKeepsFullNameAndDropsOldSpecialtyAfterReplacement() {
        val old = LessonTeacher("Иванова Е. А.", "Учитель математики")
        assertEquals(LessonTeacher("Иванова Елена Александровна", "Учитель математики"), mergeLessonTeacher(old, LessonTeacher("Иванова Елена Александровна", null)))
        assertNull(mergeLessonTeacher(old, LessonTeacher("Петров Сергей", null)).visibleSpecialty)
        assertNull(LessonTeacher("Учитель", " ").visibleName)
    }
    @Test fun gradeWeightPreservesFractionalAndUnusualWeights() {
        assertEquals("²˙⁷⁵", gradeWeightSuperscript(2.75))
        assertEquals("⁰˙⁵", gradeWeightSuperscript(0.5))
        assertEquals("¹⁰", gradeWeightSuperscript(10.0))
        assertEquals("", gradeWeightSuperscript(Double.NaN))
    }
}
