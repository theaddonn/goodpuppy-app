package dev.theaddonn.goodpuppy.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

/** `cursor: pointer`, where there is a mouse. */
@Composable
private fun Modifier.hand(enabled: Boolean = true): Modifier =
    if (enabled && LocalDesktop.current) pointerHoverIcon(PointerIcon.Hand) else this

/**
 * Like a web button: no ripple, no highlight. It answers a finger, a pointer and the keyboard with
 * [feedback] instead, which has to come before whatever draws the button.
 */
@Composable
fun Modifier.tap(
    enabled: Boolean = true,
    role: Role = Role.Button,
    feedback: PressFeedback? = PressFeedback.Button,
    onClick: () -> Unit,
): Modifier = hand(enabled).returnable().clickable(
    interactionSource = remember { MutableInteractionSource() },
    indication = feedback,
    enabled = enabled,
    role = role,
    onClick = onClick,
)

/** Notes when it has the focus, for [Focused]. */
@Composable
private fun Modifier.returnable(): Modifier {
    if (!LocalDesktop.current) return this
    val requester = remember { FocusRequester() }
    return focusRequester(requester).onFocusChanged {
        if (it.isFocused) {
            Focused.item = requester
        } else if (Focused.item === requester) {
            Focused.item = null
        }
    }
}

@Composable
fun Txt(text: String, style: TextStyle, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) =
    BasicText(text, modifier.cssLineBox(style), style, maxLines = maxLines, overflow = TextOverflow.Ellipsis)

/**
 * Compose keeps one line of a block at the font's natural height even when the style asks for a
 * tighter `line-height`. CSS doesn't, so trim the difference off the block, evenly.
 */
private fun Modifier.cssLineBox(style: TextStyle): Modifier {
    val excess = style.fontSize.value * NATURAL_LINE - style.lineHeight.value
    if (excess <= 0.5f) return this
    return layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val trim = excess.sp.roundToPx()
        layout(placeable.width, (placeable.height - trim).coerceAtLeast(0)) { placeable.place(0, -trim / 2) }
    }
}

@Composable
fun Txt(text: AnnotatedString, style: TextStyle, modifier: Modifier = Modifier) = BasicText(text, modifier, style)

private fun TextStyle.centered(center: Boolean, modifier: Modifier): kotlin.Pair<TextStyle, Modifier> =
    if (center) copy(textAlign = TextAlign.Center) to modifier.fillMaxWidth() else this to modifier

@Composable
fun H1(
    text: String,
    modifier: Modifier = Modifier,
    center: Boolean = false,
    size: Int = if (LocalWideForm.current) 26 else 30,
) {
    val (style, m) = font(size, 800, colors.tx, 1.15f).centered(center, modifier)
    Txt(text, style, m.semantics { heading() })
}

/** The `<p>` element; [small] is the `.small` class. */
@Composable
fun P(
    text: String,
    modifier: Modifier = Modifier,
    center: Boolean = false,
    small: Boolean = false,
    color: Color = colors.sub,
) {
    val (style, m) = font(if (small) 13 else 16, 400, color, 1.45f).centered(center, modifier)
    Txt(text, style, m)
}

@Composable
fun Section(text: String, modifier: Modifier = Modifier) =
    Txt(text, font(17, 800, colors.tx), modifier.padding(top = 4.dp).semantics { heading() })

@Composable
fun Err(text: String) = Txt(text, font(14, 700, colors.dn), Modifier.popIn(0.96f))

