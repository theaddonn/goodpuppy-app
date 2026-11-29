package dev.theaddonn.goodpuppy.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
private fun statusTop() = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

@Composable
fun navBottom() = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

/**
 * `.screen`: a scrolling, centred column at most 480 wide. Anything in [bottom] is what follows the
 * website's `.grow` spacer, pushed to the end of the viewport. With [onRefresh], pulling the page down
 * from its top reloads it.
 */
@Composable
fun Screen(
    tabs: Boolean = false,
    centered: Boolean = false,
    bottom: (@Composable ColumnScope.() -> Unit)? = null,
    onRefresh: (suspend () -> Unit)? = null,
    banner: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val pull = onRefresh?.let { rememberPullState(it) }
    val pulling = if (pull != null) Modifier.nestedScroll(pull) else Modifier
    BoxWithConstraints(Modifier.fillMaxSize().then(pulling), contentAlignment = Alignment.TopCenter) {
        val viewport = maxHeight
        val top = 24.dp + statusTop()
        val end = (if (tabs) 100.dp else 32.dp) + navBottom()
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = viewport)
                .padding(start = 24.dp, end = 24.dp, top = top, bottom = end),
            verticalArrangement = when {
                bottom != null -> Arrangement.SpaceBetween
                centered -> Arrangement.Center
                else -> Arrangement.Top
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier
                    .widthIn(max = 432.dp)
                    .fillMaxWidth()
                    .padding(bottom = if (bottom != null) 16.dp else 0.dp),
            ) {
                // Brings its own space below, so that it can open and close.
                banner()
                Column(verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
            }
            if (bottom != null) {
                Column(
                    Modifier.widthIn(max = 432.dp).fillMaxWidth().padding(top = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    content = bottom,
                )
            }
        }
        if (pull != null) PullIndicator(pull, top = statusTop())
    }
}

// ---- tab bar ----

data class Tab(val id: String, val label: String)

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
private fun TabItem(tab: Tab, active: Boolean, onSelect: (String) -> Unit, modifier: Modifier) {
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
        }
        Txt(tab.label, font(12, if (active) 800 else 700, tint), maxLines = 1)
    }
}

// ---- bottom sheet ----

class SheetSpec(val title: () -> String, val onClose: () -> Unit, val content: @Composable ColumnScope.() -> Unit) {
    /** False once the screen no longer wants it. It is still drawn while it slides away. */
    var open by mutableStateOf(true)
}

/** Sheets are declared by screens but drawn at the root, above the tab bar. */
val LocalSheetHost = compositionLocalOf<MutableState<SheetSpec?>> { mutableStateOf(null) }

@Composable
fun Sheet(open: Boolean, title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    if (!open) return
    val host = LocalSheetHost.current
    val latestTitle by rememberUpdatedState(title)
    val latestClose by rememberUpdatedState(onClose)
    val latestContent by rememberUpdatedState(content)
    DisposableEffect(host) {
        val spec = SheetSpec({ latestTitle }, { latestClose() }, { latestContent() })
        host.value = spec
        onDispose { spec.open = false }
    }
}

/** [onGone] is called once a closed sheet has left the screen. */
@Composable
fun SheetLayer(spec: SheetSpec, onGone: () -> Unit) {
    val open = spec.open
    AppBackHandler(enabled = open, onBack = spec.onClose)
    val moving = LocalMotion.current
    val focus = LocalFocusManager.current
    // 0 out of sight, 1 fully up.
    val progress = remember { Animatable(if (moving) 0f else 1f) }
    LaunchedEffect(open) {
        if (open) {
            progress.animateTo(1f, tween(320, easing = Arrive))
        } else {
            // Puts the keyboard away as the sheet goes, not after.
            focus.clearFocus()
            if (moving) progress.animateTo(0f, tween(200, easing = Leave))
            onGone()
        }
    }
    // The backdrop and the body are clickable only to keep clicks from the page underneath, so they mustn't
    // get a desktop's pointing hand; what is in the sheet must.
    val desktop = LocalDesktop.current
    CompositionLocalProvider(LocalDesktop provides false) {
        SheetParts(spec, open, { progress.value }) { CompositionLocalProvider(LocalDesktop provides desktop, it) }
    }
}

/** [progress] runs from 0, out of sight, to 1, fully up. */
@Composable
private fun SheetParts(
    spec: SheetSpec,
    open: Boolean,
    progress: () -> Float,
    inside: @Composable (@Composable () -> Unit) -> Unit,
) {
    val c = colors
    BoxWithConstraints(Modifier.fillMaxSize()) {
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
                            .semantics { contentDescription = "Cerrar / Close" }
                    } else {
                        Modifier
                    },
                ),
        )
        val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .heightIn(max = limit)
                .graphicsLayer { translationY = (1f - progress()) * size.height }
                .background(c.bg, shape)
                .tap(feedback = null) {}
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 24.dp + navBottom())
                .semantics { paneTitle = spec.title() },
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Txt(spec.title(), font(20, 800, c.tx))
            val column = this
            inside { spec.content(column) }
        }
    }
}
