package ru.mesh.expressive.util

import ru.mesh.expressive.data.model.LessonScheduleItem
import java.time.LocalTime

internal data class LessonScore(val text: String, val point: Boolean)

internal fun LessonScheduleItem.displayScore(): LessonScore? {
    val raw = rawMark?.trim()?.takeIf { it.isNotEmpty() }
    if (attendanceFromMark(raw) != null) return mark?.let { LessonScore(it.toString(), false) }
    val correction = isPoint || raw?.endsWith('.') == true
    val text = when {
        raw != null && raw != "." -> raw
        correction -> mark?.let { "$it." } ?: "•"
        mark != null -> mark.toString()
        else -> return null
    }
    return LessonScore(text, correction)
}

/** An incomplete interval is not sufficient to promise an end of day. */
internal fun List<LessonScheduleItem>.lastLessonEnd(): LocalTime? {
    var result: LocalTime? = null
    for (lesson in this) {
        if (lesson.isCanceled) continue
        val start = parseLessonTime(lesson.startTime) ?: return null
        val end = parseLessonTime(lesson.endTime) ?: return null
        if (start >= end) return null
        if (result == null || end > result) result = end
    }
    return result
}

/** Preserve the stored compact studio preset independently of the general card setting. */
internal data class ScheduleAppearance(val mode: Int, val compact: Boolean)

internal fun scheduleAppearance(preset: Int, timeline: Boolean, compact: Boolean): ScheduleAppearance {
    val mode = when (preset) {
        1 -> 0
        2 -> 1
        3 -> 2
        else -> if (timeline) 0 else 1
    }
    return ScheduleAppearance(mode, compact || preset == 2)
}