@Composable
fun Btn(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    ghost: Boolean = false,
    sm: Boolean = false,
    enabled: Boolean = true,
    description: String? = null,
    content: (@Composable RowScope.(TextStyle) -> Unit)? = null,
) {
    val c = colors
    val shape = RoundedCornerShape(28.dp)
    // A button that can't be pressed (yet, or any more) fades to grey.
    val on = amount(enabled)
    val fg = lerp(c.sub, if (ghost) c.ghost else Color.White, on)
    val skin = if (ghost) {
        Modifier
            .background(c.dis.copy(alpha = 1f - on), shape)
            .border(2.dp, lerp(c.dis, c.ghost, on), shape)
    } else {
        Modifier.background(lerp(c.dis, c.ac, on), shape)
    }
    // A wide window's forms have the signed-in app's smaller buttons.
    val wide = LocalWideForm.current
    val style = font(
        when {
            sm -> 15
            wide -> 16
            else -> 17
        },
        800,
        fg,
        1f,
    )
    val height = when {
        sm -> 44.dp
        wide -> 48.dp
        else -> 56.dp
    }
    Row(
        modifier
            .heightIn(min = height)
            .tap(enabled, onClick = onClick)
            .clip(shape)
            .then(skin)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
            .padding(horizontal = if (sm) 18.dp else 24.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (content != null) content(style) else Txt(text, style.copy(textAlign = TextAlign.Center))
    }
}

@Composable
fun Link(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, padding: Dp = 12.dp) {
    Txt(
        text,
        font(16, 800, colors.ghost).copy(textAlign = TextAlign.Center),
        modifier.tap(onClick = onClick).padding(padding),
    )
}

/** `.field`: a bold 14px label above its control. */
@Composable
fun Field(label: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Txt(label, font(14, 700, colors.tx))
        content()
    }
}

/** `:focus-visible`, a 3px ring two pixels outside the element. */
private fun Modifier.focusRing(shown: Float, color: Color, radius: Dp): Modifier = drawWithContent {
    drawContent()
    if (shown > 0f) {
        val width = 3.dp.toPx()
        // Closes in on the field as it appears.
        val grow = 2.dp.toPx() + width / 2 + 4.dp.toPx() * (1f - shown)
        drawRoundRect(
            color = color,
            alpha = shown,
            topLeft = Offset(-grow, -grow),
            size = Size(size.width + grow * 2, size.height + grow * 2),
            cornerRadius = CornerRadius(radius.toPx() + grow),
            style = Stroke(width),
        )
    }
}

/**
 * [value] as a text field wants it, with the caret after what is there already: a field that takes the focus
 * by itself would otherwise be typed into from its start.
 */
@Composable
internal fun rememberTyped(
    value: String,
    onChange: (String) -> Unit,
): kotlin.Pair<TextFieldValue, (TextFieldValue) -> Unit> {
    var held by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val shown = held.copy(text = value)
    SideEffect {
        if (shown.selection != held.selection || shown.composition != held.composition) held = shown
    }
    var last by remember(value) { mutableStateOf(value) }
    return shown to { next ->
        held = next
        val changed = next.text != last
        last = next.text
        if (changed) onChange(next.text)
    }
}

@Composable
fun Input(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    maxLength: Int = 1000,
    keyboard: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    password: Boolean = false,
    imeAction: androidx.compose.ui.text.input.ImeAction = androidx.compose.ui.text.input.ImeAction.Default,
    onImeAction: () -> Unit = {},
    label: String? = null,
    /** On a desktop, where the first field of a form is ready to be typed into. */
    autoFocus: Boolean = false,
) {
    val c = colors
    var focused by remember { mutableStateOf(false) }
    val ring = amount(focused, 150)
    val shape = RoundedCornerShape(16.dp)
    val focus = LocalFocusManager.current
    val requester = remember { FocusRequester() }
    // On a phone it would bring up a keyboard over half the form.
    val wanted = autoFocus && LocalDesktop.current
    LaunchedEffect(Unit) { if (wanted) requester.requestFocus() }
    // iOS has no back button to put the keyboard away, so the return key has to do it.
    val done = {
        focus.clearFocus()
        onImeAction()
    }
    val (typed, onTyped) = rememberTyped(value, onValueChange)
    BasicTextField(
        value = typed,
        onValueChange = { onTyped(if (it.text.length > maxLength) it.copy(text = it.text.take(maxLength)) else it) },
        modifier = modifier
            .fillMaxWidth()
            .focusRequester(requester)
            .onFocusChanged { focused = it.isFocused }
            .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier),
        textStyle = font(16, 600, c.tx),
        singleLine = true,
        cursorBrush = SolidColor(c.tx),
        visualTransformation = if (password) PasswordVisualTransformation('•') else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (password) KeyboardType.Password else keyboard,
            capitalization = capitalization,
            autoCorrectEnabled = keyboard == KeyboardType.Text && !password,
            imeAction = if (imeAction == androidx.compose.ui.text.input.ImeAction.Default) {
                androidx.compose.ui.text.input.ImeAction.Done
            } else {
                imeAction
            },
        ),
        keyboardActions = KeyboardActions(onDone = { done() }, onGo = { done() }),
        decorationBox = { field ->
            Box(
                Modifier
                    .height(52.dp)
                    .focusRing(ring, c.ghost, 16.dp)
                    .background(c.card, shape)
                    .border(2.dp, c.bd, shape)
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) Txt(placeholder, font(16, 600, c.ph), maxLines = 1)
                field()
            }
        },
    )
}

