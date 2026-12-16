package ru.mesh.expressive.data.repository

import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.data.model.HomeworkItem
import ru.mesh.expressive.data.model.HomeworkSync
import ru.mesh.expressive.data.model.HomeworkCoverage

class HomeworkLedgerTest {
    private val item = HomeworkItem(
        id = "11", homeworkEntryStudentId = 11L, subject = "Биология",
        rawTargetDate = "2026-12-17", description = "Прочитать параграф", completionKnown = true
    )
    private var disk = emptyList<HomeworkItem>()
    private val ledger = HomeworkLedger { tasks, _ -> disk = tasks }.apply { reset(listOf(item)) }
    private val current get() = ledger.items.value.single()
    private val state get() = ledger.completion.value[item.id]

    @Test fun failedWriteKeepsOldValueAndRestoresRetryAfterRestart() {
        val write = ledger.begin(item)!!
        assertFalse(current.isDone)
        assertEquals(HomeworkSync.SENDING, state)
        assertNull(ledger.begin(current))
        val fromDisk = Gson().fromJson(Gson().toJson(disk.single()), HomeworkItem::class.java)
        ledger.reset(listOf(fromDisk))
        assertEquals(HomeworkSync.UNCONFIRMED, state)
        ledger.finish(write, confirmed = true)
        assertFalse(current.isDone)
        val retry = ledger.begin(current)!!
        assertTrue(retry.desired)
        ledger.finish(retry, confirmed = true)
        assertTrue(current.isDone)
        assertNull(disk.single().pendingCompletion)
        assertEquals(HomeworkSync.CONFIRMED, state)
    }

    @Test fun retryUndoNeverTurnsIntoMarkDone() {
        ledger.reset(listOf(item.copy(isDone = true)))
        ledger.finish(ledger.begin(current)!!, confirmed = false)
        assertTrue(current.isDone)
        assertEquals(false, current.pendingCompletion)
        assertEquals(HomeworkSync.UNCONFIRMED, state)
        val retry = ledger.begin(current)!!
        assertFalse(retry.desired)
        ledger.finish(retry, confirmed = true)
        assertFalse(current.isDone)
    }

    @Test fun lateReadCannotUndoWriteAndSecondReadCanReconcile() {
        val read = ledger.startRead()
        ledger.finish(ledger.begin(item)!!, confirmed = true)
        ledger.refresh(read, listOf(item))
        assertTrue(current.isDone)
        ledger.refresh(ledger.startRead(), listOf(item))
        assertFalse(current.isDone)
        assertNull(state)
    }

    @Test fun inFlightIsProtectedDuringRefreshAndMaterialsArePreserved() {
        val write = ledger.begin(item)!!
        ledger.refresh(ledger.startRead(), listOf(item.copy(materialsCount = 2)))
        assertNull(ledger.begin(current))
        assertEquals(HomeworkSync.SENDING, state)
        ledger.finish(write, confirmed = true)
        assertEquals(2, current.materialsCount)
        assertTrue(disk.single().isDone)
    }

    @Test fun differentTaskAndDuplicateIdsAreNotWritable() {
        val write = ledger.begin(item)!!
        val different = item.copy(description = "Новое задание")
        ledger.refresh(ledger.startRead(), listOf(different))
        ledger.finish(write, confirmed = true)
        assertEquals(different, current)
        assertNull(ledger.begin(item))
        ledger.reset(listOf(item, different))
        assertNull(ledger.begin(item))
        assertNull(ledger.begin(item.copy(id = "")))
    }

    @Test fun profileResetInvalidatesPreviousReadAndWriteEvenWithSameId() {
        val read = ledger.startRead()
        val write = ledger.begin(item)!!
        ledger.reset(listOf(item))
        ledger.finish(write, confirmed = true)
        ledger.refresh(read, listOf(item.copy(isDone = true)))
        assertEquals(item, current)
        assertNull(state)
    }

