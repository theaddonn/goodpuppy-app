package dev.theaddonn.goodpuppy.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Inside a [Screen] of a wide window, where [H1] and [Btn] come down to the size of the signed-in app's. */
val LocalWideForm = staticCompositionLocalOf { false }

@Composable
internal fun statusTop() = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

@Composable
fun navBottom() = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

/**
 * `.screen`: a scrolling, centred column at most 480 wide. Anything in [bottom] is what follows the
 * website's `.grow` spacer, pushed to the end of the viewport. With [onRefresh], pulling the page down
 * from its top reloads it. In a wide window a form or a welcome is one column a set way down from the top,
 * with [bottom] right under it, and its heading and buttons at the size of the signed-in app's.
 */
@Composable
fun Screen(
    tabs: Boolean = false,
    centered: Boolean = false,
    bottom: (@Composable ColumnScope.() -> Unit)? = null,
    onRefresh: (suspend () -> Unit)? = null,
    banner: @Composable () -> Unit = {},
    scroll: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    // Stretched from the top of a big window to its bottom, a phone's screen would fall apart. A splash
    // or an error has too little in it to need a column of its own. Both shapes are one tree: turning a
    // phone must not take the keyboard from someone who is typing.
    val wideForm = !tabs && !(centered && bottom == null) && windowClass().wide
    val pull = onRefresh?.let { rememberPullState(it) }
    val pulling = if (pull != null) Modifier.nestedScroll(pull) else Modifier
    BoxWithConstraints(Modifier.fillMaxSize().then(pulling), contentAlignment = Alignment.TopCenter) {
        val viewport = maxHeight
        // A column of a wide window starts as far down on each page, so that going from one to the next
        // moves it sideways only.
        val top = statusTop() + if (wideForm) (viewport * 0.1f).coerceIn(24.dp, 96.dp) else 24.dp
        val end = when {
            tabs -> 100.dp
            else -> 32.dp
        } + navBottom()
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(scroll)
                .heightIn(min = viewport)
                .padding(start = 24.dp, end = 24.dp, top = top, bottom = end),
            verticalArrangement = when {
                wideForm -> Arrangement.Top
                bottom != null -> Arrangement.SpaceBetween
                centered -> Arrangement.Center
                else -> Arrangement.Top
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CompositionLocalProvider(LocalWideForm provides wideForm) {
                val gap = if (bottom != null && !wideForm) 16.dp else 0.dp
                Column(Modifier.widthIn(max = 432.dp).fillMaxWidth().padding(bottom = gap)) {
                    // Brings its own space below, so that it can open and close.
                    banner()
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
                    if (wideForm && bottom != null) {
                        Column(
                            Modifier.fillMaxWidth().padding(top = 32.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            content = bottom,
                        )
                    }
                }
                if (!wideForm && bottom != null) {
                    Column(
                        Modifier.widthIn(max = 432.dp).fillMaxWidth().padding(top = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        content = bottom,
                    )
                }
            }
        }
        val clear = if (wideForm) Modifier else Modifier.padding(top = statusTop(), bottom = end)
        Scrollbar(scroll, Modifier.align(Alignment.CenterEnd).fillMaxHeight().then(clear))
        if (pull != null) PullIndicator(pull, top = statusTop())
    }
}

// ---- tab bar ----

/** [badge] counts what is waiting for an answer there. */
data class Tab(val id: String, val label: String, val badge: Int = 0)

@Composable
fun TabBar(tabs: List<Tab>, current: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = colors
    Box(
        modifier
            .fillMaxWidth()
            .background(c.card)
            .drawBehind { drawLine(c.bd, Offset(0f, 0.5.dp.toPx()), Offset(size.width, 0.5.dp.toPx()), 1.dp.toPx()) }
            // Swallow touches so they don't reach content scrolled underneath. Not `tap`: a clickable bar
            // would be one accessibility element, and VoiceOver could not get at the tabs inside it.
            .pointerInput(Unit) { detectTapGestures {} }
            .padding(start = 12.dp, end = 12.dp, top = 9.dp, bottom = 9.dp + navBottom()),
        contentAlignment = Alignment.Center,
    ) {
        Row(Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
            tabs.forEach { tab ->
                key(tab.id) { TabItem(tab, tab.id == current, onSelect, Modifier.weight(1f)) }
            }
        }
    }
}

/** The pill grows out from behind a newly chosen tab's icon, and the icon hops. */
@Composable
internal fun TabItem(tab: Tab, active: Boolean, onSelect: (String) -> Unit, modifier: Modifier) {
    val c = colors
    val chosen = amount(active, 220)
    val tint = lerp(c.sub, c.ghost, chosen)
    val moving = LocalMotion.current
    val hop = remember { Animatable(1f) }
    var was by remember { mutableStateOf(active) }
    LaunchedEffect(active) {
        val newly = active && !was
        was = active
        if (newly && moving) {
            // Starts from its own size: shrinking it first would show as a flicker.
            hop.animateTo(
                1f,
                keyframes {
                    durationMillis = 360
                    1.2f at 130
                    0.95f at 260
                },
            )
        } else {
            hop.snapTo(1f)
        }
    }
    Column(
        modifier
            .tap(role = Role.Tab, feedback = PressFeedback.Icon) { onSelect(tab.id) }
            .semantics { selected = active },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        val pill = c.chip
        Box(
            Modifier.size(56.dp, 30.dp).drawBehind {
                if (chosen > 0f) {
                    val width = size.width * (0.5f + 0.5f * chosen)
                    drawRoundRect(
                        pill,
                        topLeft = Offset((size.width - width) / 2, 0f),
                        size = Size(width, size.height),
                        cornerRadius = CornerRadius(size.height / 2),
                        alpha = chosen,
                    )
                }
            },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.graphicsLayer {
                    scaleX = hop.value
                    scaleY = hop.value
                },
            ) { TabIcon(tab.id, filled = active, tint = tint, behind = c.chip) }
            if (tab.badge > 0) Badge(tab.badge, Modifier.align(Alignment.TopEnd).offset(x = (-2).dp, y = (-4).dp))
        }
        Txt(tab.label, font(12, if (active) 800 else 700, tint), maxLines = 1)
    }
}

// ---- sheet and dialog ----

class SheetSpec(val title: () -> String, val onClose: () -> Unit, val content: @Composable ColumnScope.() -> Unit) {
    /** False once the screen no longer wants it. It is still drawn while it leaves. */
    var open by mutableStateOf(true)

    /** What had a desktop's focus when it opened. */
    var opener: FocusRequester? = null
}

/** Sheets are declared by screens but drawn at the root, above the tab bar. */
val LocalSheetHost = compositionLocalOf<MutableState<SheetSpec?>> { mutableStateOf(null) }

/** A form over the page: a sheet from the bottom of a phone, a dialog in the middle of a wide window. */
@Composable
fun Sheet(open: Boolean, title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    if (!open) return
    val host = LocalSheetHost.current
    val latestTitle by rememberUpdatedState(title)
    val latestClose by rememberUpdatedState(onClose)
    val latestContent by rememberUpdatedState(content)
    DisposableEffect(host) {
        // There is one place for them. One that is pushed out of it is closed, so that it can be opened again.
        host.value?.takeIf { it.open }?.onClose?.invoke()
        val spec = SheetSpec({ latestTitle }, { latestClose() }, { latestContent() })
        spec.opener = Focused.item
        host.value = spec
        onDispose { spec.open = false }
    }
}

/** [onGone] is called once a closed sheet has left the screen. */
@Composable
fun SheetLayer(spec: SheetSpec, close: String, onGone: () -> Unit) {
    val open = spec.open
    AppBackHandler(enabled = open, onBack = spec.onClose)
    val moving = LocalMotion.current
    val focus = LocalFocusManager.current
    // 0 out of sight, 1 fully there.
    val progress = remember { Animatable(if (moving) 0f else 1f) }
    LaunchedEffect(open) {
        if (open) {
            progress.animateTo(1f, tween(320, easing = Arrive))
        } else {
            // Puts the keyboard away as the sheet goes, not after.
            focus.clearFocus()
            // A desktop's keyboard goes back to where it was. It may be gone, with what was deleted.
            spec.opener?.let { runCatching { it.requestFocus() } }
            if (moving) progress.animateTo(0f, tween(200, easing = Leave))
            onGone()
        }
    }
    // The backdrop and the body are clickable only to keep clicks from the page underneath, so they mustn't
    // get a desktop's pointing hand; what is in the sheet must.
    val desktop = LocalDesktop.current
    CompositionLocalProvider(LocalDesktop provides false) {
        SheetParts(spec, close, open, desktop, { progress.value }) {
            CompositionLocalProvider(LocalDesktop provides desktop, it)
        }
    }
}

/** [progress] runs from 0, out of sight, to 1, fully there. */
@Composable
private fun SheetParts(
    spec: SheetSpec,
    close: String,
    open: Boolean,
    desktop: Boolean,
    progress: () -> Float,
    inside: @Composable (@Composable () -> Unit) -> Unit,
) {
    val roomy = windowClass().wide && !shortWindow()
    // The shape it opened in: turning a phone must not rebuild the form someone is typing in.
    val dialog = remember { roomy }
    // A desktop's keyboard is taken off the page underneath and kept in here while the sheet is open. Not
    // on phones: their return key and a closing sheet clear the focus to put the keyboard away.
    val focus = remember { FocusRequester() }
    val manager = LocalFocusManager.current
    val kept = if (desktop) {
        Modifier
            // Tab goes round in here: from the last thing on to the first, and back the other way.
            .onKeyEvent {
                if (it.type != KeyEventType.KeyDown || it.key != Key.Tab) return@onKeyEvent false
                val on = if (it.isShiftPressed) FocusDirection.Previous else FocusDirection.Next
                val back = if (it.isShiftPressed) FocusDirection.Next else FocusDirection.Previous
                // At an end, which the focus can't leave by: all the way back to the other one.
                if (!manager.moveFocus(on)) {
                    var steps = 0
                    while (steps++ < 100 && manager.moveFocus(back)) Unit
                }
                true
            }
            .focusRequester(focus)
            .focusProperties { onExit = { if (spec.open) cancelFocusChange() } }
            .focusGroup()
    } else {
        Modifier
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Asked for in here, where the body is composed, and ahead of it, so that a field which takes
        // the focus for itself has the last word.
        if (desktop) LaunchedEffect(Unit) { focus.requestFocus() }
        val limit = maxHeight * 0.9f
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = progress() }
                .background(Color(0x73000000))
                // On its way out it no longer stands between the finger and the page.
                .then(
                    if (open) {
                        Modifier
                            .tap(feedback = null, onClick = spec.onClose)
                            .semantics { contentDescription = close }
                    } else {
                        Modifier
                    },
                ),
        )
        if (dialog) {
            DialogBody(spec, close, limit, progress, kept, inside)
        } else {
            BottomBody(spec, limit, progress, kept, inside)
        }
    }
}

