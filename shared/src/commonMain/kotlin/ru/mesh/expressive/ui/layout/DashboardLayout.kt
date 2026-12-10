package ru.mesh.expressive.ui.layout

data class DashboardBlockStyle(val rgb: Int? = null, val opacity: Int = 100)

/** Version-tolerant stable IDs, independent of translated display labels. */
data class DashboardLayout private constructor(
    val order: List<String>,
    val visible: Set<String>,
    private val sizes: Map<String, Int> = emptyMap(),
    private val styles: Map<String, DashboardBlockStyle> = emptyMap()
) {
    fun size(id: String): Int = sizes[id] ?: 1
    fun resize(id: String): DashboardLayout {
        if (id !in order) return this
        val next = (size(id) + 1) % 3
        return copy(sizes = if (next == 1) sizes - id else sizes + (id to next))
    }
    fun style(id: String): DashboardBlockStyle? = styles[id]
    fun customize(id: String, style: DashboardBlockStyle?): DashboardLayout =
        if (id !in order) this else copy(styles = if (style == null || (style.rgb != null && style.rgb !in 0..0xFFFFFF)) styles - id
            else styles + (id to style.copy(opacity = style.opacity.coerceIn(50, 100))))

    fun encode(): String {
        val base = order.joinToString(",") + "|" + order.filter { it in visible }.joinToString(",")
        val customSizes = order.filter { size(it) != 1 }.joinToString(",") { "$it:${size(it)}" }
        val styleSpec = styles.entries.sortedBy { it.key }.joinToString(",") { (id, value) ->
            "$id:${value.rgb?.toString(16).orEmpty()}:${value.opacity}"
        }
        return when {
            styleSpec.isNotEmpty() -> "$base|$customSizes|$styleSpec"
            customSizes.isNotBlank() -> "$base|$customSizes"
            else -> base
        }
    }
    fun toggle(id: String): DashboardLayout = if (id !in order) this else copy(visible = if (id in visible) visible - id else visible + id)
    fun move(id: String, delta: Int): DashboardLayout {
        val index = order.indexOf(id)
        if (delta !in listOf(-1, 1) || index < 0 || index + delta !in order.indices) return this
        val newOrder = order.toMutableList()
        newOrder.add(index + delta, newOrder.removeAt(index))
        return copy(order = newOrder)
    }
    fun moveTo(id: String, target: String): DashboardLayout {
        val from = order.indexOf(id)
        val to = order.indexOf(target)
        if (from < 0 || to < 0 || from == to) return this
        val updated = order.toMutableList()
        updated.add(to, updated.removeAt(from))
        return copy(order = updated)
    }
    companion object {
        val ids = listOf("DAY", "SUMMARY", "RECENT_MARKS", "SCHEDULE", "HOMEWORK", "SERVICES", "VACATIONS")
        fun decode(encoded: String): DashboardLayout {
            val parts = encoded.split('|')
            if (parts.size !in 2..4) return DashboardLayout(ids, ids.toSet())
            val known = parts[0].split(',').filter { it in ids }.distinct()
            val added = ids.filterNot { it in known }
            // Missing known IDs are appended but hidden, keeping explicit user choices.
            val sizes = parts.getOrNull(2).orEmpty().split(',').mapNotNull {
                val id = it.substringBefore(':')
                val size = it.substringAfter(':', "").toIntOrNull()
                if (id in ids && size in listOf(0, 2)) id to requireNotNull(size) else null
            }.toMap()
            val styles = parts.getOrNull(3).orEmpty().split(',').mapNotNull { entry ->
                val fields = entry.split(':')
                val id = fields.firstOrNull()
                val opacity = fields.getOrNull(2)?.toIntOrNull()
                val rgb = fields.getOrNull(1)?.takeIf { it.isNotEmpty() }?.toIntOrNull(16)
                if (fields.size == 3 && id in ids && opacity != null && opacity in 50..100 &&
                    (fields[1].isEmpty() || (rgb != null && rgb in 0..0xFFFFFF)))
                    requireNotNull(id) to DashboardBlockStyle(rgb, opacity) else null
            }.toMap()
            return DashboardLayout(known + added, parts[1].split(',').filter { it in ids }.toSet(), sizes, styles)
        }
    }
}
