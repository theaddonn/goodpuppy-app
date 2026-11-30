package dev.theaddonn.goodpuppy.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * How much room there is, which picks the navigation and how pages are laid out. It goes by the window's
 * width and not by the system: a tablet is wide too, and a desktop window can be narrow.
 */
enum class WindowClass {
    /** A phone held upright, or a narrow window: tabs along the bottom, one column, sheets. */
    COMPACT,

    /** A small tablet, a phone on its side, half a screen: a rail of tabs down the left. */
    MEDIUM,

    /** A computer or a large tablet: a sidebar with the group in it. */
    EXPANDED,
    ;

    /** Pages have a header and columns, and sheets are dialogs. */
    val wide: Boolean get() = this != COMPACT
}

fun windowClassFor(width: Dp): WindowClass = when {
    width < 600.dp -> WindowClass.COMPACT
    width < 960.dp -> WindowClass.MEDIUM
    else -> WindowClass.EXPANDED
}

/** The widths of the navigation down the left. */
val SIDEBAR = 264.dp
val RAIL = 88.dp

/** The class of the window this is shown in. Changes only when a threshold is crossed. */
@Composable
fun windowClass(): WindowClass {
    val window = LocalWindowInfo.current
    val density = LocalDensity.current
    val current by remember(window, density) {
        derivedStateOf { windowClassFor(with(density) { window.containerSize.width.toDp() }) }
    }
    return current
}

/** What a page of a wide window has between its margins, up to [most]. */
@Composable
fun pageRoom(most: Dp): Dp {
    val window = LocalWindowInfo.current
    val density = LocalDensity.current
    val side = if (windowClass() == WindowClass.EXPANDED) SIDEBAR else RAIL
    return (with(density) { window.containerSize.width.toDp() } - side - 64.dp).coerceAtMost(most)
}

/** A phone on its side: wide enough for columns, but with no height to spare. */
@Composable
fun shortWindow(): Boolean = windowLowerThan(500.dp)

/** Too low for the big paws of the first pages and everything under them, a wide window's or a small phone's. */
@Composable
fun lowWindow(): Boolean = windowLowerThan(760.dp)

/** Whether the window is less than [height] high. Changes only when it crosses it. */
@Composable
fun windowLowerThan(height: Dp): Boolean {
    val window = LocalWindowInfo.current
    val density = LocalDensity.current
    val low by remember(window, density, height) {
        derivedStateOf { with(density) { window.containerSize.height.toDp() } < height }
    }
    return low
}

/**
 * Whether someone is getting about by keyboard, which is when the focus is worth showing: a click focuses
 * a button too, and must not leave a ring round it.
 */
object KeyboardNav {
    var active by mutableStateOf(false)
}

/**
 * What on a desktop has the focus, so that a dialog can hand it back to what opened it. Without that the
 * keyboard would start again at the top of the window.
 */
object Focused {
    var item: FocusRequester? = null
}

/** Ends [KeyboardNav] at the first press of a pointer. */
fun Modifier.trackPointer(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type == PointerEventType.Press) KeyboardNav.active = false
        }
    }
}
