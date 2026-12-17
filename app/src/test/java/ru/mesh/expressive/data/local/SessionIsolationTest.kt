package ru.mesh.expressive.data.local

import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.data.model.*
import ru.mesh.expressive.ui.layout.DashboardBlockStyle
import ru.mesh.expressive.ui.layout.DashboardLayout

class SessionIsolationTest {
    private val prefs = VolatileSessionPreferences()
    private val session = SessionManager(prefs).apply {
        authToken = "synthetic-session"
        setFamilyIdentity(100, 101, 101, "a", 11)
    }
    private val note = PersonalStudyNote(
        PersonalNoteTarget("manual:test", "Урок", 0), PersonalNoteKind.REMINDER, "Принести атлас"
    )
    private val task = HomeworkItem(id = "42", subject = "География", description = "Карта")
    private fun fillDiary() {
        session.cachedProfile = StudentProfile(id = "101")
        session.cachedWeekSchedule = mapOf("2026-12-18" to listOf(LessonScheduleItem(id = "1")))
        session.cachedSubjectSummaries = listOf(SubjectSummary(subject = "География"))
        val day = setOf("2026-12-18")
        session.saveSchedule(session.cachedWeekSchedule!!, day, java.time.LocalDate.parse(day.single()))
        session.saveHomework(listOf(task), HomeworkCoverage(day, day))
        session.studyNotes = listOf(note)
        session.homeworkSteps = mapOf(task.id to listOf(HomeworkStep("1", "Прочитать")))
        session.saveHomework(listOf(task.copy(pendingCompletion = true)))
    }

    @Test fun switchingIdentityCannotExposeOldCacheEvenBeforeReload() {
        fillDiary()
        val old = session.vipHistoryScope
        session.setFamilyIdentity(100, 102, 102, "b", 12)
        val reopened = SessionManager(prefs)
        assertNull(reopened.cachedProfile)
        assertTrue(reopened.cachedWeekSchedule.isNullOrEmpty())
        assertTrue(reopened.cachedHomeworkList.isNullOrEmpty())
        assertTrue(reopened.cachedSubjectSummaries.isNullOrEmpty())
        assertNull(reopened.diaryCoverage("homework", "2026-12-18"))
        assertNull(reopened.diaryCoverage("schedule", "2026-12-18"))
        assertTrue(reopened.studyNotes.isEmpty())
        assertTrue(reopened.homeworkSteps.isEmpty())
        assertFalse(reopened.editNote(old, null, note))
        assertNull(reopened.withPersonalProgress(listOf(task)).single().pendingCompletion)
        reopened.setFamilyIdentity(100, 101, 101, "a", 11)
        assertEquals(listOf(note), reopened.studyNotes)
        assertEquals(true, reopened.withPersonalProgress(listOf(task)).single().pendingCompletion)
    }

    @Test fun sameChildRefreshKeepsOfflineFallback() {
        fillDiary()
        session.setFamilyIdentity(100, 101, 101, "a", 11)
        assertEquals("101", session.cachedProfile?.id)
        assertEquals(1, session.cachedHomeworkList?.size)
    }

    @Test fun ordinaryLogoutPreservesPersonalDataAndBothLayoutChoices() {
        session.dashboardLayoutSpec = "manual"
        session.adaptiveHome = true
        fillDiary()
        session.logout()
        assertFalse(session.isLoggedIn)
        assertTrue(session.studyNotes.isEmpty())
        assertNull(session.cachedProfile)
        val reopened = SessionManager(prefs)
        reopened.authToken = "next-synthetic-session"
        reopened.setFamilyIdentity(100, 101, 101, "a", 11)
        assertTrue(reopened.adaptiveHome)
        assertEquals("manual", reopened.dashboardLayoutSpec)
        assertEquals(note, reopened.studyNotes.single())
        assertEquals(true, reopened.withPersonalProgress(listOf(task)).single().pendingCompletion)
    }

