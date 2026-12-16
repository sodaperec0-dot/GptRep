package ru.mesh.expressive.data.local

import ru.mesh.expressive.data.model.HomeworkItem
import java.security.MessageDigest

/** Profile-local, separate from the replaceable diary cache. No descriptions or file URLs. */
internal data class HomeworkProgress(
    val fingerprint: String,
    val done: Boolean,
    val pending: Boolean?
)

private fun HomeworkItem.fingerprint(): String {
    val fields = listOf(id, homeworkEntryStudentId.toString(), subject, description, rawDueDate, rawTargetDate)
    val digest = MessageDigest.getInstance("SHA-256").digest(fields.joinToString("") { "${it.length}:$it" }.toByteArray())
    return java.util.Base64.getEncoder().encodeToString(digest)
}

internal fun updateHomeworkProgress(
    saved: Map<String, HomeworkProgress>,
    items: List<HomeworkItem>
): Map<String, HomeworkProgress> {
    val result = saved.toMutableMap()
    val counts = items.groupingBy { it.id }.eachCount()
    for (item in items) {
        if (item.id.isBlank() || counts[item.id] != 1) continue
        if (item.localCompletion || item.pendingCompletion != null) {
            result[item.id] = HomeworkProgress(item.fingerprint(), item.isDone, item.pendingCompletion)
        } else {
            result.remove(item.id)
        }
    }
    return result
}

internal fun restoreHomeworkProgress(
    saved: Map<String, HomeworkProgress>,
    items: List<HomeworkItem>
): List<HomeworkItem> {
    if (saved.isEmpty()) return items
    val counts = items.groupingBy { it.id }.eachCount()
    return items.map { item ->
        val mark = saved[item.id]
        when {
            mark == null || counts[item.id] != 1 || mark.fingerprint != item.fingerprint() -> item
            mark.pending == null -> item.copy(isDone = mark.done, localCompletion = true, completionKnown = false)
            item.completionKnown && item.isDone == mark.pending -> item
            else -> item.copy(isDone = mark.done, pendingCompletion = mark.pending)
        }
    }
}
