package ru.mesh.expressive.util

import com.google.gson.JsonArray
import com.google.gson.JsonObject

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
