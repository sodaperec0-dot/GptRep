package ru.mesh.expressive.ui.components

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay

internal val LocalModRenderPolicy = staticCompositionLocalOf<ModRenderPolicy?> { null }
internal val LocalModPageActive = compositionLocalOf { true }

/** One per activity. Observe motion without consuming the user's scroll or fling. */
@Stable
internal class ModRenderPolicy : NestedScrollConnection {
    private val handler = Handler(Looper.getMainLooper())
    private val touches = mutableSetOf<ModWebViewHolder>()
    private val games = mutableSetOf<ModWebViewHolder>()
    private var engaged by mutableStateOf(false)
    private var scrolling by mutableStateOf(false)
    private var dialogs by mutableIntStateOf(0)
    private var idleAt = 0L
    var covered by mutableStateOf(false)
    var resumed by mutableStateOf(false)
    var focused by mutableStateOf(false)
    var expandedCard by mutableStateOf<Any?>(null)
    val fullscreen get() = dialogs > 0 || expandedCard != null
    val busy get() = !focused || !resumed || covered || fullscreen || scrolling || engaged

    fun enterFullscreen() { dialogs++ }
    fun exitFullscreen() { dialogs-- }

    fun touch(holder: ModWebViewHolder, down: Boolean) {
        if (down) touches.add(holder) else touches.remove(holder)
        engaged = touches.isNotEmpty() || games.isNotEmpty()
    }

    fun setPlaying(holder: ModWebViewHolder, playing: Boolean) {
        if (playing) games.add(holder) else games.remove(holder)
        engaged = touches.isNotEmpty() || games.isNotEmpty()
    }

    fun release(holder: ModWebViewHolder) {
        games.remove(holder)
        touch(holder, false)
    }

    private val checkIdle = object : Runnable {
        override fun run() {
            if (SystemClock.uptimeMillis() < idleAt) handler.postAtTime(this, idleAt)
            else scrolling = false
        }
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (available != Offset.Zero) {
            idleAt = SystemClock.uptimeMillis() + 160
            if (!scrolling) {
                scrolling = true
                handler.postAtTime(checkIdle, idleAt)
            }
        }
        return Offset.Zero
    }

    fun dispose() {
        handler.removeCallbacks(checkIdle)
        scrolling = false
    }
}

@Composable
internal fun rememberModRenderPolicy(): ModRenderPolicy {
    val policy = remember { ModRenderPolicy() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val focused = LocalWindowInfo.current.isWindowFocused
    SideEffect { policy.focused = focused }
    DisposableEffect(lifecycle, policy) {
        val observer = LifecycleEventObserver { _, _ ->
            policy.resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            policy.dispose()
        }
    }
    return policy
}

/** Read the phase in draw, never during composition. Pauses preserve the last frame. */
@Composable
internal fun rememberDecorPhase(periodMs: Int, enabled: Boolean = true): State<Float> {
    val active = enabled && LocalModRenderPolicy.current?.busy != true
    val phase = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(active, periodMs) {
        if (!active) return@LaunchedEffect
        var last = SystemClock.uptimeMillis()
        while (true) {
            delay(50L)
            val now = SystemClock.uptimeMillis()
            phase.floatValue = (phase.floatValue + (now - last).toFloat() / periodMs) % 1f
            last = now
        }
    }
    return phase
}
