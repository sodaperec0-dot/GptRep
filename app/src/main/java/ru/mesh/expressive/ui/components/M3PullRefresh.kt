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

    val thresholdReached = state.progress >= 1f && !state.isRefreshing
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(thresholdReached) {
        if (thresholdReached && !armed) {
            armed = true
            if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        } else if (!thresholdReached && state.progress < 0.25f) {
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

    val rawPull = if (state.isRefreshing) 0.55f else state.progress.coerceIn(0f, 1.45f)
    // Rubber-band resistance curve for elastic content give during pull.
    val resistedPull = if (rawPull <= 0.01f) 0f else (1f - (1f + rawPull * 1.4f).pow(-1.35f)).coerceIn(0f, 1f)
    val speed = tuning.speed / 100f
    val contentShift by animateFloatAsState(
        targetValue = if (motion && fluid) resistedPull else 0f,
        animationSpec = if (motion && tuning.spring > 0) {
            spring(
                dampingRatio = (.72f - tuning.spring * .0018f).coerceIn(.52f, .80f),
                stiffness = (320f * speed * speed).coerceIn(130f, 920f)
            )
        } else {
            reMeshTween(tuning.duration(220), motion)
        },
        label = "pullRefreshShift"
    )
    val indicatorScale by animateFloatAsState(
        targetValue = when {
            state.isRefreshing -> 1f
            thresholdReached -> 1.09f
            state.progress > 0.04f -> (.72f + .28f * state.progress.coerceIn(0f, 1f))
            else -> 0.72f
        },
        animationSpec = if (motion && tuning.spring > 0) {
            spring(
                dampingRatio = (.58f - tuning.spring * .0016f).coerceIn(.42f, .68f),
                stiffness = (440f * speed * speed).coerceIn(180f, 1200f)
            )
        } else {
            reMeshTween(tuning.duration(180), motion)
        },
        label = "pullRefreshScale"
    )

    Box(
        modifier = modifier.nestedScroll(state.nestedScrollConnection)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (contentShift > 0.002f) {
                        val depth = (tuning.depth / 25f).coerceIn(.4f, 1.3f)
                        translationY = 26.dp.toPx() * depth * contentShift
                    }
                },
            content = content
        )

        if (state.isRefreshing || state.progress > 0.04f) {
            PullToRefreshContainer(
                state = state,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .graphicsLayer {
                        if (motion) {
                            scaleX = indicatorScale
                            scaleY = indicatorScale
                        }
                    },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}
