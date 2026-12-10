import ru.mesh.expressive.shared.LessonTeacher
import ru.mesh.expressive.shared.fullTeacherName
import ru.mesh.expressive.shared.mergeLessonTeacher

fun main() {
    check(fullTeacherName(" Иванова ", "Елена", "Александровна") == "Иванова Елена Александровна")
    check(fullTeacherName(null, "Елена", " ") == "Елена")
    check(fullTeacherName(null, null, null).isEmpty())
    check(LessonTeacher("Учитель", " ").visibleName == null)
    check(LessonTeacher("Иванова Елена", " null ").visibleSpecialty == null)
    check(LessonTeacher("Иванова Елена", "Учитель математики").visibleSpecialty == "Учитель математики")
    val prior = LessonTeacher("Иванова Е. А.", "Учитель математики")
    check(mergeLessonTeacher(prior, LessonTeacher("Иванова Елена Александровна", null)) == LessonTeacher("Иванова Елена Александровна", "Учитель математики"))
    check(mergeLessonTeacher(prior, LessonTeacher("Петрова Елена Александровна", null)).visibleSpecialty == null)
    check(mergeLessonTeacher(prior, LessonTeacher(null, null)).visibleName == "Иванова Е. А.")
    check(mergeLessonTeacher(prior, LessonTeacher("Иванова Е. А.", "Педагог")).visibleSpecialty == "Педагог")
    check(mergeLessonTeacher(LessonTeacher("Иванова Елена Александровна", null), LessonTeacher("Иванова Е.А.", null)).visibleName == "Иванова Елена Александровна")
    check(mergeLessonTeacher(prior, LessonTeacher("Иванова", null)).visibleSpecialty == null)
    println("Lesson teacher: 12 cases passed")
}
