package dev.theaddonn.goodpuppy.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/*
 * How the app moves. Everything is short (under a third of a second), starts fast and settles gently, and
 * stands still when the system asks for less motion.
 */

/** False when the user asked the system to reduce motion. */
val LocalMotion = staticCompositionLocalOf { true }

private const val STATE = 180
private const val PAGE = 280
private const val LIST = 260

/** Arrives: most of the way at once, then eases into place. */
val Arrive: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

/** Leaves: gathers speed on the way out, but is visibly moving from the start. */
val Leave: Easing = CubicBezierEasing(0.3f, 0f, 0.6f, 0.8f)

/** A tween, or an immediate jump where motion is off. */
@Composable
fun <T> motion(millis: Int = STATE, easing: Easing = FastOutSlowInEasing): FiniteAnimationSpec<T> =
    if (LocalMotion.current) tween(millis, easing = easing) else snap()

/**
 * Runs from 0 to 1 as [on] becomes true. Mix colours with this rather than animating them, so that a
 * change of theme doesn't leave them trailing behind.
 */
@Composable
fun amount(on: Boolean, millis: Int = STATE): Float = animateFloatAsState(if (on) 1f else 0f, motion(millis)).value

/** Counts up or down to [n] when it changes while on screen. */
@Composable
fun counted(n: Int): Int = animateIntAsState(n, motion(500, LinearOutSlowInEasing)).value

/** The last value that wasn't null: what something on its way out still shows. */
@Composable
fun <T : Any> latest(value: T?): T? {
    val held = remember { Held(value) }
    if (value != null) held.value = value
    return held.value
}

class Held<T>(var value: T)

/**
 * Cross-fades the whole theme when the colours or light and dark change. Between light and dark, text
 * changes over quickly halfway through: faded along with the background, it would vanish into it.
 */
@Composable
fun fading(target: Palette): Palette {
    val transition = updateTransition(target, label = "palette")
    val surface = motion<Color>(STATE * 3 / 2)
    val flips = transition.currentState.dark != target.dark
    val ink = if (flips && LocalMotion.current) tween<Color>(60, delayMillis = 90) else surface

    @Composable
    fun color(spec: FiniteAnimationSpec<Color> = surface, of: Palette.() -> Color) =
        transition.animateColor({ spec }) { it.of() }.value

    return Palette(
        bg = color { bg },
        tx = color(ink) { tx },
        sub = color(ink) { sub },
        card = color { card },
        bd = color { bd },
        ac = color { ac },
        ghost = color { ghost },
        chip = color { chip },
        pk = color { pk },
        up = color(ink) { up },
        dn = color(ink) { dn },
        balbg = color { balbg },
        baltx = color(ink) { baltx },
        dis = color { dis },
        ph = color(ink) { ph },
        box = color { box },
        dark = target.dark,
    )
}

// ---- pages ----

enum class Direction { FORWARD, BACK, FADE }

/**
 * The old page gets out of the way quickly and the new one settles in, both moving [shift] pixels the way
 * one is going. They barely overlap, so text never lies over text.
 */
fun pageTransition(direction: Direction, shift: Int, moving: Boolean, millis: Int = PAGE): ContentTransform {
    if (!moving) return EnterTransition.None togetherWith ExitTransition.None
    val out = millis / 3
    val after = out * 3 / 4
    // Linear on the way out: a slow start would read as the app not having heard.
    val leave = fadeOut(tween(out, easing = LinearEasing))
    val arrive = fadeIn(tween(millis - after, delayMillis = after, easing = LinearOutSlowInEasing))
    if (direction == Direction.FADE) {
        return (arrive + scaleIn(tween(millis, easing = Arrive), initialScale = 0.97f)) togetherWith leave
    }
    val way = if (direction == Direction.FORWARD) 1 else -1
    return (arrive + slideInHorizontally(tween(millis, easing = Arrive)) { way * shift }) togetherWith
        (leave + slideOutHorizontally(tween(millis, easing = Arrive)) { -way * shift })
}

/** False for a page that is on its way out. */
val LocalOnPage = compositionLocalOf { true }

