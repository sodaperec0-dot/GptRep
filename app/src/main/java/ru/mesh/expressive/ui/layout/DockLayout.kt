package ru.mesh.expressive.ui.layout

import ru.mesh.expressive.ui.viewmodel.MainTab

internal val defaultDockTabs = listOf(MainTab.DASHBOARD, MainTab.SCHEDULE, MainTab.HOMEWORK, MainTab.MARKS)
internal val availableDockTabs = defaultDockTabs + listOf(MainTab.TOMORROW, MainTab.DIARY_TOOLS, MainTab.ATTENDANCE, MainTab.PORTFOLIO, MainTab.MEALS, MainTab.SETTINGS)

internal fun decodeDockTabs(spec: String): List<MainTab> {
    val saved = spec.split(',').mapNotNull { name -> availableDockTabs.firstOrNull { it.name == name } }
    return (saved + defaultDockTabs).distinct().take(defaultDockTabs.size)
}

internal fun List<MainTab>.encodeDockTabs(): String = joinToString(",") { it.name }
