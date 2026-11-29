package ru.mesh.expressive.ui.layout

/** Version-tolerant stable IDs, independent of translated display labels. */
data class DashboardLayout private constructor(val order: List<String>, val visible: Set<String>) {
    fun encode(): String = order.joinToString(",") + "|" + order.filter { it in visible }.joinToString(",")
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
            if (parts.size != 2) return DashboardLayout(ids, ids.toSet())
            val known = parts[0].split(',').filter { it in ids }.distinct()
            val added = ids.filterNot { it in known }
            // Missing known IDs are appended but hidden, keeping explicit user choices.
            return DashboardLayout(known + added, parts[1].split(',').filter { it in ids }.toSet())
        }
    }
}
