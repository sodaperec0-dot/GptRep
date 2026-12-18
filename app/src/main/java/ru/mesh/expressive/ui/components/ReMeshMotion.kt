package ru.mesh.expressive.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ru.mesh.expressive.shared.MotionTuning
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
    val phase = remember(contentKey) { Animatable(0f) }
    LaunchedEffect(phase) {
        if (delayMillis > 0) delay(tuning.duration(delayMillis).toLong())
        val spec: FiniteAnimationSpec<Float> = if (tuning.spring > 0) {
            val speed = tuning.speed / 100f
            spring(
                dampingRatio = (.86f - tuning.spring * .0014f).coerceIn(.72f, .90f),
                stiffness = (420f * speed * speed).coerceIn(180f, 1100f)
            )
        } else {
            tween(durationMillis = tuning.duration(260), easing = reMeshEasing)
        }
        phase.animateTo(1f, spec)
    }
    return graphicsLayer {
        val p = phase.value.coerceIn(0f, 1.04f)
        val depth = (tuning.depth / 25f).coerceIn(0f, 1.5f)
        alpha = p.coerceIn(0f, 1f)
        val s = 1f - .025f * depth * (1f - p)
        scaleX = s
        scaleY = s
        translationY = offsetDp * depth * density * (1f - p)
    }
}

/**
 * Tracks a single day/filter/mode switch so only the initial visible items play a 25-35 ms stagger.
 * Regular list scrolling never replays entrance animations.
 */
@Stable
internal class ReMeshCascadeState(
    val key: Any,
    private val startedNanos: Long = System.nanoTime()
) {
    private val animated = HashSet<Int>()

    fun shouldAnimate(index: Int, maxItems: Int, windowMillis: Long): Boolean {
        if (index !in 0 until maxItems) return false
        val elapsedMs = (System.nanoTime() - startedNanos) / 1_000_000L
        if (elapsedMs > windowMillis) return false
        return animated.add(index)
    }
}

@Composable
internal fun rememberReMeshCascade(key: Any): ReMeshCascadeState =
    remember(key) { ReMeshCascadeState(key) }

/** Staggered depth entrance (25-35 ms step) for list rows after switching day, mode, or filter. */
@Composable
internal fun Modifier.reMeshCascadeItem(
    cascade: ReMeshCascadeState,
    index: Int,
    stepMillis: Int = 30,
    maxItems: Int = 6,
    offsetDp: Float = 12f
): Modifier {
    if (!reMeshMotionEnabled() || index !in 0 until maxItems) return this
    val options = LocalUiCustomization.current
    val fluid = LocalFluidEffectsAllowed.current && options[UiOption.FOCUS_MODE] == 0
    val tuning = options.motionTuning
    val windowMillis = (maxItems * stepMillis + 260).toLong()
    val animate = remember(cascade, index) { cascade.shouldAnimate(index, maxItems, windowMillis) }
    if (!animate) return this
    val phase = remember(cascade, index) { Animatable(0f) }
    LaunchedEffect(phase) {
        val stagger = tuning.duration((index * stepMillis).coerceAtMost(210))
        if (stagger > 0) delay(stagger.toLong())
        val speed = tuning.speed / 100f
        val spec: FiniteAnimationSpec<Float> = if (tuning.spring > 0 && fluid) {
            spring(
                dampingRatio = (.86f - tuning.spring * .0016f).coerceIn(.70f, .90f),
                stiffness = (390f * speed * speed).coerceIn(160f, 1050f)
            )
        } else {
            reMeshTween(tuning.duration(260), true)
        }
        phase.animateTo(1f, spec)
    }
    return graphicsLayer {
        val p = phase.value
        val depth = (tuning.depth / 25f).coerceIn(0f, 1.5f)
        alpha = p.coerceIn(0f, 1f)
        val s = 1f - (if (fluid) .032f else .018f) * depth * (1f - p)
        scaleX = s
        scaleY = s
        translationY = offsetDp * depth * density * (1f - p)
    }
}

