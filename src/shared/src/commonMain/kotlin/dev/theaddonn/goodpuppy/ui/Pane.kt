package dev.theaddonn.goodpuppy.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The height of a [Pane]'s header, and of what stands level with it in the sidebar. */
val HEADER = 76.dp

/** [HEADER], or less on a phone on its side, which has no height to spare. */
@Composable
fun headerHeight(): Dp = if (shortWindow()) 56.dp else HEADER

/** A hairline under something. */
@Composable
fun Modifier.ruledBelow(): Modifier {
    val line = colors.bd
    return drawBehind {
        val y = size.height - 0.5.dp.toPx()
        drawLine(line, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
    }
}

/** How wide a [Pane] gets at most. */
private val PAGE = 1120.dp

/**
 * A page of a wide window: a header with [title] and [actions] that stays put, and under it what scrolls,
 * in a column at most [width] wide. Every page starts at the same left edge, whatever its [width].
 */
@Composable
fun Pane(
    title: String,
    subtitle: String = "",
    width: Dp = PAGE,
    onRefresh: (suspend () -> Unit)? = null,
    banner: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    scroll: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    // A tablet is wide and pulls; on a desktop the pull does nothing.
    val pull = onRefresh?.let { rememberPullState(it) }
    val pulling = if (pull != null) Modifier.nestedScroll(pull) else Modifier
    val inner = Modifier.widthIn(max = PAGE + 64.dp).fillMaxWidth().padding(horizontal = 32.dp)
    Column(Modifier.fillMaxSize()) {
        val short = shortWindow()
        Box(Modifier.fillMaxWidth().padding(top = statusTop()).height(headerHeight()).ruledBelow()) {
            Box(inner.fillMaxHeight()) {
                // The actions end where the body does.
                Row(
                    Modifier.widthIn(max = width).fillMaxWidth().fillMaxHeight(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Txt(title, font(22, 800, colors.tx), Modifier.semantics { heading() }, maxLines = 1)
                        // Two lines where the actions leave it little room.
                        if (subtitle.isNotEmpty() && !short) Txt(subtitle, font(13, 600, colors.sub), maxLines = 2)
                    }
                    actions()
                }
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().then(pulling)) {
            val viewport = maxHeight
            Column(Modifier.fillMaxWidth().verticalScroll(scroll).heightIn(min = viewport)) {
                Column(inner.padding(top = 24.dp, bottom = 32.dp + navBottom())) {
                    Column(Modifier.widthIn(max = width).fillMaxWidth()) {
                        // Brings its own space below, so that it can open and close.
                        banner()
                        Column(verticalArrangement = Arrangement.spacedBy(20.dp), content = content)
                    }
                }
            }
            Scrollbar(
                scroll,
                Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 4.dp, horizontal = 2.dp),
            )
            if (pull != null) PullIndicator(pull, top = 0.dp)
        }
    }
}

/** Reloads the page on a desktop, where there is nothing to pull it with. */
@Composable
fun RefreshButton(env: Env) {
    if (env.graph.platform.desktop == null) return
    IconButton(
        Icon.REFRESH,
        // F5 is the system's on a Mac.
        env.t["refresh"] + if (env.graph.platform.name == "macOS") " (⌘R)" else " (F5)",
        { env.vm.once("refresh") { env.refresh() } },
        tint = colors.sub,
        spinning = env.vm.isSending("refresh"),
    )
}

/** A card that holds a part of a page, under its [title] if it has one. */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    title: String = "",
    gap: Dp = 12.dp,
    padding: Dp = 20.dp,
    action: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.fillMaxWidth().background(colors.card, RoundedCornerShape(20.dp)).padding(padding),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        if (title.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Txt(title, font(17, 800, colors.tx), Modifier.weight(1f).semantics { heading() })
                action()
            }
        }
        content()
    }
}

/**
 * As many columns of at least [min] as fit, all as wide as each other, and each row as tall as its tallest.
 * With [fill] there are no more columns than items, so that a few of them still reach across.
 */
@Composable
fun <T> Grid(
    items: List<T>,
    min: Dp,
    key: (T) -> Any,
    gap: Dp = 12.dp,
    fill: Boolean = false,
    content: @Composable (T, Modifier) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val fit = ((maxWidth + gap) / (min + gap)).toInt()
        val columns = (if (fill) fit.coerceAtMost(items.size) else fit).coerceAtLeast(1)
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            items.chunked(columns).forEach { row ->
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    row.forEach { item -> key(key(item)) { content(item, Modifier.weight(1f).fillMaxHeight()) } }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}