/**
 * A [LaunchedEffect] that is cancelled as soon as its page starts to leave. A page stays composed while
 * it is seen leaving, and it must not go on loading or send anyone elsewhere from there.
 */
@Composable
fun PageEffect(vararg keys: Any?, block: suspend CoroutineScope.() -> Unit) {
    val onPage = LocalOnPage.current
    LaunchedEffect(onPage, *keys) { if (onPage) block() }
}

/** Takes no touches and isn't read out: for something that is only still there to be seen leaving. */
fun Modifier.inert(inert: Boolean): Modifier = if (!inert) {
    this
} else {
    pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }.clearAndSetSemantics {}
}

/** Grows or fades into place when first shown. [bounce] overshoots a little. */
@Composable
fun Modifier.popIn(from: Float = 0.9f, bounce: Boolean = false): Modifier {
    val moving = LocalMotion.current
    val progress = remember { Animatable(if (moving) 0f else 1f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, if (bounce) spring(0.5f, 300f) else tween(220, easing = Arrive))
    }
    return graphicsLayer {
        val scale = from + (1f - from) * progress.value
        scaleX = scale
        scaleY = scale
        alpha = progress.value.coerceIn(0f, 1f)
    }
}

// ---- touch, pointer and keyboard ----

/**
 * What answers a finger: the thing shrinks to [shrink] of its size, or is washed over with [wash]. A tap
 * shorter than the animation still plays all of it. A desktop's pointer shades it, and the keyboard's
 * focus rings it, both following its [corner]. Put the clickable before the background, so that the
 * background moves too.
 */
data class PressFeedback(
    private val shrink: Float = 1f,
    private val wash: Color = Color.Unspecified,
    private val corner: Dp = 28.dp,
    /** The ring goes within the edge, for rows that have their neighbours right against them. */
    private val inside: Boolean = false,
) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        PressNode(interactionSource, shrink, wash, corner, inside)

    companion object {
        /** Buttons and links. */
        val Button = PressFeedback(0.95f)

        /** Something wide, where the same shrinking would travel further. */
        val Card = PressFeedback(0.97f, corner = 20.dp)

        /** Icons and other small things. */
        val Icon = PressFeedback(0.86f, corner = 999.dp)

        /** A row of a menu or a list: shaded, never moved. */
        val Row = PressFeedback(corner = 12.dp, inside = true)
    }
}

/** Half-way between light and dark, so that it shows on both. */
private val HOVER = Color(0x1C808080)

