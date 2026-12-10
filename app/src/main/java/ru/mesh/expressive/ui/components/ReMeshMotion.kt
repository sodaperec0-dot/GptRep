package ru.mesh.expressive.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

private val reMeshEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

@Composable
internal fun reMeshMotionEnabled(): Boolean =
    LocalSpringPhysicsEnabled.current && ValueAnimator.areAnimatorsEnabled()

internal fun <T> reMeshTween(duration: Int, enabled: Boolean = true): FiniteAnimationSpec<T> =
    if (enabled) tween(duration, easing = reMeshEasing) else snap()

@Composable
internal fun Modifier.reMeshPress(source: InteractionSource, pressedScale: Float): Modifier {
    if (!reMeshMotionEnabled()) return this
    val pressed by source.collectIsPressedAsState()
    val tuning = ru.mesh.expressive.ui.theme.LocalUiCustomization.current.motionTuning
    val scale by animateFloatAsState(
        if (pressed) tuning.pressedScale(pressedScale) else 1f,
        animationSpec = if (!pressed && tuning.spring > 0) spring(dampingRatio = 1f - tuning.spring * .0035f,
            stiffness = 620f * (tuning.speed / 100f) * (tuning.speed / 100f)) else reMeshTween(tuning.duration(if (pressed) 105 else 195)),
        label = "reMeshPress"
    )
    return graphicsLayer { scaleX = scale; scaleY = scale }
}

@Composable
internal fun ReMeshVisibility(visible: Boolean, motionAllowed: Boolean = true, content: @Composable AnimatedVisibilityScope.() -> Unit) {
    val enabled = reMeshMotionEnabled() && motionAllowed
    val speed = ru.mesh.expressive.ui.theme.LocalUiCustomization.current.motionSpeed
    fun duration(base: Int) = ru.mesh.expressive.shared.AuroraFluid.duration(base,speed)
    AnimatedVisibility(
        visible = visible,
        enter = if (enabled) fadeIn(reMeshTween(duration(180))) + expandVertically(reMeshTween(duration(250))) else EnterTransition.None,
        exit = if (enabled) fadeOut(reMeshTween(duration(135))) + shrinkVertically(reMeshTween(duration(200))) else ExitTransition.None,
        content = content
    )
}

/** Reveal a page or row once when its content changes. */
@Composable
internal fun Modifier.reMeshEntrance(contentKey: Any, delayMillis: Int = 0, offsetDp: Float = 8f): Modifier {
    if (!reMeshMotionEnabled()) return this
    val tuning = ru.mesh.expressive.ui.theme.LocalUiCustomization.current.motionTuning
    val phase = androidx.compose.runtime.remember(contentKey) { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(phase) {
        phase.animateTo(1f, tween(durationMillis = tuning.duration(240), delayMillis = tuning.duration(delayMillis), easing = reMeshEasing))
    }
    return graphicsLayer {
        alpha = phase.value
        translationY = offsetDp * (tuning.depth / 25f).coerceIn(0f,2f) * density * (1f - phase.value)
    }
}
