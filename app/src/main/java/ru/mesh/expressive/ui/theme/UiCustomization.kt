package ru.mesh.expressive.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf

internal enum class UiOption(val title: String, vararg val choices: String) {
    ACCENT("Акцент", "По теме", "Нефрит", "Синий", "Янтарь", "Слива"),
    CORNERS("Радиус карточек", "По теме", "12 dp", "20 dp", "28 dp"),
    OUTLINE("Контуры карточек", "Тонкие", "Яркие", "Скрытые"),
    DENSITY("Интервалы в списках", "Обычные", "Компактные", "Свободные"),
    TEXT_SCALE("Текст", "По системе", "Чуть крупнее", "Крупнее"),
    DOCK_LABELS("Подписи вкладок", "Все", "Только выбранная", "Только значки", "Динамическая капсула"),
    DOCK_SWIPE("Свайп между вкладками", "Включён", "Выключен"),
    DOCK_APPEARANCE("Нижняя панель", "Floating", "Classic", "Custom", "Capsule", "Glass", "Minimal"),
    MENU_APPEARANCE("Основное меню", "Sidebar", "Aurora Menu сверху", "Compact Menu"),
    GLASS_MATERIAL("Материал", "Adaptive", "Crystal", "Frosted", "Deep Glass", "Pearl Glass", "Aurora Prism", "Custom Glass"),
    GLASS_QUALITY("Качество стекла", "Auto", "Battery Saver", "Balanced", "High", "Ultra"),
    GLASS_AUTO_CONTRAST("Автоконтраст стекла", "Адаптивный", "Выключен"),
    GLASS_BEND("Преломление Custom Glass", "Выключено", "Мягкое", "Среднее", "Сильное"),
    GLASS_BLUR("Размытие", "Обычное", "Слабое", "Среднее", "Сильное", "Выключено"),
    GLASS_CARD("Прозрачность карточек", "Общая", "75%", "88%", "100%", "50%", "65%"),
    GLASS_TOP("Прозрачность верхней панели", "Общая", "75%", "88%", "100%", "50%", "65%"),
    GLASS_DOCK("Прозрачность нижней панели", "Общая", "75%", "88%", "100%", "50%", "65%"),
    GLASS_MOTION("Движение света", "Медленное", "Выраженное", "Статичное"),
    GLASS_STRENGTH("Цвет фона Glass", "Обычный", "Приглушённый", "Насыщенный"),
    LESSON_DETAIL("Урок", "Общий режим", "Панель", "Экран"),
    HOMEWORK_DETAIL("Задание", "Общий режим", "Панель", "Экран"),
    MARK_DETAIL("Оценка", "Общий режим", "Панель", "Экран"),
    HOMEWORK_START("Стартовый фильтр заданий", "К следующему учебному дню", "По сроку", "Все", "Невыполненные"),
    WIDGET_ROOM("Кабинет в виджете", "Показывать", "Скрывать"),
    WIDGET_STYLE("Цвет виджета", "Зелёный", "Синий", "Тёмный"),
    SCHEDULE_VIEW("Вид расписания", "По настройкам", "Шкала", "Компактный список", "Вся неделя"),
    WEEKLY_MARK_STYLE("Оценки по неделям", "Компактная лента", "Карточки"),
    BOOK_STYLE("Палитра ReMesh", "Текущая тема", "Открытая книга"),
    REACTIVE_GLASS("Реакция стекла", "Мягкая", "Выключена", "Яркая"),
    AURORA_ISLAND("Aurora Island", "Показывать", "Скрывать"),
    RADIAL_ACTIONS("Быстрые действия", "Круговое меню", "Список"),
    RADIAL_SHAPE("Форма меню", "Circle", "Arc", "Orbit", "Fan", "Adaptive"),
    RADIAL_LABELS("Подписи", "Показывать", "Только значки"),
    RADIAL_SPACING("Расположение", "По размеру экрана", "Ближе к центру", "Ближе к краю"),
    FOCUS_MODE("Режим фокуса", "Обычный", "Учебный фокус"),
    MOTION_MORPH("Трансформация деталей", "Включена", "Выключена"),
    TRANSITION_STYLE("Стиль переходов", "Глубина", "Плавный", "Быстрый", "Без переходов"),
    MOTION_SPEED("Скорость анимаций", "100%", "75%", "125%", "150%", "50%"),
    HIGH_CONTRAST("Контраст", "Обычный", "Высокий"),
    ISLAND_WIDTH("Ширина капсулы", "По экрану", "300 dp", "240 dp"),
    ISLAND_FINISH("Поверхность капсулы", "По теме", "Матовое стекло", "Контрастная"),
    ISLAND_MARK_DETAILS("Содержание оценки", "Показывать", "Скрывать")
}

internal enum class AppColorRole(val title: String) {
    PRIMARY("Акцент"), SECONDARY("Дополнительный акцент"), BACKGROUND("Фон"), SURFACE("Карточки")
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

