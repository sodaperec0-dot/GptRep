import ru.mesh.expressive.shared.gradeWeightSuperscript
fun main() {
    check(gradeWeightSuperscript(1.0) == "")
    check(gradeWeightSuperscript(2.0) == "²")
    check(gradeWeightSuperscript(1.5) == "¹˙⁵")
    check(gradeWeightSuperscript(2.75) == "²˙⁷⁵")
    check(gradeWeightSuperscript(10.0) == "¹⁰")
    check(gradeWeightSuperscript(0.5) == "⁰˙⁵")
    check(gradeWeightSuperscript(0.0) == "⁰")
    check(gradeWeightSuperscript(-1.0) == "")
    check(gradeWeightSuperscript(Double.NaN) == "")
    check(gradeWeightSuperscript(Double.POSITIVE_INFINITY) == "")
    println("Grade weights: 10 cases passed")
}
