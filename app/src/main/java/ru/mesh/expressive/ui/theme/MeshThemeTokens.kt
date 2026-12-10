package ru.mesh.expressive.ui.theme

/** Strict, local CSS-variable subset. No selectors, URLs, imports or executable code. */
data class MeshThemeTokens(
    val accent: Long? = null,
    val background: Long? = null,
    val surface: Long? = null,
    val cardRadius: Int? = null,
    val glassOpacity: Float? = null
) {
    companion object {
        fun parse(source: String): Result<MeshThemeTokens> = runCatching {
            require(source.length <= 4096) { "Тема слишком большая" }
            if (source.isBlank()) return@runCatching MeshThemeTokens()
            val css = source.trim()
            require(css.startsWith(":root") && css.substringAfter(":root").trimStart().startsWith("{") && css.endsWith("}")) { "Ожидается блок :root { ... }" }
            val body = css.substringAfter('{').dropLast(1)
            val values = mutableMapOf<String, String>()
            body.split(';').filter { it.isNotBlank() }.forEach { declaration ->
                val parts = declaration.split(':', limit = 2)
                require(parts.size == 2) { "Некорректное свойство" }
                val key = parts[0].trim()
                require(key in setOf("--accent", "--background", "--surface", "--card-radius", "--glass-opacity")) { "Неизвестное свойство: $key" }
                require(key !in values) { "Повтор свойства: $key" }
                values[key] = parts[1].trim()
            }
            fun color(key: String): Long? = values[key]?.let {
                require(Regex("#[0-9a-fA-F]{6}").matches(it)) { "$key: нужен цвет #RRGGBB" }
                0xFF000000L or it.drop(1).toLong(16)
            }
            val radius = values["--card-radius"]?.let {
                require(Regex("[0-9]{1,2}(dp|px)?").matches(it)) { "Радиус: целое число 8–32 dp" }
                it.removeSuffix("dp").removeSuffix("px").toInt().also { n -> require(n in 8..32) { "Радиус: 8–32 dp" } }
            }
            val opacity = values["--glass-opacity"]?.let {
                val n = it.toFloatOrNull()
                require(n != null && n.isFinite() && n in 0.50f..1f) { "Прозрачность: 0.50–1" }
                n
            }
            MeshThemeTokens(color("--accent"), color("--background"), color("--surface"), radius, opacity)
        }
    }
}