    @Test fun switchingToManualAndRestartPreservesLegacyLayout() {
        session.dashboardLayoutSpec = "original"
        assertFalse(session.adaptiveHome)
        session.adaptiveHome = true
        SessionManager(prefs).adaptiveHome = false
        assertEquals("original", SessionManager(prefs).dashboardLayoutSpec)
        assertFalse(SessionManager(prefs).adaptiveHome)
    }

    @Test fun editingInStudioBeforeFirstModeSwitchKeepsTimeBasedHomeOnRestart() {
        val customized = DashboardLayout.decode("").moveTo("SCHEDULE", "DAY")
            .toggle("VACATIONS").resize("HOMEWORK")
            .customize("SCHEDULE", DashboardBlockStyle(0x08102F, 67))
        assertTrue(session.adaptiveHome)
        session.saveManualDashboard(customized.encode())
        val reopened = SessionManager(prefs)
        assertTrue(reopened.adaptiveHome)
        reopened.adaptiveHome = false
        assertEquals(customized, DashboardLayout.decode(SessionManager(prefs).dashboardLayoutSpec))
    }

    @Test fun updatingManualLayoutAndSwitchingModesKeepsEachChoice() {
        session.adaptiveHome = false
        val reordered = DashboardLayout.decode("").moveTo("HOMEWORK", "DAY")
        session.saveManualDashboard(reordered.encode())
        val reopened = SessionManager(prefs)
        assertFalse(reopened.adaptiveHome)
        reopened.adaptiveHome = true
        val draft = reordered.toggle("SERVICES").resize("RECENT_MARKS")
        reopened.saveManualDashboard(draft.encode())
        assertTrue(SessionManager(prefs).adaptiveHome)
        assertEquals(draft, DashboardLayout.decode(SessionManager(prefs).dashboardLayoutSpec))
    }

    @Test fun replacingHomeworkWindowCannotAdvertiseObsoleteCoverage() {
        val first = (10..12).map { "2026-12-$it" }.toSet()
        val second = (12..15).map { "2026-12-$it" }.toSet()
        session.saveHomework(listOf(task), HomeworkCoverage(first, first))
        session.saveHomework(emptyList(), HomeworkCoverage(second, second))
        assertNull(session.diaryCoverage("homework", "2026-12-10"))
        assertNotNull(session.diaryCoverage("homework", "2026-12-12"))
    }

    @Test fun explicitFullResetAlsoClearsPersonalData() {
        fillDiary()
        session.dashboardLayoutSpec = "manual"
        session.logout()
        session.clear()
        val after = SessionManager(prefs)
        assertTrue(after.temporaryStorage)
        after.authToken = "synthetic-session"
        after.setFamilyIdentity(100, 101, 101, "a", 11)
        assertTrue(after.studyNotes.isEmpty())
        assertTrue(after.homeworkSteps.isEmpty())
        assertNull(after.withPersonalProgress(listOf(task)).single().pendingCompletion)
        assertTrue(after.dashboardLayoutSpec.isEmpty())
    }

    @Test fun changingProviderWithAnActiveDiaryRequiresLogoutEvenForCustomHosts() {
        assertFalse(session.needsLogoutForRegion(session.selectedRegionId, null))
        assertTrue(session.needsLogoutForRegion(0, "https://first.example.org"))
        assertEquals("synthetic-session", session.authToken)
        session.logout()
        assertFalse(session.needsLogoutForRegion(0, "https://first.example.org"))
        session.customRegionUrl = "https://first.example.org/"
        session.selectedRegionId = 0
        try {
            session.authToken = "synthetic-custom"
            assertFalse(session.needsLogoutForRegion(0, "https://first.example.org"))
            assertTrue(session.needsLogoutForRegion(0, "https://second.example.org"))
            assertTrue(session.needsLogoutForRegion(77, null))
        } finally {
            session.logout()
            session.selectedRegionId = 77
        }
    }

