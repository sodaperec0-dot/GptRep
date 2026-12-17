package ru.mesh.expressive.data.repository

import ru.mesh.expressive.data.remote.EpguStudentInfoDto
import ru.mesh.expressive.data.remote.WebProfileResponse
import ru.mesh.expressive.shared.chooseFamilyChild

internal data class FamilyChoice(
    val parent: Long?, val authorized: List<Long>, val selected: Long?,
    val needsSelection: Boolean
)

/** A partial/error response must not be interpreted as authorization for a different diary. */
internal fun WebProfileResponse.familyChoice(
    current: Long, requested: Long?, parentSession: Boolean
): FamilyChoice {
    val owner = profile?.id?.takeIf { it > 0 }
    val ids = children.mapNotNull { it.id?.takeIf { id -> id > 0 } }.distinct()
    val parent = owner?.takeIf { parentSession || (ids.size > 1 && ids.any { it != owner }) }
    val allowed = ids.filterNot { it == parent }
    val selected = chooseFamilyChild(allowed, current, requested)
    val missing = requested == null && selected == null && when {
        parent != null -> true
        current <= 0 -> false
        allowed.isNotEmpty() -> true
        else -> owner != null && owner != current
    }
    return FamilyChoice(parent, allowed, selected, missing)
}

internal fun List<EpguStudentInfoDto>.activeStudent(previous: String?): EpguStudentInfoDto? {
    val allowed = filter { !it.studentId.isNullOrBlank() && it.disabled != true }
    return if (previous.isNullOrBlank()) allowed.firstOrNull() else allowed.firstOrNull { it.studentId == previous }
}
