package ru.mesh.expressive.data.local

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

class NotificationScopeTest {
    private val prefs = VolatileSessionPreferences()
    private val session = SessionManager(prefs).apply {
        authToken = "synthetic"
        setFamilyIdentity(100, 101, 101, "a", 11)
        marksNotifyEnabled = true
    }
    private val owner = session.navigationOwner!!

    @Test fun oldResponseDoesNotAdvanceTheNextChildsBaselineOrPostAnAlert() {
        assertTrue(session.claimMarkEvents(owner, listOf("1")).isEmpty())
        session.setFamilyIdentity(100, 102, 102, "b", 12)
        val late = SessionManager(prefs)
        assertTrue(late.claimMarkEvents(owner, listOf("2")).isEmpty())
        assertFalse(late.marksNotifyBaselineInitialized)
        assertTrue(late.marksNotifySeenIds.isEmpty())
        assertFalse(late.deliverForDiary(owner) { fail("wrong profile") })
        val current = late.navigationOwner!!
        assertTrue(late.claimMarkEvents(current, listOf("2")).isEmpty())
        assertEquals(setOf("3"), late.claimMarkEvents(current, listOf("2", "3", "3")))
    }

    @Test fun simultaneousAlarmAndJobCannotDeliverTheSameEvent() {
        session.claimMarkEvents(owner, listOf("1"))
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        try {
            val responses = List(2) {
                pool.submit<Set<String>> {
                    start.await()
                    SessionManager(prefs).claimMarkEvents(owner, listOf("2", "1"))
                }
            }
            start.countDown()
            assertEquals(listOf("2"), responses.flatMap { it.get() })
        } finally {
            pool.shutdownNow()
        }
    }

    @Test fun disabledOrSuspendedDiaryRejectsLateEvents() {
        session.marksNotifyEnabled = false
        assertTrue(session.claimMarkEvents(owner, listOf("1")).isEmpty())
        session.marksNotifyEnabled = true
        session.pauseDiary()
        assertTrue(session.claimMarkEvents(owner, listOf("2")).isEmpty())
        assertFalse(session.deliverForDiary(owner) { fail("suspended") })
        assertFalse(session.marksNotifyBaselineInitialized)
    }
}