    @Test fun scheduleSnapshotAndCoverageAreConsistentAcrossRestart() {
        val today = java.time.LocalDate.parse("2026-12-18")
        val tomorrow = today.plusDays(1).toString()
        val days = mapOf(today.toString() to emptyList(), tomorrow to listOf(LessonScheduleItem(id = "12", date = tomorrow)))
        session.saveSchedule(days, setOf(today.toString()), today)
        val reopened = SessionManager(prefs)
        assertEquals(days, reopened.cachedWeekSchedule)
        assertTrue(reopened.cachedScheduleToday!!.isEmpty())
        assertEquals("12", reopened.cachedScheduleTomorrow!!.single().id)
        assertNotNull(reopened.diaryCoverage("schedule", today.toString()))
        assertNull(reopened.diaryCoverage("schedule", tomorrow))
    }

    @Test fun partialHomeworkAndLocalEditsKeepOriginalDateWithoutClaimingMissingDays() {
        val a = setOf("2026-12-10")
        val b = setOf("2026-12-17")
        val c = setOf("2026-12-24")
        session.saveHomework(listOf(task), HomeworkCoverage(a, a))
        val saved = session.diaryCoverage("homework", a.single())
        session.saveHomework(listOf(task), HomeworkCoverage(a + b + c, b))
        session.saveHomework(listOf(task.copy(localCompletion = true, isDone = true)))
        val restored = SessionManager(prefs)
        assertNotNull(saved)
        assertEquals(saved, restored.diaryCoverage("homework", a.single()))
        assertNotNull(restored.diaryCoverage("homework", b.single()))
        assertNull(restored.diaryCoverage("homework", c.single()))
        assertTrue(restored.cachedHomeworkList!!.single().isDone)
    }

    @Test fun navigationKeyChangesWithParentAndChildButNotWithTokenRefresh() {
        val owner = session.navigationOwner
        assertNotNull(owner)
        assertEquals(owner, SessionManager(prefs).navigationOwner)
        session.authToken = "another-token"
        assertEquals(owner, session.navigationOwner)
        session.setFamilyIdentity(100, 102, 102, "b", 11)
        assertNotEquals(owner, session.navigationOwner)
        session.setFamilyIdentity(200, 101, 101, "a", 11)
        assertNotEquals(owner, session.navigationOwner)
        session.logout()
        assertNull(session.navigationOwner)
    }

    @Test fun widgetSnapshotIsBoundToExactlyOneDiary() {
        fillDiary()
        val original = session.widgetSchedule()
        assertEquals(session.navigationOwner, original.owner)
        assertEquals(setOf("2026-12-18"), original.covered)
        session.setFamilyIdentity(100, 102, 102, "b", 12)
        val empty = session.widgetSchedule()
        assertNotEquals(original.owner, empty.owner)
        assertTrue(empty.days.isEmpty())
        assertTrue(empty.covered.isEmpty())
        session.logout()
        assertEquals(SessionManager.WidgetSchedule(), session.widgetSchedule())
    }

    @Test fun suspendedDiarySurvivesRestartButPreservesNotesAndPendingEdits() {
        fillDiary()
        session.pauseDiary()
        val paused = SessionManager(prefs)
        assertTrue(paused.diaryUnavailable)
        assertTrue(paused.isLoggedIn)
        assertNull(paused.navigationOwner)
        assertNull(paused.vipHistoryScope)
        assertNull(paused.cachedProfile)
        assertTrue(paused.studyNotes.isEmpty())
        assertTrue(paused.widgetSchedule().days.isEmpty())
        paused.saveHomework(listOf(task))
        assertNull(paused.cachedHomeworkList)
        paused.resumeDiary()
        assertFalse(paused.diaryUnavailable)
        assertEquals(listOf(note), paused.studyNotes)
        assertEquals(true, paused.withPersonalProgress(listOf(task)).single().pendingCompletion)
        paused.pauseDiary()
        paused.logout()
        assertFalse(paused.diaryUnavailable)
    }
}
