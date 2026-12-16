package ru.mesh.expressive.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalTime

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