private class PressNode(
    private val source: InteractionSource,
    private val shrink: Float,
    private val wash: Color,
    private val corner: Dp,
    private val inside: Boolean,
) : Modifier.Node(),
    DrawModifierNode,
    CompositionLocalConsumerModifierNode {
    private val depth = Animatable(0f)
    private var hovered by mutableStateOf(false)
    private var focused by mutableStateOf(false)

    override fun onAttach() {
        coroutineScope.launch {
            var down: Job? = null
            source.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> down = launch { depth.animateTo(1f, tween(80)) }

                    is PressInteraction.Release -> launch {
                        down?.join()
                        depth.animateTo(0f, tween(200, easing = Arrive))
                    }

                    is PressInteraction.Cancel -> launch { depth.animateTo(0f, tween(120)) }

                    is HoverInteraction.Enter -> hovered = true

                    is HoverInteraction.Exit -> hovered = false

                    is FocusInteraction.Focus -> focused = true

                    is FocusInteraction.Unfocus -> focused = false
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        val pressed = if (currentValueOf(LocalMotion)) depth.value else 0f
        if (pressed == 0f) {
            drawContent()
        } else {
            scale(1f - (1f - shrink) * pressed) { this@draw.drawContent() }
            if (wash.isSpecified) drawRect(wash, alpha = pressed)
        }
        val round = corner.toPx().coerceAtMost(size.minDimension / 2)
        // A finger leaves a hover behind wherever it last was.
        if (hovered && currentValueOf(LocalDesktop)) drawRoundRect(HOVER, cornerRadius = CornerRadius(round))
        if (focused && KeyboardNav.active) {
            val line = 2.dp.toPx()
            // Outside, with a gap, where there is an outside to draw on.
            val out = if (inside) -line / 2 else line * 1.5f
            drawRoundRect(
                currentValueOf(LocalPalette).ghost,
                topLeft = Offset(-out, -out),
                size = Size(size.width + out * 2, size.height + out * 2),
                cornerRadius = CornerRadius((round + out).coerceAtLeast(0f)),
                style = Stroke(line),
            )
        }
    }
}

// ---- things that come and go ----

/**
 * Opens and closes its content's height. Hidden, it takes no room at all, so put the space above or
 * below it inside [content], not in the parent's arrangement. Without [fade] it is only uncovered, for
 * where something else would show through.
 */
@Composable
fun Collapse(visible: Boolean, fade: Boolean = true, content: @Composable () -> Unit) {
    val moving = LocalMotion.current
    AnimatedVisibility(
        visible,
        enter = if (moving) {
            val open = expandVertically(tween(LIST, easing = Arrive), expandFrom = Alignment.Top)
            if (fade) open + fadeIn(tween(LIST)) else open
        } else {
            EnterTransition.None
        },
        exit = if (moving) {
            val close = shrinkVertically(tween(LIST), shrinkTowards = Alignment.Top)
            if (fade) close + fadeOut(tween(STATE)) else close
        } else {
            ExitTransition.None
        },
    ) { content() }
}

/** [Collapse] around something that exists only sometimes; it keeps showing the last of it while closing. */
@Composable
fun <T : Any> CollapseValue(value: T?, content: @Composable (T) -> Unit) {
    val shown = latest(value)
    // On its way out it is only there to be seen: a second press must not reach its buttons.
    Collapse(value != null) { shown?.let { Box(Modifier.inert(value == null)) { content(it) } } }
}

internal data class Slot<T>(val key: Any, val item: T, val present: Boolean)

/** What to draw for [items] after [shown]: entries that are gone stay where they were. */
internal fun <T> keepDeparted(shown: List<Slot<T>>, items: List<T>, key: (T) -> Any): List<Slot<T>> {
    val result = items.mapTo(ArrayList()) { Slot(key(it), it, true) }
    var next = 0
    shown.forEach { slot ->
        val at = result.indexOfFirst { it.key == slot.key }
        if (at >= 0) {
            next = at + 1
        } else {
            result.add(next++, slot.copy(present = false))
        }
    }
    return result
}

private class ListMemory<T> {
    var slots: List<Slot<T>> = emptyList()

    /** Whether the list has been on screen: what is there at first doesn't arrive. */
    var seen = false
}

/**
 * A column, [gap] apart, whose entries open up when they are added and close when they are removed.
 * [key] names an entry for as long as it exists.
 */
@Composable
fun <T> AnimatedItems(items: List<T>, key: (T) -> Any, gap: Dp = 0.dp, content: @Composable (T) -> Unit) {
    val moving = LocalMotion.current
    val memory = remember { ListMemory<T>() }
    var removals by remember { mutableIntStateOf(0) }
    removals // read so that dropping a closed entry draws the list again
    memory.slots = keepDeparted(if (moving) memory.slots else emptyList(), items, key)
    SideEffect { memory.seen = true }

    // Every entry carries its gap with it, so the last one's has to be taken off again.
    val trimmed = Modifier.fillMaxWidth().layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val height = (placeable.height - gap.roundToPx()).coerceAtLeast(0)
        layout(placeable.width, height) { placeable.place(0, 0) }
    }
    Column(trimmed) {
        memory.slots.forEach { slot ->
            key(slot.key) {
                val open = remember { Animatable(if (memory.seen && moving) 0f else 1f) }
                LaunchedEffect(slot.present) {
                    val target = if (slot.present) 1f else 0f
                    if (open.value != target) open.animateTo(target, tween(LIST))
                    if (!slot.present) {
                        memory.slots = memory.slots.filter { it.key != slot.key }
                        removals++
                    }
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = open.value
                            clip = open.value < 1f
                        }
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            val height = (placeable.height * open.value).roundToInt()
                            layout(placeable.width, height) { placeable.place(0, 0) }
                        }
                        .padding(bottom = gap)
                        .inert(!slot.present),
                ) { content(slot.item) }
            }
        }
    }
}
