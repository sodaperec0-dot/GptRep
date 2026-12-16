package ru.mesh.expressive.ui.viewmodel

import org.junit.Assert.*
import org.junit.Test

class DiaryNavigationTest {
    private val saved = DiaryNavigation(MainTab.GLOBAL_SEARCH,
        listOf(MainTab.DASHBOARD, MainTab.MARKS, MainTab.DIARY_TOOLS), 2).save("child")

    @Test fun coldStartUsesPreferenceWhileRestorationUsesCurrentScreen() {
        val cold = diaryStart(true, "child", "HOMEWORK", null, false)
        assertEquals(MainTab.HOMEWORK, cold.tab)
        assertEquals(listOf(MainTab.DASHBOARD), cold.history)
        val resumed = diaryStart(true, "child", "HOMEWORK", saved, false)
        assertEquals(MainTab.GLOBAL_SEARCH, resumed.tab)
        assertEquals(MainTab.DIARY_TOOLS, resumed.history.last())
        assertEquals(2, resumed.tool)
        val home = DiaryNavigation(MainTab.DASHBOARD).save("child")
        assertEquals(MainTab.DASHBOARD, diaryStart(true, "child", "MARKS", home, false).tab)
    }

    @Test fun launchIntentOverridesSavedTabAndNeverRestoresAnotherProfile() {
        val launch = diaryStart(true, "child", "SCHEDULE", saved, true)
        assertEquals(DiaryNavigation(MainTab.DASHBOARD), launch)
        assertEquals(DiaryNavigation(MainTab.DASHBOARD), diaryStart(true, "other", "DASHBOARD", saved, false))
        assertEquals(DiaryNavigation(MainTab.AUTH), diaryStart(false, "child", "MARKS", saved, false))
        assertNull(DiaryNavigation(MainTab.AUTH).save("child"))
        assertNull(DiaryNavigation(MainTab.MARKS).save(null))
    }

    @Test fun damagedStateAndRemovedTabsAreSafe() {
        val fallback = DiaryNavigation(MainTab.DASHBOARD)
        assertEquals(fallback, diaryStart(true, "child", "AUTH", listOf("child"), false))
        assertEquals(fallback, diaryStart(true, "child", "UNKNOWN", listOf("child", "UNKNOWN", "x"), false))
        assertEquals(fallback, diaryStart(true, "child", "UNKNOWN", listOf("child", "AUTH", "2"), false))
        val other = diaryStart(true, "child", "HOMEWORK",
            listOf("child", "MARKS", "92", "AUTH", "NOTES", "INVALID"), false)
        assertEquals(0, other.tool)
        assertEquals(listOf(MainTab.NOTES), other.history)
        val many = DiaryNavigation(MainTab.MARKS, List(60) { MainTab.HOMEWORK }).save("child")!!
        assertEquals(23, many.size)
    }
}
