package ru.mesh.expressive.data.repository

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.mesh.expressive.data.model.HomeworkItem
import ru.mesh.expressive.data.model.LessonMaterialItem

class HomeworkMaterialsParserTest {

    @Test
    fun `parseHomeworkMaterialsAmount detects execute mode as digital test and extracts uuids`() {
        val json = JsonParser.parseString(
            """
            [
              {"selected_mode": "learn", "uuids": ["u-learn-1"]},
              {"selected_mode": "execute", "uuids": ["u-exec-1", "u-exec-2"]}
            ]
            """.trimIndent()
        )
        val parsed = parseHomeworkMaterialsAmount(json, 12345L)
        assertTrue(parsed.hasDigitalTest)
        assertEquals(3, parsed.totalCount)
        assertEquals(3, parsed.refs.size)
        assertEquals("execute", parsed.refs[1].selectedMode)
        assertEquals(12345L, parsed.refs[1].homeworkEntryStudentId)
    }

    @Test
    fun `parseHomeworkMaterialsAmount returns false when only learn or homework_creation`() {
        val json = JsonParser.parseString(
            """
            [
              {"selected_mode": "learn", "uuids": ["u-learn-1"]},
              {"selected_mode": "homework_creation", "uuids": []}
            ]
            """.trimIndent()
        )
        val parsed = parseHomeworkMaterialsAmount(json, 100L)
        assertFalse(parsed.hasDigitalTest)
        assertEquals(1, parsed.refs.size)
    }

    @Test
    fun `mergeHomeworkLists preserves hasDigitalTest and lessonId across duplicates`() {
        val primary = listOf(
            HomeworkItem(
                id = "hw_1",
                homeworkEntryStudentId = 555L,
                lessonId = null,
                subject = "Алгебра",
                description = "Решить тест",
                rawTargetDate = "2026-12-08",
                hasDigitalTest = false,
                materialsCount = 0
            )
        )
        val extra = listOf(
            HomeworkItem(
                id = "ev_1",
                lessonId = 999L,
                subject = "Алгебра",
                description = "Решить тест",
                rawTargetDate = "2026-12-08",
                hasDigitalTest = true,
                materialsCount = 2
            )
        )
        val merged = mergeHomeworkLists(primary, extra)
        assertEquals(1, merged.size)
        assertTrue(merged[0].hasDigitalTest)
        assertEquals(999L, merged[0].lessonId)
        assertEquals(555L, merged[0].homeworkEntryStudentId)
        assertEquals(2, merged[0].materialsCount)
    }

    @Test
    fun `isDigitalTestMaterial classifies any test or kratkovremennyi test as cdz even with learn or izuchit`() {
        assertTrue(
            isDigitalTestMaterial(
                isHomeworkMaterial = true,
                selectedMode = "learn",
                type = "lesson_template",
                typeName = "Кратковременный тест",
                actionName = "Изучить",
                title = "Schools"
            )
        )
        assertTrue(
            isDigitalTestMaterial(
                isHomeworkMaterial = false,
                selectedMode = "homework_creation",
                type = "test_specification",
                typeName = "Тематический тест",
                actionName = "Изучить",
                title = "СПО. Расширенный"
            )
        )
        assertTrue(
            isDigitalTestMaterial(
                isHomeworkMaterial = false,
                selectedMode = "learn",
                type = "composed_document",
                typeName = "Материал",
                actionName = "Изучить",
                title = "Обычный материал",
                actionId = 1
            )
        )
        assertFalse(
            isDigitalTestMaterial(
                isHomeworkMaterial = false,
                selectedMode = "learn",
                type = "lesson_template",
                typeName = "Сценарий темы",
                actionName = "Изучить",
                title = "А. А. Фет. Стихотворения"
            )
        )
    }

    @Test
    fun `partitionTestAndFileMaterials promotes cached test items from teacherFiles to testMaterials`() {
        val cachedFiles = listOf(
            LessonMaterialItem(
                title = "Schools",
                typeName = "Кратковременный тест",
                url = "https://uchebnik.mos.ru/cms/materials/abc/view",
                isFile = true
            ),
            LessonMaterialItem(
                title = "Памятка",
                typeName = "PDF документ",
                url = "https://school.mos.ru/attachments/files/1.pdf",
                isFile = true
            )
        )
        val (files, tests) = partitionTestAndFileMaterials(cachedFiles, emptyList())
        assertEquals(1, files.size)
        assertEquals("Памятка", files[0].title)
        assertEquals(1, tests.size)
        assertEquals("Schools", tests[0].title)
        assertFalse(tests[0].isFile)
    }
}
