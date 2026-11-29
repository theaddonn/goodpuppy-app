package dev.theaddonn.goodpuppy.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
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
    content: @Composable ColumnScope.() -> Unit,
) {
    val pull = onRefresh?.let { rememberPullState(it) }
    val pulling = if (pull != null) Modifier.nestedScroll(pull) else Modifier
    BoxWithConstraints(Modifier.fillMaxSize().then(pulling), contentAlignment = Alignment.TopCenter) {
        val viewport = maxHeight
        val top = 56.dp + statusTop()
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
                verticalArrangement = Arrangement.spacedBy(16.dp),
                content = content,
            )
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
                val active = tab.id == current
                val tint = if (active) c.ghost else c.sub
                Column(
                    Modifier
                        .weight(1f)
                        .tap(role = Role.Tab) { onSelect(tab.id) }
                        // One element per tab, also for VoiceOver.
                        .semantics(mergeDescendants = true) { selected = active },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    val pill = if (active) c.chip else Color.Transparent
                    Box(
                        Modifier.size(56.dp, 30.dp).background(pill, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        TabIcon(tab.id, filled = active, tint = tint, behind = c.chip)
                    }
                    Txt(tab.label, font(12, if (active) 800 else 700, tint), maxLines = 1)
                }
            }
        }
    }
}

// ---- bottom sheet ----

class SheetSpec(val title: () -> String, val onClose: () -> Unit, val content: @Composable ColumnScope.() -> Unit)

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
        onDispose { if (host.value === spec) host.value = null }
    }
}

@Composable
fun SheetLayer(spec: SheetSpec) {
    val c = colors
    AppBackHandler(onBack = spec.onClose)
    val motion = rememberAnimationsEnabled()
    val progress = remember(spec) { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(spec) { progress.animateTo(1f, tween(200, easing = LinearOutSlowInEasing)) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val limit = maxHeight * 0.9f
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0x73000000))
                .tap(onClick = spec.onClose)
                .semantics { contentDescription = "Cerrar / Close" },
        )
        val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .heightIn(max = limit)
                .graphicsLayer {
                    alpha = progress.value
                    translationY = (1f - progress.value) * 30.dp.toPx()
                }
                .background(c.bg, shape)
                .tap {}
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 24.dp + navBottom())
                .semantics { paneTitle = spec.title() },
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Txt(spec.title(), font(20, 800, c.tx))
            spec.content(this)
        }
    }
}
