package ru.mesh.expressive.ui.layout

import ru.mesh.expressive.shared.AuroraMotion

internal data class DockSizing(val labels: Int, val widths: List<Float>, val separateCaption: Boolean = false)

/** Widths are dp. Keep the user's preference intact, adapting only the current rendering. */
internal fun sizeDock(
    requested: Int, textWidths: List<Float>, active: Int, available: Float, fontScale: Float
): DockSizing {
    val count = textWidths.size
    if (count == 0) return DockSizing(2, emptyList())
    val width = maxOf(available, 48f * count)
    val equal = List(count) { width / count }
    val activeText = textWidths.getOrNull(active)
    val icons = DockSizing(2, equal)
    if (requested == 2) return icons
    if (requested == 0) {
        val minimum = textWidths.map { maxOf(48f, it + 4f) }
        val spare = width - minimum.sum()
        if (minimum.all { it <= equal.first() }) return DockSizing(0, equal)
        if (spare >= 0f) return DockSizing(0, minimum.map { it + spare / count })
    }
    if (activeText == null) return icons
    if (requested == 3) {
        val scale = AuroraMotion.dockWeight(true, width, count, fontScale)
        val other = width / (count - 1 + scale)
        if (other * scale >= activeText + 44f) {
            return DockSizing(3, List(count) { if (it == active) other * scale else other })
        }
    }
    val needed = maxOf(activeText + 4f, equal.first())
    if (needed <= width - (count - 1) * 48f) {
        return DockSizing(1, List(count) { if (it == active) needed else (width - needed) / (count - 1) })
    }
    return icons.copy(separateCaption = true)
}
