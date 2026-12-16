package ru.mesh.expressive.util

import ru.mesh.expressive.data.model.LessonScheduleItem
import java.io.File
import java.io.InputStream
import java.io.IOException

/** Kept in memory only. A picker result must not be redirected to a newly opened diary. */
internal data class LessonPhotoTarget(
    val owner: String, val lessonId: Long, val day: String, val subject: String, val source: String?
) {
    fun matches(scope: String?, lesson: LessonScheduleItem?) = this == capture(scope, lesson)

    companion object {
        fun capture(scope: String?, lesson: LessonScheduleItem?): LessonPhotoTarget? {
            if (scope.isNullOrBlank() || lesson == null || lesson.isCanceled) return null
            val id = lesson.remoteLessonId() ?: return null
            return LessonPhotoTarget(scope, id, lesson.date, lesson.subject, lesson.source)
        }
    }
}

/** Stream to private cache so an image cannot consume the whole application heap. */
internal inline fun <T> withStagedPhoto(dir: File, open: () -> InputStream?, send: (File) -> T): T {
    val file = File.createTempFile("lesson-photo-", ".tmp", dir)
    return try {
        val stream = open() ?: throw IOException("Не удалось открыть фото")
        val size = stream.use { input -> file.outputStream().use { input.copyTo(it) } }
        if (size == 0L) throw IOException("Пустое фото")
        send(file)
    } finally {
        file.delete()
    }
}
