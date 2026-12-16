package ru.mesh.expressive.util

import ru.mesh.expressive.data.model.HomeworkCoverage
import java.time.LocalDate

internal enum class HomeworkListState(val hint: String) {
    READY(""),
    LOADING("Обновляем задания…"),
    SAVED("Показаны сохранённые задания"),
    PARTIAL("Получена только часть заданий"),
    UNKNOWN("Задания ещё не загружены");

    fun count(remaining: Int) = when {
        this == READY -> remaining.toString()
        remaining > 0 -> remaining.toString()
        else -> "—"
    }
}

internal fun HomeworkCoverage.listState(
    today: LocalDate, hasTasks: Boolean, refreshing: Boolean, demo: Boolean,
    days: List<LocalDate> = emptyList()
): HomeworkListState {
    val covered = if (days.isEmpty()) complete && covers(today) else days.all(::covers)
    return when {
        demo || covered -> HomeworkListState.READY
        refreshing -> HomeworkListState.LOADING
        confirmed.isNotEmpty() && !complete -> HomeworkListState.PARTIAL
        hasTasks -> HomeworkListState.SAVED
        else -> HomeworkListState.UNKNOWN
    }
}
