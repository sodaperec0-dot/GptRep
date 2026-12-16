package ru.mesh.expressive.ui.viewmodel

private const val MAX_HISTORY = 20

/** Stable tab names only. Never serialize diary objects, credentials or account IDs. */
internal data class DiaryNavigation(
    val tab: MainTab, val history: List<MainTab> = emptyList(), val tool: Int = 0
) {
    fun save(owner: String?): ArrayList<String>? {
        if (owner.isNullOrBlank() || tab == MainTab.AUTH) return null
        return arrayListOf(owner, tab.name, tool.toString()).apply {
            history.takeLast(MAX_HISTORY).filterNot { it == MainTab.AUTH }.mapTo(this) { it.name }
        }
    }
}

private fun knownTab(name: String) = MainTab.entries.firstOrNull { it.name == name && it != MainTab.AUTH }

internal fun diaryStart(
    loggedIn: Boolean, owner: String?, preferred: String, saved: List<String>?, explicit: Boolean
): DiaryNavigation {
    if (!loggedIn) return DiaryNavigation(MainTab.AUTH)
    if (explicit) return DiaryNavigation(MainTab.DASHBOARD)
    if (!owner.isNullOrBlank() && saved != null && saved.size >= 3 && saved.first() == owner) {
        val tab = knownTab(saved[1])
        if (tab != null) {
            val history = saved.drop(3).takeLast(MAX_HISTORY).mapNotNull(::knownTab)
            val tool = saved[2].toIntOrNull()?.takeIf { it in 0..3 } ?: 0
            return DiaryNavigation(tab, history, tool)
        }
    }
    val first = knownTab(preferred)
    return when (first) {
        MainTab.MARKS, MainTab.SCHEDULE, MainTab.HOMEWORK -> DiaryNavigation(first, listOf(MainTab.DASHBOARD))
        else -> DiaryNavigation(MainTab.DASHBOARD)
    }
}
