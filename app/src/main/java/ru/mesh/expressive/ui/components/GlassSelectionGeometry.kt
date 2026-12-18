package ru.mesh.expressive.ui.components

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp

/** The layout supplies actual pixel bounds, including unequal weights and RTL order. */
internal inline fun glassSlot(position: Float, count: Int, bounds: (Int) -> Rect): Rect? {
    if (position !in 0f..(count - 1).toFloat()) return null
    val index = position.toInt()
    val start = bounds(index)
    if (start.isEmpty) return null
    if (position == index.toFloat()) return start
    val end = bounds(index + 1)
    return if (end.isEmpty) null else lerp(start, end, position - index)
}

/** Pull only the trailing edge back. Long jumps must never highlight the whole control. */
internal fun stretchLens(head: Rect, tail: Rect, reach: Float, vertical: Boolean): Rect {
    val delta = if (vertical) tail.center.y - head.center.y else tail.center.x - head.center.x
    val amount = delta.coerceIn(-reach, reach)
    return if (vertical) {
        head.copy(top = maxOf(head.top + minOf(amount, 0f), minOf(head.top, tail.top)),
            bottom = minOf(head.bottom + maxOf(amount, 0f), maxOf(head.bottom, tail.bottom)))
    } else {
        head.copy(left = maxOf(head.left + minOf(amount, 0f), minOf(head.left, tail.left)),
            right = minOf(head.right + maxOf(amount, 0f), maxOf(head.right, tail.right)))
    }
}
