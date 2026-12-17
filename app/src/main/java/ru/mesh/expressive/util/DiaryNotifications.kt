package ru.mesh.expressive.util

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import ru.mesh.expressive.data.model.MarkItem
import ru.mesh.expressive.ui.viewmodel.MainTab

internal fun JsonObject.fieldText(name: String): String? =
    get(name)?.takeIf { it.isJsonPrimitive }?.asString?.trim()?.takeIf { it.isNotBlank() }

/** The endpoint is already scoped to a student. Reject any explicitly conflicting ID. */
internal fun notificationEvents(payload: JsonArray, studentId: Long): Map<String, JsonObject> {
    val events = linkedMapOf<String, JsonObject>()
    for (value in payload) {
        if (!value.isJsonObject) continue
        val item = value.asJsonObject
        if (item.has("student_id") && item.fieldText("student_id")?.toLongOrNull() != studentId) continue
        val type = item.fieldText("event_type") ?: continue
        val id = item.fieldText("id") ?: item.fieldText("event_id") ?: run {
            val time = item.fieldText("datetime")
            val subject = item.fieldText("subject_name")
            if (time != null && subject != null) "${type}_${time}_$subject" else null
        } ?: continue
        events.putIfAbsent(id, item)
    }
    return events
}

internal fun notificationTab(expected: String?, actual: String?, name: String?): MainTab? {
    if (expected.isNullOrBlank() || expected != actual) return null
    return when (name) {
        "MARKS" -> MainTab.MARKS
        "CLASSMATES" -> MainTab.CLASSMATES
        "NOTES" -> MainTab.NOTES
        else -> null
    }
}

internal fun markNotificationKey(owner: String, mark: MarkItem): String {
    if (mark.id.isBlank() || owner.isBlank()) return ""
    val key = listOf(owner, mark.id, mark.subjectId.toString(), mark.date).joinToString("\u0000")
    return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
        java.security.MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
    )
}

internal fun findNotificationMark(owner: String, key: String, marks: List<MarkItem>): MarkItem? {
    if (key.length != 43) return null
    return marks.singleOrNull { markNotificationKey(owner, it) == key }
}
