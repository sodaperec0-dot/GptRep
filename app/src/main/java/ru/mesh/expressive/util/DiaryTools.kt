package ru.mesh.expressive.util

import ru.mesh.expressive.data.model.HomeworkItem
import java.time.LocalDate
import java.util.Locale

private fun String.taskDate(): LocalDate? {
    if (length < 10 || this[4] != '-' || this[7] != '-') return null
    if (length > 10 && this[10] != 'T' && this[10] != ' ') return null
    return runCatching { LocalDate.parse(take(10)) }.getOrNull()
}

internal fun homeworkDueDay(item: HomeworkItem): LocalDate? =
    item.rawTargetDate.taskDate() ?: item.targetDate.taskDate()
        ?: item.rawDueDate.taskDate() ?: item.dueDate.taskDate()
        // Older calendar entries only have date. Mobile uses it for the assignment date.
        ?: item.date.takeIf {
            item.homeworkEntryStudentId == null && item.assignedDate.isBlank() && it != item.createdAt
        }?.taskDate()

internal fun homeworkDeadline(item: HomeworkItem): LocalDate? =
    item.rawDueDate.taskDate() ?: item.dueDate.taskDate() ?: homeworkDueDay(item)

internal data class HomeworkDates(val target: String, val due: String, val urgent: Boolean) {
    val different get() = target.isNotBlank() && due.isNotBlank() && target != due
    val badge get() = if (different) "К уроку $target · срок $due" else due.ifBlank { target }
}

private val taskShortDate = java.time.format.DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("ru"))
private val taskLongDate = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", Locale.forLanguageTag("ru"))

internal fun HomeworkItem.datesOn(today: LocalDate): HomeworkDates {
    val target = homeworkDueDay(this)
    val due = homeworkDeadline(this)
    val tomorrow = today.plusDays(1)
    fun label(date: LocalDate?, fallback: String): String = when (date) {
        today -> "Сегодня"
        tomorrow -> "Завтра"
        null -> fallback.takeUnless {
            it.trim().lowercase(Locale.ROOT) in setOf("сегодня", "завтра", "вчера")
        }.orEmpty()
        else -> date.format(if (date.year == today.year) taskShortDate else taskLongDate)
    }
    val targetText = label(target, targetDate)
    val dueText = label(due, dueDate)
    return HomeworkDates(targetText.ifBlank { dueText }, dueText.ifBlank { targetText },
        !isDone && (due == today || due == tomorrow || target == today || target == tomorrow))
}

private val diaryWord = Regex("[\\p{L}\\p{N}]+")
private val searchStopWords = setOf("по", "на", "из", "для", "и", "в")
private const val russianEndings = "аеёиоуыэюяй"

private fun diaryWords(text: String): List<String> =
    diaryWord.findAll(text.lowercase(Locale.ROOT).replace('ё', 'е')).map { it.value }.toList()

internal fun diarySearchMatches(query: String, fields: String): Boolean {
    val input = diaryWords(query)
    if (input.isEmpty()) return false
    val words = input.filterNot { it in searchStopWords }.ifEmpty { input }
    val candidates = diaryWords(fields)
    return words.all { word ->
        val prefix = if (word.length >= 5 && word.last() in russianEndings) word.dropLast(1) else word
        candidates.any { it.contains(word) || (prefix != word && it.startsWith(prefix)) }
    }
}

internal fun nextLessonDate(today: LocalDate, week: Map<String,List<ru.mesh.expressive.data.model.LessonScheduleItem>>) =
    nextKnownDay(today, week.filterValues { lessons -> lessons.any { !it.isCanceled && !it.isExtraActivity } }.keys)

internal fun HomeworkItem.forDay(day: LocalDate) = homeworkDueDay(this) == day || homeworkDeadline(this) == day
