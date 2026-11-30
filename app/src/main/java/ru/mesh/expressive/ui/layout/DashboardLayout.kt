package ru.mesh.expressive.ui.layout

/** Version-tolerant stable IDs, independent of translated display labels. */
data class DashboardLayout private constructor(
    val order: List<String>,
    val visible: Set<String>,
    private val sizes: Map<String, Int> = emptyMap()
) {
    fun size(id: String): Int = sizes[id] ?: 1
    fun resize(id: String): DashboardLayout = if (id !in order) this else copy(sizes = sizes + (id to ((size(id) + 1) % 3)))
    fun encode(): String {
        val base = order.joinToString(",") + "|" + order.filter { it in visible }.joinToString(",")
        val customSizes = order.filter { size(it) != 1 }.joinToString(",") { "$it:${size(it)}" }
        return if (customSizes.isBlank()) base else "$base|$customSizes"
    }
    fun toggle(id: String): DashboardLayout = if (id !in order) this else copy(visible = if (id in visible) visible - id else visible + id)
    fun move(id: String, delta: Int): DashboardLayout {
        val index = order.indexOf(id)
        if (delta !in listOf(-1, 1) || index < 0 || index + delta !in order.indices) return this
        val newOrder = order.toMutableList()
        newOrder.add(index + delta, newOrder.removeAt(index))
        return copy(order = newOrder)
    }
    companion object {
        val ids = listOf("DAY", "SUMMARY", "SCHEDULE", "HOMEWORK", "SERVICES", "VACATIONS")
        fun decode(encoded: String): DashboardLayout {
            val parts = encoded.split('|')
            if (parts.size !in 2..3) return DashboardLayout(ids, ids.toSet())
            val known = parts[0].split(',').filter { it in ids }.distinct()
            val added = ids.filterNot { it in known }
            // Missing known IDs are appended but hidden, keeping explicit user choices.
            val sizes = parts.getOrNull(2).orEmpty().split(',').mapNotNull {
                val id = it.substringBefore(':')
                val size = it.substringAfter(':', "").toIntOrNull()
                if (id in ids && size in 0..2) id to requireNotNull(size) else null
            }.toMap()
            return DashboardLayout(known + added, parts[1].split(',').filter { it in ids }.toSet(), sizes)
        }
    }
}