    fun update(option: UiOption, value: Int): UiCustomization {
        if (value !in option.choices.indices) return this
        val base = when (option) {
            UiOption.GLASS_DOCK -> choices - "GLASS_DOCK_PERCENT"
            UiOption.GLASS_BLUR -> choices - "GLASS_BLUR_DP"
            UiOption.MOTION_SPEED -> choices - "MOTION_SPEED_PERCENT"
            else -> choices
        }
        return UiCustomization(if (value == 0) base - option.name else base + (option.name to value))
    }

    val radialOrder: Int? get() = choices["RADIAL_ORDER"]
    fun withRadialOrder(code: Int?): UiCustomization =
        UiCustomization(if (code == null) choices - "RADIAL_ORDER" else choices + ("RADIAL_ORDER" to code))

    fun withGlassDockPercent(value: Int): UiCustomization = UiCustomization(
        choices - UiOption.GLASS_DOCK.name + ("GLASS_DOCK_PERCENT" to ru.mesh.expressive.shared.AuroraMotion.opacityPercent(value)))
    fun withGlassBlurDp(value: Int): UiCustomization = UiCustomization(
        choices - UiOption.GLASS_BLUR.name + ("GLASS_BLUR_DP" to ru.mesh.expressive.shared.AuroraMotion.blurRadius(value)))

    fun withMotionTuning(tuning: ru.mesh.expressive.shared.MotionTuning): UiCustomization {
        val safe = tuning.sanitized()
        return UiCustomization(choices - UiOption.MOTION_SPEED.name + mapOf(
            "MOTION_SPEED_PERCENT" to safe.speed, "MOTION_SPRING_PERCENT" to safe.spring, "MOTION_DEPTH_PERCENT" to safe.depth))
    }
    val motionTuning: ru.mesh.expressive.shared.MotionTuning get() = ru.mesh.expressive.shared.MotionTuning(
        choices["MOTION_SPEED_PERCENT"] ?: listOf(100,75,125,150,50)[get(UiOption.MOTION_SPEED)],
        choices["MOTION_SPRING_PERCENT"] ?: 40, choices["MOTION_DEPTH_PERCENT"] ?: 25).sanitized()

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
    val motionSpeed: Int get() = motionTuning.speed
    val glassSpeed: Int get() = if (get(UiOption.GLASS_MOTION) == 1) 4500 else 9000
    val glassStrength: Float get() = listOf(1f, 0.55f, 1.25f)[get(UiOption.GLASS_STRENGTH)]
    val glassBlur: Int get() = choices["GLASS_BLUR_DP"] ?: intArrayOf(8, 4, 12, 20, 0)[get(UiOption.GLASS_BLUR)]
    fun glassAlpha(option: UiOption, inherited: Float): Float =
        if (get(UiOption.HIGH_CONTRAST) == 1) 1f else
            if (option == UiOption.GLASS_DOCK && choices.containsKey("GLASS_DOCK_PERCENT")) choices.getValue("GLASS_DOCK_PERCENT") / 100f else
            when (get(option)) { 1 -> .75f; 2 -> .88f; 3 -> 1f; 4 -> .50f; 5 -> .65f; else -> ru.mesh.expressive.shared.AuroraGlass.opacity(inherited) }
    fun fullScreen(option: UiOption, inherited: Boolean): Boolean = when (get(option)) {
        1 -> false
        2 -> true
        else -> inherited
    }

    fun displayValue(option: UiOption): String = when (option) {
        UiOption.GLASS_DOCK -> choices["GLASS_DOCK_PERCENT"]?.let { "$it%" } ?: option.choices[get(option)]
        UiOption.GLASS_BLUR -> choices["GLASS_BLUR_DP"]?.let { "$it dp" } ?: option.choices[get(option)]
        UiOption.MOTION_SPEED -> "${motionSpeed}%"
        else -> option.choices[get(option)]
    }

    fun encode(): String = choices.entries.sortedBy { it.key }.joinToString(",") { "${it.key}:${it.value}" }

    companion object {
        fun decode(spec: String): UiCustomization {
            val choices = spec.split(',').mapNotNull { item ->
                val key = item.substringBefore(':')
                val value = item.substringAfter(':', "").toIntOrNull() ?: return@mapNotNull null
                val option = UiOption.entries.firstOrNull { it.name == key }
                val isColor = AppColorRole.entries.any { "HEX_${it.name}" == key }
                if ((option != null && value in 1 until option.choices.size) || (isColor && value in 0..0xFFFFFF) ||
                    (key == "RADIAL_ORDER" && value in 1..0xFFFFFF) ||
                    (key == "GLASS_DOCK_PERCENT" && value in 50..100) || (key == "GLASS_BLUR_DP" && value in 0..20) ||
                    (key == "MOTION_SPEED_PERCENT" && value in 50..150) ||
                    (key in listOf("MOTION_SPRING_PERCENT","MOTION_DEPTH_PERCENT") && value in 0..100)) key to value
                else null
            }.toMap()
            return UiCustomization(choices)
        }
    }
}

internal val LocalUiCustomization = staticCompositionLocalOf { UiCustomization() }

/** A temporary, unsaved appearance transaction. Applied at the theme root only. */
internal data class QuickGlassPreview(val enabled: Boolean, val classicWhenDisabled: Boolean, val opacity: Float, val options: UiCustomization)
