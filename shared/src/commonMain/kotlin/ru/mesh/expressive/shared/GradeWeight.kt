package ru.mesh.expressive.shared

/** Do not truncate non-integer weights or turn arbitrary weights into a plus sign. */
fun gradeWeightSuperscript(weight: Double): String {
    if (!weight.isFinite() || weight < 0 || weight == 1.0) return ""
    val raw = weight.toString().removeSuffix(".0")
    val superscripts = "⁰¹²³⁴⁵⁶⁷⁸⁹"
    return raw.map { ch ->
        when (ch) {
            in '0'..'9' -> superscripts[ch - '0']
            '.' -> '˙'
            'E', 'e' -> 'ᴱ'
            '-' -> '⁻'
            '+' -> '⁺'
            else -> ch
        }
    }.joinToString("")
}