/** Multi-layer depth transition (scale 0.96 <-> 1.0, directional parallax, fade, spring deceleration). */
internal fun reMeshDepthTransition(
    direction: Int = 1,
    vertical: Boolean = false,
    tuning: MotionTuning = MotionTuning(),
    enabled: Boolean = true,
    fluid: Boolean = true,
    highContrast: Boolean = false
): ContentTransform {
    if (!enabled) return EnterTransition.None togetherWith ExitTransition.None
    val safe = tuning.sanitized()
    val speed = safe.speed / 100f
    val speedSq = speed * speed
    val depth = (safe.depth / 25f).coerceIn(.35f, 1.4f)
    val sign = if (direction >= 0) 1 else -1
    val scaleDelta = (if (fluid && !highContrast) .04f else .02f) * depth
    val initialScale = (1f - scaleDelta).coerceIn(.94f, .99f)
    val exitScale = (1f - scaleDelta * .85f).coerceIn(.94f, .99f)

    val motionFloat: FiniteAnimationSpec<Float> = if (safe.spring > 0 && fluid) {
        spring(
            dampingRatio = (.88f - safe.spring * .0015f).coerceIn(.74f, .92f),
            stiffness = (380f * speedSq).coerceIn(160f, 1050f)
        )
    } else {
        reMeshTween(safe.duration(280), true)
    }
    val motionOffset: FiniteAnimationSpec<IntOffset> = if (safe.spring > 0 && fluid) {
        spring(
            dampingRatio = (.88f - safe.spring * .0015f).coerceIn(.74f, .92f),
            stiffness = (360f * speedSq).coerceIn(150f, 980f)
        )
    } else {
        reMeshTween(safe.duration(290), true)
    }
    val fadeInSpec = reMeshTween<Float>(safe.duration(220), true)
    val fadeOutSpec = reMeshTween<Float>(safe.duration(165), true)

    val slideIn = if (vertical) {
        slideInVertically(motionOffset) { full -> (full * .06f * depth * sign).toInt() }
    } else {
        slideInHorizontally(motionOffset) { full -> (full * .09f * depth * sign).toInt() }
    }
    val slideOut = if (vertical) {
        slideOutVertically(reMeshTween(safe.duration(200), true)) { full -> (-full * .035f * depth * sign).toInt() }
    } else {
        slideOutHorizontally(reMeshTween(safe.duration(210), true)) { full -> (-full * .05f * depth * sign).toInt() }
    }

    return ContentTransform(
        targetContentEnter = fadeIn(fadeInSpec) + scaleIn(motionFloat, initialScale = initialScale) + slideIn,
        initialContentExit = fadeOut(fadeOutSpec) + scaleOut(reMeshTween(safe.duration(200), true), targetScale = exitScale) + slideOut,
        sizeTransform = SizeTransform(clip = false)
    )
}

/** Spring float-in entrance for dialogs and floating sheets (scale + subtle vertical lift + fade). */
@Composable
internal fun Modifier.reMeshDialogEntrance(
    key: Any = Unit,
    offsetDp: Float = 20f
): Modifier {
    if (!reMeshMotionEnabled()) return this
    val options = LocalUiCustomization.current
    val tuning = options.motionTuning
    val fluid = LocalFluidEffectsAllowed.current && options[UiOption.HIGH_CONTRAST] == 0
    val phase = remember(key) { Animatable(0f) }
    LaunchedEffect(phase) {
        val speed = tuning.speed / 100f
        val spec: FiniteAnimationSpec<Float> = if (tuning.spring > 0 && fluid) {
            spring(
                dampingRatio = (.80f - tuning.spring * .0022f).coerceIn(.62f, .86f),
                stiffness = (420f * speed * speed).coerceIn(170f, 1150f)
            )
        } else {
            reMeshTween(tuning.duration(260), true)
        }
        phase.animateTo(1f, spec)
    }
    return graphicsLayer {
        val p = phase.value
        val depth = (tuning.depth / 25f).coerceIn(.4f, 1.4f)
        alpha = p.coerceIn(0f, 1f)
        val s = 1f - .065f * depth * (1f - p)
        scaleX = s
        scaleY = s
        translationY = offsetDp * depth * density * (1f - p)
    }
}

