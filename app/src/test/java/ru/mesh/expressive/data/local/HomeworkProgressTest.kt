package ru.mesh.expressive.data.local

import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.data.model.HomeworkItem

class HomeworkProgressTest {
    private val work = HomeworkItem(
        id = "7", subject = "История", description = "№ 17", rawTargetDate = "2026-12-20",
        homeworkEntryStudentId = 7L, completionKnown = true
    )

    @Test fun returningToChildRestoresOnlyTheirExplicitRetry() {
        val saved = updateHomeworkProgress(emptyMap(), listOf(work.copy(pendingCompletion = true)))
        val json = Gson().toJson(saved.getValue(work.id))
        assertFalse(json.contains(work.subject))
        assertFalse(json.contains(work.description))
        val restored = mapOf(work.id to Gson().fromJson(json, HomeworkProgress::class.java))
        assertEquals(true, restoreHomeworkProgress(restored, listOf(work)).single().pendingCompletion)
        assertNull(restoreHomeworkProgress(emptyMap(), listOf(work)).single().pendingCompletion)
        assertNull(restoreHomeworkProgress(restored, listOf(work.copy(description = "Другое"))).single().pendingCompletion)
    }

    @Test fun staleUndoDoesNotReplaceAConfirmedRead() {
        val saved = updateHomeworkProgress(emptyMap(), listOf(work.copy(isDone = true, pendingCompletion = false)))
        val server = restoreHomeworkProgress(saved, listOf(work)).single()
        assertFalse(server.isDone)
        assertNull(server.pendingCompletion)
        assertTrue(updateHomeworkProgress(saved, listOf(server)).isEmpty())
        val unknown = restoreHomeworkProgress(saved, listOf(work.copy(completionKnown = false))).single()
        assertTrue(unknown.isDone)
        assertEquals(false, unknown.pendingCompletion)
    }

    @Test fun localProgressSurvivesMissingAndPartialListsButNeverAmbiguousMatches() {
        val event = work.copy(id = "event", homeworkEntryStudentId = null, completionKnown = false)
        val saved = updateHomeworkProgress(emptyMap(), listOf(event.copy(isDone = true, localCompletion = true)))
        val partial = updateHomeworkProgress(saved, listOf(work))
        val restored = restoreHomeworkProgress(partial, listOf(event)).single()
        assertTrue(restored.isDone && restored.localCompletion)
        assertEquals(listOf(event, event), restoreHomeworkProgress(saved, listOf(event, event)))
        assertEquals(listOf(work), restoreHomeworkProgress(saved, listOf(work)))
    }
}
