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

/** Only primitive fields of the open draft belong in Android saved state. */
internal fun PersonalNoteTarget.saveDraftTarget(): List<String> = listOf(
    key, subject, subjectId.toString(), lessonDate.orEmpty(), lessonId.orEmpty(), lessonStart.orEmpty()
)

internal fun restoreDraftTarget(parts: List<String>): PersonalNoteTarget? {
    if (parts.size != 6 || parts[0].isBlank()) return null
    return PersonalNoteTarget(parts[0], parts[1], parts[2].toLongOrNull() ?: return null,
        parts[3].ifBlank { null }, parts[4].ifBlank { null }, parts[5].ifBlank { null })
}

internal fun PersonalStudyNote?.hasUnsavedChanges(
    isManual: Boolean, initialReminder: Long?, kind: PersonalNoteKind, text: String, remindAt: Long?, follow: Boolean
): Boolean {
    val initialKind = this?.kind ?: if (isManual) PersonalNoteKind.REMINDER else PersonalNoteKind.RETAKE
    return kind != initialKind || text != this?.text.orEmpty() ||
        remindAt != (this?.remindAt ?: initialReminder) || follow != (this?.followNextLesson == true)
}