/** Smooth spring/eased fill for progress bars, arcs, and indicators. */
@Composable
internal fun animateReMeshProgress(
    targetValue: Float,
    label: String = "reMeshProgress"
): State<Float> {
    val enabled = reMeshMotionEnabled()
    val options = LocalUiCustomization.current
    val tuning = options.motionTuning
    val clamped = if (targetValue.isFinite()) targetValue.coerceIn(0f, 1f) else 0f
    val fluid = LocalFluidEffectsAllowed.current && options[UiOption.FOCUS_MODE] == 0
    val spec: FiniteAnimationSpec<Float> = when {
        !enabled -> snap()
        tuning.spring > 0 && fluid -> {
            val speed = tuning.speed / 100f
            spring(
                dampingRatio = .92f,
                stiffness = (240f * speed * speed).coerceIn(95f, 680f)
            )
        }
        else -> reMeshTween(tuning.duration(340), true)
    }
    return animateFloatAsState(targetValue = clamped, animationSpec = spec, label = label)
}

/**
 * Digital odometer with tabular numerals (tnum). Only changing digits roll vertically; punctuation and units stay still.
 * Automatically falls back to plain Text when motion is disabled or the value contains no digits.
 */
@Composable
internal fun ReMeshOdometerText(
    value: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    descending: Boolean = false
) {
    val resolvedColor = when {
        color != Color.Unspecified -> color
        style.color != Color.Unspecified -> style.color
        else -> LocalContentColor.current
    }
    val tabularStyle = style.copy(
        fontFeatureSettings = "tnum",
        fontWeight = fontWeight ?: style.fontWeight
    )
    val motion = reMeshMotionEnabled()
    if (!motion || value.none(Char::isDigit)) {
        Text(
            text = value,
            modifier = modifier,
            style = tabularStyle,
            color = resolvedColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        return
    }
    val tuning = LocalUiCustomization.current.motionTuning
    val speed = tuning.speed / 100f
    val fluid = LocalFluidEffectsAllowed.current && LocalUiCustomization.current[UiOption.FOCUS_MODE] == 0
    Row(
        modifier = modifier.clearAndSetSemantics { contentDescription = value },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start
    ) {
        val len = value.length
        for (i in 0 until len) {
            val ch = value[i]
            val slotKey = len - 1 - i
            key(slotKey) {
                if (ch.isDigit()) {
                    AnimatedContent(
                        targetState = ch,
                        transitionSpec = {
                            val dir = odometerDirection(initialState, targetState, descendingHint = descending)
                            val slideSpec: FiniteAnimationSpec<IntOffset> = if (tuning.spring > 0 && fluid) {
                                spring(
                                    dampingRatio = (.82f - tuning.spring * .0016f).coerceIn(.68f, .88f),
                                    stiffness = (520f * speed * speed).coerceIn(220f, 1300f)
                                )
                            } else {
                                reMeshTween(tuning.duration(210), true)
                            }
                            val fadeSpec = reMeshTween<Float>(tuning.duration(170), true)
                            val enter = slideInVertically(slideSpec) { h -> if (dir >= 0) h else -h } + fadeIn(fadeSpec)
                            val exit = slideOutVertically(reMeshTween(tuning.duration(170), true)) { h -> if (dir >= 0) -h else h } + fadeOut(fadeSpec)
                            enter.togetherWith(exit).using(SizeTransform(clip = true))
                        },
                        label = "odometerDigit"
                    ) { digit ->
                        Text(
                            text = digit.toString(),
                            style = tabularStyle,
                            color = resolvedColor,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                } else {
                    Text(
                        text = ch.toString(),
                        style = tabularStyle,
                        color = resolvedColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}
