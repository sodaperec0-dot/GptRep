package ru.mesh.expressive.shared

/** Geometry and input boundaries shared by Aurora's interactive controls. */
object AuroraMotion {
    fun opacityPercent(value: Int): Int = value.coerceIn(50, 100)
    fun blurRadius(value: Int): Int = value.coerceIn(0, 20)
    fun opensMenu(dragDp: Float): Boolean = dragDp.isFinite() && dragDp >= 40f
    fun dockWeight(selected: Boolean, availableDp: Float, count: Int, fontScale: Float): Float {
        if (!selected || !availableDp.isFinite() || !fontScale.isFinite() || fontScale > 1.3f || count !in 2..6) return 1f
        // Preserve at least 48dp per inactive target and reserve room for its icon.
        return (availableDp / 48f - (count - 1)).coerceIn(1f, 1.65f)
    }
}
