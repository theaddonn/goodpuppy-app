package dev.theaddonn.goodpuppy.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import kotlinx.coroutines.delay

/** Under the anchor, or over it where there is no room below. Never past the window's sides. */
private class UnderAnchor(private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val x = (anchorBounds.left + anchorBounds.width / 2 - popupContentSize.width / 2)
            .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
        val below = anchorBounds.bottom + gap
        val fits = below + popupContentSize.height <= windowSize.height
        val y = if (fits) below else anchorBounds.top - gap - popupContentSize.height
        return IntOffset(x, y)
    }
}

/** Says what [content] does after the pointer has rested on it. A finger has nothing to rest. */
@Composable
fun Tooltip(text: String, content: @Composable () -> Unit) {
    if (!LocalDesktop.current) return content()
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(hovered) {
        shown = false
        if (hovered) {
            delay(600)
            shown = true
        }
    }
    Box(Modifier.hoverable(source)) {
        content()
        if (shown) {
            val gap = with(LocalDensity.current) { 6.dp.roundToPx() }
            Popup(remember(gap) { UnderAnchor(gap) }) {
                Txt(
                    text,
                    font(13, 700, colors.bg),
                    Modifier.background(
                        colors.tx,
                        RoundedCornerShape(8.dp),
                    ).padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
    }
}

/** A round button with a picture; [description] is its name, and its tooltip. [spinning] while it works. */
@Composable
fun IconButton(
    icon: Icon,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = colors.tx,
    size: Dp = 40.dp,
    enabled: Boolean = true,
    spinning: Boolean = false,
) {
    val turn = if (spinning && LocalMotion.current) {
        rememberInfiniteTransition().animateFloat(0f, 360f, infiniteRepeatable(tween(800, easing = LinearEasing)))
    } else {
        null
    }
    Tooltip(description) {
        Box(
            modifier
                .size(size)
                .tap(enabled, feedback = PressFeedback.Icon, onClick = onClick)
                .semantics { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) {
            LineIcon(
                icon,
                if (enabled) tint else colors.dis,
                modifier = Modifier.graphicsLayer { rotationZ = turn?.value ?: 0f },
            )
        }
    }
}

@Composable
private fun BackButton(description: String, onClick: () -> Unit) {
    // Big enough for a finger. The arrow's tip, not the round button around it, lines up with the page's
    // left edge; moved as a whole, so that its tooltip comes along.
    Box(Modifier.offset(x = (-17).dp)) { IconButton(Icon.BACK, description, onClick, size = 48.dp) }
}

/**
 * The top of a page that has a way back but no header to hold it: the arrow, named [back], and how far along
 * sign-up is, on one line so that every step's heading starts as far down.
 */
@Composable
fun StepBar(back: String, onBack: () -> Unit, steps: Int = 0, step: Int = 0) {
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        BackButton(back, onBack)
        Spacer(Modifier.weight(1f))
        if (steps > 0) Dots(steps, step)
    }
}

/** How many things wait for an answer somewhere. */
@Composable
fun Badge(n: Int, modifier: Modifier = Modifier) {
    Box(
        modifier.heightIn(
            min = 18.dp,
        ).widthIn(min = 18.dp).background(colors.ac, CircleShape).padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Txt(if (n > 99) "99+" else n.toString(), font(11, 800, Color.White, 1.2f))
    }
}

/** One of a row of choices that narrow down a list. */
@Composable
fun FilterChip(text: String, on: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = colors
    val chosen = amount(on)
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier
            .heightIn(min = 36.dp)
            .tap(role = Role.RadioButton, feedback = PressFeedback.Button, onClick = onClick)
            .background(lerp(c.card, c.chip, chosen), shape)
            .border(1.5.dp, lerp(c.bd, c.ac, chosen), shape)
            .semantics { selected = on }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Txt(text, font(14, if (on) 800 else 700, c.tx), maxLines = 1)
    }
}

/** A one-line search box with a way to empty it, by its button or by Escape. */
@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    clear: String,
    modifier: Modifier = Modifier,
    focus: FocusRequester? = null,
) {
    val c = colors
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(22.dp)
    val focusManager = LocalFocusManager.current
    val (typed, onTyped) = rememberTyped(value, onValueChange)
    BasicTextField(
        value = typed,
        onValueChange = { onTyped(if (it.text.length > 100) it.copy(text = it.text.take(100)) else it) },
        modifier = modifier
            .then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            // Before the window takes it for "go back". A first Escape empties the box, a second leaves it.
            .onPreviewKeyEvent {
                if (it.key != Key.Escape || it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (value.isNotEmpty()) onValueChange("") else focusManager.clearFocus()
                true
            }
            .semantics { contentDescription = placeholder },
        textStyle = font(15, 600, c.tx),
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
        cursorBrush = SolidColor(c.tx),
        decorationBox = { field ->
            Row(
                Modifier
                    .height(44.dp)
                    .background(c.card, shape)
                    .border(2.dp, lerp(c.bd, c.ghost, amount(focused, 150)), shape)
                    .padding(start = 14.dp, end = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LineIcon(Icon.SEARCH, c.ph, size = 18.dp)
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Txt(placeholder, font(15, 600, c.ph), maxLines = 1)
                    field()
                }
                if (value.isNotEmpty()) {
                    IconButton(Icon.CLOSE, clear, { onValueChange("") }, size = 32.dp, tint = c.sub)
                }
            }
        },
    )
}
