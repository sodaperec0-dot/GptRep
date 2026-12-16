package ru.mesh.expressive.data.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Account replacement must clear the cache *after* the last old writer has finished. */
internal class DiaryOperations {
    private val transition = Mutex()
    private val active = mutableSetOf<Job>()
    private var replacing = false

    suspend fun <T> run(block: suspend () -> T): T = coroutineScope {
        val job = coroutineContext.job
        synchronized(active) {
            if (replacing) throw CancellationException("Diary is changing")
            active.add(job)
        }
        try {
            block()
        } finally {
            synchronized(active) { active.remove(job) }
        }
    }

    suspend fun replace(reset: () -> Unit) = transition.withLock {
        val old = synchronized(active) {
            replacing = true
            active.toList()
        }
        try {
            old.forEach { it.cancel() }
            old.joinAll()
            reset()
        } finally {
            synchronized(active) { replacing = false }
        }
    }
}
