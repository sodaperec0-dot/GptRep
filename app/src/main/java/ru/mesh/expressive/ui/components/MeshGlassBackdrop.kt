package ru.mesh.expressive.ui.components

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.animation.core.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import ru.mesh.expressive.shared.AuroraGlass
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/** One phase for the gradient and its reflections. Never start an animation for each card. */
internal val LocalAuroraLight = staticCompositionLocalOf<State<Float>?> { null }

@Composable
internal fun rememberAuroraLight(enabled: Boolean, duration: Int): State<Float>? {
    if (!enabled || !LocalFluidEffectsAllowed.current || !reMeshMotionEnabled()) return null
    return rememberInfiniteTransition(label = "glassBackdrop").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(duration, easing = EaseInOutSine), RepeatMode.Reverse),
        label = "glassLight"
    )
}

@Composable
internal fun Modifier.meshGlassBackdrop(strength: Float, motion: State<Float>? = null, drawBase: Boolean = true): Modifier {
    val colors = MaterialTheme.colorScheme
    return drawWithCache {
        val dark = colors.background.luminance() < .4f
        val purple = if (dark) Color(AuroraGlass.purple) else colors.primaryContainer
        val teal = if (dark) Color(AuroraGlass.teal) else colors.tertiaryContainer
        val radius = (size.maxDimension * 0.68f).coerceAtLeast(1f)
        val tintTop = Brush.radialGradient(
            listOf(purple.copy(alpha = (0.95f * strength).coerceAtMost(1f)), purple.copy(alpha = 0f)),
            center = Offset(size.width * 0.48f, size.height * 0.20f),
            radius = radius
        )
        val tintBottom = Brush.radialGradient(
            listOf(teal.copy(alpha = (0.86f * strength).coerceAtMost(1f)), teal.copy(alpha = 0f)),
            center = Offset(size.width * 0.15f, size.height * 0.67f),
            radius = radius
        )
        onDrawBehind {
            if (drawBase) drawRect(colors.background)
            val shift = motion?.value ?: 0.4f
            val topShift = size.width * shift * 0.45f
            translate(left = topShift) {
                drawRect(tintTop, topLeft = Offset(-topShift, 0f), size = size)
            }
            val bottomShift = size.width * shift * 0.4f
            translate(left = -bottomShift) {
                drawRect(tintBottom, topLeft = Offset(bottomShift, 0f), size = size)
            }
        }
    }
}

@Composable
internal fun glassAnimationAllowed(): Boolean {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    val lowRam = remember(context) { context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true }
    if (lowRam || power == null) return false
    var allowed by remember(lifecycle, power) {
        mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && !power.isPowerSaveMode)
    }
    DisposableEffect(context, lifecycle, power) {
        fun refresh() {
            allowed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && !power.isPowerSaveMode
        }
        val observer = LifecycleEventObserver { _, _ -> refresh() }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = refresh()
        }
        lifecycle.addObserver(observer)
        ContextCompat.registerReceiver(
            context, receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        refresh()
        onDispose {
            lifecycle.removeObserver(observer)
            context.unregisterReceiver(receiver)
        }
    }
    return allowed
}
