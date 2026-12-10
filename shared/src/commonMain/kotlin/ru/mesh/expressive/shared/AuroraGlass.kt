package ru.mesh.expressive.shared

/** Shared Aurora reference palette; keep user overrides in each platform's settings. */
object AuroraGlass {
    const val base = 0xFF20254BL
    const val purple = 0xFF9B79E8L
    const val teal = 0xFF17677BL
    const val darkSurface = 0xFF4E456FL
    const val lightSurface = 0xFFF2EBFFL
    const val accent = 0xFFC4AEFFL
    const val defaultOpacity = .65f
    const val minOpacity = .50f
    const val radius = 24
    /** Relative luminance crossover maximizing black/white contrast (WCAG). */
    fun useDarkText(luminance: Float): Boolean = luminance.isFinite() && luminance.coerceIn(0f, 1f) >= .1791288f
    fun opacity(value: Float) = if (value.isFinite()) value.coerceIn(minOpacity, 1f) else defaultOpacity
}

/** The launcher owns the outer bounds. Keep the content usable at those actual bounds. */
data class WidgetGeometry(val padding: Int, val title: Int, val clock: Int, val showDetail: Boolean, val showLabel: Boolean) {
    companion object {
        fun calculate(width: Int, height: Int, padding: Int, text: Int, format: Int): WidgetGeometry {
            val compact = width < 140 || height < 80 || format == 0
            val tiny = height < 62 || width < 115
            val p = padding.coerceIn(4, 32).coerceAtMost(if (tiny) 4 else if (compact) 8 else minOf(width / 7, height / 7).coerceAtLeast(4))
            val title = text.coerceIn(12, 36).let { if (tiny) minOf(it, 15) else if (compact) minOf(it, 17) else if (format == 2) maxOf(it, 24) else it }
            return WidgetGeometry(p, title, title + if (tiny) 2 else if (compact) 3 else 8, !compact && height >= 100, !tiny)
        }
    }
}
