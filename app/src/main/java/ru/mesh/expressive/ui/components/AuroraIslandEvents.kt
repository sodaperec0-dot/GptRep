package ru.mesh.expressive.ui.components

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import ru.mesh.expressive.data.local.SessionManager

/** Transient presentation event. Never persist marks or expose another account's data. */
internal data class IslandMark(val account: String, val title: String, val elapsed: Long)
internal object AuroraIslandEvents {
    private val _mark = MutableStateFlow<IslandMark?>(null)
    val mark = _mark.asStateFlow()
    fun account(session: SessionManager): String = account(session.profileId, session.studentId,session.getActiveRegion().rgn)
    fun account(profileId: String, studentId: Long, region: Int): String = if (profileId.isBlank() || studentId <= 0L) "" else "$region:$profileId:$studentId"
    fun publish(account: String, title: String) {
        if (account.isNotBlank() && title.isNotBlank()) _mark.value = IslandMark(account,title.take(180),SystemClock.elapsedRealtime())
    }
    fun clear(event: IslandMark) { _mark.compareAndSet(event,null) }
}
