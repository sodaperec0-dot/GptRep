package ru.mesh.expressive.shared

/** Canonical recovery input. Never send a credential in a URL or log. */
object ReMeshCredential {
    const val ORIGIN = "https://diktan.ru"
    private val format = Regex("[A-Za-z0-9_-]{43}")
    fun isValid(token: String): Boolean = format.matches(token)
    fun parse(input: String): String? = input.trim().removePrefix("$ORIGIN/#").takeIf(::isValid)
    fun invite(token: String): String {
        require(isValid(token)) { "Некорректный код восстановления" }
        return "$ORIGIN/#$token"
    }
}
