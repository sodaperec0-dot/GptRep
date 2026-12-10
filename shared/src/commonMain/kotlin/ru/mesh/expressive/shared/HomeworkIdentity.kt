package ru.mesh.expressive.shared

/** Match a calendar summary with a diary entry only when identity or date is supported. */
data class HomeworkIdentity(
    val entryId: Long?, val lessonId: Long?, val subject: String, val description: String, val targetDate: String
)

fun sameHomework(a: HomeworkIdentity, b: HomeworkIdentity): Boolean {
    val aId = a.entryId?.takeIf { it > 0 }
    val bId = b.entryId?.takeIf { it > 0 }
    if (aId != null && bId != null) return aId == bId
    if (a.subject.isBlank() || a.subject.trim() != b.subject.trim() ||
        a.description.isBlank() || a.description.trim() != b.description.trim()) return false
    if (a.targetDate.isNotBlank() && b.targetDate.isNotBlank() && a.targetDate != b.targetDate) return false
    val aLesson = a.lessonId?.takeIf { it > 0 }
    val bLesson = b.lessonId?.takeIf { it > 0 }
    if (aLesson != null && bLesson != null) return aLesson == bLesson
    return a.targetDate.isNotBlank() && a.targetDate == b.targetDate
}
