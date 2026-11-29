package dev.theaddonn.goodpuppy.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** How far the indicator has to come down for letting go to reload. */
private val TRIGGER = 72.dp

/** The indicator moves this much for each pixel the finger does. */
private const val RESISTANCE = 0.5f

/**
 * Pulling down on a page that is already at its top reloads it. Fed by the page's scroll through
 * [nestedScroll][androidx.compose.ui.input.nestedscroll.nestedScroll].
 */
class PullState(
    private val trigger: Float,
    private val scope: CoroutineScope,
    private val onRefresh: suspend () -> Unit,
    private val enabled: Boolean = true,
) : NestedScrollConnection {
    var distance by mutableFloatStateOf(0f)
        private set
    var refreshing by mutableStateOf(false)
        private set

    /** 1 once letting go would reload. */
    val progress get() = distance / trigger

    private var settling: Job? = null

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
        // Pushing back up takes the indicator away before the page scrolls.
        if (available.y < 0f) drag(available.y, source) else Offset.Zero

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        // What the page could not scroll pulls the indicator down.
        if (available.y > 0f) drag(available.y, source) else Offset.Zero

    private fun drag(delta: Float, source: NestedScrollSource): Offset {
        if (!enabled || refreshing || source != NestedScrollSource.UserInput) return Offset.Zero
        settling?.cancel()
        val before = distance
        distance = (before + delta * RESISTANCE).coerceIn(0f, trigger * 1.5f)
        return Offset(0f, (distance - before) / RESISTANCE)
    }

    /** The finger has been lifted. */
    override suspend fun onPreFling(available: Velocity): Velocity {
        if (refreshing || distance == 0f) return Velocity.Zero
        settling?.cancel()
        val reload = distance >= trigger
        if (reload) refreshing = true
        settling = scope.launch {
            if (reload) {
                try {
                    settle(trigger)
                    onRefresh()
                } finally {
                    refreshing = false
                }
            }
            settle(0f)
        }
        return Velocity(0f, available.y)
    }

    private suspend fun settle(target: Float) = animate(distance, target) { value, _ -> distance = value }
}

@Composable
fun rememberPullState(onRefresh: suspend () -> Unit): PullState {
    val trigger = with(LocalDensity.current) { TRIGGER.toPx() }
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(onRefresh)
    // A mouse wheel never lets go, which would leave the indicator hanging. Desktops refresh with F5.
    val enabled = !LocalDesktop.current
    return remember(trigger, scope, enabled) { PullState(trigger, scope, { latest() }, enabled) }
}

/** A round card that follows the finger down from [top], and spins while the page reloads. */
@Composable
fun PullIndicator(state: PullState, top: Dp, modifier: Modifier = Modifier) {
    if (state.distance == 0f && !state.refreshing) return
    val c = colors
    Box(
        modifier
            .padding(top = top)
            .graphicsLayer {
                translationY = state.distance - size.height
                alpha = state.progress.coerceAtMost(1f)
            }
            .size(40.dp)
            .background(c.card, CircleShape)
            .border(1.dp, c.bd, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (state.refreshing && rememberAnimationsEnabled()) {
            val turn = rememberInfiniteTransition().animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(tween(800, easing = LinearEasing), RepeatMode.Restart),
            )
            Arc(Modifier.graphicsLayer { rotationZ = turn.value }) { 270f }
        } else {
            // Grows with the pull; the gap closes no further, so it still reads as an arrow's path.
            Arc { state.progress.coerceAtMost(1f) * 270f }
        }
    }
}

@Composable
private fun Arc(modifier: Modifier = Modifier, sweep: () -> Float) {
    val color = colors.ac
    Canvas(modifier.size(20.dp)) {
        drawArc(color, -90f, sweep(), useCenter = false, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
    }
}
