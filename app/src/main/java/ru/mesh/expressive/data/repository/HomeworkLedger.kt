package ru.mesh.expressive.data.repository

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import ru.mesh.expressive.data.model.HomeworkItem
import ru.mesh.expressive.data.model.HomeworkSync
import ru.mesh.expressive.data.model.HomeworkCoverage

internal fun completionAcknowledged(code: Int) = code in 200..299 && code != 202

/** An event or a generated ID can be reused. Never apply a click to a different task. */
internal fun HomeworkItem.sameTask(other: HomeworkItem): Boolean =
    id.isNotBlank() && id == other.id && homeworkEntryStudentId == other.homeworkEntryStudentId &&
        subject == other.subject && description == other.description &&
        rawDueDate == other.rawDueDate && rawTargetDate == other.rawTargetDate

/**
 * Serializes list, attachment and completion changes without holding a lock over a network call.
 * Only a desired value goes to the cache. After restart the user decides whether to retry.
 */
internal class HomeworkLedger(private val persist: (List<HomeworkItem>, HomeworkCoverage?) -> Unit) {
    class Write(val task: HomeworkItem, val desired: Boolean)
    class Read(val generation: Long, val revision: Long, val order: Long)

    private val list = MutableStateFlow<List<HomeworkItem>>(emptyList())
    val items = list.asStateFlow()
    private val statuses = MutableStateFlow<Map<String, HomeworkSync>>(emptyMap())
    val completion = statuses.asStateFlow()
    private val sending = mutableMapOf<String, Write>()
    private val edits = mutableMapOf<String, Long>()
    private var generation = 0L
    private var revision = 0L
    private var request = 0L
    private var applied = 0L
    private val received = MutableStateFlow(HomeworkCoverage())
    val coverage = received.asStateFlow()

    @Synchronized fun invalidateCoverage() {
        received.value = HomeworkCoverage()
    }

    @Synchronized fun reset(tasks: List<HomeworkItem> = emptyList(), coverage: HomeworkCoverage = HomeworkCoverage()) {
        received.value = coverage
        generation++
        sending.clear()
        edits.clear()
        publish(tasks, save = false)
    }

    private fun publish(tasks: List<HomeworkItem>, save: Boolean = true, coverage: HomeworkCoverage? = null) {
        val state = buildMap {
            for (task in tasks) {
                val status = when {
                    task.id in sending -> HomeworkSync.SENDING
                    task.pendingCompletion != null -> HomeworkSync.UNCONFIRMED
                    task.localCompletion -> HomeworkSync.LOCAL
                    task.id in edits -> HomeworkSync.CONFIRMED
                    else -> continue
                }
                put(task.id, status)
            }
        }
        if (save) persist(tasks, coverage)
        list.value = tasks
        statuses.value = state
    }

    private fun current(expected: HomeworkItem): HomeworkItem? =
        list.value.singleOrNull { it.id == expected.id }?.takeIf { it.sameTask(expected) }

    private fun replace(task: HomeworkItem) = publish(list.value.map { if (it.id == task.id) task else it })

    @Synchronized fun updateMaterials(task: HomeworkItem, transform: (HomeworkItem) -> HomeworkItem) {
        val latest = current(task) ?: return
        replace(transform(latest))
    }

    private fun writable(expected: HomeworkItem): HomeworkItem? = current(expected)?.takeIf {
        it.id !in sending && it.isDone == expected.isDone && it.pendingCompletion == expected.pendingCompletion
    }

    @Synchronized fun toggleLocal(expected: HomeworkItem) {
        val task = writable(expected) ?: return
        if (task.pendingCompletion != null) return
        edits[task.id] = ++revision
        replace(task.copy(isDone = !task.isDone, localCompletion = true, completionKnown = false))
    }

    @Synchronized fun begin(expected: HomeworkItem): Write? {
        val task = writable(expected) ?: return null
        val write = Write(task, task.pendingCompletion ?: !task.isDone)
        sending[task.id] = write
        replace(task.copy(pendingCompletion = write.desired))
        return write
    }

    @Synchronized fun finish(write: Write, confirmed: Boolean) {
        val id = write.task.id
        if (sending[id] !== write) return
        sending.remove(id)
        val task = current(write.task) ?: return
        edits[id] = ++revision
        replace(if (confirmed) task.copy(
            isDone = write.desired, localCompletion = false, pendingCompletion = null, completionKnown = true
        ) else task)
    }

    @Synchronized fun startRead() = Read(generation, revision, ++request)

    @Synchronized fun refresh(read: Read, tasks: List<HomeworkItem>, coverage: HomeworkCoverage = HomeworkCoverage()) {
        if (read.generation != generation || read.order <= applied) return
        val old = list.value.groupBy { it.id }
        val counts = tasks.groupingBy { it.id }.eachCount()
        val protected = sending.keys + edits.filterValues { it > read.revision }.keys
        val merged = tasks.map { fresh ->
            val previous = old[fresh.id]?.singleOrNull()
            if (counts[fresh.id] != 1 || previous == null || !fresh.sameTask(previous)) {
                sending.remove(fresh.id)
                edits.remove(fresh.id)
                return@map fresh
            }
            if (fresh.id !in protected) edits.remove(fresh.id)
            when {
                fresh.id in protected || previous.localCompletion || !fresh.completionKnown && previous.completionKnown ->
                    fresh.copy(isDone = previous.isDone, localCompletion = previous.localCompletion,
                        pendingCompletion = previous.pendingCompletion, completionKnown = previous.completionKnown)
                previous.pendingCompletion != null && (!fresh.completionKnown || fresh.isDone != previous.pendingCompletion) ->
                    fresh.copy(pendingCompletion = previous.pendingCompletion)
                else -> fresh
            }
        }
        val retained = list.value.filter { it.id in protected && it.id !in counts }
        edits.keys.retainAll(counts.keys + protected)
        publish(merged + retained, coverage = coverage)
        applied = read.order
        received.value = coverage
    }
}
