import ru.mesh.expressive.shared.*
fun main() {
    var n=0
    fun case(ok:Boolean) { check(ok); n++ }
    case(matchesDiaryDate("2026-12-09", "2026-12-01", "2026-12-10"))
    case(!matchesDiaryDate("2026-12-11", "2026-12-01", "2026-12-10"))
    case(!matchesDiaryDate("", "2026-12-01", ""))
    case(matchesDiaryDate("", "", ""))
    case(!matchesDiaryDate("2026-02-30", "2026-02", ""))
    case(matchesDiaryDate("2024-02-29", "2024-02", "2024-02"))
    case(!matchesDiaryDate("2025-02-29", "2025-02", ""))
    case(!matchesDiaryDate("2026-12-09", "2026-12-10", "2026-12-01"))
    case(!matchesDiaryDate("2026-12-09", "bad", ""))
    case(matchesDiaryDate("2026-12-31", "", "2026-12"))
    println("Connect date filters: $n passed")
}
