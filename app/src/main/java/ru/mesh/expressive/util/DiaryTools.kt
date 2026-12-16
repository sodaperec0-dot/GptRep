package ru.mesh.expressive.util

import ru.mesh.expressive.data.model.HomeworkItem
import java.time.LocalDate
import java.util.Locale

internal fun homeworkDueDay(item: HomeworkItem): LocalDate? =
    (sequenceOf(item.rawTargetDate, item.rawDueDate, item.targetDate, item.dueDate, item.date))
        .mapNotNull { runCatching { LocalDate.parse(it.substringBefore('T')) }.getOrNull() }
        .firstOrNull()

internal fun homeworkDeadline(item: HomeworkItem): LocalDate? =
    runCatching { LocalDate.parse(item.rawDueDate.substringBefore('T')) }.getOrNull()
        ?: homeworkDueDay(item)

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
