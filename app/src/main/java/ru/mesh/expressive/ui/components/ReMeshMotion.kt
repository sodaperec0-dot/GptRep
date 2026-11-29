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
    val scale by animateFloatAsState(
        if (pressed) pressedScale else 1f,
        animationSpec = reMeshTween(if (pressed) 105 else 195),
        label = "reMeshPress"
    )
    return graphicsLayer { scaleX = scale; scaleY = scale }
}

@Composable
internal fun ReMeshVisibility(visible: Boolean, content: @Composable AnimatedVisibilityScope.() -> Unit) {
    val enabled = reMeshMotionEnabled()
    AnimatedVisibility(
        visible = visible,
        enter = if (enabled) fadeIn(reMeshTween(180)) + expandVertically(reMeshTween(250)) else EnterTransition.None,
        exit = if (enabled) fadeOut(reMeshTween(135)) + shrinkVertically(reMeshTween(200)) else ExitTransition.None,
        content = content
    )
}
