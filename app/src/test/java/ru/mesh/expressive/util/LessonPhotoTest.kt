package ru.mesh.expressive.util

import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.data.model.LessonScheduleItem
import java.io.IOException

class LessonPhotoTest {
    private val lesson = LessonScheduleItem(id = "31", subject = "Алгебра", date = "2026-12-17")
    private val target = requireNotNull(LessonPhotoTarget.capture("one", lesson))

    @Test fun pickerResultNeedsOriginalProfileAndLesson() {
        assertFalse(target.matches("two", lesson))
        assertFalse(target.matches("one", lesson.copy(id = "41")))
        assertFalse(target.matches("one", lesson.copy(date = "2026-12-18")))
        assertFalse(target.matches("one", lesson.copy(isCanceled = true)))
        assertFalse(target.matches("one", null))
        assertTrue(target.matches("one", lesson.copy(topic = "Новая тема")))
    }

    @Test fun everyUploadNeedsAnUnambiguousTarget() {
        assertNull(LessonPhotoTarget.capture(null, lesson))
        assertNull(LessonPhotoTarget.capture("one", lesson.copy(id = "ev_3_2026-12-17")))
        assertNull(LessonPhotoTarget.capture("one", lesson.copy(isCanceled = true)))
    }

    @Test fun stagingRemovesPrivateCopyAfterFailureAndSuccess() {
        val dir = java.nio.file.Files.createTempDirectory("staging-test").toFile()
        try {
            val content = byteArrayOf(1, 2, 3)
            val size = withStagedPhoto(dir, { content.inputStream() }) { file ->
                assertArrayEquals(content, file.readBytes())
                file.length()
            }
            assertEquals(3L, size)
            assertTrue(dir.listFiles()!!.isEmpty())
            assertThrows(IOException::class.java) {
                withStagedPhoto(dir, { content.inputStream() }) { throw IOException("Interrupted") }
            }
            assertTrue(dir.listFiles()!!.isEmpty())
            assertThrows(IOException::class.java) {
                withStagedPhoto(dir, { byteArrayOf().inputStream() }) { fail("Empty file must not be sent") }
            }
            assertTrue(dir.listFiles()!!.isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }
}
