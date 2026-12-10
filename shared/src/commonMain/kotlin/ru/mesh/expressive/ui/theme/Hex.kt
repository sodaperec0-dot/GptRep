package ru.mesh.expressive.ui.theme

public fun normalizeHex(value: String): String? {
    val digits = value.trim().removePrefix("#")
    return digits.takeIf { it.length == 6 && it.all { char -> char in '0'..'9' || char.lowercaseChar() in 'a'..'f' } }?.uppercase()
}
