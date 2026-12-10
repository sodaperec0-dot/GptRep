import ru.mesh.expressive.shared.HomeworkIdentity
import ru.mesh.expressive.shared.sameHomework
fun main() {
    val a = HomeworkIdentity(11, 100, "Алгебра", "Решить тест", "2026-12-08")
    check(sameHomework(a, a.copy(description = "Обновлённое описание")))
    check(!sameHomework(a, a.copy(entryId = 12)))
    check(!sameHomework(a, a.copy(entryId = null, lessonId = 101, targetDate = "2026-12-09")))
    check(sameHomework(a, a.copy(entryId = null, description = " Решить тест ")))
    check(sameHomework(a.copy(lessonId = null), a.copy(entryId = null)))
    check(!sameHomework(a.copy(lessonId = null, targetDate = ""), a.copy(entryId = null, lessonId = null, targetDate = "")))
    check(!sameHomework(a, a.copy(entryId = null, description = "Решить тест; прочитать главу")))
    println("Homework identity: 7 cases passed")
}
