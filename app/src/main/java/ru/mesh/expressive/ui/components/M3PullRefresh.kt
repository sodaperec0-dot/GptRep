package ru.mesh.expressive.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshContainer
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.ui.theme.LocalUiCustomization
import ru.mesh.expressive.ui.theme.UiOption
import kotlin.math.pow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpressivePullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val state = rememberPullToRefreshState()
    val haptic = LocalHapticFeedback.current
    val hapticEnabled = LocalHapticFeedbackEnabled.current
    val motion = reMeshMotionEnabled()
    val options = LocalUiCustomization.current
    val fluid = LocalFluidEffectsAllowed.current && options[UiOption.FOCUS_MODE] == 0
    val tuning = options.motionTuning

    // Read state.progress via derivedStateOf so vertical scrolling never recomposes the screen.
    val showIndicator by remember(state) {
        derivedStateOf { state.isRefreshing || state.progress > 0.04f }
    }
    val thresholdReached by remember(state) {
        derivedStateOf { state.progress >= 1f && !state.isRefreshing }
    }
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(thresholdReached) {
        if (thresholdReached && !armed) {
            armed = true
            if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        } else if (!thresholdReached) {
            armed = false
        }
    }

    LaunchedEffect(state.isRefreshing) {
        if (state.isRefreshing) {
            if (hapticEnabled && !armed) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            armed = false
            if (!isRefreshing) onRefresh()
        }
    }

    LaunchedEffect(isRefreshing) {
        if (isRefreshing) {
            if (!state.isRefreshing) state.startRefresh()
        } else {
            state.endRefresh()
        }
    }

    val speed = tuning.speed / 100f
    val indicatorPop by animateFloatAsState(
        targetValue = if (thresholdReached) 1.08f else 1f,
        animationSpec = if (motion && tuning.spring > 0) {
            spring(
                dampingRatio = (.58f - tuning.spring * .0016f).coerceIn(.42f, .68f),
                stiffness = (460f * speed * speed).coerceIn(180f, 1250f)
            )
        } else {
            reMeshTween(tuning.duration(160), motion)
        },
        label = "pullRefreshPop"
    )

    Box(
        modifier = modifier.nestedScroll(state.nestedScrollConnection)
    ) {
        val contentModifier = if (motion && fluid && showIndicator) {
            Modifier.fillMaxSize().graphicsLayer {
                val raw = if (state.isRefreshing) 0.45f else state.progress.coerceIn(0f, 1.4f)
                if (raw > 0.01f) {
                    val resisted = (1f - (1f + raw * 1.35f).pow(-1.3f)).coerceIn(0f, 1f)
                    val depth = (tuning.depth / 25f).coerceIn(.4f, 1.2f)
                    translationY = 22.dp.toPx() * depth * resisted
                }
            }
        } else Modifier.fillMaxSize()

        Box(modifier = contentModifier, content = content)

        if (showIndicator) {
            PullToRefreshContainer(
                state = state,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .graphicsLayer {
                        if (motion) {
                            val p = if (state.isRefreshing) 1f else state.progress.coerceIn(0f, 1f)
                            val s = (.76f + .24f * p) * indicatorPop
                            scaleX = s
                            scaleY = s
                        }
                    },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}
