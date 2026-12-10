package ru.mesh.expressive.data.model

internal enum class PersonalNoteKind(val label: String) {
    RETAKE("Пересдать"),
    ASK("Уточнить у учителя"),
    REMINDER("Напоминание")
}

internal data class PersonalNoteTarget(
    val key: String,
    val subject: String,
    val subjectId: Long,
    val lessonDate: String? = null,
    val lessonId: String? = null,
    val lessonStart: String? = null
)

internal data class PersonalStudyNote(
    val target: PersonalNoteTarget,
    val kind: PersonalNoteKind,
    val text: String,
    val remindAt: Long? = null,
    val notified: Boolean = false,
    val followNextLesson: Boolean = false
)
