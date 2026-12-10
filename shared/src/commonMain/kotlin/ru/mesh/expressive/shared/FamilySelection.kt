package ru.mesh.expressive.shared

/** Explicit selection never falls back to another child. Only server-authorized IDs enter this function. */
internal fun chooseFamilyChild(ids: List<Long>, current: Long, requested: Long?): Long? {
    val valid = ids.filter { it > 0 }.distinct()
    if (requested != null) return requested.takeIf { it in valid }
    return current.takeIf { it in valid } ?: valid.firstOrNull()
}

internal fun nextFamilyChild(ids: List<Long>, current: Long, direction: Int): Long? {
    val valid = ids.filter { it > 0 }.distinct()
    val index = valid.indexOf(current)
    if (index < 0 || valid.size < 2 || direction !in setOf(-1, 1)) return null
    return valid[(index + direction + valid.size) % valid.size]
}