    @Test fun missingProviderStatusDoesNotUndoAcknowledgedValue() {
        ledger.finish(ledger.begin(item)!!, confirmed = true)
        ledger.refresh(ledger.startRead(), listOf(item.copy(completionKnown = false)))
        assertTrue(current.isDone)
    }

    @Test fun readBackSettlesUnknownOnlyWhenProviderReportsDesiredStatus() {
        ledger.finish(ledger.begin(item)!!, confirmed = false)
        ledger.refresh(ledger.startRead(), listOf(item))
        assertEquals(HomeworkSync.UNCONFIRMED, state)
        ledger.refresh(ledger.startRead(), listOf(item.copy(isDone = true)))
        assertNull(current.pendingCompletion)
        assertTrue(current.isDone)
    }

    @Test fun localFlagSurvivesRefreshButNeverMovesToDifferentHomework() {
        val local = item.copy(homeworkEntryStudentId = null, id = "event")
        ledger.reset(listOf(local))
        ledger.toggleLocal(local)
        ledger.refresh(ledger.startRead(), listOf(local))
        assertTrue(current.localCompletion && current.isDone)
        ledger.refresh(ledger.startRead(), listOf(local.copy(rawTargetDate = "2026-12-18")))
        assertFalse(current.isDone)
        assertFalse(current.localCompletion)
    }

    @Test fun legacyCacheHasNoPendingWrite() {
        val old = Gson().fromJson("""{"id":"11","isDone":true}""", HomeworkItem::class.java)
        ledger.reset(listOf(old))
        assertTrue(current.isDone)
        assertNull(state)
    }

    @Test fun onlyFinalSuccessAcknowledgesCompletion() {
        assertTrue(completionAcknowledged(200))
        assertTrue(completionAcknowledged(204))
        assertFalse(completionAcknowledged(202))
        assertFalse(completionAcknowledged(403))
        assertFalse(completionAcknowledged(500))
    }

    @Test fun lateResponseCannotReplaceMoreRecentHomework() {
        val older = ledger.startRead()
        val newer = ledger.startRead()
        val changed = item.copy(description = "Уточнённое задание")
        ledger.refresh(newer, listOf(changed))
        ledger.refresh(older, emptyList())
        assertEquals(listOf(changed), disk)
        assertEquals(changed, current)
    }

    @Test fun partialReadCoversOnlyReceivedWeekAndKeepsUnseenTasks() {
        val other = item.copy(id = "12", rawTargetDate = "2026-12-24")
        val dates = setOf(item.rawTargetDate, other.rawTargetDate)
        val partial = HomeworkCoverage(dates, setOf(other.rawTargetDate))
        val old = listOf(item, other)
        assertEquals(listOf(item), mergeHomeworkWindow(old, emptyList(), partial))
        val rescheduled = item.copy(rawTargetDate = other.rawTargetDate)
        assertEquals(listOf(rescheduled), mergeHomeworkWindow(old, listOf(rescheduled), partial))
        assertEquals(old, mergeHomeworkWindow(old, emptyList(), HomeworkCoverage()))
        assertTrue(mergeHomeworkWindow(old, emptyList(), HomeworkCoverage(dates, dates)).isEmpty())
    }

    @Test fun emptyIsAuthoritativeOnlyAfterConfirmedLoadAndOnlyForThisProfile() {
        val dates = setOf(item.rawTargetDate)
        val coverage = HomeworkCoverage(dates, dates)
        assertFalse(ledger.coverage.value.complete)
        ledger.refresh(ledger.startRead(), emptyList(), coverage)
        assertTrue(ledger.coverage.value.complete)
        ledger.invalidateCoverage()
        assertFalse(ledger.coverage.value.complete)
        val pending = ledger.startRead()
        ledger.reset()
        ledger.refresh(pending, listOf(item), coverage)
        assertFalse(ledger.coverage.value.complete)
        assertTrue(ledger.items.value.isEmpty())
    }
}
