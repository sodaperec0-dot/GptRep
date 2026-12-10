package ru.mesh.expressive.data.model

import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.shared.LessonTeacher
import ru.mesh.expressive.shared.mergeLessonTeacher

class LessonTeacherTest {
    private val gson = Gson()

    @Test fun readsFullTeacherNameAndExplicitSpecialty() {
        val event = gson.fromJson("""{"teacher":{"last_name":"Иванова","first_name":"Елена","middle_name":"Александровна","specialty_name":"Педагог"}}""", EventCalendarItemDTO::class.java)
        assertEquals("Иванова Елена Александровна", event.teacher?.fullName())
        assertEquals("Педагог", event.teacher?.explicitSpecialty())
    }

    @Test fun handlesUnknownSpecialtyShapesWithoutBreakingOtherFields() {
        for (value in listOf("null", "[]", "42", "{}", "{\"name\":7}", "\" \"")) {
            val teacher = gson.fromJson("""{"last_name":"Иванова","specialty":$value}""", TeacherResponseDTO::class.java)
            assertEquals("Иванова", teacher.fullName())
            assertNull(teacher.explicitSpecialty())
        }
        val teacher = gson.fromJson("""{"specialization":{"name":"Преподаватель физики"}}""", TeacherResponseDTO::class.java)
        assertEquals("Преподаватель физики", teacher.explicitSpecialty())
    }

    @Test fun oldCachedLessonStillLoadsAndNoSpecialtyIsInvented() {
        val lesson = gson.fromJson("""{"id":"1","subject":"Математика","teacherName":"Иванова Е.А."}""", LessonScheduleItem::class.java)
        assertNull(lesson.teacherSpecialty)
        assertEquals("Иванова Е.А.", LessonTeacher(lesson.teacherName, lesson.teacherSpecialty).visibleName)
    }

    @Test fun replacingTeacherDoesNotCopyOldSpecialty() {
        val merged = mergeLessonTeacher(LessonTeacher("Иванова Елена", "Педагог"), LessonTeacher("Петров Сергей", null))
        assertEquals("Петров Сергей", merged.visibleName)
        assertNull(merged.visibleSpecialty)
    }
}