@Composable
private fun BoxScope.DialogBody(
    spec: SheetSpec,
    close: String,
    limit: Dp,
    progress: () -> Float,
    kept: Modifier,
    inside: @Composable (@Composable () -> Unit) -> Unit,
) {
    val c = colors
    val shape = RoundedCornerShape(24.dp)
    val scroll = rememberScrollState()
    Box(
        Modifier
            .align(Alignment.Center)
            .padding(24.dp)
            .widthIn(max = 460.dp)
            .fillMaxWidth()
            .heightIn(max = limit)
            .graphicsLayer {
                alpha = progress()
                scaleX = 0.96f + 0.04f * progress()
                scaleY = scaleX
            }
            .background(c.bg, shape)
            .border(1.dp, c.bd, shape)
            .tap(feedback = null) {}
            .then(kept),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(scroll)
                .padding(24.dp)
                .semantics { paneTitle = spec.title() },
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val column = this
            inside {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Txt(spec.title(), font(20, 800, c.tx), Modifier.weight(1f))
                    IconButton(Icon.CLOSE, close, spec.onClose, size = 32.dp, tint = c.sub)
                }
                spec.content(column)
            }
        }
        // Says that there is more, in a low window.
        Box(Modifier.matchParentSize()) {
            Scrollbar(
                scroll,
                Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 16.dp, horizontal = 4.dp),
            )
        }
    }
}

