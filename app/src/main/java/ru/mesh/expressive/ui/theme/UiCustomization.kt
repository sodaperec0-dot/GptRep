package ru.mesh.expressive.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf

internal enum class UiOption(val title: String, vararg val choices: String) {
    ACCENT("Акцент", "По теме", "Нефрит", "Синий", "Янтарь", "Слива"),
    CORNERS("Радиус карточек", "По теме", "12 dp", "20 dp", "28 dp"),
    OUTLINE("Контуры карточек", "Тонкие", "Яркие", "Скрытые"),
    DENSITY("Интервалы в списках", "Обычные", "Компактные", "Свободные"),
    TEXT_SCALE("Текст", "По системе", "Чуть крупнее", "Крупнее"),
    DOCK_LABELS("Подписи вкладок", "Все", "Только выбранная", "Только значки"),
    DOCK_SWIPE("Свайп между вкладками", "Включён", "Выключен"),
    DOCK_APPEARANCE("Форма нижней панели", "Скруглённая", "Прямоугольная", "Сплошная"),
    GLASS_MOTION("Движение света", "Медленное", "Выраженное", "Статичное"),
    GLASS_STRENGTH("Цвет фона Glass", "Обычный", "Приглушённый", "Насыщенный"),
    LESSON_DETAIL("Урок", "Общий режим", "Панель", "Экран"),
    HOMEWORK_DETAIL("Задание", "Общий режим", "Панель", "Экран"),
    MARK_DETAIL("Оценка", "Общий режим", "Панель", "Экран"),
    HOMEWORK_START("Стартовый фильтр заданий", "На завтра", "По сроку", "Все", "Невыполненные"),
    WIDGET_ROOM("Кабинет в виджете", "Показывать", "Скрывать"),
    WIDGET_STYLE("Цвет виджета", "Зелёный", "Синий", "Тёмный"),
    SCHEDULE_VIEW("Вид расписания", "По настройкам", "Шкала", "Компактный список", "Вся неделя"),
    WEEKLY_MARK_STYLE("Оценки по неделям", "Компактная лента", "Карточки"),
    BOOK_STYLE("Палитра ReMesh", "Текущая тема", "Открытая книга"),
    HIGH_CONTRAST("Контраст", "Обычный", "Высокий")
}

internal enum class AppColorRole(val title: String) {
    PRIMARY("Акцент"), SECONDARY("Дополнительный акцент"), BACKGROUND("Фон"), SURFACE("Карточки")
}

internal fun normalizeHex(value: String): String? {
    val digits = value.trim().removePrefix("#")
    return digits.takeIf { it.length == 6 && it.all { char -> char in '0'..'9' || char.lowercaseChar() in 'a'..'f' } }?.uppercase()
}

data class AppearancePreset(
    val name: String,
    val spec: String,
    val css: String,
    val style: String,
    val themeMode: String,
    val amoled: Boolean,
    val glassOpacity: Float
)

internal data class UiCustomization(private val choices: Map<String, Int> = emptyMap()) {
    operator fun get(option: UiOption): Int = choices[option.name]?.takeIf { it in option.choices.indices } ?: 0

    fun update(option: UiOption, value: Int): UiCustomization =
        UiCustomization(if (value == 0) choices - option.name else choices + (option.name to value))

    fun withColor(role: AppColorRole, hex: String?): UiCustomization {
        val key = "HEX_${role.name}"
        if (hex == null) return UiCustomization(choices - key)
        val rgb = normalizeHex(hex)?.toInt(16) ?: return this
        return UiCustomization(choices + (key to rgb))
    }

    fun customColor(role: AppColorRole): Long? = choices["HEX_${role.name}"]?.let { 0xFF000000L or it.toLong() }

    val accent: Long? get() = listOf(null, 0xFF11816AL, 0xFF315DDE, 0xFFAA5918L, 0xFF7747A0L)[get(UiOption.ACCENT)]?.toLong()
    val radius: Int? get() = listOf(null, 12, 20, 28)[get(UiOption.CORNERS)]
    val fontScale: Float get() = listOf(1f, 1.12f, 1.25f)[get(UiOption.TEXT_SCALE)]
    val spacing: Int get() = listOf(8, 4, 14)[get(UiOption.DENSITY)]
    val glassSpeed: Int get() = if (get(UiOption.GLASS_MOTION) == 1) 4500 else 9000
    val glassStrength: Float get() = listOf(1f, 0.55f, 1.25f)[get(UiOption.GLASS_STRENGTH)]
    fun fullScreen(option: UiOption, inherited: Boolean): Boolean = when (get(option)) {
        1 -> false
        2 -> true
        else -> inherited
    }

    fun encode(): String = choices.entries.sortedBy { it.key }.joinToString(",") { "${it.key}:${it.value}" }

    companion object {
        fun decode(spec: String): UiCustomization {
            val choices = spec.split(',').mapNotNull { item ->
                val key = item.substringBefore(':')
                val value = item.substringAfter(':', "").toIntOrNull() ?: return@mapNotNull null
                val option = UiOption.entries.firstOrNull { it.name == key }
                val isColor = AppColorRole.entries.any { "HEX_${it.name}" == key }
                if ((option != null && value in 1 until option.choices.size) || (isColor && value in 0..0xFFFFFF)) key to value
                else null
            }.toMap()
            return UiCustomization(choices)
        }
    }
}

internal val LocalUiCustomization = staticCompositionLocalOf { UiCustomization() }
