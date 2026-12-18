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
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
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

/** Reveal a page or row once when its content changes. Releases its graphicsLayer once settled. */
@Composable
internal fun Modifier.reMeshEntrance(contentKey: Any, delayMillis: Int = 0, offsetDp: Float = 8f): Modifier {
    val options = LocalUiCustomization.current
    val style = options[UiOption.TRANSITION_STYLE]
    if (!reMeshMotionEnabled() || style == 3) return this
    var done by remember(contentKey) { mutableStateOf(false) }
    if (done) return this
    val tuning = options.motionTuning
    val phase = remember(contentKey) { Animatable(0f) }
    LaunchedEffect(phase) {
        if (delayMillis > 0 && style == 0) delay(tuning.duration(delayMillis).toLong())
        val spec: FiniteAnimationSpec<Float> = when {
            style == 2 -> reMeshTween(tuning.duration(130), true)
            style == 0 && tuning.spring > 0 -> {
                val speed = tuning.speed / 100f
                spring(
                    dampingRatio = (.88f - tuning.spring * .0014f).coerceIn(.74f, .92f),
                    stiffness = (460f * speed * speed).coerceIn(200f, 1200f)
                )
            }
            else -> reMeshTween(tuning.duration(210), true)
        }
        phase.animateTo(1f, spec)
        done = true
    }
    return graphicsLayer {
        val p = phase.value
        val depth = (tuning.depth / 25f).coerceIn(0f, 1.35f)
        alpha = p.coerceIn(0f, 1f)
        if (style == 0) {
            val s = 1f - .022f * depth * (1f - p)
            scaleX = s
            scaleY = s
        }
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
    stepMillis: Int = 28,
    maxItems: Int = 5,
    offsetDp: Float = 10f
): Modifier {
    val options = LocalUiCustomization.current
    if (!reMeshMotionEnabled() || options[UiOption.TRANSITION_STYLE] != 0 || index !in 0 until maxItems) return this
    val fluid = LocalFluidEffectsAllowed.current && options[UiOption.FOCUS_MODE] == 0
    if (!fluid) return this
    val tuning = options.motionTuning
    val windowMillis = (maxItems * stepMillis + 220).toLong()
    val animate = remember(cascade, index) { cascade.shouldAnimate(index, maxItems, windowMillis) }
    if (!animate) return this
    var done by remember(cascade, index) { mutableStateOf(false) }
    if (done) return this
    val phase = remember(cascade, index) { Animatable(0f) }
    LaunchedEffect(phase) {
        val stagger = tuning.duration((index * stepMillis).coerceAtMost(150))
        if (stagger > 0) delay(stagger.toLong())
        val speed = tuning.speed / 100f
        val spec: FiniteAnimationSpec<Float> = if (tuning.spring > 0) {
            spring(
                dampingRatio = (.88f - tuning.spring * .0014f).coerceIn(.74f, .92f),
                stiffness = (460f * speed * speed).coerceIn(200f, 1200f)
            )
        } else {
            reMeshTween(tuning.duration(220), true)
        }
        phase.animateTo(1f, spec)
        done = true
    }
    return graphicsLayer {
        val p = phase.value
        val depth = (tuning.depth / 25f).coerceIn(0f, 1.35f)
        alpha = p.coerceIn(0f, 1f)
        val s = 1f - .026f * depth * (1f - p)
        scaleX = s
        scaleY = s
        translationY = offsetDp * depth * density * (1f - p)
    }
}

/**
 * Multi-layer transition respecting UiOption.TRANSITION_STYLE:
 * 0 = Глубина (scale + directional parallax + spring),
 * 1 = Плавный (soft fade + light slide),
 * 2 = Быстрый (short crisp fade),
 * 3 = Без переходов (instant).
 */
internal fun reMeshDepthTransition(
    direction: Int = 1,
    vertical: Boolean = false,
    tuning: MotionTuning = MotionTuning(),
    enabled: Boolean = true,
    fluid: Boolean = true,
    highContrast: Boolean = false,
    transitionStyle: Int = 0
): ContentTransform {
    if (!enabled || transitionStyle == 3) {
        return ContentTransform(EnterTransition.None, ExitTransition.None)
    }
    val safe = tuning.sanitized()
    if (transitionStyle == 2) {
        return ContentTransform(
            targetContentEnter = fadeIn(reMeshTween(safe.duration(130), true)),
            initialContentExit = fadeOut(reMeshTween(safe.duration(90), true)),
            sizeTransform = SizeTransform(clip = false)
        )
    }
    val sign = if (direction >= 0) 1 else -1
    if (transitionStyle == 1) {
        val slideSpec = reMeshTween<IntOffset>(safe.duration(210), true)
        val slideIn = if (vertical) {
            slideInVertically(slideSpec) { full -> (full * .035f * sign).toInt() }
        } else {
            slideInHorizontally(slideSpec) { full -> (full * .045f * sign).toInt() }
        }
        return ContentTransform(
            targetContentEnter = fadeIn(reMeshTween(safe.duration(190), true)) + slideIn,
            initialContentExit = fadeOut(reMeshTween(safe.duration(130), true)),
            sizeTransform = SizeTransform(clip = false)
        )
    }

    val speed = safe.speed / 100f
    val speedSq = speed * speed
    val depth = (safe.depth / 25f).coerceIn(.35f, 1.3f)
    val scaleDelta = (if (fluid && !highContrast) .032f else .018f) * depth
    val initialScale = (1f - scaleDelta).coerceIn(.955f, .99f)
    val exitScale = (1f - scaleDelta * .8f).coerceIn(.955f, .99f)

    val motionFloat: FiniteAnimationSpec<Float> = if (safe.spring > 0 && fluid) {
        spring(
            dampingRatio = (.88f - safe.spring * .0014f).coerceIn(.76f, .92f),
            stiffness = (450f * speedSq).coerceIn(190f, 1200f)
        )
    } else {
        reMeshTween(safe.duration(240), true)
    }
    val motionOffset: FiniteAnimationSpec<IntOffset> = if (safe.spring > 0 && fluid) {
        spring(
            dampingRatio = (.88f - safe.spring * .0014f).coerceIn(.76f, .92f),
            stiffness = (430f * speedSq).coerceIn(180f, 1150f)
        )
    } else {
        reMeshTween(safe.duration(240), true)
    }
    val fadeInSpec = reMeshTween<Float>(safe.duration(190), true)
    val fadeOutSpec = reMeshTween<Float>(safe.duration(140), true)

    val slideIn = if (vertical) {
        slideInVertically(motionOffset) { full -> (full * .05f * depth * sign).toInt() }
    } else {
        slideInHorizontally(motionOffset) { full -> (full * .07f * depth * sign).toInt() }
    }
    val slideOut = if (vertical) {
        slideOutVertically(reMeshTween(safe.duration(170), true)) { full -> (-full * .025f * depth * sign).toInt() }
    } else {
        slideOutHorizontally(reMeshTween(safe.duration(170), true)) { full -> (-full * .035f * depth * sign).toInt() }
    }

    return ContentTransform(
        targetContentEnter = fadeIn(fadeInSpec) + scaleIn(motionFloat, initialScale = initialScale) + slideIn,
        initialContentExit = fadeOut(fadeOutSpec) + scaleOut(reMeshTween(safe.duration(170), true), targetScale = exitScale) + slideOut,
        sizeTransform = SizeTransform(clip = false)
    )
}

/** Spring float-in entrance for dialogs and floating sheets. Releases graphicsLayer after settling. */
@Composable
internal fun Modifier.reMeshDialogEntrance(
    key: Any = Unit,
    offsetDp: Float = 18f
): Modifier {
    val options = LocalUiCustomization.current
    val style = options[UiOption.TRANSITION_STYLE]
    if (!reMeshMotionEnabled() || style == 3) return this
    var done by remember(key) { mutableStateOf(false) }
    if (done) return this
    val tuning = options.motionTuning
    val fluid = LocalFluidEffectsAllowed.current && options[UiOption.HIGH_CONTRAST] == 0
    val phase = remember(key) { Animatable(0f) }
    LaunchedEffect(phase) {
        val speed = tuning.speed / 100f
        val spec: FiniteAnimationSpec<Float> = when {
            style == 2 -> reMeshTween(tuning.duration(130), true)
            style == 0 && tuning.spring > 0 && fluid -> spring(
                dampingRatio = (.82f - tuning.spring * .0020f).coerceIn(.66f, .88f),
                stiffness = (460f * speed * speed).coerceIn(190f, 1250f)
            )
            else -> reMeshTween(tuning.duration(220), true)
        }
        phase.animateTo(1f, spec)
        done = true
    }
    return graphicsLayer {
        val p = phase.value
        val depth = (tuning.depth / 25f).coerceIn(.4f, 1.3f)
        alpha = p.coerceIn(0f, 1f)
        if (style == 0) {
            val s = 1f - .055f * depth * (1f - p)
            scaleX = s
            scaleY = s
        }
        translationY = offsetDp * depth * density * (1f - p)
    }
}

/** Smooth spring/eased fill for progress bars, arcs, and indicators. */
@Composable
internal fun animateReMeshProgress(
    targetValue: Float,
    label: String = "reMeshProgress"
): State<Float> {
    val options = LocalUiCustomization.current
    val style = options[UiOption.TRANSITION_STYLE]
    val enabled = reMeshMotionEnabled() && style != 3
    val tuning = options.motionTuning
    val clamped = if (targetValue.isFinite()) targetValue.coerceIn(0f, 1f) else 0f
    val fluid = LocalFluidEffectsAllowed.current && options[UiOption.FOCUS_MODE] == 0
    val spec: FiniteAnimationSpec<Float> = when {
        !enabled -> snap()
        style == 2 -> reMeshTween(tuning.duration(150), true)
        style == 0 && tuning.spring > 0 && fluid -> {
            val speed = tuning.speed / 100f
            spring(
                dampingRatio = .92f,
                stiffness = (260f * speed * speed).coerceIn(100f, 700f)
            )
        }
        else -> reMeshTween(tuning.duration(280), true)
    }
    return animateFloatAsState(targetValue = clamped, animationSpec = spec, label = label)
}

/**
 * Lightweight digital odometer with tabular numerals (tnum).
 * Static digits render as a single plain Text (zero AnimatedContent / SubcomposeLayout overhead).
 * Only a digit that actually changed runs a brief GPU translationY/alpha roll.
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
    val options = LocalUiCustomization.current
    val motion = reMeshMotionEnabled() && options[UiOption.TRANSITION_STYLE] != 3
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
    val tuning = options.motionTuning
    val duration = tuning.duration(if (options[UiOption.TRANSITION_STYLE] == 2) 120 else 200)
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
                    OdometerDigit(
                        digit = ch,
                        style = tabularStyle,
                        color = resolvedColor,
                        durationMillis = duration,
                        descending = descending
                    )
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

@Composable
private fun OdometerDigit(
    digit: Char,
    style: TextStyle,
    color: Color,
    durationMillis: Int,
    descending: Boolean
) {
    var settled by remember { mutableStateOf(digit) }
    var previous by remember { mutableStateOf(digit) }
    var dir by remember { mutableIntStateOf(1) }
    val progress = remember { Animatable(1f) }

    LaunchedEffect(digit) {
        if (digit != settled) {
            previous = settled
            dir = odometerDirection(settled, digit, descendingHint = descending)
            settled = digit
            progress.snapTo(0f)
            progress.animateTo(1f, reMeshTween(durationMillis, true))
            previous = digit
        }
    }

    if (previous == settled || progress.value >= .995f) {
        Text(
            text = settled.toString(),
            style = style,
            color = color,
            maxLines = 1,
            softWrap = false
        )
    } else {
        Box(Modifier.clipToBounds(), contentAlignment = Alignment.Center) {
            Text(
                text = previous.toString(),
                modifier = Modifier.graphicsLayer {
                    val p = progress.value
                    translationY = (if (dir >= 0) -size.height else size.height) * p
                    alpha = (1f - p).coerceIn(0f, 1f)
                },
                style = style,
                color = color,
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = settled.toString(),
                modifier = Modifier.graphicsLayer {
                    val p = progress.value
                    translationY = (if (dir >= 0) size.height else -size.height) * (1f - p)
                    alpha = p.coerceIn(0f, 1f)
                },
                style = style,
                color = color,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