/** Puts a list right under its field, or right over it when it only fits there. */
private class BesideAnchor(private val gap: Int, private val placed: (above: Boolean) -> Unit) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val below = anchorBounds.bottom + gap
        val fits = below + popupContentSize.height <= windowSize.height
        placed(!fits)
        val y = if (fits) below else (anchorBounds.top - gap - popupContentSize.height).coerceAtLeast(0)
        return IntOffset(anchorBounds.left, y)
    }
}

private val OPTION_HEIGHT = 48.dp

/** `<select class="input">`. The open list is as wide as the field and scrolls when it is long. */
@Composable
fun Select(options: List<kotlin.Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    val c = colors
    val density = LocalDensity.current
    var open by remember { mutableStateOf(false) }
    var width by remember { mutableIntStateOf(0) }
    val shape = RoundedCornerShape(16.dp)
    val opened = amount(open)
    var above by remember { mutableStateOf(false) }
    Box(Modifier.onSizeChanged { width = it.width }) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(52.dp)
                .tap(role = Role.DropdownList, feedback = PressFeedback.Card) { open = true }
                .background(c.card, shape)
                .border(2.dp, lerp(c.bd, c.ac, opened), shape)
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Txt(
                options.firstOrNull {
                    it.first == selected
                }?.second.orEmpty(),
                font(16, 600, c.tx),
                Modifier.weight(1f),
            )
            Canvas(Modifier.size(10.dp, 6.dp).graphicsLayer { rotationZ = 180f * opened }) {
                val path = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(size.width / 2, size.height)
                    lineTo(size.width, 0f)
                }
                drawPath(path, c.tx, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        if (open) {
            val position = remember(density) { BesideAnchor(with(density) { 6.dp.roundToPx() }) { above = it } }
            Popup(position, onDismissRequest = { open = false }, PopupProperties(focusable = true)) {
                // Opens with the current choice in view, two rows from the top.
                val before = options.indexOfFirst { it.first == selected } - 2
                val scroll =
                    rememberScrollState(with(density) { (OPTION_HEIGHT * before.coerceAtLeast(0)).roundToPx() })
                // The list unrolls from the edge that touches its field.
                val moving = LocalMotion.current
                val unroll = remember { Animatable(if (moving) 0f else 1f) }
                LaunchedEffect(Unit) { unroll.animateTo(1f, tween(180, easing = Arrive)) }
                Column(
                    Modifier
                        .trackPointer()
                        .width(with(density) { width.toDp() })
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0.5f, if (above) 1f else 0f)
                            scaleY = 0.85f + 0.15f * unroll.value
                            alpha = unroll.value
                        }
                        // Ends halfway through a name, to show that there are more.
                        .heightIn(max = 272.dp)
                        .background(c.card, shape)
                        .border(2.dp, c.bd, shape)
                        .padding(2.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .verticalScroll(scroll)
                        .padding(4.dp),
                ) {
                    options.forEach { (id, name) ->
                        val on = id == selected
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(OPTION_HEIGHT)
                                .tap(feedback = PressFeedback.Row) {
                                    onSelect(id)
                                    open = false
                                }
                                .background(if (on) c.chip else c.card, RoundedCornerShape(12.dp))
                                .semantics { this.selected = on }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Txt(name, font(16, if (on) 800 else 600, c.tx))
                        }
                    }
                }
            }
        }
    }
}

