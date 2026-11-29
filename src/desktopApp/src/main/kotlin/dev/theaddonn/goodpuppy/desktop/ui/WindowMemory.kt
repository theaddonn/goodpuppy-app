package dev.theaddonn.goodpuppy.desktop.ui

import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import dev.theaddonn.goodpuppy.platform.KeyValueStore
import java.awt.Dimension
import java.awt.Rectangle

const val MIN_WIDTH = 360
const val MIN_HEIGHT = 560

/** Room for the sidebar and two columns beside it. */
private const val DEFAULT_WIDTH = 1180
private const val DEFAULT_HEIGHT = 780

private const val KEY_WINDOW = "window"

/** Where the window was. Without [x] and [y] it goes to the middle of the screen. */
data class Bounds(
    val width: Int,
    val height: Int,
    val x: Int? = null,
    val y: Int? = null,
    val maximized: Boolean = false,
)

/**
 * The saved bounds, made to fit [screens] (the usable area of each, the main one first): a monitor may
 * have been unplugged, and a window whose title bar is off every screen can't be dragged back.
 */
fun restoreBounds(saved: String?, screens: List<Rectangle>): Bounds {
    val parts = saved.orEmpty().split(',')
    val width = parts.getOrNull(0)?.toIntOrNull()
    val height = parts.getOrNull(1)?.toIntOrNull()
    if (width == null || height == null) {
        val main = screens.firstOrNull()
        return Bounds(
            DEFAULT_WIDTH.coerceAtMost(main?.width ?: DEFAULT_WIDTH).coerceAtLeast(MIN_WIDTH),
            DEFAULT_HEIGHT.coerceAtMost(main?.height ?: DEFAULT_HEIGHT).coerceAtLeast(MIN_HEIGHT),
        )
    }
    val x = parts.getOrNull(2)?.toIntOrNull()
    val y = parts.getOrNull(3)?.toIntOrNull()
    val bounds = Bounds(
        width.coerceAtLeast(MIN_WIDTH),
        height.coerceAtLeast(MIN_HEIGHT),
        maximized = parts.getOrNull(4) == "true",
    )
    if (x == null || y == null) return bounds
    val titleBar = Rectangle(x, y, bounds.width, 32)
    val reachable = screens.any { screen ->
        val seen = screen.intersection(titleBar)
        seen.width >= 100 && seen.height >= 16
    }
    return if (reachable) bounds.copy(x = x, y = y) else bounds
}

fun Bounds.encode(): String = "$width,$height,${x ?: ""},${y ?: ""},$maximized"

/** Keeps the window's size and position from one run to the next. */
class WindowMemory(private val store: KeyValueStore, screens: List<Rectangle>) {
    private var bounds = restoreBounds(store.get(KEY_WINDOW), screens)

    private var unsettled: Dimension? =
        Dimension(bounds.width, bounds.height).takeUnless { bounds.maximized }

    /** The size still to be asked for again once the window is on screen; null after [settled]. */
    fun unsettledSize(): Dimension? = unsettled

    fun settled() {
        unsettled = null
    }

    fun initialState() = WindowState(
        placement = if (bounds.maximized) WindowPlacement.Maximized else WindowPlacement.Floating,
        position = bounds.x?.let { WindowPosition(it.dp, bounds.y!!.dp) } ?: WindowPosition(Alignment.Center),
        size = DpSize(bounds.width.dp, bounds.height.dp),
    )

    /** A maximized or full screen window keeps the size it would go back to. */
    fun note(state: WindowState) {
        if (state.isMinimized) return
        bounds = bounds.copy(maximized = state.placement == WindowPlacement.Maximized)
        if (state.placement != WindowPlacement.Floating) return
        val size = state.size.takeIf { it.isSpecified } ?: return
        // Until it has settled, what the window reports is AWT's guess.
        if (unsettled == null) {
            bounds = bounds.copy(width = size.width.value.toInt(), height = size.height.value.toInt())
        }
        val position = state.position as? WindowPosition.Absolute ?: return
        bounds = bounds.copy(x = position.x.value.toInt(), y = position.y.value.toInt())
    }

    fun save() = store.set(KEY_WINDOW, bounds.encode())
}
