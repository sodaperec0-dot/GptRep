package ru.mesh.expressive.data.repository

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class DiaryOperationsTest {
    @Test fun transitionDrainsEvenANonCancellableFinalWrite() = runBlocking {
        val operations = DiaryOperations()
        val blocked = CompletableDeferred<Unit>()
        val finishing = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()
        val old = launch(start = CoroutineStart.UNDISPATCHED) {
            operations.run {
                try {
                    awaitCancellation()
                } finally {
                    withContext(NonCancellable) {
                        finishing.complete(Unit)
                        blocked.await()
                        events += "old"
                    }
                }
            }
        }
        val change = launch(start = CoroutineStart.UNDISPATCHED) {
            operations.replace { events += "clear" }
        }
        withTimeout(2_000) { finishing.await() }
        assertTrue(runCatching { operations.run { events += "unexpected" } }.exceptionOrNull() is CancellationException)
        assertTrue(events.isEmpty())
        blocked.complete(Unit)
        withTimeout(2_000) { change.join() }
        assertTrue(old.isCancelled)
        operations.run { events += "new" }
        assertEquals(listOf("old", "clear", "new"), events)
    }

    @Test fun failureDoesNotKeepDiaryLocked() = runBlocking {
        val operations = DiaryOperations()
        assertTrue(runCatching { operations.run { error("read") } }.isFailure)
        assertTrue(runCatching { operations.replace { error("transition") } }.isFailure)
        assertEquals("next", operations.run { "next" })
    }

    @Test fun explicitFamilySwitchNeverOverlapsReadersOrOtherSwitch() {
        val gate = FamilyReadGate()
        assertTrue(gate.enterRead())
        assertFalse(gate.enterSwitch())
        gate.leaveRead()
        assertTrue(gate.enterSwitch())
        assertFalse(gate.enterRead())
        assertFalse(gate.enterSwitch())
        gate.leaveSwitch()
        assertTrue(gate.enterRead())
        gate.leaveRead()
    }
}