/** `.role`, also used for language and sign buttons. */
@Composable
fun Choice(
    text: String,
    on: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Int = 16,
    padding: Dp = 14.dp,
    small: String = "",
) {
    val c = colors
    val shape = RoundedCornerShape(20.dp)
    val chosen = amount(on)
    Box(
        modifier
            .hand()
            .returnable()
            .selectable(
                selected = on,
                interactionSource = remember { MutableInteractionSource() },
                indication = PressFeedback.Card,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .background(lerp(c.card, c.chip, chosen), shape)
            .border(2.dp, lerp(c.bd, c.ac, chosen), shape)
            .clip(shape)
            .padding(padding + 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Txt(text, font(size, 800, c.tx).copy(textAlign = TextAlign.Center))
            if (small.isNotEmpty()) Txt(small, font(13, 600, c.sub).copy(textAlign = TextAlign.Center))
        }
    }
}

/** `.card`: centered column. [stretch] and [gap] cover the join screen's variant. */
@Composable
fun GpCard(
    modifier: Modifier = Modifier,
    stretch: Boolean = false,
    gap: Dp = 10.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.fillMaxWidth().background(colors.card, RoundedCornerShape(24.dp)).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(gap),
        horizontalAlignment = if (stretch) Alignment.Start else Alignment.CenterHorizontally,
        content = content,
    )
}

