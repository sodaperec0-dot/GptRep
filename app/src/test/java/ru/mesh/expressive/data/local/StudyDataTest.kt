package ru.mesh.expressive.data.local

import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.data.model.*

class StudyDataTest {
    private val prefs = VolatileSessionPreferences()
    private val session = SessionManager(prefs).apply {
        authToken = "synthetic"
        setFamilyIdentity(10, 11, 11, "a", 1)
    }
    private val scope = session.vipHistoryScope
    private val note = PersonalStudyNote(PersonalNoteTarget("manual:one", "Литература", 42),
        PersonalNoteKind.REMINDER, "Книга", 120L)
    private val other = note.copy(target = note.target.copy(key = "manual:two"), text = "Тетрадь")

    @Test fun deliveryKeepsConcurrentAddAndEditAndNeverRecreatesADeletedNote() {
        val previous = listOf(note, other)
        session.studyNotes = previous
        val changed = note.copy(text = "Сборник")
        val added = other.copy(target = other.target.copy(key = "manual:three"))
        session.studyNotes = listOf(changed, added)
        session.updateReminders(scope, previous.associateWith { it.copy(notified = true) })
        assertEquals(listOf(changed, added), session.studyNotes)
    }

    @Test fun validDeliveryMergesAndTextEditDoesNotRearmIt() {
        session.studyNotes = listOf(note, other)
        assertTrue(session.updateReminders(scope, mapOf(note to note.copy(notified = true))))
        assertTrue(session.editNote(scope, note, note.copy(text = "Новый текст")))
        assertTrue(SessionManager(prefs).studyNotes.first().notified)
        assertFalse(session.studyNotes.last().notified)
        assertFalse(session.editNote(scope, note, null))
        val current = session.studyNotes.first()
        assertTrue(session.editNote(scope, current, current.copy(remindAt = 900)))
        assertFalse(session.studyNotes.first().notified)
    }

    @Test fun delayedStepEditCannotAffectAnotherTaskOrChild() {
        val steps = listOf(HomeworkStep("a", "Подготовить"))
        assertTrue(session.editSteps(scope, "11", emptyList(), steps))
        assertFalse(session.editSteps(scope, "11", emptyList(), emptyList()))
        assertTrue(session.editSteps(scope, "12", emptyList(), steps))
        assertTrue(session.editSteps(scope, "11", steps, emptyList()))
        assertEquals(steps, session.homeworkSteps["12"])
        session.setFamilyIdentity(10, 12, 12, "b", 2)
        assertFalse(session.editSteps(scope, "11", emptyList(), steps))
        assertTrue(session.homeworkSteps.isEmpty())
    }

    @Test fun invalidPersonalDataIsNotOverwrittenWithAnEmptyList() {
        val key = scope!!
        prefs.edit().putString(key, "broken").putString("${key}_steps", "broken").apply()
        assertFalse(session.editNote(key, null, note))
        assertFalse(session.editSteps(key, "11", emptyList(), listOf(HomeworkStep("a", "Тест"))))
        assertEquals("broken", prefs.getString(key, null))
        assertEquals("broken", prefs.getString("${key}_steps", null))
    }

    @Test fun manualDraftRestoresItsLessonAndRejectsBrokenState() {
        val target = note.target.copy(lessonDate = "2026-12-21", lessonId = "event", lessonStart = "09:20")
        assertEquals(target, restoreDraftTarget(target.saveDraftTarget()))
        assertEquals(note.target, restoreDraftTarget(note.target.saveDraftTarget()))
        assertNull(restoreDraftTarget(emptyList()))
        assertNull(restoreDraftTarget(listOf("manual:a", "Урок", "x", "", "", "")))
    }

    @Test fun closingUneditedReminderDoesNotAskToDiscardButChangingItDoes() {
        assertFalse(note.hasUnsavedChanges(true, null, note.kind, note.text, note.remindAt, false))
        assertTrue(note.hasUnsavedChanges(true, null, note.kind, note.text, null, false))
        assertFalse(null.hasUnsavedChanges(true, 120L, note.kind, "", 120L, false))
        assertTrue(null.hasUnsavedChanges(true, 120L, note.kind, "Черновик", 120L, false))
        assertTrue(note.hasUnsavedChanges(true, null, note.kind, note.text, note.remindAt, true))
    }
}