/** How far down the sheet has to be dragged by its head to be let go of. */
private val DISMISS = 96.dp

@Composable
private fun BoxScope.BottomBody(
    spec: SheetSpec,
    limit: Dp,
    progress: () -> Float,
    kept: Modifier,
    inside: @Composable (@Composable () -> Unit) -> Unit,
) {
    val c = colors
    val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    var pulled by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val far = with(density) { DISMISS.toPx() }
    val flick = with(density) { 800.dp.toPx() }
    val scroll = rememberScrollState()
    val drag = rememberDraggableState { delta ->
        var left = delta
        // A sheet that has been pulled some way goes back up before anything scrolls.
        if (pulled > 0f) {
            val next = (pulled + left).coerceAtLeast(0f)
            left -= next - pulled
            pulled = next
        }
        // A drag on the head scrolls what is under it, and pulls the sheet only from its top.
        if (left != 0f) left += scroll.dispatchRawDelta(-left)
        if (left > 0f) pulled += left
    }
    Column(
        Modifier
            .align(Alignment.BottomCenter)
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .heightIn(max = limit)
            .graphicsLayer { translationY = (1f - progress()) * size.height + pulled }
            .background(c.bg, shape)
            .tap(feedback = null) {}
            .then(kept)
            .semantics { paneTitle = spec.title() },
    ) {
        // The head stays put and is what the sheet is dragged by; what is under it scrolls.
        Column(
            Modifier
                .fillMaxWidth()
                .draggable(
                    drag,
                    Orientation.Vertical,
                    onDragStopped = { velocity ->
                        // A flick counts only once the sheet has gone some way: it may throw away what was typed.
                        if (pulled > far || (pulled > far / 3 && velocity > flick)) {
                            spec.onClose()
                        } else {
                            animate(pulled, 0f) { value, _ -> pulled = value }
                        }
                    },
                )
                .padding(horizontal = 24.dp),
        ) {
            Box(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 10.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(36.dp, 4.dp).background(c.bd, CircleShape))
            }
            Txt(spec.title(), font(20, 800, c.tx))
        }
        Box(Modifier.weight(1f, fill = false)) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(scroll)
                    // Inside what scrolls, so that the first field's focus ring isn't cut off.
                    .padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 24.dp + navBottom()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                val column = this
                inside { spec.content(column) }
            }
            // A low window on a desktop.
            Box(Modifier.matchParentSize()) {
                Scrollbar(scroll, Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(4.dp))
            }
        }
    }
}
