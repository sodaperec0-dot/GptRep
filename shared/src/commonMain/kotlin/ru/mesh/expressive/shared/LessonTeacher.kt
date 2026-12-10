package ru.mesh.expressive.shared

private fun String?.teacherText(): String? = this?.trim()?.replace(Regex("\\s+"), " ")
    ?.takeUnless { it.isEmpty() || it.lowercase() in setOf("null", "не указано", "не указан", "не указана", "нет данных", "n/a", "—", "-") }

fun fullTeacherName(last: String?, first: String?, middle: String?): String =
    listOfNotNull(last.teacherText(), first.teacherText(), middle.teacherText()).joinToString(" ")

data class LessonTeacher(val name: String?, val specialty: String?) {
    val visibleName: String? get() = name.teacherText()?.takeUnless { it.equals("Учитель", true) || it.equals("Преподаватель", true) }
    val visibleSpecialty: String? get() = specialty.teacherText()
}

// Match a full name against the old cached surname/initials only when all supplied parts agree.
private fun nameParts(name: String): List<String> = name.lowercase().replace('ё', 'е')
    .replace(".", " ").trim().split(Regex("\\s+"))
private fun matchingName(a: String, b: String): Boolean {
    val left = nameParts(a); val right = nameParts(b)
    return left.size == right.size && left.first() == right.first() && left.zip(right).all { (x, y) ->
        x == y || (x.length == 1 && y.startsWith(x)) || (y.length == 1 && x.startsWith(y))
    }
}

fun mergeLessonTeacher(previous: LessonTeacher, detail: LessonTeacher): LessonTeacher {
    val old = previous.visibleName
    val fresh = detail.visibleName
    if (fresh == null) return LessonTeacher(old, if (old == null) detail.visibleSpecialty ?: previous.visibleSpecialty else previous.visibleSpecialty)
    val matches = old != null && matchingName(old, fresh)
    val name = if (matches && old != null && old.count(Char::isLetter) > fresh.count(Char::isLetter)) old else fresh
    return LessonTeacher(name, detail.visibleSpecialty ?: previous.visibleSpecialty.takeIf { matches })
}
