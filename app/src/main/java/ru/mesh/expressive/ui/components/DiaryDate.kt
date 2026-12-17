package ru.mesh.expressive.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalTime
import java.time.LocalDateTime
import ru.mesh.expressive.util.DiarySchedule
import ru.mesh.expressive.util.countdownAt

/** Refresh on resume and at midnight, including after a device time zone change. */
@Composable
internal fun currentDiaryDate(): LocalDate {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState(LocalDate.now(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = LocalDate.now()
                val untilMidnight = 86_400_000L - LocalTime.now().toNanoOfDay() / 1_000_000L
                delay(untilMidnight.coerceIn(100L, 60_000L))
            }
        }
    }.value
}

/** Only the visible timer ticks by the second. The next calendar day comes from the same snapshot. */
@Composable
internal fun rememberSchoolClock(week: DiarySchedule, active: Boolean): androidx.compose.runtime.State<LocalDateTime> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState(LocalDateTime.now(), lifecycle, active, week) {
        if (!active) return@produceState
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val current = LocalDateTime.now()
                value = current
                val period = if (week.countdownAt(current) != null) 1000L else 10_000L
                val millis = current.toLocalTime().toNanoOfDay() / 1_000_000L
                delay(period - millis % period)
            }
        }
    }
}
