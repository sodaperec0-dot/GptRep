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
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.ui.theme.LocalUiCustomization
import ru.mesh.expressive.ui.theme.UiOption
import ru.mesh.expressive.ui.theme.allowsGlassEffects

private val reMeshEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

@Composable
internal fun reMeshMotionEnabled(): Boolean =
    LocalSpringPhysicsEnabled.current && ValueAnimator.areAnimatorsEnabled()

internal fun <T> reMeshTween(duration: Int, enabled: Boolean = true): FiniteAnimationSpec<T> =
    if (enabled) tween(duration, easing = reMeshEasing) else snap()

internal fun <T> reMeshSpring(
    tuning: ru.mesh.expressive.shared.MotionTuning,
    enabled: Boolean = true,
    pressing: Boolean = false,
    fallbackDuration: Int = 210
): FiniteAnimationSpec<T> {
    if (!enabled) return snap()
    if (tuning.spring <= 0) return reMeshTween(tuning.duration(fallbackDuration), true)
    val physics = pressPhysics(tuning, pressing)
    return spring(dampingRatio = physics.dampingRatio, stiffness = physics.stiffness)
}

@Composable
internal fun Modifier.reMeshPress(
    source: InteractionSource,
    pressedScale: Float,
    glowShape: Shape? = null,
    glowColor: Color = Color.Unspecified
): Modifier {
    if (!reMeshMotionEnabled()) return this
    val options = LocalUiCustomization.current
    val pressed by source.collectIsPressedAsState()
    val tuning = options.motionTuning
    val scale by animateFloatAsState(
        if (pressed) tuning.pressedScale(pressedScale) else 1f,
        animationSpec = if (tuning.spring > 0) {
            val physics = pressPhysics(tuning, pressed)
            spring(dampingRatio = physics.dampingRatio, stiffness = physics.stiffness)
        } else {
            reMeshTween(tuning.duration(if (pressed) 95 else 195))
        },
        label = "reMeshPress"
    )
    val dip by animateFloatAsState(
        if (pressed) pressPhysics(tuning, true).pressDipFraction else 0f,
        animationSpec = if (tuning.spring > 0) {
            val physics = pressPhysics(tuning, pressed)
            spring(dampingRatio = physics.dampingRatio, stiffness = physics.stiffness)
        } else {
            reMeshTween(tuning.duration(if (pressed) 90 else 185))
        },
        label = "reMeshPressDip"
    )
    val transformed = graphicsLayer {
        scaleX = scale
        scaleY = scale
        translationY = dip * density
    }
    if (glowShape == null || !LocalFluidEffectsAllowed.current || !options.allowsGlassEffects || tuning.depth <= 0) {
        return transformed
    }
    val glowPower by animateFloatAsState(
        if (pressed) (tuning.depth / 25f).coerceIn(0f, 1.2f) else 0f,
        animationSpec = if (tuning.spring > 0) {
            val physics = pressPhysics(tuning, pressed)
            spring(dampingRatio = physics.dampingRatio.coerceAtLeast(.72f), stiffness = physics.stiffness)
        } else {
            reMeshTween(tuning.duration(if (pressed) 85 else 240))
        },
        label = "reMeshPressGlow"
    )
    val accent = if (glowColor != Color.Unspecified) glowColor else MaterialTheme.colorScheme.primary
    val showEdge = options[UiOption.OUTLINE] == 0
    return transformed.drawWithCache {
        if (size.minDimension <= 0f) return@drawWithCache onDrawWithContent { drawContent() }
        val outline = glowShape.createOutline(size, layoutDirection, this)
        val mask = Path().apply { addOutline(outline) }
        val sheen = lerp(accent, Color.White, .62f)
        val wash = Brush.verticalGradient(
            0f to sheen.copy(alpha = .14f),
            .55f to accent.copy(alpha = .05f),
            1f to Color.Transparent
        )
        val rim = Brush.linearGradient(
            0f to Color.White.copy(alpha = .58f),
            .5f to sheen.copy(alpha = .24f),
            1f to accent.copy(alpha = .40f)
        )
        val stroke = Stroke(1.6.dp.toPx())
        onDrawWithContent {
            drawContent()
            val alpha = glowPower.coerceIn(0f, 1f)
            if (alpha > .001f) clipPath(mask) {
                drawRect(wash, alpha = alpha)
                if (showEdge) drawOutline(outline, rim, alpha = alpha * .85f, style = stroke)
            }
        }
    }
}

@Composable
internal fun ReMeshVisibility(visible: Boolean, motionAllowed: Boolean = true, content: @Composable AnimatedVisibilityScope.() -> Unit) {
    val enabled = reMeshMotionEnabled() && motionAllowed
    val speed = LocalUiCustomization.current.motionSpeed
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
    val tuning = LocalUiCustomization.current.motionTuning
    val phase = androidx.compose.runtime.remember(contentKey) { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(phase) {
        phase.animateTo(1f, tween(durationMillis = tuning.duration(240), delayMillis = tuning.duration(delayMillis), easing = reMeshEasing))
    }
    return graphicsLayer {
        alpha = phase.value
        translationY = offsetDp * (tuning.depth / 25f).coerceIn(0f,2f) * density * (1f - phase.value)
    }
}
