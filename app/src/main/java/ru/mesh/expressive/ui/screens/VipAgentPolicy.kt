package ru.mesh.expressive.ui.screens

import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale

/** Only unambiguous, explicit commands may skip the confirmation sheet. The model cannot grant permission. */
internal object VipAgentPolicy {
    private fun normalized(s: String) = s.lowercase(Locale.ROOT).replace('ё','е')
        .trim().replace(Regex("\\s+"), " ")
    private fun subjectMatches(raw: String, subject: String): Boolean {
        val phrase = normalized(raw).removePrefix("задание по ").removePrefix("домашнее задание по ").removePrefix("по ")
        val expected = normalized(subject)
        if (expected.isBlank()) return false
        if (phrase == expected) return true
        // Permit a single Russian case ending, not arbitrary fuzzy or partial matches.
        if (expected.length < 5 || expected.contains(' ')) return false
        val stem = if (expected.last() in "аеёиоуыэюяйь") expected.dropLast(1) else expected
        return phrase == stem || (phrase.startsWith(stem) && phrase.removePrefix(stem) in setOf("а","у","е","и","ы","ой","ом","ю","я"))
    }
    fun allows(question: String, subject: String, action: String, done: Boolean?,
               proposedTime: LocalDateTime?, now: LocalDateTime): Boolean {
        val text = normalized(question).trimEnd('.', '!')
        return when (action) {
            "set_homework_done" -> {
                val mark = Regex("^отметь (.+) (выполненным|выполненной|невыполненным|невыполненной|не выполненным|не выполненной)$").matchEntire(text)
                val clear = Regex("^сними галочку (?:с задания по |по )?(.+)$").matchEntire(text)
                if (mark != null) {
                    val requested = mark.groupValues[2].startsWith("выполнен")
                    done == requested && subjectMatches(mark.groupValues[1],subject)
                } else clear != null && done == false && subjectMatches(clear.groupValues[1],subject)
            }
            "set_reminder" -> {
                val m = Regex("^напомни (сегодня|завтра) в ([0-9]{1,2}:[0-9]{2}) (?:сделать |выполнить )?(.+)$").matchEntire(text) ?: return false
                val parts = m.groupValues[2].split(':')
                val clock = runCatching { LocalTime.of(parts[0].toInt(),parts[1].toInt()) }.getOrNull() ?: return false
                val requested = now.toLocalDate().plusDays(if(m.groupValues[1]=="завтра")1 else 0).atTime(clock)
                proposedTime == requested && requested.isAfter(now) && subjectMatches(m.groupValues[3],subject)
            }
            "clear_reminder" -> {
                val m = Regex("^отключи напоминание (?:по )?(.+)$").matchEntire(text) ?: return false
                subjectMatches(m.groupValues[1],subject)
            }
            else -> false
        }
    }
}