/** `.cd`: a list row card with content on the left and actions on the right. */
@Composable
fun Cd(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth().background(colors.card, RoundedCornerShape(20.dp)).padding(16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** Title with a `<small>` line, as found inside `.cd` and `.li`. */
@Composable
fun TitleSmall(title: String, small: String, modifier: Modifier = Modifier, size: Int = 16, weight: Int = 700) {
    Column(modifier) {
        Txt(title, font(size, weight, colors.tx))
        if (small.isNotEmpty()) Txt(small, font(13, 600, colors.sub))
    }
}

/** `.li`: a ruled ledger line. */
@Composable
fun Li(divider: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val line = colors.bd
    Row(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                if (divider) {
                    val y = size.height - 0.5.dp.toPx()
                    drawLine(line, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                }
            }
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
fun Chip(modifier: Modifier = Modifier, content: @Composable RowScope.(TextStyle) -> Unit) {
    Row(
        modifier.background(colors.chip, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content(font(14, 800, colors.tx)) }
}

@Composable
fun Banner(text: String, action: String? = null, onAction: () -> Unit = {}) {
    val box = Modifier.fillMaxWidth().background(colors.chip, RoundedCornerShape(16.dp))
    val style = font(14, 700, colors.tx, 1.45f)
    if (action == null) {
        Txt(text, style, box.padding(horizontal = 16.dp, vertical = 12.dp))
        return
    }
    // A long label goes under the text instead of squeezing it.
    Column(box.padding(start = 16.dp, end = 4.dp, top = 12.dp)) {
        Txt(text, style, Modifier.padding(end = 12.dp).semantics { liveRegion = LiveRegionMode.Polite })
        Link(action, onAction, Modifier.align(Alignment.End))
    }
}

/** The paw, drawn from the website's 40×40 path. */
@Composable
fun Paw(size: Dp, color: Color = Color(0xFF3B2A2A), modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val u = this.size.width / 40f
        drawOval(color, Offset(10 * u, 19 * u), Size(20 * u, 16 * u))
        listOf(8f to 18f, 15f to 10f, 25f to 10f, 32f to 18f).forEach { (x, y) ->
            drawCircle(color, 4 * u, Offset(x * u, y * u))
        }
    }
}

/** The paw's share of an avatar: 40 units of paw centred in a 64 unit square. */
const val AVATAR_PAW = 40f / 64f

fun avatarDisc(key: String?): Color = when (key) {
    "p2" -> Color(0xFFFFD59E)
    "p3" -> Color(0xFFB8E0D2)
    "p4" -> Color(0xFFC9C1F0)
    else -> Color(0xFFFFB3C1)
}

/** The website's four avatars: the paw on a colored disc. */
@Composable
fun Avatar(key: String?, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(CircleShape).background(avatarDisc(key)), contentAlignment = Alignment.Center) {
        Paw(size * AVATAR_PAW)
    }
}

/** An amount followed by the little paw that stands for the currency. */
@Composable
fun Pp(n: Int, style: TextStyle, currency: String, prefix: String = "") {
    Row(
        Modifier.semantics(mergeDescendants = true) { contentDescription = "$prefix$n $currency" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt(prefix + n, style.copy(fontWeight = androidx.compose.ui.text.font.FontWeight(800)))
        Spacer(Modifier.width(4.dp))
        Paw(14.dp, style.color)
    }
}

/** Onboarding progress. */
@Composable
fun Dots(n: Int, on: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        // The step just reached fills up from the left.
        val moving = LocalMotion.current
        val newest = remember(on) { Animatable(if (moving) 0f else 1f) }
        LaunchedEffect(on) { newest.animateTo(1f, tween(300, delayMillis = 120)) }
        val done = colors.ac
        val left = colors.bd
        repeat(n) {
            Canvas(Modifier.size(24.dp, 6.dp)) {
                val round = CornerRadius(3.dp.toPx())
                drawRoundRect(left, cornerRadius = round)
                val full = when {
                    it < on - 1 -> 1f
                    it == on - 1 -> newest.value
                    else -> 0f
                }
                if (full > 0f) drawRoundRect(done, size = Size(size.width * full, size.height), cornerRadius = round)
            }
        }
    }
}

/** The dashed "?" circle shown while waiting for a partner. */
@Composable
fun EmptySlot() {
    val accent = colors.ac
    // Turns slowly, to show that something is still being waited for.
    val turn = if (LocalMotion.current) {
        rememberInfiniteTransition()
            .animateFloat(0f, 360f, infiniteRepeatable(tween(24_000, easing = LinearEasing)))
    } else {
        null
    }
    Box(Modifier.size(88.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(88.dp).graphicsLayer { rotationZ = turn?.value ?: 0f }) {
            val w = 3.dp.toPx()
            drawCircle(
                accent,
                radius = (size.minDimension - w) / 2,
                style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(w * 3, w * 2))),
            )
        }
        Txt("?", font(30, 800, colors.ghost))
    }
}

/** `.check`: a 22px checkbox with a wrapping label. */
@Composable
fun Check(checked: Boolean, onChange: (Boolean) -> Unit, label: @Composable () -> Unit) {
    val c = colors
    Row(
        Modifier.hand().returnable().toggleable(
            value = checked,
            interactionSource = remember { MutableInteractionSource() },
            // Only shaded and ringed: the box itself is the answer to a finger.
            indication = PressFeedback(corner = 8.dp),
            role = Role.Checkbox,
            onValueChange = onChange,
        ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val shape = RoundedCornerShape(4.dp)
        val tick = amount(checked, 220)
        // The box fills first, then the tick is drawn into it.
        val fill = (tick * 2f).coerceAtMost(1f)
        Box(
            Modifier
                .size(22.dp)
                .background(lerp(c.box, c.ac, fill), shape)
                .border(1.5.dp, lerp(c.ph, c.ac, fill), shape),
        ) {
            Canvas(Modifier.size(22.dp)) {
                val drawn = ((tick - 0.3f) / 0.7f).coerceIn(0f, 1f)
                if (drawn == 0f) return@Canvas
                val path = Path().apply {
                    moveTo(size.width * .22f, size.height * .52f)
                    lineTo(size.width * .42f, size.height * .71f)
                    lineTo(size.width * .78f, size.height * .30f)
                }
                val part = Path()
                PathMeasure().run {
                    setPath(path, false)
                    getSegment(0f, length * drawn, part, true)
                }
                drawPath(part, Color.White, style = Stroke(3.dp.toPx()))
            }
        }
        Box(Modifier.weight(1f)) { label() }
    }
}

val CheckLabel: TextStyle
    @Composable get() = font(14, 600, colors.tx, 1.4f).copy(fontSize = 14.sp)
